package com.xiaomi.mirror.fix.bridge;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * 设备互联 (com.milink.service) 原生跨设备通知解锁与管理助手。
 * 运行在 com.milink.service 各个进程内，由 Hook 点与 MilinkBridgeHandler 共用。
 */
public final class MilinkNotificationHelper {

    public static final String KEY_PAD_RECEIVE_STATE =
            "pref_key_connectivity_share_notification_pad_receive_state";
    public static final String KEY_MI_PHONE_STATE =
            "pref_key_connectivity_share_notification_mi_phone_state";
    public static final String KEY_CONN_SERVICE_STATE =
            "pref_key_connectivity_service_state";
    public static final String KEY_INTERCONNECT_PRIVACY =
            "settings_key_interconnection_privacy_state";

    public static final String CLS_CONNECTIVITY_HELPER =
            "com.miui.circulate.world.ui.connectivitysettings.ConnectivityHelper";
    public static final String CLS_GENERAL_ACTIVITY =
            "com.miui.circulate.world.ui.connectivitysettings.GeneralActivity";
    public static final String EXTRA_PREF_KEY = "extra_pref_key";
    public static final String PREF_KEY_SHARE_NOTIFICATION = "text_pref_key_share_notification";
    public static final String[] CONNECTIVITY_GATE_METHOD_CANDIDATES = new String[]{"z", "y"};
    public static final String CLS_FEATURE_NOTIFICATION_ACTIVITY =
            "com.miui.circulate.world.ui.connectivitysettings.Notification.FeatureNotificationActivity";
    public static final String CLS_NOTIF_DEVICE_MANAGER_UI =
            "com.miui.circulate.world.ui.connectivitysettings.Notification.s";
    public static final String CLS_NOTIF_TRANS_SETTING =
            "com.xiaomi.dist.notification.common.setting.NotificationTransSetting";
    public static final String CLS_NOTIFICATION_HANDLER =
            "com.xiaomi.dist.notification.listener.handle.NotificationHandler";
    public static final String CLS_NOTIFICATION_PROCESSOR =
            "com.xiaomi.dist.notification.trans.client.receive.NotificationProcessor";
    public static final String CLS_NOTIFICATION_PROCESSOR_LEGACY =
            "com.xiaomi.dist.notification.trans.receive.NotificationProcessor";
    public static final String CLS_NOTIFICATION_CONTROLLER =
            "com.xiaomi.dist.notification.handler.NotificationController";
    public static final String CLS_NOTIFICATION_PRESENTER_LEGACY =
            "com.xiaomi.dist.notification.handler.NotificationPresenter";
    public static final String CLS_NOTIFICATION_TO_CLOUD_CLIENT =
            "com.xiaomi.dist.notification.common.cloud.NotificationToCloudClient";
    public static final String CLS_NOTIF_SVC_MESSAGE =
            "com.xiaomi.dist.notification.trans.NotifTransSvcMessage";
    public static final String CLS_NOTIF_SVC_MESSAGE_SERVER_LEGACY =
            "com.xiaomi.dist.notification.trans.server.NotifTransSvcMessageServer";
    public static final String CLS_SERVER_LOADER_LEGACY =
            "com.xiaomi.dist.notification.trans.server.ServerLoader";
    public static final String CLS_NOTIF_TRANS_LOADER =
            "com.xiaomi.dist.notification.trans.NotifTransLoader";
    public static final String CLS_NOTIF_TRANS_MANAGER =
            "com.xiaomi.dist.notification.listener.trans.NotifTransManager";
    public static final String CLS_MESSAGE_ENTITY =
            "com.xiaomi.dist.notification.trans.server.MessageEntity";
    public static final String CLS_SUBSCRIBE_CONTROLLER =
            "com.xiaomi.dist.notification.trans.client.sub.SubscribeController";
    public static final String CLS_SUBSCRIBE_CONTROLLER_LEGACY =
            "com.xiaomi.dist.notification.trans.receive.SubscribeController";
    public static final String CLS_SUBSCRIBE_CALLBACK_1 =
            "com.xiaomi.dist.notification.trans.client.sub.SubscribeController$1";
    public static final String CLS_SUBSCRIBE_CALLBACK_2 =
            "com.xiaomi.dist.notification.trans.client.sub.SubscribeController$2";
    public static final String CLS_NOTIF_SUBSCRIBE_MGR_LEGACY =
            "com.xiaomi.dist.notification.trans.receive.NotificationSubscribeManger";
    public static final String CLS_NOTIF_SUBSCRIBE_CB1_LEGACY =
            "com.xiaomi.dist.notification.trans.receive.NotificationSubscribeManger$1";
    public static final String CLS_NOTIF_SUBSCRIBE_CB2_LEGACY =
            "com.xiaomi.dist.notification.trans.receive.NotificationSubscribeManger$2";
    public static final String CLS_LYRA_DISCOVER =
            "com.xiaomi.dist.notification.discover.LyraDiscover";
    public static final String CLS_NEARBY_DEVICE_HELPER =
            "com.xiaomi.dist.notification.common.utils.NearbyDeviceHelper";
    public static final String CLS_NOTIF_TRANS_DEVICE_LISTENER =
            "com.xiaomi.dist.notification.listener.trans.NotifTransDeviceListener";
    public static final String CLS_TRANS_DEVICE_MANAGER =
            "com.xiaomi.dist.notification.discover.NotificationTransDeviceManager";
    public static final String CLS_SUBSCRIPTION_MANAGER =
            "com.xiaomi.dist.notification.common.sub.SubscriptionManager";
    public static final String CLS_SUB_RESULTS_PROVIDER =
            "com.xiaomi.dist.notification.common.sub.SubResultsProvider";
    public static final String CLS_NOTIFICATION_BUILDER =
            "com.xiaomi.dist.notification.listener.handle.NotificationBuilder";
    public static final String CLS_APP_NOTIFICATION_FILTER =
            "com.xiaomi.dist.notification.listener.handle.AppNotificationFilter";
    public static final String CLS_SUBSCRIPTION_APP_INFO =
            "com.xiaomi.dist.notification.common.data.DeviceSubInfo$SubscriptionAppInfo";
    public static final String CLS_DEVICE_SUB_INFO =
            "com.xiaomi.dist.notification.common.data.DeviceSubInfo";
    public static final String CLS_NOTIFI_DEVICE =
            "com.xiaomi.dist.notification.discover.NotifiDevice";
    public static final String CLS_I_SUBSCRIBE_RESULT =
            "com.xiaomi.dist.notification.trans.client.sub.ISubscribeResult";
    public static final String CLS_I_SUBSCRIBE_RESULT_LEGACY =
            "com.xiaomi.dist.notification.trans.receive.ISubscribeResult";
    public static final String CLS_APP_PKG_ID =
            "com.xiaomi.dist.notification.handler.utils.AppPkgId";

    private static final String FEATURE_RECEIVE = "notification_receive_feature";
    private static final String FEATURE_TRANS = "notification_trans_feature";
    private static final String CLASS_MMF_APP_CATALOG = "mmf_app_catalog";
    private static final String METHOD_QUERY_APPS = "query_apps";
    private static final String METHOD_APPS_LIST = "apps_list";
    private static final String METHOD_APPS_CHUNK = "apps_chunk";
    private static final int APP_CATALOG_CHUNK_CHARS = 1200;
    private static final String PREF_REMOTE_APPS_CACHE = "mmf_remote_apps_cache";
    private static final long CACHE_FRESH_MS = 5 * 60 * 1000L;

    private static final ExecutorService IO_EXECUTOR = Executors.newCachedThreadPool();
    private static final Map<String, CountDownLatch> PENDING_APP_CATALOG_LATCHES = new ConcurrentHashMap<>();
    private static final Map<String, JSONObject> MEMORY_REMOTE_APPS = new ConcurrentHashMap<>();
    private static final Map<String, ChunkAssembly> APP_CATALOG_CHUNK_BUFFERS = new ConcurrentHashMap<>();

    private static final class ChunkAssembly {
        final int total;
        final String[] parts;
        final long createdAt = System.currentTimeMillis();
        int received = 0;

        ChunkAssembly(int total) {
            this.total = total;
            this.parts = new String[total];
        }
    }

