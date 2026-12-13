package com.xiaomi.mirror.fix.ui

import com.xiaomi.mirror.fix.bridge.FeatureConfig
import org.json.JSONArray
import org.json.JSONObject

data class BackupAppearanceData(
    val baseMode: String,
    val monetEnabled: Boolean,
    val accentPreset: String,
    val customSeedArgb: Long,
    val paletteStyle: String,
    val useSpec2025: Boolean,
    val pureBlack: Boolean,
    val glassEffectsEnabled: Boolean,
    val barStyle: String,
    val squircleEnabled: Boolean,
    val scrollEndHapticEnabled: Boolean,
    val pageUserScrollEnabled: Boolean,
    val predictiveBackEnabled: Boolean,
    val navigationTransitionStyle: String,
    val swipeDismissEnabled: Boolean,
    val pagerInterceptionMode: String,
    val densityScale: Float
)

data class BackupUiSettings(
    val solutionMode: String? = null,
    val updateChannel: String? = null,
    val autoCheckUpdate: Boolean? = null,
    val historyEnabled: Boolean? = null,
    val historyHideContent: Boolean? = null,
    val historyDebugLog: Boolean? = null,
    val historyRetention: String? = null,
    val appearance: BackupAppearanceData? = null
)

data class ConfigBackupPayload(
    val version: Int = 1,
    val exportedAtMs: Long = 0L,
    val deviceModel: String = "",
    val moduleVersion: String = "",
    val features: Map<String, Boolean> = emptyMap(),
    val ui: BackupUiSettings? = null,
    val blockedIncomingPackages: List<String>? = null,
    val forwardRules: List<ForwardRuleInfo>? = null
)

data class ConfigBackupSummary(
    val featureCount: Int,
    val hasUiSettings: Boolean,
    val hasAppearance: Boolean,
    val forwardRuleCount: Int,
    val blockedPackageCount: Int,
    val exportedAtMs: Long,
    val deviceModel: String
)

sealed interface ConfigBackupParseResult {
    data class Ok(val payload: ConfigBackupPayload) : ConfigBackupParseResult
    data class Error(val message: String) : ConfigBackupParseResult
}

/**
 * 配置备份编解码器（纯 JVM 实现）：
 * 支持开关状态、界面外观、历史偏好、本机拒收名单与超级小爱转发规则的 JSON 序列化与校验解析。
 */
object ConfigBackupCodec {

    const val APP_SIGNATURE = "MiMirrorFix"
    const val CURRENT_VERSION = 1
    private val KNOWN_FEATURE_KEYS: Set<String> = FeatureConfig.ALL_KEYS.toSet()

    fun serialize(payload: ConfigBackupPayload): String {
        val root = JSONObject()
        root.put("app", APP_SIGNATURE)
        root.put("version", payload.version)
        root.put("exportedAtMs", payload.exportedAtMs)
        root.put("deviceModel", payload.deviceModel)
        root.put("moduleVersion", payload.moduleVersion)

        val featObj = JSONObject()
        payload.features.forEach { (k, v) -> featObj.put(k, v) }
        root.put("features", featObj)

        payload.ui?.let { ui ->
            val uiObj = JSONObject()
            ui.solutionMode?.let { uiObj.put("solutionMode", it) }
            ui.updateChannel?.let { uiObj.put("updateChannel", it) }
            ui.autoCheckUpdate?.let { uiObj.put("autoCheckUpdate", it) }
            ui.historyEnabled?.let { uiObj.put("historyEnabled", it) }
            ui.historyHideContent?.let { uiObj.put("historyHideContent", it) }
            ui.historyDebugLog?.let { uiObj.put("historyDebugLog", it) }
            ui.historyRetention?.let { uiObj.put("historyRetention", it) }
            ui.appearance?.let { app ->
                val appObj = JSONObject()
                appObj.put("baseMode", app.baseMode)
                appObj.put("monetEnabled", app.monetEnabled)
                appObj.put("accentPreset", app.accentPreset)
                appObj.put("customSeedArgb", app.customSeedArgb)
                appObj.put("paletteStyle", app.paletteStyle)
                appObj.put("useSpec2025", app.useSpec2025)
                appObj.put("pureBlack", app.pureBlack)
                appObj.put("glassEffectsEnabled", app.glassEffectsEnabled)
                appObj.put("barStyle", app.barStyle)
                appObj.put("squircleEnabled", app.squircleEnabled)
                appObj.put("scrollEndHapticEnabled", app.scrollEndHapticEnabled)
                appObj.put("pageUserScrollEnabled", app.pageUserScrollEnabled)
                appObj.put("predictiveBackEnabled", app.predictiveBackEnabled)
                appObj.put("navigationTransitionStyle", app.navigationTransitionStyle)
                appObj.put("swipeDismissEnabled", app.swipeDismissEnabled)
                appObj.put("pagerInterceptionMode", app.pagerInterceptionMode)
                appObj.put("densityScale", app.densityScale.toDouble())
                uiObj.put("appearance", appObj)
            }
            root.put("ui", uiObj)
        }

        if (payload.blockedIncomingPackages != null || payload.forwardRules != null) {
            val vaObj = JSONObject()
            payload.blockedIncomingPackages?.let { pkgs ->
                vaObj.put("blockedIncomingPackages", JSONArray(pkgs))
            }
            payload.forwardRules?.let { rules ->
                val arr = JSONArray()
                rules.forEach { rule ->
                    val rObj = JSONObject()
                    rObj.put("ruleId", rule.ruleId)
                    rObj.put("status", rule.status)
                    rObj.put("paused", rule.paused)
                    rObj.put("sourceId", rule.sourceId)
                    rObj.put("sourceName", rule.sourceName)
                    rObj.put("targetId", rule.targetId)
                    rObj.put("targetName", rule.targetName)
                    rObj.put("ruleText", rule.ruleText)
                    rObj.put("andGroups", serializeAndGroups(rule.andGroups))
                    arr.put(rObj)
                }
                vaObj.put("forwardRules", arr)
            }
            root.put("voiceAssist", vaObj)
        }

        return root.toString(2)
    }

