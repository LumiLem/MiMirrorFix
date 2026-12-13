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
}
