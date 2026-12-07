package com.xiaomi.mirror.fix.ui.notifications

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaomi.mirror.fix.ui.ForwardRuleInfo
import com.xiaomi.mirror.fix.ui.NotificationSolutionMode
import com.xiaomi.mirror.fix.ui.PresetAppCatalog
import com.xiaomi.mirror.fix.ui.RemoteDeviceInfo
import com.xiaomi.mirror.fix.ui.VoiceAssistStatus
import com.xiaomi.mirror.fix.ui.components.BadgeTone
import com.xiaomi.mirror.fix.ui.components.DeviceListItemRow
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun FocusIslandPreferences(
    syncFocusIsland: Boolean,
    onToggleSyncFocusIsland: (Boolean) -> Unit,
    focusSystemUiEnhanced: Boolean,
    onToggleFocusSystemUiEnhanced: (Boolean) -> Unit,
    disabledSummary: String
) {
    SwitchPreference(
        title = "同步超级岛 / 焦点样式",
        summary = when {
            !syncFocusIsland -> disabledSummary
            focusSystemUiEnhanced -> "已开启：双端同步焦点样式与图标（当前使用系统界面增强排版）"
            else -> "已开启：标准模式同步焦点参数与源应用图标（图标位于左侧头像位，下方可开启增强模式）"
        },
        checked = syncFocusIsland,
        onCheckedChange = onToggleSyncFocusIsland
    )
    SwitchPreference(
        title = "焦点通知增强模式 (Hook 系统界面)",
        summary = when {
            focusSystemUiEnhanced && syncFocusIsland ->
                "已开启（增强模式）：Hook 接收端系统界面超级岛插件，在原生右侧小图标槽位直接绘制源应用彩色图标，使卡片排版与手机端完全一致。需在接收端 LSPosed 勾选「系统界面 (com.android.systemui)」并重启系统界面；关闭后立即回退标准模式。"
            focusSystemUiEnhanced ->
                "已开启但暂未生效：需同时开启上方「同步超级岛 / 焦点样式」，并在接收端 LSPosed 勾选「系统界面 (com.android.systemui)」后重启系统界面。"
            else ->
                "默认不开启（标准兜底模式）：无需勾选系统界面作用域，零侵入 SystemUI 进程，由超级小爱在卡片左侧头像位展示源应用彩色图标。\n开启后将在接收端 Hook 系统界面插件，将图标还原至与手机端一致的右侧原生图标位，并兼容无头像槽位模板（需在接收端 LSPosed 勾选 com.android.systemui 并重启系统界面）。"
        },
        checked = focusSystemUiEnhanced,
        onCheckedChange = { enabled ->
            if (enabled && !syncFocusIsland) {
                onToggleSyncFocusIsland(true)
            }
            onToggleFocusSystemUiEnhanced(enabled)
        }
    )
}

