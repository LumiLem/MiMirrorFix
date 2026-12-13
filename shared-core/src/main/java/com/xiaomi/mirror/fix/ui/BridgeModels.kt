package com.xiaomi.mirror.fix.ui

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject

data class ConnectivitySwitchState(
    val key: String,
    val title: String,
    val summary: String,
    val category: String,
    val checked: Boolean,
    val supported: Boolean,
    val handlerSupported: Boolean = false,
    val nativeOnly: Boolean = false,
    val secureKey: String = "",
    val secureValue: Int,
    val rawMessage: String
)

data class CastSettingState(
    val key: String,
    val title: String,
    val summary: String,
    val active: Boolean,
    val rawMessage: String
)

data class MilinkDeviceEntry(
    val deviceId: String,
    val deviceName: String,
    val deviceType: Int,
    val deviceTypeName: String,
    val status: Int,
    val enabled: Boolean,
    val synergyActive: Boolean = false,
    val lastUsedTime: Long = 0L,
    val extra: String = ""
)

data class MilinkFeatureDeviceEntry(
    val feature: String,
    val featureLabel: String,
    val device: MilinkDeviceEntry
)

fun milinkFeatureLabel(feature: String): String = when (feature) {
    "share_launcher" -> "妙享桌面"
    "share_unlock" -> "无感解锁"
    "corp_network" -> "通信共享"
    "corp_phone" -> "通话共享"
    "share_camera" -> "跨设备相机"
    "share_clipboard" -> "跨设备剪贴板"
    "share_file" -> "跨设备文件"
    "relay_app" -> "应用接力"
    "share_notification" -> "跨设备通知"
    else -> feature
}

data class MilinkStatusSnapshot(
    val alive: Boolean = false,
    val pid: Int = 0,
    val sdkInt: Int = 0,
    val error: String? = null,
    val connectivity: List<ConnectivitySwitchState> = emptyList(),
    val castSettings: List<CastSettingState> = emptyList(),
    val desktopPosition: String = "unknown",
    val desktopPositionSupported: Boolean = false,
    val desktopDevicesRaw: String = "",
    val desktopDevices: List<MilinkDeviceEntry> = emptyList(),
    val unlockDevicesRaw: String = "",
    val unlockDevices: List<MilinkDeviceEntry> = emptyList(),
    val otherFeatureDevices: List<MilinkFeatureDeviceEntry> = emptyList(),
    val lyraUserSetCrossNotify: Int = -1,
    val needsRestart: Boolean = false
)

data class VoiceAssistStatus(
    val alive: Boolean = false,
    val pid: Int = 0,
    val hasStore: Boolean = false,
    val hasPermissionStore: Boolean = false,
    val hasDeviceService: Boolean = false,
    val hasManageTool: Boolean = false,
    val hasListener: Boolean = false,
    val nlsGranted: Boolean = false,
    val localDeviceId: String = "",
    val localDeviceName: String = "",
    val blockedIncomingPackages: List<String> = emptyList(),
    val recentIncomingApps: List<RecentIncomingAppInfo> = emptyList(),
    val error: String? = null,
    val needsRestart: Boolean = false
)

data class RecentIncomingAppInfo(
    val packageName: String,
    val appName: String = "",
    val lastSeenMs: Long = 0L
)

data class MirrorStatus(
    val alive: Boolean = false,
    val pid: Int = 0,
    val sdkInt: Int = 0,
    val error: String? = null,
    val needsRestart: Boolean = false
)

data class RemoteDeviceInfo(
    val deviceId: String,
    val name: String,
    val source: String,
    val continuityId: String,
    val isCurrentDevice: Boolean,
    val isOnline: Boolean,
    val mitalkOnline: Boolean,
    val continuityReachable: Boolean,
    val permissionGranted: Boolean
)

enum class VoiceAssistDeviceForm {
    PHONE,
    PAD,
    PC_OR_MAC,
    UNKNOWN
}

fun resolveVoiceAssistDeviceForm(deviceId: String): VoiceAssistDeviceForm {
    val norm = deviceId.trim().lowercase()
    return when {
        norm.startsWith("v1:0:") || norm.startsWith("phone_") -> VoiceAssistDeviceForm.PHONE
        norm.startsWith("v1:1:") || norm.startsWith("pad_") -> VoiceAssistDeviceForm.PAD
        norm.startsWith("v1:3:") || norm.startsWith("mac_") ||
            norm.startsWith("v1:4:") || norm.startsWith("pc_") -> VoiceAssistDeviceForm.PC_OR_MAC
        else -> VoiceAssistDeviceForm.UNKNOWN
    }
}

