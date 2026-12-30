package com.xiaomi.mirror.fix.hook;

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
import com.xiaomi.mirror.fix.bridge.FeatureConfig;
import com.xiaomi.mirror.fix.bridge.FocusIslandSyncHelper;
import com.xiaomi.mirror.fix.bridge.VoiceAssistBridgeHandler;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * 超级小爱 (com.miui.voiceassist) 统一 Hook 安装器：
 * 1. 挂载安全 ContentProvider Bridge 响应 MiMirrorFix 的规则与设备管理请求
 * 2. 捕获 NotificationSubscriptionStore / NotificationForwardPermissionStore / ManageNotificationTool / NotificationForwardListener
 */
public final class VoiceAssistHooks {

    private interface ConstructorCallback {
        void onCreated(Object instance, Object[] args);
    }

    private VoiceAssistHooks() {
    }

    public static void hook(HookBackend backend, ClassLoader cl) {
        if (backend == null || cl == null) return;
        hookBridgeProviderCall(backend);
        hookApplicationOnCreate(backend);
        hookConstructors(backend, cl, VoiceAssistBridgeHandler.CLS_SUB_STORE, (obj, args) ->
                VoiceAssistBridgeHandler.onSubscriptionStoreCreated(obj));
        hookSubscriptionStoreActiveRules(backend, cl);
        hookConstructors(backend, cl, VoiceAssistBridgeHandler.CLS_PERM_STORE, (obj, args) ->
                VoiceAssistBridgeHandler.onPermissionStoreCreated(obj));
        hookConstructors(backend, cl, VoiceAssistBridgeHandler.CLS_MANAGE_TOOL,
                VoiceAssistBridgeHandler::onManageToolCreated);
        hookForwardListener(backend, cl);
        hookDeviceServiceSync(backend, cl);
        hookIncomingNotificationHandlers(backend, cl);
        hookNotifClickFallback(backend, cl);
        hookMirrorResolverCallDelay(backend);
    }

    private static void hookSubscriptionStoreActiveRules(HookBackend backend, ClassLoader cl) {
        try {
            Class<?> storeCls = cl.loadClass(VoiceAssistBridgeHandler.CLS_SUB_STORE);
            Method getActive = VoiceAssistBridgeHandler.findGetActiveRulesMethod(storeCls);
            if (getActive != null) {
                backend.hookMethod(getActive, MethodHookCallback.after(param ->
                        param.setResult(VoiceAssistBridgeHandler.filterActiveRulesForHook(param.getResult()))));
                backend.log("Hooked NotificationSubscriptionStore.getActiveRules");
            }
        } catch (Throwable t) {
            backend.log("Failed to hook getActiveRules: " + t.getMessage());
        }
    }

    private static void hookBridgeProviderCall(HookBackend backend) {
        try {
            Method callMethod = ContentProvider.class.getDeclaredMethod(
                    "call", String.class, String.class, Bundle.class
            );
            backend.hookMethod(callMethod, MethodHookCallback.before(param -> {
                String method = (String) param.getArg(0);
                if (BridgeProtocol.CALL_METHOD_BRIDGE.equals(method)) {
                    ContentProvider provider = (ContentProvider) param.getThisObject();
                    String arg = (String) param.getArg(1);
                    Bundle extras = (Bundle) param.getArg(2);
                    Bundle handled = VoiceAssistBridgeHandler.handleProviderCall(provider, method, arg, extras);
                    if (handled != null) {
                        param.setResult(handled);
                    }
                }
            }));
            backend.log("Hooked ContentProvider.call bridge in com.miui.voiceassist");
        } catch (Throwable t) {
            backend.log("Failed to hook ContentProvider.call in voiceassist: " + t.getMessage());
        }
    }

    private static void hookApplicationOnCreate(HookBackend backend) {
        try {
            Method onCreate = Application.class.getDeclaredMethod("onCreate");
            backend.hookMethod(onCreate, MethodHookCallback.after(param -> {
                Object app = param.getThisObject();
                if (app instanceof Application) {
                    VoiceAssistBridgeHandler.captureAppContext((Application) app);
                }
            }));
        } catch (Throwable ignored) {
        }
    }

