package com.xiaomi.mirror.fix.bridge;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ProgressNotifyThrottleTest {

    @Test
    public void shouldThrottle_allowsFirstAndTerminal_throttlesIntermediateUpdates() {
        ProgressNotifyThrottle throttle = new ProgressNotifyThrottle(25_000L);
        long t0 = 1_000_000L;

        // 首条 1% 立即放行
        assertFalse(throttle.shouldThrottle(
                "com.tencent.mobileqq",
                "异人之下 (已下载 1.0%)",
                "0.0MB/1.85GB (0.0MB/s)",
                false, false, false, t0
        ));

        // 1~24 秒内的中间进度被节流
        assertTrue(throttle.shouldThrottle(
                "com.tencent.mobileqq",
                "异人之下 (已下载 40.52%)",
                "766.4MB/1.85GB (39.27MB/s)",
                false, false, false, t0 + 10_000L
        ));
        assertTrue(throttle.shouldThrottle(
                "com.tencent.mobileqq",
                "异人之下 (已下载 80.06%)",
                "1.48GB/1.85GB (39.04MB/s)",
                false, false, false, t0 + 24_000L
        ));

        // 超过 25 秒窗口后放行一次
        assertFalse(throttle.shouldThrottle(
                "com.tencent.mobileqq",
                "异人之下 (已下载 85.10%)",
                "1.57GB/1.85GB (38.0MB/s)",
                false, false, false, t0 + 25_000L
        ));

        // 100% 完成立即放行（即使在窗口内），并重置状态
        assertFalse(throttle.shouldThrottle(
                "com.tencent.mobileqq",
                "异人之下 (已下载 100%)",
                "1.85GB/1.85GB",
                false, false, false, t0 + 26_000L
        ));

        // 新一轮下载的首条立即放行
        assertFalse(throttle.shouldThrottle(
                "com.tencent.mobileqq",
                "异人之下 (已下载 1.0%)",
                "0.0MB/1.85GB (0.0MB/s)",
                false, false, false, t0 + 27_000L
        ));
    }

    @Test
    public void shouldThrottle_neverThrottlesFocusVerifyCodeOrNormalChat() {
        ProgressNotifyThrottle throttle = new ProgressNotifyThrottle(25_000L);
        long t0 = 2_000_000L;

        // 超级岛实时进度不节流
        assertFalse(throttle.shouldThrottle(
                "com.sankuai.meituan",
                "骑手配送中 40%",
                "距您 500 米",
                true, false, true, t0
        ));
        assertFalse(throttle.shouldThrottle(
                "com.sankuai.meituan",
                "骑手配送中 50%",
                "距您 300 米",
                true, false, true, t0 + 1_000L
        ));

        // 验证码不节流
        assertFalse(throttle.shouldThrottle(
                "com.android.mms",
                "验证码",
                "您的验证码 123456",
                false, true, false, t0
        ));
        assertFalse(throttle.shouldThrottle(
                "com.android.mms",
                "验证码",
                "您的验证码 654321",
                false, true, false, t0 + 500L
        ));

        // 普通群聊不节流
        assertFalse(throttle.shouldThrottle(
                "com.tencent.mobileqq",
                "小橘羊毛日记1(2条新消息)",
                "今天优惠50%不要错过",
                false, false, false, t0
        ));
        assertFalse(throttle.shouldThrottle(
                "com.tencent.mobileqq",
                "小橘羊毛日记1(3条新消息)",
                "快手扫码领美团38-18",
                false, false, false, t0 + 500L
        ));
    }

    @Test
    public void shouldThrottle_detectsSameSlotBurstWithoutProgressKeywords_andRecovers() {
        ProgressNotifyThrottle throttle = new ProgressNotifyThrottle(25_000L, 4_000L, 3, 12_000L);
        long t0 = 3_000_000L;
        String slot = "0|com.example.sync|101|sync|10001";

        // 4 秒内前 2 次放行，第 3 次触发同槽位突发节流
        assertFalse(throttle.shouldThrottle(
                "com.example.sync", slot, "正在同步相册", "项目 A", false, false, false, t0));
        assertFalse(throttle.shouldThrottle(
                "com.example.sync", slot, "正在同步相册", "项目 B", false, false, false, t0 + 800L));
        assertTrue(throttle.shouldThrottle(
                "com.example.sync", slot, "正在同步相册", "项目 C", false, false, false, t0 + 1_600L));
        assertTrue(throttle.shouldThrottle(
                "com.example.sync", slot, "正在同步相册", "项目 D", false, false, false, t0 + 5_000L));

        // 不同槽位不受影响
        assertFalse(throttle.shouldThrottle(
                "com.example.sync", "0|com.example.sync|202|chat|10001", "好友消息", "你好", false, false, false, t0 + 1_700L));

        // 12 秒突发节流窗口结束后恢复正常放行
        assertFalse(throttle.shouldThrottle(
                "com.example.sync", slot, "正在同步相册", "项目 E", false, false, false, t0 + 14_000L));
    }

    @Test
    public void shouldThrottle_neverThrottlesClockOrTimerAppsEvenOnPerSecondBurst() {
        ProgressNotifyThrottle throttle = new ProgressNotifyThrottle(25_000L, 4_000L, 3, 12_000L);
        long t0 = 4_000_000L;
        String[] clockPkgs = new String[]{
                "com.android.deskclock",
                "com.miui.clock",
                "com.vendor.deskclock"
        };
        for (String pkg : clockPkgs) {
            String slot = "0|" + pkg + "|1|timer|1000";
            for (int i = 0; i < 5; i++) {
                assertFalse(throttle.shouldThrottle(
                        pkg, slot, "计时器", "00:0" + (5 - i), false, false, false, t0 + i * 1_000L));
                assertFalse(throttle.shouldThrottle(
                        pkg, slot, "计时器 50%", "00:0" + (5 - i), false, false, true, t0 + i * 1_000L));
            }
        }
    }

    @Test
    public void shouldThrottle_neverThrottlesChronometerOrAlarmFlag() {
        ProgressNotifyThrottle throttle = new ProgressNotifyThrottle(25_000L, 4_000L, 3, 12_000L);
        long t0 = 5_000_000L;
        String slot = "0|com.thirdparty.pomodoro|9|timer|10086";
        for (int i = 0; i < 5; i++) {
            assertFalse(throttle.shouldThrottle(
                    "com.thirdparty.pomodoro",
                    slot,
                    "番茄钟计时中 50%",
                    "剩余 00:0" + (5 - i),
                    false,
                    false,
                    true,
                    true,
                    t0 + i * 1_000L
            ));
        }
    }
}