/**
 * 对应 超级小爱 Ldm/n;.isContinuityOnly: 只有双方均为手机时启用 Continuity+MiTalk 云端兜底，
 * 涉及平板或电脑/Mac 时仅允许近场直连。
 */
fun isDualPhoneVoiceAssistPair(
    localDeviceId: String,
    isLocalTablet: Boolean,
    peerDeviceId: String
): Boolean {
    val localForm = resolveVoiceAssistDeviceForm(localDeviceId).let { form ->
        if (form == VoiceAssistDeviceForm.UNKNOWN) {
            if (isLocalTablet) VoiceAssistDeviceForm.PAD else VoiceAssistDeviceForm.PHONE
        } else {
            form
        }
    }
    return localForm == VoiceAssistDeviceForm.PHONE &&
        resolveVoiceAssistDeviceForm(peerDeviceId) == VoiceAssistDeviceForm.PHONE
}

data class ConditionModel(
    val field: String,
    val op: String,
    val value: String
)

data class AndGroupModel(
    val branches: List<List<ConditionModel>>
)

data class ForwardRuleInfo(
    val ruleId: String,
    val status: String,
    val paused: Boolean = false,
    val sourceId: String,
    val sourceName: String,
    val targetId: String,
    val targetName: String,
    val ruleText: String,
    val andGroups: List<AndGroupModel>
)

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val isSystem: Boolean
)

enum class RulePresetMode(val label: String, val desc: String) {
    DEFAULT_SMART("智能推荐", "重要聊天消息、超级岛焦点通知与短信验证码"),
    CUSTOM_APPS("自选应用", "仅同步勾选应用的通知或焦点状态"),
    ISLAND_ONLY("仅超级岛", "只同步打车、外卖、高铁、导航等焦点通知"),
    VERIFY_CODE_ONLY("仅验证码", "只同步短信识别出的验证码"),
    ALL_NOTIFICATIONS("全部通知", "不限制应用范围，可搭配关键词过滤")
}

object PresetAppCatalog {
    val defaultImPackages = linkedMapOf(
        "com.tencent.mm" to "微信",
        "com.tencent.mobileqq" to "QQ",
        "com.ss.android.lark" to "飞书",
        "com.alibaba.android.rimet" to "钉钉",
        "com.tencent.wework" to "企业微信",
        "com.ss.android.lark.saxmsa667" to "小米办公Pro"
    )

    val defaultIslandPackages = linkedMapOf(
        "com.MobileTicket" to "12306",
        "com.baidu.BaiduMap" to "百度地图",
        "com.cainiao.wireless" to "菜鸟",
        "com.dianping.v1" to "大众点评",
        "com.sdu.didi.psnger" to "滴滴",
        "com.ss.android.ugc.aweme" to "抖音",
        "com.ss.android.ugc.aweme.lite" to "抖音极速版",
        "com.autonavi.minimap" to "高德地图",
        "com.crgt.ilife" to "国铁吉讯",
        "com.umetrip.android.msky.app" to "航旅纵横",
        "com.jingyao.easybike" to "哈啰",
        "com.hellobike.hitch" to "哈啰顺风车",
        "com.jingdong.app.mall" to "京东",
        "com.sankuai.meituan" to "美团",
        "com.sankuai.meituan.takeoutnew" to "美团外卖",
        "com.xunmeng.pinduoduo" to "拼多多",
        "com.android.calendar" to "日历",
        "com.taobao.taobao" to "淘宝",
        "me.ele" to "淘宝闪购",
        "com.mi.car.mobile" to "小米汽车",
        "com.mi.health" to "小米运动健康",
        "com.eg.android.AlipayGphone" to "支付宝"
    )

    const val SMS_PACKAGE = "com.android.mms"

    fun isPresetApp(pkg: String): Boolean =
        pkg in defaultImPackages || pkg in defaultIslandPackages || pkg == SMS_PACKAGE

