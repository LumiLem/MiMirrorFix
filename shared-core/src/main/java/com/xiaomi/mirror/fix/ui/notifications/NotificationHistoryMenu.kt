package com.xiaomi.mirror.fix.ui.notifications

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.xiaomi.mirror.fix.ui.NotifyHistorySnapshot
import com.xiaomi.mirror.fix.ui.components.AppSymbols
import com.xiaomi.mirror.fix.ui.theme.LocalAppDarkMode
import com.xiaomi.mirror.fix.ui.theme.LocalOverlayBackdrop
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 右上角菜单触发的全部动作。
 *
 * 页面主体只负责展示记录，所有可调节项（记录开关、筛选、导出、清空）都从这里进入，
 * 因此这里的每个回调都应在执行后自行关闭菜单，避免菜单与对话框/面板叠在一起。
 */
internal class HistoryMenuActions(
    val onToggleRecording: () -> Unit,
    val onToggleHideContent: () -> Unit,
    val onOpenFilter: () -> Unit,
    val onCopyAll: () -> Unit,
    val onShare: () -> Unit,
    val onSaveToFile: () -> Unit,
    val onRefresh: () -> Unit,
    val onClearVoiceAssist: () -> Unit,
    val onClearNative: () -> Unit
)

/**
 * 从右上角按钮展开的历史页菜单。
 *
 * 分组顺序按「先看状态、再调视图、最后是破坏性操作」排列：记录开关 → 筛选 → 导出 → 刷新/清空，
 * 这样清空永远不会紧挨着常用开关，减少误触。
 *
 * @param show 菜单是否展开
 * @param anchor 右上角按钮上报的锚点，用于弹出动画的起止位置
 * @param snapshot 当前历史快照，用于回显开关状态
 * @param filter 当前筛选状态，摘要直接拼进「筛选与搜索」条目
 * @param exportedCount 当前筛选结果条数，为 0 时禁用导出条目
 */
@Composable
internal fun BoxScope.HistoryTopBarMenu(
    show: Boolean,
    onDismiss: () -> Unit,
    anchor: GlassPopupAnchor,
    snapshot: NotifyHistorySnapshot,
    filter: HistoryFilterState,
    exportedCount: Int,
    actions: HistoryMenuActions
) {
    val entries = listOf(
        DropdownEntry(
            items = listOf(
                DropdownItem(
                    text = if (snapshot.enabled) "记录通知收发历史（已开启）" else "记录通知收发历史（已关闭）",
                    selected = snapshot.enabled,
                    onClick = actions.onToggleRecording
                ),
                DropdownItem(
                    text = "隐藏标题与正文",
                    selected = snapshot.hideContent,
                    enabled = snapshot.enabled,
                    onClick = actions.onToggleHideContent
                )
            )
        ),
        DropdownEntry(
            items = listOf(
                DropdownItem(
                    text = "筛选与搜索 · ${filter.summary}",
                    summary = if (filter.hasActiveFilter) "点击调整筛选条件或关键词" else null,
                    onClick = actions.onOpenFilter
                )
            )
        ),
        DropdownEntry(
            items = listOf(
                DropdownItem(
                    text = "复制全部（$exportedCount 条）",
                    enabled = exportedCount > 0,
                    onClick = actions.onCopyAll
                ),
                DropdownItem(
                    text = "系统分享…",
                    enabled = exportedCount > 0,
                    onClick = actions.onShare
                ),
                DropdownItem(
                    text = "另存为文件…",
                    enabled = exportedCount > 0,
                    onClick = actions.onSaveToFile
                )
            )
        ),
        DropdownEntry(
            items = listOf(
                DropdownItem(text = "立即刷新", onClick = actions.onRefresh),
                DropdownItem(text = "清空超级小爱历史…", onClick = actions.onClearVoiceAssist),
                DropdownItem(text = "清空原生通知历史…", onClick = actions.onClearNative)
            )
        )
    )

    GlassIconDropdownMenu(
        show = show,
        onDismissRequest = onDismiss,
        anchor = anchor,
        anchorContent = {
            Icon(
                imageVector = AppSymbols.Tune,
                contentDescription = null,
                modifier = Modifier.size(28.dp),
                tint = MiuixTheme.colorScheme.onSurface
            )
        },
        entries = entries,
        backdrop = LocalOverlayBackdrop.current,
        visuals = GlassPopupDefaults.visuals(style = GlassDefaults.style(LocalAppDarkMode.current)),
        // 记录开关需要连续调整两次，选中后保持展开。
        collapseOnSelection = false
    )
}
