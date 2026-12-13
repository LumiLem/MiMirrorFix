package com.xiaomi.mirror.fix.libxposed;

import android.app.Application;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ContentProvider;
import android.content.ContentResolver;
import android.content.Context;
import android.os.Bundle;
import android.service.notification.StatusBarNotification;
import com.xiaomi.mirror.fix.bridge.BridgeProtocol;
import com.xiaomi.mirror.fix.bridge.FocusIslandSyncHelper;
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
        hookSubscriptionStoreActiveRules(module, cl);
        hookConstructors(module, cl, VoiceAssistBridgeHandler.CLS_PERM_STORE, (obj, args) ->
                VoiceAssistBridgeHandler.onPermissionStoreCreated(obj));
        hookConstructors(module, cl, VoiceAssistBridgeHandler.CLS_MANAGE_TOOL,
                VoiceAssistBridgeHandler::onManageToolCreated);
        hookForwardListener(module, cl);
        hookDeviceServiceSync(module, cl);
        hookIncomingNotificationHandlers(module, cl);
        hookNotifClickFallback(module, cl);
        hookMirrorResolverCallDelay(module);
    }

    private static void hookSubscriptionStoreActiveRules(XposedModule module, ClassLoader cl) {
        try {
            Class<?> storeCls = cl.loadClass(VoiceAssistBridgeHandler.CLS_SUB_STORE);
            Method getActive = VoiceAssistBridgeHandler.findGetActiveRulesMethod(storeCls);
            if (getActive != null) {
                module.hook(getActive)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> VoiceAssistBridgeHandler.filterActiveRulesForHook(chain.proceed()));
                MainModule.log("Hooked NotificationSubscriptionStore.getActiveRules");
            }
        } catch (Throwable t) {
            MainModule.log("Failed to hook getActiveRules: " + t.getMessage());
        }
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

            MainModule.runOrObserve(
                    "VoiceAssist.bypassLock",
                    () -> VoiceAssistBridgeHandler.shouldBypassLockScreenRestriction()
                            || FocusIslandSyncHelper.isEnabled(),
                    () -> hookForwardLockScreenCheck(module, listenerCls)
            );
            hookForwardOnNotificationPosted(module, cl);
            hookForwardOnNotificationRemoved(module, listenerCls);
        } catch (Throwable t) {
            MainModule.log("Failed to hook NotificationForwardListener: " + t.getMessage());
        }
    }

    private static void hookForwardLockScreenCheck(XposedModule module, Class<?> listenerCls) {
        try {
            Method lockCheck = VoiceAssistBridgeHandler.findLockOrScreenOffCheckMethod(listenerCls);
            if (lockCheck != null) {
                module.hook(lockCheck)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            if (VoiceAssistBridgeHandler.shouldBypassLockScreenForCurrentPost()) {
                                return true;
                            }
                            return chain.proceed();
                        });
                MainModule.log("Hooked NotificationForwardListener lock-screen check: " + lockCheck.getName());
            } else {
                MainModule.log("NotificationForwardListener lock-screen check method not found");
            }
        } catch (Throwable t) {
            MainModule.log("Failed to hook NotificationForwardListener lock-screen check: " + t.getMessage());
        }
    }

    private static void hookForwardOnNotificationPosted(XposedModule module, ClassLoader cl) {
        try {
            Class<?> listenerCls = cl.loadClass(VoiceAssistBridgeHandler.CLS_LISTENER);
            Method onPosted = VoiceAssistBridgeHandler.findOnNotificationPostedMethod(listenerCls);
            if (onPosted != null) {
                module.hook(onPosted)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            Object sbnObj = chain.getArgs().isEmpty() ? null : chain.getArg(0);
                            StatusBarNotification sbn = sbnObj instanceof StatusBarNotification
                                    ? (StatusBarNotification) sbnObj
                                    : null;
                            VoiceAssistBridgeHandler.beginOutgoingPost(sbn);
                            try {
                                if (sbn != null) {
                                    Object self = chain.getThisObject();
                                    Context ctx = (self instanceof Context)
                                            ? (Context) self
                                            : VoiceAssistBridgeHandler.getAppContext();
                                    FocusIslandSyncHelper.captureOutgoingFocus(ctx, sbn);
                                    VoiceAssistBridgeHandler.noteOutgoingCandidate(ctx, sbn);
                                }
                                return chain.proceed();
                            } finally {
                                VoiceAssistBridgeHandler.endOutgoingPost();
                            }
                        });
                MainModule.log("Hooked NotificationForwardListener.onNotificationPosted");
            } else {
                MainModule.log("NotificationForwardListener.onNotificationPosted not found");
            }
        } catch (Throwable t) {
            MainModule.log("Failed to hook NotificationForwardListener.onNotificationPosted: " + t.getMessage());
        }
    }

    private static void hookForwardOnNotificationRemoved(XposedModule module, Class<?> listenerCls) {
        try {
            Method onRemoved = VoiceAssistBridgeHandler.findOnNotificationRemovedMethod(listenerCls);
            if (onRemoved != null) {
                module.hook(onRemoved)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            Object sbnObj = chain.getArgs().isEmpty() ? null : chain.getArg(0);
                            if (sbnObj instanceof StatusBarNotification) {
                                VoiceAssistBridgeHandler.handleOutgoingNotificationRemoved(
                                        chain.getThisObject(),
                                        (StatusBarNotification) sbnObj
                                );
                            }
                            return chain.proceed();
                        });
                MainModule.log("Hooked NotificationForwardListener.onNotificationRemoved");
            }
        } catch (Throwable t) {
            MainModule.log("Failed to hook NotificationForwardListener.onNotificationRemoved: " + t.getMessage());
        }
    }

    private static void hookNotifClickFallback(XposedModule module, ClassLoader cl) {
        try {
            Method findPi = VoiceAssistBridgeHandler.findNotifClickPendingIntentMethod(cl);
            if (findPi != null) {
                module.hook(findPi)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            Object res = chain.proceed();
                            PendingIntent original = res instanceof PendingIntent ? (PendingIntent) res : null;
                            String notifKey = (!chain.getArgs().isEmpty() && chain.getArg(0) instanceof String)
                                    ? (String) chain.getArg(0)
                                    : null;
                            PendingIntent resolved = VoiceAssistBridgeHandler.resolveFallbackPendingIntent(
                                    notifKey, original);
                            return resolved != null ? resolved : res;
                        });
                MainModule.log("Hooked NotifClickRpcHandler.findPendingIntent fallback");
            }
        } catch (Throwable t) {
            MainModule.log("Failed to hook NotifClickRpcHandler.findPendingIntent: " + t.getMessage());
        }
    }

    private static void hookMirrorResolverCallDelay(XposedModule module) {
        try {
            Method callMethod = ContentResolver.class.getDeclaredMethod(
                    "call", String.class, String.class, String.class, Bundle.class
            );
            callMethod.setAccessible(true);
            module.hook(callMethod)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        if (chain.getArgs().size() >= 4) {
                            Object auth = chain.getArg(0);
                            Object method = chain.getArg(1);
                            Object extras = chain.getArg(3);
                            if (auth instanceof String && method instanceof String && extras instanceof Bundle) {
                                VoiceAssistBridgeHandler.handleMirrorResolverCallIfNeeded(
                                        (String) auth, (String) method, (Bundle) extras
                                );
                            }
                        }
                        return chain.proceed();
                    });
            MainModule.log("Hooked ContentResolver.call in VoiceAssist for mirror click timing");
        } catch (Throwable t) {
            MainModule.log("Failed to hook ContentResolver.call in VoiceAssist: " + t.getMessage());
        }
    }

    private static int hookDeviceServiceClass(XposedModule module, Class<?> deviceSvcCls) {
        if (module == null || deviceSvcCls == null) return 0;
        if (!VoiceAssistBridgeHandler.markDeviceServiceClassHooked(deviceSvcCls)) {
            return 0;
        }
        int sendCount = 0;
        for (Method sendMethod : VoiceAssistBridgeHandler.findSendMessageMethods(deviceSvcCls)) {
            module.hook(sendMethod)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object[] args = chain.getArgs().toArray();
                        int extraIdx = VoiceAssistBridgeHandler.findNotifForwardDeviceExtraIndex(args);
                        if (extraIdx < 0) {
                            return chain.proceed();
                        }
                        String rawExtra = (String) args[extraIdx];
                        String updated = VoiceAssistBridgeHandler.enrichOutgoingNotifForward(rawExtra);
                        String effectiveExtra = updated != null ? updated : rawExtra;
                        if (updated != null) {
                            args[extraIdx] = updated;
                        }
                        Object wrappedContinuation = VoiceAssistBridgeHandler.wrapSendContinuation(
                                args, extraIdx, effectiveExtra);
                        if (wrappedContinuation != null) {
                            args[args.length - 1] = wrappedContinuation;
                        }
                        try {
                            Object res = (updated != null || wrappedContinuation != null)
                                    ? chain.proceed(args)
                                    : chain.proceed();
                            if (wrappedContinuation == null) {
                                VoiceAssistBridgeHandler.recordOutgoingNotifSend(
                                        args, extraIdx, effectiveExtra, null);
                            } else if (!VoiceAssistBridgeHandler.isSuspendedResult(res)) {
                                VoiceAssistBridgeHandler.recordOutgoingFromSyncResult(
                                        args, extraIdx, effectiveExtra, res, null);
                            }
                            return res;
                        } catch (Throwable t) {
                            VoiceAssistBridgeHandler.recordOutgoingNotifSend(
                                    args, extraIdx, effectiveExtra, t);
                            throw t;
                        }
                    });
            sendCount++;
        }
        MainModule.log("Hooked DeviceService.sendMessage class=" + deviceSvcCls.getName() + " count=" + sendCount);
        return sendCount;
    }

    private static void hookDeviceServiceSync(XposedModule module, ClassLoader cl) {
        VoiceAssistBridgeHandler.setDeviceServiceHookRegistrar(cls -> {
            try {
                hookDeviceServiceClass(module, cls);
            } catch (Throwable t) {
                MainModule.log("Failed runtime hook DeviceService: " + t.getMessage());
            }
        });

        int totalSendCount = 0;
        for (String clsName : VoiceAssistBridgeHandler.CANDIDATE_DEVICE_SERVICE_IMPLS) {
            try {
                Class<?> deviceSvcCls = cl.loadClass(clsName);
                totalSendCount += hookDeviceServiceClass(module, deviceSvcCls);
            } catch (Throwable ignored) {
            }
        }
        if (totalSendCount == 0) {
            MainModule.log("DeviceService.sendMessage not found statically; will hook lazily when DeviceService resolves");
        }
    }

    private static void hookIncomingNotificationHandlers(XposedModule module, ClassLoader cl) {
        try {
            Class<?> rpcCls = cl.loadClass(VoiceAssistBridgeHandler.CLS_NOTIF_FORWARD_RPC);
            int handleCount = 0;
            for (Method handleMethod : VoiceAssistBridgeHandler.findRpcHandleMethods(rpcCls)) {
                module.hook(handleMethod)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            if (chain.getArgs().size() >= 2) {
                                String fromDeviceId = chain.getArg(0) instanceof String
                                        ? (String) chain.getArg(0)
                                        : "";
                                Object rpcCall = chain.getArg(1);
                                if (VoiceAssistBridgeHandler.onIncomingRpcAndCheckBlocked(fromDeviceId, rpcCall)) {
                                    return null;
                                }
                                FocusIslandSyncHelper.captureIncomingFocus(fromDeviceId, rpcCall);
                            }
                            return chain.proceed();
                        });
                handleCount++;
            }
            MainModule.log("Hooked NotifForwardRpcHandler.handle methods count=" + handleCount);
        } catch (Throwable t) {
            MainModule.log("Failed to hook NotifForwardRpcHandler.handle: " + t.getMessage());
        }

        try {
            Method notifyMethod = NotificationManager.class.getDeclaredMethod(
                    "notify", String.class, int.class, Notification.class
            );
            notifyMethod.setAccessible(true);
            module.hook(notifyMethod)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        if (chain.getArgs().size() >= 3) {
                            Object tagObj = chain.getArg(0);
                            Object idObj = chain.getArg(1);
                            Object notifObj = chain.getArg(2);
                            String tag = tagObj instanceof String ? (String) tagObj : null;
                            int id = idObj instanceof Integer ? (Integer) idObj : 0;
                            if (notifObj instanceof Notification) {
                                NotificationManager nm = chain.getThisObject() instanceof NotificationManager
                                        ? (NotificationManager) chain.getThisObject()
                                        : null;
                                if (VoiceAssistBridgeHandler.handleIncomingNotificationNotify(
                                        nm, tag, id, (Notification) notifObj)) {
                                    return null;
                                }
                            }
                        }
                        return chain.proceed();
                    });
            MainModule.log("Hooked NotificationManager.notify for incoming filter and focus sync");
        } catch (Throwable t) {
            MainModule.log("Failed to hook NotificationManager.notify: " + t.getMessage());
        }

        try {
            Method notifyLegacy = NotificationManager.class.getDeclaredMethod(
                    "notify", int.class, Notification.class
            );
            notifyLegacy.setAccessible(true);
            module.hook(notifyLegacy)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        if (chain.getArgs().size() >= 2) {
                            Object idObj = chain.getArg(0);
                            Object notifObj = chain.getArg(1);
                            int id = idObj instanceof Integer ? (Integer) idObj : 0;
                            if (notifObj instanceof Notification) {
                                NotificationManager nm = chain.getThisObject() instanceof NotificationManager
                                        ? (NotificationManager) chain.getThisObject()
                                        : null;
                                if (VoiceAssistBridgeHandler.handleIncomingNotificationNotify(
                                        nm, null, id, (Notification) notifObj)) {
                                    return null;
                                }
                            }
                        }
                        return chain.proceed();
                    });
        } catch (Throwable t) {
            MainModule.log("Failed to hook NotificationManager.notify(int, Notification): " + t.getMessage());
        }
    }
}
