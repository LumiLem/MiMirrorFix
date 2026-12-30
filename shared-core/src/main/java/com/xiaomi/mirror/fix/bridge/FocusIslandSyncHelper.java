package com.xiaomi.mirror.fix.bridge;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import org.json.JSONObject;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 超级岛 / 焦点通知跨端同步状态管理与生命周期助手：
 * - 发送端（手机）：从 StatusBarNotification 提取焦点载荷并注入 notif.forward RPC；
 * - 接收端（平板/手机）：匹配缓存并还原 miui.focus.param 与 miui.focus.pics，或在仅含 RemoteViews 时降级通用超级岛卡片；
 * - 无状态编解码、协议清洗与图标压缩/还原逻辑委托给 {@link FocusIslandCodec}。
 */
public final class FocusIslandSyncHelper {

    private static final String TAG = "MiMirrorFix-Focus";
    private static final String EXTRA_FOCUS_PARAM = FocusIslandCodec.EXTRA_FOCUS_PARAM;
    private static final String EXTRA_FOCUS_PICS = FocusIslandCodec.EXTRA_FOCUS_PICS;
    private static final String EXTRA_FOCUS_RV = FocusIslandCodec.EXTRA_FOCUS_RV;
    private static final String EXTRA_FOCUS_CUSTOM = FocusIslandCodec.EXTRA_FOCUS_CUSTOM;
    private static final String EXTRA_FOCUS_TICKER = FocusIslandCodec.EXTRA_FOCUS_TICKER;
    private static final String KEY_RPC_FOCUS = FocusIslandCodec.KEY_RPC_FOCUS;
    private static final String KEY_FALLBACK_PIC = FocusIslandCodec.KEY_FALLBACK_PIC;
    private static final String KEY_EXTRA_FWD_FOCUS = FocusIslandCodec.KEY_EXTRA_FWD_FOCUS;

    private static final int MAX_CACHE_ENTRIES = 64;
    private static final long CACHE_TTL_MS = 120_000L;
    private static final int MAX_MMF_FOCUS_JSON_CHARS = FocusIslandCodec.MAX_MMF_FOCUS_JSON_CHARS;

    private static final Map<String, CachedFocusPayload> sOutgoingCache = new BoundedLruMap<>();
    private static final Map<String, Long> sOutgoingNonFocusKeys = new BoundedLruMap<>();
    private static final Map<String, CachedFocusPayload> sIncomingCache = new BoundedLruMap<>();

    private FocusIslandSyncHelper() {
    }

    public static boolean isEnabled() {
        return FeatureConfig.isEnabled(
                FeatureConfig.KEY_FORWARD_FOCUS_ISLAND,
                FeatureConfig.getDefaultValue(FeatureConfig.KEY_FORWARD_FOCUS_ISLAND)
        );
    }

    public static boolean isFocusNotification(StatusBarNotification sbn) {
        if (sbn == null || sbn.getNotification() == null || sbn.getNotification().extras == null) {
            return false;
        }
        Bundle extras = sbn.getNotification().extras;
        String rawParam = extras.getString(EXTRA_FOCUS_PARAM);
        if ((rawParam != null && !rawParam.trim().isEmpty())
                || extras.containsKey(EXTRA_FOCUS_RV)
                || extras.containsKey(EXTRA_FOCUS_CUSTOM)) {
            return true;
        }
        CharSequence ticker = extras.getCharSequence(EXTRA_FOCUS_TICKER);
        if (ticker != null && !ticker.toString().trim().isEmpty()) {
            return true;
        }
        Bundle picsBundle = extras.getBundle(EXTRA_FOCUS_PICS);
        return picsBundle != null && !picsBundle.isEmpty();
    }

