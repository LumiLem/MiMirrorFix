package com.xiaomi.mirror.fix.ui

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
    val lyraUserSetCrossNotify: Int = -1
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
    val error: String? = null
)

data class MirrorStatus(
    val alive: Boolean = false,
    val pid: Int = 0,
    val sdkInt: Int = 0,
    val error: String? = null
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
    DEFAULT_SMART("默认智能范围", "微信/QQ/钉钉/飞书等重要消息 + 焦点通知(美团/12306/快递等) + 短信验证码"),
    CUSTOM_APPS("自定义应用选择", "只转发勾选应用的通知（可选仅焦点/排除关键词）"),
    ISLAND_ONLY("仅焦点通知 (超级岛)", "只转发超级岛焦点通知（打车、外卖、高铁、导航等）"),
    VERIFY_CODE_ONLY("仅短信验证码", "只转发短信应用识别出的验证码通知"),
    ALL_NOTIFICATIONS("全部应用通知", "无白名单限制，转发所有普通应用通知（可选关键词过滤）")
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
        val customRuleText: String = ""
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
                excludeTextRegex = excludeText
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
                    excludeTextRegex = excludeText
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
                excludeTextRegex = excludeText
            )
            hasSmsVerifyBranch -> RuleDraft(
                mode = RulePresetMode.VERIFY_CODE_ONLY,
                selectedApps = defaultImPackages.keys.toList(),
                selectedIslandApps = emptyList(),
                excludedApps = excluded.toList(),
                includeSmsVerifyCode = true,
                senderRegex = sender,
                includeTextRegex = includeText,
                excludeTextRegex = excludeText
            )
            else -> RuleDraft(
                mode = RulePresetMode.ALL_NOTIFICATIONS,
                selectedApps = defaultImPackages.keys.toList(),
                selectedIslandApps = emptyList(),
                excludedApps = excluded.toList(),
                includeSmsVerifyCode = true,
                senderRegex = sender,
                includeTextRegex = includeText,
                excludeTextRegex = excludeText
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
                return "自定义模式下请至少勾选 1 个应用或开启短信验证码（若想停用请删除规则）"
            }
        }
        validateRegex(draft.senderRegex)?.let { return "发送人正则有误: $it" }
        validateRegex(draft.includeTextRegex)?.let { return "包含关键词正则有误: $it" }
        validateRegex(draft.excludeTextRegex)?.let { return "屏蔽关键词正则有误: $it" }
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
            RulePresetMode.DEFAULT_SMART -> parts.add("默认重要消息(IM+焦点+短信验证码)")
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
        return parts.joinToString(" · ")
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
    NATIVE_ONLY(
        key = "native",
        label = "小米原生通知",
        description = "通过设备互联直连推送，按本机接收端 / 发送端分别管理"
    ),
    VOICEASSIST_ONLY(
        key = "voiceassist",
        label = "超级小爱转发",
        description = "支持全应用规则过滤与超级岛样式同步"
    ),
    BOTH_ALL(
        key = "both",
        label = "同时显示两套",
        description = "按应用分流时使用，避免同设备同应用双开"
    );

    companion object {
        fun defaultForDevice(isTablet: Boolean): NotificationSolutionMode =
            if (isTablet) NATIVE_ONLY else VOICEASSIST_ONLY

        fun fromKey(key: String?, isTablet: Boolean): NotificationSolutionMode =
            entries.find { it.key == key } ?: defaultForDevice(isTablet)
    }
}
