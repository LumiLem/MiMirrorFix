package com.xiaomi.mirror.fix.bridge;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.HandlerThread;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 宿主侧通知收发历史环形缓存与持久化助手：
 * - 运行在宿主进程（com.miui.voiceassist / com.milink.service:crossDeviceService）内部；
 * - 内存保存最近 maxEntries 条记录，写入节流异步落盘，避免拖慢通知收发链路；
 * - 支持隐私模式（隐藏标题/正文内容）与一键清空。
 */
public final class NotifyHistoryStore {

    public static final String CHANNEL_VA = "voiceassist";
    public static final String CHANNEL_MILINK = "milink";

    public static final String DIR_OUTGOING = "outgoing";
    public static final String DIR_INCOMING = "incoming";

    public static final String STATUS_SENT = "sent";
    public static final String STATUS_RECEIVED = "received";
    public static final String STATUS_BLOCKED = "blocked";
    public static final String STATUS_SKIPPED = "skipped";
    public static final String STATUS_FAILED = "failed";

    public static final String TRANSPORT_CLOUD = "cloud";
    public static final String TRANSPORT_NEARBY = "nearby";
    public static final String TRANSPORT_REDIRECT_LOCAL = "redirect_local";

    private static final String PREFS_NAME = "mmf_notify_history_prefs";
    private static final String KEY_ENABLED = "history_enabled";
    private static final String KEY_HIDE_CONTENT = "history_hide_content";
    private static final int MAX_TITLE_CHARS = 48;
    private static final int MAX_CONTENT_CHARS = 96;
    private static final long DEDUP_WINDOW_MS = 1500L;
    /** 常驻/进度类「已跳过」记录去重窗口拉长，避免每 1~2 秒的进度刷新挤爆环形配额。 */
    private static final long SKIP_DEDUP_WINDOW_MS = 5 * 60 * 1000L;
    private static final int MAX_REPEAT_COUNT = 999;
    private static final int DEDUP_SCAN_LIMIT = 12;
    private static final long FLUSH_DEBOUNCE_MS = 2500L;

    private final String fileName;
    private final int maxEntries;
    private final Object lock = new Object();
    private final Deque<JSONObject> entries = new ArrayDeque<>();
    /** 仅在内存保存的去重指纹，避免开启隐藏正文时既不能明文落盘又无法准确去重。 */
    private final WeakHashMap<JSONObject, String> matchSignatures = new WeakHashMap<>();
    private final AtomicLong seq = new AtomicLong(1L);

    private volatile boolean loaded = false;
    private volatile boolean enabled = true;
    private volatile boolean hideContent = false;
    private volatile Context appContext;
    private Handler ioHandler;

    private final Runnable flushTask = this::flushToDiskNow;

    public NotifyHistoryStore(String fileName, int maxEntries) {
        this.fileName = fileName;
        this.maxEntries = Math.max(20, maxEntries);
    }

