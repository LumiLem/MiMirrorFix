package com.xiaomi.mirror.fix.bridge;

import android.app.Notification;
import android.os.Bundle;
import android.service.notification.StatusBarNotification;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 发送端高频进度与同槽位突发刷屏通知节流器：
 * 1. 明确进度特征（系统进度条 / 网速 / 百分比下载等）：首条放行，25 秒内同任务节流，到达 100%/完成/失败等终态立即放行；
 * 2. 同槽位突发刷屏兜底：同一通知槽位（sbn.getKey）在 4 秒内连续更新 >= 3 次，自动进入 12 秒节流窗口；
 * 3. 超级岛（焦点通知）、验证码以及时钟/计时器/秒表/闹钟类实时通知始终豁免，不受节流影响。
 */
public final class ProgressNotifyThrottle {

    public static final long DEFAULT_WINDOW_MS = 25_000L;
    public static final long BURST_DETECT_WINDOW_MS = 4_000L;
    public static final int BURST_TRIGGER_COUNT = 3;
    public static final long BURST_THROTTLE_WINDOW_MS = 12_000L;
    private static final int MAX_ENTRIES = 64;

    private static final Pattern TERMINAL_PROGRESS_PATTERN = Pattern.compile(
            "(?i)(?:\\b100(?:\\.0+)?\\s*%|下载完成|已下载完成|安装完成|更新完成|上传完成|解压完成|下载失败|安装失败|更新失败|上传失败|已暂停|已取消|download\\s+complete|completed|failed)"
    );

    private static final ProgressNotifyThrottle MILINK =
            new ProgressNotifyThrottle(DEFAULT_WINDOW_MS, BURST_DETECT_WINDOW_MS, BURST_TRIGGER_COUNT, BURST_THROTTLE_WINDOW_MS);
    private static final ProgressNotifyThrottle VOICE_ASSIST =
            new ProgressNotifyThrottle(DEFAULT_WINDOW_MS, BURST_DETECT_WINDOW_MS, BURST_TRIGGER_COUNT, BURST_THROTTLE_WINDOW_MS);

    private static final class SlotState {
        long lastSentAtMs = -1L;
        long burstWindowStartMs = -1L;
        int burstHits = 0;
        long burstThrottledUntilMs = -1L;
    }