    private static void hookConstructors(
            HookBackend backend,
            ClassLoader cl,
            String className,
            ConstructorCallback callback
    ) {
        try {
            Class<?> cls = cl.loadClass(className);
            for (Constructor<?> ctor : cls.getDeclaredConstructors()) {
                backend.hookConstructor(ctor, MethodHookCallback.after(param ->
                        callback.onCreated(param.getThisObject(), param.getArgs())));
            }
            backend.log("Hooked constructors of " + className);
        } catch (Throwable t) {
            backend.log("Failed to hook constructors of " + className + ": " + t.getMessage());
        }
    }

    private static void hookForwardListener(HookBackend backend, ClassLoader cl) {
        try {
            Class<?> listenerCls = cl.loadClass(VoiceAssistBridgeHandler.CLS_LISTENER);
            Method onConnected = listenerCls.getDeclaredMethod("onListenerConnected");
            backend.hookMethod(onConnected, MethodHookCallback.after(param ->
                    VoiceAssistBridgeHandler.onForwardListenerCreated(param.getThisObject())));
            backend.log("Hooked NotificationForwardListener.onListenerConnected");

            backend.runOrObserve(
                    "VoiceAssist.bypassLock",
                    () -> VoiceAssistBridgeHandler.shouldBypassLockScreenRestriction()
                            || FocusIslandSyncHelper.isEnabled(),
                    () -> hookForwardLockScreenCheck(backend, listenerCls)
            );
            hookForwardOnNotificationPosted(backend, listenerCls);
            hookForwardOnNotificationRemoved(backend, listenerCls);
            boolean primaryDesktopHooked = hookDesktopTargetFilter(backend, cl, listenerCls);
            hookForwardEnableFloatForFocus(backend, listenerCls, primaryDesktopHooked);
        } catch (Throwable t) {
            backend.log("Failed to hook NotificationForwardListener: " + t.getMessage());
        }
    }

    private static boolean hookDesktopTargetFilter(HookBackend backend, ClassLoader cl, Class<?> listenerCls) {
        boolean primaryHooked = false;
        try {
            Class<?> filterCls = cl.loadClass("gl.m");
            Method targetSkipReason = filterCls.getDeclaredMethod(
                    "targetSkipReason",
                    String.class,
                    Integer.class,
                    Boolean.class
            );
            if (targetSkipReason.getReturnType() == String.class) {
                backend.hookMethod(targetSkipReason, MethodHookCallback.before(param -> {
                    if (FeatureConfig.isEnabled(FeatureConfig.KEY_BYPASS_VA_DESKTOP_FILTER, false)) {
                        param.setResult(null);
                    }
                }));
                primaryHooked = true;
                backend.log("Hooked gl.m.targetSkipReason for standalone PC/Mac notification filter toggle");
            }
        } catch (Throwable t) {
            backend.log("gl.m.targetSkipReason not found, will fall back to importance resolver: " + t.getMessage());
        }

        if (!primaryHooked) {
            try {
                Method importanceMethod = null;
                try {
                    importanceMethod = listenerCls.getDeclaredMethod(
                            "resolveNotificationChannelImportance$im_release",
                            Integer.class,
                            boolean.class
                    );
                } catch (NoSuchMethodException ignored) {
                    for (Method m : listenerCls.getDeclaredMethods()) {
                        String name = m.getName();
                        if (!"resolveNotificationChannelImportance".equals(name)
                                && !name.startsWith("resolveNotificationChannelImportance$")) {
                            continue;
                        }
                        Class<?>[] params = m.getParameterTypes();
                        if (params.length == 2
                                && params[0] == Integer.class
                                && params[1] == boolean.class) {
                            importanceMethod = m;
                            break;
                        }
                    }
                }
                if (importanceMethod != null) {
                    final String methodName = importanceMethod.getName();
                    backend.hookMethod(importanceMethod, MethodHookCallback.after(param -> {
                        if (FeatureConfig.isEnabled(FeatureConfig.KEY_BYPASS_VA_DESKTOP_FILTER, false)) {
                            Object res = param.getResult();
                            if (!(res instanceof Integer) || (Integer) res < 4) {
                                param.setResult(4);
                            }
                        }
                    }));
                    backend.log("Hooked NotificationForwardListener." + methodName
                            + " as fallback for PC/Mac notification filter toggle");
                }
            } catch (Throwable t) {
                backend.log("Failed to hook resolveNotificationChannelImportance fallback: " + t.getMessage());
            }
        }
        return primaryHooked;
    }

