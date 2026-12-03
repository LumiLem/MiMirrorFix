package com.xiaomi.mirror.fix.libxposed;

import android.content.ComponentName;
import android.content.ContentProvider;
import android.content.Context;
import android.content.DialogInterface;
import android.os.Bundle;
import android.os.Handler;
import com.xiaomi.mirror.fix.bridge.BridgeProtocol;
import com.xiaomi.mirror.fix.bridge.FeatureConfig;
import com.xiaomi.mirror.fix.bridge.MirrorBridgeHandler;
import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

public class MirrorHooker {

    public static void hook(XposedModule module, ClassLoader cl) {
        hookBridgeProviderCall(module);
        hookLockPasswordCheck(module, cl);
        hookTransitionReadyState(module, cl);
        hookSupportSubScreen(module, cl);
        hookForegroundInfoCompat(module, cl);
    }

    private static void hookBridgeProviderCall(XposedModule module) {
        try {
            Method callMethod = ContentProvider.class.getDeclaredMethod(
                    "call", String.class, String.class, Bundle.class
            );
            callMethod.setAccessible(true);
            module.hook(callMethod)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        String method = (String) chain.getArgs().get(0);
                        if (BridgeProtocol.CALL_METHOD_BRIDGE.equals(method)) {
                            ContentProvider provider = (ContentProvider) chain.getThisObject();
                            String arg = (String) chain.getArgs().get(1);
                            Bundle extras = (Bundle) chain.getArgs().get(2);
                            Bundle handled = MirrorBridgeHandler.handleProviderCall(provider, method, arg, extras);
                            if (handled != null) {
                                return handled;
                            }
                        }
                        return chain.proceed();
                    });
            MainModule.log("Hooked ContentProvider.call bridge in com.xiaomi.mirror");
        } catch (Throwable t) {
            MainModule.log("Failed to hook ContentProvider.call in mirror: " + t.getMessage());
        }
    }

    /**
     * 1. 解决“请先设置锁屏密码”误判问题
     * 新版 (18.03+) 为 com.xiaomi.mirror.trust.U0.S() / N() 及弹窗 q4.n；
     * 旧版为 com.xiaomi.mirror.trust.y.P() / K() 及弹窗 m4.m。
     * 注意在新版 APK 中旧混淆类名 (trust.y / m4.m) 被复用于其它不相关类，需先校验方法签名再 Hook。
     */
    private static void hookLockPasswordCheck(XposedModule module, ClassLoader cl) {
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
                methodS.setAccessible(true);
                methodN.setAccessible(true);
                module.hook(methodS)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_LOCK_PASSWORD, true) ? false : chain.proceed());
                module.hook(methodN)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_LOCK_PASSWORD, true) ? false : chain.proceed());
                hookedTrust = true;
                MainModule.log("Hooked com.xiaomi.mirror.trust.U0 S() & N() -> false");
            }
        } catch (Throwable ignored) {}

        // 旧版 RemoteTrustManager: com.xiaomi.mirror.trust.y (校验存在无参 boolean P() 与 K() 时才生效)
        if (!hookedTrust) {
            try {
                Class<?> trustClass = cl.loadClass("com.xiaomi.mirror.trust.y");
                Method methodP = trustClass.getDeclaredMethod("P");
                Method methodK = trustClass.getDeclaredMethod("K");
                if (methodP.getReturnType() == boolean.class && methodK.getReturnType() == boolean.class) {
                    methodP.setAccessible(true);
                    methodK.setAccessible(true);
                    module.hook(methodP)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_LOCK_PASSWORD, true) ? false : chain.proceed());
                    module.hook(methodK)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_LOCK_PASSWORD, true) ? false : chain.proceed());
                    MainModule.log("Hooked com.xiaomi.mirror.trust.y P() & K() -> false");
                }
            } catch (Throwable t) {
                MainModule.log("Failed to hook RemoteTrustManager lock check: " + t.getMessage());
            }
        }

        // 双重保险：拦截 ToSetPasswordDialog 弹窗展示 (新版 q4.n / 旧版 m4.m)
        hookToSetPasswordDialog(module, cl, "q4.n");
        hookToSetPasswordDialog(module, cl, "m4.m");
    }

    private static void hookToSetPasswordDialog(XposedModule module, ClassLoader cl, String className) {
        try {
            Class<?> dialogClass = cl.loadClass(className);
            // 通过签名校验确认确为 ToSetPasswordDialog，防止误伤新版复用的 m4.m Runnable 类
            dialogClass.getDeclaredMethod("g", Context.class);
            Method showMethod = dialogClass.getDeclaredMethod("h", Context.class, DialogInterface.OnClickListener.class);
            showMethod.setAccessible(true);
            module.hook(showMethod)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(chain -> FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_LOCK_PASSWORD, true) ? null : chain.proceed());

            for (Method m : dialogClass.getDeclaredMethods()) {
                if ("d".equals(m.getName()) && m.getReturnType() == void.class) {
                    m.setAccessible(true);
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_LOCK_PASSWORD, true) ? null : chain.proceed());
                }
            }
            MainModule.log("Disabled ToSetPasswordDialog (" + className + ".h/d)");
        } catch (Throwable ignored) {}
    }

    /**
     * 2. 解决旧系统缺失 getTransitionReadyState 导致的死循环
     * 新版 (18.03+) 为 s4.t0.P()；旧版为 o4.u0.O()。
     * 校验类中同时存在 getTopActivity(int) -> ComponentName 以精确定位 SystemUtils 类。
     */
    private static void hookTransitionReadyState(XposedModule module, ClassLoader cl) {
        // 新版 SystemUtils: s4.t0.P()
        try {
            Class<?> cls = cl.loadClass("s4.t0");
            cls.getDeclaredMethod("M", int.class);
            Method pMethod = cls.getDeclaredMethod("P");
            if (Modifier.isStatic(pMethod.getModifiers()) && pMethod.getReturnType() == boolean.class) {
                pMethod.setAccessible(true);
                module.hook(pMethod)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_TRANSITION_READY, true) ? true : chain.proceed());
                MainModule.log("Hooked s4.t0.P() -> true");
                return;
            }
        } catch (Throwable ignored) {}

        // 旧版 SystemUtils: o4.u0.O()
        try {
            Class<?> cls = cl.loadClass("o4.u0");
            cls.getDeclaredMethod("L", int.class);
            Method oMethod = cls.getDeclaredMethod("O");
            if (Modifier.isStatic(oMethod.getModifiers()) && oMethod.getReturnType() == boolean.class) {
                oMethod.setAccessible(true);
                module.hook(oMethod)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_TRANSITION_READY, true) ? true : chain.proceed());
                MainModule.log("Hooked o4.u0.O() -> true");
                return;
            }
        } catch (Throwable t) {
            MainModule.log("Failed to hook getTransitionReadyState: " + t.getMessage());
        }
    }

    /**
     * 3. 解决“openAppScreen fail, is not SupportSubScreen”导致跨屏从小窗连接后消失的问题
     * 新版 (18.03+) 为 Z3.c.p() 与 b4.d；旧版为 W3.c.o() 与 Y3.d。
     * 注意新版中 Y3.d 与 W3.c 均被复用为其它类，通过校验静态方法签名避免误伤。
     */
    private static void hookSupportSubScreen(XposedModule module, ClassLoader cl) {
        boolean hookedNew = false;

        // 新版: Z3.c.p() & b4.d
        try {
            Class<?> z3c = cl.loadClass("Z3.c");
            Class<?> b4d = cl.loadClass("b4.d");
            Method iMethod = b4d.getDeclaredMethod("i", String.class);
            Method mMethod = b4d.getDeclaredMethod("m", Context.class);
            Method pMethod = z3c.getDeclaredMethod("p");
            if (Modifier.isStatic(pMethod.getModifiers()) && pMethod.getReturnType() == boolean.class
                    && Modifier.isStatic(iMethod.getModifiers()) && iMethod.getReturnType() == boolean.class
                    && Modifier.isStatic(mMethod.getModifiers())) {
                pMethod.setAccessible(true);
                module.hook(pMethod)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_SUBSCREEN_SUPPORT, true) ? true : chain.proceed());
                MainModule.log("Hooked Z3.c.p() -> true (enable all apps subscreen)");

                for (Method m : b4d.getDeclaredMethods()) {
                    if (Modifier.isStatic(m.getModifiers())
                            && m.getReturnType() == boolean.class
                            && m.getParameterTypes().length == 1
                            && m.getParameterTypes()[0] == String.class) {
                        m.setAccessible(true);
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept(chain -> FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_SUBSCREEN_SUPPORT, true) ? true : chain.proceed());
                        MainModule.log("Hooked b4.d." + m.getName() + "(String) -> true");
                    }
                }
                hookedNew = true;
            }
        } catch (Throwable ignored) {}

        // 旧版: W3.c.o() & Y3.d
        if (!hookedNew) {
            try {
                Class<?> y3d = cl.loadClass("Y3.d");
                Method iMethod = y3d.getDeclaredMethod("i", String.class);
                Method mMethod = y3d.getDeclaredMethod("m", Context.class);
                if (Modifier.isStatic(iMethod.getModifiers()) && iMethod.getReturnType() == boolean.class
                        && Modifier.isStatic(mMethod.getModifiers())) {
                    try {
                        Class<?> w3c = cl.loadClass("W3.c");
                        Method oMethod = w3c.getDeclaredMethod("o");
                        if (Modifier.isStatic(oMethod.getModifiers()) && oMethod.getReturnType() == boolean.class) {
                            oMethod.setAccessible(true);
                            module.hook(oMethod)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept(chain -> FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_SUBSCREEN_SUPPORT, true) ? true : chain.proceed());
                            MainModule.log("Hooked W3.c.o() -> true (enable all apps subscreen)");
                        }
                    } catch (Throwable t) {
                        MainModule.log("Failed to hook W3.c.o: " + t.getMessage());
                    }

                    for (Method m : y3d.getDeclaredMethods()) {
                        if (Modifier.isStatic(m.getModifiers())
                                && m.getReturnType() == boolean.class
                                && m.getParameterTypes().length == 1
                                && m.getParameterTypes()[0] == String.class) {
                            m.setAccessible(true);
                            module.hook(m)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept(chain -> FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_SUBSCREEN_SUPPORT, true) ? true : chain.proceed());
                            MainModule.log("Hooked Y3.d." + m.getName() + "(String) -> true");
                        }
                    }
                }
            } catch (Throwable t) {
                MainModule.log("Failed to hook Y3.d: " + t.getMessage());
            }
        }
    }

    /**
     * 4. 解决 Android 13 缺失 ForegroundInfo.mForegroundDisplayId 导致的 NoSuchFieldError 崩溃
     * 若当前系统存在 mForegroundDisplayId 字段（Android 14+ / HyperOS 2~4），直接保留原生行为不干预；
     * 仅在 Android 13 缺失该字段时拦截 ShareNotificationHelper 监听器 (新版 J3.g$b / 旧版 G3.h$b)。
     */
    private static void hookForegroundInfoCompat(XposedModule module, ClassLoader cl) {
        try {
            Class<?> fiClass = cl.loadClass("miui.process.ForegroundInfo");
            fiClass.getField("mForegroundDisplayId");
            MainModule.log("ForegroundInfo.mForegroundDisplayId exists, skip Android 13 compat hook.");
            return;
        } catch (Throwable ignored) {
            // Android 13 缺失该字段，继续安装兼容 Hook
        }

        // 新版 18.03+: J3.g$b.onForegroundInfoChanged
        try {
            Class<?> jbClass = cl.loadClass("J3.g$b");
            for (Method m : jbClass.getDeclaredMethods()) {
                if ("onForegroundInfoChanged".equals(m.getName())) {
                    m.setAccessible(true);
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            if (!FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_FOREGROUND_COMPAT, true)) {
                                return chain.proceed();
                            }
                            handleSafeForegroundInfoChangedNew(cl);
                            return null;
                        });
                    MainModule.log("Hooked J3.g$b.onForegroundInfoChanged (bypassed mForegroundDisplayId)");
                    return;
                }
            }
        } catch (Throwable ignored) {}

        // 旧版: G3.h$b.onForegroundInfoChanged
        try {
            Class<?> hbClass = cl.loadClass("G3.h$b");
            for (Method m : hbClass.getDeclaredMethods()) {
                if ("onForegroundInfoChanged".equals(m.getName())) {
                    m.setAccessible(true);
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            if (!FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_FOREGROUND_COMPAT, true)) {
                                return chain.proceed();
                            }
                            handleSafeForegroundInfoChangedOld(cl);
                            return null;
                        });
                    MainModule.log("Hooked G3.h$b.onForegroundInfoChanged (bypassed mForegroundDisplayId)");
                }
            }
        } catch (Throwable t) {
            MainModule.log("Direct hook ShareNotificationHelper failed: " + t.getMessage());
        }
    }

    private static void handleSafeForegroundInfoChangedNew(ClassLoader cl) {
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
            MainModule.log("Error in safe onForegroundInfoChanged (new): " + t.getMessage());
        }
    }

    private static void handleSafeForegroundInfoChangedOld(ClassLoader cl) {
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
            MainModule.log("Error in safe onForegroundInfoChanged (old): " + t.getMessage());
        }
    }
}
