package com.xiaomi.mirror.fix.bridge;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Bundle;
import android.service.notification.StatusBarNotification;
import android.util.Base64;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * 超级岛 / 焦点通知跨端同步编解码与缓存助手：
 * - 发送端（手机）：从 StatusBarNotification 提取 miui.focus.param 与 miui.focus.pics 并注入 notif.forward RPC；
 * - 接收端（平板/手机）：从收到的新增载荷还原 miui.focus.param 与 miui.focus.pics，或在仅含 RemoteViews 时降级通用超级岛卡片。
 */
public final class FocusIslandSyncHelper {

    private static final String TAG = "MiMirrorFix-Focus";
    private static final String EXTRA_FOCUS_PARAM = "miui.focus.param";
    private static final String EXTRA_FOCUS_PICS = "miui.focus.pics";
    private static final String EXTRA_FOCUS_RV = "miui.focus.rv";
    private static final String EXTRA_FOCUS_CUSTOM = "miui.focus.param.custom";
    private static final String KEY_RPC_FOCUS = "mmfFocus";
    private static final String KEY_FALLBACK_PIC = "miui.focus.pic_app_ic";
    private static final String KEY_JSON_AUTO_PROFILE = "mmfAutoProfile";
    private static final String KEY_EXTRA_FWD_FOCUS = "mmf.fwdFocus";

