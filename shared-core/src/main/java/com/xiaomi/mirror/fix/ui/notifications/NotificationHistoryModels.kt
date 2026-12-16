package com.xiaomi.mirror.fix.ui.notifications

import com.xiaomi.mirror.fix.bridge.NotifyHistoryStore
import com.xiaomi.mirror.fix.ui.NotifyHistoryEntry
import com.xiaomi.mirror.fix.ui.components.BadgeTone
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** 转发来源筛选：key 直接对应写入历史记录的 channel 字段。 */
internal enum class HistoryChannelFilter(val label: String, val key: String?) {
    ALL("全部来源", null),
    VOICE_ASSIST("超级小爱", NotifyHistoryStore.CHANNEL_VA),
    NATIVE("原生通知", NotifyHistoryStore.CHANNEL_MILINK)
}

internal enum class HistoryDirectionFilter(val label: String, val key: String?) {
    ALL("全部方向", null),
    OUTGOING("发出", NotifyHistoryStore.DIR_OUTGOING),
    INCOMING("收到", NotifyHistoryStore.DIR_INCOMING)
}

internal enum class HistoryStatusFilter(val label: String, val key: String?) {
    ALL("全部状态", null),
    FAILED("失败", NotifyHistoryStore.STATUS_FAILED),
    BLOCKED("拦截", NotifyHistoryStore.STATUS_BLOCKED),
    SKIPPED("跳过", NotifyHistoryStore.STATUS_SKIPPED),
    SENT("已发出", NotifyHistoryStore.STATUS_SENT),
    RECEIVED("已收到", NotifyHistoryStore.STATUS_RECEIVED)
}

internal enum class HistoryTransportFilter(val label: String, val key: String?) {
    ALL("全部方式", null),
    NEARBY("附近直连", NotifyHistoryStore.TRANSPORT_NEARBY),
    CLOUD("云端", NotifyHistoryStore.TRANSPORT_CLOUD),
    REDIRECT("转附近直连", NotifyHistoryStore.TRANSPORT_REDIRECT_LOCAL)
}

internal enum class HistoryKindFilter(val label: String) {
    ALL("全部类型"),
    FOCUS_ISLAND("超级岛"),
    VERIFY_CODE("验证码"),
    NORMAL("普通通知")
}

/**
 * 对端设备筛选项。
 *
 * @param key 用于匹配记录的 peerId（缺失时退化为 peerName）
 * @param label 展示给用户的设备名
 * @param count 该设备当前记录条数，用于让用户判断是否值得筛选
 */
internal data class HistoryDeviceOption(
    val key: String,
    val label: String,
    val count: Int
)

/**
 * 历史页的全部可调节视图状态。
 *
 * 单一数据类承载所有筛选维度，菜单摘要、筛选面板与列表过滤共用同一份状态，
 * 避免出现「面板显示已筛选、列表却按另一份状态过滤」这类不一致。
 */
