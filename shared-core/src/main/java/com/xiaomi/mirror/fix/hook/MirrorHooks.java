package com.xiaomi.mirror.fix.hook;

import android.content.ComponentName;
import android.content.ContentProvider;
import android.content.Context;
import android.content.DialogInterface;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.view.Display;

import com.xiaomi.mirror.fix.bridge.BridgeProtocol;
import com.xiaomi.mirror.fix.bridge.FeatureConfig;
import com.xiaomi.mirror.fix.bridge.MirrorBridgeHandler;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;

/**
 * 跨屏协同服务 (com.xiaomi.mirror) 统一 Hook 安装器。
 */
public final class MirrorHooks {

    private MirrorHooks() {
    }

    public static void hook(HookBackend backend, ClassLoader cl) {
        if (backend == null || cl == null) return;
        hookBridgeProviderCall(backend, cl);
        backend.runOrObserve(
                "Mirror.lockPassword",
                () -> FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_LOCK_PASSWORD),
                () -> hookLockPasswordCheck(backend, cl)
        );
        backend.runOrObserve(
                "Mirror.transitionReady",
                () -> FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_TRANSITION_READY),
                () -> hookTransitionReadyState(backend, cl)
        );
        backend.runOrObserve(
                "Mirror.supportSubScreen",
                () -> FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_SUBSCREEN_SUPPORT),
                () -> hookSupportSubScreen(backend, cl)
        );
        backend.runOrObserve(
                "Mirror.fusionCenterMacCommonPc",
                () -> FeatureConfig.isEnabled(FeatureConfig.KEY_FUSION_CENTER_MAC_COMMON_PC),
                () -> hookFusionCenterMacAndCommonPc(backend, cl)
        );
        backend.runOrObserve(
                "Mirror.pcLockscreenSubscreen",
                () -> FeatureConfig.isEnabled(FeatureConfig.KEY_PC_LOCKSCREEN_SUBSCREEN),
                () -> hookPcLockscreenSubscreen(backend, cl)
        );
        backend.runOrObserve(
                "Mirror.pcMirrorWlanConnect",
                () -> FeatureConfig.isEnabled(FeatureConfig.KEY_PC_MIRROR_WLAN_CONNECT),
                () -> hookPcMirrorWlanConnect(backend, cl)
        );
        backend.runOrObserve(
                "Mirror.disableProjectionEmbedding",
                () -> FeatureConfig.isEnabled(FeatureConfig.KEY_PC_DISABLE_PROJECTION_EMBEDDING),
                () -> hookDisableProjectionEmbedding(backend, cl)
        );
        backend.runOrObserve(
                "Mirror.unlimitScreenCount",
                () -> FeatureConfig.isEnabled(FeatureConfig.KEY_PC_UNLIMIT_SCREEN_COUNT),
                () -> hookUnlimitScreenCount(backend, cl)
        );
        backend.runOrObserve(
                "Mirror.bypassAppLock",
                () -> FeatureConfig.isEnabled(FeatureConfig.KEY_PC_BYPASS_APPLOCK),
                () -> hookBypassAppLock(backend, cl)
        );
        backend.runOrObserve(
                "Mirror.bypassPrivacyBlock",
                () -> FeatureConfig.isEnabled(FeatureConfig.KEY_PC_BYPASS_PRIVACY_BLOCK),
                () -> hookBypassPrivacyBlock(backend, cl)
        );
        hookForegroundInfoCompat(backend, cl);
    }

    private static void hookBridgeProviderCall(HookBackend backend, ClassLoader cl) {
        MethodHookCallback providerCallback = new MethodHookCallback() {
            @Override
            public void before(HookParam param) {
                String method = (String) param.getArg(0);
                ContentProvider provider = (ContentProvider) param.getThisObject();
                String arg = (String) param.getArg(1);
                Bundle extras = (Bundle) param.getArg(2);
                if (BridgeProtocol.CALL_METHOD_BRIDGE.equals(method)) {
                    Bundle handled = MirrorBridgeHandler.handleProviderCall(provider, method, arg, extras);
                    if (handled != null) {
                        param.setResult(handled);
                        return;
                    }
                }
                Bundle beforeHandled = MirrorBridgeHandler.handleBeforeProviderCall(provider, method, arg, extras);
                if (beforeHandled != null) {
                    param.setResult(beforeHandled);
                }
            }

            @Override
            public void after(HookParam param) {
                String method = (String) param.getArg(0);
                Bundle override = MirrorBridgeHandler.handleAfterProviderCall(
                        (ContentProvider) param.getThisObject(),
                        method,
                        (Bundle) param.getArg(2),
                        (Bundle) param.getResult()
                );
                if (override != null) {
                    param.setResult(override);
                }
            }
        };
        try {
            Method callMethod = ContentProvider.class.getDeclaredMethod(
                    "call", String.class, String.class, Bundle.class
            );
            backend.hookMethod(callMethod, providerCallback);
            backend.log("Hooked ContentProvider.call bridge in com.xiaomi.mirror");
        } catch (Throwable t) {
            backend.log("Failed to hook ContentProvider.call in mirror: " + t.getMessage());
        }
        try {
            Class<?> callProviderCls = cl.loadClass("com.xiaomi.mirror.provider.CallProvider");
            Method overrideCall = callProviderCls.getDeclaredMethod(
                    "call", String.class, String.class, Bundle.class
            );
            backend.hookMethod(overrideCall, providerCallback);
            backend.log("Hooked CallProvider.call in com.xiaomi.mirror");
        } catch (Throwable ignored) {
        }
    }

    /**
     * 1. 解决“请先设置锁屏密码”误判问题
     * 新版 (18.03+) 为 com.xiaomi.mirror.trust.U0.S() / N() 及弹窗 q4.n；
     * 旧版为 com.xiaomi.mirror.trust.y.P() / K() 及弹窗 m4.m。
     * 注意在新版 APK 中旧混淆类名 (trust.y / m4.m) 被复用于其它不相关类，需先校验方法签名再 Hook。
     */
    private static void hookLockPasswordCheck(HookBackend backend, ClassLoader cl) {
        boolean hookedTrust = false;

        // 18.03+ 新版 RemoteTrustManager: com.xiaomi.mirror.trust.U0
        try {
            Class<?> u0Class = cl.loadClass("com.xiaomi.mirror.trust.U0");
            Method methodS = u0Class.getDeclaredMethod("S");
            Method methodN = u0Class.getDeclaredMethod("N");
            Method methodE = u0Class.getDeclaredMethod("E");
            if (methodS.getReturnType() == boolean.class
                    && methodN.getReturnType() == boolean.class
                    && Modifier.isStatic(methodE.getModifiers())
                    && methodE.getReturnType() == u0Class) {
                MethodHookCallback returnFalseIfEnabled = MethodHookCallback.before(param -> {
                    if (FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_LOCK_PASSWORD)) {
                        param.setResult(false);
                    }
                });
                backend.hookMethod(methodS, returnFalseIfEnabled);
                backend.hookMethod(methodN, returnFalseIfEnabled);
                hookedTrust = true;
                backend.log("Hooked com.xiaomi.mirror.trust.U0 S() & N() -> false");
            }
        } catch (Throwable ignored) {
        }

        // 旧版 RemoteTrustManager: com.xiaomi.mirror.trust.y (校验存在无参 boolean P() 与 K() 时才生效)
        if (!hookedTrust) {
            try {
                Class<?> trustClass = cl.loadClass("com.xiaomi.mirror.trust.y");
                Method methodP = trustClass.getDeclaredMethod("P");
                Method methodK = trustClass.getDeclaredMethod("K");
                if (methodP.getReturnType() == boolean.class && methodK.getReturnType() == boolean.class) {
                    MethodHookCallback returnFalseIfEnabled = MethodHookCallback.before(param -> {
                        if (FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_LOCK_PASSWORD)) {
                            param.setResult(false);
                        }
                    });
                    backend.hookMethod(methodP, returnFalseIfEnabled);
                    backend.hookMethod(methodK, returnFalseIfEnabled);
                    backend.log("Hooked com.xiaomi.mirror.trust.y P() & K() -> false");
                }
            } catch (Throwable t) {
                backend.log("Failed to hook RemoteTrustManager lock check: " + t.getMessage());
            }
        }

        // 双重保险：拦截 ToSetPasswordDialog 弹窗展示 (18.06+ E4.n / 18.03+ q4.n / 旧版 m4.m 或动态解析)
        Class<?> dialogClass = ObfuscatedClassResolver.resolveClass(
                cl,
                BridgeProtocol.MIRROR_PACKAGE,
                "to_set_password_dialog",
                new String[]{"E4.n", "q4.n", "m4.m"},
                ObfuscatedClassResolver::isShortObfuscatedClassName,
                cls -> hasSingleContextMethod(cls) && findToSetPasswordShowMethod(cls) != null
        );
        if (dialogClass != null) {
            hookToSetPasswordDialog(backend, dialogClass);
        }
    }

    private static boolean hasSingleContextMethod(Class<?> cls) {
        for (Method m : cls.getDeclaredMethods()) {
            Class<?>[] params = m.getParameterTypes();
            if (params.length == 1 && params[0] == Context.class) {
                return true;
            }
        }
        return false;
    }

    private static Method findToSetPasswordShowMethod(Class<?> cls) {
        try {
            return cls.getDeclaredMethod("h", Context.class, DialogInterface.OnClickListener.class);
        } catch (NoSuchMethodException ignored) {
        }
        for (Method m : cls.getDeclaredMethods()) {
            Class<?>[] params = m.getParameterTypes();
            if (params.length == 2
                    && params[0] == Context.class
                    && params[1] == DialogInterface.OnClickListener.class) {
                return m;
            }
        }
        return null;
    }

    private static void hookToSetPasswordDialog(HookBackend backend, Class<?> dialogClass) {
        try {
            Method showMethod = findToSetPasswordShowMethod(dialogClass);
            if (showMethod == null) return;
            MethodHookCallback doNothingIfEnabled = MethodHookCallback.before(param -> {
                if (FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_LOCK_PASSWORD)) {
                    param.setResult(null);
                }
            });
            backend.hookMethod(showMethod, doNothingIfEnabled);

            for (Method m : dialogClass.getDeclaredMethods()) {
                if ("d".equals(m.getName()) && m.getReturnType() == void.class) {
                    backend.hookMethod(m, doNothingIfEnabled);
                }
            }
            backend.log("Disabled ToSetPasswordDialog (" + dialogClass.getName() + "." + showMethod.getName() + "/d)");
        } catch (Throwable ignored) {
        }
    }

    /**
     * 2. 解决旧系统缺失 IWindowManager.getTransitionReadyState 导致的死循环
     * 新版 (18.03+) 为 s4.t0.P()；旧版为 o4.u0.O()。
     * 校验类中同时存在 getTopActivity(int) -> ComponentName 以精确定位 SystemUtils 类。
     */
    private static void hookTransitionReadyState(HookBackend backend, ClassLoader cl) {
        String[][] variants = new String[][]{
                {"G4.x0", "M", "P"}, // 18.06+
                {"s4.t0", "M", "P"}, // 18.03+
                {"o4.u0", "L", "O"}, // 旧版
        };
        for (String[] v : variants) {
            if (tryHookTransitionReadyVariant(backend, cl, v[0], v[1], v[2])) {
                ObfuscatedClassResolver.remember(BridgeProtocol.MIRROR_PACKAGE, "system_utils_ready", v[0]);
                return;
            }
        }
        Class<?> resolved = ObfuscatedClassResolver.resolveClass(
                cl,
                BridgeProtocol.MIRROR_PACKAGE,
                "system_utils_ready",
                null,
                ObfuscatedClassResolver::isShortObfuscatedClassName,
                cls -> hasStaticTopActivityMethod(cls) && findTransitionReadyCandidateMethod(cls) != null
        );
        if (resolved != null) {
            Method readyMethod = findTransitionReadyCandidateMethod(resolved);
            if (readyMethod != null) {
                backend.hookMethod(readyMethod, MethodHookCallback.before(param -> {
                    if (FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_TRANSITION_READY)) {
                        param.setResult(true);
                    }
                }));
                backend.log("Hooked " + resolved.getName() + "." + readyMethod.getName() + "() -> true (dynamic)");
                return;
            }
        }
        backend.log("Failed to hook getTransitionReadyState: no matching SystemUtils variant");
    }

    private static boolean hasStaticTopActivityMethod(Class<?> cls) {
        for (Method m : cls.getDeclaredMethods()) {
            Class<?>[] params = m.getParameterTypes();
            if (Modifier.isStatic(m.getModifiers())
                    && m.getReturnType() == ComponentName.class
                    && params.length == 1
                    && params[0] == int.class) {
                return true;
            }
        }
        return false;
    }

    private static Method findTransitionReadyCandidateMethod(Class<?> cls) {
        for (String name : new String[]{"P", "O"}) {
            try {
                Method m = cls.getDeclaredMethod(name);
                if (Modifier.isStatic(m.getModifiers()) && m.getReturnType() == boolean.class) {
                    return m;
                }
            } catch (NoSuchMethodException ignored) {
            }
        }
        return null;
    }

    private static boolean tryHookTransitionReadyVariant(
            HookBackend backend, ClassLoader cl, String clsName, String topMethod, String readyMethod) {
        try {
            Class<?> cls = cl.loadClass(clsName);
            cls.getDeclaredMethod(topMethod, int.class);
            Method method = cls.getDeclaredMethod(readyMethod);
            if (Modifier.isStatic(method.getModifiers()) && method.getReturnType() == boolean.class) {
                backend.hookMethod(method, MethodHookCallback.before(param -> {
                    if (FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_TRANSITION_READY)) {
                        param.setResult(true);
                    }
                }));
                backend.log("Hooked " + clsName + "." + readyMethod + "() -> true");
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /**
     * 3. 解决“openAppScreen fail, is not SupportSubScreen”导致跨屏从小窗连接后消失的问题
     * 18.06+ 为 n4.c.p() & p4.d；18.03+ 为 Z3.c.p() & b4.d；旧版为 W3.c.o() & Y3.d。
     * 注意新版中旧混淆类名被复用为其它类，通过校验静态方法签名避免误伤。
     */
    private static void hookSupportSubScreen(HookBackend backend, ClassLoader cl) {
        String[][] variants = new String[][]{
                {"n4.c", "p4.d", "p"}, // 18.06+
                {"Z3.c", "b4.d", "p"}, // 18.03+
                {"W3.c", "Y3.d", "o"}, // 旧版
        };
        for (String[] v : variants) {
            if (tryHookSupportSubScreenVariant(backend, cl, v[0], v[1], v[2])) {
                ObfuscatedClassResolver.remember(BridgeProtocol.MIRROR_PACKAGE, "subscreen_whitelist", v[1]);
                return;
            }
        }
        Class<?> resolvedListCls = ObfuscatedClassResolver.resolveClass(
                cl,
                BridgeProtocol.MIRROR_PACKAGE,
                "subscreen_whitelist",
                null,
                ObfuscatedClassResolver::isShortObfuscatedClassName,
                MirrorHooks::isSupportSubScreenListClass
        );
        if (resolvedListCls != null) {
            hookSupportSubScreenListClass(backend, resolvedListCls);
            return;
        }
        backend.log("Failed to hook SupportSubScreen: no matching variant");
    }

    private static boolean isSupportSubScreenListClass(Class<?> listCls) {
        try {
            Method iMethod = listCls.getDeclaredMethod("i", String.class);
            Method mMethod = listCls.getDeclaredMethod("m", Context.class);
            return Modifier.isStatic(iMethod.getModifiers())
                    && iMethod.getReturnType() == boolean.class
                    && Modifier.isStatic(mMethod.getModifiers());
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void hookSupportSubScreenListClass(HookBackend backend, Class<?> listCls) {
        MethodHookCallback subScreenTrueHook = MethodHookCallback.before(param -> {
            if (FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_SUBSCREEN_SUPPORT)) {
                param.setResult(true);
            }
        });
        for (Method m : listCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers())
                    && m.getReturnType() == boolean.class
                    && m.getParameterTypes().length == 1
                    && m.getParameterTypes()[0] == String.class) {
                backend.hookMethod(m, subScreenTrueHook);
                backend.log("Hooked " + listCls.getName() + "." + m.getName() + "(String) -> true");
            }
        }
    }

    private static boolean tryHookSupportSubScreenVariant(
            HookBackend backend, ClassLoader cl, String flagClsName, String listClsName, String flagMethodName) {
        try {
            Class<?> listCls = cl.loadClass(listClsName);
            if (!isSupportSubScreenListClass(listCls)) {
                return false;
            }
            MethodHookCallback subScreenTrueHook = MethodHookCallback.before(param -> {
                if (FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_SUBSCREEN_SUPPORT)) {
                    param.setResult(true);
                }
            });
            try {
                Class<?> flagCls = cl.loadClass(flagClsName);
                Method flagMethod = flagCls.getDeclaredMethod(flagMethodName);
                if (Modifier.isStatic(flagMethod.getModifiers()) && flagMethod.getReturnType() == boolean.class) {
                    backend.hookMethod(flagMethod, subScreenTrueHook);
                    backend.log("Hooked " + flagClsName + "." + flagMethodName + "() -> true (enable all apps subscreen)");
                }
            } catch (Throwable ignored) {
            }

            hookSupportSubScreenListClass(backend, listCls);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 4. 解决 Android 13 缺失 ForegroundInfo.mForegroundDisplayId 导致的 NoSuchFieldError 崩溃
     * 若当前系统存在 mForegroundDisplayId 字段（Android 14+ / HyperOS 2~4），直接保留原生行为不干预；
     * 仅在 Android 13 缺失该字段时拦截 ShareNotificationHelper 监听器 (新版 J3.g$b / 旧版 G3.h$b)。
     */
    private static void hookForegroundInfoCompat(HookBackend backend, ClassLoader cl) {
        try {
            Class<?> fiClass = cl.loadClass("miui.process.ForegroundInfo");
            fiClass.getField("mForegroundDisplayId");
            backend.log("ForegroundInfo.mForegroundDisplayId exists, skip Android 13 compat hook.");
            return;
        } catch (Throwable ignored) {
        }

        backend.runOrObserve(
                "Mirror.foregroundCompat",
                () -> FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_FOREGROUND_COMPAT),
                () -> installForegroundInfoCompatHooks(backend, cl)
        );
    }

    private static void installForegroundInfoCompatHooks(HookBackend backend, ClassLoader cl) {
        Class<?> listenerCls = ObfuscatedClassResolver.resolveClass(
                cl,
                BridgeProtocol.MIRROR_PACKAGE,
                "share_notif_helper_listener",
                new String[]{"J3.g$b", "G3.h$b"},
                ObfuscatedClassResolver::isShortObfuscatedInnerClassName,
                MirrorHooks::hasOnForegroundInfoChangedMethod
        );
        if (listenerCls == null) {
            backend.log("Direct hook ShareNotificationHelper failed: no matching class");
            return;
        }
        String clsName = listenerCls.getName();
        for (Method m : listenerCls.getDeclaredMethods()) {
            if ("onForegroundInfoChanged".equals(m.getName())) {
                backend.hookMethod(m, MethodHookCallback.before(param -> {
                    if (FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_FOREGROUND_COMPAT)) {
                        if ("J3.g$b".equals(clsName)) {
                            handleSafeForegroundInfoChangedNew(backend, cl);
                        } else if ("G3.h$b".equals(clsName)) {
                            handleSafeForegroundInfoChangedOld(backend, cl);
                        }
                        param.setResult(null);
                    }
                }));
                backend.log("Hooked " + clsName + ".onForegroundInfoChanged (bypassed mForegroundDisplayId)");
                return;
            }
        }
    }

    private static boolean hasOnForegroundInfoChangedMethod(Class<?> cls) {
        for (Method m : cls.getDeclaredMethods()) {
            if ("onForegroundInfoChanged".equals(m.getName())) {
                return true;
            }
        }
        return false;
    }

    private static void handleSafeForegroundInfoChangedNew(HookBackend backend, ClassLoader cl) {
        try {
            Class<?> gClass = cl.loadClass("J3.g");
            Method bMethod = gClass.getDeclaredMethod("b");
            bMethod.setAccessible(true);
            Object bObj = bMethod.invoke(null);
            if (bObj == null) {
                return;
            }

            Method dMethod = bObj.getClass().getMethod("d");
            int displayId = (Integer) dMethod.invoke(bObj);

            Class<?> t0Class = cl.loadClass("s4.t0");
            Method mMethod = t0Class.getDeclaredMethod("M", int.class);
            mMethod.setAccessible(true);
            ComponentName topActivity = (ComponentName) mMethod.invoke(null, displayId);

            ComponentName videoInvite = new ComponentName(
                    "com.tencent.mobileqq", "com.tencent.av.ui.VideoInviteActivity"
            );
            if (videoInvite.equals(topActivity)) {
                Class<?> mirrorClass = cl.loadClass("com.xiaomi.mirror.Mirror");
                Method fMethod = mirrorClass.getDeclaredMethod("F");
                fMethod.setAccessible(true);
                Handler handler = (Handler) fMethod.invoke(null);

                Method runnableMethod = gClass.getDeclaredMethod("d");
                runnableMethod.setAccessible(true);
                Runnable runnable = (Runnable) runnableMethod.invoke(null);
                if (handler != null && runnable != null) {
                    handler.removeCallbacks(runnable);
                    handler.postDelayed(runnable, 500L);
                }
            }
        } catch (Throwable t) {
            backend.log("Error in safe onForegroundInfoChanged (new): " + t.getMessage());
        }
    }

    private static void handleSafeForegroundInfoChangedOld(HookBackend backend, ClassLoader cl) {
        try {
            Class<?> hClass = cl.loadClass("G3.h");
            Method cMethod = hClass.getDeclaredMethod("c");
            cMethod.setAccessible(true);
            Object y = cMethod.invoke(null);
            if (y == null) {
                return;
            }

            Method eMethod = y.getClass().getMethod("e");
            int displayId = (Integer) eMethod.invoke(y);

            Class<?> u0Class = cl.loadClass("o4.u0");
            Method lMethod = u0Class.getDeclaredMethod("L", int.class);
            lMethod.setAccessible(true);
            ComponentName topActivity = (ComponentName) lMethod.invoke(null, displayId);

            ComponentName videoInvite = new ComponentName(
                    "com.tencent.mobileqq", "com.tencent.av.ui.VideoInviteActivity"
            );
            if (videoInvite.equals(topActivity)) {
                Class<?> mirrorClass = cl.loadClass("com.xiaomi.mirror.Mirror");
                Method zMethod = null;
                for (Method zm : mirrorClass.getDeclaredMethods()) {
                    if ("z".equals(zm.getName()) && zm.getParameterTypes().length == 0 && Modifier.isStatic(zm.getModifiers())) {
                        zMethod = zm;
                        break;
                    }
                }
                if (zMethod != null) {
                    zMethod.setAccessible(true);
                    Object zObj = zMethod.invoke(null);
                    if (zObj != null) {
                        for (Method am : mirrorClass.getDeclaredMethods()) {
                            if ("A".equals(am.getName()) && am.getParameterTypes().length == 1 && Modifier.isStatic(am.getModifiers())) {
                                am.setAccessible(true);
                                am.invoke(null, zObj);
                                break;
                            }
                        }
                    }
                }
            }
        } catch (Throwable t) {
            backend.log("Error in safe onForegroundInfoChanged (old): " + t.getMessage());
        }
    }

    /**
     * 5. 让 Mac (13..=17) 与其他 Windows 电脑 (21 / CommonPc) 显示在手机融合设备中心。
     */
    private static void hookFusionCenterMacAndCommonPc(HookBackend backend, ClassLoader cl) {
        final Class<?> trustedCls;
        final Class<?> remoteInfoCls;
        final Class<?> bizServiceCls;
        try {
            trustedCls = cl.loadClass("com.xiaomi.continuity.networking.TrustedDeviceInfo");
            remoteInfoCls = cl.loadClass("com.xiaomi.mirror.RemoteDeviceInfo");
            bizServiceCls = cl.loadClass("com.xiaomi.continuity.networking.BusinessServiceInfo");
        } catch (Throwable t) {
            backend.log("Skip fusionCenterMacCommonPc: missing base class " + t.getMessage());
            return;
        }

        // 5a. DeviceCenterUtils.f(int) -> String: map 13..17 -> "Mac", 21 -> "CommonPc"
        Class<?> dcuCls = ObfuscatedClassResolver.resolveClass(
                cl,
                BridgeProtocol.MIRROR_PACKAGE,
                "device_center_utils",
                new String[]{"G4.i", "s4.i", "o4.i"},
                ObfuscatedClassResolver::isShortObfuscatedClassName,
                cls -> findStaticMethod(cls, void.class, trustedCls) != null
                        && findStaticMethod(cls, void.class, String.class, trustedCls) != null
                        && findStaticMethod(cls, String.class, int.class) != null
        );
        if (dcuCls != null) {
            Method mapTypeMethod = findStaticMethod(dcuCls, String.class, int.class);
            if (mapTypeMethod != null) {
                backend.hookMethod(mapTypeMethod, MethodHookCallback.after(param -> {
                    if (!FeatureConfig.isEnabled(FeatureConfig.KEY_FUSION_CENTER_MAC_COMMON_PC)) {
                        return;
                    }
                    Object arg0 = param.getArg(0);
                    if (arg0 instanceof Number) {
                        String orig = param.getResult() instanceof String ? (String) param.getResult() : null;
                        String mapped = MirrorDeviceCompatHelper.mapFusionDeviceType(((Number) arg0).intValue(), orig);
                        if (mapped != null && !mapped.equals(orig)) {
                            param.setResult(mapped);
                        }
                    }
                }));
                backend.log("Hooked DeviceCenterUtils type map: " + dcuCls.getName() + "." + mapTypeMethod.getName());
            }
            Method notifyDeviceMethod = findStaticMethod(dcuCls, void.class, trustedCls);
            if (notifyDeviceMethod != null) {
                backend.hookMethod(notifyDeviceMethod, MethodHookCallback.before(param ->
                        MirrorDeviceCompatHelper.trackDevice(param.getArg(0))));
            }
        } else {
            backend.log("fusionCenterMacCommonPc: DeviceCenterUtils not resolved");
        }

        // 5b. LyraUtils: buildRemoteDeviceInfo (V0/L0) + isRemoteNeedReport (F0/w0/r0) + notifyStatus (n/l)
        Class<?> lyraCls = ObfuscatedClassResolver.resolveClass(
                cl,
                BridgeProtocol.MIRROR_PACKAGE,
                "lyra_utils",
                new String[]{"K3.C", "A3.B", "x3.z"},
                ObfuscatedClassResolver::isShortObfuscatedClassName,
                cls -> findStaticMethod(cls, remoteInfoCls, trustedCls, boolean.class) != null
                        && findStaticMethod(cls, void.class, trustedCls, boolean.class) != null
        );
        Method lyraNotifyStatusMethod = null;
        Method lyraBuildRemoteDeviceMethod = null;
        Method fusionLookupMethod = null;
        if (lyraCls != null) {
            lyraNotifyStatusMethod = findStaticMethod(lyraCls, void.class, trustedCls, boolean.class);
            if (lyraNotifyStatusMethod != null) {
                lyraNotifyStatusMethod.setAccessible(true);
                backend.hookMethod(lyraNotifyStatusMethod, MethodHookCallback.before(param -> {
                    if (Boolean.TRUE.equals(param.getArg(1))) {
                        MirrorDeviceCompatHelper.trackDevice(param.getArg(0));
                    }
                }));
            }
            lyraBuildRemoteDeviceMethod = findStaticMethod(lyraCls, remoteInfoCls, trustedCls, boolean.class);
            if (lyraBuildRemoteDeviceMethod != null) {
                lyraBuildRemoteDeviceMethod.setAccessible(true);
                backend.log("Resolved LyraUtils.buildRemoteDeviceInfo: "
                        + lyraCls.getName() + "." + lyraBuildRemoteDeviceMethod.getName());
            }

            // FusionUtils.i(String) -> TrustedDeviceInfo fallback lookup (G4.C / s4.A / o4.A)
            Class<?> fusionCls = ObfuscatedClassResolver.resolveClass(
                    cl,
                    BridgeProtocol.MIRROR_PACKAGE,
                    "fusion_utils_lookup",
                    new String[]{"G4.C", "s4.A", "o4.A"},
                    ObfuscatedClassResolver::isShortObfuscatedClassName,
                    cls -> findStaticMethod(cls, trustedCls, String.class) != null
                            && countStaticMethods(cls, boolean.class, String.class) >= 3
            );
            if (fusionCls != null) {
                fusionLookupMethod = findStaticMethod(fusionCls, trustedCls, String.class);
                if (fusionLookupMethod != null) {
                    fusionLookupMethod.setAccessible(true);
                    backend.log("Resolved FusionUtils lookup: "
                            + fusionCls.getName() + "." + fusionLookupMethod.getName());
                }
            }
            final Method fFusionLookup = fusionLookupMethod;

            // Dynamic RemoteDeviceStatusManager (K3.P / A3.O) to preserve status-bit checks in isRemoteNeedReport
            Object statusMgrObj = null;
            Method statusCheckMethod = null;
            String lyraName = lyraCls.getName();
            int lyraDot = lyraName.indexOf('.');
            final String lyraPkgPrefix = lyraDot > 0 ? lyraName.substring(0, lyraDot + 1) : "";
            Class<?> statusCls = ObfuscatedClassResolver.resolveClass(
                    cl,
                    BridgeProtocol.MIRROR_PACKAGE,
                    "remote_device_status_mgr",
                    new String[]{"K3.P", "A3.O"},
                    name -> name != null && name.startsWith(lyraPkgPrefix) && name.indexOf('$') < 0,
                    cls -> findStaticMethod(cls, cls) != null
                            && findInstanceMethod(cls, boolean.class, String.class, int.class) != null
                            && findInstanceMethod(cls, void.class, String.class, IBinder.class) != null
            );
            if (statusCls != null) {
                try {
                    Method getInst = findStaticMethod(statusCls, statusCls);
                    Method checkBit = findInstanceMethod(statusCls, boolean.class, String.class, int.class);
                    if (getInst != null && checkBit != null) {
                        getInst.setAccessible(true);
                        checkBit.setAccessible(true);
                        statusMgrObj = getInst.invoke(null);
                        statusCheckMethod = checkBit;
                        backend.log("Resolved RemoteDeviceStatusManager: "
                                + statusCls.getName() + "." + checkBit.getName());
                    }
                } catch (Throwable ignored) {
                }
            }
            final Object fStatusMgr = statusMgrObj;
            final Method fStatusCheck = statusCheckMethod;

            Method needReportMethod = findIsRemoteNeedReportMethod(cl, lyraCls);
            if (needReportMethod != null) {
                backend.hookMethod(needReportMethod, MethodHookCallback.after(param -> {
                    if (!FeatureConfig.isEnabled(FeatureConfig.KEY_FUSION_CENTER_MAC_COMMON_PC)) {
                        return;
                    }
                    if (!Boolean.FALSE.equals(param.getResult())) {
                        return;
                    }
                    String deviceId = param.getArg(0) instanceof String ? (String) param.getArg(0) : null;
                    Object tracked = resolveTrackedDevice(deviceId, fFusionLookup);
                    if (tracked == null) {
                        return;
                    }
                    int devType = MirrorDeviceCompatHelper.readTrustedDeviceType(tracked);
                    if (!MirrorDeviceCompatHelper.isMacOrCommonPc(devType)) {
                        return;
                    }
                    if (fStatusMgr != null && fStatusCheck != null) {
                        try {
                            boolean bit0 = Boolean.TRUE.equals(fStatusCheck.invoke(fStatusMgr, deviceId, 0));
                            boolean bit3 = Boolean.TRUE.equals(fStatusCheck.invoke(fStatusMgr, deviceId, 3));
                            if (!bit0 || !bit3) {
                                return;
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                    param.setResult(true);
                }));
                backend.log("Hooked LyraUtils.isRemoteNeedReport: "
                        + lyraCls.getName() + "." + needReportMethod.getName());
            } else {
                backend.log("fusionCenterMacCommonPc: isRemoteNeedReport not found on " + lyraCls.getName());
            }
        } else {
            backend.log("fusionCenterMacCommonPc: LyraUtils not resolved");
        }

        // 5c. CastBusinessWrapper listener (S2.d$b / Q2.d$b / N2.d$b): track devices & report Mac/CommonPc online
        final Method fLyraNotify = lyraNotifyStatusMethod;
        final Method fFusionLookup = fusionLookupMethod;
        Class<?> castListenerCls = ObfuscatedClassResolver.resolveClass(
                cl,
                BridgeProtocol.MIRROR_PACKAGE,
                "cast_business_listener_v2",
                new String[]{"S2.d$b", "Q2.d$b", "N2.d$b"},
                ObfuscatedClassResolver::isShortObfuscatedInnerClassName,
                cls -> isCastBusinessWrapperListener(cl, cls, bizServiceCls, trustedCls)
        );
        if (castListenerCls != null) {
            for (Method m : castListenerCls.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) {
                    continue;
                }
                Class<?>[] params = m.getParameterTypes();
                if (params.length == 2 && params[0] == bizServiceCls && params[1] == trustedCls) {
                    backend.hookMethod(m, new MethodHookCallback() {
                        @Override
                        public void before(HookParam param) {
                            MirrorDeviceCompatHelper.trackDevice(param.getArg(1));
                        }

                        @Override
                        public void after(HookParam param) {
                            Object td = param.getArg(1);
                            MirrorDeviceCompatHelper.trackDevice(td);
                            if (!FeatureConfig.isEnabled(FeatureConfig.KEY_FUSION_CENTER_MAC_COMMON_PC)) {
                                return;
                            }
                            if (fLyraNotify == null || td == null) {
                                return;
                            }
                            int devType = MirrorDeviceCompatHelper.readTrustedDeviceType(td);
                            if (MirrorDeviceCompatHelper.isMacOrCommonPc(devType)) {
                                try {
                                    fLyraNotify.invoke(null, td, Boolean.TRUE);
                                } catch (Throwable t) {
                                    backend.log("Failed to report Mac/CommonPc online: " + t.getMessage());
                                }
                            }
                        }
                    });
                    backend.log("Hooked CastBusinessWrapper listener: "
                            + castListenerCls.getName() + "." + m.getName());
                } else if (params.length == 3
                        && params[0] == bizServiceCls
                        && params[1] == trustedCls
                        && params[2] == int.class) {
                    backend.hookMethod(m, MethodHookCallback.after(param ->
                            MirrorDeviceCompatHelper.untrackDevice(param.getArg(1))));
                    backend.log("Hooked CastBusinessWrapper offline: "
                            + castListenerCls.getName() + "." + m.getName());
                }
            }
        } else {
            backend.log("fusionCenterMacCommonPc: CastBusinessWrapper listener not resolved");
        }

        // 5d. SynergySdkHelper.R(String) -> RemoteDeviceInfo: stop dropping CommonPc (21)
        final Method fLyraBuild = lyraBuildRemoteDeviceMethod;
        Class<?> helperCls = ObfuscatedClassResolver.resolveClass(
                cl,
                BridgeProtocol.MIRROR_PACKAGE,
                "synergy_sdk_helper",
                new String[]{"com.xiaomi.mirror.q0", "com.xiaomi.mirror.k0", "com.xiaomi.mirror.e0"},
                name -> name != null && name.startsWith("com.xiaomi.mirror.") && name.indexOf('$') < 0,
                cls -> findInstanceMethod(cls, remoteInfoCls, String.class) != null
                        && findInstanceMethod(cls, ArrayList.class, String.class, String.class) != null
        );
        if (helperCls != null && fLyraBuild != null) {
            Method queryOne = findInstanceMethod(helperCls, remoteInfoCls, String.class);
            if (queryOne != null) {
                backend.hookMethod(queryOne, MethodHookCallback.after(param -> {
                    if (!FeatureConfig.isEnabled(FeatureConfig.KEY_FUSION_CENTER_MAC_COMMON_PC)) {
                        return;
                    }
                    if (param.getResult() != null) {
                        return;
                    }
                    String deviceId = param.getArg(0) instanceof String ? (String) param.getArg(0) : null;
                    Object tracked = resolveTrackedDevice(deviceId, fFusionLookup);
                    if (tracked == null) {
                        return;
                    }
                    int devType = MirrorDeviceCompatHelper.readTrustedDeviceType(tracked);
                    if (MirrorDeviceCompatHelper.isCommonPcDeviceType(devType)) {
                        try {
                            Object rebuilt = fLyraBuild.invoke(null, tracked, Boolean.FALSE);
                            if (rebuilt != null) {
                                param.setResult(rebuilt);
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                }));
                backend.log("Hooked SynergySdkHelper.queryRemoteDevice: "
                        + helperCls.getName() + "." + queryOne.getName());
            }
        } else {
            backend.log("fusionCenterMacCommonPc: SynergySdkHelper not resolved");
        }
    }

    private static Object resolveTrackedDevice(String deviceId, Method fusionLookupMethod) {
        if (deviceId == null || deviceId.isEmpty()) {
            return null;
        }
        Object tracked = MirrorDeviceCompatHelper.getTrackedDevice(deviceId);
        if (tracked != null) {
            return tracked;
        }
        if (fusionLookupMethod != null) {
            try {
                Object lookedUp = fusionLookupMethod.invoke(null, deviceId);
                if (lookedUp != null) {
                    MirrorDeviceCompatHelper.trackDevice(lookedUp);
                    return lookedUp;
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static Method findIsRemoteNeedReportMethod(ClassLoader cl, Class<?> lyraCls) {
        String name = lyraCls.getName();
        String[] knownNames;
        if ("K3.C".equals(name)) {
            knownNames = new String[]{"F0", "w0", "r0"};
        } else if ("A3.B".equals(name)) {
            knownNames = new String[]{"w0", "F0", "r0"};
        } else if ("x3.z".equals(name)) {
            knownNames = new String[]{"r0", "F0", "w0"};
        } else {
            knownNames = new String[]{"F0", "w0", "r0"};
        }
        return ObfuscatedClassResolver.resolveStaticMethodByString(
                cl,
                BridgeProtocol.MIRROR_PACKAGE,
                "lyra_is_remote_need_report_method",
                lyraCls,
                knownNames,
                "isRemoteNeedReport ignore ",
                boolean.class,
                String.class
        );
    }

    private static boolean isCastBusinessWrapperListener(
            ClassLoader cl, Class<?> cls, Class<?> bizServiceCls, Class<?> trustedCls) {
        if (!hasInstanceMethod(cls, void.class, bizServiceCls, trustedCls)
                || !hasInstanceMethod(cls, void.class, bizServiceCls, trustedCls, int.class)
                || hasDeclaredMethodNamed(cls, "getFeatures")) {
            return false;
        }
        String name = cls.getName();
        int dollar = name.indexOf('$');
        if (dollar <= 0) {
            return false;
        }
        try {
            Class<?> outerCls = cl.loadClass(name.substring(0, dollar));
            return countInstanceMethods(outerCls, void.class, trustedCls) >= 2
                    && hasInstanceMethod(outerCls, void.class, String.class, byte[].class);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 6. 让 Windows PC (4 / 21) 在锁屏状态下打开独立应用时也附加 0x1800
     *    (VIRTUAL_DISPLAY_FLAG_OWN_DISPLAY_GROUP | VIRTUAL_DISPLAY_FLAG_ALWAYS_UNLOCKED)。
     */
    private static void hookPcLockscreenSubscreen(HookBackend backend, ClassLoader cl) {
        Class<?> displayCls = ObfuscatedClassResolver.resolveClass(
                cl,
                BridgeProtocol.MIRROR_PACKAGE,
                "device_display",
                new String[]{"E3.A", "u3.A", "r3.A"},
                ObfuscatedClassResolver::isShortObfuscatedClassName,
                MirrorHooks::isDeviceDisplayClass
        );
        if (displayCls == null) {
            backend.log("pcLockscreenSubscreen: DeviceDisplay class not resolved");
            return;
        }
        Method flagsMethod = findDeviceDisplayFlagsMethod(displayCls);
        if (flagsMethod == null) {
            backend.log("pcLockscreenSubscreen: flags method not found on " + displayCls.getName());
            return;
        }
        backend.hookMethod(flagsMethod, MethodHookCallback.after(param -> {
            if (!FeatureConfig.isEnabled(FeatureConfig.KEY_PC_LOCKSCREEN_SUBSCREEN)) {
                return;
            }
            Object res = param.getResult();
            if (!(res instanceof Integer) || ((Integer) res) != 0) {
                return;
            }
            int powerVer = readMiuiPowerVersion();
            int updated = MirrorDeviceCompatHelper.computeLockscreenSubscreenFlags(
                    0,
                    android.os.Build.VERSION.SDK_INT,
                    powerVer
            );
            if (updated != 0) {
                param.setResult(updated);
            }
        }));
        backend.log("Hooked DeviceDisplay lockscreen flags: "
                + displayCls.getName() + "." + flagsMethod.getName());
    }

    /**
     * 7. 将手机/平板主动拉起小米电脑 (device_type=4) 时 RemoteDevicePC 的纯 Wi-Fi P2P (0x20)
     *    改为局域网 WLAN (0x80)，供不支持并发 P2P 的电脑或有线网使用。
     */
    private static void hookPcMirrorWlanConnect(HookBackend backend, ClassLoader cl) {
        final Class<?> optionsV2Cls;
        final Class<?> serviceNameCls;
        try {
            optionsV2Cls = cl.loadClass("com.xiaomi.continuity.channel.ClientChannelOptionsV2");
            serviceNameCls = cl.loadClass("com.xiaomi.continuity.ServiceName");
        } catch (Throwable t) {
            backend.log("pcMirrorWlanConnect: missing Continuity base class " + t.getMessage());
            return;
        }

        Class<?> phonePcCls = ObfuscatedClassResolver.resolveClass(
                cl,
                BridgeProtocol.MIRROR_PACKAGE,
                "remote_device_pc_phone",
                new String[]{"e3.b", "b3.b"},
                ObfuscatedClassResolver::isShortObfuscatedClassName,
                cls -> isRemoteDevicePcClass(cls, optionsV2Cls, serviceNameCls)
        );
        final Class<?> resolvedPhonePcCls = phonePcCls;
        Class<?> padPcCls = ObfuscatedClassResolver.resolveClass(
                cl,
                BridgeProtocol.MIRROR_PACKAGE,
                "remote_device_pc_pad",
                new String[]{"S2.b", "P2.b"},
                ObfuscatedClassResolver::isShortObfuscatedClassName,
                cls -> !cls.equals(resolvedPhonePcCls)
                        && isRemoteDevicePcClass(cls, optionsV2Cls, serviceNameCls)
        );

        int hookedCount = 0;
        hookedCount += hookRemoteDevicePcOptions(backend, phonePcCls, optionsV2Cls, "phone");
        hookedCount += hookRemoteDevicePcOptions(backend, padPcCls, optionsV2Cls, "pad");
        if (hookedCount == 0) {
            backend.log("pcMirrorWlanConnect: no RemoteDevicePC class resolved");
        }
    }

    private static int hookRemoteDevicePcOptions(
            HookBackend backend, Class<?> targetCls, Class<?> optionsV2Cls, String role) {
        if (targetCls == null) {
            return 0;
        }
        int hooked = 0;
        MethodHookCallback overrideCallback = MethodHookCallback.after(param -> {
            if (!FeatureConfig.isEnabled(FeatureConfig.KEY_PC_MIRROR_WLAN_CONNECT)) {
                return;
            }
            if (MirrorDeviceCompatHelper.applyPcWlanMediumOverride(param.getResult())) {
                backend.log("pcMirrorWlanConnect: overrode "
                        + targetCls.getName() + " medium 0x20 -> 0x80 (" + role + ")");
            }
        });
        for (Method m : targetCls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers())
                    && m.getParameterTypes().length == 0
                    && m.getReturnType() == optionsV2Cls) {
                backend.hookMethod(m, overrideCallback);
                backend.log("Hooked RemoteDevicePC (" + role + "): "
                        + targetCls.getName() + "." + m.getName());
                hooked++;
            }
        }
        return hooked;
    }

    /**
     * 8. 禁用投屏平行视界 / 嵌入连接上报（跳过 IMiuiEmbeddingWindow.onProjectionConnected）。
     */
    private static void hookDisableProjectionEmbedding(HookBackend backend, ClassLoader cl) {
        Class<?> helperCls = ObfuscatedClassResolver.resolveClass(
                cl,
                BridgeProtocol.MIRROR_PACKAGE,
                "embedding_projection_notifier",
                new String[]{"s4.C0"},
                ObfuscatedClassResolver::isShortObfuscatedClassName,
                cls -> findStaticMethod(cls, void.class) != null
                        && findStaticMethod(cls, void.class, boolean.class) != null
                        && findStaticMethod(cls, int.class, int.class) != null
        );
        if (helperCls == null) {
            backend.log("disableProjectionEmbedding: notifier class not resolved");
            return;
        }
        Method notifyMethod = ObfuscatedClassResolver.resolveStaticMethodByString(
                cl,
                BridgeProtocol.MIRROR_PACKAGE,
                "embedding_on_projection_connected",
                helperCls,
                new String[]{"c"},
                "onProjectionConnected",
                void.class
        );
        if (notifyMethod == null) {
            backend.log("disableProjectionEmbedding: method not found on " + helperCls.getName());
            return;
        }
        backend.hookMethod(notifyMethod, MethodHookCallback.before(param -> {
            if (FeatureConfig.isEnabled(FeatureConfig.KEY_PC_DISABLE_PROJECTION_EMBEDDING)) {
                param.setResult(null);
            }
        }));
        backend.log("Hooked embedding onProjectionConnected: "
                + helperCls.getName() + "." + notifyMethod.getName());
    }

    /**
     * 9. 解除并发副屏数量上限（将默认 2–3 路提升至 UNLIMITED_MAX_SCREEN_COUNT = 8）。
     */
    private static void hookUnlimitScreenCount(HookBackend backend, ClassLoader cl) {
        int hooked = 0;

        Class<?> dragDropCls = ObfuscatedClassResolver.resolveClass(
                cl,
                BridgeProtocol.MIRROR_PACKAGE,
                "drag_drop_screen_limit",
                new String[]{"s4.l"},
                ObfuscatedClassResolver::isShortObfuscatedClassName,
                cls -> findStaticMethod(cls, boolean.class, int.class, int.class) != null
                        && findStaticMethod(cls, boolean.class) != null
                        && countStaticMethods(cls, boolean.class, String.class) >= 2
        );
        if (dragDropCls != null) {
            Method checkLimit = ObfuscatedClassResolver.resolveStaticMethodByString(
                    cl,
                    BridgeProtocol.MIRROR_PACKAGE,
                    "drag_drop_screen_limit_method",
                    dragDropCls,
                    new String[]{"d"},
                    "remoteProduceName ",
                    boolean.class,
                    int.class,
                    int.class
            );
            if (checkLimit != null) {
                backend.hookMethod(checkLimit, MethodHookCallback.before(param -> {
                    if (!FeatureConfig.isEnabled(FeatureConfig.KEY_PC_UNLIMIT_SCREEN_COUNT)) {
                        return;
                    }
                    int currentCount = param.getArg(0) instanceof Integer ? (Integer) param.getArg(0) : 0;
                    if (MirrorDeviceCompatHelper.shouldAllowSubscreenCount(currentCount, true)) {
                        param.setResult(true);
                    }
                }));
                backend.log("Hooked subscreen limit check: "
                        + dragDropCls.getName() + "." + checkLimit.getName());
                hooked++;
            }
        }

        Class<?> screenConfigCls = ObfuscatedClassResolver.resolveClass(
                cl,
                BridgeProtocol.MIRROR_PACKAGE,
                "subscreen_max_count_config",
                new String[]{"s4.k"},
                ObfuscatedClassResolver::isShortObfuscatedClassName,
                cls -> findStaticMethod(cls, int.class) != null
                        && findStaticMethod(cls, String.class) != null
                        && findStaticMethod(cls, boolean.class, String.class, int.class) != null
                        && findStaticMethod(cls, boolean.class) != null
        );
        if (screenConfigCls != null) {
            Method maxCountMethod = findStaticMethod(screenConfigCls, int.class);
            if (maxCountMethod != null) {
                backend.hookMethod(maxCountMethod, MethodHookCallback.after(param -> {
                    if (!FeatureConfig.isEnabled(FeatureConfig.KEY_PC_UNLIMIT_SCREEN_COUNT)) {
                        return;
                    }
                    int orig = param.getResult() instanceof Integer ? (Integer) param.getResult() : 2;
                    int updated = MirrorDeviceCompatHelper.computeMaxScreenCount(orig, true);
                    if (updated != orig) {
                        param.setResult(updated);
                    }
                }));
                backend.log("Hooked subscreen max count: "
                        + screenConfigCls.getName() + "." + maxCountMethod.getName());
                hooked++;
            }
        }

        Class<?> screenMgrCls = ObfuscatedClassResolver.resolveClass(
                cl,
                BridgeProtocol.MIRROR_PACKAGE,
                "screen_manager_limits",
                new String[]{"u3.X"},
                ObfuscatedClassResolver::isShortObfuscatedClassName,
                cls -> {
                    try {
                        cls.getDeclaredConstructor(Context.class);
                    } catch (Throwable ignored) {
                        return false;
                    }
                    return hasInstanceMethod(cls, void.class, android.hardware.display.VirtualDisplay.class)
                            && hasInstanceMethod(cls, void.class, int.class, android.hardware.display.VirtualDisplay.class);
                }
        );
        if (screenMgrCls != null && FeatureConfig.isEnabled(FeatureConfig.KEY_PC_UNLIMIT_SCREEN_COUNT)) {
            int targetMax = MirrorDeviceCompatHelper.UNLIMITED_MAX_SCREEN_COUNT;
            int targetSoftMax = targetMax + 2;
            for (String fieldName : new String[]{"M", "N"}) {
                try {
                    Field f = screenMgrCls.getDeclaredField(fieldName);
                    if (Modifier.isStatic(f.getModifiers())
                            && !Modifier.isFinal(f.getModifiers())
                            && f.getType() == int.class) {
                        f.setAccessible(true);
                        int cur = f.getInt(null);
                        int target = "M".equals(fieldName) ? targetMax : targetSoftMax;
                        if (cur >= 2 && cur <= 5 && cur < target) {
                            f.setInt(null, target);
                            backend.log("Raised " + screenMgrCls.getName() + "." + fieldName
                                    + " from " + cur + " to " + target);
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        }

        if (hooked == 0) {
            backend.log("unlimitScreenCount: no limit methods resolved");
        }
    }

    /**
     * 10. 绕过独立副屏打开应用时的应用锁检查（access_control_lock_enabled）。
     */
    private static void hookBypassAppLock(HookBackend backend, ClassLoader cl) {
        Class<?> utilCls = ObfuscatedClassResolver.resolveClass(
                cl,
                BridgeProtocol.MIRROR_PACKAGE,
                "applock_check_util",
                new String[]{"s4.j"},
                ObfuscatedClassResolver::isShortObfuscatedClassName,
                cls -> findStaticMethod(cls, boolean.class, String.class) != null
                        && findStaticMethod(cls, int.class, Display.class) != null
        );
        if (utilCls == null) {
            backend.log("bypassAppLock: util class not resolved");
            return;
        }
        Method checkLockMethod = ObfuscatedClassResolver.resolveStaticMethodByString(
                cl,
                BridgeProtocol.MIRROR_PACKAGE,
                "applock_check_method",
                utilCls,
                new String[]{"H"},
                "access_control_lock_enabled",
                boolean.class,
                String.class
        );
        if (checkLockMethod == null) {
            backend.log("bypassAppLock: method not found on " + utilCls.getName());
            return;
        }
        backend.hookMethod(checkLockMethod, MethodHookCallback.before(param -> {
            if (FeatureConfig.isEnabled(FeatureConfig.KEY_PC_BYPASS_APPLOCK)) {
                param.setResult(false);
            }
        }));
        backend.log("Hooked app lock check: " + utilCls.getName() + "." + checkLockMethod.getName());
    }

    /**
     * 11. 解除隐私页键鼠拦截与主屏安全黑屏通知（仅按需开启，注意隐私风险）。
     */
    private static void hookBypassPrivacyBlock(HookBackend backend, ClassLoader cl) {
        try {
            Class<?> handlerCls = cl.loadClass("com.xiaomi.mirror.message.CommonMessageHandler");
            Method ignoreMethod = handlerCls.getDeclaredMethod("isNeedIgnoreMsg", String.class);
            backend.hookMethod(ignoreMethod, MethodHookCallback.before(param -> {
                if (FeatureConfig.isEnabled(FeatureConfig.KEY_PC_BYPASS_PRIVACY_BLOCK)) {
                    param.setResult(false);
                }
            }));
            backend.log("Hooked CommonMessageHandler.isNeedIgnoreMsg");
        } catch (Throwable t) {
            backend.log("bypassPrivacyBlock: failed to hook isNeedIgnoreMsg: " + t.getMessage());
        }

        Class<?> statusMgrCls = ObfuscatedClassResolver.resolveClass(
                cl,
                BridgeProtocol.MIRROR_PACKAGE,
                "device_status_security_mgr",
                new String[]{"t3.q"},
                ObfuscatedClassResolver::isShortObfuscatedClassName,
                cls -> {
                    try {
                        cls.getDeclaredConstructor(Context.class);
                    } catch (Throwable ignored) {
                        return false;
                    }
                    return countStaticMethods(cls, void.class, Context.class, String.class, String.class) >= 2;
                }
        );
        if (statusMgrCls != null) {
            Method sendSecurityMethod = ObfuscatedClassResolver.resolveMethodByString(
                    cl,
                    BridgeProtocol.MIRROR_PACKAGE,
                    "device_status_send_security_msg",
                    statusMgrCls,
                    new String[]{"E"},
                    "checkSendMainSecurityMsg mVirtualMainScreenIsSecure:",
                    false,
                    void.class
            );
            if (sendSecurityMethod != null) {
                backend.hookMethod(sendSecurityMethod, MethodHookCallback.before(param -> {
                    if (FeatureConfig.isEnabled(FeatureConfig.KEY_PC_BYPASS_PRIVACY_BLOCK)) {
                        param.setResult(null);
                    }
                }));
                backend.log("Hooked privacy security notify: "
                        + statusMgrCls.getName() + "." + sendSecurityMethod.getName());
            } else {
                backend.log("bypassPrivacyBlock: security notify method not found on " + statusMgrCls.getName());
            }
        } else {
            backend.log("bypassPrivacyBlock: DeviceStatusManager class not resolved");
        }
    }

    private static boolean isRemoteDevicePcClass(
            Class<?> cls, Class<?> optionsV2Cls, Class<?> serviceNameCls) {
        if (cls == null || Modifier.isAbstract(cls.getModifiers()) || Modifier.isInterface(cls.getModifiers())) {
            return false;
        }
        try {
            if (cls.getDeclaredConstructor().getParameterTypes().length != 0) {
                return false;
            }
        } catch (Throwable ignored) {
            return false;
        }
        if (findInstanceMethod(cls, optionsV2Cls) == null
                || findInstanceMethod(cls, serviceNameCls) == null
                || findInstanceMethod(cls, void.class, boolean.class, int.class) == null) {
            return false;
        }
        Method tagMethod = findInstanceMethod(cls, String.class);
        if (tagMethod == null) {
            return false;
        }
        try {
            Object instance = cls.getDeclaredConstructor().newInstance();
            tagMethod.setAccessible(true);
            return "RemoteDevicePC".equals(tagMethod.invoke(instance));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isDeviceDisplayClass(Class<?> cls) {
        if (cls == null || Modifier.isAbstract(cls.getModifiers())) {
            return false;
        }
        Class<?> sup = cls.getSuperclass();
        if (sup == null || sup == Object.class) {
            return false;
        }
        try {
            Method getScreenId = sup.getDeclaredMethod("getScreenId");
            if (getScreenId.getReturnType() != int.class) {
                return false;
            }
        } catch (Throwable ignored) {
            return false;
        }
        boolean hasVirtualDisplay = false;
        for (Method m : sup.getDeclaredMethods()) {
            Class<?>[] params = m.getParameterTypes();
            if (params.length == 1
                    && params[0] == String.class
                    && "android.hardware.display.VirtualDisplay".equals(m.getReturnType().getName())) {
                hasVirtualDisplay = true;
                break;
            }
        }
        if (!hasVirtualDisplay) {
            return false;
        }
        if ("u3.A".equals(cls.getName()) || "r3.A".equals(cls.getName())) {
            return findDeviceDisplayFlagsMethod(cls) != null;
        }
        for (Method m : cls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers())
                    && m.getParameterTypes().length == 0
                    && m.getReturnType() == String.class
                    && ("O".equals(m.getName()) || "N".equals(m.getName()))) {
                return findDeviceDisplayFlagsMethod(cls) != null;
            }
        }
        return false;
    }

    private static Method findDeviceDisplayFlagsMethod(Class<?> displayCls) {
        Class<?> sup = displayCls.getSuperclass();
        for (String name : new String[]{"D", "C"}) {
            try {
                Method m = displayCls.getDeclaredMethod(name);
                if (!Modifier.isStatic(m.getModifiers())
                        && m.getReturnType() == int.class
                        && sup != null) {
                    try {
                        Method sm = sup.getDeclaredMethod(name);
                        if (Modifier.isAbstract(sm.getModifiers()) && sm.getReturnType() == int.class) {
                            return m;
                        }
                    } catch (NoSuchMethodException ignored) {
                    }
                }
            } catch (NoSuchMethodException ignored) {
            }
        }
        if (sup != null) {
            for (Method m : displayCls.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers())
                        || m.getParameterTypes().length != 0
                        || m.getReturnType() != int.class) {
                    continue;
                }
                try {
                    Method sm = sup.getDeclaredMethod(m.getName());
                    if (Modifier.isAbstract(sm.getModifiers()) && sm.getReturnType() == int.class) {
                        return m;
                    }
                } catch (NoSuchMethodException ignored) {
                }
            }
        }
        return null;
    }

    private static int readMiuiPowerVersion() {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Method getInt = sp.getMethod("getInt", String.class, int.class);
            Object v = getInt.invoke(null, "persist.sys.miui.power.version", 0);
            return v instanceof Integer ? (Integer) v : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static Method findStaticMethod(Class<?> cls, Class<?> ret, Class<?>... params) {
        for (Method m : cls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) || m.getReturnType() != ret) {
                continue;
            }
            if (java.util.Arrays.equals(m.getParameterTypes(), params)) {
                return m;
            }
        }
        return null;
    }

    private static Method findNamedStaticMethod(Class<?> cls, String[] names, Class<?> ret, Class<?>... params) {
        for (String name : names) {
            try {
                Method m = cls.getDeclaredMethod(name, params);
                if (Modifier.isStatic(m.getModifiers()) && m.getReturnType() == ret) {
                    return m;
                }
            } catch (NoSuchMethodException ignored) {
            }
        }
        return null;
    }

    private static Method findInstanceMethod(Class<?> cls, Class<?> ret, Class<?>... params) {
        for (Method m : cls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != ret) {
                continue;
            }
            if (java.util.Arrays.equals(m.getParameterTypes(), params)) {
                return m;
            }
        }
        return null;
    }

    private static boolean hasInstanceMethod(Class<?> cls, Class<?> ret, Class<?>... params) {
        return findInstanceMethod(cls, ret, params) != null;
    }

    private static int countStaticMethods(Class<?> cls, Class<?> ret, Class<?>... params) {
        int count = 0;
        for (Method m : cls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers())
                    && m.getReturnType() == ret
                    && java.util.Arrays.equals(m.getParameterTypes(), params)) {
                count++;
            }
        }
        return count;
    }

    private static int countInstanceMethods(Class<?> cls, Class<?> ret, Class<?>... params) {
        int count = 0;
        for (Method m : cls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers())
                    && m.getReturnType() == ret
                    && java.util.Arrays.equals(m.getParameterTypes(), params)) {
                count++;
            }
        }
        return count;
    }

    private static boolean hasDeclaredMethodNamed(Class<?> cls, String name) {
        for (Method m : cls.getDeclaredMethods()) {
            if (name.equals(m.getName())) {
                return true;
            }
        }
        return false;
    }
}
