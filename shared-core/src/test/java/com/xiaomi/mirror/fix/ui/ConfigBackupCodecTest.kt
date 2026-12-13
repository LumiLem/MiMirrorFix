package com.xiaomi.mirror.fix.ui

import com.xiaomi.mirror.fix.bridge.FeatureConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigBackupCodecTest {

    @Test
    fun serializeAndParse_roundTripsAllSections() {
        val original = ConfigBackupPayload(
            version = 1,
            exportedAtMs = 1797200000000L,
            deviceModel = "Xiaomi 14",
            moduleVersion = "v2.0 (6)",
            features = mapOf(
                FeatureConfig.KEY_FORWARD_FOCUS_ISLAND to true,
                FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY to false
            ),
            ui = BackupUiSettings(
                solutionMode = "both",
                updateChannel = "beta",
                autoCheckUpdate = false,
                historyEnabled = true,
                historyHideContent = true,
                historyDebugLog = false,
                historyRetention = "90d",
                appearance = BackupAppearanceData(
                    baseMode = "dark",
                    monetEnabled = true,
                    accentPreset = "blue",
                    customSeedArgb = 0xFF112233L,
                    paletteStyle = "vibrant",
                    useSpec2025 = false,
                    pureBlack = true,
                    glassEffectsEnabled = false,
                    barStyle = "classic",
                    squircleEnabled = false,
                    scrollEndHapticEnabled = false,
                    pageUserScrollEnabled = false,
                    predictiveBackEnabled = false,
                    navigationTransitionStyle = "aosp",
                    swipeDismissEnabled = false,
                    pagerInterceptionMode = "Disabled",
                    densityScale = 0.9f
                )
            ),
            blockedIncomingPackages = listOf("com.example.spam", "com.example.ads"),
            forwardRules = listOf(
                ForwardRuleInfo(
                    ruleId = "r1",
                    status = "active",
                    paused = true,
                    sourceId = "phone1",
                    sourceName = "Phone",
                    targetId = "pad1",
                    targetName = "Pad",
                    ruleText = "微信、QQ 转发",
                    andGroups = listOf(
                        AndGroupModel(
                            branches = listOf(
                                listOf(ConditionModel(field = "pkg", op = "eq", value = "com.tencent.mm")),
                                listOf(ConditionModel(field = "pkg", op = "eq", value = "com.tencent.mobileqq"))
                            )
                        )
                    )
                )
            )
        )

        val json = ConfigBackupCodec.serialize(original)
        val parsed = ConfigBackupCodec.parse(json)
        assertTrue(parsed is ConfigBackupParseResult.Ok)
        val payload = (parsed as ConfigBackupParseResult.Ok).payload

        assertEquals(original.deviceModel, payload.deviceModel)
        assertEquals(original.features, payload.features)
        assertEquals("both", payload.ui?.solutionMode)
        assertEquals("90d", payload.ui?.historyRetention)
        assertEquals(true, payload.ui?.historyHideContent)
        assertEquals("dark", payload.ui?.appearance?.baseMode)
        assertEquals(0.9f, payload.ui?.appearance?.densityScale ?: 0f, 0.001f)
        assertEquals(original.blockedIncomingPackages, payload.blockedIncomingPackages)
        assertEquals(1, payload.forwardRules?.size)
        assertEquals("微信、QQ 转发", payload.forwardRules?.first()?.ruleText)
        assertEquals(2, payload.forwardRules?.first()?.andGroups?.first()?.branches?.size)
        assertTrue(payload.forwardRules?.first()?.paused == true)

        val summary = ConfigBackupCodec.summarize(payload)
        assertEquals(2, summary.featureCount)
        assertTrue(summary.hasUiSettings)
        assertTrue(summary.hasAppearance)
        assertEquals(1, summary.forwardRuleCount)
        assertEquals(2, summary.blockedPackageCount)
    }

    @Test
    fun parse_ignoresUnknownFeaturesAndHandlesPartialPayload() {
        val partialJson = """
            {
              "app": "MiMirrorFix",
              "version": 1,
              "features": {
                "forward_focus_island": false,
                "unknown_future_switch": true
              }
            }
        """.trimIndent()

        val result = ConfigBackupCodec.parse(partialJson)
        assertTrue(result is ConfigBackupParseResult.Ok)
        val payload = (result as ConfigBackupParseResult.Ok).payload
        assertEquals(mapOf(FeatureConfig.KEY_FORWARD_FOCUS_ISLAND to false), payload.features)
        assertNull(payload.ui)
        assertNull(payload.forwardRules)
        assertNull(payload.blockedIncomingPackages)
    }

    @Test
    fun parse_rejectsInvalidOrUnrelatedJson() {
        assertTrue(ConfigBackupCodec.parse("") is ConfigBackupParseResult.Error)
        assertTrue(ConfigBackupCodec.parse("{broken") is ConfigBackupParseResult.Error)
        assertTrue(ConfigBackupCodec.parse("{\"foo\":\"bar\"}") is ConfigBackupParseResult.Error)
        assertTrue(
            ConfigBackupCodec.parse("{\"app\":\"OtherApp\",\"features\":{}}") is ConfigBackupParseResult.Error
        )
    }

    @Test
    fun buildUpsertRulePayload_rebindsSourceAndTargetAndPreservesAndGroups() {
        val rule = ForwardRuleInfo(
            ruleId = "old_1",
            status = "active",
            paused = false,
            sourceId = "old_phone",
            sourceName = "OldPhone",
            targetId = "old_pad",
            targetName = "OldPad",
            ruleText = "外卖进度",
            andGroups = listOf(
                AndGroupModel(
                    branches = listOf(
                        listOf(ConditionModel("pkg", "eq", "com.sankuai.meituan"))
                    )
                )
            )
        )

        val req = ConfigBackupCodec.buildUpsertRulePayload(
            rule = rule,
            localDeviceId = "new_phone",
            localDeviceName = "NewPhone",
            resolvedTargetId = "new_pad",
            resolvedTargetName = "NewPad",
            oldRuleId = "existing_9"
        )

        assertEquals("new_phone", req.getString("sourceDeviceId"))
        assertEquals("NewPhone", req.getString("sourceDeviceName"))
        assertEquals("new_pad", req.getString("targetDeviceId"))
        assertEquals("NewPad", req.getString("targetDeviceName"))
        assertEquals("existing_9", req.getString("oldRuleId"))
        assertEquals("外卖进度", req.getString("ruleText"))
        assertFalse(req.getBoolean("paused"))
        val groups = req.getJSONArray("andGroups")
        assertEquals(1, groups.length())
        val cond = groups.getJSONObject(0)
            .getJSONArray("branches").getJSONArray(0)
            .getJSONObject(0)
        assertEquals("com.sankuai.meituan", cond.getString("value"))
    }
}