internal data class HistoryFilterState(
    val channel: HistoryChannelFilter = HistoryChannelFilter.ALL,
    val direction: HistoryDirectionFilter = HistoryDirectionFilter.ALL,
    val status: HistoryStatusFilter = HistoryStatusFilter.ALL,
    val transport: HistoryTransportFilter = HistoryTransportFilter.ALL,
    val kind: HistoryKindFilter = HistoryKindFilter.ALL,
    val deviceKey: String? = null,
    val deviceLabel: String? = null,
    val packageName: String? = null,
    val packageLabel: String? = null,
    val query: String = ""
) {
    /** 是否有任何维度偏离默认值；用于控制「重置筛选」入口是否出现。 */
    val hasActiveFilter: Boolean
        get() = hasDialogFilter || query.isNotBlank()

    /** 是否激活了除搜索关键词之外的维度筛选，用于主列表与搜索空状态联动提示。 */
    val hasDialogFilter: Boolean
        get() = channel != HistoryChannelFilter.ALL ||
            direction != HistoryDirectionFilter.ALL ||
            status != HistoryStatusFilter.ALL ||
            transport != HistoryTransportFilter.ALL ||
            kind != HistoryKindFilter.ALL ||
            deviceKey != null ||
            !packageName.isNullOrBlank()

    /** 清除除关键词以外的所有维度筛选条件，保留搜索框输入。 */
    fun clearDialogFilters(): HistoryFilterState = HistoryFilterState(query = query)

    /** 供右上角菜单与快捷状态条使用的筛选摘要。 */
    val summary: String
        get() {
            val parts = buildList {
                if (channel != HistoryChannelFilter.ALL) add(channel.label)
                if (direction != HistoryDirectionFilter.ALL) add(direction.label)
                if (status != HistoryStatusFilter.ALL) add(status.label)
                if (transport != HistoryTransportFilter.ALL) add(transport.label)
                if (kind != HistoryKindFilter.ALL) add(kind.label)
                if (deviceKey != null) add(deviceLabel?.takeIf { it.isNotBlank() } ?: "指定设备")
                if (!packageName.isNullOrBlank()) add(packageLabel?.takeIf { it.isNotBlank() } ?: packageName)
                if (query.isNotBlank()) add("搜索「$query」")
            }
            return if (parts.isEmpty()) "全部记录" else parts.joinToString(" · ")
        }

    /**
     * 当前筛选条件是否命中某条记录。
     *
     * @param entry 要判断的记录（隐私模式下调用方应传入已脱敏的副本）
     * @param appLabels 包名 → 应用名兑底表；记录里没写应用名时，用户看到的和能搜到的必须是同一个名字
     */
    fun matches(entry: NotifyHistoryEntry, appLabels: Map<String, String> = emptyMap()): Boolean =
        matchesPrepared(entry, appLabels, query.trim().lowercase())

    fun filterEntries(
        entries: List<NotifyHistoryEntry>,
        hideContent: Boolean,
        appLabels: Map<String, String> = emptyMap()
    ): List<NotifyHistoryEntry> {
        val needle = query.trim().lowercase()
        val hasPredicates = hasDialogFilter || needle.isNotEmpty()
        if (!hasPredicates) return entries
        return entries.filter { raw ->
            val target = if (hideContent) raw.maskedForDisplay(true) else raw
            matchesPrepared(target, appLabels, needle)
        }
    }

    private fun matchesPrepared(
        entry: NotifyHistoryEntry,
        appLabels: Map<String, String>,
        needle: String
    ): Boolean {
        if (channel.key != null && entry.channel != channel.key) return false
        if (direction.key != null && entry.direction != direction.key) return false
        if (status.key != null && entry.status != status.key) return false
        if (transport.key != null && entry.transport != transport.key) return false
        if (kind != HistoryKindFilter.ALL && historyKindOf(entry) != kind) return false
        if (deviceKey != null && entry.deviceKey() != deviceKey) return false
        if (!packageName.isNullOrBlank() && entry.packageName != packageName) return false
        if (needle.isEmpty()) return true
        return entry.displayAppName(appLabels).lowercase().contains(needle) ||
            entry.packageName.lowercase().contains(needle) ||
            entry.peerName.lowercase().contains(needle) ||
            entry.peerId.lowercase().contains(needle) ||
            entry.title.lowercase().contains(needle) ||
            entry.content.lowercase().contains(needle) ||
            entry.reason.lowercase().contains(needle) ||
            entry.extra.lowercase().contains(needle) ||
            channelLabelOf(entry).contains(needle) ||
            statusLabelOf(entry.status).contains(needle) ||
            transportLabelOf(entry.transport).contains(needle) ||
            kindLabelOf(entry).contains(needle)
    }
}

/** 记录归属的设备键；peerId 与 peerName 都缺失时返回空串。 */
internal fun NotifyHistoryEntry.deviceKey(): String = peerId.ifBlank { peerName }

