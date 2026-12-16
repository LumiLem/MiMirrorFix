package com.xiaomi.mirror.fix.bridge;

import org.junit.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class VoiceAssistFocusRemovalHelperTest {

    @Test
    public void serializeAndDeserializeSentFocusRecords_preservesOrderIdUpdatesAndPrunesExpired() {
        long now = 100_000_000L;
        Map<String, VoiceAssistFocusRemovalHelper.SentFocusRecord> records = new LinkedHashMap<>();

        VoiceAssistFocusRemovalHelper.SentFocusRecord active =
                new VoiceAssistFocusRemovalHelper.SentFocusRecord(
                        "0|com.sankuai.meituan|100|tag|10001",
                        "com.sankuai.meituan",
                        "tag",
                        100,
                        "src-dev",
                        "Phone",
                        "ORD-888",
                        now - 5_000L
                );
        active.addOrUpdateTarget("pad-1", 3);
        active.addOrUpdateTarget("pad-1", 2);
        active.addOrUpdateTarget("pc-1", 1);
        records.put(active.notifKey, active);

        VoiceAssistFocusRemovalHelper.SentFocusRecord expired =
                new VoiceAssistFocusRemovalHelper.SentFocusRecord(
                        "0|com.expired.app|1|t|10002",
                        "com.expired.app",
                        "t",
                        1,
                        "src-dev",
                        "Phone",
                        "ORD-OLD",
                        now - (25 * 60 * 60_000L)
                );
        expired.addOrUpdateTarget("pad-1", 3);
        records.put(expired.notifKey, expired);

        String json = VoiceAssistFocusRemovalHelper.serializeSentFocusRecords(records, now);
        Map<String, VoiceAssistFocusRemovalHelper.SentFocusRecord> restored =
                VoiceAssistFocusRemovalHelper.deserializeSentFocusRecords(json, now);

        assertEquals(1, restored.size());
        assertFalse(restored.containsKey(expired.notifKey));
        VoiceAssistFocusRemovalHelper.SentFocusRecord r = restored.get(active.notifKey);
        assertNotNull(r);
        assertEquals("com.sankuai.meituan", r.pkg);
        assertEquals(100, r.srcId);
        assertEquals("ORD-888", r.orderId);
        assertEquals(2, r.targets.size());
        assertEquals("pad-1", r.targets.get(0).deviceId);
        assertEquals(2, r.targets.get(0).channel);
        assertEquals("pc-1", r.targets.get(1).deviceId);
        assertEquals(1, r.targets.get(1).channel);
        assertTrue(json.contains("ORD-888"));
    }
}
