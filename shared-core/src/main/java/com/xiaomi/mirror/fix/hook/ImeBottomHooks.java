package com.xiaomi.mirror.fix.hook;

import android.app.Dialog;
import android.content.Context;
import android.content.res.Configuration;
import android.inputmethodservice.InputMethodService;
import android.view.Window;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;

import com.xiaomi.mirror.fix.bridge.FeatureConfig;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 第三方输入法小米底部栏（全面屏键盘优化）统一 Hook 安装器。
 * 作用在用户手动勾选的第三方输入法进程内：
 * 1. 放行 InputMethodServiceInjector.isImeSupport 以便动态加载 com.miui.phrase；
 * 2. 在 InputMethodModuleManager.loadDex 后放行 InputMethodBottomManager.isImeSupport 与 getSupportIme；
 * 3. 在未检测到外部底栏配色接管（如 WeType_UI_Enhanced 或输入法自身）时，自动根据导航栏色 / 系统深浅色同步底栏配色与剪贴板面板主题。
 */
public final class ImeBottomHooks {

    private static final String CLS_INJECTOR = "android.inputmethodservice.InputMethodServiceInjector";
    private static final String CLS_MODULE_MGR = "android.inputmethodservice.InputMethodModuleManager";
    private static final String CLS_BOTTOM_MGR = "com.miui.inputmethod.InputMethodBottomManager";
    private static final String CLS_CLIPBOARD_MGR = "com.miui.inputmethod.MiuiClipboardManager";
    private static final String CLS_PHONE_WINDOW = "com.android.internal.policy.PhoneWindow";

