package com.xiaomi.mirror.fix.bridge;

import android.app.Notification;
import android.os.Bundle;
import android.service.notification.StatusBarNotification;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 发送端下载 / 进度类通知时间窗口节流器：
 * - 首条进度立即放行，同一任务在时间窗口内（默认 25 秒）最多同步一次；
 * - 到达 100% / 完成 / 失败 / 暂停等终态时不受窗口限制，立即放行并重置状态；
 * - 超级岛（焦点通知）与验证码通知始终跳过节流。
 */
public final class ProgressNotifyThrottle {

    public static final long DEFAULT_WINDOW_MS = 25_000L;
    private static final int MAX_ENTRIES = 64;

    private static final Pattern TERMINAL_PROGRESS_PATTERN = Pattern.compile(
            "(?i)(?:\\b100(?:\\.0+)?\\s*%|下载完成|已下载完成|安装完成|更新完成|上传完成|解压完成|下载失败|安装失败|更新失败|上传失败|已暂停|已取消|download\\s+complete|completed|failed)"
    );

    private static final ProgressNotifyThrottle MILINK = new ProgressNotifyThrottle(DEFAULT_WINDOW_MS);
    private static final ProgressNotifyThrottle VOICE_ASSIST = new ProgressNotifyThrottle(DEFAULT_WINDOW_MS);

    private final long windowMs;
    private final Object lock = new Object();
    private final Map<String, Long> lastSentAtMs = new LinkedHashMap<String, Long>(32, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
            return size() > MAX_ENTRIES;
        }
    };

    ProgressNotifyThrottle(long windowMs) {
        this.windowMs = Math.max(0L, windowMs);
    }

    public static boolean shouldThrottleMilink(StatusBarNotification sbn) {
        return shouldThrottleSbn(MILINK, sbn);
    }

    public static boolean shouldThrottleVoiceAssist(StatusBarNotification sbn) {
        return shouldThrottleSbn(VOICE_ASSIST, sbn);
    }

    private static boolean shouldThrottleSbn(ProgressNotifyThrottle tracker, StatusBarNotification sbn) {
        if (sbn == null || sbn.getNotification() == null) return false;
        String pkg = sbn.getPackageName();
        if (pkg == null || pkg.trim().isEmpty() || BridgeProtocol.VOICEASSIST_PACKAGE.equals(pkg)) {
            return false;
        }
        String tag = sbn.getTag();
        if (tag != null && (tag.startsWith("nf:") || tag.startsWith("nf_summary:"))) {
            return false;
        }
        Notification n = sbn.getNotification();
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) {
            return false;
        }
        Bundle extras = n.extras;
        boolean hasFocus = FocusIslandSyncHelper.isFocusNotification(sbn);
        boolean hasVerify = extras != null && !isBlank(extras.getString("verify_code"));
        boolean hasSystemProgress = Notification.CATEGORY_PROGRESS.equals(n.category)
                || (extras != null && (extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0) > 0
                || extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)));

        String title = "";
        String content = "";
        if (extras != null) {
            CharSequence t = extras.getCharSequence(Notification.EXTRA_TITLE);
            CharSequence c = extras.getCharSequence(Notification.EXTRA_TEXT);
            if (t != null) title = t.toString();
            if (c != null) content = c.toString();
        }
        return tracker.shouldThrottle(
                pkg,
                title,
                content,
                hasFocus,
                hasVerify,
                hasSystemProgress,
                System.currentTimeMillis()
        );
    }

    boolean shouldThrottle(
            String pkg,
            String title,
            String content,
            boolean hasFocus,
            boolean hasVerifyCode,
            boolean hasSystemProgress,
            long nowMs
    ) {
        if (isBlank(pkg) || hasFocus || hasVerifyCode) {
            return false;
        }
        boolean isProgress = hasSystemProgress || NotifyHistoryStore.isProgressUpdateText(title, content);
        if (!isProgress) {
            return false;
        }
        String normTitle = NotifyHistoryStore.normalizeProgressTitle(title);
        String key = pkg.trim() + "|" + normTitle;

        if (isTerminalProgress(title, content)) {
            synchronized (lock) {
                lastSentAtMs.remove(key);
            }
            return false;
        }

        synchronized (lock) {
            Long prev = lastSentAtMs.get(key);
            if (prev == null || (nowMs - prev) >= windowMs || nowMs < prev) {
                lastSentAtMs.put(key, nowMs);
                return false;
            }
            return true;
        }
    }

    static boolean isTerminalProgress(String title, String content) {
        String combined = (title != null ? title : "") + " " + (content != null ? content : "");
        return !combined.trim().isEmpty() && TERMINAL_PROGRESS_PATTERN.matcher(combined).find();
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }
}