    fun parse(rawJson: String): ConfigBackupParseResult {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return ConfigBackupParseResult.Error("备份文件为空")
        }
        val root = runCatching { JSONObject(trimmed) }.getOrElse {
            return ConfigBackupParseResult.Error("备份文件格式无效：不是合法的 JSON")
        }

        val appTag = root.optString("app", "")
        val hasAnySection = root.has("features") || root.has("ui") || root.has("voiceAssist")
        if ((appTag.isNotEmpty() && appTag != APP_SIGNATURE) || !hasAnySection) {
            return ConfigBackupParseResult.Error("不是有效的 MiMirrorFix 配置备份文件")
        }

        val version = root.optInt("version", CURRENT_VERSION)
        if (version < 1 || version > 10) {
            return ConfigBackupParseResult.Error("不支持的备份版本（v$version），请先更新模块")
        }

        val features = LinkedHashMap<String, Boolean>()
        root.optJSONObject("features")?.let { featObj ->
            val keys = featObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (key in KNOWN_FEATURE_KEYS && featObj.opt(key) is Boolean) {
                    features[key] = featObj.getBoolean(key)
                }
            }
        }

        val uiSettings = root.optJSONObject("ui")?.let { uiObj ->
            val appObj = uiObj.optJSONObject("appearance")
            val appearance = appObj?.let { parseAppearance(it) }
            BackupUiSettings(
                solutionMode = uiObj.optStringOrNull("solutionMode"),
                updateChannel = uiObj.optStringOrNull("updateChannel"),
                autoCheckUpdate = uiObj.optBooleanOrNull("autoCheckUpdate"),
                historyEnabled = uiObj.optBooleanOrNull("historyEnabled"),
                historyHideContent = uiObj.optBooleanOrNull("historyHideContent"),
                historyDebugLog = uiObj.optBooleanOrNull("historyDebugLog"),
                historyRetention = uiObj.optStringOrNull("historyRetention"),
                appearance = appearance
            )
        }

        var blockedPackages: List<String>? = null
        var forwardRules: List<ForwardRuleInfo>? = null
        root.optJSONObject("voiceAssist")?.let { vaObj ->
            if (vaObj.has("blockedIncomingPackages")) {
                val arr = vaObj.optJSONArray("blockedIncomingPackages") ?: JSONArray()
                val list = ArrayList<String>(arr.length())
                for (i in 0 until arr.length()) {
                    val pkg = arr.optString(i, "").trim()
                    if (pkg.isNotEmpty() && pkg !in list) {
                        list.add(pkg)
                    }
                }
                blockedPackages = list
            }
            if (vaObj.has("forwardRules")) {
                val arr = vaObj.optJSONArray("forwardRules") ?: JSONArray()
                val rules = ArrayList<ForwardRuleInfo>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val targetId = obj.optString("targetId", "").trim()
                    val groups = parseAndGroups(obj.optJSONArray("andGroups"))
                    if (targetId.isEmpty() && groups.isEmpty()) continue
                    rules.add(
                        ForwardRuleInfo(
                            ruleId = obj.optString("ruleId", ""),
                            status = obj.optString("status", "active"),
                            paused = obj.optBoolean("paused", false),
                            sourceId = obj.optString("sourceId", ""),
                            sourceName = obj.optString("sourceName", ""),
                            targetId = targetId,
                            targetName = obj.optString("targetName", ""),
                            ruleText = obj.optString("ruleText", ""),
                            andGroups = groups
                        )
                    )
                }
                forwardRules = rules
            }
        }

        return ConfigBackupParseResult.Ok(
            ConfigBackupPayload(
                version = version,
                exportedAtMs = root.optLong("exportedAtMs", 0L),
                deviceModel = root.optString("deviceModel", ""),
                moduleVersion = root.optString("moduleVersion", ""),
                features = features,
                ui = uiSettings,
                blockedIncomingPackages = blockedPackages,
                forwardRules = forwardRules
            )
        )
    }

    fun summarize(payload: ConfigBackupPayload): ConfigBackupSummary {
        val ui = payload.ui
        val hasUi = ui != null && (
            ui.solutionMode != null ||
                ui.updateChannel != null ||
                ui.autoCheckUpdate != null ||
                ui.historyEnabled != null ||
                ui.historyHideContent != null ||
                ui.historyDebugLog != null ||
                ui.historyRetention != null
            )
        return ConfigBackupSummary(
            featureCount = payload.features.size,
            hasUiSettings = hasUi,
            hasAppearance = ui?.appearance != null,
            forwardRuleCount = payload.forwardRules?.size ?: 0,
            blockedPackageCount = payload.blockedIncomingPackages?.size ?: 0,
            exportedAtMs = payload.exportedAtMs,
            deviceModel = payload.deviceModel
        )
    }

    fun buildUpsertRulePayload(
        rule: ForwardRuleInfo,
        localDeviceId: String,
        localDeviceName: String,
        resolvedTargetId: String,
        resolvedTargetName: String,
        oldRuleId: String? = null
    ): JSONObject = JSONObject().apply {
        put("sourceDeviceId", localDeviceId)
        put("sourceDeviceName", localDeviceName)
        put("targetDeviceId", resolvedTargetId)
        put("targetDeviceName", resolvedTargetName)
        put("andGroups", serializeAndGroups(rule.andGroups))
        put("ruleText", rule.ruleText)
        put("paused", rule.paused)
        if (!oldRuleId.isNullOrBlank()) {
            put("oldRuleId", oldRuleId)
        }
    }

    private fun serializeAndGroups(groups: List<AndGroupModel>): JSONArray {
        val arr = JSONArray()
        groups.forEach { group ->
            val branchesArr = JSONArray()
            group.branches.forEach { branch ->
                val condsArr = JSONArray()
                branch.forEach { cond ->
                    condsArr.put(
                        JSONObject()
                            .put("field", cond.field)
                            .put("op", cond.op)
                            .put("value", cond.value)
                    )
                }
                branchesArr.put(condsArr)
            }
            arr.put(JSONObject().put("branches", branchesArr))
        }
        return arr
    }

    private fun parseAndGroups(arr: JSONArray?): List<AndGroupModel> {
        if (arr == null || arr.length() == 0) return emptyList()
        val groups = ArrayList<AndGroupModel>(arr.length())
        for (gi in 0 until arr.length()) {
            val gObj = arr.optJSONObject(gi) ?: continue
            val bArr = gObj.optJSONArray("branches") ?: continue
            val branches = ArrayList<List<ConditionModel>>(bArr.length())
            for (bi in 0 until bArr.length()) {
                val cArr = bArr.optJSONArray(bi) ?: continue
                val conds = ArrayList<ConditionModel>(cArr.length())
                for (ci in 0 until cArr.length()) {
                    val cObj = cArr.optJSONObject(ci) ?: continue
                    conds.add(
                        ConditionModel(
                            field = cObj.optString("field"),
                            op = cObj.optString("op"),
                            value = cObj.optString("value")
                        )
                    )
                }
                if (conds.isNotEmpty()) branches.add(conds)
            }
            if (branches.isNotEmpty()) groups.add(AndGroupModel(branches))
        }
        return groups
    }

    private fun parseAppearance(obj: JSONObject): BackupAppearanceData {
        val densityRaw = obj.optDouble("densityScale", 1.0)
        val density = if (densityRaw.isFinite()) densityRaw.toFloat() else 1.0f
        return BackupAppearanceData(
            baseMode = obj.optString("baseMode", "system"),
            monetEnabled = obj.optBoolean("monetEnabled", false),
            accentPreset = obj.optString("accentPreset", "wallpaper"),
            customSeedArgb = obj.optLong("customSeedArgb", 0xFF3482FFL),
            paletteStyle = obj.optString("paletteStyle", "tonal_spot"),
            useSpec2025 = obj.optBoolean("useSpec2025", true),
            pureBlack = obj.optBoolean("pureBlack", false),
            glassEffectsEnabled = obj.optBoolean("glassEffectsEnabled", true),
            barStyle = obj.optString("barStyle", "os4"),
            squircleEnabled = obj.optBoolean("squircleEnabled", true),
            scrollEndHapticEnabled = obj.optBoolean("scrollEndHapticEnabled", true),
            pageUserScrollEnabled = obj.optBoolean("pageUserScrollEnabled", true),
            predictiveBackEnabled = obj.optBoolean("predictiveBackEnabled", true),
            navigationTransitionStyle = obj.optString("navigationTransitionStyle", "miuix"),
            swipeDismissEnabled = obj.optBoolean("swipeDismissEnabled", true),
            pagerInterceptionMode = obj.optString("pagerInterceptionMode", "CrossAxis"),
            densityScale = density
        )
    }

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (has(key) && !isNull(key)) optString(key) else null

    private fun JSONObject.optBooleanOrNull(key: String): Boolean? =
        if (has(key) && opt(key) is Boolean) getBoolean(key) else null
}
