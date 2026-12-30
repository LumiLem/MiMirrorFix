package com.xiaomi.mirror.fix.bridge;

import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class FocusIslandSyncHelperTest {

    @Test
    public void computeVoiceAssistForwardTagAndId_areDeterministicAndCollisionResistant() {
        String tag1 = FocusIslandSyncHelper.computeVoiceAssistForwardTag("dev-1", "com.sankuai.meituan", "order_a");
        String tag2 = FocusIslandSyncHelper.computeVoiceAssistForwardTag("dev-1", "com.sankuai.meituan", "order_a");
        String tag3 = FocusIslandSyncHelper.computeVoiceAssistForwardTag("dev-1", "com.sankuai.meituan", "order_b");

        assertTrue(tag1.startsWith("nf:"));
        assertEquals(19, tag1.length()); // "nf:" + 16 hex chars
        assertEquals(tag1, tag2);
        assertNotEquals(tag1, tag3);

        int id1 = FocusIslandSyncHelper.computeVoiceAssistForwardId(tag1, 1024);
        int id2 = FocusIslandSyncHelper.computeVoiceAssistForwardId(tag1, 1024);
        assertEquals((tag1 + "|1024").hashCode(), id1);
        assertEquals(id1, id2);
    }

    @Test
    public void extractFocusOrderId_readsRootV2VoipAndIgnoresMalformed() {
        assertEquals("ORD-1", FocusIslandSyncHelper.extractFocusOrderId("{\"orderId\":\"ORD-1\"}"));
        assertEquals("ORD-2", FocusIslandSyncHelper.extractFocusOrderId("{\"param_v2\":{\"orderId\":\"ORD-2\"}}"));
        assertEquals("ORD-3", FocusIslandSyncHelper.extractFocusOrderId("{\"param_voip_v2\":{\"orderId\":\"ORD-3\"}}"));
        assertEquals("", FocusIslandSyncHelper.extractFocusOrderId("{not-json"));
        assertEquals("", FocusIslandSyncHelper.extractFocusOrderId("{\"scene\":\"foodDelivery\"}"));
    }

    @Test
    public void sanitizeFocusParamJson_stripsLocalActionsAndFillsFallbacks() throws Exception {
        String v2Raw = new JSONObject()
                .put("enableFloat", false)
                .put("filterWhenNoPermission", true)
                .put("actions", new org.json.JSONArray().put("btn1"))
                .put("param_v2", new JSONObject()
                        .put("filterWhenNoPermission", true)
                        .put("enableFloat", false)
                        .put("action", "miui.focus.action_local")
                        .put("chatInfo", new JSONObject().put("title", "群聊"))
                        .put("param_island", new JSONObject()
                                .put("dismissIsland", true)
                                .put("bigIslandArea", new JSONObject()
                                        .put("picInfo", new JSONObject().put("type", 1).put("pic", "")))))
                .toString();

        String cleanedV2 = FocusIslandSyncHelper.sanitizeFocusParamJson(v2Raw, "com.tencent.mm");
        assertNotNull(cleanedV2);
        JSONObject v2Obj = new JSONObject(cleanedV2);
        assertFalse(v2Obj.has("actions"));
        assertTrue(v2Obj.getBoolean("enableFloat"));
        assertFalse(v2Obj.getBoolean("filterWhenNoPermission"));

        JSONObject innerV2 = v2Obj.getJSONObject("param_v2");
        assertFalse(innerV2.has("action"));
        assertTrue(innerV2.getBoolean("enableFloat"));
        assertFalse(innerV2.getBoolean("filterWhenNoPermission"));
        assertEquals("com.tencent.mm", innerV2.getJSONObject("chatInfo").getString("appIconPkg"));

        JSONObject island = innerV2.getJSONObject("param_island");
        assertFalse(island.getBoolean("dismissIsland"));
        assertEquals("miui.focus.pic_app_ic", island.getJSONObject("bigIslandArea").getJSONObject("picInfo").getString("pic"));
        assertEquals("miui.focus.pic_app_ic", island.getJSONObject("smallIslandArea").getJSONObject("picInfo").getString("pic"));

        String v1Raw = new JSONObject()
                .put("scene", "foodDelivery")
                .put("actionIntent", "intent://local")
                .toString();
        String cleanedV1 = FocusIslandSyncHelper.sanitizeFocusParamJson(v1Raw, "com.sankuai.meituan");
        assertNotNull(cleanedV1);
        JSONObject v1Obj = new JSONObject(cleanedV1);
        assertFalse(v1Obj.has("actionIntent"));
        assertEquals("miui.focus.pic_app_ic", v1Obj.getString("tickerPic"));
        assertEquals("miui.focus.pic_app_ic", v1Obj.getString("profilePicture"));
        assertTrue(v1Obj.getBoolean("mmfAutoProfile"));

        assertNull(FocusIslandSyncHelper.sanitizeFocusParamJson("{}", "com.example"));
    }

    @Test
    public void trimPicsToFit_prefersKeepingEssentialIconsAndBadges() throws Exception {
        StringBuilder bigBanner = new StringBuilder();
        StringBuilder smallIcon = new StringBuilder();
        for (int i = 0; i < 400; i++) bigBanner.append('B');
        for (int i = 0; i < 120; i++) smallIcon.append('I');

        JSONObject pics = new JSONObject()
                .put("miui.focus.pic_app_ic", smallIcon.toString())
                .put("miui.focus.pic_banner_bg", bigBanner.toString());
        JSONObject root = new JSONObject()
                .put("param", "{}")
                .put("pics", pics);

        int targetLimit = 220;
        boolean trimmed = FocusIslandSyncHelper.trimPicsToFit(root, targetLimit);
        assertTrue(trimmed);
        assertTrue(root.toString().length() <= targetLimit);
        assertTrue(root.getJSONObject("pics").has("miui.focus.pic_app_ic"));
        assertFalse(root.getJSONObject("pics").has("miui.focus.pic_banner_bg"));
    }

    @Test
    public void summarizeFocusStyle_reportsProtocolModulesAndDegradationWithoutLeakingText() throws Exception {
        String v2Json = new JSONObject()
                .put("param_v2", new JSONObject()
                        .put("business", "foodDelivery")
                        .put("baseInfo", new JSONObject().put("title", "绝密外卖标题"))
                        .put("progressInfo", new JSONObject().put("progress", 50))
                        .put("param_island", new JSONObject()
                                .put("bigIslandArea", new JSONObject())
                                .put("smallIslandArea", new JSONObject())))
                .toString();
        String v2Summary = FocusIslandSyncHelper.summarizeFocusStyle(v2Json, 4, false, false, false);
        assertTrue(v2Summary.startsWith("v2/foodDelivery["));
        assertTrue(v2Summary.contains("island=big+small"));
        assertTrue(v2Summary.contains("mod=base+progress"));
        assertTrue(v2Summary.contains("pics=4"));
        assertFalse(v2Summary.contains("绝密外卖标题"));

        String v1Json = new JSONObject()
                .put("scene", "templateRevertProgressScene")
                .put("mmfAutoProfile", true)
                .put("ticker", "隐私摘要")
                .toString();
        String v1Summary = FocusIslandSyncHelper.summarizeFocusStyle(v1Json, 2, false, true, false);
        assertTrue(v1Summary.startsWith("v1/templateRevertProgressScene["));
        assertTrue(v1Summary.contains("island=none"));
        assertTrue(v1Summary.contains("mod=ticker"));
        assertTrue(v1Summary.contains("autoProfile=1"));
        assertTrue(v1Summary.contains("trimmed=1"));
        assertFalse(v1Summary.contains("隐私摘要"));

        assertEquals("fallback(rv)[pics=1]",
                FocusIslandSyncHelper.summarizeFocusStyle(null, 1, true, false, false));
        assertEquals("fallback(oversize)[pics=0]",
                FocusIslandSyncHelper.summarizeFocusStyle(v2Json, 0, false, true, true));
    }

    @Test
    public void extractOrigEnableFloat_readsV2VoipRootAndHandlesAbsentOrMalformed() throws Exception {
        String v2Wins = new JSONObject()
                .put("enableFloat", true)
                .put("param_v2", new JSONObject().put("enableFloat", false))
                .toString();
        assertEquals(Boolean.FALSE, FocusIslandSyncHelper.extractOrigEnableFloat(v2Wins));

        String voipJson = new JSONObject()
                .put("param_voip_v2", new JSONObject().put("enableFloat", true))
                .toString();
        assertEquals(Boolean.TRUE, FocusIslandSyncHelper.extractOrigEnableFloat(voipJson));

        String rootOnly = new JSONObject()
                .put("enableFloat", false)
                .toString();
        assertEquals(Boolean.FALSE, FocusIslandSyncHelper.extractOrigEnableFloat(rootOnly));

        assertNull(FocusIslandSyncHelper.extractOrigEnableFloat("{\"param_v2\":{\"business\":\"stopwatch\"}}"));
        assertNull(FocusIslandSyncHelper.extractOrigEnableFloat("{not-json"));
        assertNull(FocusIslandSyncHelper.extractOrigEnableFloat(""));
        assertNull(FocusIslandSyncHelper.extractOrigEnableFloat(null));
    }
}