/**
 * 隐私模式（「隐藏标题与正文」）的展示脱敏：只抹掉用于展示/导出/检索的副本，不动存储里的原记录。
 *
 * 之所以在展示层做而不是在开关切换时清库：清库是单向的，误触一次就把历史正文永久删掉，
 * 关掉开关后也只剩空洞行；展示层脱敏则开关来回切换都能恢复。
 */
internal fun NotifyHistoryEntry.maskedForDisplay(hideContent: Boolean): NotifyHistoryEntry =
    if (hideContent) copy(title = "", content = "") else this

/**
 * 卡片标题用的应用名。
 *
 * 记录里的 appName 由宿主进程解析，宿主拿不到 PackageManager 时会退回包名（或为空）；
 * 因此当 appName 为空或与包名相同时，再用调用方传入的标签表兜一层，最后才显示包名。
 * 完整包名仍保留在详情面板里，卡片只展示用户认得的东西。
 *
 * @param labels 包名 → 应用名，由页面按本机应用表与预置表构建
 */
internal fun NotifyHistoryEntry.displayAppName(labels: Map<String, String>): String {
    val recorded = appName.trim()
    if (recorded.isNotEmpty() && recorded != packageName) return recorded
    return labels[packageName]?.takeIf { it.isNotBlank() } ?: packageName.ifBlank { "系统通知" }
}

/** 重复记录被折叠后应以最近一次的时间参与排序与分组。 */
internal fun effectiveTimeMs(entry: NotifyHistoryEntry): Long =
    maxOf(entry.timestampMs, entry.lastTimestampMs)

internal fun channelLabelOf(entry: NotifyHistoryEntry): String =
    if (entry.channel == NotifyHistoryStore.CHANNEL_VA) "超级小爱" else "原生通知"

internal fun directionLabelOf(entry: NotifyHistoryEntry): String =
    if (entry.direction == NotifyHistoryStore.DIR_OUTGOING) "发出" else "收到"

internal fun isWithdrawnEntry(entry: NotifyHistoryEntry): Boolean =
    entry.reason.contains("自动撤回") ||
        entry.reason.contains("已同步撤回") ||
        entry.debugInfo.contains("withdrawn=1")

internal fun statusLabelOf(status: String): String = when (status) {
    NotifyHistoryStore.STATUS_SENT -> "已发出"
    NotifyHistoryStore.STATUS_RECEIVED -> "已收到"
    NotifyHistoryStore.STATUS_BLOCKED -> "已拦截"
    NotifyHistoryStore.STATUS_SKIPPED -> "已跳过"
    NotifyHistoryStore.STATUS_FAILED -> "失败"
    NotifyHistoryStore.STATUS_DEBUG -> "调试"
    else -> status.ifBlank { "记录" }
}

internal fun statusLabelOf(entry: NotifyHistoryEntry): String =
    if (isWithdrawnEntry(entry)) "已撤回" else statusLabelOf(entry.status)

internal fun statusToneOf(status: String): BadgeTone = when (status) {
    NotifyHistoryStore.STATUS_SENT -> BadgeTone.PRIMARY
    NotifyHistoryStore.STATUS_RECEIVED -> BadgeTone.SUCCESS
    NotifyHistoryStore.STATUS_BLOCKED -> BadgeTone.WARNING
    NotifyHistoryStore.STATUS_FAILED -> BadgeTone.ERROR
    else -> BadgeTone.NEUTRAL
}

internal fun statusToneOf(entry: NotifyHistoryEntry): BadgeTone =
    if (isWithdrawnEntry(entry)) BadgeTone.NEUTRAL else statusToneOf(entry.status)

