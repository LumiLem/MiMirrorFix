package com.xiaomi.mirror.fix.ui.notifications

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaomi.mirror.fix.bridge.NotifyHistoryStore
import com.xiaomi.mirror.fix.ui.NotifyHistoryEntry
import com.xiaomi.mirror.fix.ui.components.BadgeTone
import com.xiaomi.mirror.fix.ui.components.StatusBadge
import com.xiaomi.mirror.fix.ui.layout.AdaptiveSheetOrDialog
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 单条记录的详情面板。
 *
 * 用「字段名 + 字段值」的信息行替代原先整段等宽文本：字段可以逐行长按选中复制，
 * 也能在窄屏底部面板里滚动查看，不必在一个固定高度的小窗里翻找。
 *
 * @param entry 选中的记录，为 null 时面板关闭；关闭动画期间沿用上一次内容避免闪空
 * @param hideContent 隐私模式是否开启；开启时标题与正文在展示与复制时脱敏
 * @param isPackageBlocked 该应用是否已在本机拒收名单中，决定按钮文案
 * @param onToggleBlock 传 null 表示当前记录不支持本机拒收（仅超级小爱收到的通知可操作）
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HistoryDetailSheet(
    entry: NotifyHistoryEntry?,
    hideContent: Boolean,
    isPackageBlocked: Boolean,
    onDismiss: () -> Unit,
    onCopy: (String) -> Unit,
    onToggleBlock: ((Boolean) -> Unit)? = null,
    onFilterByApp: ((packageName: String, appLabel: String) -> Unit)? = null,
    appLabels: Map<String, String> = emptyMap(),
    onRequestDelete: ((NotifyHistoryEntry) -> Unit)? = null
) {
    var lastEntry by remember { mutableStateOf(entry) }
    if (entry != null) lastEntry = entry
    // 存储里保留着完整正文，隐私模式只在这里脱敏：面板、字段行与「复制详情」统一用同一份数据，
    // 否则会出现列表已隐藏、点进详情又看得到的分裂。
    val rawSelected = lastEntry ?: return
    val display = rawSelected.maskedForDisplay(hideContent)
    val appDisplay = display.displayAppName(appLabels)

    val canBlock = display.channel == NotifyHistoryStore.CHANNEL_VA &&
        display.direction == NotifyHistoryStore.DIR_INCOMING &&
        display.packageName.isNotBlank() &&
        onToggleBlock != null

    AdaptiveSheetOrDialog(
        show = entry != null,
        onDismissRequest = onDismiss,
        title = appDisplay,
        summary = historyFullTimestamp(effectiveTimeMs(display))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val isOutgoing = display.direction == NotifyHistoryStore.DIR_OUTGOING
                StatusBadge(
                    text = if (isOutgoing) "发出 ↑" else "收到 ↓",
                    tone = if (isOutgoing) BadgeTone.PRIMARY else BadgeTone.SUCCESS
                )
                StatusBadge(text = channelLabelOf(display), tone = BadgeTone.NEUTRAL)
                val kindLabel = kindLabelOf(display)
                if (kindLabel.isNotEmpty()) {
                    StatusBadge(
                        text = kindLabel,
                        tone = if (kindLabel == "超级岛") BadgeTone.PRIMARY else BadgeTone.SUCCESS
                    )
                }
                StatusBadge(text = statusLabelOf(display.status), tone = statusToneOf(display.status))
                val transport = transportLabelOf(display.transport)
                if (transport.isNotEmpty()) {
                    StatusBadge(text = transport, tone = BadgeTone.NEUTRAL)
                }
                if (display.repeatCount > 1) {
                    StatusBadge(text = "×${display.repeatCount}", tone = BadgeTone.NEUTRAL)
                }
            }

            var debugExpanded by remember(lastEntry?.id) { mutableStateOf(false) }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 360.dp)
            ) {
                SelectionContainer {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        detailRows(display, hideContent, appDisplay).forEach { (label, value, color) ->
                            HistoryInfoLine(label = label, value = value, valueColor = color)
                        }
                        if (display.debugInfo.isNotBlank()) {
                            DisableSelection {
                                Text(
                                    text = if (debugExpanded) "收起技术详情 ▾" else "查看技术详情 ▸",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { debugExpanded = !debugExpanded }
                                        .padding(vertical = 2.dp)
                                )
                            }
                            AnimatedVisibility(visible = debugExpanded) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MiuixTheme.colorScheme.secondaryContainer)
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = display.debugInfo,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val canFilterApp = display.packageName.isNotBlank() && onFilterByApp != null
            val canDelete = rawSelected.id.isNotBlank() && onRequestDelete != null
            if (canBlock && canDelete) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassDialogButton(
                            onClick = { onCopy(buildHistoryDetailText(display)) },
                            role = GlassDialogButtonRole.Normal,
                            insideMargin = PaddingValues(horizontal = 14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("复制详情", style = MiuixTheme.textStyles.button, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (canFilterApp) {
                            GlassDialogButton(
                                onClick = { onFilterByApp?.invoke(display.packageName, appDisplay) },
                                role = GlassDialogButtonRole.Normal,
                                insideMargin = PaddingValues(horizontal = 14.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("只看应用", style = MiuixTheme.textStyles.button, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassDialogButton(
                            onClick = { onRequestDelete?.invoke(rawSelected) },
                            role = GlassDialogButtonRole.Destructive,
                            insideMargin = PaddingValues(horizontal = 14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("删除记录", style = MiuixTheme.textStyles.button, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        GlassDialogButton(
                            onClick = { onToggleBlock?.invoke(!isPackageBlocked) },
                            role = GlassDialogButtonRole.Primary,
                            insideMargin = PaddingValues(horizontal = 14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = if (isPackageBlocked) "移出拒收" else "加入拒收",
                                style = MiuixTheme.textStyles.button,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            } else {
                val actionCount = 1 + (if (canFilterApp) 1 else 0) + (if (canBlock) 1 else 0) + (if (canDelete) 1 else 0)
                val compactMargin = if (actionCount >= 3) PaddingValues(horizontal = 10.dp) else PaddingValues(horizontal = 16.dp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (canDelete) {
                        GlassDialogButton(
                            onClick = { onRequestDelete?.invoke(rawSelected) },
                            role = GlassDialogButtonRole.Destructive,
                            insideMargin = compactMargin,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("删除", style = MiuixTheme.textStyles.button, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    GlassDialogButton(
                        onClick = { onCopy(buildHistoryDetailText(display)) },
                        role = if (canBlock || canFilterApp) GlassDialogButtonRole.Normal else GlassDialogButtonRole.Primary,
                        insideMargin = compactMargin,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("复制详情", style = MiuixTheme.textStyles.button, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (canFilterApp) {
                        GlassDialogButton(
                            onClick = { onFilterByApp?.invoke(display.packageName, appDisplay) },
                            role = if (canBlock) GlassDialogButtonRole.Normal else GlassDialogButtonRole.Primary,
                            insideMargin = compactMargin,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("只看应用", style = MiuixTheme.textStyles.button, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (canBlock) {
                        GlassDialogButton(
                            onClick = { onToggleBlock?.invoke(!isPackageBlocked) },
                            role = GlassDialogButtonRole.Primary,
                            insideMargin = compactMargin,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = if (isPackageBlocked) "移出拒收" else "加入拒收",
                                style = MiuixTheme.textStyles.button,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 「字段名 + 字段值」的信息行，值可长按选中复制。 */
@Composable
private fun HistoryInfoLine(
    label: String,
    value: String,
    valueColor: Color = MiuixTheme.colorScheme.onSurface
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
        Text(
            text = value,
            fontSize = 14.sp,
            color = valueColor
        )
    }
}

/**
 * 详情面板要展示的字段（跳过空值）。
 *
 * 失败记录的诊断说明用错误色，方便在长字段列表里一眼定位原因。
 *
 * @param entry 已经过隐私脱敏的记录
 * @param hideContent 隐私模式是否开启，仅用于把「空白正文」的提示写准确
 */
@Composable
private fun detailRows(
    entry: NotifyHistoryEntry,
    hideContent: Boolean,
    appDisplay: String
): List<Triple<String, String, Color>> {
    val errorColor = MiuixTheme.colorScheme.error
    val normalColor = MiuixTheme.colorScheme.onSurface
    return buildList {
        add(Triple("时间", historyFullTimestamp(effectiveTimeMs(entry)), normalColor))
        if (entry.repeatCount > 1) {
            add(
                Triple(
                    "重复",
                    "×${entry.repeatCount}，最近 ${historyFullTimestamp(entry.lastTimestampMs)}，" +
                        "首次 ${historyFullTimestamp(entry.timestampMs)}",
                    normalColor
                )
            )
        }
        val resolvedName = entry.appName.takeIf { it.isNotBlank() && it != entry.packageName }
            ?: appDisplay.takeIf { it.isNotBlank() && it != entry.packageName }
            ?: entry.appName
        if (resolvedName.isNotBlank()) add(Triple("应用名", resolvedName, normalColor))
        if (entry.packageName.isNotBlank()) add(Triple("包名", entry.packageName, normalColor))
        if (entry.peerName.isNotBlank()) add(Triple("对方设备", entry.peerName, normalColor))
        if (entry.peerId.isNotBlank()) add(Triple("设备 ID", entry.peerId, normalColor))
        val transport = transportLabelOf(entry.transport)
        if (transport.isNotEmpty()) add(Triple("连接方式", transport, normalColor))
        if (entry.title.isNotBlank()) add(Triple("标题", entry.title, normalColor))
        if (entry.content.isNotBlank()) add(Triple("正文", entry.content, normalColor))
        if (entry.title.isBlank() && entry.content.isBlank()) {
            add(
                Triple(
                    "正文",
                    if (hideContent) "已在隐私模式下隐藏" else "该通知没有正文内容",
                    normalColor
                )
            )
        }
        if (entry.reason.isNotBlank()) {
            add(Triple("状态说明", entry.reason, if (entry.status == NotifyHistoryStore.STATUS_FAILED) errorColor else normalColor))
        }
        if (entry.extra.isNotBlank()) add(Triple("补充信息", entry.extra, normalColor))
    }
}
