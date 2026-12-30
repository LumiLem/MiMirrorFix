package com.xiaomi.mirror.fix.bridge;

import android.app.Notification;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Bundle;
import android.util.Base64;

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

/**
 * 超级岛 / 焦点通知无状态编解码、协议清洗与图标压缩/还原工具。
 */
final class FocusIslandCodec {

    static final String EXTRA_FOCUS_PARAM = "miui.focus.param";
    static final String EXTRA_FOCUS_PICS = "miui.focus.pics";
    static final String EXTRA_FOCUS_RV = "miui.focus.rv";
    static final String EXTRA_FOCUS_CUSTOM = "miui.focus.param.custom";
    static final String EXTRA_FOCUS_TICKER = "miui.focus.ticker";
    static final String KEY_RPC_FOCUS = "mmfFocus";
    static final String KEY_FALLBACK_PIC = "miui.focus.pic_app_ic";
    static final String KEY_JSON_AUTO_PROFILE = "mmfAutoProfile";
    static final String KEY_EXTRA_FWD_FOCUS = "mmf.fwdFocus";
    static final int MAX_MMF_FOCUS_JSON_CHARS = 24_000;

    private static final int MAX_ICON_PX = 72;
    private static final int FALLBACK_ICON_PX = 48;
    private static final int COMPACT_ICON_PX = 36;
    private static final int WEBP_ENCODE_QUALITY = 80;
    private static final int MAX_TOTAL_PICS_B64_CHARS = 18_000;

    private FocusIslandCodec() {
    }

