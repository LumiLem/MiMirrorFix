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
    public static final String STATUS_DEBUG = "debug";

    public static final String TRANSPORT_CLOUD = "cloud";
    public static final String TRANSPORT_NEARBY = "nearby";
    public static final String TRANSPORT_REDIRECT_LOCAL = "redirect_local";

    private static final String PREFS_NAME = "mmf_notify_history_prefs";
    private static final String KEY_ENABLED = "history_enabled";
    private static final String KEY_HIDE_CONTENT = "history_hide_content";
    private static final String KEY_DEBUG_LOG = "history_debug_log";
    private static final int MAX_TITLE_CHARS = 48;
    private static final int MAX_CONTENT_CHARS = 96;
    private static final int MAX_DEBUG_CHARS = 512;
    private static final long DEDUP_WINDOW_MS = 1500L;
    /** 常驻/进度类「已跳过」记录去重窗口拉长，避免每 1~2 秒的进度刷新挤爆环形配额。 */
    private static final long SKIP_DEDUP_WINDOW_MS = 5 * 60 * 1000L;
    private static final long WITHDRAW_LOOKBACK_MS = 4 * 60 * 60 * 1000L;
    private static final int MAX_REPEAT_COUNT = 999;
    private static final int DEDUP_SCAN_LIMIT = 24;
    private static final long FLUSH_DEBOUNCE_MS = 2500L;
    public static final long FOCUS_COALESCE_WINDOW_MS = 10 * 60 * 1000L;
    public static final long PROGRESS_COALESCE_WINDOW_MS = 10 * 60 * 1000L;
    private static final java.util.regex.Pattern PROGRESS_SPEED_OR_RATIO_PATTERN =
            java.util.regex.Pattern.compile(
                    "(?i)(?:\\d+(?:\\.\\d+)?\\s*(?:[kmgt]?i?b)/s|\\d+(?:\\.\\d+)?\\s*(?:kb|mb|gb|kib|mib|gib)\\s*/\\s*\\d+(?:\\.\\d+)?\\s*(?:kb|mb|gb|kib|mib|gib))"
            );
    private static final java.util.regex.Pattern PROGRESS_ACTION_PATTERN =
            java.util.regex.Pattern.compile(
                    "(?i)(?:已下载|下载中|正在下载|已上传|上传中|正在上传|更新中|正在更新|安装中|正在安装|解压中|正在解压|downloading|uploading|installing|updating)"
            );
    private static final java.util.regex.Pattern PROGRESS_PERCENT_OR_FRACTION_PATTERN =
            java.util.regex.Pattern.compile("(?:\\d+(?:\\.\\d+)?\\s*%|\\b\\d+\\s*/\\s*\\d+\\b)");
    private static final java.util.regex.Pattern PROGRESS_CLEAN_PARENS_PATTERN =
            java.util.regex.Pattern.compile(
                    "[\\(（\\[【][^\\)）\\]】]*(?:已下载|下载中|正在下载|已上传|上传中|正在上传|更新中|正在更新|安装中|正在安装|解压中|正在解压|进度|%|(?i:[kmgt]?i?b/s))[^\\)）\\]】]*[\\)）\\]】]"
            );
    private static final java.util.regex.Pattern PROGRESS_NUMBERS_STRIP_PATTERN =
            java.util.regex.Pattern.compile(
                    "(?i)(?:\\d+(?:\\.\\d+)?\\s*(?:%|(?:[kmgt]?i?b)/s|(?:kb|mb|gb|kib|mib|gib)\\s*/\\s*\\d+(?:\\.\\d+)?\\s*(?:kb|mb|gb|kib|mib|gib))|\\b\\d+\\s*/\\s*\\d+\\b)"
            );
    private static final String PROCESS_TAG = Integer.toHexString(
            System.identityHashCode(NotifyHistoryStore.class) ^ (int) System.nanoTime()
    );

    private final String fileName;
    private final int maxEntries;
    private final Object lock = new Object();
    private final Deque<JSONObject> entries = new ArrayDeque<>();
    /** 仅在内存保存的去重指纹，避免开启隐藏正文时既不能明文落盘又无法准确去重。 */
    private final WeakHashMap<JSONObject, String> matchSignatures = new WeakHashMap<>();
    /** 仅在内存保存的同槽位焦点折叠键（例如超级岛实时进度更新）。 */
    private final WeakHashMap<JSONObject, String> coalesceKeys = new WeakHashMap<>();
    private final AtomicLong seq = new AtomicLong(1L);

    private volatile boolean loaded = false;
    private volatile boolean enabled = true;
    private volatile boolean hideContent = false;
    private volatile boolean debugLog = false;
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
                debugLog = prefs.getBoolean(KEY_DEBUG_LOG, false);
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

    public boolean isDebugLogEnabled(Context context) {
        ensureLoaded(context);
        return debugLog;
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
        recordCoalesced(
                context, channel, direction, pkg, appName, peerId, peerName,
                title, content, transport, status, reason, extra, "", 0L, ""
        );
    }

    public void recordCoalesced(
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
            String extra,
            String coalesceKey,
            long coalesceWindowMs
    ) {
        recordCoalesced(
                context, channel, direction, pkg, appName, peerId, peerName,
                title, content, transport, status, reason, extra, coalesceKey, coalesceWindowMs, ""
        );
    }

    public void recordCoalesced(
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
            String extra,
            String coalesceKey,
            long coalesceWindowMs,
            String debugInfo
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
        String safeCoalesceKey = safeTrim(coalesceKey);
        long effectiveCoalesceWindowMs = coalesceWindowMs;
        // 统一兜底：下载/安装/更新等高频进度通知自动按归一化标题折叠，避免每秒刷屏
        if (safeCoalesceKey.isEmpty() && !STATUS_FAILED.equals(safeStatus) && !STATUS_BLOCKED.equals(safeStatus)) {
            String autoProgressKey = resolveProgressCoalesceKey(
                    "progress:" + safeChannel + ":" + safeDir,
                    safePkg,
                    title,
                    content
            );
            if (!autoProgressKey.isEmpty()) {
                safeCoalesceKey = autoProgressKey;
                effectiveCoalesceWindowMs = Math.max(effectiveCoalesceWindowMs, PROGRESS_COALESCE_WINDOW_MS);
            }
        }
        boolean isAbnormalStatus = STATUS_FAILED.equals(safeStatus)
                || STATUS_BLOCKED.equals(safeStatus)
                || STATUS_SKIPPED.equals(safeStatus)
                || STATUS_DEBUG.equals(safeStatus);
        String safeDebug = (debugLog || isAbnormalStatus)
                ? truncate(safeTrim(debugInfo), MAX_DEBUG_CHARS)
                : "";
        String safeTitle = hideContent ? "" : truncate(safeTrim(title), MAX_TITLE_CHARS);
        String safeContent = hideContent ? "" : truncate(safeTrim(content), MAX_CONTENT_CHARS);

        // 去重比对使用未脱敏的原始文本，避免隐私模式下不同正文被误判为同一条。
        String matchTitle = truncate(safeTrim(title), MAX_TITLE_CHARS);
        String matchContent = truncate(safeTrim(content), MAX_CONTENT_CHARS);
        String skipNormTitle = STATUS_SKIPPED.equals(safeStatus)
                ? normalizeProgressTitle(matchTitle)
                : matchTitle;
        String matchSig = safeChannel + "\u0001" + safeDir + "\u0001" + safePkg + "\u0001"
                + safePeerId + "\u0001" + safeStatus + "\u0001"
                + (STATUS_SKIPPED.equals(safeStatus) ? "" : safeReason) + "\u0001"
                + skipNormTitle + "\u0001"
                + (STATUS_SKIPPED.equals(safeStatus) ? "" : matchContent);

        synchronized (lock) {
            if (!enabled) return;
            int checked = 0;
            JSONObject matchedPrev = null;
            boolean matchedByCoalesce = false;
            long maxLookbackMs = Math.max(SKIP_DEDUP_WINDOW_MS, effectiveCoalesceWindowMs);
            for (JSONObject prev : entries) {
                if (checked++ >= DEDUP_SCAN_LIMIT) break;
                long prevTs = Math.max(prev.optLong("timestampMs", 0L), prev.optLong("lastTimestampMs", 0L));
                long age = now - prevTs;
                if (age > maxLookbackMs) break;
                boolean prevSkipped = STATUS_SKIPPED.equals(prev.optString("status", ""));
                if (!safeCoalesceKey.isEmpty() && effectiveCoalesceWindowMs > 0L && age <= effectiveCoalesceWindowMs) {
                    String prevCk = coalesceKeys.get(prev);
                    if (safeCoalesceKey.equals(prevCk)
                            && safeChannel.equals(prev.optString("channel", ""))
                            && safeDir.equals(prev.optString("direction", ""))
                            && safePkg.equals(prev.optString("packageName", ""))
                            && safePeerId.equals(prev.optString("peerId", ""))
                            && safeStatus.equals(prev.optString("status", ""))) {
                        matchedPrev = prev;
                        matchedByCoalesce = true;
                        break;
                    }
                }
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
                    if (matchedByCoalesce) {
                        if (!safeTitle.isEmpty()) matchedPrev.put("title", safeTitle);
                        if (!safeContent.isEmpty()) matchedPrev.put("content", safeContent);
                        if (!safeReason.isEmpty()) matchedPrev.put("reason", safeReason);
                        if (!safeExtra.isEmpty()) matchedPrev.put("extra", safeExtra);
                        if (!safeTransport.isEmpty()) matchedPrev.put("transport", safeTransport);
                        if (!safePeerName.isEmpty()) matchedPrev.put("peerName", safePeerName);
                        if (!safeDebug.isEmpty()) matchedPrev.put("debugInfo", safeDebug);
                    } else if (!safeDebug.isEmpty() && matchedPrev.optString("debugInfo", "").isEmpty()) {
                        matchedPrev.put("debugInfo", safeDebug);
                    }
                    matchedPrev.put("repeatCount",
                            Math.min(MAX_REPEAT_COUNT, matchedPrev.optInt("repeatCount", 1) + 1));
                    matchedPrev.put("lastTimestampMs", now);
                    entries.remove(matchedPrev);
                    entries.addFirst(matchedPrev);
                    matchSignatures.put(matchedPrev, matchSig);
                    if (!safeCoalesceKey.isEmpty()) {
                        coalesceKeys.put(matchedPrev, safeCoalesceKey);
                    }
                } catch (Throwable ignored) {
                }
                scheduleFlushLocked();
                return;
            }

            try {
                JSONObject item = new JSONObject();
                item.put("id", now + "_" + PROCESS_TAG + "_" + seq.getAndIncrement());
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
                if (!safeDebug.isEmpty()) {
                    item.put("debugInfo", safeDebug);
                }
                entries.addFirst(item);
                matchSignatures.put(item, matchSig);
                if (!safeCoalesceKey.isEmpty()) {
                    coalesceKeys.put(item, safeCoalesceKey);
                }
                while (entries.size() > maxEntries) {
                    JSONObject removed = entries.removeLast();
                    matchSignatures.remove(removed);
                    coalesceKeys.remove(removed);
                }
                scheduleFlushLocked();
            } catch (Throwable ignored) {
            }
        }
    }

    /**
     * 手机端主动关闭/划掉焦点通知后，在对应方向最近活跃记录说明上附加自动撤回标记，
     * 不额外新刷一条记录打扰主列表。
     */
    public void markSlotWithdrawn(Context context, String channel, String pkg, String slotTag, String suffix) {
        markSlotWithdrawn(context, channel, DIR_INCOMING, pkg, slotTag, suffix, "");
    }

    public void markSlotWithdrawn(
            Context context,
            String channel,
            String direction,
            String pkg,
            String slotKey,
            String suffix,
            String debugNote
    ) {
        ensureLoaded(context);
        if (!enabled) return;
        String safeChannel = safeTrim(channel);
        String safeDir = safeTrim(direction);
        if (safeDir.isEmpty()) safeDir = DIR_INCOMING;
        String expectedStatus = DIR_OUTGOING.equals(safeDir) ? STATUS_SENT : STATUS_RECEIVED;
        String safePkg = safeTrim(pkg);
        String safeKey = safeTrim(slotKey);
        String safeSuffix = suffix != null ? suffix : "";
        String safeDebugNote = safeTrim(debugNote);
        if (safePkg.isEmpty() || safeSuffix.isEmpty()) return;

        long now = System.currentTimeMillis();
        synchronized (lock) {
            int checked = 0;
            for (JSONObject item : entries) {
                if (checked++ >= DEDUP_SCAN_LIMIT * 2) break;
                long ts = Math.max(item.optLong("timestampMs", 0L), item.optLong("lastTimestampMs", 0L));
                if (now - ts > WITHDRAW_LOOKBACK_MS) break;
                if (!safeChannel.equals(item.optString("channel", ""))
                        || !safeDir.equals(item.optString("direction", ""))
                        || !expectedStatus.equals(item.optString("status", ""))
                        || !safePkg.equals(item.optString("packageName", ""))) {
                    continue;
                }
                String curReason = item.optString("reason", "");
                String extra = item.optString("extra", "");
                String ck = coalesceKeys.get(item);
                boolean keyMatched = !safeKey.isEmpty() && (safeKey.equals(extra) || safeKey.equals(ck));
                if (!keyMatched) {
                    if (DIR_INCOMING.equals(safeDir) && !safeKey.isEmpty() && !extra.isEmpty()) {
                        continue;
                    }
                    if (!curReason.contains("超级岛") && !curReason.contains("焦点")) {
                        continue;
                    }
                }
                if (!curReason.contains("撤回")) {
                    try {
                        item.put("reason", curReason + safeSuffix);
                        if (debugLog || !item.optString("debugInfo", "").isEmpty()) {
                            String curDbg = item.optString("debugInfo", "");
                            StringBuilder sb = new StringBuilder(curDbg);
                            if (sb.length() > 0) sb.append("; ");
                            sb.append("withdrawn=1; at=").append(now);
                            if (!safeDebugNote.isEmpty()) {
                                sb.append("; ").append(safeDebugNote);
                            }
                            item.put("debugInfo", truncate(sb.toString(), MAX_DEBUG_CHARS));
                        }
                        coalesceKeys.remove(item);
                        scheduleFlushLocked();
                    } catch (Throwable ignored) {
                    }
                }
                break;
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
        out.put("debugLog", debugLog);
        out.put("entries", arr);
        return out;
    }

    public JSONObject deleteEntry(Context context, String entryId) throws Exception {
        ensureLoaded(context);
        String targetId = safeTrim(entryId);
        boolean removed = false;
        if (!targetId.isEmpty()) {
            synchronized (lock) {
                Iterator<JSONObject> it = entries.iterator();
                while (it.hasNext()) {
                    JSONObject item = it.next();
                    if (targetId.equals(item.optString("id", ""))) {
                        it.remove();
                        matchSignatures.remove(item);
                        coalesceKeys.remove(item);
                        removed = true;
                        break;
                    }
                }
                if (removed) {
                    scheduleFlushLocked();
                }
            }
        }
        JSONObject out = new JSONObject();
        out.put("deleted", removed);
        out.put("enabled", enabled);
        out.put("hideContent", hideContent);
        out.put("debugLog", debugLog);
        return out;
    }

    public JSONObject clear(Context context) throws Exception {
        ensureLoaded(context);
        synchronized (lock) {
            entries.clear();
            matchSignatures.clear();
            coalesceKeys.clear();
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
        out.put("debugLog", debugLog);
        return out;
    }

    public JSONObject setConfig(Context context, Boolean newEnabled, Boolean newHideContent) throws Exception {
        return setConfig(context, newEnabled, newHideContent, null);
    }

    public JSONObject setConfig(
            Context context,
            Boolean newEnabled,
            Boolean newHideContent,
            Boolean newDebugLog
    ) throws Exception {
        ensureLoaded(context);
        Context ctx = context != null ? context.getApplicationContext() : appContext;
        synchronized (lock) {
            if (newEnabled != null) {
                enabled = newEnabled;
            }
            if (newHideContent != null) {
                // 隐私开关只影响「之后写入的内容」与「展示/导出时的可见性」，不再回头擦除已有记录：
                // 旧实现会在开启时把所有条目的标题与正文清空并落盘，用户一旦误触就永久丢失历史正文，
                // 关掉开关后列表还会出现既无正文也无占位文案的空洞行。
                hideContent = newHideContent;
            }
            if (newDebugLog != null) {
                debugLog = newDebugLog;
            }
            if (ctx != null) {
                try {
                    ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                            .edit()
                            .putBoolean(KEY_ENABLED, enabled)
                            .putBoolean(KEY_HIDE_CONTENT, hideContent)
                            .putBoolean(KEY_DEBUG_LOG, debugLog)
                            .apply();
                } catch (Throwable ignored) {
                }
            }
        }
        JSONObject out = new JSONObject();
        out.put("enabled", enabled);
        out.put("hideContent", hideContent);
        out.put("debugLog", debugLog);
        return out;
    }

    private void scheduleFlushLocked() {
        if (appContext == null) return;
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

    public static boolean isProgressUpdateText(String title, String content) {
        String t = safeTrim(title);
        String c = safeTrim(content);
        if (t.isEmpty() && c.isEmpty()) return false;
        String combined = t + " " + c;
        if (PROGRESS_SPEED_OR_RATIO_PATTERN.matcher(combined).find()) {
            return true;
        }
        return PROGRESS_ACTION_PATTERN.matcher(combined).find()
                && PROGRESS_PERCENT_OR_FRACTION_PATTERN.matcher(combined).find();
    }

    public static String normalizeProgressTitle(String title) {
        String s = safeTrim(title);
        if (s.isEmpty()) return "";
        s = PROGRESS_CLEAN_PARENS_PATTERN.matcher(s).replaceAll(" ");
        s = PROGRESS_NUMBERS_STRIP_PATTERN.matcher(s).replaceAll(" ");
        s = s.replaceAll("\\s+", " ").trim();
        while (!s.isEmpty()) {
            char last = s.charAt(s.length() - 1);
            if (last == '-' || last == ':' || last == '：' || last == '·') {
                s = s.substring(0, s.length() - 1).trim();
            } else {
                break;
            }
        }
        return s;
    }

    public static String resolveProgressCoalesceKey(
            String scopePrefix,
            String pkg,
            String title,
            String content
    ) {
        if (!isProgressUpdateText(title, content)) return "";
        String normTitle = normalizeProgressTitle(title);
        String base = safeTrim(scopePrefix) + ":" + safeTrim(pkg);
        return normTitle.isEmpty() ? base : (base + ":" + normTitle);
    }

    private static String safeTrim(String s) {
        return s != null ? s.trim() : "";
    }

    private static String truncate(String s, int maxLen) {
        if (s.length() <= maxLen) return s;
        return s.substring(0, maxLen) + "…";
    }
}
