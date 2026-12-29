package com.xiaomi.mirror.fix.hook;

import android.content.ContentProvider;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Binder;
import android.provider.Settings;

import com.xiaomi.mirror.fix.bridge.FeatureConfig;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.AbstractList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 常用语 / 剪贴板服务 (com.miui.phrase) 统一 Hook 安装器。
 * 放行已启用 / 默认的第三方输入法访问 InputProvider 剪贴板读写与签名校验。
 */
public final class PhraseHooks {

    private static final String CLS_INPUT_PROVIDER = "com.miui.provider.InputProvider";
    private static final String ACTION_INPUT_METHOD = "android.view.InputMethod";
    private static final int SHA1_HEX_LENGTH = 40;

    private static final AtomicBoolean sHooked = new AtomicBoolean(false);
    private static volatile Context sProviderContext;

    private PhraseHooks() {
    }

    public static void hook(HookBackend backend, ClassLoader cl) {
        if (backend == null || cl == null) return;
        backend.runOrObserve(
                "Phrase.unlockSuperClipboard",
                () -> FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_SUPER_CLIPBOARD),
                () -> hookInputProviderAllowlists(backend, cl)
        );
    }

    @SuppressWarnings("unchecked")
    private static void hookInputProviderAllowlists(HookBackend backend, ClassLoader cl) {
        if (!sHooked.compareAndSet(false, true)) {
            return;
        }
        try {
            // initialize=true 确保 <clinit>() 已填充静态白名单列表
            Class<?> providerCls = Class.forName(CLS_INPUT_PROVIDER, true, cl);
            hookContextCapture(backend, providerCls);

            boolean pkgListWrapped = false;
            boolean sigListWrapped = false;

            for (Field f : providerCls.getDeclaredFields()) {
                int mods = f.getModifiers();
                if (!Modifier.isStatic(mods) || !List.class.isAssignableFrom(f.getType())) {
                    continue;
                }
                try {
                    f.setAccessible(true);
                    Object value = f.get(null);
                    if (!(value instanceof List<?>)) {
                        continue;
                    }
                    List<?> raw = (List<?>) value;
                    if (raw instanceof DynamicAllowlist) {
                        continue;
                    }
                    if (!pkgListWrapped && isPackageAllowlist(raw)) {
                        List<String> orig = (List<String>) raw;
                        DynamicAllowlist wrapper = new DynamicAllowlist(
                                orig,
                                o -> (o instanceof String) && isInputMethodPackage(resolveContext(), (String) o)
                        );
                        f.set(null, wrapper);
                        pkgListWrapped = true;
                        backend.log("Wrapped InputProvider package allowlist field: " + f.getName());
                    } else if (!sigListWrapped && isSignatureAllowlist(raw)) {
                        List<String> orig = (List<String>) raw;
                        DynamicAllowlist wrapper = new DynamicAllowlist(
                                orig,
                                o -> (o instanceof String) && isCallingUidInputMethod(resolveContext())
                        );
                        f.set(null, wrapper);
                        sigListWrapped = true;
                        backend.log("Wrapped InputProvider signature allowlist field: " + f.getName());
                    }
                } catch (Throwable t) {
                    backend.log("Failed wrapping InputProvider field " + f.getName() + ": " + t.getMessage());
                }
            }

            if (!pkgListWrapped) {
                backend.log("InputProvider package allowlist field not wrapped");
            }
            // 双保险：无论静态 final 字段是否成功替换，均挂载无参 boolean 白名单校验方法兜底
            hookAllowlistMethodFallback(backend, providerCls);
            if (!sigListWrapped) {
                backend.log("InputProvider signature allowlist field was not found or could not be wrapped");
            }
        } catch (Throwable t) {
            backend.log("Failed to hook InputProvider allowlists: " + t.getMessage());
        }
    }

    private static void hookContextCapture(HookBackend backend, Class<?> providerCls) {
        MethodHookCallback captureCallback = MethodHookCallback.before(param -> captureContext(param.getThisObject()));
        MethodHookCallback captureAfterCallback = MethodHookCallback.after(param -> captureContext(param.getThisObject()));
        for (Method m : providerCls.getDeclaredMethods()) {
            String name = m.getName();
            try {
                if ("onCreate".equals(name) && m.getParameterTypes().length == 0) {
                    backend.hookMethod(m, captureAfterCallback);
                } else if ("query".equals(name) || "insert".equals(name)) {
                    backend.hookMethod(m, captureCallback);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static void hookAllowlistMethodFallback(HookBackend backend, Class<?> providerCls) {
        for (Method m : providerCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers())) continue;
            if (m.getParameterTypes().length != 0 || m.getReturnType() != boolean.class) continue;
            if ("onCreate".equals(m.getName())) continue;
            try {
                backend.hookMethod(m, MethodHookCallback.after(param -> {
                    if (Boolean.TRUE.equals(param.getResult())) {
                        return;
                    }
                    if (!FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_SUPER_CLIPBOARD)) {
                        return;
                    }
                    captureContext(param.getThisObject());
                    if (isCallingUidInputMethod(resolveContext())) {
                        param.setResult(true);
                    }
                }));
                backend.log("Hooked InputProvider fallback allowlist method: " + m.getName());
            } catch (Throwable t) {
                backend.log("Failed to hook fallback allowlist method " + m.getName() + ": " + t.getMessage());
            }
        }
    }

    private static void captureContext(Object instance) {
        if (instance instanceof ContentProvider) {
            try {
                Context ctx = ((ContentProvider) instance).getContext();
                if (ctx != null) {
                    sProviderContext = ctx;
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static Context resolveContext() {
        Context ctx = sProviderContext;
        if (ctx != null) {
            return ctx;
        }
        try {
            Class<?> atCls = Class.forName("android.app.ActivityThread");
            Method currentApp = atCls.getDeclaredMethod("currentApplication");
            Object app = currentApp.invoke(null);
            if (app instanceof Context) {
                sProviderContext = (Context) app;
                return sProviderContext;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    static boolean isPackageAllowlist(List<?> list) {
        if (list == null || list.isEmpty()) {
            return false;
        }
        for (Object item : list) {
            if ("com.sohu.inputmethod.sogou.xiaomi".equals(item)
                    || "com.baidu.input_mi".equals(item)
                    || "com.iflytek.inputmethod.miui".equals(item)) {
                return true;
            }
        }
        return false;
    }

    static boolean isSignatureAllowlist(List<?> list) {
        if (list == null || list.isEmpty()) {
            return false;
        }
        for (Object item : list) {
            if (!(item instanceof String)) {
                return false;
            }
            String s = (String) item;
            if (s.length() != SHA1_HEX_LENGTH || !isAsciiHex(s)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isAsciiHex(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean isDigit = c >= '0' && c <= '9';
            boolean isLower = c >= 'a' && c <= 'f';
            boolean isUpper = c >= 'A' && c <= 'F';
            if (!isDigit && !isLower && !isUpper) {
                return false;
            }
        }
        return true;
    }

    static Set<String> extractImePackagesFromSettings(String defaultIme, String enabledImes) {
        Set<String> packages = new HashSet<>();
        addPackageFromImeId(packages, defaultIme);
        if (enabledImes != null && !enabledImes.isEmpty()) {
            String[] entries = enabledImes.split(":");
            for (String entry : entries) {
                if (entry == null || entry.isEmpty()) continue;
                int semi = entry.indexOf(';');
                String component = semi >= 0 ? entry.substring(0, semi) : entry;
                addPackageFromImeId(packages, component);
            }
        }
        return packages;
    }

    private static void addPackageFromImeId(Set<String> target, String imeId) {
        if (imeId == null || imeId.isEmpty()) return;
        String trimmed = imeId.trim();
        int slash = trimmed.indexOf('/');
        String pkg = slash >= 0 ? trimmed.substring(0, slash).trim() : trimmed;
        if (!pkg.isEmpty()) {
            target.add(pkg);
        }
    }

    static boolean isCallingUidInputMethod(Context ctx) {
        if (ctx == null) return false;
        int uid = Binder.getCallingUid();
        if (uid <= 0) return false;
        try {
            PackageManager pm = ctx.getPackageManager();
            if (pm == null) return false;
            String[] packages = pm.getPackagesForUid(uid);
            if (packages != null) {
                for (String pkg : packages) {
                    if (isInputMethodPackage(ctx, pkg)) {
                        return true;
                    }
                }
            }
            String nameForUid = pm.getNameForUid(uid);
            if (nameForUid != null && isInputMethodPackage(ctx, nameForUid)) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static boolean isInputMethodPackage(Context ctx, String pkg) {
        if (ctx == null || pkg == null || pkg.isEmpty()) {
            return false;
        }
        long origId = Binder.clearCallingIdentity();
        try {
            try {
                ContentResolver cr = ctx.getContentResolver();
                if (cr != null) {
                    String defaultIme = Settings.Secure.getString(cr, Settings.Secure.DEFAULT_INPUT_METHOD);
                    String enabledImes = Settings.Secure.getString(cr, Settings.Secure.ENABLED_INPUT_METHODS);
                    if (extractImePackagesFromSettings(defaultIme, enabledImes).contains(pkg)) {
                        return true;
                    }
                }
            } catch (Throwable ignored) {
            }
            try {
                PackageManager pm = ctx.getPackageManager();
                if (pm != null) {
                    Intent intent = new Intent(ACTION_INPUT_METHOD).setPackage(pkg);
                    List<ResolveInfo> services = pm.queryIntentServices(intent, 0);
                    return services != null && !services.isEmpty();
                }
            } catch (Throwable ignored) {
            }
        } finally {
            Binder.restoreCallingIdentity(origId);
        }
        return false;
    }

    interface Matcher {
        boolean matches(Object value);
    }

    static final class DynamicAllowlist extends AbstractList<String> {
        private final List<String> original;
        private final Matcher matcher;

        DynamicAllowlist(List<String> original, Matcher matcher) {
            this.original = original;
            this.matcher = matcher;
        }

        @Override
        public String get(int index) {
            return original.get(index);
        }

        @Override
        public int size() {
            return original.size();
        }

        @Override
        public boolean contains(Object o) {
            if (original.contains(o)) {
                return true;
            }
            if (!FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_SUPER_CLIPBOARD)) {
                return false;
            }
            return matcher != null && matcher.matches(o);
        }
    }
}