    private static void hookForwardEnableFloatForFocus(
            HookBackend backend,
            Class<?> listenerCls,
            boolean primaryDesktopHooked
    ) {
        try {
            Method target = null;
            try {
                target = listenerCls.getDeclaredMethod(
                        "resolveNotificationEnableFloat$im_release",
                        Boolean.class,
                        boolean.class,
                        String.class
                );
            } catch (NoSuchMethodException ignored) {
                for (Method m : listenerCls.getDeclaredMethods()) {
                    String name = m.getName();
                    if (!"resolveNotificationEnableFloat".equals(name)
                            && !name.startsWith("resolveNotificationEnableFloat$")) {
                        continue;
                    }
                    Class<?>[] params = m.getParameterTypes();
                    if (params.length == 3
                            && params[0] == Boolean.class
                            && params[1] == boolean.class
                            && params[2] == String.class) {
                        target = m;
                        break;
                    }
                }
            }
            if (target == null) {
                backend.log("NotificationForwardListener.resolveNotificationEnableFloat not found");
                return;
            }
            final String methodName = target.getName();
            backend.hookMethod(target, MethodHookCallback.after(param -> {
                boolean isIsland = Boolean.TRUE.equals(param.getArg(1));
                boolean allowIsland = FocusIslandSyncHelper.isEnabled() && isIsland;
                boolean allowDesktopFallback = !primaryDesktopHooked
                        && FeatureConfig.isEnabled(FeatureConfig.KEY_BYPASS_VA_DESKTOP_FILTER, false);
                if (allowIsland || allowDesktopFallback) {
                    param.setResult(Boolean.TRUE);
                }
            }));
            backend.log("Hooked NotificationForwardListener." + methodName
                    + " for focus island PC/Mac live updates");
        } catch (Throwable t) {
            backend.log("Failed to hook resolveNotificationEnableFloat: " + t.getMessage());
        }
    }

    private static void hookForwardLockScreenCheck(HookBackend backend, Class<?> listenerCls) {
        try {
            Method lockCheck = VoiceAssistBridgeHandler.findLockOrScreenOffCheckMethod(listenerCls);
            if (lockCheck != null) {
                backend.hookMethod(lockCheck, new MethodHookCallback() {
                    @Override
                    public void before(HookParam param) {
                        if (VoiceAssistBridgeHandler.shouldBypassLockScreenForCurrentPost()) {
                            param.setResult(true);
                            param.setExtra(Boolean.TRUE);
                            VoiceAssistBridgeHandler.noteLockGateOutcome(true, true);
                        }
                    }

                    @Override
                    public void after(HookParam param) {
                        if (!Boolean.TRUE.equals(param.getExtra())) {
                            VoiceAssistBridgeHandler.noteLockGateOutcome(
                                    false,
                                    Boolean.TRUE.equals(param.getResult())
                            );
                        }
                    }
                });
                backend.log("Hooked NotificationForwardListener lock-screen check: " + lockCheck.getName());
            } else {
                backend.log("NotificationForwardListener lock-screen check method not found");
            }
        } catch (Throwable t) {
            backend.log("Failed to hook NotificationForwardListener lock-screen check: " + t.getMessage());
        }
    }

