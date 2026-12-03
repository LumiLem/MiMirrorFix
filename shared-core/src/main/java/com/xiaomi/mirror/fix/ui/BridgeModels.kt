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
    val unlockDevicesRaw: String = "",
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
        mode: RulePresetMode,
        selectedApps: List<String>,
        excludedApps: List<String>,
        onlyIslandForCustom: Boolean,
        includeSmsVerifyCode: Boolean,
        senderRegex: String,
        includeTextRegex: String,
        excludeTextRegex: String
    ): Pair<JSONArray, String> {
        val groups = JSONArray()
        val summaryParts = mutableListOf<String>()

        when (mode) {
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
                val cleaned = selectedApps.filter { it.isNotBlank() && it !in blockedPackages }.distinct()
                if (cleaned.isNotEmpty()) {
                    val branch = JSONArray().put(cond("app", "in", JSONArray(cleaned).toString()))
                    if (onlyIslandForCustom) {
                        branch.put(cond("isIsland", "is", "true"))
                    }
                    branches.put(branch)
                }
                if (includeSmsVerifyCode && SMS_PACKAGE !in cleaned) {
                    branches.put(
                        JSONArray()
                            .put(cond("app", "in", JSONArray(listOf(SMS_PACKAGE)).toString()))
                            .put(cond("isVerifyCode", "is", "true"))
                    )
                }
                if (branches.length() > 0) {
                    groups.put(JSONObject().put("branches", branches))
                }
                summaryParts.add("指定 ${cleaned.size} 个应用" + if (onlyIslandForCustom) "(仅焦点)" else "")
            }

            RulePresetMode.ISLAND_ONLY -> {
                val branch = JSONArray().put(cond("isIsland", "is", "true"))
                groups.put(JSONObject().put("branches", JSONArray().put(branch)))
                summaryParts.add("仅焦点通知")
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

        val cleanedExclude = excludedApps.filter { it.isNotBlank() }.distinct()
        if (cleanedExclude.isNotEmpty()) {
            groups.put(singleCondGroup("app", "not_in", JSONArray(cleanedExclude).toString()))
            summaryParts.add("排除 ${cleanedExclude.size} 个应用")
        }
        if (senderRegex.isNotBlank()) {
            groups.put(singleCondGroup("sender", "regex", senderRegex.trim()))
            summaryParts.add("发送人匹配:${senderRegex.trim()}")
        }
        if (includeTextRegex.isNotBlank()) {
            groups.put(singleCondGroup("text", "regex", includeTextRegex.trim()))
            summaryParts.add("包含:${includeTextRegex.trim()}")
        }
        if (excludeTextRegex.isNotBlank()) {
            groups.put(singleCondGroup("text", "not_regex", excludeTextRegex.trim()))
            summaryParts.add("屏蔽:${excludeTextRegex.trim()}")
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
