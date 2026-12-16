package com.xiaomi.mirror.fix.bridge;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 超级小爱跨端转发 PendingIntent 兜底缓存、镜像跳转延迟协调与手机端超级岛移除撤回同步助手。
 */
final class VoiceAssistFocusRemovalHelper {

    interface RemovalCallback {
        void onRemoveDispatched(String pkg, String srcTag, int srcId, int targetCount, String errorSummary);
    }

    private static final String TAG = "MiMirrorFix-FocusRm";
    private static final String PREFS_VA_MODULE = "mmf_voiceassist_module_prefs";
    private static final String KEY_SENT_FOCUS_RECORDS = "sent_focus_records_json";
    private static final ExecutorService sBgSendExecutor = Executors.newSingleThreadExecutor();
    private static final long SENT_FOCUS_TTL_MS = 24 * 60 * 60_000L;
    private static final long INTENT_CACHE_TTL_MS = 10 * 60_000L;
    private static final int MAX_SENT_FOCUS_RECORDS = 64;
    private static final int MAX_PERSISTED_SENT_FOCUS = 24;

    private static volatile boolean sSentFocusLoaded = false;
    private static final Map<String, SentFocusRecord> sSentFocusRecords =
            new LinkedHashMap<>(32, 0.75f, true);
    private static final Map<String, CachedOutgoingIntent> sOutgoingIntentByKey =
            new LinkedHashMap<>(32, 0.75f, true);
    private static final Map<String, CachedOutgoingIntent> sOutgoingIntentByPkg =
            new LinkedHashMap<>(32, 0.75f, true);

    static final class SentTargetChannel {
        final String deviceId;
        int channel;

        SentTargetChannel(String deviceId, int channel) {
            this.deviceId = deviceId != null ? deviceId : "";
            this.channel = channel;
        }
    }

    static final class SentFocusRecord {
        final String notifKey;
        final String pkg;
        final String srcTag;
        final int srcId;
        final String sourceDeviceId;
        final String sourceDeviceName;
        String orderId;
        long updatedAtMs;
        final List<SentTargetChannel> targets = new ArrayList<>();

        SentFocusRecord(
                String notifKey,
                String pkg,
                String srcTag,
                int srcId,
                String sourceDeviceId,
                String sourceDeviceName,
                String orderId,
                long updatedAtMs
        ) {
            this.notifKey = notifKey != null ? notifKey : "";
            this.pkg = pkg != null ? pkg : "";
            this.srcTag = srcTag != null ? srcTag : "";
            this.srcId = srcId;
            this.sourceDeviceId = sourceDeviceId != null ? sourceDeviceId : "";
            this.sourceDeviceName = sourceDeviceName != null ? sourceDeviceName : "";
            this.orderId = orderId != null ? orderId : "";
            this.updatedAtMs = updatedAtMs;
        }

        void addOrUpdateTarget(String deviceId, int channel) {
            if (deviceId == null || deviceId.isEmpty()) return;
            for (SentTargetChannel tc : targets) {
                if (deviceId.equals(tc.deviceId)) {
                    tc.channel = channel;
                    return;
                }
            }
            targets.add(new SentTargetChannel(deviceId, channel));
        }
    }

    private static final class CachedOutgoingIntent {
        final String notifKey;
        final String pkg;
        final PendingIntent contentIntent;
        final long updatedAtMs;

        CachedOutgoingIntent(String notifKey, String pkg, PendingIntent contentIntent, long updatedAtMs) {
            this.notifKey = notifKey != null ? notifKey : "";
            this.pkg = pkg != null ? pkg : "";
            this.contentIntent = contentIntent;
            this.updatedAtMs = updatedAtMs;
        }
    }

    private VoiceAssistFocusRemovalHelper() {
    }

