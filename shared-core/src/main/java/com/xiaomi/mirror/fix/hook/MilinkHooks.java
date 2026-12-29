package com.xiaomi.mirror.fix.hook;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ContentProvider;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Toast;

import com.xiaomi.mirror.fix.bridge.BridgeProtocol;
import com.xiaomi.mirror.fix.bridge.FeatureConfig;
import com.xiaomi.mirror.fix.bridge.MilinkBridgeHandler;
import com.xiaomi.mirror.fix.bridge.MilinkNotificationHelper;
import com.xiaomi.mirror.fix.bridge.MilinkSettingsEntryHelper;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 设备互联 (com.milink.service) 统一 Hook 安装器。
 */
public final class MilinkHooks {

    private static final AtomicBoolean sPadSwitchHooked = new AtomicBoolean(false);
    private static final ThreadLocal<Uri> sActiveUniversalClipUri = new ThreadLocal<>();

    private static final Set<String> DENIED_BACKGROUND_CLIP_PACKAGES = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList(
                    "com.miui.phrase",
                    "com.miui.gallery",
                    "com.miui.contentextension",
                    "com.android.systemui",
                    "com.miui.home",
                    "com.milink.service",
                    "com.xiaomi.mirror"
            ))
    );

    private MilinkHooks() {
    }

    public static void hook(HookBackend backend, ClassLoader cl) {
        if (backend == null || cl == null) return;
        hookBridgeProviderCall(backend, cl);
        hookDeviceTypeNameFixes(backend, cl);
        backend.runOrObserve(
                "Milink.deleteDevice",
                () -> FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_MILINK_DELETE_DEVICE, true),
                () -> hookDeviceItemLongClick(backend, cl)
        );
        backend.runOrObserve(
                "Milink.settingsEntries",
                () -> FeatureConfig.isEnabled(FeatureConfig.KEY_INJECT_MILINK_SETTINGS, true),
                () -> hookSettingsEntries(backend, cl)
        );
        backend.runOrObserve(
                "Milink.fusionCenterMacCommonPc",
                () -> FeatureConfig.isEnabled(FeatureConfig.KEY_FUSION_CENTER_MAC_COMMON_PC),
                () -> hookFusionCenterMacValid(backend, cl)
        );
        backend.runOrObserve(
                "Milink.unlockSuperClipboard",
                () -> FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_SUPER_CLIPBOARD),
                () -> hookUniversalClipboardUnlock(backend, cl)
        );
        hookNativeNotifications(backend, cl);
    }

    static boolean isClipboardPanelPasteUri(String uriString) {
        if (uriString == null || uriString.isEmpty()) {
            return false;
        }
        int q = uriString.indexOf('?');
        if (q < 0 || q + 1 >= uriString.length()) {
            return false;
        }
        String query = uriString.substring(q + 1);
        for (String param : query.split("&")) {
            if ("isTemp=1".equals(param)) {
                return true;
            }
            if (param.startsWith("fileName=") && param.length() > "fileName=".length()) {
                return true;
            }
        }
        return false;
    }

    static boolean shouldAllowUniversalClipboardAccess(String pkg, boolean isIme, String uriString) {
        if (pkg == null || pkg.isEmpty()) {
            return false;
        }
        if (DENIED_BACKGROUND_CLIP_PACKAGES.contains(pkg)) {
            return false;
        }
        if (isIme) {
            // 仅放行来自 MIUI 剪贴板面板真实粘贴动作的带参 URI（fileName=/isTemp=1），
            // 拦截输入法后台监听器读取裸 ClipboardManager URI 导致图片被自动下载进相册
            return isClipboardPanelPasteUri(uriString);
        }
        return true;
    }

    private static void hookUniversalClipboardUnlock(HookBackend backend, ClassLoader cl) {
        try {
            Class<?> providerCls = cl.loadClass(
                    "com.xiaomi.dist.universalclipboardservice.UniversalClipboardProvider");
            MethodHookCallback uriTrackCallback = new MethodHookCallback() {
                @Override
                public void before(HookParam param) {
                    Object arg0 = param.getArg(0);
                    if (arg0 instanceof Uri) {
                        sActiveUniversalClipUri.set((Uri) arg0);
                    } else {
                        sActiveUniversalClipUri.remove();
                    }
                }

                @Override
                public void after(HookParam param) {
                    sActiveUniversalClipUri.remove();
                }
            };
            for (Method m : providerCls.getDeclaredMethods()) {
                String name = m.getName();
                Class<?>[] params = m.getParameterTypes();
                if (("openTypedAssetFile".equals(name) || "query".equals(name))
                        && params.length > 0
                        && params[0] == Uri.class) {
                    backend.hookMethod(m, uriTrackCallback);
                }
            }
            backend.log("Hooked UniversalClipboardProvider URI tracking");
        } catch (Throwable t) {
            backend.log("Failed to hook UniversalClipboardProvider URI tracking: " + t.getMessage());
        }

        try {
            Class<?> helperCls = cl.loadClass(
                    "com.xiaomi.dist.universalclipboardservice.identity.AppHelper");
            Method isAvailable = helperCls.getDeclaredMethod(
                    "isAvailableApplication", Context.class, String.class);
            backend.hookMethod(isAvailable, MethodHookCallback.before(param -> {
                if (!FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_SUPER_CLIPBOARD)) {
                    return;
                }
                Object ctxObj = param.getArg(0);
                Object pkgObj = param.getArg(1);
                if (!(pkgObj instanceof String)) {
                    return;
                }
                String pkg = (String) pkgObj;
                if (pkg.isEmpty()) {
                    return;
                }
                Context ctx = ctxObj instanceof Context ? (Context) ctxObj : null;
                boolean isIme = PhraseHooks.isInputMethodPackage(ctx, pkg);
                Uri uri = sActiveUniversalClipUri.get();
                String uriStr = uri != null ? uri.toString() : null;
                if (shouldAllowUniversalClipboardAccess(pkg, isIme, uriStr)) {
                    param.setResult(true);
                }
            }));
            backend.log("Hooked AppHelper.isAvailableApplication (unlock super clipboard, filtered)");
        } catch (Throwable t) {
            backend.log("Failed to hook AppHelper.isAvailableApplication: " + t.getMessage());
        }
    }

    private static void hookNativeNotifications(HookBackend backend, ClassLoader cl) {
        backend.runOrObserve(
                "Milink.padUnlockCore",
                () -> MilinkNotificationHelper.isPadBuild()
                        && FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY),
                () -> installPadUnlockCoreHooks(backend, cl)
        );
        backend.runOrObserve(
                "Milink.nativeAllApps",
                MilinkNotificationHelper::isNativeNotifyUnlockedForCurrentDevice,
                () -> installAllAppsWhitelistHooks(backend, cl)
        );
        backend.runOrObserve(
                "Milink.nativeBidirectional",
                () -> MilinkNotificationHelper.isNativeNotifyUnlockedForCurrentDevice()
                        && FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_BIDIRECTIONAL, false),
                () -> installBidirectionalDiscoveryHooks(backend, cl)
        );
        backend.runOrObserve(
                "Milink.nativeBypassLock",
                () -> MilinkNotificationHelper.isNativeNotifyUnlockedForCurrentDevice()
                        && FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_BYPASS_LOCKSCREEN, false),
                () -> installNativeBypassLockHooks(backend, cl)
        );
    }

    private static void installPadSwitchAllowedHookOnce(HookBackend backend, ClassLoader cl) {
        if (!sPadSwitchHooked.compareAndSet(false, true)) {
            return;
        }
        // 平板近场接收开关：NotificationTransSetting.isPadSwitchEnabled(Context)
        try {
            Class<?> cls = cl.loadClass(MilinkNotificationHelper.CLS_NOTIF_TRANS_SETTING);
            Method m = cls.getDeclaredMethod("isPadSwitchEnabled", Context.class);
            backend.hookMethod(m, MethodHookCallback.after(param -> {
                boolean orig = Boolean.TRUE.equals(param.getResult());
                Context ctx = (Context) param.getArg(0);
                param.setResult(MilinkNotificationHelper.isPadReceiveSwitchAllowed(ctx, orig));
            }));
            backend.log("Hooked NotificationTransSetting.isPadSwitchEnabled");
        } catch (Throwable ignored) {
        }
    }

    private static void installPadUnlockCoreHooks(HookBackend backend, ClassLoader cl) {
        installPadSwitchAllowedHookOnce(backend, cl);

        // 1. 平板隐藏跨设备通知设置入口放开：兼容 18.2+ ConnectivityHelper.z(Context) 与旧版 y(Context)
        try {
            Class<?> cls = cl.loadClass(MilinkNotificationHelper.CLS_CONNECTIVITY_HELPER);
            for (String methodName : MilinkNotificationHelper.CONNECTIVITY_GATE_METHOD_CANDIDATES) {
                try {
                    Method m = cls.getDeclaredMethod(methodName, Context.class);
                    if (m.getReturnType() != boolean.class) continue;
                    backend.hookMethod(m, MethodHookCallback.after(param -> {
                        boolean orig = Boolean.TRUE.equals(param.getResult());
                        if (MilinkNotificationHelper.shouldRevealSettingsOnTablet(orig)) {
                            param.setResult(false);
                        }
                    }));
                    backend.log("Hooked ConnectivityHelper." + methodName);
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }

        // 2. LyraDiscover：平板本机能力兜底
        try {
            Class<?> lyraCls = cl.loadClass(MilinkNotificationHelper.CLS_LYRA_DISCOVER);
            Class<?> snCls = cl.loadClass("com.xiaomi.continuity.ServiceName");
            Method isLocalSupport = lyraCls.getDeclaredMethod("isLocalServiceDataSupport", snCls);
            backend.hookMethod(isLocalSupport, MethodHookCallback.after(param -> {
                boolean orig = Boolean.TRUE.equals(param.getResult());
                if (!orig && MilinkNotificationHelper.canFallbackLocalServiceSupport(param.getThisObject())) {
                    param.setResult(true);
                }
            }));
            backend.log("Hooked LyraDiscover.isLocalServiceDataSupport");
        } catch (Throwable ignored) {
        }
    }

    private static void installBidirectionalDiscoveryHooks(HookBackend backend, ClassLoader cl) {
        installPadSwitchAllowedHookOnce(backend, cl);

        // LyraDiscover 双向发现过滤增补
        try {
            Class<?> lyraCls = cl.loadClass(MilinkNotificationHelper.CLS_LYRA_DISCOVER);
            Method startDiscovery = lyraCls.getDeclaredMethod("startDiscovery");
            backend.hookMethod(startDiscovery, MethodHookCallback.after(param ->
                    MilinkNotificationHelper.addPadFilterOnStartDiscovery(param.getThisObject(), cl)));
            backend.log("Hooked LyraDiscover.startDiscovery");
        } catch (Throwable ignored) {
        }

        // 双向发现 UI 过滤放行：Notification.s.t(NotifiDevice) & 近场 WLAN 双向直连
        try {
            Class<?> uiMgrCls = cl.loadClass(MilinkNotificationHelper.CLS_NOTIF_DEVICE_MANAGER_UI);
            Class<?> devCls = cl.loadClass(MilinkNotificationHelper.CLS_NOTIFI_DEVICE);
            Method tMethod = uiMgrCls.getDeclaredMethod("t", devCls);
            backend.hookMethod(tMethod, MethodHookCallback.before(param -> {
                if (MilinkNotificationHelper.isNativeNotifyUnlockedForCurrentDevice()
                        && FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_BIDIRECTIONAL, false)) {
                    param.setResult(false);
                }
            }));
        } catch (Throwable ignored) {
        }
        try {
            Class<?> helperCls = cl.loadClass(MilinkNotificationHelper.CLS_NEARBY_DEVICE_HELPER);
            Method isWlan = helperCls.getDeclaredMethod("isNearbyWlanSupported", int.class);
            backend.hookMethod(isWlan, MethodHookCallback.before(param -> {
                Object arg0 = param.getArg(0);
                if (arg0 instanceof Number
                        && MilinkNotificationHelper.shouldOverrideNearbyWlanSupported(((Number) arg0).intValue())) {
                    param.setResult(true);
                }
            }));
        } catch (Throwable ignored) {
        }
        try {
            Class<?> listenerCls = cl.loadClass(MilinkNotificationHelper.CLS_NOTIF_TRANS_DEVICE_LISTENER);
            Class<?> sfCls = cl.loadClass("com.xiaomi.continuity.networking.ServiceFilter");
            Method regMethod = listenerCls.getDeclaredMethod("lambda$registerServiceListener$0", sfCls);
            backend.hookMethod(regMethod, MethodHookCallback.before(param ->
                    MilinkNotificationHelper.injectPhoneFilterToTransListener(param.getArg(0))));
        } catch (Throwable ignored) {
        }
    }

    private static void installNativeBypassLockHooks(HookBackend backend, ClassLoader cl) {
        // 发送端：去除亮屏解锁限制
        try {
            Class<?> handlerCls = cl.loadClass(MilinkNotificationHelper.CLS_NOTIFICATION_HANDLER);
            try {
                Method isNotifValid = handlerCls.getDeclaredMethod(
                        "isNotificationValid", StatusBarNotification.class);
                backend.hookMethod(isNotifValid, MethodHookCallback.after(param -> {
                    if (Boolean.TRUE.equals(param.getResult())) {
                        return;
                    }
                    if (FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_BYPASS_LOCKSCREEN, false)) {
                        Boolean bypassed = MilinkNotificationHelper.evaluateNotificationValidBypassLockScreen(
                                param.getThisObject(),
                                (StatusBarNotification) param.getArg(0));
                        if (bypassed != null) {
                            param.setResult(bypassed);
                        }
                    }
                }));
                backend.log("Hooked NotificationHandler.isNotificationValid");
            } catch (Throwable ignored) {
            }
            Class<?> subInfoCls = cl.loadClass(MilinkNotificationHelper.CLS_DEVICE_SUB_INFO);
            Method isDevSupported = handlerCls.getDeclaredMethod(
                    "isDeviceSupported", StatusBarNotification.class, subInfoCls);
            backend.hookMethod(isDevSupported, MethodHookCallback.before(param -> {
                if (FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_BYPASS_LOCKSCREEN, false)) {
                    Boolean bypassed = MilinkNotificationHelper.evaluateDeviceSupportedBypassLockScreen(
                            param.getThisObject(),
                            (StatusBarNotification) param.getArg(0),
                            param.getArg(1));
                    if (bypassed != null) {
                        param.setResult(bypassed);
                    }
                }
            }));
            backend.log("Hooked NotificationHandler.isDeviceSupported");
        } catch (Throwable ignored) {
        }
    }

    private static void installAllAppsWhitelistHooks(HookBackend backend, ClassLoader cl) {
        installPadSwitchAllowedHookOnce(backend, cl);

        // 订阅 / 退订云端失败本地成功兜底：SubscribeController$1/$2 & 17.x NotificationSubscribeManger$1/$2.onFailure
        for (String cbClsName : new String[]{
                MilinkNotificationHelper.CLS_SUBSCRIBE_CALLBACK_1,
                MilinkNotificationHelper.CLS_SUBSCRIBE_CALLBACK_2,
                MilinkNotificationHelper.CLS_NOTIF_SUBSCRIBE_CB1_LEGACY,
                MilinkNotificationHelper.CLS_NOTIF_SUBSCRIBE_CB2_LEGACY
        }) {
            try {
                Class<?> cbCls = cl.loadClass(cbClsName);
                Method onFailure = cbCls.getDeclaredMethod("onFailure", int.class, String.class);
                backend.hookMethod(onFailure, MethodHookCallback.before(param -> {
                    if (MilinkNotificationHelper.shouldFallbackSubscribeCloudFailure()
                            && MilinkNotificationHelper.invokeCloudCallbackSuccessFallback(param.getThisObject())) {
                        param.setResult(null);
                    }
                }));
                backend.log("Hooked cloud failure fallback in " + cbClsName);
            } catch (Throwable ignored) {
            }
        }

        // 云端 24764/24765 退订保护
        try {
            Class<?> handlerCls = cl.loadClass(MilinkNotificationHelper.CLS_NOTIFICATION_HANDLER);
            Class<?> respCls = cl.loadClass("com.xiaomi.dist.notification.common.cloud.data.ResponseBody");
            Method lambdaOnResp = handlerCls.getDeclaredMethod(
                    "lambda$onResponse$3", respCls, String.class, String.class);
            backend.hookMethod(lambdaOnResp, MethodHookCallback.before(param -> {
                if (MilinkNotificationHelper.shouldIgnoreCloudUnsubscribeResponse(param.getArg(0))) {
                    param.setResult(null);
                }
            }));
        } catch (Throwable ignored) {
        }
        try {
            Class<?> filterCls = cl.loadClass(MilinkNotificationHelper.CLS_APP_NOTIFICATION_FILTER);
            Field ctxField = filterCls.getDeclaredField("mContext");
            ctxField.setAccessible(true);
            Method filterMethod = filterCls.getDeclaredMethod("filter", StatusBarNotification.class);
            backend.hookMethod(filterMethod, MethodHookCallback.after(param -> {
                if (!Boolean.TRUE.equals(param.getResult())) {
                    Context ctx = (Context) ctxField.get(param.getThisObject());
                    StatusBarNotification sbn = (StatusBarNotification) param.getArg(0);
                    if (MilinkNotificationHelper.shouldSkipUnknownOngoing(ctx, cl, sbn)) {
                        param.setResult(true);
                    }
                }
            }));
        } catch (Throwable ignored) {
        }
        try {
            Class<?> builderCls = cl.loadClass(MilinkNotificationHelper.CLS_NOTIFICATION_BUILDER);
            Field ctxField = builderCls.getDeclaredField("mContext");
            ctxField.setAccessible(true);
            Class<?> tdCls = cl.loadClass("com.xiaomi.continuity.networking.TrustedDeviceInfo");
            Method buildMsg = builderCls.getDeclaredMethod(
                    "buildNotificationMessage",
                    StatusBarNotification.class, String.class, tdCls, String.class);
            backend.hookMethod(buildMsg, new MethodHookCallback() {
                @Override
                public void before(HookParam param) throws Throwable {
                    Context ctx = (Context) ctxField.get(param.getThisObject());
                    StatusBarNotification sbn = (StatusBarNotification) param.getArg(0);
                    MilinkNotificationHelper.ensureNotificationBuildExtrasSafe(ctx, sbn);
                }

                @Override
                public void after(HookParam param) {
                    StatusBarNotification sbn = (StatusBarNotification) param.getArg(0);
                    String targetDeviceId = (String) param.getArg(1);
                    MilinkNotificationHelper.cacheBuiltNotificationMessage(targetDeviceId, sbn, param.getResult());
                }
            });
        } catch (Throwable ignored) {
        }
        try {
            Class<?> cloudCls = cl.loadClass(MilinkNotificationHelper.CLS_NOTIFICATION_TO_CLOUD_CLIENT);
            Field ctxField = cloudCls.getDeclaredField("mContext");
            ctxField.setAccessible(true);
            Class<?> cbCls = cl.loadClass("com.xiaomi.dist.notification.common.cloud.NetworkHelper$ResponseCallback");
            Method sendToCloud = cloudCls.getDeclaredMethod(
                    "sendMessageToCloud",
                    String.class, String.class, String.class, String.class, cbCls);
            backend.hookMethod(sendToCloud, new MethodHookCallback() {
                @Override
                public void before(HookParam param) throws Throwable {
                    Context ctx = (Context) ctxField.get(param.getThisObject());
                    String targetDeviceId = (String) param.getArg(1);
                    String pkgName = (String) param.getArg(3);
                    if (MilinkNotificationHelper.tryRedirectCloudNotifyToLocal(ctx, cl, targetDeviceId, pkgName)) {
                        backend.log("Redirected non-whitelist notification to Continuity noti_post: " + pkgName);
                        param.setResult(null);
                        return;
                    }
                    Object origCb = param.getArg(4);
                    Object wrappedCallback = origCb != null
                            ? MilinkNotificationHelper.wrapCloudSendCallback(ctx, targetDeviceId, pkgName, origCb)
                            : null;
                    boolean deferred = wrappedCallback != null;
                    if (deferred) {
                        param.setArg(4, wrappedCallback);
                    }
                    param.setExtra(new Object[]{ctx, targetDeviceId, pkgName, deferred});
                }

                @Override
                public void after(HookParam param) {
                    Object extraObj = param.getExtra();
                    if (!(extraObj instanceof Object[])) {
                        return;
                    }
                    Object[] state = (Object[]) extraObj;
                    boolean deferred = (Boolean) state[3];
                    if (param.hasThrowable()) {
                        MilinkNotificationHelper.recordOutgoingCloudMessage(
                                (Context) state[0], (String) state[1], (String) state[2], param.getThrowable());
                    } else if (!deferred) {
                        MilinkNotificationHelper.recordOutgoingCloudMessage(
                                (Context) state[0], (String) state[1], (String) state[2], null);
                    }
                }
            });
            backend.log("Hooked NotificationToCloudClient.sendMessageToCloud");
        } catch (Throwable ignored) {
        }
        for (String msgServerClsName : new String[]{
                MilinkNotificationHelper.CLS_NOTIF_SVC_MESSAGE,
                MilinkNotificationHelper.CLS_NOTIF_SVC_MESSAGE_SERVER_LEGACY
        }) {
            final boolean isLegacyServer = MilinkNotificationHelper.CLS_NOTIF_SVC_MESSAGE_SERVER_LEGACY.equals(msgServerClsName);
            try {
                Class<?> msgServerCls = cl.loadClass(msgServerClsName);
                Field ctxField = msgServerCls.getDeclaredField("mContext");
                ctxField.setAccessible(true);
                Class<?> msgDataCls = cl.loadClass("com.xiaomi.continuity.messagecenter.MessageData");
                Method handleSub = msgServerCls.getDeclaredMethod(
                        "handleOnSubscribe",
                        String.class, String.class, msgDataCls);
                backend.hookMethod(handleSub, MethodHookCallback.before(param -> {
                    String topicName = (String) param.getArg(1);
                    if ("notifi_trans".equals(topicName)) {
                        Context ctx = (Context) ctxField.get(param.getThisObject());
                        String senderDeviceId = (String) param.getArg(0);
                        if (MilinkNotificationHelper.handleIncomingContinuityMessage(
                                ctx, cl, senderDeviceId, param.getThisObject(), param.getArg(2), isLegacyServer)) {
                            param.setResult(null);
                        }
                    }
                }));
                backend.log("Hooked Continuity message handler in " + msgServerClsName);
            } catch (Throwable ignored) {
            }
        }

        try {
            Class<?> mgrCls = cl.loadClass(MilinkNotificationHelper.CLS_NOTIF_TRANS_MANAGER);
            Class<?> msgCls = cl.loadClass("com.xiaomi.dist.notification.common.data.NotificationMessage");
            Method transMethod = mgrCls.getDeclaredMethod("transNotification", String.class, msgCls);
            backend.hookMethod(transMethod, new MethodHookCallback() {
                @Override
                public void before(HookParam param) {
                    param.setExtra(MilinkNotificationHelper.isRedirectTransActive());
                }

                @Override
                public void after(HookParam param) {
                    boolean redirect = Boolean.TRUE.equals(param.getExtra());
                    MilinkNotificationHelper.recordOutgoingTransFromHook(
                            param.getThisObject(),
                            (String) param.getArg(0),
                            param.getArg(1),
                            redirect,
                            param.getThrowable()
                    );
                }
            });
            backend.log("Hooked NotifTransManager.transNotification for history tracking");
        } catch (Throwable ignored) {
        }

        // 7. 破除 6 应用白名单限制：防止查询退订自定义包名 & 接收端放行 UNKNOWN 包名 + 本机应用图标
        try {
            Class<?> scCls = cl.loadClass(MilinkNotificationHelper.CLS_SUBSCRIBE_CONTROLLER);
            Class<?> cbCls = cl.loadClass(MilinkNotificationHelper.CLS_I_SUBSCRIBE_RESULT);
            Method querySub = scCls.getDeclaredMethod("querySubscribeInfo", String.class, cbCls);
            backend.hookMethod(querySub, MethodHookCallback.before(param -> {
                if (FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_ALL_APPS, true)
                        && MilinkNotificationHelper.performExtendedQuerySubscribeInfo(
                        param.getThisObject(), (String) param.getArg(0), param.getArg(1))) {
                    param.setResult(null);
                }
            }));
        } catch (Throwable ignored) {
        }
        try {
            Class<?> subMgrCls = cl.loadClass(MilinkNotificationHelper.CLS_NOTIF_SUBSCRIBE_MGR_LEGACY);
            Class<?> cbClsLegacy = cl.loadClass(MilinkNotificationHelper.CLS_I_SUBSCRIBE_RESULT_LEGACY);
            Method querySubLegacy = subMgrCls.getDeclaredMethod("querySubscription", String.class, cbClsLegacy);
            backend.hookMethod(querySubLegacy, MethodHookCallback.before(param -> {
                if (FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_ALL_APPS, true)
                        && MilinkNotificationHelper.performLegacyExtendedQuerySubscription(
                        param.getThisObject(), (String) param.getArg(0), param.getArg(1))) {
                    param.setResult(null);
                }
            }));
            backend.log("Hooked legacy NotificationSubscribeManger.querySubscription");
        } catch (Throwable ignored) {
        }
        for (String procClsName : new String[]{
                MilinkNotificationHelper.CLS_NOTIFICATION_PROCESSOR,
                MilinkNotificationHelper.CLS_NOTIFICATION_PROCESSOR_LEGACY
        }) {
            try {
                Class<?> procCls = cl.loadClass(procClsName);
                Class<?> msgCls = cl.loadClass("com.xiaomi.dist.notification.common.data.NotificationMessage");
                Method getShowType = procCls.getDeclaredMethod("getNotificationShowType", msgCls);
                backend.hookMethod(getShowType, MethodHookCallback.after(param -> {
                    int orig = ((Number) param.getResult()).intValue();
                    param.setResult(MilinkNotificationHelper.resolveExtendedShowTypeAfter(
                            param.getThisObject(), param.getArg(0), orig));
                }));
                backend.log("Hooked NotificationProcessor.getNotificationShowType in " + procClsName);
                break;
            } catch (Throwable ignored) {
            }
        }
        for (String displayClsName : new String[]{
                MilinkNotificationHelper.CLS_NOTIFICATION_CONTROLLER,
                MilinkNotificationHelper.CLS_NOTIFICATION_PRESENTER_LEGACY
        }) {
            try {
                Class<?> ctrlCls = cl.loadClass(displayClsName);
                Field ctxField = ctrlCls.getDeclaredField("mContext");
                ctxField.setAccessible(true);
                Method createExtras = ctrlCls.getDeclaredMethod(
                        "createNotificationExtras", Bitmap.class, boolean.class, String.class);
                backend.hookMethod(createExtras, MethodHookCallback.before(param -> {
                    if (MilinkNotificationHelper.isNativeNotifyUnlockedForCurrentDevice()
                            && FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_ALL_APPS, true)) {
                        Context ctx = (Context) ctxField.get(param.getThisObject());
                        String pkg = (String) param.getArg(2);
                        Bitmap customBmp = MilinkNotificationHelper.resolveThirdPartyAppIconBitmap(ctx, pkg);
                        if (customBmp != null) {
                            param.setArg(0, customBmp);
                        }
                    }
                }));
                break;
            } catch (Throwable ignored) {
            }
        }
    }

    private static void hookDeviceTypeNameFixes(HookBackend backend, ClassLoader cl) {
        String[] targets = new String[]{
                MilinkBridgeHandler.CLS_DESKTOP_DEVICE_MGR,
                MilinkBridgeHandler.CLS_UNLOCK_MGR
        };
        for (String clsName : targets) {
            try {
                Class<?> cls = cl.loadClass(clsName);
                Method m = MilinkBridgeHandler.findGetDeviceTypeNameMethod(cls);
                if (m != null) {
                    backend.hookMethod(m, MethodHookCallback.before(param -> {
                        Object arg0 = param.getArg(0);
                        if (arg0 instanceof Number) {
                            param.setResult(MilinkBridgeHandler.resolveDeviceTypeName(
                                    ((Number) arg0).intValue()
                            ));
                        }
                    }));
                    backend.log("Hooked getDeviceTypeName fix in " + clsName);
                }
            } catch (Throwable t) {
                backend.log("Failed to hook getDeviceTypeName in " + clsName + ": " + t.getMessage());
            }
        }
    }

    private static void hookBridgeProviderCall(HookBackend backend, ClassLoader cl) {
        MethodHookCallback bridgeCallback = MethodHookCallback.before(param -> {
            String method = (String) param.getArg(0);
            if (BridgeProtocol.CALL_METHOD_BRIDGE.equals(method)) {
                ContentProvider provider = (ContentProvider) param.getThisObject();
                String arg = (String) param.getArg(1);
                Bundle extras = (Bundle) param.getArg(2);
                Bundle handled = MilinkBridgeHandler.handleProviderCall(provider, method, arg, extras);
                if (handled != null) {
                    param.setResult(handled);
                }
            }
        });
        try {
            Method callMethod = ContentProvider.class.getDeclaredMethod(
                    "call", String.class, String.class, Bundle.class
            );
            backend.hookMethod(callMethod, bridgeCallback);
            backend.log("Hooked ContentProvider.call bridge in com.milink.service");
        } catch (Throwable t) {
            backend.log("Failed to hook ContentProvider.call in milink: " + t.getMessage());
        }
        try {
            Class<?> subProviderCls = cl.loadClass(MilinkNotificationHelper.CLS_SUB_RESULTS_PROVIDER);
            Method subCall = subProviderCls.getDeclaredMethod("call", String.class, String.class, Bundle.class);
            backend.hookMethod(subCall, bridgeCallback);
            backend.log("Hooked SubResultsProvider.call bridge in com.milink.service");
        } catch (Throwable ignored) {
        }
    }

    private static void hookSettingsEntries(HookBackend backend, ClassLoader cl) {
        final String modulePkg = backend.getModulePackageName();
        for (MilinkSettingsEntryHelper.EntryTarget target : MilinkSettingsEntryHelper.ENTRY_TARGETS) {
            try {
                Class<?> fragCls = cl.loadClass(target.fragmentClass);
                MethodHookCallback injectCallback = MethodHookCallback.after(param ->
                        MilinkSettingsEntryHelper.injectPreferenceEntry(
                                param.getThisObject(),
                                cl,
                                modulePkg,
                                target,
                                FeatureConfig.isEnabled(FeatureConfig.KEY_INJECT_MILINK_SETTINGS, true)
                        ));
                try {
                    Method onCreatePref = fragCls.getDeclaredMethod("onCreatePreferences", Bundle.class, String.class);
                    backend.hookMethod(onCreatePref, injectCallback);
                } catch (Throwable ignored) {
                }
                try {
                    Method onResume = fragCls.getDeclaredMethod("onResume");
                    backend.hookMethod(onResume, injectCallback);
                } catch (Throwable ignored) {
                }
                backend.log("Hooked settings entry in " + target.fragmentClass);
            } catch (Throwable ignored) {
            }
        }
    }

    /**
     * 为“设备互联”设置界面中的已允许设备项增加长按删除功能
     * Hook 目标：miuix.preference.CheckBoxPreference.onBindViewHolder
     * 仅当 preference 为 DeviceCheckBoxPreference 时激活长按弹窗
     */
    private static void hookDeviceItemLongClick(HookBackend backend, ClassLoader cl) {
        try {
            Class<?> prefClass = cl.loadClass("miuix.preference.CheckBoxPreference");
            Method targetMethod = null;
            for (Method m : prefClass.getDeclaredMethods()) {
                if ("onBindViewHolder".equals(m.getName()) && m.getParameterTypes().length == 1) {
                    targetMethod = m;
                    break;
                }
            }

            if (targetMethod == null) {
                backend.log("Failed to find onBindViewHolder method on CheckBoxPreference");
                return;
            }

            Method getTitleMethod = prefClass.getMethod("getTitle");
            getTitleMethod.setAccessible(true);

            Method getKeyMethod = prefClass.getMethod("getKey");
            getKeyMethod.setAccessible(true);

            Method getParentMethod;
            try {
                getParentMethod = prefClass.getMethod("getParent");
                getParentMethod.setAccessible(true);
            } catch (Throwable ignored) {
                getParentMethod = null;
            }
            final Method finalGetParentMethod = getParentMethod;

            backend.hookMethod(targetMethod, MethodHookCallback.after(param -> {
                Object preference = param.getThisObject();
                if (preference == null) return;

                String prefClassName = preference.getClass().getName();
                if (!"com.miui.circulate.world.ui.connectivitysettings.device.DeviceCheckBoxPreference".equals(prefClassName)) {
                    return;
                }

                Object holder = param.getArg(0);
                if (holder == null) return;

                View itemView = findItemView(holder);
                if (itemView == null) return;

                itemView.setOnLongClickListener(v -> {
                    if (!FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_MILINK_DELETE_DEVICE, true)) {
                        return false;
                    }
                    try {
                        v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);

                        Context context = v.getContext();
                        Activity activity = findActivity(context);

                        CharSequence title = (CharSequence) getTitleMethod.invoke(preference);
                        String deviceName = title != null ? title.toString() : "未知设备";
                        String deviceId = (String) getKeyMethod.invoke(preference);

                        if (deviceId == null || deviceId.isEmpty()) {
                            return false;
                        }

                        final String targetFeature = resolveFeatureName(activity);
                        final Context dialogContext = activity != null ? activity : context;

                        showDeleteConfirmDialog(backend, dialogContext, cl, deviceName, () -> {
                            try {
                                Bundle extras = new Bundle();
                                extras.putString("deviceId", deviceId);

                                context.getContentResolver().call(
                                        Uri.parse("content://com.milink.settingsprovider/deviceInfo"),
                                        "deleteDevice",
                                        targetFeature,
                                        extras
                                );

                                hideOrRemovePreference(preference, itemView, finalGetParentMethod);

                                Toast.makeText(context, "已删除设备: " + deviceName, Toast.LENGTH_SHORT).show();
                                backend.log("Successfully deleted device: " + deviceId + " (" + deviceName + ") for feature: " + targetFeature);
                            } catch (Throwable t) {
                                backend.log("Failed to delete device: " + t.getMessage());
                                Toast.makeText(context, "删除失败: " + t.getMessage(), Toast.LENGTH_SHORT).show();
                            }
                        });

                        return true;
                    } catch (Throwable t) {
                        backend.log("Error in onLongClick: " + t.getMessage());
                        return false;
                    }
                });
            }));

            backend.log("Hooked miuix.preference.CheckBoxPreference for DeviceCheckBoxPreference deletion");
        } catch (Throwable t) {
            backend.log("Failed to hook DeviceCheckBoxPreference: " + t.getMessage());
        }
    }

    private static String resolveFeatureName(Activity activity) {
        if (activity != null) {
            if (activity.getIntent() != null) {
                String extraKey = activity.getIntent().getStringExtra("extra_pref_key");
                if (extraKey != null && extraKey.startsWith("text_pref_key_")) {
                    return extraKey.substring(14);
                }
            }

            String fragmentFeature = resolveFeatureFromFragments(activity);
            if (fragmentFeature != null) {
                return fragmentFeature;
            }

            if (activity.getClass().getName().endsWith("FeatureNotificationActivity")) {
                return "share_notification";
            }
        }
        return "share_launcher";
    }

    private static String resolveFeatureFromFragments(Activity activity) {
        try {
            Method getSfm = activity.getClass().getMethod("getSupportFragmentManager");
            Object fm = getSfm.invoke(activity);
            if (fm == null) return null;

            Method getFragments = fm.getClass().getMethod("getFragments");
            List<?> fragments = (List<?>) getFragments.invoke(fm);
            if (fragments == null) return null;

            String fallback = null;
            for (Object frag : fragments) {
                if (frag == null) continue;
                try {
                    Method getArgs = frag.getClass().getMethod("getArguments");
                    Bundle args = (Bundle) getArgs.invoke(frag);
                    if (args != null) {
                        String extraKey = args.getString("extra_pref_key");
                        if (extraKey != null && extraKey.startsWith("text_pref_key_")) {
                            String feature = extraKey.substring(14);
                            Method isVisible = frag.getClass().getMethod("isVisible");
                            if (Boolean.TRUE.equals(isVisible.invoke(frag))) {
                                return feature;
                            }
                            fallback = feature;
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
            return fallback;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void hideOrRemovePreference(Object preference, View itemView, Method getParentMethod) {
        try {
            Object parent = getParentMethod != null ? getParentMethod.invoke(preference) : null;
            if (parent != null) {
                try {
                    for (Method m : parent.getClass().getMethods()) {
                        if ("removePreference".equals(m.getName()) && m.getParameterTypes().length == 1) {
                            m.setAccessible(true);
                            m.invoke(parent, preference);
                            return;
                        }
                    }
                } catch (Throwable ignored) {
                }

                if ("com.miui.circulate.world.ui.connectivitysettings.device.DeviceCategory".equals(parent.getClass().getName())) {
                    try {
                        Method parentSetVisible = parent.getClass().getMethod("setVisible", boolean.class);
                        parentSetVisible.setAccessible(true);
                        parentSetVisible.invoke(parent, false);
                    } catch (Throwable ignored) {
                    }
                }
            }

            Method setVisible = preference.getClass().getMethod("setVisible", boolean.class);
            setVisible.setAccessible(true);
            setVisible.invoke(preference, false);
        } catch (Throwable t) {
            itemView.setVisibility(View.GONE);
        }
    }

    private static View findItemView(Object holder) {
        Class<?> clazz = holder.getClass();
        while (clazz != null && clazz != Object.class) {
            try {
                Field f = clazz.getDeclaredField("itemView");
                f.setAccessible(true);
                View v = (View) f.get(holder);
                if (v != null) return v;
            } catch (Throwable ignored) {
            }
            clazz = clazz.getSuperclass();
        }
        return null;
    }

    private static void showDeleteConfirmDialog(
            HookBackend backend, Context context, ClassLoader hostCl, String deviceName, Runnable onConfirm) {
        String title = "删除设备";
        String message = "确定要删除设备「" + deviceName + "」吗？\n删除后如需再次使用，重新连接即可恢复。";

        DialogInterface.OnClickListener cancelListener = (dialog, which) -> dialog.dismiss();
        DialogInterface.OnClickListener confirmListener = (dialog, which) -> {
            dialog.dismiss();
            if (onConfirm != null) onConfirm.run();
        };

        ClassLoader[] loaders = new ClassLoader[]{context.getClassLoader(), hostCl};
        Class<?> builderClass = findMiuixBuilderClass(loaders);

        if (builderClass != null) {
            try {
                Object builder = builderClass.getConstructor(Context.class).newInstance(context);

                boolean configured = applyAlertParamsDirectly(backend, builder, title, message, cancelListener, confirmListener);
                if (!configured) {
                    configured = applyBuilderMethodsFallback(builderClass, builder, title, message, cancelListener, confirmListener);
                }

                if (configured) {
                    Method createMethod = findCreateMethod(builderClass);
                    Object dialog = createMethod != null ? createMethod.invoke(builder) : null;
                    if (dialog != null) {
                        Method showMethod = dialog.getClass().getMethod("show");
                        showMethod.invoke(dialog);

                        try {
                            Method getButtonMethod = dialog.getClass().getMethod("getButton", int.class);
                            Button positiveBtn = (Button) getButtonMethod.invoke(dialog, DialogInterface.BUTTON_POSITIVE);
                            if (positiveBtn != null) {
                                positiveBtn.setTextColor(0xFFF44336);
                            }
                        } catch (Throwable ignored) {
                        }
                        return;
                    }
                }
            } catch (Throwable t) {
                backend.log("Failed to show miuix dialog, falling back to AOSP dialog: " + t.getMessage());
            }
        }

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (d, which) -> {
                    if (onConfirm != null) onConfirm.run();
                })
                .create();
        dialog.show();

        try {
            Button positiveBtn = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
            if (positiveBtn != null) {
                positiveBtn.setTextColor(0xFFF44336);
            }
        } catch (Throwable ignored) {
        }
    }

    private static Class<?> findMiuixBuilderClass(ClassLoader[] loaders) {
        String[] knownNames = new String[]{
                "miuix.appcompat.app.AlertDialog$Builder",
                "miuix.appcompat.app.u$a",
                "miuix.appcompat.app.t$a"
        };
        for (ClassLoader cl : loaders) {
            if (cl == null) continue;
            for (String name : knownNames) {
                try {
                    Class<?> cls = cl.loadClass(name);
                    if (isValidAlertDialogBuilder(cls)) return cls;
                } catch (Throwable ignored) {
                }
            }
            for (char c = 'a'; c <= 'z'; c++) {
                try {
                    Class<?> cls = cl.loadClass("miuix.appcompat.app." + c + "$a");
                    if (isValidAlertDialogBuilder(cls)) return cls;
                } catch (Throwable ignored) {
                }
            }
        }
        return null;
    }

    private static boolean isValidAlertDialogBuilder(Class<?> cls) {
        if (cls == null) return false;
        try {
            cls.getConstructor(Context.class);
        } catch (Throwable t) {
            return false;
        }
        for (Field f : cls.getDeclaredFields()) {
            if (f.getType().getName().endsWith("AlertController$AlertParams")) {
                return true;
            }
        }
        return false;
    }

    private static boolean applyAlertParamsDirectly(
            HookBackend backend,
            Object builder,
            String title,
            String message,
            DialogInterface.OnClickListener cancelListener,
            DialogInterface.OnClickListener confirmListener
    ) {
        try {
            Object alertParams = null;
            for (Field f : builder.getClass().getDeclaredFields()) {
                if (f.getType().getName().endsWith("AlertController$AlertParams")) {
                    f.setAccessible(true);
                    alertParams = f.get(builder);
                    break;
                }
            }
            if (alertParams == null) return false;

            Class<?> paramsClass = alertParams.getClass();
            setField(paramsClass, alertParams, "mTitle", title);
            setField(paramsClass, alertParams, "mMessage", message);
            setField(paramsClass, alertParams, "mNegativeButtonText", "取消");
            setField(paramsClass, alertParams, "mNegativeButtonListener", cancelListener);
            setField(paramsClass, alertParams, "mPositiveButtonText", "删除");
            setField(paramsClass, alertParams, "mPositiveButtonListener", confirmListener);
            setField(paramsClass, alertParams, "mCancelable", true);
            return true;
        } catch (Throwable t) {
            backend.log("Direct AlertParams injection failed: " + t.getMessage());
            return false;
        }
    }

    private static void setField(Class<?> clazz, Object target, String fieldName, Object value) throws Exception {
        Class<?> cur = clazz;
        while (cur != null && cur != Object.class) {
            try {
                Field f = cur.getDeclaredField(fieldName);
                f.setAccessible(true);
                f.set(target, value);
                return;
            } catch (NoSuchFieldException ignored) {
                cur = cur.getSuperclass();
            }
        }
        throw new NoSuchFieldException(fieldName);
    }

    private static boolean applyBuilderMethodsFallback(
            Class<?> builderClass,
            Object builder,
            String title,
            String message,
            DialogInterface.OnClickListener cancelListener,
            DialogInterface.OnClickListener confirmListener
    ) {
        try {
            Method setTitle = findMethod(builderClass, new String[]{"setTitle", "C", "z"}, CharSequence.class);
            Method setMessage = findMethod(builderClass, new String[]{"setMessage", "p", "m"}, CharSequence.class);
            Method setNegative = findMethod(builderClass, new String[]{"setNegativeButton", "s", "p"}, CharSequence.class, DialogInterface.OnClickListener.class);
            Method setPositive = findMethod(builderClass, new String[]{"setPositiveButton", "y", "v"}, CharSequence.class, DialogInterface.OnClickListener.class);
            if (setTitle == null || setMessage == null || setNegative == null || setPositive == null) {
                return false;
            }
            setTitle.invoke(builder, title);
            setMessage.invoke(builder, message);
            setNegative.invoke(builder, "取消", cancelListener);
            setPositive.invoke(builder, "删除", confirmListener);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static Method findCreateMethod(Class<?> builderClass) {
        Method directCreate = findMethod(builderClass, new String[]{"create", "a"});
        if (directCreate != null && Dialog.class.isAssignableFrom(directCreate.getReturnType())) {
            return directCreate;
        }
        for (Method m : builderClass.getMethods()) {
            if (m.getParameterTypes().length == 0 && Dialog.class.isAssignableFrom(m.getReturnType())) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    private static Method findMethod(Class<?> clazz, String[] candidateNames, Class<?>... paramTypes) {
        for (String name : candidateNames) {
            try {
                Method m = clazz.getMethod(name, paramTypes);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
            }
        }
        return null;
    }

    private static void hookFusionCenterMacValid(HookBackend backend, ClassLoader cl) {
        // 1. MiuiPlusClient.isDeviceValid: allow Mac without forging is_support_remote_control
        Class<?> clientCls = tryLoadClass(cl, "com.miui.circulate.api.protocol.miuiplus.MiuiPlusClient");
        Class<?> remoteInfoCls = tryLoadClass(cl, "com.xiaomi.mirror.RemoteDeviceInfo");
        if (clientCls != null && remoteInfoCls != null) {
            try {
                Method isValid = clientCls.getDeclaredMethod("isDeviceValid", remoteInfoCls);
                Method getPlatform = remoteInfoCls.getMethod("getPlatform");
                Method isLyraM = remoteInfoCls.getMethod("isLyra");
                Method getAcctM = remoteInfoCls.getMethod("getAccountStatus");
                Method isSendAppM = remoteInfoCls.getMethod("isSupportSendApp");
                backend.hookMethod(isValid, MethodHookCallback.after(param -> {
                    if (!FeatureConfig.isEnabled(FeatureConfig.KEY_FUSION_CENTER_MAC_COMMON_PC)) {
                        return;
                    }
                    if (!Boolean.FALSE.equals(param.getResult())) {
                        return;
                    }
                    Object arg0 = param.getArg(0);
                    if (arg0 == null) {
                        return;
                    }
                    try {
                        String platform = (String) getPlatform.invoke(arg0);
                        boolean isLyra = Boolean.TRUE.equals(isLyraM.invoke(arg0));
                        int acctStatus = ((Number) getAcctM.invoke(arg0)).intValue();
                        boolean sendApp = Boolean.TRUE.equals(isSendAppM.invoke(arg0));
                        if (MirrorDeviceCompatHelper.shouldAllowMacInFusionCenter(
                                platform, isLyra, acctStatus, sendApp)) {
                            param.setResult(true);
                        }
                    } catch (Throwable ignored) {
                    }
                }));
                backend.log("Hooked MiuiPlusClient.isDeviceValid for Mac fusion center visibility");
            } catch (Throwable t) {
                backend.log("Skip MiuiPlusClient.isDeviceValid hook: " + t.getMessage());
            }
        }

        // 2. Old com.milink.service fallback: map Mac/CommonPc to Windows when native cards are absent
        final Class<?> macCardCls = tryLoadClass(cl, "com.miui.circulate.world.sticker.blecard.MacCard");
        final Class<?> commonPcCardCls = tryLoadClass(cl, "com.miui.circulate.world.sticker.blecard.CommonPcCard");
        final boolean supportsMacCard = macCardCls != null;
        final boolean supportsCommonPcCard = commonPcCardCls != null;
        if (clientCls != null && remoteInfoCls != null && (!supportsMacCard || !supportsCommonPcCard)) {
            try {
                Method convertMethod = clientCls.getDeclaredMethod("convertRemoteDeviceInfo", remoteInfoCls);
                Method getPlatform = remoteInfoCls.getMethod("getPlatform");
                backend.hookMethod(convertMethod, MethodHookCallback.after(param -> {
                    if (!FeatureConfig.isEnabled(FeatureConfig.KEY_FUSION_CENTER_MAC_COMMON_PC)) {
                        return;
                    }
                    Object info = param.getArg(0);
                    Object result = param.getResult();
                    if (info == null || result == null) {
                        return;
                    }
                    try {
                        String platform = (String) getPlatform.invoke(info);
                        Field typeField = result.getClass().getField("devicesType");
                        String curType = typeField.get(result) instanceof String
                                ? (String) typeField.get(result)
                                : null;
                        String compat = MirrorDeviceCompatHelper.resolveCompatCirculateDeviceType(
                                platform, curType, supportsMacCard, supportsCommonPcCard);
                        if (compat != null && !compat.equals(curType)) {
                            typeField.set(result, compat);
                        }
                    } catch (Throwable ignored) {
                    }
                }));
                backend.log("Hooked MiuiPlusClient.convertRemoteDeviceInfo legacy fallback (macCard="
                        + supportsMacCard + ", commonPcCard=" + supportsCommonPcCard + ")");
            } catch (Throwable t) {
                backend.log("Skip convertRemoteDeviceInfo legacy fallback: " + t.getMessage());
            }
        }

        // 3. Real remote-control gating + MacCard「妙享桌面」entry
        Class<?> bleViewCls = tryLoadClass(cl, "com.miui.circulate.world.sticker.blecard.BleView");
        if (bleViewCls == null || (macCardCls == null && commonPcCardCls == null)) {
            return;
        }

        // 3a. BleView.O2(boolean skipSupportCheck, ...) -> force real plugin.z(deviceId) check for Mac/CommonPc
        try {
            Method initRc = null;
            for (Method m : bleViewCls.getDeclaredMethods()) {
                Class<?>[] params = m.getParameterTypes();
                if ("O2".equals(m.getName()) && params.length == 2 && params[0] == boolean.class) {
                    initRc = m;
                    break;
                }
            }
            if (initRc != null) {
                backend.hookMethod(initRc, MethodHookCallback.before(param -> {
                    if (!FeatureConfig.isEnabled(FeatureConfig.KEY_FUSION_CENTER_MAC_COMMON_PC)) {
                        return;
                    }
                    Object self = param.getThisObject();
                    boolean isTargetCard = (macCardCls != null && macCardCls.isInstance(self))
                            || (commonPcCardCls != null && commonPcCardCls.isInstance(self));
                    if (isTargetCard && Boolean.TRUE.equals(param.getArg(0))) {
                        param.setArg(0, Boolean.FALSE);
                    }
                }));
                backend.log("Hooked BleView.O2 for real remote-control capability check");
            }
        } catch (Throwable t) {
            backend.log("Skip BleView.O2 hook: " + t.getMessage());
        }

        // 3b. BleView.k4() -> hide RemoteControl button cleanly on MacCard when unsupported/status==0
        if (macCardCls != null) {
            try {
                Method updateRcUi = bleViewCls.getDeclaredMethod("k4");
                final Method getMRemoteControl = bleViewCls.getMethod("getMRemoteControl");
                final Method getMHandler = bleViewCls.getMethod("getMHandler");
                backend.hookMethod(updateRcUi, MethodHookCallback.before(param -> {
                    if (!FeatureConfig.isEnabled(FeatureConfig.KEY_FUSION_CENTER_MAC_COMMON_PC)) {
                        return;
                    }
                    Object self = param.getThisObject();
                    if (!macCardCls.isInstance(self)) {
                        return;
                    }
                    boolean supported = getBooleanField(bleViewCls, self, "D0", false);
                    int status = getIntField(bleViewCls, self, "E0", 0);
                    if (supported && status != 0) {
                        return;
                    }
                    try {
                        View remoteCtrl = (View) getMRemoteControl.invoke(self);
                        if (remoteCtrl != null && remoteCtrl.getVisibility() == View.VISIBLE
                                && remoteCtrl.getHeight() > 0) {
                            Object handler = getMHandler.invoke(self);
                            if (handler instanceof Handler) {
                                ((Handler) handler).sendEmptyMessage(9);
                            } else {
                                remoteCtrl.setVisibility(View.GONE);
                            }
                        } else if (remoteCtrl != null) {
                            remoteCtrl.setVisibility(View.GONE);
                        }
                    } catch (Throwable ignored) {
                    }
                    param.setResult(null);
                }));
                backend.log("Hooked BleView.k4 to hide unsupported remote-control on MacCard");
            } catch (Throwable t) {
                backend.log("Skip BleView.k4 hook: " + t.getMessage());
            }

            // 3c. MacCard.C2() -> clear hardcoded remote-control flag and enable desktopSupported
            try {
                Method initMacFlag = macCardCls.getDeclaredMethod("C2");
                final Method setRcSupported = bleViewCls.getMethod("setRemoteControlSupported", boolean.class);
                final Method setRcStatus = bleViewCls.getMethod("setRemoteControlStatus", int.class);
                final Method setDesktopSupported = bleViewCls.getMethod("setDesktopSupported", boolean.class);
                backend.hookMethod(initMacFlag, MethodHookCallback.after(param -> {
                    if (!FeatureConfig.isEnabled(FeatureConfig.KEY_FUSION_CENTER_MAC_COMMON_PC)) {
                        return;
                    }
                    Object self = param.getThisObject();
                    if (self == null) return;
                    try {
                        setRcSupported.invoke(self, Boolean.FALSE);
                        setRcStatus.invoke(self, 0);
                        setDesktopSupported.invoke(self, Boolean.TRUE);
                    } catch (Throwable ignored) {
                    }
                }));
                backend.log("Hooked MacCard.C2 for desktopSupported & real remote-control flags");
            } catch (Throwable t) {
                backend.log("Skip MacCard.C2 hook: " + t.getMessage());
            }

            // 3c-2. MacCard desktop resource getters return -1 natively; supply CommonPc resources
            String[][] macDesktopRes = new String[][]{
                    {"getDesktopIcon", "drawable", "com.miui.circulate.world.R$drawable", "circulate_share_mobile_launcher_icon_active"},
                    {"getDesktopTitle", "string", "com.miui.circulate.world.R$string", "circulate_pc_card_using_desktop"},
                    {"getDisConnectDesktopIcon", "drawable", "com.miui.circulate.world.R$drawable", "circulate_share_mobile_launcher_icon"},
                    {"getDisConnectDesktopTitle", "string", "com.miui.circulate.world.R$string", "circulate_pc_card_use_desktop"},
                    {"getSinkDesktopTitle", "string", "com.miui.circulate.world.R$string", "circulate_pc_card_using_desktop"}
            };
            int hookedResCount = 0;
            for (String[] entry : macDesktopRes) {
                final String methodName = entry[0];
                final String defType = entry[1];
                final String rClassName = entry[2];
                final String resName = entry[3];
                try {
                    Method getter = macCardCls.getDeclaredMethod(methodName);
                    backend.hookMethod(getter, MethodHookCallback.after(param -> {
                        if (!FeatureConfig.isEnabled(FeatureConfig.KEY_FUSION_CENTER_MAC_COMMON_PC)) {
                            return;
                        }
                        Object res = param.getResult();
                        if (res instanceof Number && ((Number) res).intValue() > 0) {
                            return;
                        }
                        Object self = param.getThisObject();
                        if (!(self instanceof View)) {
                            return;
                        }
                        int resId = resolveHostRField(cl, rClassName, resName, (View) self, defType);
                        if (resId > 0) {
                            param.setResult(resId);
                        }
                    }));
                    hookedResCount++;
                } catch (Throwable t) {
                    backend.log("Skip MacCard." + methodName + " hook: " + t.getMessage());
                }
            }
            backend.log("Hooked " + hookedResCount + "/5 MacCard desktop resource getters");

            // 3d. MacCard.E2() -> inject missing use_home_screen SynergyView, preserve cardH, wire mUseHome
            try {
                Method initMacView = macCardCls.getDeclaredMethod("E2");
                final Method getMRemoteControl = bleViewCls.getMethod("getMRemoteControl");
                final Method getCardH = bleViewCls.getMethod("getCardH");
                final Method setCardH = bleViewCls.getMethod("setCardH", int.class);
                final Method isLandscapeU2 = bleViewCls.getMethod("U2");
                final Method initUseHomeView = bleViewCls.getMethod("Q2");
                final Method getMUseHome = bleViewCls.getMethod("getMUseHome");
                final Method getMHandler = bleViewCls.getMethod("getMHandler");
                final Method getMInfo = bleViewCls.getMethod("getMInfo");
                final Method isActiveA3 = bleViewCls.getMethod("a3");
                final Method isActiveZ2 = bleViewCls.getMethod("Z2");
                final Method getIsMirrorOpen = bleViewCls.getMethod("getMIsMirrorDesktopOpen");
                final Method closeMirrorToRemote = findOneArgMethodByName(bleViewCls, "B1");
                final Method closeMirrorD1 = findOneArgMethodByName(bleViewCls, "D1");
                final Method pushDesktop = findOneArgMethodByName(bleViewCls, "H3");
                final Method openFallbackU1 = bleViewCls.getMethod("u1");
                final Method setDeskDuration = bleViewCls.getMethod("setMMirrorDeskDuration", long.class);
                backend.hookMethod(initMacView, new MethodHookCallback() {
                    @Override
                    public void before(HookParam param) {
                        if (!FeatureConfig.isEnabled(FeatureConfig.KEY_FUSION_CENTER_MAC_COMMON_PC)) {
                            return;
                        }
                        Object self = param.getThisObject();
                        if (self == null) return;
                        try {
                            ensureMacUseHomeView(cl, self, getMRemoteControl);
                            Object cardH = getCardH.invoke(self);
                            if (cardH instanceof Number) {
                                param.setExtra(((Number) cardH).intValue());
                            }
                        } catch (Throwable t) {
                            Throwable cause = unwrapCause(t);
                            backend.log("MacCard.E2 before hook error: " + cause);
                        }
                    }

                    @Override
                    public void after(HookParam param) {
                        if (!FeatureConfig.isEnabled(FeatureConfig.KEY_FUSION_CENTER_MAC_COMMON_PC)) {
                            return;
                        }
                        final Object self = param.getThisObject();
                        if (self == null) return;
                        try {
                            if (ensureMacUseHomeView(cl, self, getMRemoteControl) == null) {
                                backend.log("MacCard.E2 hook error: failed to ensure use_home_screen view");
                                return;
                            }
                            if (!Boolean.TRUE.equals(isLandscapeU2.invoke(self))
                                    && param.getExtra() instanceof Integer) {
                                int saved = (Integer) param.getExtra();
                                int current = ((Number) getCardH.invoke(self)).intValue();
                                if (saved > current) {
                                    setCardH.invoke(self, saved);
                                }
                            }
                            initUseHomeView.invoke(self);
                            final View useHome = (View) getMUseHome.invoke(self);
                            if (useHome == null) return;
                            if (useHome.getVisibility() != View.VISIBLE || useHome.getHeight() == 0) {
                                Object handler = getMHandler.invoke(self);
                                if (handler instanceof Handler) {
                                    ((Handler) handler).sendEmptyMessage(12);
                                }
                            }
                            final Method isUseHomeBusy = useHome.getClass().getMethod("e");
                            useHome.setOnClickListener(v -> {
                                try {
                                    Object info = getMInfo.invoke(self);
                                    if (Boolean.TRUE.equals(isActiveA3.invoke(self))) {
                                        if (closeMirrorToRemote != null) {
                                            closeMirrorToRemote.invoke(self, info);
                                        }
                                    } else if (Boolean.TRUE.equals(isActiveZ2.invoke(self))) {
                                        if (closeMirrorD1 != null) {
                                            closeMirrorD1.invoke(self, info);
                                        }
                                    } else if (Boolean.TRUE.equals(getIsMirrorOpen.invoke(self))) {
                                        if (!Boolean.TRUE.equals(isUseHomeBusy.invoke(useHome)) && pushDesktop != null) {
                                            pushDesktop.invoke(self, info);
                                            setDeskDuration.invoke(self, System.currentTimeMillis());
                                        }
                                    } else {
                                        openFallbackU1.invoke(self);
                                    }
                                } catch (Throwable t) {
                                    Throwable cause = unwrapCause(t);
                                    backend.log("MacCard mUseHome click error: " + cause);
                                }
                            });
                        } catch (Throwable t) {
                            Throwable cause = unwrapCause(t);
                            backend.log("MacCard.E2 hook error: " + cause);
                        }
                    }
                });
                backend.log("Hooked MacCard.E2 to add desktop mirror entry (mUseHome)");
            } catch (Throwable t) {
                backend.log("Skip MacCard.E2 hook: " + t.getMessage());
            }

            // 3e. BleView.X1(int) (handleDesktopEvent) returns early for MacCard; update state & UI
            try {
                Method handleDesktop = bleViewCls.getDeclaredMethod("X1", int.class);
                final Method getMRemoteControl = bleViewCls.getMethod("getMRemoteControl");
                final Field fS0 = bleViewCls.getDeclaredField("s0");
                final Field fD = bleViewCls.getDeclaredField("D");
                final Method mT4 = bleViewCls.getDeclaredMethod("t4");
                fS0.setAccessible(true);
                fD.setAccessible(true);
                mT4.setAccessible(true);
                backend.hookMethod(handleDesktop, MethodHookCallback.after(param -> {
                    if (!FeatureConfig.isEnabled(FeatureConfig.KEY_FUSION_CENTER_MAC_COMMON_PC)) {
                        return;
                    }
                    Object self = param.getThisObject();
                    if (!macCardCls.isInstance(self)) {
                        return;
                    }
                    try {
                        if (ensureMacUseHomeView(cl, self, getMRemoteControl) == null) {
                            return;
                        }
                        int eventType = ((Number) param.getArg(0)).intValue();
                        fS0.setBoolean(self, eventType == 2);
                        fD.setInt(self, eventType);
                        mT4.invoke(self);
                    } catch (Throwable t) {
                        Throwable cause = unwrapCause(t);
                        backend.log("BleView.X1 MacCard update error: " + cause);
                    }
                }));
                backend.log("Hooked BleView.X1 for MacCard desktop state updates");
            } catch (Throwable t) {
                backend.log("Skip BleView.X1 hook: " + t.getMessage());
            }
        }

        // 3f. Initialize real mIsMirrorDesktopOpen for MacCard & CommonPcCard (matches PcCard.E2)
        try {
            Method getIsMirrorOpen = bleViewCls.getDeclaredMethod("getMIsMirrorDesktopOpen");
            final Method setIsMirrorOpen = bleViewCls.getMethod("setMIsMirrorDesktopOpen", boolean.class);
            final Method getMProvider = bleViewCls.getMethod("getMProvider");
            backend.hookMethod(getIsMirrorOpen, MethodHookCallback.after(param -> {
                if (!FeatureConfig.isEnabled(FeatureConfig.KEY_FUSION_CENTER_MAC_COMMON_PC)) {
                    return;
                }
                if (!Boolean.FALSE.equals(param.getResult())) {
                    return;
                }
                Object self = param.getThisObject();
                boolean isTargetCard = (macCardCls != null && macCardCls.isInstance(self))
                        || (commonPcCardCls != null && commonPcCardCls.isInstance(self));
                if (!isTargetCard) {
                    return;
                }
                if (queryRealMirrorDesktopOpen(self, getMProvider)) {
                    try {
                        setIsMirrorOpen.invoke(self, Boolean.TRUE);
                    } catch (Throwable ignored) {
                    }
                    param.setResult(Boolean.TRUE);
                }
            }));
            backend.log("Hooked BleView.getMIsMirrorDesktopOpen for MacCard/CommonPcCard");
        } catch (Throwable t) {
            backend.log("Skip BleView.getMIsMirrorDesktopOpen hook: " + t.getMessage());
        }
    }

    private static Throwable unwrapCause(Throwable t) {
        return (t instanceof InvocationTargetException && t.getCause() != null) ? t.getCause() : t;
    }

    private static int resolveHostRField(
            ClassLoader cl, String rClassName, String fieldName, View fallbackView, String defType) {
        if (cl != null && rClassName != null && fieldName != null) {
            try {
                Class<?> rCls = cl.loadClass(rClassName);
                Field f = rCls.getField(fieldName);
                int id = f.getInt(null);
                if (id > 0) {
                    return id;
                }
            } catch (Throwable ignored) {
            }
        }
        return resolveHostResId(fallbackView, defType, fieldName);
    }

    private static View ensureMacUseHomeView(ClassLoader cl, Object macCard, Method getMRemoteControl) {
        if (!(macCard instanceof View)) {
            return null;
        }
        View cardView = (View) macCard;
        int useHomeId = resolveHostRField(
                cl, "com.miui.circulate.world.R$id", "use_home_screen", cardView, "id");
        if (useHomeId <= 0) {
            return null;
        }
        View existing = cardView.findViewById(useHomeId);
        if (existing != null) {
            return existing;
        }
        View remoteCtrl = null;
        try {
            Object rc = getMRemoteControl.invoke(macCard);
            if (rc instanceof View) {
                remoteCtrl = (View) rc;
            }
        } catch (Throwable ignored) {
        }
        ViewGroup container = null;
        if (remoteCtrl != null && remoteCtrl.getParent() instanceof ViewGroup) {
            container = (ViewGroup) remoteCtrl.getParent();
        } else {
            int containerId = resolveHostRField(
                    cl, "com.miui.circulate.world.R$id", "container", cardView, "id");
            if (containerId > 0) {
                View found = cardView.findViewById(containerId);
                if (found instanceof ViewGroup) {
                    container = (ViewGroup) found;
                }
            }
        }
        if (container == null) {
            return null;
        }
        try {
            Class<?> synergyViewCls = cl.loadClass("com.miui.circulate.world.sticker.ui.SynergyView");
            View useHome = (View) synergyViewCls
                    .getConstructor(Context.class)
                    .newInstance(cardView.getContext());
            useHome.setId(useHomeId);
            useHome.setVisibility(View.GONE);
            int itemH = ViewGroup.LayoutParams.WRAP_CONTENT;
            if (remoteCtrl != null && remoteCtrl.getLayoutParams() != null
                    && remoteCtrl.getLayoutParams().height > 0) {
                itemH = remoteCtrl.getLayoutParams().height;
            } else {
                int dimenId = resolveHostRField(
                        cl,
                        "com.miui.circulate.world.R$dimen",
                        "circulate_device_item_height",
                        cardView,
                        "dimen");
                if (dimenId > 0) {
                    itemH = cardView.getResources().getDimensionPixelSize(dimenId);
                }
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, itemH);
            int idx = (remoteCtrl != null) ? container.indexOfChild(remoteCtrl) : -1;
            if (idx > 1) {
                idx -= 1;
            } else if (idx < 0) {
                idx = Math.min(1, container.getChildCount());
            }
            container.addView(useHome, idx, lp);
            return useHome;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean queryRealMirrorDesktopOpen(Object bleView, Method getMProvider) {
        try {
            Object provider = getMProvider.invoke(bleView);
            if (provider != null) {
                Method hMethod = provider.getClass().getMethod("h");
                Object plugin = hMethod.invoke(provider);
                if (plugin != null) {
                    Class<?> cur = plugin.getClass();
                    while (cur != null && cur != Object.class) {
                        for (Field f : cur.getDeclaredFields()) {
                            f.setAccessible(true);
                            Object val = f.get(plugin);
                            if (val != null
                                    && "com.miui.circulate.api.protocol.synergy.SynergyController"
                                    .equals(val.getClass().getName())) {
                                Method getState = val.getClass().getMethod("getMirrorDesktopState");
                                return Boolean.TRUE.equals(getState.invoke(val));
                            }
                        }
                        cur = cur.getSuperclass();
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        if (bleView instanceof View) {
            try {
                Context ctx = ((View) bleView).getContext();
                int shareLauncher = Settings.Secure.getInt(
                        ctx.getContentResolver(), "pref_key_share_launcher_switch", -1);
                if (shareLauncher != -1) {
                    return shareLauncher == 1;
                }
                return Settings.Secure.getInt(
                        ctx.getContentResolver(), "pref_key_mirror_switch", 1) == 1;
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private static int resolveHostResId(View view, String defType, String name) {
        if (view == null) return 0;
        try {
            Context ctx = view.getContext();
            int id = view.getResources().getIdentifier(name, defType, ctx.getPackageName());
            if (id > 0) return id;
            return view.getResources().getIdentifier(name, defType, "com.milink.service");
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static Class<?> tryLoadClass(ClassLoader cl, String name) {
        try {
            return cl.loadClass(name);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method findOneArgMethodByName(Class<?> cls, String name) {
        for (Method m : cls.getMethods()) {
            if (name.equals(m.getName()) && m.getParameterTypes().length == 1) {
                return m;
            }
        }
        return null;
    }

    private static boolean getBooleanField(Class<?> cls, Object obj, String fieldName, boolean fallback) {
        try {
            Field f = cls.getDeclaredField(fieldName);
            f.setAccessible(true);
            return f.getBoolean(obj);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static int getIntField(Class<?> cls, Object obj, String fieldName, int fallback) {
        try {
            Field f = cls.getDeclaredField(fieldName);
            f.setAccessible(true);
            return f.getInt(obj);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static Activity findActivity(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) {
                return (Activity) context;
            }
            context = ((ContextWrapper) context).getBaseContext();
        }
        return null;
    }
}