private val REDUNDANT_CARD_REASONS = setOf(
    "已通过云端发出",
    "已通过云端发出 · 含焦点样式",
    "已通过云端发出 · 验证码",
    "已通过附近直连发出",
    "已通过附近直连发出 · 含焦点样式",
    "已通过附近直连发出 · 验证码",
    "已发出 · 普通通知",
    "已发出 · 超级岛样式",
    "已发出 · 兼容超级岛",
    "已发出 · 验证码",
    "已收到 · 普通通知",
    "已收到 · 超级岛样式",
    "已收到 · 兼容超级岛",
    "已收到 · 验证码",
    "已收到 · 弹窗展示",
    "已收到 · 弹窗展示 · 含焦点样式",
    "已收到 · 弹窗展示 · 验证码",
    "已收到 · 支持小窗打开镜像",
    "已收到 · 支持小窗打开镜像 · 含焦点样式",
    "已收到 · 支持小窗打开镜像 · 验证码"
)

/**
 * 卡片底部的补充说明：成功记录若仅重复状态、连接方式与类型标签，则在卡片上省略，
 * 点进详情面板仍可查看完整原文；异常状态、重定向降级与自动撤回提示则保留展示。
 */
internal fun cardReasonSummary(entry: NotifyHistoryEntry): String {
    val clean = entry.reason.trim()
    if (clean.isEmpty()) return ""
    if (entry.status != NotifyHistoryStore.STATUS_SENT &&
        entry.status != NotifyHistoryStore.STATUS_RECEIVED
    ) {
        return clean
    }
    if (isWithdrawnEntry(entry)) return clean
    if (clean in REDUNDANT_CARD_REASONS) return ""
    return clean
}

internal fun transportLabelOf(transport: String): String = when (transport) {
    NotifyHistoryStore.TRANSPORT_CLOUD -> "云端"
    NotifyHistoryStore.TRANSPORT_NEARBY -> "附近直连"
    NotifyHistoryStore.TRANSPORT_REDIRECT_LOCAL -> "转附近直连"
    else -> ""
}

internal fun historyKindOf(entry: NotifyHistoryEntry): HistoryKindFilter {
    val meta = "${entry.reason} ${entry.extra}"
    return when {
        meta.contains("验证码") && !meta.contains("超级岛/验证码") -> HistoryKindFilter.VERIFY_CODE
        meta.contains("超级岛") || meta.contains("焦点") -> HistoryKindFilter.FOCUS_ISLAND
        else -> HistoryKindFilter.NORMAL
    }
}

internal fun kindLabelOf(entry: NotifyHistoryEntry): String = when (historyKindOf(entry)) {
    HistoryKindFilter.FOCUS_ISLAND -> "超级岛"
    HistoryKindFilter.VERIFY_CODE -> "验证码"
    HistoryKindFilter.NORMAL, HistoryKindFilter.ALL -> ""
}

/** 同时刻内展示用：当天只显示时分秒，跨天补上日期。 */
internal fun historyTimestamp(tsMs: Long): String {
    if (tsMs <= 0L) return ""
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { timeInMillis = tsMs }
    val sameDay = now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
    val pattern = if (sameDay) "HH:mm:ss" else "MM-dd HH:mm:ss"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(tsMs))
}