    /**
     * 平板端点击通知后会几乎同时发出 notif.click IM 与 startRemoteMirrorDisplayByMiclaw：
     * 在小爱侧异步工作线程短暂等待，给手机端 PendingIntent 落地深层页留出缓冲窗口。
     */
    static void handleMirrorResolverCallIfNeeded(String authority, String method, Bundle extras) {
        if (!"com.xiaomi.mirror.callprovider".equals(authority)
                || !"startRemoteMirrorDisplayByMiclaw".equals(method)
                || extras == null) {
            return;
        }
        if (extras.getBoolean("mmfDelayed", false)) {
            return;
        }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            extras.putBoolean("mmfDelayed", true);
            SystemClock.sleep(280L);
        }
    }

    static void cacheOutgoingIntent(String notifKey, String pkg, PendingIntent intent) {
        if (intent == null) return;
        String cleanKey = VoiceAssistReflectionUtil.safeStr(notifKey).trim();
        String cleanPkg = VoiceAssistReflectionUtil.safeStr(pkg).trim();
        long now = System.currentTimeMillis();
        CachedOutgoingIntent entry = new CachedOutgoingIntent(cleanKey, cleanPkg, intent, now);
        synchronized (sOutgoingIntentByKey) {
            if (!cleanKey.isEmpty()) {
                sOutgoingIntentByKey.put(cleanKey, entry);
                while (sOutgoingIntentByKey.size() > MAX_SENT_FOCUS_RECORDS) {
                    Iterator<String> it = sOutgoingIntentByKey.keySet().iterator();
                    if (!it.hasNext()) break;
                    it.next();
                    it.remove();
                }
            }
            if (!cleanPkg.isEmpty()) {
                sOutgoingIntentByPkg.put(cleanPkg, entry);
                while (sOutgoingIntentByPkg.size() > MAX_SENT_FOCUS_RECORDS) {
                    Iterator<String> it = sOutgoingIntentByPkg.keySet().iterator();
                    if (!it.hasNext()) break;
                    it.next();
                    it.remove();
                }
            }
        }
    }

    static final class PendingIntentResolution {
        final PendingIntent intent;
        final String hitSource;
        final String pkg;

        PendingIntentResolution(PendingIntent intent, String hitSource, String pkg) {
            this.intent = intent;
            this.hitSource = hitSource != null ? hitSource : "";
            this.pkg = pkg != null ? pkg : "";
        }
    }

    static PendingIntent resolveFallbackPendingIntent(
            String notifKey,
            PendingIntent original,
            Object forwardListener
    ) {
        return resolveFallbackPendingIntentDetailed(notifKey, original, forwardListener).intent;
    }

    static PendingIntentResolution resolveFallbackPendingIntentDetailed(
            String notifKey,
            PendingIntent original,
            Object forwardListener
    ) {
        String cleanKey = notifKey != null ? notifKey.trim() : "";
        if (original != null || cleanKey.isEmpty()) {
            return new PendingIntentResolution(
                    original,
                    original != null ? "original" : "empty_key",
                    VoiceAssistReflectionUtil.extractPkgFromAndroidNotifKey(cleanKey)
            );
        }
        CachedOutgoingIntent byKey;
        long now = System.currentTimeMillis();
        synchronized (sOutgoingIntentByKey) {
            byKey = sOutgoingIntentByKey.get(cleanKey);
        }
        String targetPkg = byKey != null
                ? byKey.pkg
                : VoiceAssistReflectionUtil.extractPkgFromAndroidNotifKey(cleanKey);

        if (forwardListener instanceof NotificationListenerService && !targetPkg.isEmpty()) {
            try {
                StatusBarNotification[] active =
                        ((NotificationListenerService) forwardListener).getActiveNotifications();
                if (active != null) {
                    PendingIntent focusMatch = null;
                    PendingIntent latestMatch = null;
                    long latestFocusTime = Long.MIN_VALUE;
                    long latestTime = Long.MIN_VALUE;
                    for (StatusBarNotification sbn : active) {
                        if (sbn == null || !targetPkg.equals(sbn.getPackageName())) continue;
                        Notification n = sbn.getNotification();
                        if (n == null || n.contentIntent == null) continue;
                        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;
                        long pt = sbn.getPostTime();
                        if (FocusIslandSyncHelper.isFocusNotification(sbn)) {
                            if (pt >= latestFocusTime) {
                                latestFocusTime = pt;
                                focusMatch = n.contentIntent;
                            }
                        } else if (pt >= latestTime) {
                            latestTime = pt;
                            latestMatch = n.contentIntent;
                        }
                    }
                    if (focusMatch != null) {
                        Log.i(TAG, "resolveFallbackPendingIntent key=" + cleanKey
                                + " pkg=" + targetPkg + " hit=active_focus");
                        return new PendingIntentResolution(focusMatch, "active_focus", targetPkg);
                    }
                    if (latestMatch != null) {
                        Log.i(TAG, "resolveFallbackPendingIntent key=" + cleanKey
                                + " pkg=" + targetPkg + " hit=active_latest");
                        return new PendingIntentResolution(latestMatch, "active_latest", targetPkg);
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        if (byKey != null && byKey.contentIntent != null && (now - byKey.updatedAtMs) <= INTENT_CACHE_TTL_MS) {
            Log.i(TAG, "resolveFallbackPendingIntent key=" + cleanKey
                    + " pkg=" + targetPkg + " hit=cache_key");
            return new PendingIntentResolution(byKey.contentIntent, "cache_key", targetPkg);
        }
        if (!targetPkg.isEmpty()) {
            synchronized (sOutgoingIntentByKey) {
                CachedOutgoingIntent byPkg = sOutgoingIntentByPkg.get(targetPkg);
                if (byPkg != null && byPkg.contentIntent != null
                        && (now - byPkg.updatedAtMs) <= INTENT_CACHE_TTL_MS) {
                    Log.i(TAG, "resolveFallbackPendingIntent key=" + cleanKey
                            + " pkg=" + targetPkg + " hit=cache_pkg");
                    return new PendingIntentResolution(byPkg.contentIntent, "cache_pkg", targetPkg);
                }
            }
        }
        Log.i(TAG, "resolveFallbackPendingIntent key=" + cleanKey + " pkg=" + targetPkg + " hit=miss");
        return new PendingIntentResolution(null, "miss", targetPkg);
    }

    static void ensureLoaded(Context context) {
        if (sSentFocusLoaded || context == null) return;
        synchronized (sSentFocusRecords) {
            if (sSentFocusLoaded) return;
            try {
                SharedPreferences prefs = context.getApplicationContext()
                        .getSharedPreferences(PREFS_VA_MODULE, Context.MODE_PRIVATE);
                String raw = prefs.getString(KEY_SENT_FOCUS_RECORDS, "[]");
                Map<String, SentFocusRecord> loaded = deserializeSentFocusRecords(raw, System.currentTimeMillis());
                for (Map.Entry<String, SentFocusRecord> e : loaded.entrySet()) {
                    sSentFocusRecords.putIfAbsent(e.getKey(), e.getValue());
                }
            } catch (Throwable t) {
                Log.w(TAG, "ensureLoaded failed: " + t.getMessage());
            }
            sSentFocusLoaded = true;
        }
    }

    private static void persistSentFocusRecordsLocked(Context context) {
        if (context == null) return;
        try {
            String json = serializeSentFocusRecords(sSentFocusRecords, System.currentTimeMillis());
            context.getApplicationContext()
                    .getSharedPreferences(PREFS_VA_MODULE, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_SENT_FOCUS_RECORDS, json)
                    .apply();
        } catch (Throwable t) {
            Log.w(TAG, "persistSentFocusRecords failed: " + t.getMessage());
        }
    }

    static String serializeSentFocusRecords(Map<String, SentFocusRecord> records, long nowMs) {
        JSONArray arr = new JSONArray();
        if (records == null || records.isEmpty()) {
            return arr.toString();
        }
        List<SentFocusRecord> list = new ArrayList<>();
        for (SentFocusRecord rec : records.values()) {
            if (rec == null || rec.notifKey.isEmpty() || rec.targets.isEmpty()) continue;
            if ((nowMs - rec.updatedAtMs) > SENT_FOCUS_TTL_MS) continue;
            list.add(rec);
        }
        int start = Math.max(0, list.size() - MAX_PERSISTED_SENT_FOCUS);
        for (int i = start; i < list.size(); i++) {
            SentFocusRecord rec = list.get(i);
            try {
                JSONObject obj = new JSONObject();
                obj.put("notifKey", rec.notifKey);
                obj.put("pkg", rec.pkg);
                obj.put("srcTag", rec.srcTag);
                obj.put("srcId", rec.srcId);
                obj.put("sourceDeviceId", rec.sourceDeviceId);
                obj.put("sourceDeviceName", rec.sourceDeviceName);
                obj.put("orderId", rec.orderId);
                obj.put("updatedAtMs", rec.updatedAtMs);
                JSONArray tArr = new JSONArray();
                for (SentTargetChannel tc : rec.targets) {
                    if (tc == null || tc.deviceId.isEmpty()) continue;
                    JSONObject tObj = new JSONObject();
                    tObj.put("deviceId", tc.deviceId);
                    tObj.put("channel", tc.channel);
                    tArr.put(tObj);
                }
                if (tArr.length() == 0) continue;
                obj.put("targets", tArr);
                arr.put(obj);
            } catch (Throwable ignored) {
            }
        }
        return arr.toString();
    }

    static Map<String, SentFocusRecord> deserializeSentFocusRecords(String raw, long nowMs) {
        Map<String, SentFocusRecord> out = new LinkedHashMap<>();
        if (raw == null || raw.trim().isEmpty()) return out;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj == null) continue;
                String notifKey = obj.optString("notifKey", "").trim();
                String pkg = obj.optString("pkg", "").trim();
                long updatedAtMs = obj.optLong("updatedAtMs", 0L);
                if (notifKey.isEmpty() || pkg.isEmpty() || (nowMs - updatedAtMs) > SENT_FOCUS_TTL_MS) {
                    continue;
                }
                SentFocusRecord rec = new SentFocusRecord(
                        notifKey,
                        pkg,
                        obj.optString("srcTag", ""),
                        obj.optInt("srcId", 0),
                        obj.optString("sourceDeviceId", ""),
                        obj.optString("sourceDeviceName", ""),
                        obj.optString("orderId", ""),
                        updatedAtMs
                );
                JSONArray tArr = obj.optJSONArray("targets");
                if (tArr != null) {
                    for (int j = 0; j < tArr.length(); j++) {
                        JSONObject tObj = tArr.optJSONObject(j);
                        if (tObj == null) continue;
                        String devId = tObj.optString("deviceId", "").trim();
                        int ch = tObj.optInt("channel", 3);
                        rec.addOrUpdateTarget(devId, ch);
                    }
                }
                if (!rec.targets.isEmpty()) {
                    out.put(notifKey, rec);
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    static void handleOutgoingNotificationRemoved(
            Context context,
            Object listener,
            StatusBarNotification sbn,
            Object deviceService,
            Object fallbackListener,
            RemovalCallback callback
    ) {
        if (sbn == null || !FocusIslandSyncHelper.isEnabled()) return;
        String pkg = VoiceAssistReflectionUtil.safeStr(sbn.getPackageName());
        if (BridgeProtocol.VOICEASSIST_PACKAGE.equals(pkg)) return;
        String tag = sbn.getTag();
        if (tag != null && (tag.startsWith("nf:") || tag.startsWith("nf_summary:"))) return;

        final String notifKey = VoiceAssistReflectionUtil.safeStr(sbn.getKey()).trim();
        if (notifKey.isEmpty()) return;

        ensureLoaded(context);
        final SentFocusRecord record;
        synchronized (sSentFocusRecords) {
            record = sSentFocusRecords.remove(notifKey);
            if (record != null) {
                persistSentFocusRecordsLocked(context);
            }
        }
        if (record == null || record.targets.isEmpty() || deviceService == null) {
            return;
        }

        final Object service = deviceService;
        final Object listenerRef = listener != null ? listener : fallbackListener;
        sBgSendExecutor.execute(() -> {
            // 略微延迟以避开部分应用“先 cancel 再立刻重发同 key”的瞬态替换
            SystemClock.sleep(150L);
            if (isNotificationKeyStillActive(listenerRef, notifKey)) {
                synchronized (sSentFocusRecords) {
                    sSentFocusRecords.put(notifKey, record);
                    persistSentFocusRecordsLocked(context);
                }
                return;
            }
            sendFocusRemovePacket(service, record, callback);
        });
    }

    private static boolean isNotificationKeyStillActive(Object listener, String notifKey) {
        if (!(listener instanceof NotificationListenerService) || notifKey == null || notifKey.isEmpty()) {
            return false;
        }
        try {
            StatusBarNotification[] active = ((NotificationListenerService) listener).getActiveNotifications();
            if (active == null) return false;
            for (StatusBarNotification item : active) {
                if (item != null && notifKey.equals(item.getKey())) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    static void trackSentFocusRecord(
            Context context,
            Object[] args,
            int extraIdx,
            JSONObject rpcParams,
            JSONObject notifJson
    ) {
        String notifKey = VoiceAssistReflectionUtil.safeStr(notifJson.optString("notificationKey", "")).trim();
        String pkg = VoiceAssistReflectionUtil.safeStr(notifJson.optString("packageName", "")).trim();
        String targetDeviceId = VoiceAssistReflectionUtil.resolveTargetDeviceIdFromArgs(args, extraIdx);
        if (notifKey.isEmpty() || pkg.isEmpty() || targetDeviceId.isEmpty()) return;

        String srcTag = VoiceAssistReflectionUtil.safeStr(notifJson.optString("notificationTag", ""));
        int srcId = notifJson.optInt("notificationId", 0);
        String sourceDeviceId = VoiceAssistReflectionUtil.safeStr(rpcParams.optString("sourceDeviceId", "")).trim();
        String sourceDeviceName = VoiceAssistReflectionUtil.safeStr(rpcParams.optString("sourceDeviceName", "")).trim();
        JSONObject focusObj = notifJson.optJSONObject("mmfFocus");
        String orderId = focusObj != null
                ? FocusIslandSyncHelper.extractFocusOrderId(focusObj.optString("param", ""))
                : "";
        int channel = 3;
        if (extraIdx + 1 < args.length && args[extraIdx + 1] instanceof Integer) {
            channel = (Integer) args[extraIdx + 1];
        }
        long now = System.currentTimeMillis();
        ensureLoaded(context);
        synchronized (sSentFocusRecords) {
            SentFocusRecord rec = sSentFocusRecords.get(notifKey);
            if (rec == null || (now - rec.updatedAtMs) > SENT_FOCUS_TTL_MS || rec.srcId != srcId) {
                rec = new SentFocusRecord(
                        notifKey, pkg, srcTag, srcId, sourceDeviceId, sourceDeviceName, orderId, now
                );
                sSentFocusRecords.put(notifKey, rec);
            } else {
                rec.updatedAtMs = now;
                if (!orderId.isEmpty()) {
                    rec.orderId = orderId;
                }
            }
            rec.addOrUpdateTarget(targetDeviceId, channel);
            while (sSentFocusRecords.size() > MAX_SENT_FOCUS_RECORDS) {
                Iterator<String> it = sSentFocusRecords.keySet().iterator();
                if (!it.hasNext()) break;
                it.next();
                it.remove();
            }
            persistSentFocusRecordsLocked(context);
        }
    }

    private static void sendFocusRemovePacket(
            Object deviceService,
            SentFocusRecord record,
            RemovalCallback callback
    ) {
        try {
            Method sendMethod = VoiceAssistReflectionUtil.findPrimarySendMessageMethod(deviceService.getClass());
            if (sendMethod == null) {
                Log.w(TAG, "sendFocusRemovePacket skipped: sendMethod not found");
                return;
            }
            ClassLoader cl = deviceService.getClass().getClassLoader();
            Class<?> contCls = cl.loadClass("kotlin.coroutines.Continuation");
            Class<?> emptyCtxCls = cl.loadClass("kotlin.coroutines.EmptyCoroutineContext");
            final Object emptyCtx = emptyCtxCls.getField("INSTANCE").get(null);

            String sourceDev = record.sourceDeviceId;
            if (sourceDev.isEmpty()) {
                sourceDev = VoiceAssistReflectionUtil.callString(deviceService, "getLocalDeviceId");
            }
            if (sourceDev.isEmpty()) {
                Log.w(TAG, "sendFocusRemovePacket skipped: sourceDev empty pkg=" + record.pkg);
                return;
            }

            int sentCount = 0;
            String lastErr = "";
            for (final SentTargetChannel target : record.targets) {
                String uuid = UUID.randomUUID().toString();
                String shortId = uuid.length() >= 8 ? uuid.substring(0, 8) : uuid;

                JSONObject notifObj = new JSONObject();
                notifObj.put("packageName", record.pkg);
                notifObj.put("notificationId", record.srcId);
                notifObj.put("notificationTag", record.srcTag);
                notifObj.put("notificationKey", record.notifKey);
                if (!record.orderId.isEmpty()) {
                    notifObj.put("mmfOrderId", record.orderId);
                }
                notifObj.put("mmfAction", "remove");

                JSONObject rpcParams = new JSONObject();
                rpcParams.put("sourceDeviceId", sourceDev);
                if (!record.sourceDeviceName.isEmpty()) {
                    rpcParams.put("sourceDeviceName", record.sourceDeviceName);
                }
                rpcParams.put("forwardId", "nf_rm_" + shortId);
                rpcParams.put("notification", notifObj);

                JSONObject paramsObj = new JSONObject();
                paramsObj.put("messageId", uuid);
                paramsObj.put("role", "agent");
                paramsObj.put("parts", new JSONArray().put(new JSONObject().put("kind", "text").put("text", "")));
                paramsObj.put("rpccallMethod", "notif.forward");
                paramsObj.put("rpccallParams", rpcParams);
                paramsObj.put("metadata", new JSONObject());

                JSONObject envelope = new JSONObject();
                envelope.put("jsonrpc", "2.0");
                envelope.put("id", System.currentTimeMillis());
                envelope.put("method", "rpc/call");
                envelope.put("params", paramsObj);

                JSONObject root = new JSONObject();
                root.put("linkType", "a2a-task");
                root.put("mid", "mmf_rm_" + shortId);
                root.put("fromDevice", sourceDev);
                root.put("toDevices", new JSONArray().put(target.deviceId));
                root.put("envelope", envelope);

                Object cont = Proxy.newProxyInstance(cl, new Class<?>[]{contCls}, (proxy, m, a) -> {
                    String name = m != null ? m.getName() : "";
                    if ("getContext".equals(name)) {
                        return emptyCtx;
                    }
                    if ("resumeWith".equals(name) && a != null && a.length > 0) {
                        Throwable err = VoiceAssistBridgeHandler.extractContinuationFailure(a[0]);
                        if (err != null) {
                            Log.w(TAG, "sendFocusRemovePacket async failed pkg=" + record.pkg
                                    + " target=" + target.deviceId + " err=" + err.getMessage());
                        } else {
                            Log.i(TAG, "sendFocusRemovePacket async ok pkg=" + record.pkg
                                    + " id=" + record.srcId + " target=" + target.deviceId);
                        }
                    }
                    return null;
                });

                Object res = sendMethod.invoke(
                        deviceService,
                        "",
                        Collections.singletonList(target.deviceId),
                        root.toString(),
                        target.channel,
                        cont
                );
                if (!VoiceAssistBridgeHandler.isSuspendedResult(res)) {
                    Throwable syncErr = VoiceAssistBridgeHandler.extractContinuationFailure(res);
                    if (syncErr != null) {
                        lastErr = syncErr.getMessage() != null
                                ? syncErr.getMessage()
                                : syncErr.getClass().getSimpleName();
                        Log.w(TAG, "sendFocusRemovePacket sync failed pkg=" + record.pkg + " err=" + lastErr);
                        continue;
                    }
                }
                sentCount++;
                Log.i(TAG, "Dispatched focus remove pkg=" + record.pkg
                        + " id=" + record.srcId + " channel=" + target.channel);
            }
            if (callback != null && (sentCount > 0 || !lastErr.isEmpty())) {
                callback.onRemoveDispatched(record.pkg, record.srcTag, record.srcId, sentCount, lastErr);
            }
        } catch (Throwable t) {
            Log.w(TAG, "sendFocusRemovePacket exception pkg=" + record.pkg + ": " + t.getMessage());
            if (callback != null) {
                callback.onRemoveDispatched(record.pkg, record.srcTag, record.srcId, 0, t.getMessage());
            }
        }
    }
}
