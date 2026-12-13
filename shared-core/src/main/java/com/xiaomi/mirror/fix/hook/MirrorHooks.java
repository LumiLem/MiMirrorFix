package com.xiaomi.mirror.fix.hook;

import android.content.ComponentName;
import android.content.ContentProvider;
import android.content.Context;
import android.content.DialogInterface;
import android.os.Bundle;
import android.os.Handler;

import com.xiaomi.mirror.fix.bridge.BridgeProtocol;
import com.xiaomi.mirror.fix.bridge.FeatureConfig;
import com.xiaomi.mirror.fix.bridge.MirrorBridgeHandler;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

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

        // 双重保险：拦截 ToSetPasswordDialog 弹窗展示 (18.06+ E4.n / 18.03+ q4.n / 旧版 m4.m)
        hookToSetPasswordDialog(backend, cl, "E4.n");
        hookToSetPasswordDialog(backend, cl, "q4.n");
        hookToSetPasswordDialog(backend, cl, "m4.m");
    }

    private static void hookToSetPasswordDialog(HookBackend backend, ClassLoader cl, String className) {
        try {
            Class<?> dialogClass = cl.loadClass(className);
            // 通过签名校验确认确为 ToSetPasswordDialog，防止误伤新版复用的 m4.m Runnable 类
            dialogClass.getDeclaredMethod("g", Context.class);
            Method showMethod = dialogClass.getDeclaredMethod("h", Context.class, DialogInterface.OnClickListener.class);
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
            backend.log("Disabled ToSetPasswordDialog (" + className + ".h/d)");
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
                return;
            }
        }
        backend.log("Failed to hook getTransitionReadyState: no matching SystemUtils variant");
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
                return;
            }
        }
        backend.log("Failed to hook SupportSubScreen: no matching variant");
    }

    private static boolean tryHookSupportSubScreenVariant(
            HookBackend backend, ClassLoader cl, String flagClsName, String listClsName, String flagMethodName) {
        try {
            Class<?> listCls = cl.loadClass(listClsName);
            Method iMethod = listCls.getDeclaredMethod("i", String.class);
            Method mMethod = listCls.getDeclaredMethod("m", Context.class);
            if (!Modifier.isStatic(iMethod.getModifiers()) || iMethod.getReturnType() != boolean.class
                    || !Modifier.isStatic(mMethod.getModifiers())) {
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

            for (Method m : listCls.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers())
                        && m.getReturnType() == boolean.class
                        && m.getParameterTypes().length == 1
                        && m.getParameterTypes()[0] == String.class) {
                    backend.hookMethod(m, subScreenTrueHook);
                    backend.log("Hooked " + listClsName + "." + m.getName() + "(String) -> true");
                }
            }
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
        // 新版 18.03+: J3.g$b.onForegroundInfoChanged
        try {
            Class<?> jbClass = cl.loadClass("J3.g$b");
            for (Method m : jbClass.getDeclaredMethods()) {
                if ("onForegroundInfoChanged".equals(m.getName())) {
                    backend.hookMethod(m, MethodHookCallback.before(param -> {
                        if (FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_FOREGROUND_COMPAT)) {
                            handleSafeForegroundInfoChangedNew(backend, cl);
                            param.setResult(null);
                        }
                    }));
                    backend.log("Hooked J3.g$b.onForegroundInfoChanged (bypassed mForegroundDisplayId)");
                    return;
                }
            }
        } catch (Throwable ignored) {
        }

        // 旧版: G3.h$b.onForegroundInfoChanged
        try {
            Class<?> hbClass = cl.loadClass("G3.h$b");
            for (Method m : hbClass.getDeclaredMethods()) {
                if ("onForegroundInfoChanged".equals(m.getName())) {
                    backend.hookMethod(m, MethodHookCallback.before(param -> {
                        if (FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_FOREGROUND_COMPAT)) {
                            handleSafeForegroundInfoChangedOld(backend, cl);
                            param.setResult(null);
                        }
                    }));
                    backend.log("Hooked G3.h$b.onForegroundInfoChanged (bypassed mForegroundDisplayId)");
                }
            }
        } catch (Throwable t) {
            backend.log("Direct hook ShareNotificationHelper failed: " + t.getMessage());
        }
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
}