    private static final int MAX_CACHE_ENTRIES = 64;
    private static final long CACHE_TTL_MS = 120_000L;
    private static final int MAX_ICON_PX = 72;
    private static final int FALLBACK_ICON_PX = 48;
    private static final int COMPACT_ICON_PX = 36;
    private static final int WEBP_ENCODE_QUALITY = 80;
    private static final int MAX_TOTAL_PICS_B64_CHARS = 18_000;
    private static final int MAX_MMF_FOCUS_JSON_CHARS = 24_000;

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
        return (rawParam != null && !rawParam.trim().isEmpty())
                || extras.containsKey(EXTRA_FOCUS_RV)
                || extras.containsKey(EXTRA_FOCUS_CUSTOM);
    }

    public static void captureOutgoingFocus(Context context, StatusBarNotification sbn) {
        if (!isEnabled() || sbn == null) return;
        Notification n = sbn.getNotification();
        if (n == null || n.extras == null) return;

        Bundle extras = n.extras;
        String pkg = safeStr(sbn.getPackageName());
        if (BridgeProtocol.VOICEASSIST_PACKAGE.equals(pkg)) {
            return;
        }
        String sbnTag = sbn.getTag();
        if (sbnTag != null && sbnTag.startsWith("nf:")) {
            return;
        }
        String notifKey = safeStr(sbn.getKey());
        String rawParam = extras.getString(EXTRA_FOCUS_PARAM);
        boolean hasRv = extras.containsKey(EXTRA_FOCUS_RV) || extras.containsKey(EXTRA_FOCUS_CUSTOM);
        if ((rawParam == null || rawParam.trim().isEmpty()) && !hasRv) {
            if (!notifKey.isEmpty()) {
                synchronized (sOutgoingCache) {
                    sOutgoingCache.remove(notifKey);
                    sOutgoingNonFocusKeys.put(notifKey, System.currentTimeMillis());
                }
            }
            return;
        }
        String title = charSeqToString(extras.getCharSequence("android.title"));
        String content = charSeqToString(extras.getCharSequence("android.text"));

        String cleanedParam = sanitizeFocusParamJson(rawParam, pkg);
        boolean fallbackIsland = cleanedParam == null;
        Map<String, String> picsBase64 = new LinkedHashMap<>();
        String fallbackSubText = "";
        int fallbackProgress = -1;
        int fallbackProgressMax = 0;

        if (!fallbackIsland) {
            Bundle picsBundle = extras.getBundle(EXTRA_FOCUS_PICS);
            if (picsBundle != null) {
                extractPicsBundle(context, pkg, cleanedParam, picsBundle, picsBase64);
            }
        } else {
            fallbackSubText = charSeqToString(extras.getCharSequence(Notification.EXTRA_SUB_TEXT)).trim();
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
                fallbackProgressMax
        );

        synchronized (sOutgoingCache) {
            if (!notifKey.isEmpty()) {
                sOutgoingNonFocusKeys.remove(notifKey);
                sOutgoingCache.put(notifKey, payload);
            }
            if (!pkg.isEmpty()) {
                sOutgoingCache.put(buildTitleKey(pkg, title, content), payload);
                if (!title.isEmpty()) {
                    sOutgoingCache.put(buildTitleKey(pkg, title, ""), payload);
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

            String pkg = safeStr(notifJson.optString("packageName", "")).trim();
            String sourceDeviceId = safeStr(rpcParams.optString("sourceDeviceId", safeStr(fromDeviceId))).trim();
            String sourceDeviceName = safeStr(rpcParams.optString("sourceDeviceName", "")).trim();
            String srcNotifTag = safeStr(notifJson.optString("notificationTag", ""));
            String slotKey = "";
            if (notifJson.has("notificationId") && !sourceDeviceId.isEmpty() && !pkg.isEmpty()) {
                String expectedTag = computeVoiceAssistForwardTag(sourceDeviceId, pkg, srcNotifTag);
                if (!expectedTag.isEmpty()) {
                    slotKey = buildIncomingSlotKey(expectedTag, computeVoiceAssistForwardId(expectedTag, notifJson.optInt("notificationId")));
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

            String title = safeStr(notifJson.optString("title", ""));
            String content = safeStr(notifJson.optString("content", ""));
            CachedFocusPayload payload = CachedFocusPayload.fromJson(focusJson, pkg, title, content);
            if (payload == null) return;

            synchronized (sIncomingCache) {
                if (!slotKey.isEmpty()) {
                    sIncomingCache.put(slotKey, payload);
                }
                if (!pkg.isEmpty()) {
                    sIncomingCache.put(buildTitleKey(pkg, title, content), payload);
                    if (!sourceDeviceName.isEmpty()) {
                        sIncomingCache.put(buildTitleKey(pkg, title + " | " + sourceDeviceName, content), payload);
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
        boolean hasHyperPkg = !safeStr(extras.getString("hyperOs.packageName", "")).isEmpty();
        if (!isNfTag && !(tag == null && hasHyperPkg)) return null;
        // 已有焦点参数（如短信验证码）保持原样
        if (extras.containsKey(EXTRA_FOCUS_PARAM)) return "native_island";

        String pkg = safeStr(extras.getString("hyperOs.packageName", "")).trim();
        String title = charSeqToString(extras.getCharSequence("android.title"));
        String text = charSeqToString(extras.getCharSequence("android.text"));

        CachedFocusPayload payload = findIncomingPayload(tag, notifId, pkg, title, text);
        if (payload == null) return null;

        try {
            Icon resolvedAppIcon = extractAppIconFromNotification(context, pkg, extras, notification);
            if (resolvedAppIcon != null) {
                fixVoiceAssistAppIconExtra(extras, resolvedAppIcon);
            }

            if (!payload.fallbackIsland && payload.paramJson != null && !payload.paramJson.isEmpty()) {
                extras.putString(EXTRA_FOCUS_PARAM, payload.paramJson);
                extras.putBoolean(KEY_EXTRA_FWD_FOCUS, true);
                Bundle picsBundle = decodePicsBundle(payload.picsBase64);
                if (resolvedAppIcon != null) {
                    populateFallbackPicKeys(payload.paramJson, resolvedAppIcon, picsBundle);
                }
                if (!picsBundle.isEmpty()) {
                    extras.putBundle(EXTRA_FOCUS_PICS, picsBundle);
                }
                deduplicateActiveForwardedIslands(context, nm, tag, notifId, notification);
                Log.i(TAG, "Applied synced focus param to forwarded notification pkg=" + pkg
                        + " pics=" + picsBundle.size());
                return "synced_island";
            }

            // RemoteViews-only 等无法直传样式时，使用通用超级岛模板并保留源应用图标
            String effectiveTitle = !title.isEmpty() ? title : payload.title;
            String effectiveText = !text.isEmpty() ? text : payload.content;
            if (effectiveTitle.isEmpty() && effectiveText.isEmpty()) return null;

            String fallbackParam = buildGenericIslandParamJson(effectiveTitle, effectiveText, payload);
            extras.putString(EXTRA_FOCUS_PARAM, fallbackParam);
            extras.putBoolean(KEY_EXTRA_FWD_FOCUS, true);
            if (resolvedAppIcon != null) {
                Bundle picsBundle = new Bundle();
                picsBundle.putParcelable(KEY_FALLBACK_PIC, resolvedAppIcon);
                extras.putBundle(EXTRA_FOCUS_PICS, picsBundle);
            }
            deduplicateActiveForwardedIslands(context, nm, tag, notifId, notification);
            Log.i(TAG, "Applied generic fallback super island pkg=" + pkg);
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
            p = validOrRemove(sOutgoingCache, buildTitleKey(pkg, title, content), now);
            if (p != null) return p;
            return validOrRemove(sOutgoingCache, buildTitleKey(pkg, title, ""), now);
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
            String fullKey = buildTitleKey(pkg, title, text);
            CachedFocusPayload p = validOrRemove(sIncomingCache, fullKey, now);
            if (p != null) {
                sIncomingCache.remove(fullKey);
                return p;
            }
            // 仅当 notificationId 缺失时按「去掉 " | 设备名" 后缀的原始标题 + 正文」兜底，绝不按包名宽泛兜底。
            int sepIdx = title != null ? title.lastIndexOf(" | ") : -1;
            if (sepIdx >= 0) {
                String rawTitle = title.substring(0, sepIdx);
                String strippedKey = buildTitleKey(pkg, rawTitle, text);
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
    private static void deduplicateActiveForwardedIslands(
            Context context,
            NotificationManager nm,
            String newTag,
            Integer newIdObj,
            Notification newNotif
    ) {
        if (newNotif == null || newNotif.extras == null) return;
        NotificationManager manager = nm;
        if (manager == null && context != null) {
            try {
                Object svc = context.getSystemService(Context.NOTIFICATION_SERVICE);
                if (svc instanceof NotificationManager) {
                    manager = (NotificationManager) svc;
                }
            } catch (Throwable ignored) {
            }
        }
        if (manager == null) return;

        String newSrcPkg = safeStr(newNotif.extras.getString("hyperOs.packageName", "")).trim();
        if (newSrcPkg.isEmpty()) return;
        String newOrderId = extractFocusOrderId(newNotif.extras.getString(EXTRA_FOCUS_PARAM));

        try {
            StatusBarNotification[] active = manager.getActiveNotifications();
            if (active == null || active.length == 0) return;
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
                String oldSrcPkg = safeStr(oldExtras.getString("hyperOs.packageName", "")).trim();
                if (!newSrcPkg.equals(oldSrcPkg)) continue;

                String oldOrderId = extractFocusOrderId(oldExtras.getString(EXTRA_FOCUS_PARAM));
                if (!newOrderId.isEmpty() && !oldOrderId.isEmpty() && !newOrderId.equals(oldOrderId)) {
                    continue;
                }

                manager.cancel(oldTag, oldId);
                Log.i(TAG, "Cancelled superseded forwarded focus island pkg=" + newSrcPkg
                        + " oldId=" + oldId + " orderId=" + newOrderId);
            }
        } catch (Throwable t) {
            Log.w(TAG, "deduplicateActiveForwardedIslands failed: " + t.getMessage());
        }
    }

    private static String extractFocusOrderId(String paramJson) {
        if (paramJson == null || paramJson.isEmpty() || !paramJson.contains("orderId")) {
            return "";
        }
        try {
            JSONObject root = new JSONObject(paramJson);
            String rootId = safeStr(root.optString("orderId", "")).trim();
            if (!rootId.isEmpty()) return rootId;
            JSONObject v2 = root.optJSONObject("param_v2");
            if (v2 != null) {
                String v2Id = safeStr(v2.optString("orderId", "")).trim();
                if (!v2Id.isEmpty()) return v2Id;
            }
            JSONObject voip = root.optJSONObject("param_voip_v2");
            if (voip != null) {
                String voipId = safeStr(voip.optString("orderId", "")).trim();
                if (!voipId.isEmpty()) return voipId;
            }
        } catch (Throwable ignored) {
        }
        return "";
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
        String cleanDev = safeStr(sourceDeviceId).trim();
        String cleanPkg = safeStr(pkg).trim();
        if (cleanDev.isEmpty() || cleanPkg.isEmpty()) return;

        String expectedTag = computeVoiceAssistForwardTag(cleanDev, cleanPkg, safeStr(srcTag));
        if (expectedTag.isEmpty()) return;
        int expectedId = computeVoiceAssistForwardId(expectedTag, srcNotifId);
        String slotKey = buildIncomingSlotKey(expectedTag, expectedId);

        synchronized (sIncomingCache) {
            sIncomingCache.remove(slotKey);
        }

        NotificationManager manager = resolveNotificationManager(context);
        if (manager == null) return;
        try {
            String targetGroupKey = null;
            StatusBarNotification[] active = manager.getActiveNotifications();
            if (active != null) {
                for (StatusBarNotification sbn : active) {
                    if (sbn != null && expectedId == sbn.getId() && Objects.equals(expectedTag, sbn.getTag())) {
                        Notification n = sbn.getNotification();
                        if (n != null) {
                            targetGroupKey = n.getGroup();
                        }
                        break;
                    }
                }
            }
            manager.cancel(expectedTag, expectedId);
            Log.i(TAG, "Cancelled removed remote focus slot pkg=" + cleanPkg + " id=" + expectedId);

            if (targetGroupKey != null && !targetGroupKey.isEmpty() && active != null) {
                int remainingChildren = 0;
                String summaryTag = null;
                int summaryId = 0;
                for (StatusBarNotification sbn : active) {
                    if (sbn == null) continue;
                    if (sbn.getId() == expectedId && Objects.equals(expectedTag, sbn.getTag())) continue;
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
        } catch (Throwable t) {
            Log.w(TAG, "cancelIncomingFocusBySlot failed: " + t.getMessage());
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
        try {
            String raw = safeStr(sourceDeviceId) + "|" + safeStr(pkg) + "|" + safeStr(srcTag);
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(16);
            for (int i = 0; i < Math.min(8, digest.length); i++) {
                hex.append(String.format(Locale.US, "%02x", digest[i]));
            }
            return "nf:" + hex;
        } catch (Throwable ignored) {
            return "";
        }
    }

    /** 与超级小爱接收端 NotifForwardRpcHandler.g() 完全一致的 id 计算公式。 */
    public static int computeVoiceAssistForwardId(String forwardTag, int srcNotifId) {
        return (safeStr(forwardTag) + "|" + srcNotifId).hashCode();
    }

    private static String buildIncomingSlotKey(String forwardTag, int forwardId) {
        return "slot:" + safeStr(forwardTag) + "|" + forwardId;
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

    private static String sanitizeFocusParamJson(String rawParam, String sourcePkg) {
        if (rawParam == null || rawParam.trim().isEmpty()) return null;
        try {
            JSONObject root = new JSONObject(rawParam);
            JSONObject paramV2 = root.optJSONObject("param_v2");
            JSONObject paramVoipV2 = root.optJSONObject("param_voip_v2");
            boolean isProtocolV2 = (paramV2 != null || paramVoipV2 != null);
            String scene = root.optString("scene", "");
            boolean isProtocolV1 = !isProtocolV2 && !scene.isEmpty();
            if (!isProtocolV2 && !isProtocolV1) {
                return null;
            }

            stripLocalActionsRecursively(root);
            if (root.has("enableFloat") || isProtocolV1) {
                root.put("enableFloat", true);
            }
            if (root.has("filterWhenNoPermission") || isProtocolV1) {
                root.put("filterWhenNoPermission", false);
            }
            if (paramV2 != null) {
                sanitizeV2Section(paramV2, sourcePkg);
            }
            if (paramVoipV2 != null) {
                sanitizeV2Section(paramVoipV2, sourcePkg);
            }
            if (isProtocolV1) {
                JSONObject paramIsland = root.optJSONObject("param_island");
                fillMissingIslandPicRefs(paramIsland);
                if (paramIsland == null && root.optString("tickerPic", "").isEmpty()) {
                    root.put("tickerPic", KEY_FALLBACK_PIC);
                }
                if (("foodDelivery".equals(scene) || "templateRevertProgressScene".equals(scene))
                        && root.optString("profilePicture", "").isEmpty()) {
                    root.put("profilePicture", KEY_FALLBACK_PIC);
                    root.put("showSmallIcon", false);
                    root.put(KEY_JSON_AUTO_PROFILE, true);
                }
            }
            return root.toString();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void sanitizeV2Section(JSONObject section, String sourcePkg) throws Exception {
        if (section == null) return;
        section.put("filterWhenNoPermission", false);
        section.put("enableFloat", true);
        fillMissingIslandPicRefs(section.optJSONObject("param_island"));
        JSONObject chatInfo = section.optJSONObject("chatInfo");
        if (chatInfo != null && chatInfo.optString("appIconPkg", "").isEmpty()
                && sourcePkg != null && !sourcePkg.isEmpty()) {
            chatInfo.put("appIconPkg", sourcePkg);
        }
    }

    private static void fillMissingIslandPicRefs(JSONObject paramIsland) throws Exception {
        if (paramIsland == null) return;
        if (paramIsland.has("dismissIsland")) {
            paramIsland.put("dismissIsland", false);
        }
        fillPicInfoObject(paramIsland);
        if (!paramIsland.has("smallIslandArea")) {
            JSONObject smallPic = new JSONObject()
                    .put("type", 1)
                    .put("pic", KEY_FALLBACK_PIC);
            paramIsland.put("smallIslandArea", new JSONObject().put("picInfo", smallPic));
        }
    }

    private static void fillPicInfoObject(Object node) throws Exception {
        if (node instanceof JSONObject) {
            JSONObject obj = (JSONObject) node;
            if (obj.has("picInfo")) {
                fillPicInfoEntry(obj.optJSONObject("picInfo"));
            }
            if (obj.has("smallPicInfo")) {
                fillPicInfoEntry(obj.optJSONObject("smallPicInfo"));
            }
            if (obj.has("animIconInfo")) {
                JSONObject anim = obj.optJSONObject("animIconInfo");
                if (anim != null
                        && anim.optInt("type", 1) == 1
                        && anim.optString("src", "").isEmpty()) {
                    anim.put("src", KEY_FALLBACK_PIC);
                }
            }
            Iterator<String> keys = obj.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                fillPicInfoObject(obj.opt(k));
            }
        } else if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            for (int i = 0; i < arr.length(); i++) {
                fillPicInfoObject(arr.opt(i));
            }
        }
    }

    private static void fillPicInfoEntry(JSONObject picInfo) throws Exception {
        if (picInfo != null
                && picInfo.optInt("type", 1) == 1
                && picInfo.optString("pic", "").isEmpty()) {
            picInfo.put("pic", KEY_FALLBACK_PIC);
        }
    }

    private static void stripLocalActionsRecursively(Object node) {
        if (node instanceof JSONObject) {
            JSONObject obj = (JSONObject) node;
            obj.remove("actions");
            obj.remove("actionInfo");
            obj.remove("actionIntent");
            obj.remove("actionIntentType");
            String actVal = obj.optString("action", "");
            if (actVal.startsWith("miui.focus.action_")) {
                obj.remove("action");
            }
            Iterator<String> keys = obj.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                stripLocalActionsRecursively(obj.opt(k));
            }
        } else if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            for (int i = 0; i < arr.length(); i++) {
                stripLocalActionsRecursively(arr.opt(i));
            }
        }
    }

    private static boolean trimPicsToFit(JSONObject focusJson, int maxJsonChars) {
        JSONObject picsObj = focusJson.optJSONObject("pics");
        if (picsObj == null) {
            focusJson.remove("pics");
            return true;
        }
        boolean removedAny = false;
        while (focusJson.toString().length() > maxJsonChars && picsObj.length() > 0) {
            String victimKey = null;
            int worstScore = Integer.MIN_VALUE;
            Iterator<String> keys = picsObj.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                int len = picsObj.optString(k, "").length();
                // 非关键装饰图/大图优先裁剪，尽可能保留主图标、角标与头像
                int priorityPenalty = isEssentialPicKey(k) ? 0 : 100_000;
                int score = priorityPenalty + len;
                if (score > worstScore) {
                    worstScore = score;
                    victimKey = k;
                }
            }
            if (victimKey == null) break;
            picsObj.remove(victimKey);
            removedAny = true;
        }
        if (picsObj.length() == 0) {
            focusJson.remove("pics");
        }
        return removedAny;
    }

    private static boolean isEssentialPicKey(String key) {
        if (key == null || key.isEmpty()) return false;
        String lower = key.toLowerCase(Locale.US);
        return KEY_FALLBACK_PIC.equals(key)
                || lower.contains("ticker")
                || lower.contains("icon")
                || lower.contains("avatar")
                || lower.contains("head")
                || lower.contains("logo")
                || lower.contains("badge");
    }

    private static void extractPicsBundle(
            Context context,
            String pkg,
            String cleanedParam,
            Bundle picsBundle,
            Map<String, String> outMap
    ) {
        Context iconCtx = resolvePackageContext(context, pkg);
        List<String> referencedKeys = new ArrayList<>();
        List<String> extraKeys = new ArrayList<>();
        for (String key : picsBundle.keySet()) {
            if (key == null) continue;
            if (cleanedParam != null && cleanedParam.contains(key)) {
                referencedKeys.add(key);
            } else {
                extraKeys.add(key);
            }
        }

        Map<String, Bitmap> decodedBitmaps = new LinkedHashMap<>();
        for (String key : referencedKeys) {
            @SuppressWarnings("deprecation")
            Object val = picsBundle.get(key);
            Bitmap bmp = toScaledBitmap(iconCtx, context, val, MAX_ICON_PX);
            if (bmp != null) decodedBitmaps.put(key, bmp);
        }

        // 若多张插画合并超限（兼顾 paramJson 占位），依次尝试渐进缩尺 (72px -> 48px -> 36px) 保住所有引用图标
        int picBudget = Math.min(
                MAX_TOTAL_PICS_B64_CHARS,
                Math.max(4_000, MAX_MMF_FOCUS_JSON_CHARS - (cleanedParam != null ? cleanedParam.length() : 0) - 512)
        );
        int[] pxAttempts = new int[]{MAX_ICON_PX, FALLBACK_ICON_PX, COMPACT_ICON_PX};
        int[] qualityAttempts = new int[]{WEBP_ENCODE_QUALITY, 72, 65};
        Map<String, String> bestEncoded = null;
        int totalChars = 0;

        for (int attempt = 0; attempt < pxAttempts.length; attempt++) {
            int targetPx = pxAttempts[attempt];
            int quality = qualityAttempts[attempt];
            Map<String, String> encoded = new LinkedHashMap<>();
            int sum = 0;
            for (Map.Entry<String, Bitmap> e : decodedBitmaps.entrySet()) {
                Bitmap src = e.getValue();
                Bitmap scaled = (attempt == 0) ? src : scaleBitmapMax(src, targetPx);
                String b64 = encodeBitmapBase64(scaled, quality);
                if (b64 != null && !b64.isEmpty()) {
                    encoded.put(e.getKey(), b64);
                    sum += b64.length();
                }
            }
            bestEncoded = encoded;
            totalChars = sum;
            if (sum <= picBudget) {
                break;
            }
        }

        if (bestEncoded != null) {
            List<Map.Entry<String, String>> sortedEntries = new ArrayList<>(bestEncoded.entrySet());
            sortedEntries.sort((a, b) -> Integer.compare(a.getValue().length(), b.getValue().length()));
            for (Map.Entry<String, String> e : sortedEntries) {
                if (outMap.isEmpty() || outTotalChars(outMap) + e.getValue().length() <= picBudget) {
                    outMap.put(e.getKey(), e.getValue());
                }
            }
            totalChars = outTotalChars(outMap);
        }

        for (String key : extraKeys) {
            if (totalChars >= picBudget) break;
            @SuppressWarnings("deprecation")
            Object val = picsBundle.get(key);
            Bitmap bmp = toScaledBitmap(iconCtx, context, val, MAX_ICON_PX);
            if (bmp == null) continue;
            String b64 = encodeBitmapBase64(bmp, WEBP_ENCODE_QUALITY);
            if (b64 == null || b64.isEmpty()) continue;
            if (totalChars + b64.length() <= picBudget) {
                outMap.put(key, b64);
                totalChars += b64.length();
            }
        }
    }

    private static int outTotalChars(Map<String, String> map) {
        int sum = 0;
        for (String v : map.values()) {
            if (v != null) sum += v.length();
        }
        return sum;
    }

    private static Bundle decodePicsBundle(Map<String, String> picsMap) {
        Bundle b = new Bundle();
        for (Map.Entry<String, String> entry : picsMap.entrySet()) {
            try {
                byte[] bytes = Base64.decode(entry.getValue(), Base64.DEFAULT);
                Bitmap bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                if (bmp != null) {
                    b.putParcelable(entry.getKey(), Icon.createWithBitmap(bmp));
                }
            } catch (Throwable ignored) {
            }
        }
        return b;
    }

    private static Context resolvePackageContext(Context hostCtx, String pkg) {
        if (hostCtx == null || pkg == null || pkg.isEmpty()) return hostCtx;
        try {
            return hostCtx.createPackageContext(pkg, Context.CONTEXT_IGNORE_SECURITY);
        } catch (Throwable ignored) {
            return hostCtx;
        }
    }

    private static Bitmap toScaledBitmap(Context pkgCtx, Context hostCtx, Object iconOrBitmap, int maxPx) {
        try {
            Bitmap raw = null;
            if (iconOrBitmap instanceof Bitmap) {
                raw = (Bitmap) iconOrBitmap;
            } else if (iconOrBitmap instanceof Icon) {
                Icon icon = (Icon) iconOrBitmap;
                Drawable d = null;
                if (pkgCtx != null) {
                    try {
                        d = icon.loadDrawable(pkgCtx);
                    } catch (Throwable ignored) {
                    }
                }
                if (d == null && hostCtx != null && hostCtx != pkgCtx) {
                    try {
                        d = icon.loadDrawable(hostCtx);
                    } catch (Throwable ignored) {
                    }
                }
                if (d != null) {
                    raw = drawableToBitmap(d);
                }
            }
            return scaleBitmapMax(raw, maxPx);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Bitmap scaleBitmapMax(Bitmap raw, int maxPx) {
        if (raw == null || raw.isRecycled()) return null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && raw.getConfig() == Bitmap.Config.HARDWARE) {
            raw = raw.copy(Bitmap.Config.ARGB_8888, false);
            if (raw == null) return null;
        }
        int w = raw.getWidth();
        int h = raw.getHeight();
        if (w <= 0 || h <= 0) return null;
        if (w <= maxPx && h <= maxPx) {
            return raw;
        }
        float scale = Math.min((float) maxPx / w, (float) maxPx / h);
        int nw = Math.max(1, Math.round(w * scale));
        int nh = Math.max(1, Math.round(h * scale));
        return Bitmap.createScaledBitmap(raw, nw, nh, true);
    }

    private static Bitmap drawableToBitmap(Drawable d) {
        if (d instanceof BitmapDrawable) {
            Bitmap b = ((BitmapDrawable) d).getBitmap();
            if (b != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                        && b.getConfig() == Bitmap.Config.HARDWARE) {
                    Bitmap copy = b.copy(Bitmap.Config.ARGB_8888, false);
                    if (copy != null) return copy;
                }
                return b;
            }
        }
        int w = d.getIntrinsicWidth() > 0 ? Math.min(d.getIntrinsicWidth(), MAX_ICON_PX) : MAX_ICON_PX;
        int h = d.getIntrinsicHeight() > 0 ? Math.min(d.getIntrinsicHeight(), MAX_ICON_PX) : MAX_ICON_PX;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        d.setBounds(0, 0, canvas.getWidth(), canvas.getHeight());
        d.draw(canvas);
        return bmp;
    }

    @SuppressWarnings("deprecation")
    private static String encodeBitmapBase64(Bitmap bmp, int webpQuality) {
        try {
            if (bmp == null || bmp.isRecycled()) return null;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    && bmp.getConfig() == Bitmap.Config.HARDWARE) {
                bmp = bmp.copy(Bitmap.Config.ARGB_8888, false);
                if (bmp == null) return null;
            }
            byte[] bestBytes = null;
            ByteArrayOutputStream webpOut = new ByteArrayOutputStream();
            Bitmap.CompressFormat webpFmt = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    ? Bitmap.CompressFormat.WEBP_LOSSY
                    : Bitmap.CompressFormat.WEBP;
            if (bmp.compress(webpFmt, webpQuality, webpOut)) {
                bestBytes = webpOut.toByteArray();
            }
            ByteArrayOutputStream pngOut = new ByteArrayOutputStream();
            if (bmp.compress(Bitmap.CompressFormat.PNG, 100, pngOut)) {
                byte[] pngBytes = pngOut.toByteArray();
                if (bestBytes == null || pngBytes.length < bestBytes.length) {
                    bestBytes = pngBytes;
                }
            }
            return bestBytes != null ? Base64.encodeToString(bestBytes, Base64.NO_WRAP) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void populateFallbackPicKeys(String paramJson, Icon fallbackIcon, Bundle outBundle) {
        if (paramJson == null || fallbackIcon == null || outBundle == null) return;
        int idx = 0;
        while ((idx = paramJson.indexOf("miui.focus.pic_", idx)) >= 0) {
            int end = idx + "miui.focus.pic_".length();
            while (end < paramJson.length()) {
                char c = paramJson.charAt(end);
                if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                        || (c >= '0' && c <= '9') || c == '_') {
                    end++;
                } else {
                    break;
                }
            }
            if (end > idx + "miui.focus.pic_".length()) {
                String key = paramJson.substring(idx, end);
                if (!outBundle.containsKey(key)) {
                    outBundle.putParcelable(key, fallbackIcon);
                }
            }
            idx = end;
        }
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
            if (fallbackPic instanceof Icon && !isVoiceAssistResourceIcon((Icon) fallbackPic)) {
                return (Icon) fallbackPic;
            }
            if (fallbackPic instanceof Bitmap && !((Bitmap) fallbackPic).isRecycled()) {
                return Icon.createWithBitmap((Bitmap) fallbackPic);
            }
        }
        String pkg = safeStr(extras.getString("hyperOs.packageName", ""));
        return extractAppIconFromNotification(context, pkg, extras, n);
    }

    private static Icon extractAppIconFromNotification(
            Context context,
            String pkg,
            Bundle extras,
            Notification notification
    ) {
        // 1. 超级小爱转发子节点会在 hyperOs.msgProfile 与 largeIcon 填入源应用彩色图标，
        // 而 miui.appIcon 被设为超级小爱的单色 ic_notif_phone_badge 矢量资源，必须优先避开它
        @SuppressWarnings("deprecation")
        Object msgProfile = extras.get("hyperOs.msgProfile");
        if (msgProfile instanceof Bitmap && !((Bitmap) msgProfile).isRecycled()) {
            return Icon.createWithBitmap((Bitmap) msgProfile);
        }
        if (msgProfile instanceof Icon && !isVoiceAssistResourceIcon((Icon) msgProfile)) {
            return (Icon) msgProfile;
        }

        Icon largeIcon = notification.getLargeIcon();
        if (largeIcon != null && !isVoiceAssistResourceIcon(largeIcon)) {
            return largeIcon;
        }

        @SuppressWarnings("deprecation")
        Object miuiIcon = extras.get("miui.appIcon");
        if (miuiIcon instanceof Bitmap && !((Bitmap) miuiIcon).isRecycled()) {
            return Icon.createWithBitmap((Bitmap) miuiIcon);
        }
        if (miuiIcon instanceof Icon && !isVoiceAssistResourceIcon((Icon) miuiIcon)) {
            return (Icon) miuiIcon;
        }

        if (context != null && pkg != null && !pkg.isEmpty()) {
            try {
                Drawable d = context.getPackageManager().getApplicationIcon(pkg);
                Bitmap bmp = drawableToBitmap(d);
                if (bmp != null) {
                    return Icon.createWithBitmap(bmp);
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static boolean isVoiceAssistResourceIcon(Icon icon) {
        if (icon == null) return false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return icon.getType() == Icon.TYPE_RESOURCE
                    && BridgeProtocol.VOICEASSIST_PACKAGE.equals(icon.getResPackage());
        }
        return false;
    }

    private static void fixVoiceAssistAppIconExtra(Bundle extras, Icon resolvedAppIcon) {
        if (extras == null || resolvedAppIcon == null) return;
        @SuppressWarnings("deprecation")
        Object current = extras.get("miui.appIcon");
        if (current == null || (current instanceof Icon && isVoiceAssistResourceIcon((Icon) current))) {
            extras.putParcelable("miui.appIcon", resolvedAppIcon);
        }
    }

    private static String buildGenericIslandParamJson(
            String title,
            String content,
            CachedFocusPayload payload
    ) throws Exception {
        String safeTitle = title != null && !title.isEmpty() ? title : safeStr(content);
        String safeContent = content != null ? content : "";
        if (payload != null) {
            StringBuilder enriched = new StringBuilder(safeContent);
            if (!payload.fallbackSubText.isEmpty()
                    && !safeContent.contains(payload.fallbackSubText)
                    && !safeTitle.contains(payload.fallbackSubText)) {
                if (enriched.length() > 0) enriched.append(" · ");
                enriched.append(payload.fallbackSubText);
            }
            if (payload.fallbackProgressMax > 0 && payload.fallbackProgress >= 0) {
                int pct = Math.min(100, Math.round(payload.fallbackProgress * 100f / payload.fallbackProgressMax));
                String pctStr = pct + "%";
                if (!enriched.toString().contains(pctStr)) {
                    if (enriched.length() > 0) enriched.append(" · ");
                    enriched.append("进度 ").append(pctStr);
                }
            }
            safeContent = enriched.toString();
        }

        JSONObject picInfo = new JSONObject()
                .put("type", 1)
                .put("pic", KEY_FALLBACK_PIC);
        JSONObject textInfo = new JSONObject()
                .put("title", safeTitle)
                .put("showHighlightColor", false);
        JSONObject imageTextInfoLeft = new JSONObject()
                .put("type", 3)
                .put("picInfo", picInfo)
                .put("textInfo", textInfo);
        JSONObject bigIslandArea = new JSONObject()
                .put("imageTextInfoLeft", imageTextInfoLeft);
        JSONObject smallIslandArea = new JSONObject()
                .put("picInfo", picInfo);
        JSONObject paramIsland = new JSONObject()
                .put("islandProperty", 1)
                .put("islandTimeout", 15)
                .put("bigIslandArea", bigIslandArea)
                .put("smallIslandArea", smallIslandArea);
        JSONObject animIconInfo = new JSONObject()
                .put("type", 1)
                .put("src", KEY_FALLBACK_PIC);
        JSONObject iconTextInfo = new JSONObject()
                .put("animIconInfo", animIconInfo)
                .put("title", safeTitle)
                .put("content", safeTitle)
                .put("subContent", safeContent);

        JSONObject paramV2 = new JSONObject()
                .put("protocol", 1)
                .put("updatable", true)
                .put("enableFloat", true)
                .put("filterWhenNoPermission", false)
                .put("reopen", false)
                .put("timeout", 30)
                .put("business", "super_island_fwd")
                .put("param_island", paramIsland)
                .put("iconTextInfo", iconTextInfo);

        return new JSONObject()
                .put("protocol", 1)
                .put("param_v2", paramV2)
                .toString();
    }

    private static String buildTitleKey(String pkg, String title, String content) {
        return safeStr(pkg) + "|" + safeStr(title) + "|" + safeStr(content);
    }

    private static String charSeqToString(CharSequence cs) {
        return cs != null ? cs.toString() : "";
    }

    private static String safeStr(String s) {
        return s != null ? s : "";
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
                int fallbackProgressMax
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
        }

        JSONObject toJson() throws Exception {
            JSONObject obj = new JSONObject();
            obj.put("fallback", fallbackIsland);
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
                    obj.optInt("progressMax", 0)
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