internal fun LazyListScope.voiceAssistCoreItems(
    isTabletView: Boolean,
    solutionMode: NotificationSolutionMode,
    vaStatus: VoiceAssistStatus,
    rules: List<ForwardRuleInfo>,
    bypassLockScreen: Boolean,
    syncFocusIsland: Boolean,
    focusSystemUiEnhanced: Boolean,
    showTabletVaRulesExpanded: Boolean,
    onToggleTabletVaRulesExpanded: (Boolean) -> Unit,
    onToggleBypassLockScreen: (Boolean) -> Unit,
    onToggleSyncFocusIsland: (Boolean) -> Unit,
    onToggleFocusSystemUiEnhanced: (Boolean) -> Unit,
    onGrantNls: () -> Unit,
    onOpenNlsSettings: () -> Unit
) {
    val compactOnTablet = isTabletView &&
        solutionMode != NotificationSolutionMode.BOTH_ALL &&
        !showTabletVaRulesExpanded &&
        rules.isEmpty()

    if (compactOnTablet) {
        item(key = "va_tablet_compact_title") { SmallTitle(text = "超级小爱 · 平板接收 (com.miui.voiceassist)") }
        item(key = "va_tablet_compact_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                BasicComponent(
                    title = if (vaStatus.alive) "超级小爱 Bridge 已挂载" else "超级小爱 Bridge 未连接",
                    summary = "规则通常在手机端配置；平板保持挂载即可同步超级岛样式"
                )
                FocusIslandPreferences(
                    syncFocusIsland = syncFocusIsland,
                    onToggleSyncFocusIsland = onToggleSyncFocusIsland,
                    focusSystemUiEnhanced = focusSystemUiEnhanced,
                    onToggleFocusSystemUiEnhanced = onToggleFocusSystemUiEnhanced,
                    disabledSummary = "已关闭：按常规通知显示"
                )
                ArrowPreference(
                    title = "展开平板端转发规则",
                    summary = "仅平板 → 手机反向转发时需要",
                    onClick = { onToggleTabletVaRulesExpanded(true) }
                )
            }
        }
        return
    }

    val headerTitle = if (isTabletView) {
        "超级小爱 · 平板反向转发 (com.miui.voiceassist)"
    } else {
        "超级小爱转发 (com.miui.voiceassist)"
    }
    item(key = "va_core_title") { SmallTitle(text = headerTitle) }

    item(key = "va_core_card") {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        ) {
            val bridgeSummary = if (vaStatus.alive) {
                buildString {
                    append("PID ${vaStatus.pid} · ")
                    append("规则:${if (vaStatus.hasStore) "就绪" else "待建"} · ")
                    append("通道:${if (vaStatus.hasDeviceService) "就绪" else "待连"} · ")
                    append("监听:${if (vaStatus.nlsGranted) "已授权" else "未授权"}")
                    if (vaStatus.localDeviceName.isNotBlank()) {
                        append("\n本机: ${vaStatus.localDeviceName}")
                    }
                }
            } else {
                vaStatus.error ?: "超级小爱未连接（请在 LSPosed 勾选 com.miui.voiceassist 并重启）"
            }

            BasicComponent(
                title = if (vaStatus.alive) "超级小爱 Bridge 已挂载" else "超级小爱 Bridge 未连接",
                summary = bridgeSummary
            )

            if (vaStatus.alive && !vaStatus.nlsGranted) {
                ArrowPreference(
                    title = "一键授予通知读取权限",
                    summary = "启用 NotificationForwardListener 并立即重绑",
                    onClick = onGrantNls
                )
                ArrowPreference(
                    title = "前往系统通知使用权设置页",
                    summary = "手动勾选「超级小爱」",
                    onClick = onOpenNlsSettings
                )
            }

            SwitchPreference(
                title = "亮屏也转发通知",
                summary = if (bypassLockScreen) {
                    "已开启：亮屏解锁时也按规则实时转发"
                } else {
                    "已关闭：仅息屏或锁屏时转发"
                },
                checked = bypassLockScreen,
                onCheckedChange = onToggleBypassLockScreen
            )
            FocusIslandPreferences(
                syncFocusIsland = syncFocusIsland,
                onToggleSyncFocusIsland = onToggleSyncFocusIsland,
                focusSystemUiEnhanced = focusSystemUiEnhanced,
                onToggleFocusSystemUiEnhanced = onToggleFocusSystemUiEnhanced,
                disabledSummary = "已关闭：仅短信验证码同步焦点样式"
            )

            if (isTabletView && solutionMode != NotificationSolutionMode.BOTH_ALL && rules.isEmpty()) {
                ArrowPreference(
                    title = "收起平板端转发规则",
                    summary = "仅保留接收侧超级岛样式同步",
                    onClick = { onToggleTabletVaRulesExpanded(false) }
                )
            }
        }
    }
}