    private static void hookForwardOnNotificationPosted(HookBackend backend, Class<?> listenerCls) {
        try {
            Method handlePosted = VoiceAssistBridgeHandler.findHandleNotificationPostedMethod(listenerCls);
            if (handlePosted != null) {
                final int sbnArgIdx = Modifier.isStatic(handlePosted.getModifiers()) ? 1 : 0;
                backend.hookMethod(handlePosted, new MethodHookCallback() {
                    @Override
                    public void before(HookParam param) {
                        Object[] args = param.getArgs();
                        Object sbnObj = args != null && args.length > sbnArgIdx ? args[sbnArgIdx] : null;
                        StatusBarNotification sbn = sbnObj instanceof StatusBarNotification
                                ? (StatusBarNotification) sbnObj
                                : null;
                        VoiceAssistBridgeHandler.beginOutgoingPost(sbn);
                    }

                    @Override
                    public void after(HookParam param) {
                        VoiceAssistBridgeHandler.endOutgoingPost();
                    }
                });
                backend.log("Hooked NotificationForwardListener handleNotificationPosted: " + handlePosted.getName());
            } else {
                backend.log("NotificationForwardListener handleNotificationPosted not found; falling back to onNotificationPosted");
            }

            Method onPosted = VoiceAssistBridgeHandler.findOnNotificationPostedMethod(listenerCls);
            if (onPosted != null) {
                final boolean managePostContextHere = handlePosted == null;
                backend.hookMethod(onPosted, new MethodHookCallback() {
                    @Override
                    public void before(HookParam param) {
                        Object sbnObj = param.getArg(0);
                        StatusBarNotification sbn = sbnObj instanceof StatusBarNotification
                                ? (StatusBarNotification) sbnObj
                                : null;
                        if (sbn != null && VoiceAssistBridgeHandler.shouldThrottleOutgoingProgress(sbn)) {
                            param.setResult(null);
                            return;
                        }
                        if (managePostContextHere) {
                            VoiceAssistBridgeHandler.beginOutgoingPost(sbn);
                        }
                        if (sbn != null) {
                            Object self = param.getThisObject();
                            Context ctx = (self instanceof Context)
                                    ? (Context) self
                                    : VoiceAssistBridgeHandler.getAppContext();
                            FocusIslandSyncHelper.captureOutgoingFocus(ctx, sbn);
                            VoiceAssistBridgeHandler.noteOutgoingCandidate(ctx, sbn);
                        }
                    }

                    @Override
                    public void after(HookParam param) {
                        if (managePostContextHere) {
                            VoiceAssistBridgeHandler.endOutgoingPost();
                        }
                    }
                });
                backend.log("Hooked NotificationForwardListener.onNotificationPosted");
            } else {
                backend.log("NotificationForwardListener.onNotificationPosted not found");
            }
        } catch (Throwable t) {
            backend.log("Failed to hook NotificationForwardListener.onNotificationPosted: " + t.getMessage());
        }
    }

    private static void hookForwardOnNotificationRemoved(HookBackend backend, Class<?> listenerCls) {
        try {
            Method onRemoved = VoiceAssistBridgeHandler.findOnNotificationRemovedMethod(listenerCls);
            if (onRemoved != null) {
                backend.hookMethod(onRemoved, MethodHookCallback.before(param -> {
                    Object sbnObj = param.getArg(0);
                    if (sbnObj instanceof StatusBarNotification) {
                        VoiceAssistBridgeHandler.handleOutgoingNotificationRemoved(
                                param.getThisObject(),
                                (StatusBarNotification) sbnObj
                        );
                    }
                }));
                backend.log("Hooked NotificationForwardListener.onNotificationRemoved");
            }
        } catch (Throwable t) {
            backend.log("Failed to hook NotificationForwardListener.onNotificationRemoved: " + t.getMessage());
        }
    }

    private static void hookNotifClickFallback(HookBackend backend, ClassLoader cl) {
        try {
            Method findPi = VoiceAssistBridgeHandler.findNotifClickPendingIntentMethod(cl);
            if (findPi != null) {
                backend.hookMethod(findPi, MethodHookCallback.after(param -> {
                    PendingIntent original = param.getResult() instanceof PendingIntent
                            ? (PendingIntent) param.getResult()
                            : null;
                    String notifKey = param.getArg(0) instanceof String
                            ? (String) param.getArg(0)
                            : null;
                    PendingIntent resolved = VoiceAssistBridgeHandler.resolveFallbackPendingIntent(
                            notifKey, original);
                    if (resolved != null && resolved != original) {
                        param.setResult(resolved);
                    }
                }));
                backend.log("Hooked NotifClickRpcHandler.findPendingIntent fallback");
            }
        } catch (Throwable t) {
            backend.log("Failed to hook NotifClickRpcHandler.findPendingIntent: " + t.getMessage());
        }
    }