/** 批量按自然日分组：在循环外复用 Calendar 与 SimpleDateFormat，避免大量历史时重复分配对象。 */
internal fun groupHistoryEntriesByDay(
    entries: List<NotifyHistoryEntry>
): List<Pair<String, List<NotifyHistoryEntry>>> {
    if (entries.isEmpty()) return emptyList()
    val locale = Locale.getDefault()
    val todayCal = Calendar.getInstance()
    val todayYear = todayCal.get(Calendar.YEAR)
    todayCal.set(Calendar.HOUR_OF_DAY, 0)
    todayCal.set(Calendar.MINUTE, 0)
    todayCal.set(Calendar.SECOND, 0)
    todayCal.set(Calendar.MILLISECOND, 0)
    val todayStartMs = todayCal.timeInMillis

    val targetCal = Calendar.getInstance()
    val sameYearFmt = SimpleDateFormat("M月d日", locale)
    val otherYearFmt = SimpleDateFormat("yyyy年M月d日", locale)
    val dayLabelCache = HashMap<Long, String>()

    var prevDayStart = Long.MIN_VALUE
    var prevDayEnd = Long.MIN_VALUE
    var prevLabel = ""

    val groups = LinkedHashMap<String, MutableList<NotifyHistoryEntry>>()
    entries.forEach { entry ->
        val tsMs = effectiveTimeMs(entry)
        val dayLabel = when {
            tsMs <= 0L -> "更早"
            tsMs in prevDayStart until prevDayEnd -> prevLabel
            else -> {
                targetCal.timeInMillis = tsMs
                val targetYear = targetCal.get(Calendar.YEAR)
                targetCal.set(Calendar.HOUR_OF_DAY, 0)
                targetCal.set(Calendar.MINUTE, 0)
                targetCal.set(Calendar.SECOND, 0)
                targetCal.set(Calendar.MILLISECOND, 0)
                val dayStart = targetCal.timeInMillis
                targetCal.add(Calendar.DAY_OF_MONTH, 1)
                val dayEnd = targetCal.timeInMillis
                val resolved = dayLabelCache.getOrPut(dayStart) {
                    val dayDiff = daysBetween(dayStart, todayStartMs)
                    when {
                        dayDiff == 0L -> "今天"
                        dayDiff == 1L -> "昨天"
                        todayYear == targetYear -> sameYearFmt.format(Date(dayStart))
                        else -> otherYearFmt.format(Date(dayStart))
                    }
                }
                prevDayStart = dayStart
                prevDayEnd = dayEnd
                prevLabel = resolved
                resolved
            }
        }
        groups.getOrPut(dayLabel) { mutableListOf() }.add(entry)
    }
    return groups.toList()
}

/**
 * 列表分组标题：今天 / 昨天 / 具体日期。
 *
 * 「昨天」按自然日相差 1 天计算，而不是 DAY_OF_YEAR 相减——后者在跨年时（12-31 → 01-01）
 * 会算出负值，导致元旦当天把昨天的记录标成「2025年12月31日」。
 */
internal fun historyDayLabel(tsMs: Long): String {
    if (tsMs <= 0L) return "更早"
    val today = Calendar.getInstance()
    val target = Calendar.getInstance().apply { timeInMillis = tsMs }
    val sameYear = today.get(Calendar.YEAR) == target.get(Calendar.YEAR)
    val dayDiff = daysBetween(startOfDay(tsMs), startOfDay(today.timeInMillis))
    return when {
        dayDiff == 0L -> "今天"
        dayDiff == 1L -> "昨天"
        sameYear -> SimpleDateFormat("M月d日", Locale.getDefault()).format(Date(tsMs))
        else -> SimpleDateFormat("yyyy年M月d日", Locale.getDefault()).format(Date(tsMs))
    }
}

/** 当天 00:00:00.000 的时间戳，用于按自然日比较而不是按 24 小时相减。 */
private fun startOfDay(tsMs: Long): Long {
    val calendar = Calendar.getInstance().apply {
        timeInMillis = tsMs
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    return calendar.timeInMillis
}

/**
 * 两个自然日零点之间相差的天数（今天 - 目标）。
 *
 * 用「四舍五入到最近一天」而非整除：夏令时切换当天的自然日只有 23 或 25 小时，
 * 直接整除会把 25 小时算成 2 天，让「昨天」变成具体日期。
 */
private fun daysBetween(fromMs: Long, toMs: Long): Long {
    val diff = toMs - fromMs
    return Math.floorDiv(diff + 43_200_000L, 86_400_000L)
}

internal fun historyFullTimestamp(tsMs: Long): String {
    if (tsMs <= 0L) return ""
    return SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault()).format(Date(tsMs))
}

