package com.xiaomi.mirror.fix.ui.notifications

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.xiaomi.mirror.fix.ui.HistoryRetentionPolicy
import com.xiaomi.mirror.fix.ui.NotifyHistorySnapshot
import com.xiaomi.mirror.fix.ui.components.AppSymbols
import com.xiaomi.mirror.fix.ui.theme.LocalAppDarkMode
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 右上角菜单触发的全部动作。
 *
 * 页面主体只负责展示记录，所有可调节项（记录开关、筛选、导出、清空）都从这里进入，
 * 因此这里的每个回调都应在执行后自行关闭菜单，避免菜单与对话框/确认框叠在一起。
 */
internal class HistoryMenuActions(
    val onToggleRecording: () -> Unit,
    val onToggleHideContent: () -> Unit,
    val onOpenFilter: () -> Unit,
    val onUpdateRetention: (HistoryRetentionPolicy) -> Unit,
    val onToggleDebugLog: () -> Unit,
    val onCopyAll: () -> Unit,
    val onShare: () -> Unit,
    val onSaveToFile: () -> Unit,
    val onClearVoiceAssist: () -> Unit,
    val onClearNative: () -> Unit
)

/**
 * 从右上角按钮展开的历史页菜单。
 *
 * 分组顺序按「先看状态、再调视图、最后是破坏性操作」排列：记录开关 → 筛选 → 导出 → 清空。
 * 导出与清空各收进二级菜单（与 NetProxy 日志页、HyperIsland 规则页一致）。
 * 一级固定 5 行：miuix 弹层视口按内容的「有界内在高度」估算（只采样前 8 个可组合项），
 * 行数再多就会把最后一行夹掉；刷新这类别处也能触发的动作因此不进菜单：
 * 列表每 20 秒静默刷新一次，断开通道时页内横幅也带「立即刷新」。
 *
 * @param show 菜单是否展开
 * @param anchor 右上角按钮上报的锚点，用于弹出动画的起止位置
 * @param snapshot 当前历史快照，用于回显开关状态
 * @param filter 当前筛选状态，作为「筛选与搜索」条目的副标题回显
 * @param exportedCount 当前筛选结果条数，为 0 时禁用导出条目
 * @param backdrop 菜单面板采样的图层，必须是不包含菜单自身的图层，否则会闪退
 */
@Composable
internal fun BoxScope.HistoryTopBarMenu(
    show: Boolean,
    onDismiss: () -> Unit,
    anchor: GlassPopupAnchor,
    backdrop: Backdrop?,
    snapshot: NotifyHistorySnapshot,
    filter: HistoryFilterState,
    exportedCount: Int,
    actions: HistoryMenuActions
) {
    val hasExportable = exportedCount > 0
    val entries = listOf(
        DropdownEntry(
            items = listOf(
                DropdownItem(
                    text = "记录历史",
                    summary = if (snapshot.enabled) "已开启" else "已关闭",
                    selected = snapshot.enabled,
                    onClick = actions.onToggleRecording
                ),
                DropdownItem(
                    text = "隐私模式",
                    summary = "隐藏标题与正文",
                    selected = snapshot.hideContent,
                    // 不受采集开关限制：该选项也会影响已有记录在列表中的展示，关闭采集后仍需可调。
                    onClick = actions.onToggleHideContent
                )
            )
        ),
        DropdownEntry(
            items = listOf(
                DropdownItem(
                    text = "筛选",
                    summary = filter.summary,
                    onClick = actions.onOpenFilter
                ),
                DropdownItem(
                    text = "记录选项",
                    summary = if (snapshot.debugLog) {
                        "保留${snapshot.retentionPolicy.label} · 调试日志"
                    } else {
                        "保留${snapshot.retentionPolicy.label}"
                    },
                    children = HistoryRetentionPolicy.entries.map { policy ->
                        DropdownItem(
                            text = "保留 ${policy.label}",
                            summary = policy.detail,
                            selected = snapshot.retentionPolicy == policy,
                            onClick = { actions.onUpdateRetention(policy) }
                        )
                    } + DropdownItem(
                        text = "调试日志",
                        summary = "排查问题时记录技术信息",
                        selected = snapshot.debugLog,
                        onClick = actions.onToggleDebugLog
                    )
                )
            )
        ),
        DropdownEntry(
            items = listOf(
                DropdownItem(
                    text = "导出记录",
                    summary = if (hasExportable) "当前 $exportedCount 条" else "暂无可导出记录",
                    enabled = hasExportable,
                    children = listOf(
                        DropdownItem(text = "复制全部（$exportedCount 条）", onClick = actions.onCopyAll),
                        DropdownItem(text = "系统分享…", onClick = actions.onShare),
                        DropdownItem(text = "另存为文件…", onClick = actions.onSaveToFile)
                    )
                ),
                DropdownItem(
                    text = "清空历史",
                    children = listOf(
                        DropdownItem(text = "仅清空超级小爱…", onClick = actions.onClearVoiceAssist),
                        DropdownItem(text = "仅清空原生通知…", onClick = actions.onClearNative)
                    )
                )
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
        // 采样「列表图层」而不是 Activity 图层：菜单内联渲染在 Activity 图层内，
        // 采样一个包含自己的图层会让小米 hwui 的背景模糊链递归到栈溢出（点菜单闪退）。
        backdrop = backdrop,
        visuals = GlassPopupDefaults.visuals(style = GlassDefaults.style(LocalAppDarkMode.current)),
        // 记录开关需要连续调整两次，选中后保持展开。
        collapseOnSelection = false
    )
}