    fun buildAppLabelMap(
        installedApps: List<InstalledAppInfo>,
        remoteAppLabels: Map<String, String> = emptyMap()
    ): Map<String, String> = buildMap {
        putAll(defaultImPackages)
        putAll(defaultIslandPackages)
        put(SMS_PACKAGE, "短信")
        putAll(remoteAppLabels)
        installedApps.forEach { put(it.packageName, it.label) }
    }

    fun buildFallbackCatalogApps(): List<InstalledAppInfo> = buildList {
        add(InstalledAppInfo(SMS_PACKAGE, "短信", true))
        defaultImPackages.forEach { (pkg, name) ->
            add(InstalledAppInfo(pkg, name, false))
        }
        defaultIslandPackages.forEach { (pkg, name) ->
            add(InstalledAppInfo(pkg, name, pkg == "com.android.calendar"))
        }
    }.distinctBy { it.packageName }

    data class RuleDraft(
        val mode: RulePresetMode = RulePresetMode.DEFAULT_SMART,
        val selectedApps: List<String> = defaultImPackages.keys.toList(),
        val selectedIslandApps: List<String> = emptyList(),
        val excludedApps: List<String> = emptyList(),
        val includeSmsVerifyCode: Boolean = true,
        val senderRegex: String = "",
        val includeTextRegex: String = "",
        val excludeTextRegex: String = "",
        val customRuleText: String = "",
        val paused: Boolean = false
    )