    private static void hookMirrorResolverCallDelay(HookBackend backend) {
        try {
            Method callMethod = ContentResolver.class.getDeclaredMethod(
                    "call", String.class, String.class, String.class, Bundle.class
            );
            backend.hookMethod(callMethod, MethodHookCallback.before(param -> {
                if (param.getArgs().length >= 4) {
                    Object auth = param.getArg(0);
                    Object method = param.getArg(1);
                    Object extras = param.getArg(3);
                    if (auth instanceof String && method instanceof String && extras instanceof Bundle) {
                        VoiceAssistBridgeHandler.handleMirrorResolverCallIfNeeded(
                                (String) auth, (String) method, (Bundle) extras
                        );
                    }
                }
            }));
            backend.log("Hooked ContentResolver.call in VoiceAssist for mirror click timing");
        } catch (Throwable t) {
            backend.log("Failed to hook ContentResolver.call in VoiceAssist: " + t.getMessage());
        }
    }

    private static int hookDeviceServiceClass(HookBackend backend, Class<?> deviceSvcCls) {
        if (backend == null || deviceSvcCls == null) return 0;
        if (!VoiceAssistBridgeHandler.markDeviceServiceClassHooked(deviceSvcCls)) {
            return 0;
        }
        int sendCount = 0;
        for (Method sendMethod : VoiceAssistBridgeHandler.findSendMessageMethods(deviceSvcCls)) {
            backend.hookMethod(sendMethod, new MethodHookCallback() {
                @Override
                public void before(HookParam param) {
                    Object[] args = param.getArgs();
                    int extraIdx = VoiceAssistBridgeHandler.findNotifForwardDeviceExtraIndex(args);
                    if (extraIdx < 0) {
                        return;
                    }
                    String rawExtra = (String) args[extraIdx];
                    String updated = VoiceAssistBridgeHandler.enrichOutgoingNotifForward(rawExtra);
                    String effectiveExtra = updated != null ? updated : rawExtra;
                    if (updated != null) {
                        param.setArg(extraIdx, updated);
                    }
                    Object wrappedContinuation = VoiceAssistBridgeHandler.wrapSendContinuation(
                            param.getArgs(), extraIdx, effectiveExtra);
                    boolean deferred = wrappedContinuation != null && args.length > 0;
                    if (deferred) {
                        param.setArg(args.length - 1, wrappedContinuation);
                    }
                    param.setExtra(new Object[]{extraIdx, effectiveExtra, deferred});
                }

                @Override
                public void after(HookParam param) {
                    Object extraObj = param.getExtra();
                    if (!(extraObj instanceof Object[])) {
                        return;
                    }
                    Object[] state = (Object[]) extraObj;
                    int extraIdx = (Integer) state[0];
                    String effectiveExtra = (String) state[1];
                    boolean deferred = (Boolean) state[2];
                    Object[] args = param.getArgs();
                    if (deferred) {
                        if (param.hasThrowable()) {
                            VoiceAssistBridgeHandler.recordOutgoingNotifSend(
                                    args, extraIdx, effectiveExtra, param.getThrowable());
                        } else if (!VoiceAssistBridgeHandler.isSuspendedResult(param.getResult())) {
                            VoiceAssistBridgeHandler.recordOutgoingFromSyncResult(
                                    args, extraIdx, effectiveExtra, param.getResult(), null);
                        }
                    } else {
                        VoiceAssistBridgeHandler.recordOutgoingNotifSend(
                                args, extraIdx, effectiveExtra, param.getThrowable());
                    }
                }
            });
            sendCount++;
        }
        backend.log("Hooked DeviceService.sendMessage class=" + deviceSvcCls.getName() + " count=" + sendCount);
        return sendCount;
    }

