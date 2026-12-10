package com.xiaomi.mirror.fix.traditional;

import android.app.Application;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.ContentProvider;
import android.content.Context;
import android.os.Bundle;
import android.service.notification.StatusBarNotification;
import com.xiaomi.mirror.fix.bridge.BridgeProtocol;
import com.xiaomi.mirror.fix.bridge.FocusIslandSyncHelper;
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
        hookSubscriptionStoreActiveRules(cl);
        hookConstructors(cl, VoiceAssistBridgeHandler.CLS_PERM_STORE, (obj, args) ->
                VoiceAssistBridgeHandler.onPermissionStoreCreated(obj));
        hookConstructors(cl, VoiceAssistBridgeHandler.CLS_MANAGE_TOOL,
                VoiceAssistBridgeHandler::onManageToolCreated);
        hookForwardListener(cl);
        hookFocusIslandSync(cl);
    }

    private static void hookSubscriptionStoreActiveRules(ClassLoader cl) {
        try {
            Class<?> storeCls = cl.loadClass(VoiceAssistBridgeHandler.CLS_SUB_STORE);
            Method getActive = VoiceAssistBridgeHandler.findGetActiveRulesMethod(storeCls);
            if (getActive != null) {
                XposedBridge.hookMethod(getActive, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        param.setResult(VoiceAssistBridgeHandler.filterActiveRulesForHook(param.getResult()));
                    }
                });
                XposedBridge.log(TAG + "Hooked NotificationSubscriptionStore.getActiveRules");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Failed to hook getActiveRules: " + t.getMessage());
        }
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

            Method onPosted = VoiceAssistBridgeHandler.findOnNotificationPostedMethod(cls);
            if (onPosted != null) {
                XposedBridge.hookMethod(onPosted, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        Object sbnObj = (param.args != null && param.args.length > 0) ? param.args[0] : null;
                        if (sbnObj instanceof StatusBarNotification) {
                            Context ctx = (param.thisObject instanceof Context)
                                    ? (Context) param.thisObject
                                    : VoiceAssistBridgeHandler.getAppContext();
                            FocusIslandSyncHelper.captureOutgoingFocus(ctx, (StatusBarNotification) sbnObj);
                            VoiceAssistBridgeHandler.noteOutgoingCandidate(ctx, (StatusBarNotification) sbnObj);
                        }
                    }
                });
                XposedBridge.log(TAG + "Hooked NotificationForwardListener.onNotificationPosted");
            } else {
                XposedBridge.log(TAG + "NotificationForwardListener.onNotificationPosted not found");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Failed to hook NotificationForwardListener: " + t.getMessage());
        }
    }

    private static int hookDeviceServiceClass(Class<?> deviceSvcCls) {
        if (deviceSvcCls == null || !VoiceAssistBridgeHandler.markDeviceServiceClassHooked(deviceSvcCls)) {
            return 0;
        }
        int sendCount = 0;
        final ThreadLocal<Object[]> pendingSendContext = new ThreadLocal<>();
        final ThreadLocal<Boolean> pendingDeferred = new ThreadLocal<>();
        for (Method sendMethod : VoiceAssistBridgeHandler.findSendMessageMethods(deviceSvcCls)) {
            XposedBridge.hookMethod(sendMethod, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    int extraIdx = VoiceAssistBridgeHandler.findNotifForwardDeviceExtraIndex(param.args);
                    if (extraIdx >= 0) {
                        String rawExtra = (String) param.args[extraIdx];
                        String updated = VoiceAssistBridgeHandler.enrichOutgoingNotifForward(rawExtra);
                        String effectiveExtra = updated != null ? updated : rawExtra;
                        if (updated != null) {
                            param.args[extraIdx] = updated;
                        }
                        Object wrapped = VoiceAssistBridgeHandler.wrapSendContinuation(
                                param.args, extraIdx, effectiveExtra);
                        if (wrapped != null && param.args.length > 0) {
                            param.args[param.args.length - 1] = wrapped;
                            pendingDeferred.set(Boolean.TRUE);
                        } else {
                            pendingDeferred.remove();
                        }
                        pendingSendContext.set(new Object[]{extraIdx, effectiveExtra});
                    } else {
                        pendingSendContext.remove();
                        pendingDeferred.remove();
                    }
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    Object[] ctx = pendingSendContext.get();
                    pendingSendContext.remove();
                    boolean deferred = Boolean.TRUE.equals(pendingDeferred.get());
                    pendingDeferred.remove();
                    if (ctx != null) {
                        int extraIdx = (Integer) ctx[0];
                        String effectiveExtra = (String) ctx[1];
                        if (deferred) {
                            if (param.getThrowable() != null) {
                                VoiceAssistBridgeHandler.recordOutgoingNotifSend(
                                        param.args, extraIdx, effectiveExtra, param.getThrowable());
                            } else if (!VoiceAssistBridgeHandler.isSuspendedResult(param.getResult())) {
                                VoiceAssistBridgeHandler.recordOutgoingFromSyncResult(
                                        param.args, extraIdx, effectiveExtra, param.getResult(), null);
                            }
                        } else {
                            VoiceAssistBridgeHandler.recordOutgoingNotifSend(
                                    param.args,
                                    extraIdx,
                                    effectiveExtra,
                                    param.getThrowable()
                            );
                        }
                    }
                }
            });
            sendCount++;
        }
        XposedBridge.log(TAG + "Hooked DeviceService.sendMessage class=" + deviceSvcCls.getName() + " count=" + sendCount);
        return sendCount;
    }

    private static void hookFocusIslandSync(ClassLoader cl) {
        VoiceAssistBridgeHandler.setDeviceServiceHookRegistrar(cls -> {
            try {
                hookDeviceServiceClass(cls);
            } catch (Throwable t) {
                XposedBridge.log(TAG + "Failed runtime hook DeviceService: " + t.getMessage());
            }
        });

        int totalSendCount = 0;
        for (String clsName : VoiceAssistBridgeHandler.CANDIDATE_DEVICE_SERVICE_IMPLS) {
            try {
                Class<?> deviceSvcCls = cl.loadClass(clsName);
                totalSendCount += hookDeviceServiceClass(deviceSvcCls);
            } catch (Throwable ignored) {
            }
        }
        if (totalSendCount == 0) {
            XposedBridge.log(TAG + "DeviceService.sendMessage not found statically; will hook lazily when resolved");
        }

        try {
            Class<?> rpcCls = cl.loadClass(VoiceAssistBridgeHandler.CLS_NOTIF_FORWARD_RPC);
            int handleCount = 0;
            for (Method handleMethod : VoiceAssistBridgeHandler.findRpcHandleMethods(rpcCls)) {
                XposedBridge.hookMethod(handleMethod, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (param.args != null && param.args.length >= 2) {
                            String fromDeviceId = param.args[0] instanceof String
                                    ? (String) param.args[0]
                                    : "";
                            Object rpcCall = param.args[1];
                            if (VoiceAssistBridgeHandler.onIncomingRpcAndCheckBlocked(fromDeviceId, rpcCall)) {
                                param.setResult(null);
                                return;
                            }
                            FocusIslandSyncHelper.captureIncomingFocus(rpcCall);
                        }
                    }
                });
                handleCount++;
            }
            XposedBridge.log(TAG + "Hooked NotifForwardRpcHandler.handle methods count=" + handleCount);
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Failed to hook NotifForwardRpcHandler.handle: " + t.getMessage());
        }

        try {
            XposedHelpers.findAndHookMethod(
                    NotificationManager.class,
                    "notify",
                    String.class,
                    int.class,
                    Notification.class,
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            if (param.args != null && param.args.length >= 3) {
                                Object tagObj = param.args[0];
                                Object notifObj = param.args[2];
                                String tag = tagObj instanceof String ? (String) tagObj : null;
                                if (notifObj instanceof Notification) {
                                    Notification notif = (Notification) notifObj;
                                    if (VoiceAssistBridgeHandler.isIncomingNotificationBlocked(tag, notif)) {
                                        param.setResult(null);
                                        return;
                                    }
                                    String renderMode = null;
                                    if (tag != null) {
                                        renderMode = FocusIslandSyncHelper.applyIncomingFocusIfMatched(
                                                VoiceAssistBridgeHandler.getAppContext(),
                                                tag,
                                                notif
                                        );
                                    }
                                    VoiceAssistBridgeHandler.recordIncomingPosted(tag, notif, renderMode);
                                }
                            }
                        }
                    }
            );
            XposedBridge.log(TAG + "Hooked NotificationManager.notify for incoming filter and focus sync");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Failed to hook NotificationManager.notify: " + t.getMessage());
        }

        try {
            XposedHelpers.findAndHookMethod(
                    NotificationManager.class,
                    "notify",
                    int.class,
                    Notification.class,
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            if (param.args != null && param.args.length >= 2 && param.args[1] instanceof Notification) {
                                Notification notif = (Notification) param.args[1];
                                if (VoiceAssistBridgeHandler.isIncomingNotificationBlocked(null, notif)) {
                                    param.setResult(null);
                                    return;
                                }
                                String renderMode = FocusIslandSyncHelper.applyIncomingFocusIfMatched(
                                        VoiceAssistBridgeHandler.getAppContext(),
                                        null,
                                        notif
                                );
                                VoiceAssistBridgeHandler.recordIncomingPosted(null, notif, renderMode);
                            }
                        }
                    }
            );
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Failed to hook NotificationManager.notify(int, Notification): " + t.getMessage());
        }
    }
}