    static String extractFocusOrderId(String paramJson) {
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

    static Boolean extractOrigEnableFloat(String rawParam) {
        if (rawParam == null || rawParam.isEmpty() || !rawParam.contains("enableFloat")) {
            return null;
        }
        try {
            JSONObject root = new JSONObject(rawParam);
            JSONObject v2 = root.optJSONObject("param_v2");
            if (v2 != null && v2.has("enableFloat")) {
                return v2.optBoolean("enableFloat");
            }
            JSONObject voip = root.optJSONObject("param_voip_v2");
            if (voip != null && voip.has("enableFloat")) {
                return voip.optBoolean("enableFloat");
            }
            if (root.has("enableFloat")) {
                return root.optBoolean("enableFloat");
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** 与超级小爱接收端 NotifForwardRpcHandler.h() 完全一致的 tag 计算公式。 */
    static String computeVoiceAssistForwardTag(String sourceDeviceId, String pkg, String srcTag) {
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
    static int computeVoiceAssistForwardId(String forwardTag, int srcNotifId) {
        return (safeStr(forwardTag) + "|" + srcNotifId).hashCode();
    }

    static String sanitizeFocusParamJson(String rawParam, String sourcePkg) {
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

    static boolean trimPicsToFit(JSONObject focusJson, int maxJsonChars) {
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

    static String summarizeFocusStyle(
            String paramJson,
            int picsCount,
            boolean isFallback,
            boolean picsTrimmed,
            boolean compactFallback
    ) {
        int safePics = Math.max(0, picsCount);
        if (compactFallback) {
            return "fallback(oversize)[pics=" + safePics + "]";
        }
        if (isFallback || paramJson == null || paramJson.trim().isEmpty()) {
            return "fallback(rv)[pics=" + safePics + "]";
        }
        try {
            JSONObject root = new JSONObject(paramJson);
            JSONObject paramV2 = root.optJSONObject("param_v2");
            JSONObject paramVoipV2 = root.optJSONObject("param_voip_v2");
            String proto;
            JSONObject section;
            String biz;
            if (paramV2 != null) {
                proto = "v2";
                section = paramV2;
                biz = safeStr(section.optString("business", "")).trim();
            } else if (paramVoipV2 != null) {
                proto = "voip";
                section = paramVoipV2;
                biz = safeStr(section.optString("business", "")).trim();
            } else {
                proto = "v1";
                section = root;
                biz = safeStr(root.optString("scene", "")).trim();
            }

            JSONObject island = section.optJSONObject("param_island");
            if (island == null) {
                island = root.optJSONObject("param_island");
            }
            String islandArea = "none";
            if (island != null) {
                boolean hasBig = island.has("bigIslandArea");
                boolean hasSmall = island.has("smallIslandArea");
                if (hasBig && hasSmall) {
                    islandArea = "big+small";
                } else if (hasBig) {
                    islandArea = "big";
                } else if (hasSmall) {
                    islandArea = "small";
                }
            }

            String modules = collectFocusModuleTags(section, root);
            StringBuilder sb = new StringBuilder();
            sb.append(proto);
            if (!biz.isEmpty()) {
                sb.append('/').append(biz);
            }
            sb.append("[island=").append(islandArea);
            if (!modules.isEmpty()) {
                sb.append(";mod=").append(modules);
            }
            sb.append(";len=").append(paramJson.length());
            sb.append(";pics=").append(safePics);
            if (root.optBoolean(KEY_JSON_AUTO_PROFILE, false)) {
                sb.append(";autoProfile=1");
            }
            if (picsTrimmed) {
                sb.append(";trimmed=1");
            }
            sb.append(']');
            return sb.toString();
        } catch (Throwable ignored) {
            return "invalid[len=" + paramJson.length() + ";pics=" + safePics + "]";
        }
    }

    private static String collectFocusModuleTags(JSONObject section, JSONObject root) {
        String[][] pairs = new String[][]{
                {"baseInfo", "base"},
                {"progressInfo", "progress"},
                {"multiProgressInfo", "multiProg"},
                {"chatInfo", "chat"},
                {"hintInfo", "hint"},
                {"highlightInfo", "highlight"},
                {"animTextInfo", "animText"},
                {"picInfo", "pic"},
                {"textButton", "btn"},
                {"coverInfo", "cover"},
                {"ticker", "ticker"}
        };
        StringBuilder sb = new StringBuilder();
        int count = 0;
        for (String[] pair : pairs) {
            if ((section != null && section.has(pair[0])) || (root != null && root.has(pair[0]))) {
                if (count > 0) sb.append('+');
                sb.append(pair[1]);
                if (++count >= 4) break;
            }
        }
        return sb.toString();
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

    static void extractPicsBundle(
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

    static Bundle decodePicsBundle(Map<String, String> picsMap) {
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

    static String encodeIconOrBitmapBase64(Context hostCtx, String pkg, Object iconOrBitmap) {
        if (iconOrBitmap == null) return null;
        Context pkgCtx = resolvePackageContext(hostCtx, pkg);
        Bitmap bmp = toScaledBitmap(pkgCtx, hostCtx, iconOrBitmap, MAX_ICON_PX);
        return bmp != null ? encodeBitmapBase64(bmp, WEBP_ENCODE_QUALITY) : null;
    }

    static void populateFallbackPicKeys(String paramJson, Icon fallbackIcon, Bundle outBundle) {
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

    static Icon extractAppIconFromNotification(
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

    static boolean isVoiceAssistResourceIcon(Icon icon) {
        if (icon == null) return false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return icon.getType() == Icon.TYPE_RESOURCE
                    && BridgeProtocol.VOICEASSIST_PACKAGE.equals(icon.getResPackage());
        }
        return false;
    }

    static void fixVoiceAssistAppIconExtra(Bundle extras, Icon resolvedAppIcon) {
        if (extras == null || resolvedAppIcon == null) return;
        @SuppressWarnings("deprecation")
        Object current = extras.get("miui.appIcon");
        if (current == null || (current instanceof Icon && isVoiceAssistResourceIcon((Icon) current))) {
            extras.putParcelable("miui.appIcon", resolvedAppIcon);
        }
    }

    static String buildGenericIslandParamJson(
            String title,
            String content,
            String fallbackSubText,
            int fallbackProgress,
            int fallbackProgressMax
    ) throws Exception {
        String safeTitle = title != null && !title.isEmpty() ? title : safeStr(content);
        String safeContent = content != null ? content : "";
        String subText = safeStr(fallbackSubText);
        if (!subText.isEmpty() || (fallbackProgressMax > 0 && fallbackProgress >= 0)) {
            StringBuilder enriched = new StringBuilder(safeContent);
            if (!subText.isEmpty()
                    && !safeContent.contains(subText)
                    && !safeTitle.contains(subText)) {
                if (enriched.length() > 0) enriched.append(" · ");
                enriched.append(subText);
            }
            if (fallbackProgressMax > 0 && fallbackProgress >= 0) {
                int pct = Math.min(100, Math.round(fallbackProgress * 100f / fallbackProgressMax));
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

    static String buildTitleKey(String pkg, String title, String content) {
        return safeStr(pkg) + "|" + safeStr(title) + "|" + safeStr(content);
    }

    static String charSeqToString(CharSequence cs) {
        return cs != null ? cs.toString() : "";
    }

    static String safeStr(String s) {
        return s != null ? s : "";
    }
}