    public void ensureLoaded(Context context) {
        if (context != null && appContext == null) {
            appContext = context.getApplicationContext();
        }
        if (loaded) return;
        Context ctx = appContext;
        if (ctx == null) return;
        synchronized (lock) {
            if (loaded) return;
            try {
                SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                enabled = prefs.getBoolean(KEY_ENABLED, true);
                hideContent = prefs.getBoolean(KEY_HIDE_CONTENT, false);
            } catch (Throwable ignored) {
            }
            try {
                File file = new File(ctx.getFilesDir(), fileName);
                if (file.exists() && file.length() > 0) {
                    String raw = readUtf8(file);
                    if (!raw.trim().isEmpty()) {
                        JSONArray arr = new JSONArray(raw);
                        int limit = Math.min(arr.length(), maxEntries);
                        for (int i = 0; i < limit; i++) {
                            JSONObject item = arr.optJSONObject(i);
                            if (item != null) {
                                entries.addLast(item);
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            loaded = true;
        }
    }

    public boolean isEnabled(Context context) {
        ensureLoaded(context);
        return enabled;
    }

    public void record(
            Context context,
            String channel,
            String direction,
            String pkg,
            String appName,
            String peerId,
            String peerName,
            String title,
            String content,
            String transport,
            String status,
            String reason,
            String extra
    ) {
        ensureLoaded(context);
        if (!enabled) return;

        long now = System.currentTimeMillis();
        String safeChannel = safeTrim(channel);
        String safeDir = safeTrim(direction);
        String safePkg = safeTrim(pkg);
        String safeAppName = safeTrim(appName);
        String safePeerId = safeTrim(peerId);
        String safePeerName = safeTrim(peerName);
        String safeTransport = safeTrim(transport);
        String safeStatus = safeTrim(status);
        String safeReason = safeTrim(reason);
        String safeExtra = safeTrim(extra);
        String safeTitle = hideContent ? "" : truncate(safeTrim(title), MAX_TITLE_CHARS);
        String safeContent = hideContent ? "" : truncate(safeTrim(content), MAX_CONTENT_CHARS);

        // 去重比对使用未脱敏的原始文本，避免隐私模式下不同正文被误判为同一条。
        String matchTitle = truncate(safeTrim(title), MAX_TITLE_CHARS);
        String matchContent = truncate(safeTrim(content), MAX_CONTENT_CHARS);
        String matchSig = safeChannel + "\u0001" + safeDir + "\u0001" + safePkg + "\u0001"
                + safePeerId + "\u0001" + safeStatus + "\u0001"
                + (STATUS_SKIPPED.equals(safeStatus) ? "" : safeReason) + "\u0001"
                + matchTitle + "\u0001"
                + (STATUS_SKIPPED.equals(safeStatus) ? "" : matchContent);

        synchronized (lock) {
            if (!enabled) return;
            int checked = 0;
            JSONObject matchedPrev = null;
            for (JSONObject prev : entries) {
                if (checked++ >= DEDUP_SCAN_LIMIT) break;
                long prevTs = Math.max(prev.optLong("timestampMs", 0L), prev.optLong("lastTimestampMs", 0L));
                long age = now - prevTs;
                if (age > SKIP_DEDUP_WINDOW_MS) break;
                boolean prevSkipped = STATUS_SKIPPED.equals(prev.optString("status", ""));
                long window = prevSkipped ? SKIP_DEDUP_WINDOW_MS : DEDUP_WINDOW_MS;
                if (age > window) continue;
                String prevSig = matchSignatures.get(prev);
                boolean matched = prevSig != null
                        ? matchSig.equals(prevSig)
                        : (!hideContent
                                && safeChannel.equals(prev.optString("channel", ""))
                                && safeDir.equals(prev.optString("direction", ""))
                                && safePkg.equals(prev.optString("packageName", ""))
                                && safePeerId.equals(prev.optString("peerId", ""))
                                && safeStatus.equals(prev.optString("status", ""))
                                && matchTitle.equals(prev.optString("title", ""))
                                && (prevSkipped || (safeReason.equals(prev.optString("reason", ""))
                                && matchContent.equals(prev.optString("content", "")))));
                if (matched) {
                    matchedPrev = prev;
                    break;
                }
            }
            if (matchedPrev != null) {
                try {
                    matchedPrev.put("repeatCount",
                            Math.min(MAX_REPEAT_COUNT, matchedPrev.optInt("repeatCount", 1) + 1));
                    matchedPrev.put("lastTimestampMs", now);
                    entries.remove(matchedPrev);
                    entries.addFirst(matchedPrev);
                    matchSignatures.put(matchedPrev, matchSig);
                } catch (Throwable ignored) {
                }
                scheduleFlushLocked();
                return;
            }

            try {
                JSONObject item = new JSONObject();
                item.put("id", now + "_" + seq.getAndIncrement());
                item.put("timestampMs", now);
                item.put("channel", safeChannel);
                item.put("direction", safeDir);
                item.put("packageName", safePkg);
                item.put("appName", safeAppName);
                item.put("peerId", safePeerId);
                item.put("peerName", safePeerName);
                item.put("title", safeTitle);
                item.put("content", safeContent);
                item.put("transport", safeTransport);
                item.put("status", safeStatus);
                item.put("reason", safeReason);
                item.put("repeatCount", 1);
                item.put("lastTimestampMs", now);
                if (!safeExtra.isEmpty()) {
                    item.put("extra", safeExtra);
                }
                entries.addFirst(item);
                matchSignatures.put(item, matchSig);
                while (entries.size() > maxEntries) {
                    JSONObject removed = entries.removeLast();
                    matchSignatures.remove(removed);
                }
                scheduleFlushLocked();
            } catch (Throwable ignored) {
            }
        }
    }

    public JSONObject exportJson(Context context) throws Exception {
        ensureLoaded(context);
        JSONArray arr = new JSONArray();
        synchronized (lock) {
            for (JSONObject item : entries) {
                arr.put(new JSONObject(item.toString()));
            }
        }
        JSONObject out = new JSONObject();
        out.put("enabled", enabled);
        out.put("hideContent", hideContent);
        out.put("entries", arr);
        return out;
    }

    public JSONObject clear(Context context) throws Exception {
        ensureLoaded(context);
        synchronized (lock) {
            entries.clear();
            matchSignatures.clear();
            if (ioHandler != null) {
                ioHandler.removeCallbacks(flushTask);
            }
        }
        Context ctx = context != null ? context.getApplicationContext() : appContext;
        if (ctx != null) {
            try {
                File f = new File(ctx.getFilesDir(), fileName);
                if (f.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                }
            } catch (Throwable ignored) {
            }
        }
        JSONObject out = new JSONObject();
        out.put("cleared", true);
        out.put("enabled", enabled);
        out.put("hideContent", hideContent);
        return out;
    }

    public JSONObject setConfig(Context context, Boolean newEnabled, Boolean newHideContent) throws Exception {
        ensureLoaded(context);
        Context ctx = context != null ? context.getApplicationContext() : appContext;
        synchronized (lock) {
            if (newEnabled != null) {
                enabled = newEnabled;
            }
            if (newHideContent != null) {
                hideContent = newHideContent;
                if (hideContent && !entries.isEmpty()) {
                    Iterator<JSONObject> it = entries.iterator();
                    while (it.hasNext()) {
                        JSONObject item = it.next();
                        try {
                            item.put("title", "");
                            item.put("content", "");
                        } catch (Throwable ignored) {
                        }
                    }
                    scheduleFlushLocked();
                }
            }
            if (ctx != null) {
                try {
                    ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                            .edit()
                            .putBoolean(KEY_ENABLED, enabled)
                            .putBoolean(KEY_HIDE_CONTENT, hideContent)
                            .apply();
                } catch (Throwable ignored) {
                }
            }
        }
        JSONObject out = new JSONObject();
        out.put("enabled", enabled);
        out.put("hideContent", hideContent);
        return out;
    }

    private void scheduleFlushLocked() {
        Handler h = ensureIoHandler();
        if (h == null) return;
        h.removeCallbacks(flushTask);
        h.postDelayed(flushTask, FLUSH_DEBOUNCE_MS);
    }

    private synchronized Handler ensureIoHandler() {
        if (ioHandler != null) return ioHandler;
        try {
            HandlerThread ht = new HandlerThread("mmf-history-io", Thread.MIN_PRIORITY);
            ht.setDaemon(true);
            ht.start();
            ioHandler = new Handler(ht.getLooper());
        } catch (Throwable ignored) {
        }
        return ioHandler;
    }

    private void flushToDiskNow() {
        Context ctx = appContext;
        if (ctx == null) return;
        String payload;
        synchronized (lock) {
            JSONArray arr = new JSONArray();
            for (JSONObject item : entries) {
                arr.put(item);
            }
            payload = arr.toString();
        }
        try {
            File target = new File(ctx.getFilesDir(), fileName);
            File tmp = new File(ctx.getFilesDir(), fileName + ".tmp");
            try (FileOutputStream fos = new FileOutputStream(tmp, false)) {
                fos.write(payload.getBytes(StandardCharsets.UTF_8));
                fos.flush();
            }
            if (!tmp.renameTo(target)) {
                try (FileOutputStream fos = new FileOutputStream(target, false)) {
                    fos.write(payload.getBytes(StandardCharsets.UTF_8));
                    fos.flush();
                }
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
        } catch (Throwable ignored) {
        }
    }

    private static String readUtf8(File file) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString();
    }

    private static String safeTrim(String s) {
        return s != null ? s.trim() : "";
    }

    private static String truncate(String s, int maxLen) {
        if (s.length() <= maxLen) return s;
        return s.substring(0, maxLen) + "…";
    }
}
