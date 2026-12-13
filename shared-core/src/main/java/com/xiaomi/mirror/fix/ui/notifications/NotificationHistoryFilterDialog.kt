package com.xiaomi.mirror.fix.ui.notifications

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaomi.mirror.fix.ui.layout.AdaptiveGlassDialog
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 筛选对话框。
 *
 * 搜索词走顶栏的覆盖式搜索页（[HistorySearchOverlay]），这里只放无法常驻的维度条件：
 * 每次改动立即回调，列表在对话框背后同步刷新，不需要「应用」按钮。
 *
 * 用对话框而非底部面板，是因为小米的底部面板不处理输入法遮挡；
 * 日后如果往这里加输入框，也不会被贴底布局遮住。
 *
 * 「重置」「完成」固定在对话框底部，中间的条件区独立滚动：
 * 维度多时按钮不会被滚出可视区，用户也不必猜「点空白处才能关闭」。
 *
 * @param matchCount 当前条件匹配到的记录数，作为摘要即时回馈筛选效果
 * @param hasTransportData 宿主是否写过传输途径，没有数据时不展示该维度
 */
@Composable
internal fun HistoryFilterDialog(
    show: Boolean,
    filter: HistoryFilterState,
    devices: List<HistoryDeviceOption>,
    hasTransportData: Boolean,
    matchCount: Int,
    onFilterChange: (HistoryFilterState) -> Unit,
    onDismiss: () -> Unit
) {
    AdaptiveGlassDialog(
        show = show,
        onDismissRequest = onDismiss,
        title = "筛选",
        summary = "当前匹配 $matchCount 条记录，调整后立即生效",
        maxWidth = 460.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                HistoryFilterGroup(
                    title = "来源",
                    options = HistoryChannelFilter.entries.map { it.label to (filter.channel == it) },
                    onSelect = { index ->
                        onFilterChange(filter.copy(channel = HistoryChannelFilter.entries[index]))
                    }
                )

                HistoryFilterGroup(
                    title = "类型",
                    options = HistoryKindFilter.entries.map { it.label to (filter.kind == it) },
                    onSelect = { index ->
                        onFilterChange(filter.copy(kind = HistoryKindFilter.entries[index]))
                    }
                )

                HistoryFilterGroup(
                    title = "方向",
                    options = HistoryDirectionFilter.entries.map { it.label to (filter.direction == it) },
                    onSelect = { index ->
                        onFilterChange(filter.copy(direction = HistoryDirectionFilter.entries[index]))
                    }
                )

                HistoryFilterGroup(
                    title = "状态",
                    options = HistoryStatusFilter.entries.map { it.label to (filter.status == it) },
                    onSelect = { index ->
                        onFilterChange(filter.copy(status = HistoryStatusFilter.entries[index]))
                    }
                )

                if (hasTransportData) {
                    HistoryFilterGroup(
                        title = "连接方式",
                        options = HistoryTransportFilter.entries.map { it.label to (filter.transport == it) },
                        onSelect = { index ->
                            onFilterChange(filter.copy(transport = HistoryTransportFilter.entries[index]))
                        }
                    )
                }

                if (!filter.packageName.isNullOrBlank()) {
                    HistoryFilterGroup(
                        title = "指定应用",
                        options = listOf(
                            "全部应用" to false,
                            (filter.packageLabel?.takeIf { it.isNotBlank() } ?: filter.packageName) to true
                        ),
                        onSelect = { index ->
                            if (index == 0) {
                                onFilterChange(filter.copy(packageName = null, packageLabel = null))
                            }
                        }
                    )
                }

                if (devices.size > 1) {
                    val options = buildList {
                        add("全部设备" to (filter.deviceKey == null))
                        devices.forEach { add("${it.label}（${it.count}）" to (filter.deviceKey == it.key)) }
                    }
                    HistoryFilterGroup(
                        title = "对方设备",
                        options = options,
                        onSelect = { index ->
                            if (index == 0) {
                                onFilterChange(filter.copy(deviceKey = null, deviceLabel = null))
                            } else {
                                val device = devices[index - 1]
                                onFilterChange(filter.copy(deviceKey = device.key, deviceLabel = device.label))
                            }
                        }
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlassDialogButton(
                    onClick = { onFilterChange(HistoryFilterState()) },
                    enabled = filter.hasActiveFilter,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("重置", style = MiuixTheme.textStyles.button, maxLines = 1)
                }
                GlassDialogButton(
                    onClick = onDismiss,
                    role = GlassDialogButtonRole.Primary,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("完成", style = MiuixTheme.textStyles.button, maxLines = 1)
                }
            }
        }
    }
}

/**
 * 一行标题 + 一组可单选标签。
 *
 * 五个筛选维度结构完全一致，抽成同一组件避免重复的 FlowRow 布局代码。
 *
 * @param options 标签文案与该标签是否为当前值
 * @param onSelect 选中的下标
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryFilterGroup(
    title: String,
    options: List<Pair<String, Boolean>>,
    onSelect: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEachIndexed { index, (label, selected) ->
                HistoryFilterChip(
                    text = label,
                    selected = selected,
                    onClick = { onSelect(index) }
                )
            }
        }
    }
}

@Composable
private fun HistoryFilterChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val background = if (selected) {
        MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
    } else {
        MiuixTheme.colorScheme.secondaryContainer
    }
    val contentColor = if (selected) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(background)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = contentColor,
            maxLines = 1
        )
    }
}