    private static final Set<String> MIUI_BUILTIN_IME_PACKAGES = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList(
                    "com.iflytek.inputmethod.miui",
                    "com.sohu.inputmethod.sogou.xiaomi",
                    "com.baidu.input_mi",
                    "com.iflytek.inputmethod.blackshark",
                    "com.baidu.input_heisha",
                    "com.xiaomi.type"
            ))
    );

    private static final AtomicBoolean sInstalled = new AtomicBoolean(false);
    private static final AtomicBoolean sBottomManagerHooked = new AtomicBoolean(false);
    private static final AtomicBoolean sSuperClipboardLoadDexHooked = new AtomicBoolean(false);
    private static final AtomicBoolean sSuperClipboardHooked = new AtomicBoolean(false);
    private static final ThreadLocal<Boolean> sApplyingAutoColor = new ThreadLocal<>();

    private static volatile boolean sExternalColorControl = false;
    private static volatile WeakReference<InputMethodService> sActiveIms = new WeakReference<>(null);

    private ImeBottomHooks() {
    }

    public static boolean isMiuiBuiltinIme(String packageName) {
        return packageName != null && MIUI_BUILTIN_IME_PACKAGES.contains(packageName);
    }

    static boolean isDarkColor(int argb) {
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        return (299 * r + 587 * g + 114 * b) < 140_000;
    }

    static final class BottomColorSpec {
        final boolean isCustom;
        final int bgColor;
        final int iconUnpressed;
        final int iconPressed;
        final int phraseThemeMode;

        BottomColorSpec(boolean isCustom, int bgColor, int iconUnpressed, int iconPressed, int phraseThemeMode) {
            this.isCustom = isCustom;
            this.bgColor = bgColor;
            this.iconUnpressed = iconUnpressed;
            this.iconPressed = iconPressed;
            this.phraseThemeMode = phraseThemeMode;
        }
    }

    static BottomColorSpec resolveBottomColorSpec(int navBarColor, boolean systemNightMode) {
        int alpha = (navBarColor >>> 24) & 0xFF;
        if (alpha >= 0xC0) {
            int opaque = navBarColor | 0xFF000000;
            boolean dark = isDarkColor(opaque);
            return new BottomColorSpec(
                    true,
                    opaque,
                    dark ? 0xCCFFFFFF : 0x99000000,
                    dark ? 0xFFFFFFFF : 0xFF000000,
                    dark ? 2 : 1
            );
        }
        if (systemNightMode) {
            return new BottomColorSpec(true, 0xFF1F1F1F, 0xCCFFFFFF, 0xFFFFFFFF, 2);
        }
        return new BottomColorSpec(false, 0, 0, 0, 3);
    }

    public static void hook(HookBackend backend, ClassLoader cl, String packageName) {
        if (backend == null || cl == null || packageName == null || packageName.isEmpty()) {
            return;
        }
        backend.runOrObserve(
                "ImeBottom.unlock",
                () -> FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_IME_BOTTOM_BAR),
                () -> installHooks(backend, cl, packageName)
        );
        backend.runOrObserve(
                "ImeClipboard.superClipboard",
                () -> FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_SUPER_CLIPBOARD),
                () -> hookSuperClipboardInIme(backend, cl, packageName)
        );
    }

    private static void hookSuperClipboardInIme(HookBackend backend, ClassLoader cl, String packageName) {
        if (isMiuiBuiltinIme(packageName)) {
            return;
        }
        if (!sSuperClipboardLoadDexHooked.compareAndSet(false, true)) {
            return;
        }
        final Class<?> injectorCls;
        try {
            injectorCls = cl.loadClass(CLS_INJECTOR);
        } catch (Throwable ignored) {
            return;
        }
        final Field injectorClassLoaderField = findFieldOrNull(injectorCls, "sClassLoader");
        ClassLoader existingDynCl = readClassLoaderStaticField(injectorClassLoaderField);
        if (existingDynCl != null) {
            hookMiuiClipboardInitIfNeeded(backend, existingDynCl, packageName);
        }
        try {
            Class<?> moduleMgrCls = cl.loadClass(CLS_MODULE_MGR);
            Method loadDex = findDeclaredMethodOrNull(moduleMgrCls, "loadDex", ClassLoader.class, String.class);
            if (loadDex != null) {
                backend.hookMethod(loadDex, MethodHookCallback.after(param -> {
                    Object arg0 = param.getArg(0);
                    if (arg0 instanceof ClassLoader) {
                        hookMiuiClipboardInitIfNeeded(backend, (ClassLoader) arg0, packageName);
                    }
                }));
                backend.log("Hooked InputMethodModuleManager.loadDex (super clipboard IME fallback) for " + packageName);
            }
        } catch (Throwable t) {
            backend.log("Failed hooking InputMethodModuleManager.loadDex for super clipboard: " + t.getMessage());
        }
    }

    private static void hookMiuiClipboardInitIfNeeded(HookBackend backend, ClassLoader dynCl, String packageName) {
        if (dynCl == null || !sSuperClipboardHooked.compareAndSet(false, true)) {
            return;
        }
        try {
            Class<?> clipMgrCls = Class.forName(CLS_CLIPBOARD_MGR, true, dynCl);
            Field superFlagField = findFieldOrNull(clipMgrCls, "sIsCurrentImeSupportSuperClipboard");
            if (superFlagField == null) {
                backend.log("MiuiClipboardManager.sIsCurrentImeSupportSuperClipboard not found for " + packageName);
                return;
            }
            if (FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_SUPER_CLIPBOARD)) {
                setBooleanStaticField(superFlagField, true);
            }
            Method initMethod = findDeclaredMethodOrNull(clipMgrCls, "init");
            if (initMethod != null) {
                backend.hookMethod(initMethod, MethodHookCallback.after(param -> {
                    if (FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_SUPER_CLIPBOARD)) {
                        setBooleanStaticField(superFlagField, true);
                    }
                }));
                backend.log("Hooked MiuiClipboardManager.init -> sIsCurrentImeSupportSuperClipboard=true for " + packageName);
            }
        } catch (Throwable t) {
            backend.log("Failed hooking MiuiClipboardManager.init: " + t.getMessage());
        }
    }

    private static void installHooks(HookBackend backend, ClassLoader cl, String packageName) {
        if (!sInstalled.compareAndSet(false, true)) {
            return;
        }
        final Class<?> injectorCls;
        try {
            injectorCls = cl.loadClass(CLS_INJECTOR);
        } catch (ClassNotFoundException ignored) {
            backend.log("InputMethodServiceInjector not present; skipping IME bottom bar hook for " + packageName);
            return;
        } catch (Throwable t) {
            backend.log("Failed loading InputMethodServiceInjector: " + t.getMessage());
            return;
        }

        final Field injectorIsSupportField = findFieldOrNull(injectorCls, "sIsImeSupport");
        final Field injectorClassLoaderField = findFieldOrNull(injectorCls, "sClassLoader");
        final Field injectorMinVerMapField = findFieldOrNull(injectorCls, "sImeMinVersionSupport");
        final Method customizeMethod = findDeclaredMethodOrNull(
                injectorCls, "customizeBottomViewColor",
                boolean.class, int.class, int.class, int.class
        );
        final Method themeMethod = findDeclaredMethodOrNull(
                injectorCls, "setMiuiPhraseThemeFollowInputMethod", int.class
        );

        putImeVersionEntry(injectorMinVerMapField, packageName);

        // 1. 放行框架前置检测 InputMethodServiceInjector.isImeSupport(Context)
        Method injectorIsSupport = findDeclaredMethodOrNull(injectorCls, "isImeSupport", Context.class);
        if (injectorIsSupport != null) {
            try {
                backend.hookMethod(injectorIsSupport, MethodHookCallback.before(param -> {
                    if (!FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_IME_BOTTOM_BAR)) {
                        return;
                    }
                    setIntStaticField(injectorIsSupportField, 1);
                    param.setResult(true);
                }));
                backend.log("Hooked InputMethodServiceInjector.isImeSupport for " + packageName);
            } catch (Throwable t) {
                backend.log("Failed hooking InputMethodServiceInjector.isImeSupport: " + t.getMessage());
            }
        }

        // 2. 监听外部底栏配色接管（如 WeType_UI_Enhanced 或输入法自身），避免颜色打架
        if (customizeMethod != null) {
            try {
                backend.hookMethod(customizeMethod, MethodHookCallback.before(param -> {
                    if (!Boolean.TRUE.equals(sApplyingAutoColor.get())) {
                        sExternalColorControl = true;
                    }
                }));
            } catch (Throwable ignored) {
            }
        }

        // 3. 动态 DEX 加载后挂载 InputMethodBottomManager Hook
        try {
            Class<?> moduleMgrCls = cl.loadClass(CLS_MODULE_MGR);
            Method loadDex = findDeclaredMethodOrNull(moduleMgrCls, "loadDex", ClassLoader.class, String.class);
            if (loadDex != null) {
                backend.hookMethod(loadDex, MethodHookCallback.after(param -> {
                    Object arg0 = param.getArg(0);
                    if (arg0 instanceof ClassLoader) {
                        hookBottomManagerIfNeeded(backend, (ClassLoader) arg0, packageName);
                    }
                }));
                backend.log("Hooked InputMethodModuleManager.loadDex for " + packageName);
            }
        } catch (Throwable t) {
            backend.log("Failed hooking InputMethodModuleManager.loadDex: " + t.getMessage());
        }

        final boolean builtinIme = isMiuiBuiltinIme(packageName);

        // 4. 在 addMiuiBottomView 后兜底挂载 BottomManager 并同步底栏配色
        for (Method m : injectorCls.getDeclaredMethods()) {
            if ("addMiuiBottomView".equals(m.getName()) && m.getParameterTypes().length == 7) {
                try {
                    backend.hookMethod(m, MethodHookCallback.after(param -> {
                        Object imsArg = param.getArg(6);
                        if (imsArg instanceof InputMethodService) {
                            InputMethodService ims = (InputMethodService) imsArg;
                            sActiveIms = new WeakReference<>(ims);
                            ClassLoader dynCl = readClassLoaderStaticField(injectorClassLoaderField);
                            if (dynCl != null) {
                                hookBottomManagerIfNeeded(backend, dynCl, packageName);
                            }
                            if (!builtinIme) {
                                syncBottomBarColor(ims, null, customizeMethod, themeMethod);
                            }
                        }
                    }));
                    backend.log("Hooked InputMethodServiceInjector.addMiuiBottomView for " + packageName);
                } catch (Throwable t) {
                    backend.log("Failed hooking addMiuiBottomView: " + t.getMessage());
                }
                break;
            }
        }

        // 5. 窗口每次显示时更新当前 IMS 引用并同步深浅色
        Method onWindowShown = findDeclaredMethodOrNull(injectorCls, "onWindowShown", InputMethodService.class);
        if (onWindowShown != null) {
            try {
                backend.hookMethod(onWindowShown, MethodHookCallback.after(param -> {
                    Object imsArg = param.getArg(0);
                    if (imsArg instanceof InputMethodService) {
                        InputMethodService ims = (InputMethodService) imsArg;
                        sActiveIms = new WeakReference<>(ims);
                        if (!builtinIme) {
                            syncBottomBarColor(ims, null, customizeMethod, themeMethod);
                        }
                    }
                }));
            } catch (Throwable ignored) {
            }
        }

        // 6. 监听输入法窗口 navigationBarColor 变化实时同步底栏颜色
        if (!builtinIme) {
            hookWindowNavBarColor(backend, cl, customizeMethod, themeMethod);
        }
    }

    private static void hookWindowNavBarColor(
            HookBackend backend,
            ClassLoader cl,
            Method customizeMethod,
            Method themeMethod
    ) {
        Method setNavColor = null;
        try {
            Class<?> phoneWindowCls = cl.loadClass(CLS_PHONE_WINDOW);
            setNavColor = findDeclaredMethodOrNull(phoneWindowCls, "setNavigationBarColor", int.class);
        } catch (Throwable ignored) {
        }
        if (setNavColor == null) {
            setNavColor = findDeclaredMethodOrNull(Window.class, "setNavigationBarColor", int.class);
        }
        if (setNavColor == null) {
            return;
        }
        try {
            backend.hookMethod(setNavColor, MethodHookCallback.after(param -> {
                if (!FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_IME_BOTTOM_BAR) || sExternalColorControl) {
                    return;
                }
                InputMethodService ims = sActiveIms.get();
                if (ims == null) {
                    return;
                }
                Dialog dialog = ims.getWindow();
                Window imsWindow = dialog != null ? dialog.getWindow() : null;
                if (imsWindow == null || imsWindow != param.getThisObject()) {
                    return;
                }
                Object colorArg = param.getArg(0);
                if (colorArg instanceof Number) {
                    syncBottomBarColor(ims, ((Number) colorArg).intValue(), customizeMethod, themeMethod);
                }
            }));
            backend.log("Hooked Window.setNavigationBarColor for IME bottom bar sync");
        } catch (Throwable t) {
            backend.log("Failed hooking setNavigationBarColor: " + t.getMessage());
        }
    }

    private static void hookBottomManagerIfNeeded(HookBackend backend, ClassLoader dynCl, String packageName) {
        if (dynCl == null || !sBottomManagerHooked.compareAndSet(false, true)) {
            return;
        }
        try {
            Class<?> mgrCls = Class.forName(CLS_BOTTOM_MGR, true, dynCl);
            Field mgrIsSupportField = findFieldOrNull(mgrCls, "sIsImeSupport");
            Field mgrMinVerMapField = findFieldOrNull(mgrCls, "sImeMinVersionSupport");
            Field helperField = findFieldOrNull(mgrCls, "sBottomViewHelper");

            putImeVersionEntry(mgrMinVerMapField, packageName);

            Method isImeSupport = findDeclaredMethodOrNull(mgrCls, "isImeSupport", InputMethodService.class);
            if (isImeSupport != null) {
                backend.hookMethod(isImeSupport, MethodHookCallback.before(param -> {
                    if (!FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_IME_BOTTOM_BAR)) {
                        return;
                    }
                    setIntStaticField(mgrIsSupportField, 1);
                    param.setResult(true);
                }));
                backend.log("Hooked InputMethodBottomManager.isImeSupport for " + packageName);
            }

            Method getSupportIme = findDeclaredMethodOrNull(mgrCls, "getSupportIme");
            if (getSupportIme != null && helperField != null) {
                backend.hookMethod(getSupportIme, MethodHookCallback.before(param -> {
                    if (!FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_IME_BOTTOM_BAR)) {
                        return;
                    }
                    try {
                        Object helper = helperField.get(null);
                        if (helper == null) {
                            return;
                        }
                        Field immField = findFieldOrNull(helper.getClass(), "mImm");
                        if (immField == null) {
                            return;
                        }
                        Object immObj = immField.get(helper);
                        if (immObj instanceof InputMethodManager) {
                            List<InputMethodInfo> enabled = ((InputMethodManager) immObj).getEnabledInputMethodList();
                            if (enabled != null) {
                                param.setResult(enabled);
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                }));
                backend.log("Hooked InputMethodBottomManager.getSupportIme for " + packageName);
            }
        } catch (Throwable t) {
            backend.log("Failed hooking InputMethodBottomManager: " + t.getMessage());
        }
    }

    private static void syncBottomBarColor(
            InputMethodService ims,
            Integer explicitNavColor,
            Method customizeMethod,
            Method themeMethod
    ) {
        if (!FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_IME_BOTTOM_BAR)
                || sExternalColorControl
                || ims == null
                || customizeMethod == null) {
            return;
        }
        try {
            int navColor;
            if (explicitNavColor != null) {
                navColor = explicitNavColor;
            } else {
                Dialog dialog = ims.getWindow();
                Window win = dialog != null ? dialog.getWindow() : null;
                navColor = win != null ? win.getNavigationBarColor() : 0;
            }
            boolean systemNight = (ims.getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
            BottomColorSpec spec = resolveBottomColorSpec(navColor, systemNight);
            sApplyingAutoColor.set(Boolean.TRUE);
            try {
                customizeMethod.invoke(
                        null,
                        spec.isCustom,
                        spec.bgColor,
                        spec.iconUnpressed,
                        spec.iconPressed
                );
                if (themeMethod != null) {
                    themeMethod.invoke(null, spec.phraseThemeMode);
                }
            } finally {
                sApplyingAutoColor.remove();
            }
        } catch (Throwable ignored) {
        }
    }

    @SuppressWarnings("unchecked")
    private static void putImeVersionEntry(Field mapField, String packageName) {
        if (mapField == null || packageName == null || packageName.isEmpty()) {
            return;
        }
        try {
            Object obj = mapField.get(null);
            if (obj instanceof Map) {
                ((Map<String, Integer>) obj).put(packageName, 1);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void setIntStaticField(Field field, int value) {
        if (field == null) return;
        try {
            field.setInt(null, value);
        } catch (Throwable ignored) {
        }
    }

    private static void setBooleanStaticField(Field field, boolean value) {
        if (field == null) return;
        try {
            field.setBoolean(null, value);
        } catch (Throwable ignored) {
        }
    }

    private static ClassLoader readClassLoaderStaticField(Field field) {
        if (field == null) return null;
        try {
            Object obj = field.get(null);
            return obj instanceof ClassLoader ? (ClassLoader) obj : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Field findFieldOrNull(Class<?> cls, String name) {
        try {
            Field f = cls.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method findDeclaredMethodOrNull(Class<?> cls, String name, Class<?>... params) {
        try {
            Method m = cls.getDeclaredMethod(name, params);
            m.setAccessible(true);
            return m;
        } catch (Throwable ignored) {
            return null;
        }
    }
}
