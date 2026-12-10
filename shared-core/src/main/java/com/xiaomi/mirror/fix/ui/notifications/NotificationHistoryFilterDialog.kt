package com.xiaomi.mirror.fix.ui.notifications

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 筛选与搜索对话框。
 *
 * 从右上角菜单进入，承载所有「视图」维度的调节项，因此页面主体可以只保留记录列表。
 * 每次改动立即回调，列表在对话框背后同步刷新，不需要「应用」按钮。
 *
 * 这里用对话框而非底部面板，是因为面板内要放搜索输入框：对话框由宿主窗口承载，
 * 键盘弹出时不会被底部面板的贴底布局遮挡。
 *
 * @param matchCount 当前条件匹配到的记录数，作为摘要即时反馈筛选效果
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
        title = "筛选与搜索",
        summary = "当前匹配 $matchCount 条记录，调整后立即生效",
        maxWidth = 460.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            TextField(
                value = filter.query,
                onValueChange = { onFilterChange(filter.copy(query = it)) },
                label = "搜索应用、包名、设备、标题或诊断说明",
                useLabelAsPlaceholder = true,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            HistoryFilterGroup(
                title = "通道",
                options = HistoryChannelFilter.entries.map { it.label to (filter.channel == it) },
                onSelect = { index ->
                    onFilterChange(filter.copy(channel = HistoryChannelFilter.entries[index]))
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
                    title = "传输途径",
                    options = HistoryTransportFilter.entries.map { it.label to (filter.transport == it) },
                    onSelect = { index ->
                        onFilterChange(filter.copy(transport = HistoryTransportFilter.entries[index]))
                    }
                )
            }

            if (devices.size > 1) {
                val options = buildList {
                    add("全部设备" to (filter.deviceKey == null))
                    devices.forEach { add("${it.label}（${it.count}）" to (filter.deviceKey == it.key)) }
                }
                HistoryFilterGroup(
                    title = "对端设备",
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

            TextButton(
                text = "重置全部筛选",
                onClick = { onFilterChange(HistoryFilterState()) },
                enabled = filter.hasActiveFilter,
                modifier = Modifier.fillMaxWidth()
            )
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