/**
 * 导出/分享用纯文本。
 *
 * 隐私模式打开时这里逐条脱敏，而不是依赖「记录时本来就没写正文」：
 * 已有记录是带着正文存下来的，不做展示层脱敏就会从导出文件里泄露出去。
 */
internal fun buildHistoryExport(
    entries: List<NotifyHistoryEntry>,
    hideContent: Boolean,
    envSummary: String = ""
): String = buildString {
    appendLine("MiMirrorFix 通知收发历史导出")
    appendLine("导出时间: ${historyFullTimestamp(System.currentTimeMillis())}")
    appendLine("记录条数: ${entries.size}${if (hideContent) "（隐私模式：标题与正文已隐藏）" else ""}")
    if (envSummary.isNotBlank()) {
        appendLine("运行环境: ${envSummary.trim()}")
    }
    appendLine("----------------------------------------")
    entries.map { it.maskedForDisplay(hideContent) }.forEach { entry ->
        val time = historyFullTimestamp(effectiveTimeMs(entry))
        appendLine("[$time] ${channelLabelOf(entry)} / ${directionLabelOf(entry)} / ${statusLabelOf(entry.status)}")
        appendLine("  应用: ${entry.appName.ifBlank { entry.packageName }}")
        if (entry.packageName.isNotBlank()) appendLine("  包名: ${entry.packageName}")
        val peer = entry.peerName.ifBlank { entry.peerId }
        if (peer.isNotBlank()) appendLine("  设备: $peer")
        if (entry.transport.isNotBlank()) appendLine("  传输: ${transportLabelOf(entry.transport)}")
        if (entry.title.isNotBlank()) appendLine("  标题: ${entry.title}")
        if (entry.content.isNotBlank()) appendLine("  正文: ${entry.content}")
        if (entry.reason.isNotBlank()) appendLine("  说明: ${entry.reason}")
        if (entry.extra.isNotBlank()) appendLine("  附加: ${entry.extra}")
        if (entry.debugInfo.isNotBlank()) appendLine("  调试: ${entry.debugInfo}")
        if (entry.repeatCount > 1) {
            appendLine("  重复: ${entry.repeatCount} 次，最近 ${historyFullTimestamp(entry.lastTimestampMs)}")
        }
    }
}.trimEnd()

/** 单条记录的可复制文本，用于详情面板的「复制详情」。 */
internal fun buildHistoryDetailText(entry: NotifyHistoryEntry): String = buildString {
    appendLine("时间: ${historyFullTimestamp(effectiveTimeMs(entry))}")
    if (entry.repeatCount > 1) {
        appendLine("首次: ${historyFullTimestamp(entry.timestampMs)}")
    }
    appendLine("来源: ${channelLabelOf(entry)}")
    appendLine("方向: ${directionLabelOf(entry)}")
    appendLine("状态: ${statusLabelOf(entry.status)}")
    if (entry.repeatCount > 1) {
        appendLine("重复: ${entry.repeatCount} 次，最近 ${historyFullTimestamp(entry.lastTimestampMs)}")
    }
    if (entry.transport.isNotBlank()) appendLine("连接方式: ${transportLabelOf(entry.transport)}")
    if (entry.appName.isNotBlank()) appendLine("应用名: ${entry.appName}")
    if (entry.packageName.isNotBlank()) appendLine("包名: ${entry.packageName}")
    if (entry.peerName.isNotBlank()) appendLine("对方设备: ${entry.peerName}")
    if (entry.peerId.isNotBlank()) appendLine("设备 ID: ${entry.peerId}")
    if (entry.title.isNotBlank()) appendLine("标题: ${entry.title}")
    if (entry.content.isNotBlank()) appendLine("正文: ${entry.content}")
    if (entry.reason.isNotBlank()) appendLine("状态说明: ${entry.reason}")
    if (entry.extra.isNotBlank()) appendLine("补充信息: ${entry.extra}")
    if (entry.debugInfo.isNotBlank()) append("技术详情: ${entry.debugInfo}")
}.trim()
