package com.xiaomi.mirror.fix.traditional;

import android.app.Application;
import android.content.ContentProvider;
import android.os.Bundle;
import com.xiaomi.mirror.fix.bridge.BridgeProtocol;
import com.xiaomi.mirror.fix.bridge.VoiceAssistBridgeHandler;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

import java.lang.reflect.Method;

/**
 * 传统 Xposed API：超级小爱 (com.miui.voiceassist) Hook。
 */
public class VoiceAssistHook {

    private static final String TAG = "[MiMirrorFix-VA] ";

    public static void hook(ClassLoader cl) {
        hookBridgeProviderCall();
        hookApplicationOnCreate();
        hookConstructors(cl, VoiceAssistBridgeHandler.CLS_SUB_STORE, (obj, args) ->
                VoiceAssistBridgeHandler.onSubscriptionStoreCreated(obj));
        hookConstructors(cl, VoiceAssistBridgeHandler.CLS_PERM_STORE, (obj, args) ->
                VoiceAssistBridgeHandler.onPermissionStoreCreated(obj));
        hookConstructors(cl, VoiceAssistBridgeHandler.CLS_MANAGE_TOOL,
                VoiceAssistBridgeHandler::onManageToolCreated);
        hookForwardListener(cl);
    }

    private interface ConstructorCallback {
        void onCreated(Object instance, Object[] args);
    }

    private static void hookBridgeProviderCall() {
        try {
            XposedHelpers.findAndHookMethod(
                    ContentProvider.class,
                    "call",
                    String.class,
                    String.class,
                    Bundle.class,
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            String method = (String) param.args[0];
                            if (BridgeProtocol.CALL_METHOD_BRIDGE.equals(method)) {
                                Bundle handled = VoiceAssistBridgeHandler.handleProviderCall(
                                        (ContentProvider) param.thisObject,
                                        method,
                                        (String) param.args[1],
                                        (Bundle) param.args[2]
                                );
                                if (handled != null) {
                                    param.setResult(handled);
                                }
                            }
                        }
                    }
            );
            XposedBridge.log(TAG + "Hooked ContentProvider.call bridge in com.miui.voiceassist");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Failed to hook ContentProvider.call: " + t.getMessage());
        }
    }

    private static void hookApplicationOnCreate() {
        try {
            XposedHelpers.findAndHookMethod(Application.class, "onCreate", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.thisObject instanceof Application) {
                        VoiceAssistBridgeHandler.captureAppContext((Application) param.thisObject);
                    }
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private static void hookConstructors(ClassLoader cl, String className, ConstructorCallback callback) {
        try {
            Class<?> cls = cl.loadClass(className);
            XposedBridge.hookAllConstructors(cls, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    callback.onCreated(param.thisObject, param.args);
                }
            });
            XposedBridge.log(TAG + "Hooked constructors of " + className);
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Failed to hook constructors of " + className + ": " + t.getMessage());
        }
    }

    private static void hookForwardListener(ClassLoader cl) {
        try {
            Class<?> cls = cl.loadClass(VoiceAssistBridgeHandler.CLS_LISTENER);
            XposedHelpers.findAndHookMethod(cls, "onListenerConnected", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    VoiceAssistBridgeHandler.onForwardListenerCreated(param.thisObject);
                }
            });
            XposedBridge.log(TAG + "Hooked NotificationForwardListener.onListenerConnected");

            Method lockCheck = VoiceAssistBridgeHandler.findLockOrScreenOffCheckMethod(cls);
            if (lockCheck != null) {
                XposedBridge.hookMethod(lockCheck, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (VoiceAssistBridgeHandler.shouldBypassLockScreenRestriction()) {
                            param.setResult(true);
                        }
                    }
                });
                XposedBridge.log(TAG + "Hooked NotificationForwardListener lock-screen check: " + lockCheck.getName());
            } else {
                XposedBridge.log(TAG + "NotificationForwardListener lock-screen check method not found");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Failed to hook NotificationForwardListener: " + t.getMessage());
        }
    }
}
