package com.xiaomi.mirror.fix.libxposed;

import android.app.Application;
import android.content.ContentProvider;
import android.os.Bundle;
import com.xiaomi.mirror.fix.bridge.BridgeProtocol;
import com.xiaomi.mirror.fix.bridge.VoiceAssistBridgeHandler;
import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/**
 * 超级小爱 (com.miui.voiceassist) Hook：
 * 1. 挂载安全 ContentProvider Bridge 响应 MiMirrorFix 的规则与设备管理请求
 * 2. 捕获 NotificationSubscriptionStore / NotificationForwardPermissionStore / ManageNotificationTool / NotificationForwardListener
 */
public class VoiceAssistHooker {

    public static void hook(XposedModule module, ClassLoader cl) {
        hookBridgeProviderCall(module);
        hookApplicationOnCreate(module);
        hookConstructors(module, cl, VoiceAssistBridgeHandler.CLS_SUB_STORE, (obj, args) ->
                VoiceAssistBridgeHandler.onSubscriptionStoreCreated(obj));
        hookConstructors(module, cl, VoiceAssistBridgeHandler.CLS_PERM_STORE, (obj, args) ->
                VoiceAssistBridgeHandler.onPermissionStoreCreated(obj));
        hookConstructors(module, cl, VoiceAssistBridgeHandler.CLS_MANAGE_TOOL,
                VoiceAssistBridgeHandler::onManageToolCreated);
        hookForwardListener(module, cl);
    }

    private interface ConstructorCallback {
        void onCreated(Object instance, Object[] args);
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
                            Bundle handled = VoiceAssistBridgeHandler.handleProviderCall(provider, method, arg, extras);
                            if (handled != null) {
                                return handled;
                            }
                        }
                        return chain.proceed();
                    });
            MainModule.log("Hooked ContentProvider.call bridge in com.miui.voiceassist");
        } catch (Throwable t) {
            MainModule.log("Failed to hook ContentProvider.call in voiceassist: " + t.getMessage());
        }
    }

    private static void hookApplicationOnCreate(XposedModule module) {
        try {
            Method onCreate = Application.class.getDeclaredMethod("onCreate");
            onCreate.setAccessible(true);
            module.hook(onCreate)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object res = chain.proceed();
                        Object app = chain.getThisObject();
                        if (app instanceof Application) {
                            VoiceAssistBridgeHandler.captureAppContext((Application) app);
                        }
                        return res;
                    });
        } catch (Throwable ignored) {
        }
    }

    private static void hookConstructors(
            XposedModule module,
            ClassLoader cl,
            String className,
            ConstructorCallback callback
    ) {
        try {
            Class<?> cls = cl.loadClass(className);
            for (Constructor<?> ctor : cls.getDeclaredConstructors()) {
                ctor.setAccessible(true);
                module.hook(ctor)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            Object res = chain.proceed();
                            Object instance = chain.getThisObject();
                            Object[] args = chain.getArgs().toArray();
                            callback.onCreated(instance, args);
                            return res;
                        });
            }
            MainModule.log("Hooked constructors of " + className);
        } catch (Throwable t) {
            MainModule.log("Failed to hook constructors of " + className + ": " + t.getMessage());
        }
    }

    private static void hookForwardListener(XposedModule module, ClassLoader cl) {
        try {
            Class<?> listenerCls = cl.loadClass(VoiceAssistBridgeHandler.CLS_LISTENER);
            Method onConnected = listenerCls.getDeclaredMethod("onListenerConnected");
            onConnected.setAccessible(true);
            module.hook(onConnected)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object res = chain.proceed();
                        VoiceAssistBridgeHandler.onForwardListenerCreated(chain.getThisObject());
                        return res;
                    });
            MainModule.log("Hooked NotificationForwardListener.onListenerConnected");

            Method lockCheck = VoiceAssistBridgeHandler.findLockOrScreenOffCheckMethod(listenerCls);
            if (lockCheck != null) {
                module.hook(lockCheck)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            if (VoiceAssistBridgeHandler.shouldBypassLockScreenRestriction()) {
                                return true;
                            }
                            return chain.proceed();
                        });
                MainModule.log("Hooked NotificationForwardListener lock-screen check: " + lockCheck.getName());
            } else {
                MainModule.log("NotificationForwardListener lock-screen check method not found");
            }
        } catch (Throwable t) {
            MainModule.log("Failed to hook NotificationForwardListener: " + t.getMessage());
        }
    }
}
