package com.xiaomi.mirror.fix.bridge;

import android.app.Notification;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 设备互联 (com.milink.service) 原生跨设备通知收发历史记录、云端发送超时回调代理与设备名称缓存助手。
 */
final class MilinkNotifyHistoryHelper {

    private static final String FEATURE_TRANS = "notification_trans_feature";
    private static final long CLOUD_CALLBACK_TIMEOUT_MS = 20_000L;

    private static final NotifyHistoryStore sHistoryStore = new NotifyHistoryStore("mmf_milink_history_v1.json", 300);
    private static final Map<String, Object> RECENT_BUILT_MESSAGES = new LinkedHashMap<String, Object>(32, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Object> eldest) {
            return size() > 64;
        }
    };
    private static final Map<String, String> DEVICE_NAME_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, Long> RECENT_NEARBY_SENDERS = new ConcurrentHashMap<>();
    private static volatile Set<String> sSubscribedTransPkgs = Collections.emptySet();
    private static volatile long sSubscribedPkgsLoadedAtMs = 0L;
    private static volatile long sDeviceNamesWarmedAtMs = 0L;
    private static volatile String sLocalDeviceId = "";
    private static volatile String sLocalDeviceName = "";
    private static volatile Handler sCloudTimeoutHandler;

    private MilinkNotifyHistoryHelper() {
    }

    static void ensureLoaded(Context appContext) {
        sHistoryStore.ensureLoaded(appContext);
    }

    static void cacheBuiltNotificationMessage(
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

    static Object getCachedBuiltNotificationMessage(String targetDeviceId, String pkgName) {
        if (TextUtils.isEmpty(targetDeviceId) || TextUtils.isEmpty(pkgName)) return null;
        synchronized (RECENT_BUILT_MESSAGES) {
            return RECENT_BUILT_MESSAGES.get(targetDeviceId + "|" + pkgName);
        }
    }

    static void noteNearbySender(String senderDeviceId) {
        if (!TextUtils.isEmpty(senderDeviceId)) {
            RECENT_NEARBY_SENDERS.put(senderDeviceId, System.currentTimeMillis());
        }
    }

    static void recordOutgoingTransFromHook(
            Object mgrObj,
            String targetDeviceId,
            Object notifMsg,
            boolean isRedirectLocal,
            Throwable error
    ) {
        recordOutgoingTransMessage(
                MilinkNotificationHelper.resolveProcessorContext(mgrObj),
                targetDeviceId,
                notifMsg,
                isRedirectLocal,
                error
        );
    }

    static void recordOutgoingTransMessage(
            Context context,
            String targetDeviceId,
            Object notifMsg,
            boolean isRedirectLocal,
            Throwable error
    ) {
        MilinkNotificationHelper.captureAppContext(context);
        if (notifMsg == null) return;
        try {
            String pkg = MilinkNotificationHelper.invokeStringGetter(notifMsg, "getPackageName");
            String title = MilinkNotificationHelper.invokeStringGetter(notifMsg, "getTitle");
            String content = MilinkNotificationHelper.invokeStringGetter(notifMsg, "getContent");
            String verifyCode = MilinkNotificationHelper.invokeStringGetter(notifMsg, "getVerifyCode");
            String focusParam = MilinkNotificationHelper.invokeStringGetter(notifMsg, "getFocusParam");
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

            Context bestCtx = context != null ? context : MilinkNotificationHelper.getAppContext();
            if (!pkg.isEmpty()) {
                NotifyHistoryIconCache.cacheFromMilinkNotificationMessage(bestCtx, pkg, notifMsg);
            }
            ClassLoader cl = bestCtx != null ? bestCtx.getClassLoader() : MilinkNotificationHelper.getHostClassLoader();
            String peerName = resolveDeviceName(bestCtx, cl, targetDeviceId);
            boolean isLiveFocus = error == null && !focusParam.isEmpty() && verifyCode.isEmpty();
            StringBuilder dbg = new StringBuilder();
            dbg.append("transport=").append(transport)
                    .append("; redirect=").append(isRedirectLocal ? 1 : 0)
                    .append("; focus=").append(!focusParam.isEmpty() ? 1 : 0)
                    .append("; code=").append(!verifyCode.isEmpty() ? 1 : 0);
            appendFocusStyleDebug(dbg, focusParam, verifyCode);
            appendOutgoingNativeConfigDebug(dbg);
            if (error != null) {
                dbg.append("; err=").append(error.getClass().getSimpleName())
                        .append(':').append(MilinkNotificationHelper.safeStr(error.getMessage()));
            }
            String debugInfo = dbg.toString();
            sHistoryStore.recordCoalesced(
                    bestCtx,
                    NotifyHistoryStore.CHANNEL_MILINK,
                    NotifyHistoryStore.DIR_OUTGOING,
                    pkg,
                    MilinkRemoteAppCatalogHelper.resolveAppLabel(bestCtx, pkg),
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

    static void recordOutgoingCloudMessage(
            Context context,
            String targetDeviceId,
            String pkgName,
            Throwable error
    ) {
        MilinkNotificationHelper.captureAppContext(context);
        String pkg = MilinkNotificationHelper.safeStr(pkgName).trim();
        Object cachedMsg = getCachedBuiltNotificationMessage(targetDeviceId, pkg);
        String title = cachedMsg != null ? MilinkNotificationHelper.invokeStringGetter(cachedMsg, "getTitle") : "";
        String content = cachedMsg != null ? MilinkNotificationHelper.invokeStringGetter(cachedMsg, "getContent") : "";
        String verifyCode = cachedMsg != null ? MilinkNotificationHelper.invokeStringGetter(cachedMsg, "getVerifyCode") : "";
        String focusParam = cachedMsg != null ? MilinkNotificationHelper.invokeStringGetter(cachedMsg, "getFocusParam") : "";
        String modeSuffix = !verifyCode.isEmpty()
                ? " · 验证码"
                : (!focusParam.isEmpty() ? " · 含焦点样式" : "");

        String status = error == null ? NotifyHistoryStore.STATUS_SENT : NotifyHistoryStore.STATUS_FAILED;
        String reason = error == null
                ? ("已通过云端发出" + modeSuffix)
                : ("云端发送异常: " + (error.getMessage() != null ? error.getMessage() : error.getClass().getSimpleName()));

        Context bestCtx = context != null ? context : MilinkNotificationHelper.getAppContext();
        ClassLoader cl = bestCtx != null ? bestCtx.getClassLoader() : MilinkNotificationHelper.getHostClassLoader();
        String peerName = resolveDeviceName(bestCtx, cl, targetDeviceId);
        boolean isLiveFocus = error == null && !focusParam.isEmpty() && verifyCode.isEmpty();
        StringBuilder dbg = new StringBuilder();
        dbg.append("transport=cloud")
                .append("; focus=").append(!focusParam.isEmpty() ? 1 : 0)
                .append("; code=").append(!verifyCode.isEmpty() ? 1 : 0);
        appendFocusStyleDebug(dbg, focusParam, verifyCode);
        appendOutgoingNativeConfigDebug(dbg);
        if (error != null) {
            dbg.append("; err=").append(error.getClass().getSimpleName())
                    .append(':').append(MilinkNotificationHelper.safeStr(error.getMessage()));
        }
        String debugInfo = dbg.toString();
        sHistoryStore.recordCoalesced(
                bestCtx,
                NotifyHistoryStore.CHANNEL_MILINK,
                NotifyHistoryStore.DIR_OUTGOING,
                pkg,
                MilinkRemoteAppCatalogHelper.resolveAppLabel(bestCtx, pkg),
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

    private static Handler ensureCloudTimeoutHandler() {
        Handler h = sCloudTimeoutHandler;
        if (h != null) return h;
        synchronized (MilinkNotifyHistoryHelper.class) {
            if (sCloudTimeoutHandler == null) {
                try {
                    sCloudTimeoutHandler = new Handler(Looper.getMainLooper());
                } catch (Throwable ignored) {
                }
            }
            return sCloudTimeoutHandler;
        }
    }

    static Object wrapCloudSendCallback(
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
            bizResult = MilinkNotificationHelper.invokeStringGetter(body, "getResult");
            bizDesc = MilinkNotificationHelper.invokeStringGetter(body, "getDescription");
            bizReason = MilinkNotificationHelper.invokeStringGetter(body, "getReason");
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

    static JSONObject handleGetHistory(Context context, ClassLoader cl) throws Exception {
        MilinkNotificationHelper.captureAppContext(context);
        if (cl != null) {
            MilinkNotificationHelper.setHostClassLoader(cl);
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
                    String resolvedApp = MilinkRemoteAppCatalogHelper.resolveAppLabel(context, pkg);
                    if (!resolvedApp.isEmpty()) {
                        item.put("appName", resolvedApp);
                    }
                }
            }
        }
        return res;
    }

    static JSONObject handleClearHistory(Context context) throws Exception {
        MilinkNotificationHelper.captureAppContext(context);
        return sHistoryStore.clear(context);
    }

    static JSONObject handleDeleteHistoryEntry(Context context, JSONObject payload) throws Exception {
        MilinkNotificationHelper.captureAppContext(context);
        String id = payload != null ? payload.optString("id", "") : "";
        return sHistoryStore.deleteEntry(context, id);
    }

    static JSONObject handleSetHistoryConfig(Context context, JSONObject payload) throws Exception {
        MilinkNotificationHelper.captureAppContext(context);
        Boolean enabled = (payload != null && payload.has("enabled")) ? payload.optBoolean("enabled") : null;
        Boolean hideContent = (payload != null && payload.has("hideContent")) ? payload.optBoolean("hideContent") : null;
        Boolean debugLog = (payload != null && payload.has("debugLog")) ? payload.optBoolean("debugLog") : null;
        return sHistoryStore.setConfig(context, enabled, hideContent, debugLog);
    }

    static void recordIncomingNotificationMessage(
            Context context,
            Object notifMsg,
            int showType,
            boolean forcedNearby,
            String customReason
    ) {
        MilinkNotificationHelper.captureAppContext(context);
        if (notifMsg == null) return;
        try {
            String pkg = MilinkNotificationHelper.invokeStringGetter(notifMsg, "getPackageName");
            String senderId = MilinkNotificationHelper.invokeStringGetter(notifMsg, "getSenderDeviceId");
            String senderName = MilinkNotificationHelper.invokeStringGetter(notifMsg, "getDeviceName");
            if (!senderId.isEmpty() && !senderName.isEmpty()) {
                DEVICE_NAME_CACHE.putIfAbsent(senderId, senderName);
            }
            String title = MilinkNotificationHelper.invokeStringGetter(notifMsg, "getTitle");
            String content = MilinkNotificationHelper.invokeStringGetter(notifMsg, "getContent");
            String focusParam = MilinkNotificationHelper.invokeStringGetter(notifMsg, "getFocusParam");
            String verifyCode = MilinkNotificationHelper.invokeStringGetter(notifMsg, "getVerifyCode");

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

            Context bestCtx = context != null ? context : MilinkNotificationHelper.getAppContext();
            if (!pkg.isEmpty()) {
                NotifyHistoryIconCache.cacheFromMilinkNotificationMessage(bestCtx, pkg, notifMsg);
            }
            boolean isLiveFocus = (showType == 1 || showType == 2) && !focusParam.isEmpty() && verifyCode.isEmpty();
            StringBuilder dbg = new StringBuilder();
            dbg.append("showType=").append(showType)
                    .append("; forcedNearby=").append(forcedNearby ? 1 : 0)
                    .append("; focus=").append(!focusParam.isEmpty() ? 1 : 0)
                    .append("; code=").append(!verifyCode.isEmpty() ? 1 : 0);
            appendFocusStyleDebug(dbg, focusParam, verifyCode);
            dbg.append("; allApps=").append(FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_ALL_APPS, true) ? 1 : 0)
                    .append("; padUnlock=").append(FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY) ? 1 : 0);
            String debugInfo = dbg.toString();
            sHistoryStore.recordCoalesced(
                    bestCtx,
                    NotifyHistoryStore.CHANNEL_MILINK,
                    NotifyHistoryStore.DIR_INCOMING,
                    pkg,
                    MilinkRemoteAppCatalogHelper.resolveAppLabel(bestCtx, pkg),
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

    static void recordOngoingSkipIfSubscribed(
            Context context,
            ClassLoader cl,
            StatusBarNotification sbn,
            String reason
    ) {
        if (sbn == null || sbn.getNotification() == null) return;
        String pkg = MilinkNotificationHelper.safeStr(sbn.getPackageName()).trim();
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
        Context bestCtx = context != null ? context : MilinkNotificationHelper.getAppContext();
        String tag = MilinkNotificationHelper.safeStr(sbn.getTag());
        String cat = n.category != null ? n.category : "";
        StringBuilder dbg = new StringBuilder();
        dbg.append("stage=ongoing_skip")
                .append("; slot=").append(tag).append('#').append(sbn.getId());
        if (!cat.isEmpty()) {
            dbg.append("; cat=").append(cat);
        }
        dbg.append("; flags=0x").append(Integer.toHexString(n.flags))
                .append("; allApps=").append(FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_ALL_APPS, true) ? 1 : 0);
        String debugInfo = dbg.toString();
        sHistoryStore.recordCoalesced(
                bestCtx,
                NotifyHistoryStore.CHANNEL_MILINK,
                NotifyHistoryStore.DIR_OUTGOING,
                pkg,
                MilinkRemoteAppCatalogHelper.resolveAppLabel(bestCtx, pkg),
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

    static void recordThrottleSkipIfDebug(
            Context context,
            ClassLoader cl,
            StatusBarNotification sbn
    ) {
        if (sbn == null || sbn.getNotification() == null) return;
        Context bestCtx = context != null ? context : MilinkNotificationHelper.getAppContext();
        if (!sHistoryStore.isDebugLogEnabled(bestCtx)) {
            return;
        }
        String pkg = MilinkNotificationHelper.safeStr(sbn.getPackageName()).trim();
        if (pkg.isEmpty() || !isPkgSubscribedForTransCached(bestCtx, cl, pkg)) {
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
        String tag = MilinkNotificationHelper.safeStr(sbn.getTag());
        int id = sbn.getId();
        sHistoryStore.recordCoalesced(
                bestCtx,
                NotifyHistoryStore.CHANNEL_MILINK,
                NotifyHistoryStore.DIR_OUTGOING,
                pkg,
                MilinkRemoteAppCatalogHelper.resolveAppLabel(bestCtx, pkg),
                "",
                "",
                title,
                content,
                "",
                NotifyHistoryStore.STATUS_SKIPPED,
                "已节流：高频进度/刷屏通知",
                "已节流",
                "throttle:milink:" + pkg + ":" + tag + ":" + id,
                5 * 60_000L,
                "stage=throttle; channel=milink; slot=" + tag + "#" + id
        );
    }

    private static boolean isPkgSubscribedForTransCached(Context context, ClassLoader cl, String pkg) {
        long now = System.currentTimeMillis();
        if (now - sSubscribedPkgsLoadedAtMs > 10_000L && context != null && cl != null) {
            Set<String> next = new LinkedHashSet<>();
            try {
                Class<?> smCls = cl.loadClass(MilinkNotificationHelper.CLS_SUBSCRIPTION_MANAGER);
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
                                String p = MilinkNotificationHelper.safeStr(
                                        appInfo.getClass().getMethod("getPackageName").invoke(appInfo)).trim();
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
        ClassLoader effectiveCl = cl != null
                ? cl
                : (MilinkNotificationHelper.getHostClassLoader() != null
                ? MilinkNotificationHelper.getHostClassLoader()
                : context.getClassLoader());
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
                String lid = MilinkNotificationHelper.safeStr(
                        localInfo.getClass().getMethod("getDeviceId").invoke(localInfo)).trim();
                String lname = MilinkNotificationHelper.safeStr(
                        localInfo.getClass().getMethod("getDeviceName").invoke(localInfo)).trim();
                if (!lid.isEmpty()) sLocalDeviceId = lid;
                if (!lname.isEmpty()) sLocalDeviceName = lname;
            }
            Object listObj = nm != null ? nmCls.getMethod("getTrustedDeviceList").invoke(nm) : null;
            if (listObj instanceof Collection) {
                for (Object td : (Collection<?>) listObj) {
                    if (td == null) continue;
                    String id = MilinkNotificationHelper.safeStr(
                            td.getClass().getMethod("getDeviceId").invoke(td)).trim();
                    String name = MilinkNotificationHelper.safeStr(
                            td.getClass().getMethod("getDeviceName").invoke(td)).trim();
                    if (!id.isEmpty() && !name.isEmpty() && !id.equals(sLocalDeviceId)) {
                        DEVICE_NAME_CACHE.put(id, name);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        // 离线已订阅设备（如已关机/断网的 Redmi K40）不在 getTrustedDeviceList() 中，需补充从 SubscriptionManager 缓存名称
        try {
            Class<?> smCls = effectiveCl.loadClass(MilinkNotificationHelper.CLS_SUBSCRIPTION_MANAGER);
            Constructor<?> ctor = smCls.getConstructor(Context.class, String.class);
            Object sm = ctor.newInstance(context, FEATURE_TRANS);
            Object listObj = smCls.getMethod("getSubDeviceAppList").invoke(sm);
            if (listObj instanceof Collection) {
                for (Object info : (Collection<?>) listObj) {
                    if (info == null) continue;
                    String id = MilinkNotificationHelper.safeStr(
                            info.getClass().getMethod("getDeviceId").invoke(info)).trim();
                    String name = MilinkNotificationHelper.safeStr(
                            info.getClass().getMethod("getDeviceName").invoke(info)).trim();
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

    private static void appendFocusStyleDebug(StringBuilder sb, String focusParam, String verifyCode) {
        if (sb == null || focusParam == null || focusParam.isEmpty()
                || (verifyCode != null && !verifyCode.isEmpty())) {
            return;
        }
        String style = FocusIslandSyncHelper.summarizeFocusStyle(focusParam, 0, false, false, false);
        if (!style.isEmpty()) {
            sb.append("; style=").append(style);
        }
        String orderId = FocusIslandSyncHelper.extractFocusOrderId(focusParam);
        if (!orderId.isEmpty()) {
            sb.append("; orderId=").append(orderId);
        }
    }

    private static void appendOutgoingNativeConfigDebug(StringBuilder sb) {
        if (sb == null) return;
        sb.append("; bypassLock=").append(
                        FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_BYPASS_LOCKSCREEN, false) ? 1 : 0)
                .append("; allApps=").append(
                        FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_ALL_APPS, true) ? 1 : 0)
                .append("; bidir=").append(
                        FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_BIDIRECTIONAL, false) ? 1 : 0);
    }

    private static String lookupDeviceName(String deviceId) {
        if (deviceId == null || deviceId.trim().isEmpty()) return "";
        String v = DEVICE_NAME_CACHE.get(deviceId.trim());
        return v != null ? v : "";
    }
}