    private static final Map<String, Object> RECENT_BUILT_MESSAGES = new LinkedHashMap<String, Object>(32, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Object> eldest) {
            return size() > 64;
        }
    };
    private static final ThreadLocal<Boolean> FORCE_WLAN_OVERRIDE = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> IN_REDIRECT_TRANS = new ThreadLocal<>();
    private static final NotifyHistoryStore sHistoryStore = new NotifyHistoryStore("mmf_milink_history_v1.json", 300);
    private static final Map<String, String> DEVICE_NAME_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, String> LOCAL_APP_LABEL_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, Long> RECENT_NEARBY_SENDERS = new ConcurrentHashMap<>();
    private static volatile Set<String> sSubscribedTransPkgs = Collections.emptySet();
    private static volatile long sSubscribedPkgsLoadedAtMs = 0L;
    private static volatile long sDeviceNamesWarmedAtMs = 0L;
    private static volatile String sLocalDeviceId = "";
    private static volatile String sLocalDeviceName = "";
    private static volatile ClassLoader sHostClassLoader;
    private static volatile Context sAppContext;

    public static void captureAppContext(Context context) {
        if (context != null) {
            if (sAppContext == null) {
                sAppContext = context.getApplicationContext();
            }
            if (sHostClassLoader == null && context.getClassLoader() != null) {
                sHostClassLoader = context.getClassLoader();
            }
        }
        sHistoryStore.ensureLoaded(sAppContext);
    }

    private MilinkNotificationHelper() {
    }

    public static boolean isPadBuild() {
        try {
            Class<?> buildCls = Class.forName("miui.os.Build");
            Field f = buildCls.getField("IS_TABLET");
            return f.getBoolean(null);
        } catch (Throwable ignored) {
        }
        try {
            Class<?> spCls = Class.forName("android.os.SystemProperties");
            Method get = spCls.getMethod("get", String.class, String.class);
            String chars = (String) get.invoke(null, "ro.build.characteristics", "");
            return chars != null && chars.toLowerCase().contains("tablet");
        } catch (Throwable ignored) {
        }
        return false;
    }

    /**
     * 判断当前设备形态是否具备“已解锁原生跨设备通知基础能力”：
     * 手机端原生自带；平板端需开启平板解锁开关。
     */
    public static boolean isNativeNotifyUnlockedForCurrentDevice() {
        return !isPadBuild() || FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY);
    }

    /**
     * 判断原生跨设备近场接收开关是否应当视为开启（NotificationTransSetting.isPadSwitchEnabled Hook）。
     * - 平板形态：开启平板解锁后，除用户显式关闭 (0) 外，在互联总开关开启时放行接收；
     * - 手机形态：手机本身不写 pad_receive_state (-1)，当开启「突破白名单应用限制」或「双向互通」
     *   且系统互联总开关与隐私授权均开启时，放行 Continuity 本地通道 (noti_post) 投递过来的通知。
     */
    public static boolean isPadReceiveSwitchAllowed(Context context, boolean originalResult) {
        if (originalResult) {
            return true;
        }
        if (context == null) {
            return false;
        }
        if (!isPadBuild()) {
            if (!FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_ALL_APPS, true)
                    && !FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_BIDIRECTIONAL, false)) {
                return false;
            }
            try {
                ContentResolver cr = context.getContentResolver();
                int raw = Settings.Secure.getInt(cr, KEY_PAD_RECEIVE_STATE, -1);
                if (raw == 0) {
                    return false;
                }
                return Settings.Secure.getInt(cr, KEY_CONN_SERVICE_STATE, 0) == 1
                        && Settings.Secure.getInt(cr, KEY_INTERCONNECT_PRIVACY, 0) == 1;
            } catch (Throwable ignored) {
                return false;
            }
        }
        if (!FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY)) {
            return false;
        }
        try {
            ContentResolver cr = context.getContentResolver();
            int raw = Settings.Secure.getInt(cr, KEY_PAD_RECEIVE_STATE, -1);
            if (raw == 0) {
                return false;
            }
            if (raw == 1) {
                return true;
            }
            // 未写入过该键 (-1) 时：开启了平板解锁且互联服务已开启，默认放行接收
            return Settings.Secure.getInt(cr, KEY_CONN_SERVICE_STATE, 0) == 1;
        } catch (Throwable ignored) {
            return true;
        }
    }

    /**
     * 判断订阅/退订云端失败时是否允许本地成功兜底：
     * - 平板端：需要开启平板原生通知解锁；
     * - 手机端：开启「允许发现与连接平板设备」或「突破白名单应用限制」时允许本地成功兜底，
     *   避免云端接口拒绝第三方包名导致对端已订阅但本机未入库。
     */
    public static boolean shouldFallbackSubscribeCloudFailure() {
        if (isPadBuild()) {
            return FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY);
        }
        return FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_BIDIRECTIONAL, false)
                || FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_ALL_APPS, true);
    }

    /**
     * 对于非预置白名单应用通知，仅过滤无交互价值的纯媒体控制、纯进度条及无按钮的前台保活常驻条；
     * 保留带操作按钮的常驻提醒（如安装器确认通知）、焦点通知与验证码通知等。
     */
    public static boolean shouldSkipUnknownOngoing(Context context, ClassLoader cl, StatusBarNotification sbn) {
        captureAppContext(context);
        if (sbn == null || sbn.getNotification() == null) return false;
        if (!isNativeNotifyUnlockedForCurrentDevice()
                || !FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_ALL_APPS, true)) {
            return false;
        }
        try {
            String pkg = sbn.getPackageName();
            if (isKnownAppPkg(context, cl, pkg)) {
                return false;
            }
            Notification n = sbn.getNotification();
            Bundle extras = n.extras;
            boolean hasFocus = extras != null && !TextUtils.isEmpty(extras.getString("miui.focus.param"));
            boolean hasVerify = extras != null && !TextUtils.isEmpty(extras.getString("verify_code"));
            if (hasFocus || hasVerify) {
                return false;
            }
            if (Notification.CATEGORY_TRANSPORT.equals(n.category)
                    || Notification.CATEGORY_PROGRESS.equals(n.category)
                    || Notification.CATEGORY_SERVICE.equals(n.category)) {
                recordOngoingSkipIfSubscribed(context, cl, sbn, "媒体/进度/后台服务类常驻通知已过滤");
                return true;
            }
            if ((n.flags & Notification.FLAG_ONGOING_EVENT) != 0) {
                boolean hasProgress = extras != null
                        && (extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0) > 0
                        || extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false));
                if (hasProgress) {
                    recordOngoingSkipIfSubscribed(context, cl, sbn, "带进度条的常驻通知已过滤");
                    return true;
                }
                boolean isFgService = (n.flags & Notification.FLAG_FOREGROUND_SERVICE) != 0;
                boolean hasActions = n.actions != null && n.actions.length > 0;
                if (isFgService && !hasActions) {
                    recordOngoingSkipIfSubscribed(context, cl, sbn, "无交互按钮的前台常驻通知已过滤");
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /**
     * 拦截 NotificationHandler 云端投递响应中的自动退订逻辑（错误码 24764 / 24765），
     * 防止开启「突破白名单应用限制」时因云端校验差异将本机已订阅的第三方应用清空。
     */
    public static boolean shouldIgnoreCloudUnsubscribeResponse(Object responseBody) {
        if (responseBody == null) return false;
        if (!isNativeNotifyUnlockedForCurrentDevice()
                || !FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_ALL_APPS, true)) {
            return false;
        }
        try {
            int code = ((Number) responseBody.getClass().getMethod("getCode").invoke(responseBody)).intValue();
            return code == 24764 || code == 24765;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 缓存 NotificationBuilder.buildNotificationMessage 刚生成的 NotificationMessage，
     * 供紧随其后的云端投递拦截改走 Continuity 本地通道 (noti_post)。
     */
    public static void cacheBuiltNotificationMessage(
            String targetDeviceId,
            StatusBarNotification sbn,
            Object notificationMessage
    ) {
        if (TextUtils.isEmpty(targetDeviceId) || sbn == null || notificationMessage == null) return;
        String pkg = sbn.getPackageName();
        if (TextUtils.isEmpty(pkg)) return;
        synchronized (RECENT_BUILT_MESSAGES) {
            RECENT_BUILT_MESSAGES.put(targetDeviceId + "|" + pkg, notificationMessage);
        }
    }

    public static boolean isRedirectTransActive() {
        return Boolean.TRUE.equals(IN_REDIRECT_TRANS.get());
    }

    public static void recordOutgoingTransFromHook(
            Object mgrObj,
            String targetDeviceId,
            Object notifMsg,
            boolean isRedirectLocal,
            Throwable error
    ) {
        recordOutgoingTransMessage(
                resolveProcessorContext(mgrObj),
                targetDeviceId,
                notifMsg,
                isRedirectLocal,
                error
        );
    }

    public static void recordOutgoingTransMessage(
            Context context,
            String targetDeviceId,
            Object notifMsg,
            boolean isRedirectLocal,
            Throwable error
    ) {
        captureAppContext(context);
        if (notifMsg == null) return;
        try {
            String pkg = invokeStringGetter(notifMsg, "getPackageName");
            String title = invokeStringGetter(notifMsg, "getTitle");
            String content = invokeStringGetter(notifMsg, "getContent");
            String verifyCode = invokeStringGetter(notifMsg, "getVerifyCode");
            String focusParam = invokeStringGetter(notifMsg, "getFocusParam");
            String modeSuffix = !verifyCode.isEmpty()
                    ? " · 验证码"
                    : (!focusParam.isEmpty() ? " · 含焦点样式" : "");

            String transport = isRedirectLocal
                    ? NotifyHistoryStore.TRANSPORT_REDIRECT_LOCAL
                    : NotifyHistoryStore.TRANSPORT_NEARBY;
            String status = error == null ? NotifyHistoryStore.STATUS_SENT : NotifyHistoryStore.STATUS_FAILED;
            String reason;
            if (error != null) {
                reason = "发送异常: " + (error.getMessage() != null ? error.getMessage() : error.getClass().getSimpleName());
            } else if (isRedirectLocal) {
                reason = "已自动改用附近直连发出" + modeSuffix;
            } else {
                reason = "已通过附近直连发出" + modeSuffix;
            }

            Context bestCtx = context != null ? context : sAppContext;
            ClassLoader cl = bestCtx != null ? bestCtx.getClassLoader() : sHostClassLoader;
            String peerName = resolveDeviceName(bestCtx, cl, targetDeviceId);
            boolean isLiveFocus = error == null && !focusParam.isEmpty() && verifyCode.isEmpty();
            String debugInfo = "transport=" + transport
                    + "; redirect=" + (isRedirectLocal ? 1 : 0)
                    + "; focus=" + (!focusParam.isEmpty() ? 1 : 0)
                    + "; code=" + (!verifyCode.isEmpty() ? 1 : 0)
                    + (error != null ? "; err=" + error.getClass().getSimpleName() + ":" + safeStr(error.getMessage()) : "");
            sHistoryStore.recordCoalesced(
                    bestCtx,
                    NotifyHistoryStore.CHANNEL_MILINK,
                    NotifyHistoryStore.DIR_OUTGOING,
                    pkg,
                    resolveAppLabel(bestCtx, pkg),
                    targetDeviceId,
                    peerName,
                    title,
                    content,
                    transport,
                    status,
                    reason,
                    "",
                    isLiveFocus ? ("milink_focus_out:" + pkg) : "",
                    isLiveFocus ? NotifyHistoryStore.FOCUS_COALESCE_WINDOW_MS : 0L,
                    debugInfo
            );
        } catch (Throwable ignored) {
        }
    }

    public static void recordOutgoingCloudMessage(
            Context context,
            String targetDeviceId,
            String pkgName,
            Throwable error
    ) {
        captureAppContext(context);
        String pkg = safeStr(pkgName).trim();
        Object cachedMsg = null;
        if (!TextUtils.isEmpty(targetDeviceId) && !pkg.isEmpty()) {
            synchronized (RECENT_BUILT_MESSAGES) {
                cachedMsg = RECENT_BUILT_MESSAGES.get(targetDeviceId + "|" + pkg);
            }
        }
        String title = cachedMsg != null ? invokeStringGetter(cachedMsg, "getTitle") : "";
        String content = cachedMsg != null ? invokeStringGetter(cachedMsg, "getContent") : "";
        String verifyCode = cachedMsg != null ? invokeStringGetter(cachedMsg, "getVerifyCode") : "";
        String focusParam = cachedMsg != null ? invokeStringGetter(cachedMsg, "getFocusParam") : "";
        String modeSuffix = !verifyCode.isEmpty()
                ? " · 验证码"
                : (!focusParam.isEmpty() ? " · 含焦点样式" : "");

        String status = error == null ? NotifyHistoryStore.STATUS_SENT : NotifyHistoryStore.STATUS_FAILED;
        String reason = error == null
                ? ("已通过云端发出" + modeSuffix)
                : ("云端发送异常: " + (error.getMessage() != null ? error.getMessage() : error.getClass().getSimpleName()));

        Context bestCtx = context != null ? context : sAppContext;
        ClassLoader cl = bestCtx != null ? bestCtx.getClassLoader() : sHostClassLoader;
        String peerName = resolveDeviceName(bestCtx, cl, targetDeviceId);
        boolean isLiveFocus = error == null && !focusParam.isEmpty() && verifyCode.isEmpty();
        String debugInfo = "transport=cloud"
                + "; focus=" + (!focusParam.isEmpty() ? 1 : 0)
                + "; code=" + (!verifyCode.isEmpty() ? 1 : 0)
                + (error != null ? "; err=" + error.getClass().getSimpleName() + ":" + safeStr(error.getMessage()) : "");
        sHistoryStore.recordCoalesced(
                bestCtx,
                NotifyHistoryStore.CHANNEL_MILINK,
                NotifyHistoryStore.DIR_OUTGOING,
                pkg,
                resolveAppLabel(bestCtx, pkg),
                targetDeviceId,
                peerName,
                title,
                content,
                NotifyHistoryStore.TRANSPORT_CLOUD,
                status,
                reason,
                "",
                isLiveFocus ? ("milink_focus_out:" + pkg) : "",
                isLiveFocus ? NotifyHistoryStore.FOCUS_COALESCE_WINDOW_MS : 0L,
                debugInfo
        );
    }

    private static final long CLOUD_CALLBACK_TIMEOUT_MS = 20_000L;
    private static volatile Handler sCloudTimeoutHandler;

    private static Handler ensureCloudTimeoutHandler() {
        Handler h = sCloudTimeoutHandler;
        if (h != null) return h;
        synchronized (MilinkNotificationHelper.class) {
            if (sCloudTimeoutHandler == null) {
                try {
                    sCloudTimeoutHandler = new Handler(Looper.getMainLooper());
                } catch (Throwable ignored) {
                }
            }
            return sCloudTimeoutHandler;
        }
    }

    /**
     * 包一层云端发送回调：真实结果（成功/失败）返回后再写入历史，
     * 避免异步 HTTP 失败被误记为「已通过小米云端发出」。
     *
     * @return 包装后的回调；若无法包装则返回 null，由调用方按原同步逻辑记录。
     */
    public static Object wrapCloudSendCallback(
            Context context,
            String targetDeviceId,
            String pkgName,
            Object callback
    ) {
        if (callback == null) return null;
        Class<?> callbackIface = findResponseCallbackInterface(callback.getClass());
        if (callbackIface == null) return null;

        final Class<?> proxyIface = callbackIface;
        final AtomicBoolean settled = new AtomicBoolean(false);
        final Handler timeoutHandler = ensureCloudTimeoutHandler();
        final Runnable timeoutTask = () -> {
            if (settled.compareAndSet(false, true)) {
                recordOutgoingCloudMessage(context, targetDeviceId, pkgName,
                        new IllegalStateException("云端 " + (CLOUD_CALLBACK_TIMEOUT_MS / 1000L) + " 秒内未返回结果"));
            }
        };

        final Object proxyCallback;
        try {
            proxyCallback = Proxy.newProxyInstance(proxyIface.getClassLoader(), new Class<?>[]{proxyIface},
                    (proxy, method, args) -> {
                        try {
                            String name = method != null && method.getName() != null ? method.getName() : "";
                            String lower = name.toLowerCase(Locale.ROOT);
                            if (lower.contains("success")) {
                                if (settled.compareAndSet(false, true)) {
                                    cancelTimeout(timeoutHandler, timeoutTask);
                                    recordOutgoingCloudMessage(context, targetDeviceId, pkgName,
                                            extractCloudSuccessFailure(args));
                                }
                            } else if (lower.contains("fail") || lower.contains("error")) {
                                if (settled.compareAndSet(false, true)) {
                                    cancelTimeout(timeoutHandler, timeoutTask);
                                    recordOutgoingCloudMessage(context, targetDeviceId, pkgName,
                                            new IllegalStateException(describeCloudCallbackArgs(args)));
                                }
                            }
                        } catch (Throwable ignored) {
                        }
                        try {
                            return method.invoke(callback, args);
                        } catch (InvocationTargetException ite) {
                            throw ite.getCause() != null ? ite.getCause() : ite;
                        }
                    });
        } catch (Throwable ignored) {
            return null;
        }

        if (timeoutHandler != null) {
            try {
                timeoutHandler.postDelayed(timeoutTask, CLOUD_CALLBACK_TIMEOUT_MS);
            } catch (Throwable ignored) {
            }
        }
        return proxyCallback;
    }

    private static Class<?> findResponseCallbackInterface(Class<?> cls) {
        Class<?> cur = cls;
        while (cur != null) {
            try {
                for (Class<?> itf : cur.getInterfaces()) {
                    if (itf != null && itf.getName().contains("ResponseCallback")) {
                        return itf;
                    }
                }
            } catch (Throwable ignored) {
            }
            cur = cur.getSuperclass();
        }
        return null;
    }

    private static void cancelTimeout(Handler handler, Runnable task) {
        if (handler == null || task == null) return;
        try {
            handler.removeCallbacks(task);
        } catch (Throwable ignored) {
        }
    }

    private static Throwable extractCloudSuccessFailure(Object[] args) {
        if (args == null || args.length == 0) return null;
        int httpCode = -1;
        if (args[0] instanceof Number) {
            httpCode = ((Number) args[0]).intValue();
        }
        Object body = args.length > 1 ? args[1] : null;
        int bizCode = 0;
        String bizResult = "";
        String bizDesc = "";
        String bizReason = "";
        if (body != null) {
            bizCode = invokeIntGetter(body, "getCode", 0);
            bizResult = invokeStringGetter(body, "getResult");
            bizDesc = invokeStringGetter(body, "getDescription");
            bizReason = invokeStringGetter(body, "getReason");
        }
        String detail = !bizReason.isEmpty() ? bizReason : bizDesc;

        if (httpCode > 0 && (httpCode < 200 || httpCode >= 300)) {
            return new IllegalStateException("HTTP " + httpCode + (detail.isEmpty() ? "" : ": " + detail));
        }
        boolean okResult = "ok".equalsIgnoreCase(bizResult);
        if ("error".equalsIgnoreCase(bizResult)
                || (bizCode != 0 && !(bizCode == 200 && okResult))) {
            return new IllegalStateException("云端拒绝 (" + bizCode + ")"
                    + (detail.isEmpty() ? "" : ": " + detail));
        }
        return null;
    }

    private static int invokeIntGetter(Object target, String methodName, int fallback) {
        if (target == null) return fallback;
        try {
            Object val = target.getClass().getMethod(methodName).invoke(target);
            if (val instanceof Number) return ((Number) val).intValue();
        } catch (Throwable ignored) {
        }
        return fallback;
    }

    private static String describeCloudCallbackArgs(Object[] args) {
        if (args == null || args.length == 0) return "未知错误";
        StringBuilder sb = new StringBuilder();
        for (Object arg : args) {
            if (arg == null) continue;
            if (sb.length() > 0) sb.append(", ");
            sb.append(arg);
        }
        return sb.length() > 0 ? sb.toString() : "未知错误";
    }

    /**
     * 在发送端（兼容 17.x 旧版纯云端与 18.x 手机→手机走云端场景）拦截非预置白名单应用的云端投递，
     * 改用本地 Continuity 主题 ("notifi_trans", className="noti_post", methodName="trans") 直发，
     * 彻底绕过小米云端接口 mic/interconnect/v1/notification/trans/notify 的 10008 白名单拦截。
     */
    public static boolean tryRedirectCloudNotifyToLocal(
            Context context,
            ClassLoader cl,
            String targetDeviceId,
            String pkgName
    ) {
        if (context == null || cl == null || TextUtils.isEmpty(targetDeviceId) || TextUtils.isEmpty(pkgName)) {
            return false;
        }
        if (!isNativeNotifyUnlockedForCurrentDevice()
                || !FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_ALL_APPS, true)) {
            return false;
        }
        if (isKnownAppPkg(context, cl, pkgName)) {
            return false;
        }
        Object msg;
        synchronized (RECENT_BUILT_MESSAGES) {
            msg = RECENT_BUILT_MESSAGES.get(targetDeviceId + "|" + pkgName);
        }
        if (msg == null) {
            return false;
        }
        // 1. 18.x 优先通过 NotifTransManager（自带离线队列与重连调度）
        try {
            Class<?> mgrCls = cl.loadClass(CLS_NOTIF_TRANS_MANAGER);
            Object mgr = mgrCls.getMethod("getInstance", Context.class).invoke(null, context);
            if (mgr != null) {
                IN_REDIRECT_TRANS.set(Boolean.TRUE);
                try {
                    mgrCls.getMethod("transNotification", String.class, msg.getClass())
                            .invoke(mgr, targetDeviceId, msg);
                } finally {
                    IN_REDIRECT_TRANS.remove();
                }
                return true;
            }
        } catch (Throwable ignored) {
        }
        // 2. 17.x / 兜底：直接通过 NotifTransLoader 或 ServerLoader 发布 notifi_trans / noti_post 主题消息
        boolean ok = publishContinuityTransMessage(
                context, cl, targetDeviceId, "noti_post", "trans", Collections.singletonMap("message", msg));
        if (ok) {
            recordOutgoingTransMessage(context, targetDeviceId, msg, true, null);
        }
        return ok;
    }

    private static boolean publishContinuityTransMessage(
            Context context,
            ClassLoader cl,
            String targetDeviceId,
            String className,
            String methodName,
            Map<String, Object> fields
    ) {
        if (context == null || cl == null || TextUtils.isEmpty(targetDeviceId)) return false;
        for (String loaderName : new String[]{CLS_NOTIF_TRANS_LOADER, CLS_SERVER_LOADER_LEGACY}) {
            try {
                Class<?> loaderCls = cl.loadClass(loaderName);
                Object loader = loaderCls.getMethod("getInstance").invoke(null);
                if (loader == null) continue;
                Object server = loaderCls.getMethod("getTransServer").invoke(loader);
                if (server == null) {
                    loaderCls.getMethod("start", Context.class).invoke(loader, context);
                    server = loaderCls.getMethod("getTransServer").invoke(loader);
                }
                if (server == null) continue;
                Class<?> entityCls = cl.loadClass(CLS_MESSAGE_ENTITY);
                Object entity = entityCls.getConstructor(String.class, String.class)
                        .newInstance(className, methodName);
                if (fields != null) {
                    Method putMethod = entityCls.getMethod("put", String.class, Object.class);
                    for (Map.Entry<String, Object> entry : fields.entrySet()) {
                        if (!TextUtils.isEmpty(entry.getKey()) && entry.getValue() != null) {
                            putMethod.invoke(entity, entry.getKey(), entry.getValue());
                        }
                    }
                }
                boolean forceWlan = CLASS_MMF_APP_CATALOG.equals(className);
                if (forceWlan) {
                    FORCE_WLAN_OVERRIDE.set(Boolean.TRUE);
                }
                try {
                    server.getClass().getMethod("publish", String.class, entityCls)
                            .invoke(server, targetDeviceId, entity);
                } finally {
                    if (forceWlan) {
                        FORCE_WLAN_OVERRIDE.remove();
                    }
                }
                return true;
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    /**
     * 统一拦截 Continuity "notifi_trans" 通道收到的模块自定义消息（跨设备应用目录同步），
     * 以及 17.x 旧版互联服务 (NotifTransSvcMessageServer) 作为接收端解析 ("noti_post", "trans") 通知。
     */
    public static boolean handleIncomingContinuityMessage(
            Context context,
            ClassLoader cl,
            String senderDeviceId,
            Object msgServer,
            Object messageData,
            boolean isLegacyServer
    ) {
        if (context == null || cl == null || msgServer == null || messageData == null) {
            return false;
        }
        try {
            Class<?> serverCls = msgServer.getClass();
            Method parseMethod = null;
            for (Method m : serverCls.getDeclaredMethods()) {
                if ("parseMessage".equals(m.getName()) && m.getParameterCount() == 1) {
                    parseMethod = m;
                    break;
                }
            }
            if (parseMethod == null) return false;
            parseMethod.setAccessible(true);
            Object entity = parseMethod.invoke(msgServer, messageData);
            if (entity == null) return false;
            Class<?> entityCls = entity.getClass();
            String className = safeStr(entityCls.getMethod("getClassName").invoke(entity));
            String methodName = safeStr(entityCls.getMethod("getMethodName").invoke(entity));

            if (CLASS_MMF_APP_CATALOG.equals(className)) {
                Method getMethod = entityCls.getMethod("get", String.class);
                if (METHOD_QUERY_APPS.equals(methodName) && !TextUtils.isEmpty(senderDeviceId)) {
                    final String replyTarget = senderDeviceId;
                    String reqId = safeStr(getMethod.invoke(entity, "reqId"));
                    if (reqId.isEmpty()) reqId = String.valueOf(System.currentTimeMillis());
                    final String finalReqId = reqId;
                    IO_EXECUTOR.execute(() -> {
                        try {
                            String encoded = encodeAppCatalogPayload(buildLocalAppCatalogArray(context));
                            if (encoded.length() <= APP_CATALOG_CHUNK_CHARS) {
                                publishContinuityTransMessage(
                                        context,
                                        cl,
                                        replyTarget,
                                        CLASS_MMF_APP_CATALOG,
                                        METHOD_APPS_LIST,
                                        Collections.singletonMap("payload", encoded)
                                );
                            } else {
                                int len = encoded.length();
                                int total = (len + APP_CATALOG_CHUNK_CHARS - 1) / APP_CATALOG_CHUNK_CHARS;
                                for (int idx = 0; idx < total; idx++) {
                                    int start = idx * APP_CATALOG_CHUNK_CHARS;
                                    int end = Math.min(len, start + APP_CATALOG_CHUNK_CHARS);
                                    Map<String, Object> fields = new LinkedHashMap<>();
                                    fields.put("reqId", finalReqId);
                                    fields.put("idx", String.valueOf(idx));
                                    fields.put("total", String.valueOf(total));
                                    fields.put("chunk", encoded.substring(start, end));
                                    publishContinuityTransMessage(
                                            context,
                                            cl,
                                            replyTarget,
                                            CLASS_MMF_APP_CATALOG,
                                            METHOD_APPS_CHUNK,
                                            fields
                                    );
                                    if (idx + 1 < total) {
                                        try {
                                            Thread.sleep(25);
                                        } catch (InterruptedException ignored) {
                                        }
                                    }
                                }
                            }
                        } catch (Throwable ignored) {
                        }
                    });
                    return true;
                }
                if (METHOD_APPS_LIST.equals(methodName) && !TextUtils.isEmpty(senderDeviceId)) {
                    Object rawPayload = getMethod.invoke(entity, "payload");
                    finishRemoteAppsAssembly(context, senderDeviceId, safeStr(rawPayload));
                    return true;
                }
                if (METHOD_APPS_CHUNK.equals(methodName) && !TextUtils.isEmpty(senderDeviceId)) {
                    String reqId = safeStr(getMethod.invoke(entity, "reqId"));
                    int idx = parseIntSafe(safeStr(getMethod.invoke(entity, "idx")), -1);
                    int total = parseIntSafe(safeStr(getMethod.invoke(entity, "total")), 0);
                    String chunk = safeStr(getMethod.invoke(entity, "chunk"));
                    if (!reqId.isEmpty() && total > 0 && idx >= 0 && idx < total) {
                        String assembled = appendCatalogChunk(senderDeviceId, reqId, idx, total, chunk);
                        if (assembled != null) {
                            finishRemoteAppsAssembly(context, senderDeviceId, assembled);
                        }
                    }
                    return true;
                }
                return true;
            }

            if ("noti_post".equals(className) && "trans".equals(methodName) && !TextUtils.isEmpty(senderDeviceId)) {
                RECENT_NEARBY_SENDERS.put(senderDeviceId, System.currentTimeMillis());
            }
            if (!isLegacyServer || !"noti_post".equals(className) || !"trans".equals(methodName)) {
                return false;
            }
            if (!isNativeNotifyUnlockedForCurrentDevice()) {
                return false;
            }
            if (!FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_ALL_APPS, true)
                    && !FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_BIDIRECTIONAL, false)) {
                return false;
            }

            Method getMsgMethod = serverCls.getDeclaredMethod("getNotificationMessage", entityCls);
            getMsgMethod.setAccessible(true);
            Object notifMsg = getMsgMethod.invoke(msgServer, entity);
            if (notifMsg == null) return true;

            String msgSenderId = safeStr(notifMsg.getClass().getMethod("getSenderDeviceId").invoke(notifMsg));
            String resolvedSender = !msgSenderId.isEmpty() ? msgSenderId : safeStr(senderDeviceId);
            String msgPkg = safeStr(notifMsg.getClass().getMethod("getPackageName").invoke(notifMsg));

            Class<?> procCls = cl.loadClass(CLS_NOTIFICATION_PROCESSOR_LEGACY);
            try {
                Method allowedMethod = procCls.getDeclaredMethod("isCrossDeviceNotifyAllowed", Context.class);
                allowedMethod.setAccessible(true);
                if (!Boolean.TRUE.equals(allowedMethod.invoke(null, context))) {
                    recordIncomingNotificationMessage(
                            context, notifMsg, -1, true, "接收端跨设备通知总开关未开启");
                    return true;
                }
            } catch (Throwable ignored) {
            }

            if (isLegacyNotificationBlockedBySubscription(context, cl, resolvedSender, msgPkg)) {
                recordIncomingNotificationMessage(
                        context, notifMsg, -1, true, "未在接收订阅应用列表或来源设备开关未开启");
                return true;
            }

            Object proc = procCls.getMethod("getInstance", Context.class).invoke(null, context);
            if (proc == null) return true;
            Method genData = procCls.getMethod("generateNotificationData", Context.class, notifMsg.getClass());
            Object notifData = genData.invoke(proc, context, notifMsg);
            if (notifData == null) return true;

            Field presenterField = procCls.getDeclaredField("mPresenter");
            presenterField.setAccessible(true);
            Object presenter = presenterField.get(proc);
            if (presenter != null) {
                presenter.getClass().getMethod("handlerNotification", notifData.getClass())
                        .invoke(presenter, notifData);
                recordIncomingNotificationMessage(context, notifMsg, 1, true, null);
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isLegacyNotificationBlockedBySubscription(
            Context context,
            ClassLoader cl,
            String senderDeviceId,
            String pkgName
    ) {
        if (TextUtils.isEmpty(senderDeviceId) || TextUtils.isEmpty(pkgName)) {
            return false;
        }
        try {
            Class<?> smCls = cl.loadClass(CLS_SUBSCRIPTION_MANAGER);
            Constructor<?> ctor = smCls.getConstructor(Context.class, String.class);
            Object sm = ctor.newInstance(context, FEATURE_RECEIVE);
            Object info = smCls.getMethod("getSubDeviceApp", String.class).invoke(sm, senderDeviceId);
            if (info == null) {
                return true;
            }
            int sw = ((Number) info.getClass().getMethod("getDeviceSwitch").invoke(info)).intValue();
            if (sw != 1) {
                return true;
            }
            Object appListObj = info.getClass().getMethod("getSubscriptionAppInfoList").invoke(info);
            if (appListObj instanceof Collection) {
                for (Object appInfo : (Collection<?>) appListObj) {
                    if (appInfo == null) continue;
                    String subPkg = safeStr(appInfo.getClass().getMethod("getPackageName").invoke(appInfo));
                    if (pkgName.equals(subPkg)) {
                        return false;
                    }
                }
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static boolean isKnownAppPkg(Context context, ClassLoader cl, String pkg) {
        if (context == null || cl == null || TextUtils.isEmpty(pkg)) return false;
        try {
            Class<?> appPkgCls = cl.loadClass(CLS_APP_PKG_ID);
            Method fromPkg = appPkgCls.getMethod("fromPackageName", Context.class, String.class);
            Object val = fromPkg.invoke(null, context, pkg);
            return val != null && !"UNKNOWN".equals(val.toString());
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 拦截 NotificationHandler.isNotificationValid（兼容 17.x 旧版互联服务将锁屏校验放在该方法中的逻辑），
     * 在开启亮屏转发时保留分身、空通知、汇总通知、标题正文、应用过滤器及 Key 校验，仅绕过锁屏与亮屏限制。
     */
    public static Boolean evaluateNotificationValidBypassLockScreen(Object handler, StatusBarNotification sbn) {
        if (handler == null || sbn == null) return null;
        if (!isNativeNotifyUnlockedForCurrentDevice()) return null;
        try {
            Notification n = sbn.getNotification();
            if (n == null) {
                return false;
            }
            int cloneUserId = 999;
            try {
                Field cloneField = handler.getClass().getDeclaredField("CLONE_APP_USERID");
                cloneField.setAccessible(true);
                cloneUserId = cloneField.getInt(null);
            } catch (Throwable ignored) {
            }
            try {
                if (sbn.getUser() != null && sbn.getUser().hashCode() == cloneUserId) {
                    return false;
                }
            } catch (Throwable ignored) {
            }
            if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) {
                return false;
            }
            Bundle extras = n.extras;
            CharSequence title = extras != null ? extras.getCharSequence(Notification.EXTRA_TITLE) : null;
            CharSequence text = extras != null ? extras.getCharSequence(Notification.EXTRA_TEXT) : null;
            if (TextUtils.isEmpty(title) || TextUtils.isEmpty(text)) {
                return false;
            }
            if (TextUtils.isEmpty(sbn.getKey())) {
                return false;
            }
            try {
                Field filterField = handler.getClass().getDeclaredField("mAppNotificationFilter");
                filterField.setAccessible(true);
                Object filter = filterField.get(handler);
                if (filter != null) {
                    Method filterMethod = filter.getClass().getMethod("filter", StatusBarNotification.class);
                    filterMethod.setAccessible(true);
                    if (Boolean.TRUE.equals(filterMethod.invoke(filter, sbn))) {
                        return false;
                    }
                }
            } catch (Throwable ignored) {
            }
            return true;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * 拦截 NotificationHandler.isDeviceSupported，在开启亮屏转发时保留设备开关与包名过滤校验，仅移除锁屏条件。
     */
    public static Boolean evaluateDeviceSupportedBypassLockScreen(Object handler, StatusBarNotification sbn, Object deviceSubInfo) {
        if (sbn == null || deviceSubInfo == null) return null;
        if (!isNativeNotifyUnlockedForCurrentDevice()) return null;
        try {
            Method getSwitch = deviceSubInfo.getClass().getMethod("getDeviceSwitch");
            int deviceSwitch = ((Number) getSwitch.invoke(deviceSubInfo)).intValue();
            if (deviceSwitch != 1) {
                return false;
            }
            String pkg = sbn.getPackageName();
            Method getApps = deviceSubInfo.getClass().getMethod("getSubscriptionAppInfoList");
            Object listObj = getApps.invoke(deviceSubInfo);
            if (!(listObj instanceof Collection)) {
                return false;
            }
            boolean matched = false;
            for (Object appInfo : (Collection<?>) listObj) {
                if (appInfo == null) continue;
                Method getAppPkg = appInfo.getClass().getMethod("getPackageName");
                Object subscribedPkg = getAppPkg.invoke(appInfo);
                if (TextUtils.equals(pkg, subscribedPkg != null ? subscribedPkg.toString() : null)) {
                    matched = true;
                    break;
                }
            }
            return matched;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * 释放 SubscribeController$1 / SubscribeController$2 云端接口失败的拦截，直接调用其 onSuccess 完成本地存储与回调。
     */
    public static boolean invokeCloudCallbackSuccessFallback(Object callbackObj) {
        if (callbackObj == null) return false;
        try {
            Class<?> cls = callbackObj.getClass();
            Class<?> respCls = cls.getClassLoader().loadClass(
                    "com.xiaomi.dist.notification.common.cloud.data.ResponseBody");
            Class<?> reqCls = cls.getClassLoader().loadClass(
                    "com.xiaomi.dist.notification.common.cloud.data.RequestParams");
            Method onSuccess = cls.getMethod("onSuccess", int.class, respCls, reqCls);
            onSuccess.setAccessible(true);
            onSuccess.invoke(callbackObj, 200, null, null);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 尝试按本机已安装应用加载真实的第三方应用图标，以替代未知应用的通用 interconnect 占位图标。
     */
    public static Bitmap resolveThirdPartyAppIconBitmap(Context context, String pkgName) {
        if (context == null || TextUtils.isEmpty(pkgName)) return null;
        try {
            PackageManager pm = context.getPackageManager();
            if (pm == null) return null;
            Drawable d = pm.getApplicationIcon(pkgName);
            if (d instanceof BitmapDrawable) {
                Bitmap bmp = ((BitmapDrawable) d).getBitmap();
                if (bmp != null && !bmp.isRecycled()) {
                    return bmp;
                }
            }
            int w = d.getIntrinsicWidth() > 0 ? d.getIntrinsicWidth() : 96;
            int h = d.getIntrinsicHeight() > 0 ? d.getIntrinsicHeight() : 96;
            Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            d.setBounds(0, 0, canvas.getWidth(), canvas.getHeight());
            d.draw(canvas);
            return bitmap;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * 判断是否为大陆版构建且仅因平板型号被 ConnectivityHelper.z/y 隐藏了跨设备通知双标签入口。
     */
    public static boolean shouldRevealSettingsOnTablet(boolean origHidden) {
        if (!origHidden) return false;
        if (!FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY)) {
            return false;
        }
        return isPadBuild() && !isInternationalBuild();
    }

    /**
     * 判断当前设备互联页实际走向平板/国际版通用页 (GeneralActivity) 还是收发双标签页 (FeatureNotificationActivity)。
     * 同时兼容 18.2+ (z) 与旧版 (y) 的混淆方法名：注意旧版中 z(Context) 为固定返回 false 的无关桩方法。
     */
    public static boolean shouldUseGeneralShareNotificationPage(Context context, ClassLoader cl) {
        boolean invoked = false;
        boolean gateResult = false;
        try {
            ClassLoader targetCl = cl != null ? cl : (context != null ? context.getClassLoader() : null);
            if (targetCl != null && context != null) {
                Class<?> helperCls = targetCl.loadClass(CLS_CONNECTIVITY_HELPER);
                for (String name : CONNECTIVITY_GATE_METHOD_CANDIDATES) {
                    try {
                        Method m = helperCls.getDeclaredMethod(name, Context.class);
                        if (m.getReturnType() != boolean.class) continue;
                        m.setAccessible(true);
                        invoked = true;
                        if (Boolean.TRUE.equals(m.invoke(null, context))) {
                            gateResult = true;
                            break;
                        }
                    } catch (NoSuchMethodException ignored) {
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        if (invoked) {
            return gateResult;
        }
        // 反射失败兜底：仅当未解锁原生通知的平板/国际版时走 GeneralActivity
        return isInternationalBuild()
                || (isPadBuild() && !FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY));
    }

    private static boolean isInternationalBuild() {
        try {
            Class<?> buildCls = Class.forName("miui.os.Build");
            Field f = buildCls.getField("IS_INTERNATIONAL_BUILD");
            return f.getBoolean(null);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 为第三方应用补全 android.title / android.text，防止 NotificationBuilder.buildNotificationMessage 触发 NPE。
     */
    public static void ensureNotificationBuildExtrasSafe(Context context, StatusBarNotification sbn) {
        if (sbn == null || sbn.getNotification() == null) return;
        if (!isNativeNotifyUnlockedForCurrentDevice()
                || !FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_ALL_APPS, true)) return;
        try {
            Notification n = sbn.getNotification();
            Bundle extras = n.extras;
            if (extras == null) {
                extras = new Bundle();
                n.extras = extras;
            }
            if (extras.getCharSequence(Notification.EXTRA_TITLE) == null) {
                String fallbackTitle = "";
                if (context != null) {
                    try {
                        PackageManager pm = context.getPackageManager();
                        fallbackTitle = pm.getApplicationLabel(
                                pm.getApplicationInfo(sbn.getPackageName(), 0)).toString();
                    } catch (Throwable ignored) {
                    }
                }
                extras.putCharSequence(Notification.EXTRA_TITLE, fallbackTitle);
            }
            if (extras.getCharSequence(Notification.EXTRA_TEXT) == null) {
                CharSequence bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT);
                CharSequence fallback = bigText != null ? bigText : (n.tickerText != null ? n.tickerText : "");
                extras.putCharSequence(Notification.EXTRA_TEXT, fallback);
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * 扩展 NotificationProcessor.getNotificationShowType 对非白名单包名的支持：若正在镜像则走小窗(2)，否则弹窗详情(1)。
     */
    public static int resolveExtendedShowTypeAfter(Object processor, Object notificationMessage, int origResult) {
        int finalShowType = origResult;
        if (origResult == -1
                && processor != null
                && notificationMessage != null
                && isNativeNotifyUnlockedForCurrentDevice()
                && FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_ALL_APPS, true)) {
            try {
                String senderId = safeStr(notificationMessage.getClass().getMethod("getSenderDeviceId").invoke(notificationMessage));
                if (senderId.isEmpty()) {
                    finalShowType = 1;
                } else {
                    Method getMirror = processor.getClass().getDeclaredMethod("getMirrorDeviceInfo", String.class);
                    getMirror.setAccessible(true);
                    Object remoteInfo = getMirror.invoke(processor, senderId);
                    finalShowType = remoteInfo != null ? 2 : 1;
                }
            } catch (Throwable ignored) {
                finalShowType = 1;
            }
        }
        Context procCtx = resolveProcessorContext(processor);
        recordIncomingNotificationMessage(procCtx, notificationMessage, finalShowType, false, null);
        return finalShowType;
    }

    /**
     * 绕过 SubscribeController.querySubscribeInfo 自动退订非预置包名的清理步骤，直接查询远端订阅列表。
     */
    public static boolean performExtendedQuerySubscribeInfo(
            Object subscribeController,
            String deviceId,
            Object callback
    ) {
        if (subscribeController == null || deviceId == null || callback == null) return false;
        if (!isNativeNotifyUnlockedForCurrentDevice()) return false;
        try {
            Class<?> cls = subscribeController.getClass();
            Method getLocal = cls.getDeclaredMethod("getDeviceSubApp", String.class);
            getLocal.setAccessible(true);
            Object localList = getLocal.invoke(subscribeController, deviceId);
            Class<?> cbCls = cls.getClassLoader().loadClass(CLS_I_SUBSCRIBE_RESULT);
            Method queryRemote = cls.getDeclaredMethod("queryRemoteSubscription", String.class, List.class, cbCls);
            queryRemote.setAccessible(true);
            queryRemote.invoke(subscribeController, deviceId, localList, callback);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 绕过 17.x 旧版 NotificationSubscribeManger.querySubscription 的非预置包名自动退订清理，
     * 直接向对端发起 queryForLyra 同步状态。
     */
    public static boolean performLegacyExtendedQuerySubscription(
            Object subMgr,
            String deviceId,
            Object callback
    ) {
        if (subMgr == null || deviceId == null || callback == null) return false;
        if (!isNativeNotifyUnlockedForCurrentDevice()) return false;
        try {
            Class<?> cls = subMgr.getClass();
            Class<?> cbCls = cls.getClassLoader().loadClass(CLS_I_SUBSCRIBE_RESULT_LEGACY);
            Method queryLyra = cls.getDeclaredMethod("queryForLyra", String.class, cbCls);
            queryLyra.setAccessible(true);
            queryLyra.invoke(subMgr, deviceId, callback);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 在 LyraDiscover.startDiscovery 启动后，若开启了双向支持，额外为 PAD (deviceType=2) 注册监听。
     */
    public static void addPadFilterOnStartDiscovery(Object lyraDiscover, ClassLoader cl) {
        if (lyraDiscover == null || cl == null) return;
        if (!isNativeNotifyUnlockedForCurrentDevice()
                || !FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_BIDIRECTIONAL, false)) return;
        try {
            Class<?> cls = lyraDiscover.getClass();
            Field hasDiscField = cls.getDeclaredField("mHasStarDiscovered");
            hasDiscField.setAccessible(true);
            Object hasDisc = hasDiscField.get(lyraDiscover);
            if (hasDisc == null || !Boolean.TRUE.equals(hasDisc.getClass().getMethod("get").invoke(hasDisc))) {
                return;
            }
            Class<?> snBuilderCls = cl.loadClass("com.xiaomi.continuity.ServiceName$Builder");
            Object builder = snBuilderCls.getConstructor().newInstance();
            snBuilderCls.getMethod("setName", String.class).invoke(builder, "NotificationTrans");
            Object serviceName = snBuilderCls.getMethod("build").invoke(builder);

            Class<?> snCls = cl.loadClass("com.xiaomi.continuity.ServiceName");
            Method getFilter = cls.getDeclaredMethod("getServiceFilter", snCls, int.class);
            getFilter.setAccessible(true);
            Object padFilter = getFilter.invoke(lyraDiscover, serviceName, 2);

            Field nmField = cls.getDeclaredField("mNetworkingManager");
            nmField.setAccessible(true);
            Object nm = nmField.get(lyraDiscover);

            Field phoneListenerField = cls.getDeclaredField("mNotifiPhoneServiceListener");
            phoneListenerField.setAccessible(true);
            Object phoneListener = phoneListenerField.get(lyraDiscover);

            if (nm != null && padFilter != null && phoneListener != null) {
                Method addListener = nm.getClass().getMethod(
                        "addServiceListener",
                        cl.loadClass("com.xiaomi.continuity.networking.ServiceFilter"),
                        cl.loadClass("com.xiaomi.continuity.networking.ServiceListener"));
                addListener.invoke(nm, padFilter, phoneListener);
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * 将 PHONE (1) 加入 NotifTransDeviceListener 的近场过滤，允许双向模式时平板直连手机推送。
     */
    public static void injectPhoneFilterToTransListener(Object serviceFilter) {
        if (serviceFilter == null) return;
        if (!isNativeNotifyUnlockedForCurrentDevice()
                || !FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_BIDIRECTIONAL, false)) return;
        try {
            List<Integer> types = new ArrayList<>();
            types.add(1);
            types.add(2);
            types.add(0x1000040);
            serviceFilter.getClass().getMethod("setDeviceTypeFilter", List.class).invoke(serviceFilter, types);
        } catch (Throwable ignored) {
        }
    }

    /**
     * 判断 NearbyDeviceHelper.isNearbyWlanSupported 是否应当额外放行目标设备类型：
     * - 平板端：开启双向支持后，放行 PHONE (1) 以允许平板向手机近场推送；
     * - 手机端：开启跨形态支持后，放行 PAD (2) 以兼容向平板近场推送。
     */
    public static boolean shouldOverrideNearbyWlanSupported(int deviceType) {
        if (Boolean.TRUE.equals(FORCE_WLAN_OVERRIDE.get())) {
            return deviceType == 1 || deviceType == 2;
        }
        if (!isNativeNotifyUnlockedForCurrentDevice()
                || !FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_BIDIRECTIONAL, false)) {
            return false;
        }
        if (isPadBuild()) {
            return deviceType == 1;
        }
        return deviceType == 2;
    }

    /**
     * LyraDiscover.isLocalServiceDataSupport 仅在平板形态且开启平板解锁时兜底放行；
     * 手机端原生已支持本地能力，此 Hook 不生效。
     */
    public static boolean canFallbackLocalServiceSupport(Object lyraDiscover) {
        if (lyraDiscover == null) return false;
        if (!isPadBuild() || !FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY)) {
            return false;
        }
        try {
            Field nmField = lyraDiscover.getClass().getDeclaredField("mNetworkingManager");
            nmField.setAccessible(true);
            Object nm = nmField.get(lyraDiscover);
            return nm != null && nm.getClass().getMethod("getLocalDeviceInfo").invoke(nm) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 确保平板端接收/发送基础组件已启用。
     */
    public static void ensureNotificationServicesEnabled(Context context, ClassLoader cl) {
        if (context == null || cl == null) return;
        try {
            Class<?> settingCls = cl.loadClass(CLS_NOTIF_TRANS_SETTING);
            invokeStatic(settingCls, "enableNotifTransService", new Class[]{Context.class}, context);
            invokeStatic(settingCls, "enableNotifTransReceiver", new Class[]{Context.class}, context);
            // 确保 NotificationTransService 的消息通道就绪（兼容 18.x NotifTransLoader 与 17.x ServerLoader）
            for (String loaderName : new String[]{CLS_NOTIF_TRANS_LOADER, CLS_SERVER_LOADER_LEGACY}) {
                try {
                    Class<?> loaderCls = cl.loadClass(loaderName);
                    Object loader = loaderCls.getMethod("getInstance").invoke(null);
                    if (loader != null) {
                        loaderCls.getMethod("start", Context.class).invoke(loader, context);
                    }
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
    }

    public static JSONObject handleGetState(Context context, ClassLoader cl) throws Exception {
        boolean isTablet = isPadBuild();
        if (isTablet && FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY)) {
            ensureNotificationServicesEnabled(context, cl);
        }

        ContentResolver cr = context.getContentResolver();
        int connService = Settings.Secure.getInt(cr, KEY_CONN_SERVICE_STATE, -1);
        int privacy = Settings.Secure.getInt(cr, KEY_INTERCONNECT_PRIVACY, -1);
        int padReceiveRaw = Settings.Secure.getInt(cr, KEY_PAD_RECEIVE_STATE, -1);
        int miPhoneState = Settings.Secure.getInt(cr, KEY_MI_PHONE_STATE, -1);

        boolean padReceiveEffective = isTablet
                ? (padReceiveRaw == 1
                || (padReceiveRaw == -1
                && FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY)
                && connService == 1))
                : (padReceiveRaw == 1);

        JSONObject root = new JSONObject();
        root.put("isTablet", isTablet);
        root.put("processName", getCurrentProcessName(context));
        root.put("connectionServiceEnabled", connService == 1);
        root.put("privacyEnabled", privacy == 1);
        root.put("padReceiveRaw", padReceiveRaw);
        root.put("padReceiveEnabled", padReceiveEffective);
        root.put("miPhoneSendEnabled", miPhoneState == 1);

        // 触发一次后台 Lyra 发现（非阻塞）
        triggerDiscoveryQuiet(context, cl);

        // 读取发现设备（合并 NotificationTransDeviceManager 缓存 + LyraDiscover 当前列表）
        Map<String, JSONObject> discoveredMap = collectDiscoveredDevices(context, cl);
        JSONArray discoveredArr = new JSONArray();
        for (JSONObject dev : discoveredMap.values()) {
            discoveredArr.put(dev);
        }
        root.put("discoveredDevices", discoveredArr);

        // 读取本机作为接收端已订阅的设备 (notification_receive_feature)
        root.put("receiveSubscriptions", readSubscriptionsJson(context, cl, FEATURE_RECEIVE));
        // 读取本机作为发送端被订阅的设备 (notification_trans_feature)
        root.put("sendSubscriptions", readSubscriptionsJson(context, cl, FEATURE_TRANS));
        // 附带已缓存的对端应用名映射与列表快照，使卡片摘要与编辑弹窗优先显示对端真实应用名
        appendCachedRemoteAppSummaries(context, root);

        return root;
    }

    public static JSONObject handleFetchRemoteApps(Context context, ClassLoader cl, JSONObject payload) throws Exception {
        String deviceId = payload.getString("deviceId");
        boolean forceRefresh = payload.optBoolean("forceRefresh", true);
        if (isPadBuild() && FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY)) {
            ensureNotificationServicesEnabled(context, cl);
        }

        JSONObject cached = readRemoteAppsCache(context, deviceId);
        if (!forceRefresh && cached != null) {
            long updatedAt = cached.optLong("updatedAt", 0L);
            if (System.currentTimeMillis() - updatedAt <= CACHE_FRESH_MS) {
                JSONObject out = new JSONObject();
                out.put("success", true);
                out.put("deviceId", deviceId);
                out.put("source", "remote_cache");
                out.put("stale", false);
                out.put("updatedAt", updatedAt);
                out.put("apps", cached.optJSONArray("apps"));
                return out;
            }
        }

        CountDownLatch latch = new CountDownLatch(1);
        PENDING_APP_CATALOG_LATCHES.put(deviceId, latch);
        String reqId = String.valueOf(System.currentTimeMillis());
        boolean sent = publishContinuityTransMessage(
                context,
                cl,
                deviceId,
                CLASS_MMF_APP_CATALOG,
                METHOD_QUERY_APPS,
                Collections.singletonMap("reqId", reqId)
        );
        boolean arrived = sent && latch.await(6000, TimeUnit.MILLISECONDS);
        PENDING_APP_CATALOG_LATCHES.remove(deviceId, latch);

        if (arrived) {
            JSONObject live = readRemoteAppsCache(context, deviceId);
            if (live != null) {
                JSONObject out = new JSONObject();
                out.put("success", true);
                out.put("deviceId", deviceId);
                out.put("source", "remote_live");
                out.put("stale", false);
                out.put("updatedAt", live.optLong("updatedAt", System.currentTimeMillis()));
                out.put("apps", live.optJSONArray("apps"));
                return out;
            }
        }

        JSONObject staleCache = readRemoteAppsCache(context, deviceId);
        if (staleCache != null) {
            JSONObject out = new JSONObject();
            out.put("success", true);
            out.put("deviceId", deviceId);
            out.put("source", "remote_stale_cache");
            out.put("stale", true);
            out.put("updatedAt", staleCache.optLong("updatedAt", 0L));
            out.put("apps", staleCache.optJSONArray("apps"));
            return out;
        }

        JSONObject out = new JSONObject();
        out.put("success", false);
        out.put("deviceId", deviceId);
        out.put("source", "unavailable");
        out.put("stale", false);
        out.put("updatedAt", 0L);
        out.put("apps", new JSONArray());
        out.put("message", sent
                ? "对方设备暂未响应应用列表请求（可能离线或未启用本模块）"
                : "当前跨设备连接未就绪，请确认对方在局域网内并开启互联");
        return out;
    }

    public static JSONObject handleSetPadReceiveState(Context context, ClassLoader cl, JSONObject payload) throws Exception {
        if (!isPadBuild()) {
            JSONObject out = new JSONObject();
            out.put("success", false);
            out.put("error", "当前为手机设备，不支持平板通知接收开关");
            return out;
        }
        boolean enabled = payload.optBoolean("enabled", true);
        boolean wrote = Settings.Secure.putInt(context.getContentResolver(), KEY_PAD_RECEIVE_STATE, enabled ? 1 : 0);
        if (enabled && FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY)) {
            ensureNotificationServicesEnabled(context, cl);
        }
        JSONObject out = new JSONObject();
        out.put("success", wrote);
        out.put("enabled", enabled);
        out.put("rawValue", enabled ? 1 : 0);
        return out;
    }

    public static JSONObject handleStartDiscovery(Context context, ClassLoader cl) throws Exception {
        if (isPadBuild() && FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY)) {
            ensureNotificationServicesEnabled(context, cl);
        }
        triggerDiscoveryQuiet(context, cl);
        JSONObject out = new JSONObject();
        out.put("started", true);
        Map<String, JSONObject> map = collectDiscoveredDevices(context, cl);
        JSONArray arr = new JSONArray();
        for (JSONObject dev : map.values()) {
            arr.put(dev);
        }
        out.put("discoveredDevices", arr);
        return out;
    }

    public static JSONObject handleSubscribeApps(Context context, ClassLoader cl, JSONObject payload) throws Exception {
        String deviceId = payload.getString("deviceId");
        JSONArray pkgArray = payload.optJSONArray("packages");
        List<String> desiredPackages = new ArrayList<>();
        Set<String> desiredSet = new LinkedHashSet<>();
        if (pkgArray != null) {
            for (int i = 0; i < pkgArray.length(); i++) {
                String pkg = pkgArray.optString(i, "").trim();
                if (!pkg.isEmpty() && desiredSet.add(pkg)) {
                    desiredPackages.add(pkg);
                }
            }
        }
        boolean syncReplace = payload.optBoolean("replace", true);

        if (isPadBuild() && FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY)) {
            ensureNotificationServicesEnabled(context, cl);
        }

        // 读取当前已订阅的包名，计算增量订阅 / 退订
        List<String> existingApps = readDeviceSubscribedApps(context, cl, FEATURE_RECEIVE, deviceId);
        List<String> toUnsub = new ArrayList<>();
        if (syncReplace) {
            for (String oldPkg : existingApps) {
                if (!desiredSet.contains(oldPkg)) {
                    toUnsub.add(oldPkg);
                }
            }
        }
        List<String> toSub = new ArrayList<>();
        Set<String> existingSet = new LinkedHashSet<>(existingApps);
        for (String want : desiredPackages) {
            if (!existingSet.contains(want)) {
                toSub.add(want);
            }
        }

        Class<?> ctrlCls = resolveSubscribeControllerClass(cl);
        Object controller = ctrlCls.getMethod("getInstance", Context.class).invoke(null, context);
        if (controller == null) {
            throw new IllegalStateException("SubscribeController unavailable");
        }

        int finalCode = 1;
        String finalMsg = "ok";

        if (!toUnsub.isEmpty()) {
            SubscribeSyncResult unsubRes = callControllerMethod(
                    cl, controller, "unSubscribe", deviceId, toUnsub);
            if (unsubRes.code != 1) {
                finalCode = unsubRes.code;
                finalMsg = unsubRes.message;
            }
        }

        // 若目标列表非空且有新增，或者需要刷新当前授权状态时发起 subscribe RPC
        if (!desiredPackages.isEmpty() && (!toSub.isEmpty() || toUnsub.isEmpty())) {
            List<String> sendList = toSub.isEmpty() ? desiredPackages : toSub;
            SubscribeSyncResult subRes = callControllerMethod(
                    cl, controller, "subscribe", deviceId, sendList);
            finalCode = subRes.code;
            finalMsg = subRes.message;
        }

        if (desiredPackages.isEmpty()) {
            // 清空时顺带删除本地接收记录
            removeLocalDeviceSub(context, cl, FEATURE_RECEIVE, deviceId);
        }

        JSONObject out = new JSONObject();
        out.put("success", finalCode == 1);
        out.put("code", finalCode);
        out.put("message", finalMsg);
        out.put("deviceId", deviceId);
        out.put("subscribedApps", new JSONArray(readDeviceSubscribedApps(context, cl, FEATURE_RECEIVE, deviceId)));
        return out;
    }

    public static JSONObject handleRemoveSubscription(Context context, ClassLoader cl, JSONObject payload) throws Exception {
        String deviceId = payload.getString("deviceId");
        String feature = payload.optString("feature", FEATURE_RECEIVE);

        int code = 1;
        String msg = "removed";
        if (FEATURE_RECEIVE.equals(feature)) {
            List<String> existingApps = readDeviceSubscribedApps(context, cl, FEATURE_RECEIVE, deviceId);
            if (!existingApps.isEmpty()) {
                Class<?> ctrlCls = resolveSubscribeControllerClass(cl);
                Object controller = ctrlCls.getMethod("getInstance", Context.class).invoke(null, context);
                if (controller != null) {
                    SubscribeSyncResult res = callControllerMethod(
                            cl, controller, "unSubscribe", deviceId, existingApps);
                    code = res.code;
                    msg = res.message;
                }
            }
        }
        removeLocalDeviceSub(context, cl, feature, deviceId);

        JSONObject out = new JSONObject();
        out.put("success", true);
        out.put("code", code);
        out.put("message", msg);
        return out;
    }

    public static JSONObject handleSetDeviceSwitch(Context context, ClassLoader cl, JSONObject payload) throws Exception {
        String deviceId = payload.getString("deviceId");
        String feature = payload.optString("feature", FEATURE_TRANS);
        boolean enabled = payload.optBoolean("enabled", true);
        int switchVal = enabled ? 1 : 0;

        Class<?> smCls = cl.loadClass(CLS_SUBSCRIPTION_MANAGER);
        Constructor<?> ctor = smCls.getConstructor(Context.class, String.class);
        Object sm = ctor.newInstance(context, feature);
        int ret = ((Number) smCls.getMethod("setDeviceSwitch", String.class, int.class)
                .invoke(sm, deviceId, switchVal)).intValue();

        JSONObject out = new JSONObject();
        out.put("success", ret >= 0);
        out.put("code", ret);
        out.put("deviceId", deviceId);
        out.put("enabled", enabled);
        return out;
    }

    public static Bundle handleGetFeatureNotificationPendingIntent(Context context) {
        return handleGetFeatureNotificationPendingIntent(
                context,
                context != null ? context.getClassLoader() : null,
                null
        );
    }

    public static Bundle handleGetFeatureNotificationPendingIntent(
            Context context,
            ClassLoader cl,
            JSONObject payload
    ) {
        String target = payload != null ? payload.optString("target", "auto") : "auto";
        boolean useGeneralPage;
        if ("general".equals(target)) {
            useGeneralPage = true;
        } else if ("feature".equals(target)) {
            useGeneralPage = false;
        } else {
            useGeneralPage = shouldUseGeneralShareNotificationPage(context, cl);
        }

        Intent launch = new Intent();
        if (useGeneralPage) {
            launch.setClassName(context.getPackageName(), CLS_GENERAL_ACTIVITY);
            launch.putExtra(EXTRA_PREF_KEY, PREF_KEY_SHARE_NOTIFICATION);
        } else {
            launch.setClassName(context.getPackageName(), CLS_FEATURE_NOTIFICATION_ACTIVITY);
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

        int requestCode = useGeneralPage ? 1004 : 1003;
        PendingIntent pi = BridgeProtocol.createLaunchPendingIntent(context, requestCode, launch);
        JSONObject info = new JSONObject();
        try {
            info.put("ready", true);
            info.put("pageType", useGeneralPage ? "general" : "feature");
        } catch (Throwable ignored) {
        }
        Bundle b = BridgeProtocol.okBundle(info.toString());
        b.putParcelable("pendingIntent", pi);
        return b;
    }

    private static final class SubscribeSyncResult {
        int code = -1000;
        String message = "timeout";
    }

    private static Class<?> resolveSubscribeControllerClass(ClassLoader cl) throws ClassNotFoundException {
        try {
            return cl.loadClass(CLS_SUBSCRIBE_CONTROLLER);
        } catch (ClassNotFoundException ignored) {
            return cl.loadClass(CLS_SUBSCRIBE_CONTROLLER_LEGACY);
        }
    }

    private static SubscribeSyncResult callControllerMethod(
            ClassLoader cl,
            Object controller,
            String methodName,
            String deviceId,
            List<String> packages
    ) throws Exception {
        Method targetMethod = null;
        for (Method cand : controller.getClass().getMethods()) {
            if (methodName.equals(cand.getName()) && cand.getParameterCount() == 3) {
                Class<?>[] pts = cand.getParameterTypes();
                if (pts[0] == String.class && List.class.isAssignableFrom(pts[1])) {
                    targetMethod = cand;
                    break;
                }
            }
        }
        if (targetMethod == null) {
            throw new NoSuchMethodException(controller.getClass().getName() + "." + methodName);
        }
        Class<?> cbIntf = targetMethod.getParameterTypes()[2];
        final SubscribeSyncResult res = new SubscribeSyncResult();
        final CountDownLatch latch = new CountDownLatch(1);
        Object proxy = Proxy.newProxyInstance(
                cl,
                new Class<?>[]{cbIntf},
                (p, m, args) -> {
                    if ("subscribeResult".equals(m.getName()) && args != null && args.length >= 1) {
                        res.code = args[0] instanceof Number ? ((Number) args[0]).intValue() : -1;
                        res.message = args.length > 1 && args[1] != null ? String.valueOf(args[1]) : "";
                        latch.countDown();
                    }
                    return null;
                }
        );
        targetMethod.invoke(controller, deviceId, new ArrayList<>(packages), proxy);
        boolean completed = latch.await(8, TimeUnit.SECONDS);
        if (!completed) {
            res.code = -1001;
            res.message = "连接超时，请确认对方设备已开启互联总开关且在局域网附近";
        }
        return res;
    }

    private static void triggerDiscoveryQuiet(Context context, ClassLoader cl) {
        try {
            Class<?> lyraCls = cl.loadClass(CLS_LYRA_DISCOVER);
            Object lyra = lyraCls.getMethod("getInstance", Context.class).invoke(null, context);
            if (lyra != null) {
                Method init = lyraCls.getMethod("init",
                        cl.loadClass("com.xiaomi.dist.notification.discover.LyraDiscover$LyraDeviceListener"),
                        Handler.class);
                // 只在未初始化 handler 时避免覆盖 UI 的 listener，直接保证 handler 并调用 startDiscovery
                Field listenerField = lyraCls.getDeclaredField("mLyraDeviceListener");
                listenerField.setAccessible(true);
                Field handlerField = lyraCls.getDeclaredField("mHandler");
                handlerField.setAccessible(true);
                if (handlerField.get(lyra) == null) {
                    handlerField.set(lyra, new Handler(Looper.getMainLooper()));
                }
                if (listenerField.get(lyra) == null) {
                    Class<?> lCls = cl.loadClass("com.xiaomi.dist.notification.discover.LyraDiscover$LyraDeviceListener");
                    Object noop = Proxy.newProxyInstance(cl, new Class<?>[]{lCls}, (p, m, a) -> null);
                    init.invoke(lyra, noop, new Handler(Looper.getMainLooper()));
                }
                lyraCls.getMethod("startDiscovery").invoke(lyra);
            }
        } catch (Throwable ignored) {
        }
    }

    private static Map<String, JSONObject> collectDiscoveredDevices(Context context, ClassLoader cl) {
        Map<String, JSONObject> map = new LinkedHashMap<>();
        // 1. 先从 NotificationTransDeviceManager 获取缓存设备
        try {
            Class<?> mgrCls = cl.loadClass(CLS_TRANS_DEVICE_MANAGER);
            Object mgr = mgrCls.getMethod("getInstance", Context.class).invoke(null, context);
            if (mgr != null) {
                Object clients = mgrCls.getMethod("getClientNotifiDevices").invoke(mgr);
                appendNotifiDevicesToMap(map, clients, "cache_client");
            }
        } catch (Throwable ignored) {
        }
        // 2. 再合并 LyraDiscover 当前在线发现的设备（兼容 17.x 字段名拼写 mNotifiDeivces）
        try {
            Class<?> lyraCls = cl.loadClass(CLS_LYRA_DISCOVER);
            Object lyra = lyraCls.getMethod("getInstance", Context.class).invoke(null, context);
            if (lyra != null) {
                Field f = null;
                for (String fieldName : new String[]{"mNotifiDevices", "mNotifiDeivces"}) {
                    try {
                        f = lyraCls.getDeclaredField(fieldName);
                        break;
                    } catch (NoSuchFieldException ignored) {
                    }
                }
                if (f != null) {
                    f.setAccessible(true);
                    Object m = f.get(lyra);
                    if (m instanceof Map) {
                        appendNotifiDevicesToMap(map, ((Map<?, ?>) m).values(), "lyra_live");
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        // 3. 兜底从 Continuity NetworkingManager 获取当前可信近场手机/平板
        try {
            Class<?> nmCls = cl.loadClass("com.xiaomi.continuity.networking.NetworkingManager");
            Object nm = nmCls.getMethod("getInstance", Context.class).invoke(null, context);
            Object localInfo = nm != null ? nmCls.getMethod("getLocalDeviceInfo").invoke(nm) : null;
            String localId = localInfo != null
                    ? String.valueOf(localInfo.getClass().getMethod("getDeviceId").invoke(localInfo))
                    : "";
            Object listObj = nm != null ? nmCls.getMethod("getTrustedDeviceList").invoke(nm) : null;
            if (listObj instanceof Collection) {
                for (Object td : (Collection<?>) listObj) {
                    if (td == null) continue;
                    String id = String.valueOf(td.getClass().getMethod("getDeviceId").invoke(td));
                    if (id.isEmpty() || id.equals(localId)) continue;
                    int type = ((Number) td.getClass().getMethod("getDeviceType").invoke(td)).intValue();
                    if (type != 1 && type != 2) continue;
                    if (type == 2 && !isPadBuild()
                            && !FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_BIDIRECTIONAL, false)) {
                        continue;
                    }
                    String name = String.valueOf(td.getClass().getMethod("getDeviceName").invoke(td));
                    int mediumTypes = invokeTrustedInt(td, "getMediumTypes");
                    boolean hasWlan = invokeTrustedBool(td, "hasWlan")
                            || invokeTrustedBool(td, "hasRestrictedWlan")
                            || invokeTrustedMediumType(td, 32);
                    boolean hasCloud = invokeTrustedBool(td, "hasCloud")
                            || invokeTrustedMediumType(td, 262144);
                    JSONObject existing = map.get(id);
                    if (existing == null) {
                        JSONObject item = new JSONObject();
                        item.put("deviceId", id);
                        item.put("deviceName", name.isEmpty() ? id : name);
                        item.put("deviceType", type);
                        item.put("deviceTypeName", MilinkBridgeHandler.resolveDeviceTypeName(type));
                        item.put("nearbyOnline", hasWlan);
                        item.put("cloudOnline", hasCloud);
                        item.put("isOnline", hasWlan || hasCloud);
                        item.put("isLyra", true);
                        item.put("source", "trusted_list");
                        map.put(id, item);
                    } else {
                        boolean wasLyra = "lyra_live".equals(existing.optString("source"));
                        boolean nearby = mediumTypes > 0 ? hasWlan : (hasWlan || wasLyra);
                        boolean cloud = hasCloud;
                        existing.put("nearbyOnline", nearby);
                        existing.put("cloudOnline", cloud);
                        existing.put("isOnline", nearby || cloud);
                        if (existing.optString("deviceName", "").isEmpty() && !name.isEmpty()) {
                            existing.put("deviceName", name);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return map;
    }

    private static int invokeTrustedInt(Object td, String methodName) {
        try {
            Object val = td.getClass().getMethod(methodName).invoke(td);
            return val instanceof Number ? ((Number) val).intValue() : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static boolean invokeTrustedBool(Object td, String methodName) {
        try {
            return Boolean.TRUE.equals(td.getClass().getMethod(methodName).invoke(td));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean invokeTrustedMediumType(Object td, int mediumType) {
        try {
            return Boolean.TRUE.equals(
                    td.getClass().getMethod("hasMediumType", int.class).invoke(td, mediumType));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void appendNotifiDevicesToMap(
            Map<String, JSONObject> map,
            Object collectionObj,
            String source
    ) {
        if (!(collectionObj instanceof Collection)) return;
        for (Object dev : (Collection<?>) collectionObj) {
            if (dev == null) continue;
            try {
                Class<?> c = dev.getClass();
                String id = String.valueOf(c.getMethod("getDeviceId").invoke(dev));
                if (id.isEmpty()) continue;
                int type = ((Number) c.getMethod("getDeviceType").invoke(dev)).intValue();
                if (type == 16777280) continue; // 跳过 Apple Watch，此处聚焦小米设备
                if (type == 2 && !isPadBuild()
                        && !FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_BIDIRECTIONAL, false)) {
                    continue;
                }
                String marketName = safeStr(c.getMethod("getMarketName").invoke(dev));
                String devName = safeStr(c.getMethod("getDeviceName").invoke(dev));
                String displayName = !marketName.isEmpty() ? marketName : (!devName.isEmpty() ? devName : id);
                Object isLyraObj = c.getMethod("isLyra").invoke(dev);
                boolean isLyra = Boolean.TRUE.equals(isLyraObj);
                int subStatus = ((Number) c.getMethod("getSubscribeStatus").invoke(dev)).intValue();
                boolean lyraLive = "lyra_live".equals(source);

                JSONObject existing = map.get(id);
                if (existing == null) {
                    existing = new JSONObject();
                    existing.put("deviceId", id);
                    existing.put("deviceName", displayName);
                    existing.put("deviceType", type);
                    existing.put("deviceTypeName", MilinkBridgeHandler.resolveDeviceTypeName(type));
                    existing.put("nearbyOnline", lyraLive);
                    existing.put("cloudOnline", false);
                    existing.put("isOnline", lyraLive);
                    existing.put("isLyra", isLyra);
                    existing.put("subscribeStatus", subStatus);
                    existing.put("source", source);
                    map.put(id, existing);
                } else {
                    if (lyraLive) {
                        existing.put("nearbyOnline", true);
                        existing.put("isOnline", true);
                        existing.put("source", source);
                    }
                    if (!displayName.equals(id)) {
                        existing.put("deviceName", displayName);
                    }
                    existing.put("subscribeStatus", subStatus);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static JSONArray readSubscriptionsJson(Context context, ClassLoader cl, String feature) {
        JSONArray arr = new JSONArray();
        try {
            Class<?> smCls = cl.loadClass(CLS_SUBSCRIPTION_MANAGER);
            Constructor<?> ctor = smCls.getConstructor(Context.class, String.class);
            Object sm = ctor.newInstance(context, feature);
            Object listObj = smCls.getMethod("getSubDeviceAppList").invoke(sm);
            if (listObj instanceof Collection) {
                for (Object info : (Collection<?>) listObj) {
                    if (info == null) continue;
                    Class<?> dc = info.getClass();
                    String id = safeStr(dc.getMethod("getDeviceId").invoke(info));
                    String name = safeStr(dc.getMethod("getDeviceName").invoke(info));
                    int type = ((Number) dc.getMethod("getDeviceType").invoke(info)).intValue();
                    int sw = ((Number) dc.getMethod("getDeviceSwitch").invoke(info)).intValue();
                    JSONArray apps = new JSONArray();
                    Object appListObj = dc.getMethod("getSubscriptionAppInfoList").invoke(info);
                    if (appListObj instanceof Collection) {
                        for (Object appInfo : (Collection<?>) appListObj) {
                            if (appInfo == null) continue;
                            String pkg = safeStr(appInfo.getClass().getMethod("getPackageName").invoke(appInfo));
                            if (!pkg.isEmpty()) apps.put(pkg);
                        }
                    }
                    JSONObject item = new JSONObject();
                    item.put("deviceId", id);
                    item.put("deviceName", name.isEmpty() ? id : name);
                    item.put("deviceType", type);
                    item.put("deviceTypeName", MilinkBridgeHandler.resolveDeviceTypeName(type));
                    item.put("deviceSwitch", sw);
                    item.put("apps", apps);
                    arr.put(item);
                }
            }
        } catch (Throwable ignored) {
        }
        return arr;
    }

    private static List<String> readDeviceSubscribedApps(
            Context context,
            ClassLoader cl,
            String feature,
            String deviceId
    ) {
        List<String> result = new ArrayList<>();
        try {
            Class<?> smCls = cl.loadClass(CLS_SUBSCRIPTION_MANAGER);
            Constructor<?> ctor = smCls.getConstructor(Context.class, String.class);
            Object sm = ctor.newInstance(context, feature);
            Object info = smCls.getMethod("getSubDeviceApp", String.class).invoke(sm, deviceId);
            if (info != null) {
                Object appListObj = info.getClass().getMethod("getSubscriptionAppInfoList").invoke(info);
                if (appListObj instanceof Collection) {
                    for (Object appInfo : (Collection<?>) appListObj) {
                        if (appInfo == null) continue;
                        String pkg = safeStr(appInfo.getClass().getMethod("getPackageName").invoke(appInfo));
                        if (!pkg.isEmpty()) result.add(pkg);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return result;
    }

    private static void removeLocalDeviceSub(
            Context context,
            ClassLoader cl,
            String feature,
            String deviceId
    ) {
        try {
            Class<?> smCls = cl.loadClass(CLS_SUBSCRIPTION_MANAGER);
            Constructor<?> ctor = smCls.getConstructor(Context.class, String.class);
            Object sm = ctor.newInstance(context, feature);
            smCls.getMethod("removeSubDeviceApp", String.class).invoke(sm, deviceId);
        } catch (Throwable ignored) {
        }
    }

    private static void finishRemoteAppsAssembly(Context context, String senderDeviceId, String rawPayload) {
        JSONArray appsArr = decodeAppCatalogPayload(rawPayload);
        if (appsArr != null) {
            storeRemoteAppsCache(context, senderDeviceId, appsArr);
            CountDownLatch latch = PENDING_APP_CATALOG_LATCHES.remove(senderDeviceId);
            if (latch != null) {
                latch.countDown();
            }
        }
    }

    private static String appendCatalogChunk(String senderDeviceId, String reqId, int idx, int total, String chunk) {
        String key = senderDeviceId + "|" + reqId;
        long now = System.currentTimeMillis();
        synchronized (APP_CATALOG_CHUNK_BUFFERS) {
            APP_CATALOG_CHUNK_BUFFERS.entrySet().removeIf(e -> now - e.getValue().createdAt > 30_000L);
            ChunkAssembly buf = APP_CATALOG_CHUNK_BUFFERS.get(key);
            if (buf == null || buf.total != total) {
                buf = new ChunkAssembly(total);
                APP_CATALOG_CHUNK_BUFFERS.put(key, buf);
            }
            if (buf.parts[idx] == null) {
                buf.parts[idx] = chunk;
                buf.received++;
            }
            if (buf.received < buf.total) {
                return null;
            }
            APP_CATALOG_CHUNK_BUFFERS.remove(key);
            StringBuilder sb = new StringBuilder(buf.total * APP_CATALOG_CHUNK_CHARS);
            for (int i = 0; i < buf.total; i++) {
                if (buf.parts[i] != null) sb.append(buf.parts[i]);
            }
            return sb.toString();
        }
    }

    private static int parseIntSafe(String s, int fallback) {
        try {
            return (int) Double.parseDouble(s);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static JSONArray buildLocalAppCatalogArray(Context context) {
        JSONArray result = new JSONArray();
        try {
            PackageManager pm = context.getPackageManager();
            if (pm == null) return result;
            Set<String> launchable = new LinkedHashSet<>();
            try {
                Intent mainIntent = new Intent(Intent.ACTION_MAIN);
                mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
                List<ResolveInfo> resolved = pm.queryIntentActivities(mainIntent, 0);
                if (resolved != null) {
                    for (ResolveInfo ri : resolved) {
                        if (ri != null && ri.activityInfo != null && ri.activityInfo.packageName != null) {
                            launchable.add(ri.activityInfo.packageName);
                        }
                    }
                }
            } catch (Throwable ignored) {
            }

            List<ApplicationInfo> allApps = pm.getInstalledApplications(0);
            if (allApps == null) return result;
            List<Object[]> entries = new ArrayList<>();
            for (ApplicationInfo ai : allApps) {
                if (ai == null || TextUtils.isEmpty(ai.packageName)) continue;
                String pkg = ai.packageName;
                boolean isSystem = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                boolean isUpdatedSystem = (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
                boolean systemOnly = isSystem && !isUpdatedSystem;
                if (systemOnly && !launchable.contains(pkg) && !"com.android.mms".equals(pkg)) {
                    continue;
                }
                String label = pkg;
                try {
                    CharSequence cs = pm.getApplicationLabel(ai);
                    if (!TextUtils.isEmpty(cs)) {
                        label = cs.toString();
                    }
                } catch (Throwable ignored) {
                }
                entries.add(new Object[]{pkg, label, systemOnly ? 1 : 0});
            }
            Collections.sort(entries, new Comparator<Object[]>() {
                @Override
                public int compare(Object[] a, Object[] b) {
                    int sysCmp = Integer.compare((Integer) a[2], (Integer) b[2]);
                    if (sysCmp != 0) return sysCmp;
                    return ((String) a[1]).compareToIgnoreCase((String) b[1]);
                }
            });
            for (Object[] item : entries) {
                JSONArray row = new JSONArray();
                row.put(item[0]);
                row.put(item[1]);
                row.put(item[2]);
                result.put(row);
            }
        } catch (Throwable ignored) {
        }
        return result;
    }

    private static String encodeAppCatalogPayload(JSONArray compactRows) {
        try {
            byte[] raw = compactRows.toString().getBytes(StandardCharsets.UTF_8);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            try (GZIPOutputStream gz = new GZIPOutputStream(bos)) {
                gz.write(raw);
            }
            return "gz:" + Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP);
        } catch (Throwable ignored) {
            return compactRows.toString();
        }
    }

    private static JSONArray decodeAppCatalogPayload(String payload) {
        if (TextUtils.isEmpty(payload)) return null;
        try {
            String jsonText;
            if (payload.startsWith("gz:")) {
                byte[] compressed = Base64.decode(payload.substring(3), Base64.NO_WRAP);
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                try (GZIPInputStream gz = new GZIPInputStream(new ByteArrayInputStream(compressed))) {
                    int n;
                    while ((n = gz.read(buf)) >= 0) {
                        bos.write(buf, 0, n);
                    }
                }
                jsonText = new String(bos.toByteArray(), StandardCharsets.UTF_8);
            } else {
                jsonText = payload;
            }
            JSONArray rawArr = new JSONArray(jsonText);
            JSONArray normalized = new JSONArray();
            for (int i = 0; i < rawArr.length(); i++) {
                Object elem = rawArr.opt(i);
                if (elem instanceof JSONArray) {
                    JSONArray row = (JSONArray) elem;
                    String pkg = row.optString(0, "");
                    if (pkg.isEmpty()) continue;
                    JSONObject obj = new JSONObject();
                    obj.put("packageName", pkg);
                    obj.put("label", row.optString(1, pkg));
                    obj.put("isSystem", row.optInt(2, 0) != 0);
                    normalized.put(obj);
                } else if (elem instanceof JSONObject) {
                    JSONObject obj = (JSONObject) elem;
                    if (!obj.optString("packageName", "").isEmpty()) {
                        normalized.put(obj);
                    }
                }
            }
            return normalized;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void storeRemoteAppsCache(Context context, String deviceId, JSONArray apps) {
        if (context == null || TextUtils.isEmpty(deviceId) || apps == null) return;
        try {
            JSONObject cache = new JSONObject();
            cache.put("updatedAt", System.currentTimeMillis());
            cache.put("apps", apps);
            MEMORY_REMOTE_APPS.put(deviceId, cache);
            SharedPreferences sp = context.getSharedPreferences(PREF_REMOTE_APPS_CACHE, Context.MODE_PRIVATE);
            sp.edit().putString("dev_" + deviceId, cache.toString()).apply();
        } catch (Throwable ignored) {
        }
    }

    private static JSONObject readRemoteAppsCache(Context context, String deviceId) {
        if (TextUtils.isEmpty(deviceId)) return null;
        JSONObject mem = MEMORY_REMOTE_APPS.get(deviceId);
        if (mem != null) return mem;
        if (context == null) return null;
        try {
            SharedPreferences sp = context.getSharedPreferences(PREF_REMOTE_APPS_CACHE, Context.MODE_PRIVATE);
            String raw = sp.getString("dev_" + deviceId, null);
            if (!TextUtils.isEmpty(raw)) {
                JSONObject obj = new JSONObject(raw);
                MEMORY_REMOTE_APPS.put(deviceId, obj);
                return obj;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static void appendCachedRemoteAppSummaries(Context context, JSONObject root) {
        if (context == null || root == null) return;
        try {
            JSONObject labels = new JSONObject();
            JSONObject cachedCaches = new JSONObject();
            SharedPreferences sp = context.getSharedPreferences(PREF_REMOTE_APPS_CACHE, Context.MODE_PRIVATE);
            Map<String, ?> all = sp.getAll();
            for (Map.Entry<String, ?> entry : all.entrySet()) {
                String key = entry.getKey();
                if (key == null || !key.startsWith("dev_")) continue;
                String devId = key.substring(4);
                Object val = entry.getValue();
                if (!(val instanceof String)) continue;
                try {
                    JSONObject devObj = new JSONObject((String) val);
                    MEMORY_REMOTE_APPS.putIfAbsent(devId, devObj);
                    cachedCaches.put(devId, devObj);
                    JSONArray apps = devObj.optJSONArray("apps");
                    if (apps != null) {
                        for (int i = 0; i < apps.length(); i++) {
                            JSONObject a = apps.optJSONObject(i);
                            if (a == null) continue;
                            String p = a.optString("packageName", "");
                            String l = a.optString("label", "");
                            if (!p.isEmpty() && !l.isEmpty() && !labels.has(p)) {
                                labels.put(p, l);
                            }
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
            root.put("remoteAppLabels", labels);
            root.put("remoteAppsCaches", cachedCaches);
        } catch (Throwable ignored) {
        }
    }

    public static boolean isCrossDeviceServiceProcess(Context context) {
        String proc = getCurrentProcessName(context);
        return "com.milink.crossdeviceservice".equals(proc) || proc.endsWith(":crossdeviceservice");
    }

    public static String getCurrentProcessName(Context context) {
        try {
            if (Build.VERSION.SDK_INT >= 28) {
                String name = android.app.Application.getProcessName();
                if (name != null) return name;
            }
        } catch (Throwable ignored) {
        }
        return context != null ? context.getPackageName() : "";
    }

    public static JSONObject handleGetHistory(Context context, ClassLoader cl) throws Exception {
        captureAppContext(context);
        if (cl != null) {
            sHostClassLoader = cl;
        }
        warmDeviceNameCache(context, cl, true);
        JSONObject res = sHistoryStore.exportJson(context);
        JSONArray arr = res.optJSONArray("entries");
        String localId = sLocalDeviceId;
        String localName = sLocalDeviceName;
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject item = arr.optJSONObject(i);
                if (item == null) continue;
                String peerId = item.optString("peerId", "").trim();
                String currentPeerName = item.optString("peerName", "").trim();
                if (!peerId.isEmpty() && !peerId.equals(localId)) {
                    String resolvedPeer = lookupDeviceName(peerId);
                    boolean poisonedAsLocal = !localName.isEmpty() && currentPeerName.equals(localName)
                            && !resolvedPeer.isEmpty() && !resolvedPeer.equals(localName);
                    if (!resolvedPeer.isEmpty() && (currentPeerName.isEmpty() || poisonedAsLocal)) {
                        item.put("peerName", resolvedPeer);
                    }
                }
                String pkg = item.optString("packageName", "").trim();
                if (!pkg.isEmpty() && item.optString("appName", "").trim().isEmpty()) {
                    String resolvedApp = resolveAppLabel(context, pkg);
                    if (!resolvedApp.isEmpty()) {
                        item.put("appName", resolvedApp);
                    }
                }
            }
        }
        return res;
    }

    public static JSONObject handleClearHistory(Context context) throws Exception {
        captureAppContext(context);
        return sHistoryStore.clear(context);
    }

    public static JSONObject handleDeleteHistoryEntry(Context context, JSONObject payload) throws Exception {
        captureAppContext(context);
        String id = payload != null ? payload.optString("id", "") : "";
        return sHistoryStore.deleteEntry(context, id);
    }

    public static JSONObject handleSetHistoryConfig(Context context, JSONObject payload) throws Exception {
        captureAppContext(context);
        Boolean enabled = (payload != null && payload.has("enabled")) ? payload.optBoolean("enabled") : null;
        Boolean hideContent = (payload != null && payload.has("hideContent")) ? payload.optBoolean("hideContent") : null;
        Boolean debugLog = (payload != null && payload.has("debugLog")) ? payload.optBoolean("debugLog") : null;
        return sHistoryStore.setConfig(context, enabled, hideContent, debugLog);
    }

    private static void recordIncomingNotificationMessage(
            Context context,
            Object notifMsg,
            int showType,
            boolean forcedNearby,
            String customReason
    ) {
        captureAppContext(context);
        if (notifMsg == null) return;
        try {
            String pkg = invokeStringGetter(notifMsg, "getPackageName");
            String senderId = invokeStringGetter(notifMsg, "getSenderDeviceId");
            String senderName = invokeStringGetter(notifMsg, "getDeviceName");
            if (!senderId.isEmpty() && !senderName.isEmpty()) {
                DEVICE_NAME_CACHE.putIfAbsent(senderId, senderName);
            }
            String title = invokeStringGetter(notifMsg, "getTitle");
            String content = invokeStringGetter(notifMsg, "getContent");
            String focusParam = invokeStringGetter(notifMsg, "getFocusParam");
            String verifyCode = invokeStringGetter(notifMsg, "getVerifyCode");

            boolean isNearby = forcedNearby;
            if (!isNearby && !senderId.isEmpty()) {
                Long seenAt = RECENT_NEARBY_SENDERS.get(senderId);
                if (seenAt != null && (System.currentTimeMillis() - seenAt) < 5_000L) {
                    isNearby = true;
                }
            }
            String transport = isNearby ? NotifyHistoryStore.TRANSPORT_NEARBY : NotifyHistoryStore.TRANSPORT_CLOUD;
            String modeSuffix = !verifyCode.isEmpty()
                    ? " · 验证码"
                    : (!focusParam.isEmpty() ? " · 含焦点样式" : "");

            String status;
            String reason;
            if (customReason != null && !customReason.isEmpty()) {
                status = NotifyHistoryStore.STATUS_BLOCKED;
                reason = customReason;
            } else if (showType == -1) {
                status = NotifyHistoryStore.STATUS_BLOCKED;
                reason = "仅支持默认 6 款应用（可在设置开启「支持全部第三方应用」）";
            } else if (showType == 0) {
                status = NotifyHistoryStore.STATUS_SKIPPED;
                reason = "系统设为静默，未在本机弹出";
            } else if (showType == 2) {
                status = NotifyHistoryStore.STATUS_RECEIVED;
                reason = "已收到 · 支持小窗打开镜像" + modeSuffix;
            } else {
                status = NotifyHistoryStore.STATUS_RECEIVED;
                reason = "已收到 · 弹窗展示" + modeSuffix;
            }

            Context bestCtx = context != null ? context : sAppContext;
            boolean isLiveFocus = (showType == 1 || showType == 2) && !focusParam.isEmpty() && verifyCode.isEmpty();
            String debugInfo = "showType=" + showType
                    + "; forcedNearby=" + (forcedNearby ? 1 : 0)
                    + "; focus=" + (!focusParam.isEmpty() ? 1 : 0)
                    + "; code=" + (!verifyCode.isEmpty() ? 1 : 0)
                    + "; allApps=" + (FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_ALL_APPS, true) ? 1 : 0);
            sHistoryStore.recordCoalesced(
                    bestCtx,
                    NotifyHistoryStore.CHANNEL_MILINK,
                    NotifyHistoryStore.DIR_INCOMING,
                    pkg,
                    resolveAppLabel(bestCtx, pkg),
                    senderId,
                    !senderName.isEmpty() ? senderName : lookupDeviceName(senderId),
                    title,
                    content,
                    transport,
                    status,
                    reason,
                    "",
                    isLiveFocus ? ("milink_focus_in:" + pkg) : "",
                    isLiveFocus ? NotifyHistoryStore.FOCUS_COALESCE_WINDOW_MS : 0L,
                    debugInfo
            );
        } catch (Throwable ignored) {
        }
    }

    private static void recordOngoingSkipIfSubscribed(
            Context context,
            ClassLoader cl,
            StatusBarNotification sbn,
            String reason
    ) {
        if (sbn == null || sbn.getNotification() == null) return;
        String pkg = safeStr(sbn.getPackageName()).trim();
        if (pkg.isEmpty() || !isPkgSubscribedForTransCached(context, cl, pkg)) {
            return;
        }
        Notification n = sbn.getNotification();
        Bundle extras = n.extras;
        String title = "";
        String content = "";
        if (extras != null) {
            CharSequence t = extras.getCharSequence(Notification.EXTRA_TITLE);
            CharSequence c = extras.getCharSequence(Notification.EXTRA_TEXT);
            if (t != null) title = t.toString();
            if (c != null) content = c.toString();
        }
        Context bestCtx = context != null ? context : sAppContext;
        String debugInfo = "stage=ongoing_skip; allApps="
                + (FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_ALL_APPS, true) ? 1 : 0);
        sHistoryStore.recordCoalesced(
                bestCtx,
                NotifyHistoryStore.CHANNEL_MILINK,
                NotifyHistoryStore.DIR_OUTGOING,
                pkg,
                resolveAppLabel(bestCtx, pkg),
                "",
                "",
                title,
                content,
                "",
                NotifyHistoryStore.STATUS_SKIPPED,
                reason,
                "",
                "",
                0L,
                debugInfo
        );
    }

    private static boolean isPkgSubscribedForTransCached(Context context, ClassLoader cl, String pkg) {
        long now = System.currentTimeMillis();
        if (now - sSubscribedPkgsLoadedAtMs > 10_000L && context != null && cl != null) {
            Set<String> next = new LinkedHashSet<>();
            try {
                Class<?> smCls = cl.loadClass(CLS_SUBSCRIPTION_MANAGER);
                Constructor<?> ctor = smCls.getConstructor(Context.class, String.class);
                Object sm = ctor.newInstance(context, FEATURE_TRANS);
                Object listObj = smCls.getMethod("getSubDeviceAppList").invoke(sm);
                if (listObj instanceof Collection) {
                    for (Object info : (Collection<?>) listObj) {
                        if (info == null) continue;
                        int sw = ((Number) info.getClass().getMethod("getDeviceSwitch").invoke(info)).intValue();
                        if (sw != 1) continue;
                        Object appList = info.getClass().getMethod("getSubscriptionAppInfoList").invoke(info);
                        if (appList instanceof Collection) {
                            for (Object appInfo : (Collection<?>) appList) {
                                if (appInfo == null) continue;
                                String p = safeStr(appInfo.getClass().getMethod("getPackageName").invoke(appInfo)).trim();
                                if (!p.isEmpty()) next.add(p);
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            sSubscribedTransPkgs = next;
            sSubscribedPkgsLoadedAtMs = now;
        }
        return sSubscribedTransPkgs.contains(pkg);
    }

    private static void warmDeviceNameCache(Context context, ClassLoader cl, boolean force) {
        if (context == null) return;
        ClassLoader effectiveCl = cl != null ? cl : (sHostClassLoader != null ? sHostClassLoader : context.getClassLoader());
        if (effectiveCl == null) return;
        long now = System.currentTimeMillis();
        if (!force && (now - sDeviceNamesWarmedAtMs) < 30_000L && !DEVICE_NAME_CACHE.isEmpty()) {
            return;
        }
        sDeviceNamesWarmedAtMs = now;
        try {
            Class<?> nmCls = effectiveCl.loadClass("com.xiaomi.continuity.networking.NetworkingManager");
            Object nm = nmCls.getMethod("getInstance", Context.class).invoke(null, context);
            Object localInfo = nm != null ? nmCls.getMethod("getLocalDeviceInfo").invoke(nm) : null;
            if (localInfo != null) {
                String lid = safeStr(localInfo.getClass().getMethod("getDeviceId").invoke(localInfo)).trim();
                String lname = safeStr(localInfo.getClass().getMethod("getDeviceName").invoke(localInfo)).trim();
                if (!lid.isEmpty()) sLocalDeviceId = lid;
                if (!lname.isEmpty()) sLocalDeviceName = lname;
            }
            Object listObj = nm != null ? nmCls.getMethod("getTrustedDeviceList").invoke(nm) : null;
            if (listObj instanceof Collection) {
                for (Object td : (Collection<?>) listObj) {
                    if (td == null) continue;
                    String id = safeStr(td.getClass().getMethod("getDeviceId").invoke(td)).trim();
                    String name = safeStr(td.getClass().getMethod("getDeviceName").invoke(td)).trim();
                    if (!id.isEmpty() && !name.isEmpty() && !id.equals(sLocalDeviceId)) {
                        DEVICE_NAME_CACHE.put(id, name);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        // 离线已订阅设备（如已关机/断网的 Redmi K40）不在 getTrustedDeviceList() 中，需补充从 SubscriptionManager 缓存名称
        try {
            Class<?> smCls = effectiveCl.loadClass(CLS_SUBSCRIPTION_MANAGER);
            Constructor<?> ctor = smCls.getConstructor(Context.class, String.class);
            Object sm = ctor.newInstance(context, FEATURE_TRANS);
            Object listObj = smCls.getMethod("getSubDeviceAppList").invoke(sm);
            if (listObj instanceof Collection) {
                for (Object info : (Collection<?>) listObj) {
                    if (info == null) continue;
                    String id = safeStr(info.getClass().getMethod("getDeviceId").invoke(info)).trim();
                    String name = safeStr(info.getClass().getMethod("getDeviceName").invoke(info)).trim();
                    if (!id.isEmpty() && !name.isEmpty() && !id.equals(sLocalDeviceId)) {
                        DEVICE_NAME_CACHE.putIfAbsent(id, name);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static String resolveDeviceName(Context context, ClassLoader cl, String deviceId) {
        if (deviceId == null || deviceId.trim().isEmpty()) return "";
        String cleanId = deviceId.trim();
        String cached = DEVICE_NAME_CACHE.get(cleanId);
        if (cached != null && !cached.isEmpty() && (!cached.equals(sLocalDeviceName) || cleanId.equals(sLocalDeviceId))) {
            return cached;
        }
        warmDeviceNameCache(context, cl, true);
        String resolved = DEVICE_NAME_CACHE.get(cleanId);
        return resolved != null ? resolved : "";
    }

    private static String lookupDeviceName(String deviceId) {
        if (deviceId == null || deviceId.trim().isEmpty()) return "";
        String v = DEVICE_NAME_CACHE.get(deviceId.trim());
        return v != null ? v : "";
    }

    private static String resolveAppLabel(Context context, String pkg) {
        if (pkg == null || pkg.trim().isEmpty()) return "";
        String cleanPkg = pkg.trim();
        String cached = LOCAL_APP_LABEL_CACHE.get(cleanPkg);
        if (cached != null) return cached;

        String label = "";
        if (context != null) {
            try {
                PackageManager pm = context.getPackageManager();
                if (pm != null) {
                    ApplicationInfo ai = pm.getApplicationInfo(cleanPkg, 0);
                    CharSequence cs = pm.getApplicationLabel(ai);
                    if (cs != null && !cs.toString().trim().isEmpty() && !cleanPkg.equals(cs.toString().trim())) {
                        label = cs.toString().trim();
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        if (label.isEmpty() && context != null) {
            label = lookupCachedRemoteAppLabel(context, cleanPkg);
        }
        if (!label.isEmpty()) {
            LOCAL_APP_LABEL_CACHE.put(cleanPkg, label);
        }
        return label;
    }

    private static String lookupCachedRemoteAppLabel(Context context, String pkg) {
        try {
            if (MEMORY_REMOTE_APPS.isEmpty()) {
                SharedPreferences sp = context.getSharedPreferences(PREF_REMOTE_APPS_CACHE, Context.MODE_PRIVATE);
                Map<String, ?> all = sp.getAll();
                for (Map.Entry<String, ?> entry : all.entrySet()) {
                    if (entry.getKey() != null && entry.getKey().startsWith("dev_") && entry.getValue() instanceof String) {
                        MEMORY_REMOTE_APPS.putIfAbsent(entry.getKey().substring(4), new JSONObject((String) entry.getValue()));
                    }
                }
            }
            for (JSONObject devObj : MEMORY_REMOTE_APPS.values()) {
                JSONArray apps = devObj.optJSONArray("apps");
                if (apps == null) continue;
                for (int i = 0; i < apps.length(); i++) {
                    JSONObject a = apps.optJSONObject(i);
                    if (a != null && pkg.equals(a.optString("packageName", ""))) {
                        String l = a.optString("label", "").trim();
                        if (!l.isEmpty()) return l;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private static Context resolveProcessorContext(Object obj) {
        if (obj != null) {
            Class<?> c = obj.getClass();
            while (c != null && c != Object.class) {
                for (Field f : c.getDeclaredFields()) {
                    if (Context.class.isAssignableFrom(f.getType())) {
                        try {
                            f.setAccessible(true);
                            Object v = f.get(obj);
                            if (v instanceof Context) {
                                return (Context) v;
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                }
                c = c.getSuperclass();
            }
        }
        return sAppContext;
    }

    private static String invokeStringGetter(Object target, String methodName) {
        try {
            Object v = target.getClass().getMethod(methodName).invoke(target);
            return v != null ? v.toString() : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String safeStr(Object obj) {
        return obj == null ? "" : String.valueOf(obj);
    }

    private static void invokeStatic(Class<?> cls, String name, Class<?>[] paramTypes, Object... args) {
        try {
            Method m = cls.getMethod(name, paramTypes);
            m.setAccessible(true);
            m.invoke(null, args);
        } catch (Throwable ignored) {
        }
    }
}