    private final long progressWindowMs;
    private final long burstDetectWindowMs;
    private final int burstTriggerCount;
    private final long burstThrottleWindowMs;
    private final Object lock = new Object();
    private final Map<String, SlotState> slotStates = new LinkedHashMap<String, SlotState>(32, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, SlotState> eldest) {
            return size() > MAX_ENTRIES;
        }
    };

    ProgressNotifyThrottle(long progressWindowMs) {
        this(progressWindowMs, BURST_DETECT_WINDOW_MS, BURST_TRIGGER_COUNT, BURST_THROTTLE_WINDOW_MS);
    }

    ProgressNotifyThrottle(
            long progressWindowMs,
            long burstDetectWindowMs,
            int burstTriggerCount,
            long burstThrottleWindowMs
    ) {
        this.progressWindowMs = Math.max(0L, progressWindowMs);
        this.burstDetectWindowMs = Math.max(500L, burstDetectWindowMs);
        this.burstTriggerCount = Math.max(2, burstTriggerCount);
        this.burstThrottleWindowMs = Math.max(0L, burstThrottleWindowMs);
    }

    public static boolean isEnabled() {
        return FeatureConfig.isEnabled(
                FeatureConfig.KEY_THROTTLE_BURST_PROGRESS,
                FeatureConfig.getDefaultValue(FeatureConfig.KEY_THROTTLE_BURST_PROGRESS)
        );
    }

    public static boolean shouldThrottleMilink(StatusBarNotification sbn) {
        return isEnabled() && shouldThrottleSbn(MILINK, sbn);
    }

    public static boolean shouldThrottleVoiceAssist(StatusBarNotification sbn) {
        return isEnabled() && shouldThrottleSbn(VOICE_ASSIST, sbn);
    }

    public static boolean isClockOrTimerPackage(String pkg) {
        if (isBlank(pkg)) {
            return false;
        }
        String norm = pkg.trim().toLowerCase(Locale.ROOT);
        return "com.android.deskclock".equals(norm)
                || "com.miui.clock".equals(norm)
                || "com.google.android.deskclock".equals(norm)
                || norm.endsWith(".deskclock")
                || norm.endsWith(".clock");
    }

    public static boolean isTimedOrAlarmNotification(StatusBarNotification sbn) {
        if (sbn == null || sbn.getNotification() == null) {
            return false;
        }
        if (isClockOrTimerPackage(sbn.getPackageName())) {
            return true;
        }
        Notification n = sbn.getNotification();
        if (Notification.CATEGORY_ALARM.equals(n.category)
                || Notification.CATEGORY_CALL.equals(n.category)
                || "stopwatch".equals(n.category)) {
            return true;
        }
        Bundle extras = n.extras;
        return extras != null && (extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)
                || extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false));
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
        boolean isTimedOrAlarm = isTimedOrAlarmNotification(sbn);
        if (hasFocus || hasVerify || isTimedOrAlarm) {
            return false;
        }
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
        String rawSlotKey = sbn.getKey();
        if (isBlank(rawSlotKey)) {
            rawSlotKey = pkg.trim() + "#" + sbn.getId() + "#" + (tag != null ? tag : "");
        }
        return tracker.shouldThrottle(
                pkg,
                rawSlotKey,
                title,
                content,
                hasFocus,
                hasVerify,
                hasSystemProgress,
                isTimedOrAlarm,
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
        return shouldThrottle(pkg, "", title, content, hasFocus, hasVerifyCode, hasSystemProgress, false, nowMs);
    }

    boolean shouldThrottle(
            String pkg,
            String rawSlotKey,
            String title,
            String content,
            boolean hasFocus,
            boolean hasVerifyCode,
            boolean hasSystemProgress,
            long nowMs
    ) {
        return shouldThrottle(
                pkg, rawSlotKey, title, content, hasFocus, hasVerifyCode, hasSystemProgress, false, nowMs
        );
    }

    boolean shouldThrottle(
            String pkg,
            String rawSlotKey,
            String title,
            String content,
            boolean hasFocus,
            boolean hasVerifyCode,
            boolean hasSystemProgress,
            boolean isTimedOrAlarm,
            long nowMs
    ) {
        if (isBlank(pkg) || hasFocus || hasVerifyCode || isTimedOrAlarm || isClockOrTimerPackage(pkg)) {
            return false;
        }
        boolean isExplicitProgress = hasSystemProgress || NotifyHistoryStore.isProgressUpdateText(title, content);
        String normTitle = isExplicitProgress ? NotifyHistoryStore.normalizeProgressTitle(title) : "";
        String progressKey = pkg.trim() + "|" + normTitle;
        String slotKey = !isBlank(rawSlotKey) ? ("slot:" + rawSlotKey.trim()) : progressKey;

        if (isExplicitProgress && isTerminalProgress(title, content)) {
            synchronized (lock) {
                slotStates.remove(progressKey);
                slotStates.remove(slotKey);
            }
            return false;
        }

        synchronized (lock) {
            // 1. 明确进度通知：按归一化任务键执行 25 秒窗口节流
            if (isExplicitProgress) {
                SlotState state = getOrCreateStateLocked(progressKey);
                if (state.lastSentAtMs < 0L
                        || (nowMs - state.lastSentAtMs) >= progressWindowMs
                        || nowMs < state.lastSentAtMs) {
                    state.lastSentAtMs = nowMs;
                    return false;
                }
                return true;
            }

            // 2. 非明确进度文案：按同通知槽位检测 4 秒内 >= 3 次突发刷屏，触发 12 秒节流
            SlotState slotState = getOrCreateStateLocked(slotKey);
            if (slotState.burstThrottledUntilMs > 0L && nowMs < slotState.burstThrottledUntilMs) {
                return true;
            }
            if (slotState.burstThrottledUntilMs > 0L && nowMs >= slotState.burstThrottledUntilMs) {
                slotState.burstThrottledUntilMs = -1L;
                slotState.burstWindowStartMs = nowMs;
                slotState.burstHits = 1;
                return false;
            }
            if (slotState.burstWindowStartMs < 0L
                    || nowMs < slotState.burstWindowStartMs
                    || (nowMs - slotState.burstWindowStartMs) > burstDetectWindowMs) {
                slotState.burstWindowStartMs = nowMs;
                slotState.burstHits = 1;
                return false;
            }
            slotState.burstHits++;
            if (slotState.burstHits >= burstTriggerCount && burstThrottleWindowMs > 0L) {
                slotState.burstThrottledUntilMs = nowMs + burstThrottleWindowMs;
                return true;
            }
            return false;
        }
    }

    private SlotState getOrCreateStateLocked(String key) {
        SlotState state = slotStates.get(key);
        if (state == null) {
            state = new SlotState();
            slotStates.put(key, state);
        }
        return state;
    }

    static boolean isTerminalProgress(String title, String content) {
        String combined = (title != null ? title : "") + " " + (content != null ? content : "");
        return !combined.trim().isEmpty() && TERMINAL_PROGRESS_PATTERN.matcher(combined).find();
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }
}