    public static void captureOutgoingFocus(Context context, StatusBarNotification sbn) {
        if (!isEnabled() || sbn == null) return;
        Notification n = sbn.getNotification();
        if (n == null || n.extras == null) return;

        Bundle extras = n.extras;
        String pkg = FocusIslandCodec.safeStr(sbn.getPackageName());
        if (BridgeProtocol.VOICEASSIST_PACKAGE.equals(pkg)) {
            return;
        }
        String sbnTag = sbn.getTag();
        if (sbnTag != null && sbnTag.startsWith("nf:")) {
            return;
        }
        String notifKey = FocusIslandCodec.safeStr(sbn.getKey());
        String rawParam = extras.getString(EXTRA_FOCUS_PARAM);
        if (!isFocusNotification(sbn)) {
            if (!notifKey.isEmpty()) {
                synchronized (sOutgoingCache) {
                    sOutgoingCache.remove(notifKey);
                    sOutgoingNonFocusKeys.put(notifKey, System.currentTimeMillis());
                }
            }
            return;
        }
        String title = FocusIslandCodec.charSeqToString(extras.getCharSequence("android.title"));
        String content = FocusIslandCodec.charSeqToString(extras.getCharSequence("android.text"));

        Boolean origEnableFloat = FocusIslandCodec.extractOrigEnableFloat(rawParam);
        String cleanedParam = sanitizeFocusParamJson(rawParam, pkg);
        boolean fallbackIsland = cleanedParam == null;
        Map<String, String> picsBase64 = new LinkedHashMap<>();
        String fallbackSubText = "";
        int fallbackProgress = -1;
        int fallbackProgressMax = 0;

        if (!fallbackIsland) {
            Bundle picsBundle = extras.getBundle(EXTRA_FOCUS_PICS);
            if (picsBundle != null) {
                FocusIslandCodec.extractPicsBundle(context, pkg, cleanedParam, picsBundle, picsBase64);
            }
        } else {
            fallbackSubText = FocusIslandCodec.charSeqToString(extras.getCharSequence(Notification.EXTRA_SUB_TEXT)).trim();
            boolean indet = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false);
            if (!indet) {
                int p = extras.getInt(Notification.EXTRA_PROGRESS, -1);
                int pMax = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0);
                if (p >= 0 && pMax > 0) {
                    fallbackProgress = Math.min(p, pMax);
                    fallbackProgressMax = pMax;
                }
            }
        }

        if (!picsBase64.containsKey(KEY_FALLBACK_PIC)
                && (picsBase64.isEmpty()
                || (cleanedParam != null && cleanedParam.contains(KEY_FALLBACK_PIC)))) {
            Icon appIcon = FocusIslandCodec.extractAppIconFromNotification(context, pkg, extras, n);
            if (appIcon != null) {
                String b64 = FocusIslandCodec.encodeIconOrBitmapBase64(context, pkg, appIcon);
                if (b64 != null && !b64.isEmpty()) {
                    picsBase64.put(KEY_FALLBACK_PIC, b64);
                }
            }
        }

        CachedFocusPayload payload = new CachedFocusPayload(
                System.currentTimeMillis(),
                cleanedParam,
                fallbackIsland,
                pkg,
                title,
                content,
                picsBase64,
                fallbackSubText,
                fallbackProgress,
                fallbackProgressMax,
                origEnableFloat
        );

        synchronized (sOutgoingCache) {
            if (!notifKey.isEmpty()) {
                sOutgoingNonFocusKeys.remove(notifKey);
                sOutgoingCache.put(notifKey, payload);
            }
            if (!pkg.isEmpty()) {
                sOutgoingCache.put(FocusIslandCodec.buildTitleKey(pkg, title, content), payload);
                if (!title.isEmpty()) {
                    sOutgoingCache.put(FocusIslandCodec.buildTitleKey(pkg, title, ""), payload);
                }
            }
        }
        Log.i(TAG, "Captured outgoing focus pkg=" + pkg
                + " fallback=" + fallbackIsland
                + " paramLen=" + (cleanedParam != null ? cleanedParam.length() : 0)
                + " pics=" + picsBase64.size());
    }

    /**
     * 若发送出的 a2a deviceExtra 属于 notif.forward 且存在对应焦点通知缓存，则向 notification JSON 注入 mmfFocus 字段。
     * 返回修改后的 deviceExtra；未改动时返回 null。
     */
    public static String injectOutgoingFocusIfPresent(String deviceExtra) {
        if (deviceExtra == null || !deviceExtra.contains("\"notif.forward\"")) {
            return null;
        }
        if (!isEnabled()) {
            return null;
        }
        try {
            JSONObject root = new JSONObject(deviceExtra);
            JSONObject envelope = root.optJSONObject("envelope");
            if (envelope == null) return null;
            JSONObject params = envelope.optJSONObject("params");
            if (params == null || !"notif.forward".equals(params.optString("rpccallMethod"))) {
                return null;
            }
            JSONObject rpcParams = params.optJSONObject("rpccallParams");
            if (rpcParams == null) return null;
            JSONObject notifJson = rpcParams.optJSONObject("notification");
            if (notifJson == null) return null;

            // 短信验证码沿用超级小爱原生 VerifyCodeIslandBuilder，不做覆盖
            if (!notifJson.optString("verifyCode", "").isEmpty()) {
                return null;
            }

            String notifKey = notifJson.optString("notificationKey", "");
            String pkg = notifJson.optString("packageName", "");
            String title = notifJson.optString("title", "");
            String content = notifJson.optString("content", "");

            CachedFocusPayload payload = findOutgoingPayload(notifKey, pkg, title, content);
            if (payload == null) return null;

            JSONObject focusJson = payload.toJson();
            boolean picsTrimmed = false;
            boolean compactFallback = false;
            if (focusJson.toString().length() > MAX_MMF_FOCUS_JSON_CHARS && focusJson.has("pics")) {
                picsTrimmed = trimPicsToFit(focusJson, MAX_MMF_FOCUS_JSON_CHARS);
            }
            if (focusJson.toString().length() > MAX_MMF_FOCUS_JSON_CHARS) {
                focusJson = new JSONObject().put("fallback", true);
                compactFallback = true;
            }
            if (picsTrimmed && !compactFallback) {
                focusJson.put("mmfPicsTrimmed", true);
            }
            if (compactFallback) {
                focusJson.put("mmfCompactFallback", true);
            }
            notifJson.put(KEY_RPC_FOCUS, focusJson);
            String outStr = root.toString();
            Log.i(TAG, "Attached mmfFocus to notif.forward pkg=" + pkg
                    + " fallback=" + (payload.fallbackIsland || compactFallback)
                    + " picsTrimmed=" + picsTrimmed
                    + " totalLen=" + outStr.length());
            return outStr;
        } catch (Throwable t) {
            Log.w(TAG, "injectOutgoingFocusIfPresent failed: " + t.getMessage());
            return null;
        }
    }

    public static void captureIncomingFocus(Object rpcCall) {
        captureIncomingFocus("", rpcCall);
    }

    public static void captureIncomingFocus(String fromDeviceId, Object rpcCall) {
        if (!isEnabled() || rpcCall == null) return;
        try {
            Object methodObj = rpcCall.getClass().getMethod("getRpccallMethod").invoke(rpcCall);
            if (!"notif.forward".equals(methodObj)) return;
            Object paramsObj = rpcCall.getClass().getMethod("getRpccallParams").invoke(rpcCall);
            if (!(paramsObj instanceof JSONObject)) return;

            JSONObject rpcParams = (JSONObject) paramsObj;
            JSONObject notifJson = rpcParams.optJSONObject("notification");
            if (notifJson == null) return;

            String pkg = FocusIslandCodec.safeStr(notifJson.optString("packageName", "")).trim();
            String sourceDeviceId = FocusIslandCodec.safeStr(
                    rpcParams.optString("sourceDeviceId", FocusIslandCodec.safeStr(fromDeviceId))).trim();
            String sourceDeviceName = FocusIslandCodec.safeStr(rpcParams.optString("sourceDeviceName", "")).trim();
            String srcNotifTag = FocusIslandCodec.safeStr(notifJson.optString("notificationTag", ""));
            String slotKey = "";
            if (notifJson.has("notificationId") && !sourceDeviceId.isEmpty() && !pkg.isEmpty()) {
                String expectedTag = computeVoiceAssistForwardTag(sourceDeviceId, pkg, srcNotifTag);
                if (!expectedTag.isEmpty()) {
                    slotKey = buildIncomingSlotKey(
                            expectedTag,
                            computeVoiceAssistForwardId(expectedTag, notifJson.optInt("notificationId"))
                    );
                }
            }

            JSONObject focusJson = notifJson.optJSONObject(KEY_RPC_FOCUS);
            if (!notifJson.optString("verifyCode", "").isEmpty() || focusJson == null) {
                if (!slotKey.isEmpty()) {
                    synchronized (sIncomingCache) {
                        sIncomingCache.remove(slotKey);
                    }
                }
                return;
            }

            String title = FocusIslandCodec.safeStr(notifJson.optString("title", ""));
            String content = FocusIslandCodec.safeStr(notifJson.optString("content", ""));
            CachedFocusPayload payload = CachedFocusPayload.fromJson(focusJson, pkg, title, content);
            if (payload == null) return;

            synchronized (sIncomingCache) {
                if (!slotKey.isEmpty()) {
                    sIncomingCache.put(slotKey, payload);
                }
                if (!pkg.isEmpty()) {
                    sIncomingCache.put(FocusIslandCodec.buildTitleKey(pkg, title, content), payload);
                    if (!sourceDeviceName.isEmpty()) {
                        sIncomingCache.put(
                                FocusIslandCodec.buildTitleKey(pkg, title + " | " + sourceDeviceName, content),
                                payload
                        );
                    }
                }
            }
            Log.i(TAG, "Captured incoming mmfFocus pkg=" + pkg
                    + " hasSlot=" + !slotKey.isEmpty()
                    + " fallback=" + payload.fallbackIsland
                    + " pics=" + payload.picsBase64.size());
        } catch (Throwable t) {
            Log.w(TAG, "captureIncomingFocus failed: " + t.getMessage());
        }
    }

    public static String applyIncomingFocusIfMatched(Context context, String tag, Notification notification) {
        return applyIncomingFocusIfMatched(context, null, tag, null, notification);
    }

    public static String applyIncomingFocusIfMatched(
            Context context,
            NotificationManager nm,
            String tag,
            Integer notifId,
            Notification notification
    ) {
        if (!isEnabled() || notification == null || notification.extras == null) return null;
        Bundle extras = notification.extras;
        boolean isNfTag = tag != null && tag.startsWith("nf:");
        boolean hasHyperPkg = !FocusIslandCodec.safeStr(extras.getString("hyperOs.packageName", "")).isEmpty();
        if (!isNfTag && !(tag == null && hasHyperPkg)) return null;
        // 已有焦点参数（如短信验证码）保持原样
        if (extras.containsKey(EXTRA_FOCUS_PARAM)) return "native_island";

        String pkg = FocusIslandCodec.safeStr(extras.getString("hyperOs.packageName", "")).trim();
        String title = FocusIslandCodec.charSeqToString(extras.getCharSequence("android.title"));
        String text = FocusIslandCodec.charSeqToString(extras.getCharSequence("android.text"));

        CachedFocusPayload payload = findIncomingPayload(tag, notifId, pkg, title, text);
        if (payload == null) return null;

        try {
            Icon resolvedAppIcon = FocusIslandCodec.extractAppIconFromNotification(context, pkg, extras, notification);
            if (resolvedAppIcon != null) {
                FocusIslandCodec.fixVoiceAssistAppIconExtra(extras, resolvedAppIcon);
            }

            if (!payload.fallbackIsland && payload.paramJson != null && !payload.paramJson.isEmpty()) {
                extras.putString(EXTRA_FOCUS_PARAM, payload.paramJson);
                extras.putBoolean(KEY_EXTRA_FWD_FOCUS, true);
                Bundle picsBundle = FocusIslandCodec.decodePicsBundle(payload.picsBase64);
                if (resolvedAppIcon != null) {
                    FocusIslandCodec.populateFallbackPicKeys(payload.paramJson, resolvedAppIcon, picsBundle);
                }
                if (!picsBundle.isEmpty()) {
                    extras.putBundle(EXTRA_FOCUS_PICS, picsBundle);
                }
                int dedupCount = deduplicateActiveForwardedIslands(context, nm, tag, notifId, notification);
                if (dedupCount > 0) {
                    extras.putInt("mmf.dedupCancelled", dedupCount);
                }
                Log.i(TAG, "Applied synced focus param to forwarded notification pkg=" + pkg
                        + " pics=" + picsBundle.size() + " dedup=" + dedupCount);
                return "synced_island";
            }

            // RemoteViews-only 等无法直传样式时，使用通用超级岛模板并保留源应用图标
            String effectiveTitle = !title.isEmpty() ? title : payload.title;
            String effectiveText = !text.isEmpty() ? text : payload.content;
            if (effectiveTitle.isEmpty() && effectiveText.isEmpty()) return null;

            String fallbackParam = FocusIslandCodec.buildGenericIslandParamJson(
                    effectiveTitle,
                    effectiveText,
                    payload.fallbackSubText,
                    payload.fallbackProgress,
                    payload.fallbackProgressMax
            );
            extras.putString(EXTRA_FOCUS_PARAM, fallbackParam);
            extras.putBoolean(KEY_EXTRA_FWD_FOCUS, true);
            if (resolvedAppIcon != null) {
                Bundle picsBundle = new Bundle();
                picsBundle.putParcelable(KEY_FALLBACK_PIC, resolvedAppIcon);
                extras.putBundle(EXTRA_FOCUS_PICS, picsBundle);
            }
            int dedupCount = deduplicateActiveForwardedIslands(context, nm, tag, notifId, notification);
            if (dedupCount > 0) {
                extras.putInt("mmf.dedupCancelled", dedupCount);
            }
            Log.i(TAG, "Applied generic fallback super island pkg=" + pkg + " dedup=" + dedupCount);
            return "fallback_island";
        } catch (Throwable t) {
            Log.w(TAG, "applyIncomingFocusIfMatched failed: " + t.getMessage());
            return null;
        }
    }

    private static CachedFocusPayload findOutgoingPayload(String notifKey, String pkg, String title, String content) {
        long now = System.currentTimeMillis();
        synchronized (sOutgoingCache) {
            if (notifKey != null && !notifKey.isEmpty()) {
                Long nonFocusAt = sOutgoingNonFocusKeys.get(notifKey);
                if (nonFocusAt != null) {
                    if (now - nonFocusAt <= CACHE_TTL_MS) {
                        return null;
                    }
                    sOutgoingNonFocusKeys.remove(notifKey);
                }
            }
            CachedFocusPayload p = validOrRemove(sOutgoingCache, notifKey, now);
            if (p != null) return p;
            p = validOrRemove(sOutgoingCache, FocusIslandCodec.buildTitleKey(pkg, title, content), now);
            if (p != null) return p;
            return validOrRemove(sOutgoingCache, FocusIslandCodec.buildTitleKey(pkg, title, ""), now);
        }
    }

    private static CachedFocusPayload findIncomingPayload(
            String tag,
            Integer notifId,
            String pkg,
            String title,
            String text
    ) {
        long now = System.currentTimeMillis();
        synchronized (sIncomingCache) {
            // 首选按小爱接收端精确生成的 (tag, id) 槽位匹配，彻底避免普通通知误贴上一条超级岛参数。
            if (tag != null && !tag.isEmpty() && notifId != null) {
                CachedFocusPayload p = validOrRemove(sIncomingCache, buildIncomingSlotKey(tag, notifId), now);
                if (p != null) return p;
            }
            String fullKey = FocusIslandCodec.buildTitleKey(pkg, title, text);
            CachedFocusPayload p = validOrRemove(sIncomingCache, fullKey, now);
            if (p != null) {
                sIncomingCache.remove(fullKey);
                return p;
            }
            // 仅当 notificationId 缺失时按「去掉 " | 设备名" 后缀的原始标题 + 正文」兜底，绝不按包名宽泛兜底。
            int sepIdx = title != null ? title.lastIndexOf(" | ") : -1;
            if (sepIdx >= 0) {
                String rawTitle = title.substring(0, sepIdx);
                String strippedKey = FocusIslandCodec.buildTitleKey(pkg, rawTitle, text);
                p = validOrRemove(sIncomingCache, strippedKey, now);
                if (p != null) {
                    sIncomingCache.remove(strippedKey);
                    return p;
                }
            }
            return null;
        }
    }

    /**
     * 取消同一源应用已挂载的旧转发超级岛，避免状态更新换用新 notificationId 后平板端多岛并存：
     * - 双方都有 orderId 且不一致（例如同应用同时进行的两笔不同订单）时保留；
     * - 同 orderId 或任一方无 orderId 时视为同一状态流更新，取消旧通知。
     */
    private static int deduplicateActiveForwardedIslands(
            Context context,
            NotificationManager nm,
            String newTag,
            Integer newIdObj,
            Notification newNotif
    ) {
        if (newNotif == null || newNotif.extras == null) return 0;
        NotificationManager manager = nm != null ? nm : resolveNotificationManager(context);
        if (manager == null) return 0;

        String newSrcPkg = FocusIslandCodec.safeStr(newNotif.extras.getString("hyperOs.packageName", "")).trim();
        if (newSrcPkg.isEmpty()) return 0;
        String newOrderId = extractFocusOrderId(newNotif.extras.getString(EXTRA_FOCUS_PARAM));

        int cancelled = 0;
        try {
            StatusBarNotification[] active = manager.getActiveNotifications();
            if (active == null || active.length == 0) return 0;
            for (StatusBarNotification oldSbn : active) {
                if (oldSbn == null) continue;
                Notification oldNotif = oldSbn.getNotification();
                if (oldNotif == null || oldNotif.extras == null) continue;
                if ((oldNotif.flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;

                String oldTag = oldSbn.getTag();
                if (oldTag != null && oldTag.startsWith("nf_summary:")) continue;
                int oldId = oldSbn.getId();
                if (newIdObj != null && oldId == newIdObj && Objects.equals(oldTag, newTag)) continue;

                Bundle oldExtras = oldNotif.extras;
                if (!oldExtras.getBoolean(KEY_EXTRA_FWD_FOCUS, false)
                        || !oldExtras.containsKey(EXTRA_FOCUS_PARAM)) {
                    continue;
                }
                String oldSrcPkg = FocusIslandCodec.safeStr(oldExtras.getString("hyperOs.packageName", "")).trim();
                if (!newSrcPkg.equals(oldSrcPkg)) continue;

                String oldOrderId = extractFocusOrderId(oldExtras.getString(EXTRA_FOCUS_PARAM));
                if (!newOrderId.isEmpty() && !oldOrderId.isEmpty() && !newOrderId.equals(oldOrderId)) {
                    continue;
                }

                manager.cancel(oldTag, oldId);
                cancelled++;
                Log.i(TAG, "Cancelled superseded forwarded focus island pkg=" + newSrcPkg
                        + " oldId=" + oldId + " orderId=" + newOrderId);
            }
        } catch (Throwable t) {
            Log.w(TAG, "deduplicateActiveForwardedIslands failed: " + t.getMessage());
        }
        return cancelled;
    }

    static String extractFocusOrderId(String paramJson) {
        return FocusIslandCodec.extractFocusOrderId(paramJson);
    }

    static String summarizeFocusStyle(
            String paramJson,
            int picsCount,
            boolean isFallback,
            boolean picsTrimmed,
            boolean compactFallback
    ) {
        return FocusIslandCodec.summarizeFocusStyle(
                paramJson, picsCount, isFallback, picsTrimmed, compactFallback
        );
    }

    /**
     * 接收端收到手机侧转发通知的撤回同步指令后，按精确 (tag, id) 槽位撤销通知/超级岛并清理缓存。
     */
    public static void cancelIncomingFocusBySlot(
            Context context,
            String sourceDeviceId,
            String pkg,
            String srcTag,
            int srcNotifId
    ) {
        cancelIncomingFocusBySlot(context, sourceDeviceId, pkg, srcTag, srcNotifId, "");
    }

    public static String cancelIncomingFocusBySlot(
            Context context,
            String sourceDeviceId,
            String pkg,
            String srcTag,
            int srcNotifId,
            String orderId
    ) {
        String cleanDev = FocusIslandCodec.safeStr(sourceDeviceId).trim();
        String cleanPkg = FocusIslandCodec.safeStr(pkg).trim();
        String cleanOrderId = FocusIslandCodec.safeStr(orderId).trim();
        if (cleanDev.isEmpty() || cleanPkg.isEmpty()) return "invalid";

        String expectedTag = computeVoiceAssistForwardTag(
                cleanDev,
                cleanPkg,
                FocusIslandCodec.safeStr(srcTag)
        );
        if (expectedTag.isEmpty()) return "invalid";
        int expectedId = computeVoiceAssistForwardId(expectedTag, srcNotifId);
        String slotKey = buildIncomingSlotKey(expectedTag, expectedId);

        synchronized (sIncomingCache) {
            sIncomingCache.remove(slotKey);
        }

        NotificationManager manager = resolveNotificationManager(context);
        if (manager == null) return "no_nm";
        try {
            StatusBarNotification[] active = manager.getActiveNotifications();
            if (active != null) {
                for (StatusBarNotification sbn : active) {
                    if (sbn != null && expectedId == sbn.getId() && Objects.equals(expectedTag, sbn.getTag())) {
                        Notification n = sbn.getNotification();
                        String groupKey = n != null ? n.getGroup() : null;
                        cancelNotificationAndCleanupSummary(manager, active, expectedTag, expectedId, groupKey);
                        Log.i(TAG, "Cancelled removed remote focus slot pkg=" + cleanPkg + " id=" + expectedId);
                        return "exact";
                    }
                }
            }

            // 即使未在活跃列表找到，也先按精确 (tag, id) 发出一次取消，随后按 orderId / 唯一包名活跃岛兜底。
            manager.cancel(expectedTag, expectedId);
            if (active != null) {
                StatusBarNotification singlePkgCandidate = null;
                int pkgCandidateCount = 0;
                for (StatusBarNotification sbn : active) {
                    if (sbn == null) continue;
                    Notification n = sbn.getNotification();
                    if (n == null || n.extras == null) continue;
                    if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;
                    String sTag = sbn.getTag();
                    if (sTag != null && sTag.startsWith("nf_summary:")) continue;
                    if (!n.extras.getBoolean(KEY_EXTRA_FWD_FOCUS, false)
                            || !n.extras.containsKey(EXTRA_FOCUS_PARAM)) {
                        continue;
                    }
                    String activePkg = FocusIslandCodec.safeStr(n.extras.getString("hyperOs.packageName", "")).trim();
                    if (!cleanPkg.equals(activePkg)) continue;

                    if (!cleanOrderId.isEmpty()) {
                        String activeOrderId = extractFocusOrderId(n.extras.getString(EXTRA_FOCUS_PARAM));
                        if (cleanOrderId.equals(activeOrderId)) {
                            cancelNotificationAndCleanupSummary(manager, active, sTag, sbn.getId(), n.getGroup());
                            Log.i(TAG, "Cancelled removed remote focus by orderId pkg=" + cleanPkg
                                    + " orderId=" + cleanOrderId);
                            return "orderId";
                        }
                    }
                    singlePkgCandidate = sbn;
                    pkgCandidateCount++;
                }
                if (cleanOrderId.isEmpty() && pkgCandidateCount == 1 && singlePkgCandidate != null) {
                    Notification cn = singlePkgCandidate.getNotification();
                    cancelNotificationAndCleanupSummary(
                            manager,
                            active,
                            singlePkgCandidate.getTag(),
                            singlePkgCandidate.getId(),
                            cn != null ? cn.getGroup() : null
                    );
                    Log.i(TAG, "Cancelled removed remote focus by unique pkg pkg=" + cleanPkg);
                    return "single_pkg";
                }
            }
            return "miss";
        } catch (Throwable t) {
            Log.w(TAG, "cancelIncomingFocusBySlot failed: " + t.getMessage());
            return "err";
        }
    }

    private static void cancelNotificationAndCleanupSummary(
            NotificationManager manager,
            StatusBarNotification[] active,
            String targetTag,
            int targetId,
            String targetGroupKey
    ) {
        manager.cancel(targetTag, targetId);
        if (targetGroupKey == null || targetGroupKey.isEmpty() || active == null) {
            return;
        }
        int remainingChildren = 0;
        String summaryTag = null;
        int summaryId = 0;
        for (StatusBarNotification sbn : active) {
            if (sbn == null) continue;
            if (sbn.getId() == targetId && Objects.equals(targetTag, sbn.getTag())) continue;
            Notification n = sbn.getNotification();
            if (n == null || !targetGroupKey.equals(n.getGroup())) continue;
            String sTag = sbn.getTag();
            if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0
                    || (sTag != null && sTag.startsWith("nf_summary:"))) {
                summaryTag = sTag;
                summaryId = sbn.getId();
            } else {
                remainingChildren++;
            }
        }
        if (remainingChildren == 0 && summaryTag != null) {
            manager.cancel(summaryTag, summaryId);
        }
    }

    private static NotificationManager resolveNotificationManager(Context context) {
        if (context == null) return null;
        try {
            Object svc = context.getSystemService(Context.NOTIFICATION_SERVICE);
            return svc instanceof NotificationManager ? (NotificationManager) svc : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 与超级小爱接收端 NotifForwardRpcHandler.h() 完全一致的 tag 计算公式。 */
    public static String computeVoiceAssistForwardTag(String sourceDeviceId, String pkg, String srcTag) {
        return FocusIslandCodec.computeVoiceAssistForwardTag(sourceDeviceId, pkg, srcTag);
    }

    /** 与超级小爱接收端 NotifForwardRpcHandler.g() 完全一致的 id 计算公式。 */
    public static int computeVoiceAssistForwardId(String forwardTag, int srcNotifId) {
        return FocusIslandCodec.computeVoiceAssistForwardId(forwardTag, srcNotifId);
    }

    private static String buildIncomingSlotKey(String forwardTag, int forwardId) {
        return "slot:" + FocusIslandCodec.safeStr(forwardTag) + "|" + forwardId;
    }

    private static CachedFocusPayload validOrRemove(Map<String, CachedFocusPayload> map, String key, long now) {
        if (key == null || key.isEmpty()) return null;
        CachedFocusPayload p = map.get(key);
        if (p == null) return null;
        if (now - p.createdAtMs > CACHE_TTL_MS) {
            map.remove(key);
            return null;
        }
        return p;
    }

    static String sanitizeFocusParamJson(String rawParam, String sourcePkg) {
        return FocusIslandCodec.sanitizeFocusParamJson(rawParam, sourcePkg);
    }

    static Boolean extractOrigEnableFloat(String rawParam) {
        return FocusIslandCodec.extractOrigEnableFloat(rawParam);
    }

    static boolean trimPicsToFit(JSONObject focusJson, int maxJsonChars) {
        return FocusIslandCodec.trimPicsToFit(focusJson, maxJsonChars);
    }

    public static boolean isForwardedFocusSbn(StatusBarNotification sbn) {
        if (sbn == null || !BridgeProtocol.VOICEASSIST_PACKAGE.equals(sbn.getPackageName())) {
            return false;
        }
        Notification n = sbn.getNotification();
        if (n == null || n.extras == null) return false;
        String tag = sbn.getTag();
        return (tag != null && tag.startsWith("nf:")) || n.extras.getBoolean(KEY_EXTRA_FWD_FOCUS, false);
    }

    public static Icon resolveForwardedAppIcon(Context context, StatusBarNotification sbn) {
        if (sbn == null) return null;
        Notification n = sbn.getNotification();
        if (n == null || n.extras == null) return null;
        Bundle extras = n.extras;
        Bundle picsBundle = extras.getBundle(EXTRA_FOCUS_PICS);
        if (picsBundle != null) {
            @SuppressWarnings("deprecation")
            Object fallbackPic = picsBundle.get(KEY_FALLBACK_PIC);
            if (fallbackPic instanceof Icon && !FocusIslandCodec.isVoiceAssistResourceIcon((Icon) fallbackPic)) {
                return (Icon) fallbackPic;
            }
            if (fallbackPic instanceof Bitmap && !((Bitmap) fallbackPic).isRecycled()) {
                return Icon.createWithBitmap((Bitmap) fallbackPic);
            }
        }
        String pkg = FocusIslandCodec.safeStr(extras.getString("hyperOs.packageName", ""));
        return FocusIslandCodec.extractAppIconFromNotification(context, pkg, extras, n);
    }

    private static final class CachedFocusPayload {
        final long createdAtMs;
        final String paramJson;
        final boolean fallbackIsland;
        final String pkg;
        final String title;
        final String content;
        final Map<String, String> picsBase64;
        final String fallbackSubText;
        final int fallbackProgress;
        final int fallbackProgressMax;
        final Boolean origEnableFloat;

        CachedFocusPayload(
                long createdAtMs,
                String paramJson,
                boolean fallbackIsland,
                String pkg,
                String title,
                String content,
                Map<String, String> picsBase64,
                String fallbackSubText,
                int fallbackProgress,
                int fallbackProgressMax,
                Boolean origEnableFloat
        ) {
            this.createdAtMs = createdAtMs;
            this.paramJson = paramJson;
            this.fallbackIsland = fallbackIsland;
            this.pkg = pkg;
            this.title = title;
            this.content = content;
            this.picsBase64 = picsBase64;
            this.fallbackSubText = fallbackSubText != null ? fallbackSubText : "";
            this.fallbackProgress = fallbackProgress;
            this.fallbackProgressMax = fallbackProgressMax;
            this.origEnableFloat = origEnableFloat;
        }

        JSONObject toJson() throws Exception {
            JSONObject obj = new JSONObject();
            obj.put("fallback", fallbackIsland);
            if (origEnableFloat != null) {
                obj.put("origEnableFloat", origEnableFloat.booleanValue());
            }
            if (paramJson != null) {
                obj.put("param", paramJson);
            }
            if (!fallbackSubText.isEmpty()) {
                obj.put("subText", fallbackSubText);
            }
            if (fallbackProgressMax > 0 && fallbackProgress >= 0) {
                obj.put("progress", fallbackProgress);
                obj.put("progressMax", fallbackProgressMax);
            }
            if (!picsBase64.isEmpty()) {
                JSONObject picsObj = new JSONObject();
                for (Map.Entry<String, String> e : picsBase64.entrySet()) {
                    picsObj.put(e.getKey(), e.getValue());
                }
                obj.put("pics", picsObj);
            }
            return obj;
        }

        static CachedFocusPayload fromJson(JSONObject obj, String pkg, String title, String content) {
            if (obj == null) return null;
            boolean fallback = obj.optBoolean("fallback", false);
            String param = obj.optString("param", null);
            if (param != null && param.isEmpty()) param = null;
            if (!fallback && param == null) return null;

            Map<String, String> pics = new LinkedHashMap<>();
            JSONObject picsObj = obj.optJSONObject("pics");
            if (picsObj != null) {
                Iterator<String> keys = picsObj.keys();
                while (keys.hasNext()) {
                    String k = keys.next();
                    String v = picsObj.optString(k, "");
                    if (!v.isEmpty()) pics.put(k, v);
                }
            }
            Boolean origEnableFloat = obj.has("origEnableFloat")
                    ? obj.optBoolean("origEnableFloat")
                    : null;
            return new CachedFocusPayload(
                    System.currentTimeMillis(),
                    param,
                    fallback,
                    pkg,
                    title,
                    content,
                    pics,
                    obj.optString("subText", ""),
                    obj.optInt("progress", -1),
                    obj.optInt("progressMax", 0),
                    origEnableFloat
            );
        }
    }

    private static final class BoundedLruMap<K, V> extends LinkedHashMap<K, V> {
        BoundedLruMap() {
            super(32, 0.75f, true);
        }

        @Override
        protected boolean removeEldestEntry(Entry<K, V> eldest) {
            return size() > MAX_CACHE_ENTRIES;
        }
    }
}