    private static void hookDeviceServiceSync(HookBackend backend, ClassLoader cl) {
        VoiceAssistBridgeHandler.setDeviceServiceHookRegistrar(cls -> {
            try {
                hookDeviceServiceClass(backend, cls);
            } catch (Throwable t) {
                backend.log("Failed runtime hook DeviceService: " + t.getMessage());
            }
        });

        int totalSendCount = 0;
        Class<?> resolvedSvcCls = ObfuscatedClassResolver.resolveClass(
                cl,
                BridgeProtocol.VOICEASSIST_PACKAGE,
                "device_service_impl",
                VoiceAssistBridgeHandler.CANDIDATE_DEVICE_SERVICE_IMPLS,
                ObfuscatedClassResolver::isShortObfuscatedClassName,
                cls -> !VoiceAssistBridgeHandler.findSendMessageMethods(cls).isEmpty()
        );
        if (resolvedSvcCls != null) {
            totalSendCount += hookDeviceServiceClass(backend, resolvedSvcCls);
        }
        if (totalSendCount == 0) {
            backend.log("DeviceService.sendMessage not found statically; will hook lazily when DeviceService resolves");
        }
    }

    private static void hookIncomingNotificationHandlers(HookBackend backend, ClassLoader cl) {
        try {
            Class<?> rpcCls = cl.loadClass(VoiceAssistBridgeHandler.CLS_NOTIF_FORWARD_RPC);
            int handleCount = 0;
            for (Method handleMethod : VoiceAssistBridgeHandler.findRpcHandleMethods(rpcCls)) {
                backend.hookMethod(handleMethod, MethodHookCallback.before(param -> {
                    if (param.getArgs().length >= 2) {
                        String fromDeviceId = param.getArg(0) instanceof String
                                ? (String) param.getArg(0)
                                : "";
                        Object rpcCall = param.getArg(1);
                        if (VoiceAssistBridgeHandler.onIncomingRpcAndCheckBlocked(fromDeviceId, rpcCall)) {
                            param.setResult(null);
                            return;
                        }
                        FocusIslandSyncHelper.captureIncomingFocus(fromDeviceId, rpcCall);
                    }
                }));
                handleCount++;
            }
            backend.log("Hooked NotifForwardRpcHandler.handle methods count=" + handleCount);
        } catch (Throwable t) {
            backend.log("Failed to hook NotifForwardRpcHandler.handle: " + t.getMessage());
        }

        try {
            Method notifyMethod = NotificationManager.class.getDeclaredMethod(
                    "notify", String.class, int.class, Notification.class
            );
            backend.hookMethod(notifyMethod, MethodHookCallback.before(param -> {
                if (param.getArgs().length >= 3) {
                    Object tagObj = param.getArg(0);
                    Object idObj = param.getArg(1);
                    Object notifObj = param.getArg(2);
                    String tag = tagObj instanceof String ? (String) tagObj : null;
                    int id = idObj instanceof Integer ? (Integer) idObj : 0;
                    if (notifObj instanceof Notification) {
                        NotificationManager nm = param.getThisObject() instanceof NotificationManager
                                ? (NotificationManager) param.getThisObject()
                                : null;
                        if (VoiceAssistBridgeHandler.handleIncomingNotificationNotify(
                                nm, tag, id, (Notification) notifObj)) {
                            param.setResult(null);
                        }
                    }
                }
            }));
            backend.log("Hooked NotificationManager.notify for incoming filter and focus sync");
        } catch (Throwable t) {
            backend.log("Failed to hook NotificationManager.notify: " + t.getMessage());
        }

        try {
            Method notifyLegacy = NotificationManager.class.getDeclaredMethod(
                    "notify", int.class, Notification.class
            );
            backend.hookMethod(notifyLegacy, MethodHookCallback.before(param -> {
                if (param.getArgs().length >= 2) {
                    Object idObj = param.getArg(0);
                    Object notifObj = param.getArg(1);
                    int id = idObj instanceof Integer ? (Integer) idObj : 0;
                    if (notifObj instanceof Notification) {
                        NotificationManager nm = param.getThisObject() instanceof NotificationManager
                                ? (NotificationManager) param.getThisObject()
                                : null;
                        if (VoiceAssistBridgeHandler.handleIncomingNotificationNotify(
                                nm, null, id, (Notification) notifObj)) {
                            param.setResult(null);
                        }
                    }
                }
            }));
        } catch (Throwable t) {
            backend.log("Failed to hook NotificationManager.notify(int, Notification): " + t.getMessage());
        }
    }
}
