package com.xiaomi.mirror.fix.bridge;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class NotifyHistoryStoreTest {

    @Test
    public void record_preservesNewestFirstOrderAndEvictsBeyondCapacity() throws Exception {
        NotifyHistoryStore store = new NotifyHistoryStore("test_cap.json", 20);
        for (int i = 0; i < 25; i++) {
            store.record(
                    null,
                    NotifyHistoryStore.CHANNEL_VA,
                    NotifyHistoryStore.DIR_OUTGOING,
                    "com.example.app" + i,
                    "App" + i,
                    "peer1",
                    "Pad",
                    "Title " + i,
                    "Content " + i,
                    NotifyHistoryStore.TRANSPORT_CLOUD,
                    NotifyHistoryStore.STATUS_SENT,
                    "已发送",
                    ""
            );
        }

        JSONObject exported = store.exportJson(null);
        JSONArray entries = exported.getJSONArray("entries");
        assertEquals(20, entries.length());
        assertEquals("com.example.app24", entries.getJSONObject(0).getString("packageName"));
        assertEquals("com.example.app5", entries.getJSONObject(19).getString("packageName"));
    }

    @Test
    public void recordCoalesced_mergesMatchingSlotUpdatesAndBumpsToHead() throws Exception {
        NotifyHistoryStore store = new NotifyHistoryStore("test_coalesce.json", 50);
        store.setConfig(null, null, null, true);
        store.recordCoalesced(
                null,
                NotifyHistoryStore.CHANNEL_VA,
                NotifyHistoryStore.DIR_INCOMING,
                "com.sankuai.meituan",
                "美团",
                "phone1",
                "Phone",
                "骑手已接单",
                "正在前往商家",
                NotifyHistoryStore.TRANSPORT_CLOUD,
                NotifyHistoryStore.STATUS_RECEIVED,
                "超级岛同步",
                "nf:slot1",
                "slot:meituan:1",
                NotifyHistoryStore.FOCUS_COALESCE_WINDOW_MS,
                "step=1"
        );
        store.record(
                null,
                NotifyHistoryStore.CHANNEL_VA,
                NotifyHistoryStore.DIR_INCOMING,
                "com.tencent.mm",
                "微信",
                "phone1",
                "Phone",
                "李四",
                "在吗",
                NotifyHistoryStore.TRANSPORT_CLOUD,
                NotifyHistoryStore.STATUS_RECEIVED,
                "普通通知",
                ""
        );
        store.recordCoalesced(
                null,
                NotifyHistoryStore.CHANNEL_VA,
                NotifyHistoryStore.DIR_INCOMING,
                "com.sankuai.meituan",
                "美团",
                "phone1",
                "Phone",
                "骑手配送中",
                "距您 500 米",
                NotifyHistoryStore.TRANSPORT_CLOUD,
                NotifyHistoryStore.STATUS_RECEIVED,
                "超级岛同步",
                "nf:slot1",
                "slot:meituan:1",
                NotifyHistoryStore.FOCUS_COALESCE_WINDOW_MS,
                "step=2"
        );

        JSONArray entries = store.exportJson(null).getJSONArray("entries");
        assertEquals(2, entries.length());
        JSONObject head = entries.getJSONObject(0);
        assertEquals("com.sankuai.meituan", head.getString("packageName"));
        assertEquals("骑手配送中", head.getString("title"));
        assertEquals("距您 500 米", head.getString("content"));
        assertEquals(2, head.getInt("repeatCount"));
        assertEquals("step=2", head.getString("debugInfo"));
    }

    @Test
    public void markSlotWithdrawn_appendsSuffixOnceAndDoesNotDuplicate() throws Exception {
        NotifyHistoryStore store = new NotifyHistoryStore("test_withdraw.json", 50);
        store.recordCoalesced(
                null,
                NotifyHistoryStore.CHANNEL_VA,
                NotifyHistoryStore.DIR_INCOMING,
                "com.sankuai.meituan",
                "美团",
                "phone1",
                "Phone",
                "已送达",
                "请取餐",
                NotifyHistoryStore.TRANSPORT_CLOUD,
                NotifyHistoryStore.STATUS_RECEIVED,
                "超级岛样式",
                "nf:slot_withdraw",
                "nf:slot_withdraw",
                NotifyHistoryStore.FOCUS_COALESCE_WINDOW_MS,
                ""
        );

        store.markSlotWithdrawn(null, NotifyHistoryStore.CHANNEL_VA, "com.sankuai.meituan", "nf:slot_withdraw", " · 自动撤回");
        store.markSlotWithdrawn(null, NotifyHistoryStore.CHANNEL_VA, "com.sankuai.meituan", "nf:slot_withdraw", " · 自动撤回");

        JSONArray entries = store.exportJson(null).getJSONArray("entries");
        assertEquals(1, entries.length());
        assertEquals("超级岛样式 · 自动撤回", entries.getJSONObject(0).getString("reason"));
    }

    @Test
    public void markSlotWithdrawn_supportsOutgoingFocusAndAppendsDebugNoteOnce() throws Exception {
        NotifyHistoryStore store = new NotifyHistoryStore("test_withdraw_out.json", 50);
        store.setConfig(null, null, null, true);
        store.recordCoalesced(
                null,
                NotifyHistoryStore.CHANNEL_VA,
                NotifyHistoryStore.DIR_OUTGOING,
                "com.sankuai.meituan",
                "美团",
                "pad1",
                "Pad",
                "骑手配送中",
                "预计10分钟送达",
                NotifyHistoryStore.TRANSPORT_NEARBY,
                NotifyHistoryStore.STATUS_SENT,
                "已发出 · 超级岛样式",
                "超级岛样式",
                "focus_out:com.sankuai.meituan:order:123",
                NotifyHistoryStore.FOCUS_COALESCE_WINDOW_MS,
                "focus=native"
        );

        store.markSlotWithdrawn(
                null,
                NotifyHistoryStore.CHANNEL_VA,
                NotifyHistoryStore.DIR_OUTGOING,
                "com.sankuai.meituan",
                "focus_out:com.sankuai.meituan:order:123",
                " · 已同步撤回",
                "rmTargets=1"
        );
        store.markSlotWithdrawn(
                null,
                NotifyHistoryStore.CHANNEL_VA,
                NotifyHistoryStore.DIR_OUTGOING,
                "com.sankuai.meituan",
                "focus_out:com.sankuai.meituan:order:123",
                " · 已同步撤回",
                "rmTargets=1"
        );

        JSONArray entries = store.exportJson(null).getJSONArray("entries");
        assertEquals(1, entries.length());
        JSONObject item = entries.getJSONObject(0);
        assertEquals("已发出 · 超级岛样式 · 已同步撤回", item.getString("reason"));
        String dbg = item.getString("debugInfo");
        assertTrue(dbg.contains("withdrawn=1"));
        assertTrue(dbg.contains("rmTargets=1"));
    }

    @Test
    public void deleteEntry_removesOnlyTargetEntryAndReportsStatus() throws Exception {
        NotifyHistoryStore store = new NotifyHistoryStore("test_del.json", 50);
        store.record(
                null,
                NotifyHistoryStore.CHANNEL_MILINK,
                NotifyHistoryStore.DIR_OUTGOING,
                "pkg.one",
                "One",
                "peer1",
                "Pad",
                "T1",
                "C1",
                NotifyHistoryStore.TRANSPORT_NEARBY,
                NotifyHistoryStore.STATUS_SENT,
                "ok",
                ""
        );
        store.record(
                null,
                NotifyHistoryStore.CHANNEL_MILINK,
                NotifyHistoryStore.DIR_OUTGOING,
                "pkg.two",
                "Two",
                "peer1",
                "Pad",
                "T2",
                "C2",
                NotifyHistoryStore.TRANSPORT_NEARBY,
                NotifyHistoryStore.STATUS_SENT,
                "ok",
                ""
        );

        JSONArray before = store.exportJson(null).getJSONArray("entries");
        assertEquals(2, before.length());
        String firstId = before.getJSONObject(0).getString("id");

        JSONObject delRes = store.deleteEntry(null, firstId);
        assertTrue(delRes.getBoolean("deleted"));
        assertFalse(store.deleteEntry(null, "non_existent_id").getBoolean("deleted"));

        JSONArray after = store.exportJson(null).getJSONArray("entries");
        assertEquals(1, after.length());
        assertEquals("pkg.one", after.getJSONObject(0).getString("packageName"));
    }

    @Test
    public void setConfig_hideContentPreservesOlderRecordsAndAbnormalStatusesKeepDebugInfo() throws Exception {
        NotifyHistoryStore store = new NotifyHistoryStore("test_cfg.json", 50);
        store.record(
                null,
                NotifyHistoryStore.CHANNEL_VA,
                NotifyHistoryStore.DIR_OUTGOING,
                "pkg.old",
                "Old",
                "peer1",
                "Pad",
                "OldTitle",
                "OldBody",
                NotifyHistoryStore.TRANSPORT_CLOUD,
                NotifyHistoryStore.STATUS_SENT,
                "ok",
                ""
        );

        store.setConfig(null, null, true, false);
        store.recordCoalesced(
                null,
                NotifyHistoryStore.CHANNEL_VA,
                NotifyHistoryStore.DIR_OUTGOING,
                "pkg.normal",
                "Normal",
                "peer1",
                "Pad",
                "SecretTitle",
                "SecretBody",
                NotifyHistoryStore.TRANSPORT_CLOUD,
                NotifyHistoryStore.STATUS_SENT,
                "ok",
                "",
                "",
                0L,
                "normal_debug_ignored"
        );
        store.recordCoalesced(
                null,
                NotifyHistoryStore.CHANNEL_VA,
                NotifyHistoryStore.DIR_OUTGOING,
                "pkg.fail",
                "Fail",
                "peer1",
                "Pad",
                "FailTitle",
                "FailBody",
                NotifyHistoryStore.TRANSPORT_CLOUD,
                NotifyHistoryStore.STATUS_FAILED,
                "rpc_err",
                "",
                "",
                0L,
                "stack_trace_hint"
        );

        JSONArray entries = store.exportJson(null).getJSONArray("entries");
        assertEquals(3, entries.length());

        JSONObject failed = entries.getJSONObject(0);
        assertEquals("", failed.getString("title"));
        assertEquals("", failed.getString("content"));
        assertEquals("stack_trace_hint", failed.getString("debugInfo"));

        JSONObject normal = entries.getJSONObject(1);
        assertEquals("", normal.getString("title"));
        assertEquals("", normal.optString("debugInfo", ""));

        JSONObject old = entries.getJSONObject(2);
        assertEquals("OldTitle", old.getString("title"));
        assertEquals("OldBody", old.getString("content"));
    }

    @Test
    public void recordCoalesced_foldsDownloadProgressUpdatesAndKeepsNormalChatSeparate() throws Exception {
        NotifyHistoryStore store = new NotifyHistoryStore("test_download_coalesce.json", 50);
        String[][] samples = new String[][]{
                {"异人之下 (已下载 1.0%)", "0.0MB/1.85GB (0.0MB/s)"},
                {"异人之下 (已下载 1.63%)", "30.81MB/1.85GB (24.2MB/s)"},
                {"异人之下 (已下载 40.52%)", "766.4MB/1.85GB (39.27MB/s)"},
                {"异人之下 (已下载 80.06%)", "1.48GB/1.85GB (39.04MB/s)"}
        };
        for (String[] sample : samples) {
            store.record(
                    null,
                    NotifyHistoryStore.CHANNEL_MILINK,
                    NotifyHistoryStore.DIR_OUTGOING,
                    "com.tencent.mobileqq",
                    "QQ",
                    "pad1",
                    "Pad",
                    sample[0],
                    sample[1],
                    NotifyHistoryStore.TRANSPORT_CLOUD,
                    NotifyHistoryStore.STATUS_SENT,
                    "已通过云端发出",
                    ""
            );
        }
        // 普通群聊通知带数字括号不能被误判为下载进度而折叠
        store.record(
                null,
                NotifyHistoryStore.CHANNEL_MILINK,
                NotifyHistoryStore.DIR_OUTGOING,
                "com.tencent.mobileqq",
                "QQ",
                "pad1",
                "Pad",
                "小橘羊毛日记1(2条新消息)",
                "快手扫码领美团38-18，11点前可领",
                NotifyHistoryStore.TRANSPORT_CLOUD,
                NotifyHistoryStore.STATUS_SENT,
                "已通过云端发出",
                ""
        );
        store.record(
                null,
                NotifyHistoryStore.CHANNEL_MILINK,
                NotifyHistoryStore.DIR_OUTGOING,
                "com.tencent.mobileqq",
                "QQ",
                "pad1",
                "Pad",
                "小橘羊毛日记1",
                "今天优惠50%不要错过",
                NotifyHistoryStore.TRANSPORT_CLOUD,
                NotifyHistoryStore.STATUS_SENT,
                "已通过云端发出",
                ""
        );

        JSONArray entries = store.exportJson(null).getJSONArray("entries");
        assertEquals(3, entries.length());
        JSONObject downloadEntry = entries.getJSONObject(2);
        assertEquals("异人之下 (已下载 80.06%)", downloadEntry.getString("title"));
        assertEquals("1.48GB/1.85GB (39.04MB/s)", downloadEntry.getString("content"));
        assertEquals(4, downloadEntry.getInt("repeatCount"));
    }

    @Test
    public void record_deduplicatesSkippedProgressTitleChanges() throws Exception {
        NotifyHistoryStore store = new NotifyHistoryStore("test_skip_progress.json", 50);
        store.record(
                null,
                NotifyHistoryStore.CHANNEL_MILINK,
                NotifyHistoryStore.DIR_OUTGOING,
                "com.android.browser",
                "浏览器",
                "",
                "",
                "安装包.apk (已下载 12%)",
                "12MB/100MB",
                "",
                NotifyHistoryStore.STATUS_SKIPPED,
                "带进度条的常驻通知已过滤",
                ""
        );
        store.record(
                null,
                NotifyHistoryStore.CHANNEL_MILINK,
                NotifyHistoryStore.DIR_OUTGOING,
                "com.android.browser",
                "浏览器",
                "",
                "",
                "安装包.apk (已下载 68%)",
                "68MB/100MB",
                "",
                NotifyHistoryStore.STATUS_SKIPPED,
                "带进度条的常驻通知已过滤",
                ""
        );

        JSONArray entries = store.exportJson(null).getJSONArray("entries");
        assertEquals(1, entries.length());
        assertEquals(2, entries.getJSONObject(0).getInt("repeatCount"));
    }
}
