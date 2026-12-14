package com.xiaomi.mirror.fix.bridge;

import android.app.Notification;
import android.app.PendingIntent;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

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

    private static final ExecutorService sBgSendExecutor = Executors.newSingleThreadExecutor();
    private static final long SENT_FOCUS_TTL_MS = 24 * 60 * 60_000L;
    private static final long INTENT_CACHE_TTL_MS = 10 * 60_000L;
    private static final int MAX_SENT_FOCUS_RECORDS = 64;

    private static final Map<String, SentFocusRecord> sSentFocusRecords =
            new LinkedHashMap<>(32, 0.75f, true);
    private static final Map<String, CachedOutgoingIntent> sOutgoingIntentByKey =
            new LinkedHashMap<>(32, 0.75f, true);
    private static final Map<String, CachedOutgoingIntent> sOutgoingIntentByPkg =
            new LinkedHashMap<>(32, 0.75f, true);

    private static final class SentTargetChannel {
        final String deviceId;
        final int channel;

        SentTargetChannel(String deviceId, int channel) {
            this.deviceId = deviceId != null ? deviceId : "";
            this.channel = channel;
        }
    }

    private static final class SentFocusRecord {
        final String notifKey;
        final String pkg;
        final String srcTag;
        final int srcId;
        final String sourceDeviceId;
        final String sourceDeviceName;
        final long updatedAtMs;
        final List<SentTargetChannel> targets = new ArrayList<>();

        SentFocusRecord(
                String notifKey,
                String pkg,
                String srcTag,
                int srcId,
                String sourceDeviceId,
                String sourceDeviceName,
                long updatedAtMs
        ) {
            this.notifKey = notifKey;
            this.pkg = pkg;
            this.srcTag = srcTag;
            this.srcId = srcId;
            this.sourceDeviceId = sourceDeviceId;
            this.sourceDeviceName = sourceDeviceName;
            this.updatedAtMs = updatedAtMs;
        }

        void addTarget(String deviceId, int channel) {
            if (deviceId == null || deviceId.isEmpty()) return;
            for (SentTargetChannel tc : targets) {
                if (deviceId.equals(tc.deviceId)) return;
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

    static PendingIntent resolveFallbackPendingIntent(
            String notifKey,
            PendingIntent original,
            Object forwardListener
    ) {
        if (original != null || notifKey == null || notifKey.trim().isEmpty()) {
            return original;
        }
        String cleanKey = notifKey.trim();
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
                    if (focusMatch != null) return focusMatch;
                    if (latestMatch != null) return latestMatch;
                }
            } catch (Throwable ignored) {
            }
        }

        if (byKey != null && byKey.contentIntent != null && (now - byKey.updatedAtMs) <= INTENT_CACHE_TTL_MS) {
            return byKey.contentIntent;
        }
        if (!targetPkg.isEmpty()) {
            synchronized (sOutgoingIntentByKey) {
                CachedOutgoingIntent byPkg = sOutgoingIntentByPkg.get(targetPkg);
                if (byPkg != null && byPkg.contentIntent != null
                        && (now - byPkg.updatedAtMs) <= INTENT_CACHE_TTL_MS) {
                    return byPkg.contentIntent;
                }
            }
        }
        return null;
    }

    static void handleOutgoingNotificationRemoved(
            Object listener,
            StatusBarNotification sbn,
            Object deviceService,
            Object fallbackListener
    ) {
        if (sbn == null || !FocusIslandSyncHelper.isEnabled()) return;
        String pkg = VoiceAssistReflectionUtil.safeStr(sbn.getPackageName());
        if (BridgeProtocol.VOICEASSIST_PACKAGE.equals(pkg)) return;
        String tag = sbn.getTag();
        if (tag != null && (tag.startsWith("nf:") || tag.startsWith("nf_summary:"))) return;

        final String notifKey = VoiceAssistReflectionUtil.safeStr(sbn.getKey()).trim();
        if (notifKey.isEmpty()) return;

        final SentFocusRecord record;
        synchronized (sSentFocusRecords) {
            record = sSentFocusRecords.remove(notifKey);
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
                }
                return;
            }
            sendFocusRemovePacket(service, record);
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
        int channel = 3;
        if (extraIdx + 1 < args.length && args[extraIdx + 1] instanceof Integer) {
            channel = (Integer) args[extraIdx + 1];
        }
        long now = System.currentTimeMillis();
        synchronized (sSentFocusRecords) {
            SentFocusRecord rec = sSentFocusRecords.get(notifKey);
            if (rec == null || (now - rec.updatedAtMs) > SENT_FOCUS_TTL_MS || rec.srcId != srcId) {
                rec = new SentFocusRecord(notifKey, pkg, srcTag, srcId, sourceDeviceId, sourceDeviceName, now);
                sSentFocusRecords.put(notifKey, rec);
            }
            rec.addTarget(targetDeviceId, channel);
            while (sSentFocusRecords.size() > MAX_SENT_FOCUS_RECORDS) {
                Iterator<String> it = sSentFocusRecords.keySet().iterator();
                if (!it.hasNext()) break;
                it.next();
                it.remove();
            }
        }
    }

    private static void sendFocusRemovePacket(Object deviceService, SentFocusRecord record) {
        try {
            Method sendMethod = VoiceAssistReflectionUtil.findPrimarySendMessageMethod(deviceService.getClass());
            if (sendMethod == null) return;
            ClassLoader cl = deviceService.getClass().getClassLoader();
            Class<?> contCls = cl.loadClass("kotlin.coroutines.Continuation");
            Class<?> emptyCtxCls = cl.loadClass("kotlin.coroutines.EmptyCoroutineContext");
            final Object emptyCtx = emptyCtxCls.getField("INSTANCE").get(null);
            Object noOpCont = Proxy.newProxyInstance(cl, new Class<?>[]{contCls}, (proxy, m, a) -> {
                if ("getContext".equals(m.getName())) return emptyCtx;
                return null;
            });

            String sourceDev = record.sourceDeviceId;
            if (sourceDev.isEmpty()) {
                sourceDev = VoiceAssistReflectionUtil.callString(deviceService, "getLocalDeviceId");
            }
            if (sourceDev.isEmpty()) return;

            for (SentTargetChannel target : record.targets) {
                String uuid = UUID.randomUUID().toString();
                String shortId = uuid.length() >= 8 ? uuid.substring(0, 8) : uuid;

                JSONObject notifObj = new JSONObject();
                notifObj.put("packageName", record.pkg);
                notifObj.put("notificationId", record.srcId);
                notifObj.put("notificationTag", record.srcTag);
                notifObj.put("notificationKey", record.notifKey);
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

                sendMethod.invoke(
                        deviceService,
                        "",
                        Collections.singletonList(target.deviceId),
                        root.toString(),
                        target.channel,
                        noOpCont
                );
            }
        } catch (Throwable ignored) {
        }
    }
}