internal fun LazyListScope.voiceAssistDeviceItems(
    isTabletView: Boolean,
    solutionMode: NotificationSolutionMode,
    vaStatus: VoiceAssistStatus,
    remoteDevices: List<RemoteDeviceInfo>,
    rules: List<ForwardRuleInfo>,
    appLabelMap: Map<String, String>,
    deviceMap: Map<String, RemoteDeviceInfo>,
    showTabletVaRulesExpanded: Boolean,
    onRefresh: () -> Unit,
    onShowManualTargetDialog: () -> Unit,
    onEditDevice: (RemoteDeviceInfo) -> Unit
) {
    val compactOnTablet = isTabletView &&
        solutionMode != NotificationSolutionMode.BOTH_ALL &&
        !showTabletVaRulesExpanded &&
        rules.isEmpty()

    if (compactOnTablet) {
        if (solutionMode == NotificationSolutionMode.VOICEASSIST_ONLY) {
            item(key = "va_compact_right_hint") { SmallTitle(text = "接收端说明") }
            item(key = "va_compact_right_card") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    BasicComponent(
                        title = "平板当前处于接收模式",
                        summary = "请在手机端配置发送给本平板的转发规则；收到焦点通知后，本端将按左侧所选模式（标准兜底 / 系统界面增强）自动还原超级岛样式。"
                    )
                }
            }
        }
        return
    }

    item(key = "va_targets_title") { SmallTitle(text = "可接收设备（点击配置或新建规则）") }

    if (!vaStatus.alive || (!vaStatus.hasDeviceService && remoteDevices.isEmpty())) {
        item(key = "va_targets_unready") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                insideMargin = PaddingValues(16.dp)
            ) {
                Text(
                    text = if (!vaStatus.alive) {
                        "请确保已在 LSPosed 中勾选「超级小爱」并重启该应用，随后下拉刷新或手动指定设备。"
                    } else {
                        "超级小爱 OSBot 设备通道正在初始化，可先唤醒一次超级小爱后下拉刷新，或手动添加目标设备。"
                    },
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(
                        text = "重新检测",
                        onClick = onRefresh,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "手动输入设备",
                        onClick = onShowManualTargetDialog,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    } else if (remoteDevices.isEmpty()) {
        item(key = "va_targets_empty") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                insideMargin = PaddingValues(16.dp)
            ) {
                Text(
                    text = "暂未发现其它在线平板/电脑。请确认手机与平板登录同一小米账号并处于同一局域网/蓝牙发现范围。",
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(
                        text = "重新扫描",
                        onClick = onRefresh,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "手动输入设备",
                        onClick = onShowManualTargetDialog,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    } else {
        item(key = "va_targets_list") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                remoteDevices.forEachIndexed { idx, dev ->
                    val activeRule = rules.find { it.targetId == dev.deviceId && it.status == "active" }
                    val statusTone = when {
                        dev.continuityReachable -> BadgeTone.SUCCESS
                        dev.isOnline -> BadgeTone.PRIMARY
                        else -> BadgeTone.NEUTRAL
                    }
                    val statusText = when {
                        dev.continuityReachable -> "可转发·互联可达"
                        dev.isOnline -> "在线·互联待就绪"
                        else -> "当前离线"
                    }
                    DeviceListItemRow(
                        title = dev.name.ifBlank { dev.deviceId },
                        badges = buildList {
                            add(statusText to statusTone)
                            if (dev.mitalkOnline) add("MiTalk在线" to BadgeTone.PRIMARY)
                            add(
                                if (dev.permissionGranted) "已授权" to BadgeTone.SUCCESS
                                else "未授权" to BadgeTone.WARNING
                            )
                        },
                        subtitle = if (activeRule != null) {
                            "已启用规则 ${activeRule.ruleId} · 点击修改"
                        } else {
                            "暂未配置规则 · 点击快速配置"
                        },
                        onClick = { onEditDevice(dev) }
                    )
                    if (idx < remoteDevices.lastIndex) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "手动添加其他目标设备",
                    summary = "若目标设备暂未出现在发现列表，可手动输入设备 ID 配置",
                    onClick = onShowManualTargetDialog
                )
            }
        }
    }

    item(key = "va_rules_title") { SmallTitle(text = "已生效转发规则 (${rules.size})") }

    item(key = "va_rules_card") {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        ) {
            if (rules.isEmpty()) {
                BasicComponent(
                    title = "暂无转发规则",
                    summary = "点击上方目标设备，即可可视化选择预设模板、勾选应用与关键词过滤"
                )
            } else {
                rules.forEachIndexed { idx, rule ->
                    val displaySourceName = if (
                        vaStatus.localDeviceId.isNotBlank() &&
                        rule.sourceId == vaStatus.localDeviceId &&
                        vaStatus.localDeviceName.isNotBlank()
                    ) {
                        vaStatus.localDeviceName
                    } else {
                        rule.sourceName.ifBlank { "本机" }
                    }
                    val matchedTarget = deviceMap[rule.targetId]
                    val (targetState, targetTone) = when {
                        matchedTarget == null -> "未在发现列表" to BadgeTone.NEUTRAL
                        matchedTarget.continuityReachable -> "互联可达" to BadgeTone.SUCCESS
                        matchedTarget.isOnline -> "目标在线" to BadgeTone.PRIMARY
                        else -> "目标离线" to BadgeTone.NEUTRAL
                    }
                    val statusText = if (rule.status == "active") "生效中" else rule.status
                    val statusTone = if (rule.status == "active") BadgeTone.SUCCESS else BadgeTone.WARNING
                    val breakdown = PresetAppCatalog.summarizeRuleBreakdown(rule, appLabelMap)
                    val showCustomNote = rule.ruleText.isNotBlank() &&
                        !isRuleTextRedundant(rule.ruleText, breakdown)
                    val detailText = buildString {
                        if (breakdown.isNotBlank()) {
                            append("条件: $breakdown")
                        }
                        if (showCustomNote) {
                            if (isNotEmpty()) append('\n')
                            append("说明: ${rule.ruleText}")
                        }
                    }
                    DeviceListItemRow(
                        title = "$displaySourceName → ${rule.targetName.ifBlank { rule.targetId }}",
                        badges = listOf(
                            statusText to statusTone,
                            targetState to targetTone,
                            rule.ruleId to BadgeTone.NEUTRAL
                        ),
                        subtitle = detailText.ifBlank { "点击查看或编辑规则详情" },
                        onClick = {
                            onEditDevice(
                                matchedTarget ?: RemoteDeviceInfo(
                                    deviceId = rule.targetId,
                                    name = rule.targetName.ifBlank { rule.targetId },
                                    source = "rule",
                                    continuityId = "",
                                    isCurrentDevice = false,
                                    isOnline = true,
                                    mitalkOnline = false,
                                    continuityReachable = false,
                                    permissionGranted = true
                                )
                            )
                        }
                    )
                    if (idx < rules.lastIndex) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
        }
    }
}

private fun isRuleTextRedundant(ruleText: String, breakdown: String): Boolean {
    val normNote = ruleText.replace(Regex("[\\s·•.,，。:：()（）]+"), "").lowercase()
    val normBreakdown = breakdown.replace(Regex("[\\s·•.,，。:：()（）]+"), "").lowercase()
    if (normNote.isEmpty()) return true
    if (normBreakdown.isEmpty()) return false
    return normNote == normBreakdown || normBreakdown.contains(normNote)
}
