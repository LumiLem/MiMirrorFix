package com.xiaomi.mirror.fix.bridge;

import android.app.Notification;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Icon;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 接收端跨设备应用图标轻量缓存：
 * - 在收到跨端通知时，从通知载荷提取源应用真实图标并压缩为 72px Base64 落盘（按包名去重，不写入历史 JSON）；
 * - 供控制中心历史页按需拉取本机未安装应用的真实彩色图标。
 */
public final class NotifyHistoryIconCache {

    private static final String DIR_NAME = "mmf_history_icons";
    private static final int MAX_CACHED_ICONS = 80;
    private static final int MAX_BASE64_CHARS = 12_000;

    private static final Map<String, String> sMemCache = new ConcurrentHashMap<>();
    private static final Set<String> sCachedPkgs = Collections.synchronizedSet(new HashSet<>());

    private NotifyHistoryIconCache() {
    }

    public static void cacheFromVoiceAssistNotification(Context context, String pkg, Notification notification) {
        if (context == null || notification == null || notification.extras == null) return;
        String cleanPkg = pkg != null ? pkg.trim() : "";
        if (cleanPkg.isEmpty() || BridgeProtocol.VOICEASSIST_PACKAGE.equals(cleanPkg)) return;
        if (isAlreadyCached(context, cleanPkg)) return;

        try {
            Icon icon = FocusIslandCodec.extractAppIconFromNotification(
                    context, cleanPkg, notification.extras, notification);
            if (icon == null) return;
            String b64 = FocusIslandCodec.encodeIconOrBitmapBase64(context, cleanPkg, icon);
            storeBase64Icon(context, cleanPkg, b64);
        } catch (Throwable ignored) {
        }
    }

    public static void cacheFromMilinkNotificationMessage(Context context, String pkg, Object notifMsg) {
        if (context == null || notifMsg == null) return;
        String cleanPkg = pkg != null ? pkg.trim() : "";
        if (cleanPkg.isEmpty()) return;
        if (isAlreadyCached(context, cleanPkg)) return;

        try {
            Object rawIcon = null;
            for (String getter : new String[]{"getAppIcon", "getIcon"}) {
                try {
                    rawIcon = notifMsg.getClass().getMethod(getter).invoke(notifMsg);
                    if (rawIcon != null) break;
                } catch (Throwable ignored) {
                }
            }
            if (rawIcon == null) return;
            Object iconOrBitmap = rawIcon;
            if (rawIcon instanceof byte[]) {
                byte[] bytes = (byte[]) rawIcon;
                Bitmap decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                if (decoded == null) return;
                iconOrBitmap = decoded;
            }
            String b64 = FocusIslandCodec.encodeIconOrBitmapBase64(context, cleanPkg, iconOrBitmap);
            storeBase64Icon(context, cleanPkg, b64);
        } catch (Throwable ignored) {
        }
    }

    public static JSONObject exportIconsForPackages(Context context, JSONArray packages) throws Exception {
        JSONObject iconsObj = new JSONObject();
        if (context != null && packages != null) {
            for (int i = 0; i < packages.length(); i++) {
                String pkg = packages.optString(i, "").trim();
                if (pkg.isEmpty() || iconsObj.has(pkg)) continue;
                String b64 = readCachedIcon(context, pkg);
                if (b64 != null && !b64.isEmpty()) {
                    iconsObj.put(pkg, b64);
                }
            }
        }
        JSONObject res = new JSONObject();
        res.put("icons", iconsObj);
        return res;
    }

    private static boolean isAlreadyCached(Context context, String cleanPkg) {
        if (sCachedPkgs.contains(cleanPkg)) return true;
        File f = iconFile(context, cleanPkg);
        if (f != null && f.exists() && f.length() > 0) {
            sCachedPkgs.add(cleanPkg);
            return true;
        }
        return false;
    }

    private static void storeBase64Icon(Context context, String cleanPkg, String b64) {
        if (b64 == null || b64.isEmpty() || b64.length() > MAX_BASE64_CHARS) return;
        sMemCache.put(cleanPkg, b64);
        sCachedPkgs.add(cleanPkg);
        try {
            File dir = iconDir(context);
            if (!dir.exists() && !dir.mkdirs()) return;
            File target = iconFile(context, cleanPkg);
            if (target == null) return;
            try (FileOutputStream fos = new FileOutputStream(target, false)) {
                fos.write(b64.getBytes(StandardCharsets.UTF_8));
                fos.flush();
            }
            evictOldFilesIfNeeded(dir);
        } catch (Throwable ignored) {
        }
    }

    private static String readCachedIcon(Context context, String cleanPkg) {
        String mem = sMemCache.get(cleanPkg);
        if (mem != null && !mem.isEmpty()) return mem;
        File f = iconFile(context, cleanPkg);
        if (f == null || !f.exists() || f.length() <= 0 || f.length() > MAX_BASE64_CHARS * 2L) {
            return null;
        }
        try (FileInputStream fis = new FileInputStream(f)) {
            byte[] buf = new byte[(int) f.length()];
            int read = fis.read(buf);
            if (read <= 0) return null;
            String b64 = new String(buf, 0, read, StandardCharsets.UTF_8).trim();
            if (!b64.isEmpty()) {
                sMemCache.put(cleanPkg, b64);
                sCachedPkgs.add(cleanPkg);
                return b64;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static void evictOldFilesIfNeeded(File dir) {
        File[] files = dir.listFiles();
        if (files == null || files.length <= MAX_CACHED_ICONS) return;
        Arrays.sort(files, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        int toDelete = files.length - MAX_CACHED_ICONS;
        for (int i = 0; i < toDelete; i++) {
            //noinspection ResultOfMethodCallIgnored
            files[i].delete();
        }
    }

    private static File iconDir(Context context) {
        return new File(context.getFilesDir(), DIR_NAME);
    }

    private static File iconFile(Context context, String cleanPkg) {
        if (context == null || cleanPkg == null || cleanPkg.isEmpty()) return null;
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(cleanPkg.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(24);
            for (int i = 0; i < Math.min(12, digest.length); i++) {
                hex.append(String.format(Locale.US, "%02x", digest[i]));
            }
            return new File(iconDir(context), hex + ".b64");
        } catch (Throwable ignored) {
            return null;
        }
    }
}