    fun parseExistingRule(rule: ForwardRuleInfo?): RuleDraft {
        if (rule == null) return RuleDraft()

        val excluded = linkedSetOf<String>()
        val senderPatterns = linkedSetOf<String>()
        val includeTextPatterns = linkedSetOf<String>()
        val excludeTextPatterns = linkedSetOf<String>()

        val nonSmsAppBranches = mutableListOf<Pair<Set<String>, Boolean>>()
        var hasSmsVerifyBranch = false
        var hasGlobalIslandBranch = false

        for (group in rule.andGroups) {
            for (branch in group.branches) {
                if (branch.isEmpty()) continue

                val branchApps = linkedSetOf<String>()
                var isIslandBranch = false
                var isVerifyCodeBranch = false
                var hasScopeCondition = false

                for (cond in branch) {
                    when (cond.field) {
                        "app" -> when (cond.op) {
                            "in" -> {
                                parsePackageArray(cond.value, branchApps)
                                hasScopeCondition = true
                            }
                            "eq" -> {
                                if (cond.value.isNotBlank()) branchApps.add(cond.value.trim())
                                hasScopeCondition = true
                            }
                            "not_in" -> parsePackageArray(cond.value, excluded)
                            "not_eq" -> if (cond.value.isNotBlank()) excluded.add(cond.value.trim())
                        }
                        "isIsland" -> {
                            if (cond.op == "is" && cond.value.equals("true", ignoreCase = true)) {
                                isIslandBranch = true
                                hasScopeCondition = true
                            }
                        }
                        "isVerifyCode" -> {
                            if (cond.op == "is" && cond.value.equals("true", ignoreCase = true)) {
                                isVerifyCodeBranch = true
                                hasScopeCondition = true
                            }
                        }
                        "sender" -> {
                            val v = cond.value.trim()
                            if (v.isNotEmpty()) {
                                when (cond.op) {
                                    "regex" -> senderPatterns.add(v)
                                    "contains", "eq" -> senderPatterns.add(Regex.escape(v))
                                }
                            }
                        }
                        "text" -> {
                            val v = cond.value.trim()
                            if (v.isNotEmpty()) {
                                when (cond.op) {
                                    "regex" -> includeTextPatterns.add(v)
                                    "contains" -> includeTextPatterns.add(Regex.escape(v))
                                    "not_regex" -> excludeTextPatterns.add(v)
                                }
                            }
                        }
                    }
                }

                if (!hasScopeCondition) continue

                if (isVerifyCodeBranch && (branchApps == setOf(SMS_PACKAGE) || branchApps.isEmpty())) {
                    hasSmsVerifyBranch = true
                } else if (branchApps.isEmpty() && isIslandBranch && !isVerifyCodeBranch) {
                    hasGlobalIslandBranch = true
                } else if (branchApps.isNotEmpty()) {
                    nonSmsAppBranches.add(branchApps to isIslandBranch)
                }
            }
        }

        val sender = joinPatterns(senderPatterns)
        val includeText = joinPatterns(includeTextPatterns)
        val excludeText = joinPatterns(excludeTextPatterns)

        val imKeys = defaultImPackages.keys.toSet()
        val islandKeys = defaultIslandPackages.keys.toSet()
        val matchesDefaultSmart = hasSmsVerifyBranch &&
            nonSmsAppBranches.any { (apps, isIsl) -> !isIsl && apps == imKeys } &&
            nonSmsAppBranches.any { (apps, isIsl) -> isIsl && apps == islandKeys } &&
            nonSmsAppBranches.all { (apps, isIsl) ->
                (!isIsl && apps == imKeys) || (isIsl && apps == islandKeys)
            }

        return when {
            matchesDefaultSmart -> RuleDraft(
                mode = RulePresetMode.DEFAULT_SMART,
                selectedApps = defaultImPackages.keys.toList(),
                selectedIslandApps = emptyList(),
                excludedApps = excluded.toList(),
                includeSmsVerifyCode = true,
                senderRegex = sender,
                includeTextRegex = includeText,
                excludeTextRegex = excludeText,
                paused = rule.paused
            )
            nonSmsAppBranches.isNotEmpty() -> {
                val normalApps = nonSmsAppBranches.filter { !it.second }.flatMap { it.first }.distinct()
                val normalSet = normalApps.toSet()
                val islandOnlyApps = nonSmsAppBranches
                    .filter { it.second }
                    .flatMap { it.first }
                    .distinct()
                    .filter { it !in normalSet }
                RuleDraft(
                    mode = RulePresetMode.CUSTOM_APPS,
                    selectedApps = normalApps,
                    selectedIslandApps = islandOnlyApps,
                    excludedApps = excluded.toList(),
                    includeSmsVerifyCode = hasSmsVerifyBranch,
                    senderRegex = sender,
                    includeTextRegex = includeText,
                    excludeTextRegex = excludeText,
                    paused = rule.paused
                )
            }
            hasGlobalIslandBranch -> RuleDraft(
                mode = RulePresetMode.ISLAND_ONLY,
                selectedApps = defaultImPackages.keys.toList(),
                selectedIslandApps = emptyList(),
                excludedApps = excluded.toList(),
                includeSmsVerifyCode = hasSmsVerifyBranch,
                senderRegex = sender,
                includeTextRegex = includeText,
                excludeTextRegex = excludeText,
                paused = rule.paused
            )
            hasSmsVerifyBranch -> RuleDraft(
                mode = RulePresetMode.VERIFY_CODE_ONLY,
                selectedApps = defaultImPackages.keys.toList(),
                selectedIslandApps = emptyList(),
                excludedApps = excluded.toList(),
                includeSmsVerifyCode = true,
                senderRegex = sender,
                includeTextRegex = includeText,
                excludeTextRegex = excludeText,
                paused = rule.paused
            )
            else -> RuleDraft(
                mode = RulePresetMode.ALL_NOTIFICATIONS,
                selectedApps = defaultImPackages.keys.toList(),
                selectedIslandApps = emptyList(),
                excludedApps = excluded.toList(),
                includeSmsVerifyCode = true,
                senderRegex = sender,
                includeTextRegex = includeText,
                excludeTextRegex = excludeText,
                paused = rule.paused
            )
        }
    }

    private fun joinPatterns(patterns: Set<String>): String = when (patterns.size) {
        0 -> ""
        1 -> patterns.first()
        else -> patterns.joinToString("|") { "(?:$it)" }
    }

    fun validateRegex(pattern: String): String? {
        val trimmed = pattern.trim()
        if (trimmed.isEmpty()) return null
        return try {
            Regex(trimmed)
            null
        } catch (t: Throwable) {
            t.message?.lineSequence()?.firstOrNull()?.take(80) ?: "正则表达式语法错误"
        }
    }

    fun keywordsToRegex(raw: String): String {
        val tokens = raw.trim()
            .split(Regex("[\\s,，、]+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        return if (tokens.isEmpty()) "" else tokens.joinToString("|")
    }

    fun validateRuleDraft(draft: RuleDraft): String? {
        if (draft.mode == RulePresetMode.CUSTOM_APPS) {
            val validNormal = draft.selectedApps.any { it.isNotBlank() && it !in blockedPackages }
            val validIsland = draft.selectedIslandApps.any { it.isNotBlank() && it !in blockedPackages }
            if (!validNormal && !validIsland && !draft.includeSmsVerifyCode) {
                return "请至少勾选 1 个应用或开启短信验证码（临时停用可直接关闭上方「启用此转发规则」）"
            }
        }
        validateRegex(draft.senderRegex)?.let { return "发送人过滤规则有误: $it" }
        validateRegex(draft.includeTextRegex)?.let { return "包含关键词格式有误: $it" }
        validateRegex(draft.excludeTextRegex)?.let { return "屏蔽关键词格式有误: $it" }
        return null
    }

    fun formatAppListShort(
        pkgs: List<String>,
        appLabelMap: Map<String, String>,
        limit: Int = 3
    ): String {
        if (pkgs.isEmpty()) return ""
        val head = pkgs.take(limit).joinToString("、") { appLabelMap[it] ?: it }
        return if (pkgs.size > limit) "$head 等${pkgs.size}个" else head
    }

    fun summarizeRuleBreakdown(
        rule: ForwardRuleInfo,
        appLabelMap: Map<String, String>
    ): String {
        val parsed = parseExistingRule(rule)
        val parts = mutableListOf<String>()
        when (parsed.mode) {
            RulePresetMode.DEFAULT_SMART -> parts.add("智能推荐(聊天+超级岛+验证码)")
            RulePresetMode.CUSTOM_APPS -> {
                if (parsed.selectedApps.isNotEmpty()) {
                    parts.add("全部通知(${formatAppListShort(parsed.selectedApps, appLabelMap)})")
                }
                if (parsed.selectedIslandApps.isNotEmpty()) {
                    parts.add("仅焦点(${formatAppListShort(parsed.selectedIslandApps, appLabelMap)})")
                }
                if (parsed.includeSmsVerifyCode) {
                    parts.add("短信验证码")
                }
            }
            RulePresetMode.ISLAND_ONLY -> {
                parts.add("仅焦点通知")
                if (parsed.includeSmsVerifyCode) parts.add("短信验证码")
            }
            RulePresetMode.VERIFY_CODE_ONLY -> parts.add("仅短信验证码")
            RulePresetMode.ALL_NOTIFICATIONS -> parts.add("全部应用通知")
        }
        if (parsed.excludedApps.isNotEmpty()) {
            parts.add("排除 ${parsed.excludedApps.size} 个应用")
        }
        val filtersCount = listOf(parsed.senderRegex, parsed.includeTextRegex, parsed.excludeTextRegex)
            .count { it.isNotBlank() }
        if (filtersCount > 0) {
            parts.add("${filtersCount}项关键词/发送人过滤")
        }
        return parts.joinToString("\n")
    }

    private fun parsePackageArray(raw: String, out: MutableSet<String>) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        try {
            val arr = JSONArray(trimmed)
            for (i in 0 until arr.length()) {
                val pkg = arr.optString(i).trim()
                if (pkg.isNotEmpty()) out.add(pkg)
            }
        } catch (_: Throwable) {
            if (!trimmed.startsWith("[")) {
                out.add(trimmed)
            }
        }
    }

    val blockedPackages = setOf(
        "com.miui.bugreport",
        "com.xiaomi.mi_connect_service",
        "android",
        "com.android.incallui",
        "com.android.server.telecom",
        "com.android.systemui",
        "com.milink.service"
    )

    fun buildAndGroupsForPreset(
        draft: RuleDraft,
        appLabelMap: Map<String, String> = emptyMap()
    ): Pair<JSONArray, String> {
        val groups = JSONArray()
        val summaryParts = mutableListOf<String>()

        when (draft.mode) {
            RulePresetMode.DEFAULT_SMART -> {
                val branches = JSONArray()
                branches.put(JSONArray().put(cond("app", "in", JSONArray(defaultImPackages.keys.toList()).toString())))
                branches.put(
                    JSONArray()
                        .put(cond("app", "in", JSONArray(defaultIslandPackages.keys.toList()).toString()))
                        .put(cond("isIsland", "is", "true"))
                )
                branches.put(
                    JSONArray()
                        .put(cond("app", "in", JSONArray(listOf(SMS_PACKAGE)).toString()))
                        .put(cond("isVerifyCode", "is", "true"))
                )
                groups.put(JSONObject().put("branches", branches))
                summaryParts.add("默认重要消息(IM+焦点+短信验证码)")
            }

            RulePresetMode.CUSTOM_APPS -> {
                val branches = JSONArray()
                val cleanedNormal = draft.selectedApps
                    .filter { it.isNotBlank() && it !in blockedPackages }
                    .distinct()
                val normalSet = cleanedNormal.toSet()
                val cleanedIsland = draft.selectedIslandApps
                    .filter { it.isNotBlank() && it !in blockedPackages && it !in normalSet }
                    .distinct()

                if (cleanedNormal.isNotEmpty()) {
                    branches.put(JSONArray().put(cond("app", "in", JSONArray(cleanedNormal).toString())))
                    summaryParts.add("全部通知(${formatAppListShort(cleanedNormal, appLabelMap)})")
                }
                if (cleanedIsland.isNotEmpty()) {
                    val islandBranch = JSONArray()
                        .put(cond("app", "in", JSONArray(cleanedIsland).toString()))
                        .put(cond("isIsland", "is", "true"))
                    branches.put(islandBranch)
                    summaryParts.add("仅焦点(${formatAppListShort(cleanedIsland, appLabelMap)})")
                }
                if (draft.includeSmsVerifyCode && SMS_PACKAGE !in normalSet) {
                    branches.put(
                        JSONArray()
                            .put(cond("app", "in", JSONArray(listOf(SMS_PACKAGE)).toString()))
                            .put(cond("isVerifyCode", "is", "true"))
                    )
                    summaryParts.add("短信验证码")
                }
                if (branches.length() > 0) {
                    groups.put(JSONObject().put("branches", branches))
                }
            }

            RulePresetMode.ISLAND_ONLY -> {
                val branches = JSONArray()
                branches.put(JSONArray().put(cond("isIsland", "is", "true")))
                summaryParts.add("仅焦点通知")
                if (draft.includeSmsVerifyCode) {
                    branches.put(
                        JSONArray()
                            .put(cond("app", "in", JSONArray(listOf(SMS_PACKAGE)).toString()))
                            .put(cond("isVerifyCode", "is", "true"))
                    )
                    summaryParts.add("短信验证码")
                }
                groups.put(JSONObject().put("branches", branches))
            }

            RulePresetMode.VERIFY_CODE_ONLY -> {
                val branch = JSONArray()
                    .put(cond("app", "in", JSONArray(listOf(SMS_PACKAGE)).toString()))
                    .put(cond("isVerifyCode", "is", "true"))
                groups.put(JSONObject().put("branches", JSONArray().put(branch)))
                summaryParts.add("仅短信验证码")
            }

            RulePresetMode.ALL_NOTIFICATIONS -> {
                summaryParts.add("全部应用通知")
            }
        }

        val cleanedExclude = draft.excludedApps.filter { it.isNotBlank() }.distinct()
        if (cleanedExclude.isNotEmpty()) {
            groups.put(singleCondGroup("app", "not_in", JSONArray(cleanedExclude).toString()))
            summaryParts.add("排除 ${cleanedExclude.size} 个应用")
        }
        if (draft.senderRegex.isNotBlank()) {
            groups.put(singleCondGroup("sender", "regex", draft.senderRegex.trim()))
            summaryParts.add("发送人匹配:${draft.senderRegex.trim()}")
        }
        if (draft.includeTextRegex.isNotBlank()) {
            groups.put(singleCondGroup("text", "regex", draft.includeTextRegex.trim()))
            summaryParts.add("包含:${draft.includeTextRegex.trim()}")
        }
        if (draft.excludeTextRegex.isNotBlank()) {
            groups.put(singleCondGroup("text", "not_regex", draft.excludeTextRegex.trim()))
            summaryParts.add("屏蔽:${draft.excludeTextRegex.trim()}")
        }

        return Pair(groups, summaryParts.joinToString(" · "))
    }

    private fun cond(field: String, op: String, value: String): JSONObject {
        return JSONObject()
            .put("field", field)
            .put("op", op)
            .put("value", value)
    }

    private fun singleCondGroup(field: String, op: String, value: String): JSONObject {
        return JSONObject().put("branches", JSONArray().put(JSONArray().put(cond(field, op, value))))
    }
}

data class NativeNotifyDeviceInfo(
    val deviceId: String,
    val deviceName: String,
    val deviceType: Int,
    val deviceTypeName: String,
    val isOnline: Boolean,
    val nearbyOnline: Boolean = isOnline,
    val cloudOnline: Boolean = false,
    val subscribeStatus: Int = 0,
    val source: String = ""
)

data class NativeSubscriptionEntry(
    val deviceId: String,
    val deviceName: String,
    val deviceType: Int,
    val deviceTypeName: String,
    val deviceSwitch: Int = 1,
    val apps: List<String> = emptyList()
)

data class RemoteAppCatalogSnapshot(
    val loading: Boolean = false,
    val source: String = "unavailable",
    val stale: Boolean = false,
    val updatedAt: Long = 0L,
    val apps: List<InstalledAppInfo> = emptyList(),
    val error: String? = null
)

data class NativeNotifyState(
    val alive: Boolean = false,
    val processName: String = "",
    val isTablet: Boolean = false,
    val connectionServiceEnabled: Boolean = false,
    val privacyEnabled: Boolean = false,
    val padReceiveRaw: Int = -1,
    val padReceiveEnabled: Boolean = false,
    val miPhoneSendEnabled: Boolean = false,
    val discoveredDevices: List<NativeNotifyDeviceInfo> = emptyList(),
    val receiveSubscriptions: List<NativeSubscriptionEntry> = emptyList(),
    val sendSubscriptions: List<NativeSubscriptionEntry> = emptyList(),
    val remoteAppLabels: Map<String, String> = emptyMap(),
    val remoteAppsCaches: Map<String, RemoteAppCatalogSnapshot> = emptyMap(),
    val error: String? = null
)

val nativePresetAppPackages: List<String> = listOf(
    "com.android.mms",
    "com.tencent.mm",
    "com.tencent.mobileqq",
    "com.ss.android.lark",
    "com.alibaba.android.rimet",
    "com.tencent.wework"
)

enum class NotificationSolutionMode(
    val key: String,
    val label: String,
    val description: String
) {
    VOICEASSIST_ONLY(
        key = "voiceassist",
        label = "超级小爱转发 (推荐)",
        description = "支持按应用、关键词过滤，并同步超级岛样式"
    ),
    NATIVE_ONLY(
        key = "native",
        label = "小米原生通知",
        description = "通过设备互联直连推送，按本机接收端 / 发送端管理"
    ),
    BOTH_ALL(
        key = "both",
        label = "同时开启两套",
        description = "同时显示两套管理方案，适合按应用分流使用"
    );

    companion object {
        fun defaultForDevice(@Suppress("UNUSED_PARAMETER") isTablet: Boolean): NotificationSolutionMode =
            VOICEASSIST_ONLY

        fun fromKey(key: String?, isTablet: Boolean): NotificationSolutionMode =
            entries.find { it.key == key } ?: defaultForDevice(isTablet)
    }
}

@Immutable
data class NotifyHistoryEntry(
    val id: String,
    val timestampMs: Long,
    val channel: String,
    val direction: String,
    val packageName: String,
    val appName: String,
    val peerId: String,
    val peerName: String,
    val title: String,
    val content: String,
    val transport: String,
    val status: String,
    val reason: String,
    val extra: String = "",
    val debugInfo: String = "",
    val repeatCount: Int = 1,
    val lastTimestampMs: Long = 0L
)

enum class HistoryRetentionPolicy(
    val key: String,
    val label: String,
    val detail: String,
    val maxAgeDays: Int,
    val maxEntries: Int
) {
    DAYS_7("7d", "7 天", "最近 7 天（最多 2,000 条）", 7, 2_000),
    DAYS_30("30d", "30 天", "最近 30 天（最多 5,000 条）", 30, 5_000),
    DAYS_90("90d", "90 天", "最近 90 天（最多 10,000 条）", 90, 10_000),
    DAYS_365("365d", "1 年", "最近 1 年（最多 20,000 条）", 365, 20_000);

    companion object {
        fun fromKey(key: String?): HistoryRetentionPolicy =
            entries.find { it.key == key } ?: DAYS_30
    }
}

@Immutable
data class NotifyHistorySnapshot(
    val loading: Boolean = false,
    val enabled: Boolean = true,
    val hideContent: Boolean = false,
    val debugLog: Boolean = false,
    val retentionPolicy: HistoryRetentionPolicy = HistoryRetentionPolicy.DAYS_30,
    val entries: List<NotifyHistoryEntry> = emptyList(),
    val vaAlive: Boolean = false,
    val vaError: String? = null,
    val milinkAlive: Boolean = false,
    val milinkError: String? = null
)
