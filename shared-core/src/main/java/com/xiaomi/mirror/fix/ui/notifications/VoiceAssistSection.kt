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
internal fun VoiceAssistSystemNotificationEntry(
    solutionMode: NotificationSolutionMode,
    onOpenNativeNotificationSettings: () -> Unit
) {
    if (solutionMode == NotificationSolutionMode.VOICEASSIST_ONLY) {
        ArrowPreference(
            title = "打开系统「跨设备通知」设置",
            summary = "检查或关闭系统自带跨设备通知，避免与超级小爱重复弹窗",
            onClick = onOpenNativeNotificationSettings
        )
    }
}

@Composable
internal fun FocusIslandPreferences(
    syncFocusIsland: Boolean,
    onToggleSyncFocusIsland: (Boolean) -> Unit,
    focusSystemUiEnhanced: Boolean,
    onToggleFocusSystemUiEnhanced: (Boolean) -> Unit,
    disabledSummary: String
) {
    SwitchPreference(
        title = "同步焦点与超级岛样式",
        summary = when {
            !syncFocusIsland -> disabledSummary
            focusSystemUiEnhanced -> "已开启（增强模式）：双端同步焦点通知样式与图标"
            else -> "已开启（标准模式）：同步焦点参数与来源图标（显示在左侧头像位）"
        },
        checked = syncFocusIsland,
        onCheckedChange = onToggleSyncFocusIsland
    )
    SwitchPreference(
        title = "焦点通知增强模式",
        summary = when {
            focusSystemUiEnhanced && syncFocusIsland ->
                "已开启：将在接收端还原与手机端一致的右侧原生图标位与样式。需在接收端 LSPosed 勾选「系统界面 (com.android.systemui)」并重启系统界面；关闭立即恢复标准模式。"
            focusSystemUiEnhanced ->
                "未完全生效：请同时开启上方「同步焦点与超级岛样式」，并在接收端 LSPosed 勾选「系统界面 (com.android.systemui)」后重启系统界面。"
            else ->
                "默认关闭（标准模式）：无需勾选系统界面，来源图标显示在左侧头像位。开启后需在接收端 LSPosed 勾选「系统界面 (com.android.systemui)」并重启，可将图标还原到右侧原生槽位并兼容更多模板。"
        },
        checked = focusSystemUiEnhanced,
        onCheckedChange = onToggleFocusSystemUiEnhanced
    )
}

internal fun LazyListScope.voiceAssistCoreItems(
    isTabletView: Boolean,
    solutionMode: NotificationSolutionMode,
    vaStatus: VoiceAssistStatus,
    vaScopeMissing: Boolean,
    rules: List<ForwardRuleInfo>,
    bypassLockScreen: Boolean,
    syncFocusIsland: Boolean,
    focusSystemUiEnhanced: Boolean,
    showTabletVaRulesExpanded: Boolean,
    onToggleTabletVaRulesExpanded: (Boolean) -> Unit,
    onToggleBypassLockScreen: (Boolean) -> Unit,
    onToggleSyncFocusIsland: (Boolean) -> Unit,
    onToggleFocusSystemUiEnhanced: (Boolean) -> Unit,
    onRequestVaScope: () -> Unit,
    onGrantNls: () -> Unit,
    onOpenNlsSettings: () -> Unit,
    onOpenNativeNotificationSettings: () -> Unit
) {
    val compactOnTablet = isTabletView &&
        solutionMode != NotificationSolutionMode.BOTH_ALL &&
        !showTabletVaRulesExpanded &&
        rules.isEmpty()

    if (compactOnTablet) {
        item(key = "va_tablet_compact_title") { SmallTitle(text = "超级小爱 · 焦点样式接收", modifier = Modifier.animateItem()) }
        item(key = "va_tablet_compact_card") {
            Card(
                modifier = Modifier
                    .animateItem()
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                BasicComponent(
                    title = when {
                        vaStatus.alive -> "超级小爱已连接"
                        vaScopeMissing -> "超级小爱未连接 · 未勾选作用域"
                        else -> "超级小爱未连接"
                    },
                    summary = if (vaScopeMissing && !vaStatus.alive) {
                        "未在 LSPosed 勾选超级小爱，点击向 LSPosed 申请作用域"
                    } else {
                        "转发规则通常在手机端设置，平板保持连接即可还原超级岛样式"
                    },
                    onClick = if (vaScopeMissing && !vaStatus.alive) onRequestVaScope else null
                )
                FocusIslandPreferences(
                    syncFocusIsland = syncFocusIsland,
                    onToggleSyncFocusIsland = onToggleSyncFocusIsland,
                    focusSystemUiEnhanced = focusSystemUiEnhanced,
                    onToggleFocusSystemUiEnhanced = onToggleFocusSystemUiEnhanced,
                    disabledSummary = "已关闭：按普通通知样式显示"
                )
                ArrowPreference(
                    title = "展开平板反向转发设置",
                    summary = "仅需要将平板通知转发回手机时使用",
                    onClick = { onToggleTabletVaRulesExpanded(true) }
                )
                VoiceAssistSystemNotificationEntry(
                    solutionMode = solutionMode,
                    onOpenNativeNotificationSettings = onOpenNativeNotificationSettings
                )
            }
        }
        return
    }

    val headerTitle = if (isTabletView) {
        "超级小爱 · 平板反向转发"
    } else {
        "超级小爱转发"
    }
    item(key = "va_core_title") { SmallTitle(text = headerTitle, modifier = Modifier.animateItem()) }

    item(key = "va_core_card") {
        Card(
            modifier = Modifier
                .animateItem()
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        ) {
            val bridgeSummary = if (vaStatus.alive) {
                buildString {
                    append("通道${if (vaStatus.hasDeviceService) "就绪" else "待连"} · ")
                    append("通知权限${if (vaStatus.nlsGranted) "已开" else "未开"}")
                    if (vaStatus.localDeviceName.isNotBlank()) {
                        append("\n本机: ${vaStatus.localDeviceName}")
                    }
                }
            } else if (vaScopeMissing) {
                "未在 LSPosed 勾选超级小爱 (com.miui.voiceassist)，点击向 LSPosed 申请作用域"
            } else {
                vaStatus.error ?: "请在 LSPosed 勾选超级小爱 (com.miui.voiceassist) 并重启"
            }

            BasicComponent(
                title = when {
                    vaStatus.alive -> "超级小爱已连接"
                    vaScopeMissing -> "超级小爱未连接 · 未勾选作用域"
                    else -> "超级小爱未连接"
                },
                summary = bridgeSummary,
                onClick = if (vaScopeMissing && !vaStatus.alive) onRequestVaScope else null
            )

            if (vaStatus.alive && !vaStatus.nlsGranted) {
                ArrowPreference(
                    title = "一键授予通知使用权",
                    summary = "开启超级小爱的通知读取权限并立即生效",
                    onClick = onGrantNls
                )
                ArrowPreference(
                    title = "前往系统设置手动开启",
                    summary = "在通知使用权列表中找到并勾选「超级小爱」",
                    onClick = onOpenNlsSettings
                )
            }

            SwitchPreference(
                title = "亮屏解锁时也转发通知",
                summary = if (bypassLockScreen) {
                    "手机正在亮屏使用时也按规则同步转发"
                } else {
                    "仅在息屏或锁屏状态下转发"
                },
                checked = bypassLockScreen,
                onCheckedChange = onToggleBypassLockScreen
            )
            FocusIslandPreferences(
                syncFocusIsland = syncFocusIsland,
                onToggleSyncFocusIsland = onToggleSyncFocusIsland,
                focusSystemUiEnhanced = focusSystemUiEnhanced,
                onToggleFocusSystemUiEnhanced = onToggleFocusSystemUiEnhanced,
                disabledSummary = "已关闭：仅验证码等默认类型支持样式同步"
            )

            VoiceAssistSystemNotificationEntry(
                solutionMode = solutionMode,
                onOpenNativeNotificationSettings = onOpenNativeNotificationSettings
            )

            if (isTabletView && solutionMode != NotificationSolutionMode.BOTH_ALL && rules.isEmpty()) {
                ArrowPreference(
                    title = "收起平板反向转发设置",
                    summary = "仅保留平板接收超级岛样式能力",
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
    vaScopeMissing: Boolean,
    remoteDevices: List<RemoteDeviceInfo>,
    rules: List<ForwardRuleInfo>,
    appLabelMap: Map<String, String>,
    deviceMap: Map<String, RemoteDeviceInfo>,
    showTabletVaRulesExpanded: Boolean,
    onRequestVaScope: () -> Unit,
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
            item(key = "va_compact_right_hint") { SmallTitle(text = "使用说明", modifier = Modifier.animateItem()) }
            item(key = "va_compact_right_card") {
                Card(
                    modifier = Modifier
                        .animateItem()
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    BasicComponent(
                        title = "平板当前为接收模式",
                        summary = "请在手机端为本平板配置转发规则；收到焦点通知后，本端会自动按已选模式还原超级岛样式。"
                    )
                }
            }
        }
        return
    }

    item(key = "va_targets_title") { SmallTitle(text = "接收设备（点击配置规则）", modifier = Modifier.animateItem()) }

    if (!vaStatus.alive || (!vaStatus.hasDeviceService && remoteDevices.isEmpty())) {
        item(key = "va_targets_unready") {
            Card(
                modifier = Modifier
                    .animateItem()
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                insideMargin = PaddingValues(16.dp)
            ) {
                Text(
                    text = when {
                        !vaStatus.alive && vaScopeMissing ->
                            "尚未在 LSPosed 勾选「超级小爱 (com.miui.voiceassist)」，点击下方按钮即可向 LSPosed 发起作用域申请。"
                        !vaStatus.alive ->
                            "请在 LSPosed 勾选「超级小爱」并重启该应用，然后点击重新检测。"
                        else ->
                            "超级小爱设备通道正在初始化，可先唤醒一次超级小爱后点击重新检测，或手动添加设备。"
                    },
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(
                        text = if (!vaStatus.alive && vaScopeMissing) "申请作用域" else "重新检测",
                        onClick = if (!vaStatus.alive && vaScopeMissing) onRequestVaScope else onRefresh,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "手动添加设备",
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
                    .animateItem()
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                insideMargin = PaddingValues(16.dp)
            ) {
                Text(
                    text = "暂未发现同一小米账号下的可用设备，请确认两台设备已连接 Wi-Fi 或处于蓝牙可发现范围。",
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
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
                        text = "手动添加设备",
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
                    .animateItem()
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
                        dev.continuityReachable -> "可转发"
                        dev.isOnline -> "在线"
                        else -> "离线"
                    }
                    DeviceListItemRow(
                        title = dev.name.ifBlank { dev.deviceId },
                        badges = buildList {
                            add(statusText to statusTone)
                            if (dev.mitalkOnline) add("消息在线" to BadgeTone.PRIMARY)
                            add(
                                if (dev.permissionGranted) "已授权" to BadgeTone.SUCCESS
                                else "未授权" to BadgeTone.WARNING
                            )
                        },
                        subtitle = if (activeRule != null) {
                            "已配置转发规则 · 点击修改"
                        } else {
                            "尚未配置规则 · 点击设置"
                        },
                        onClick = { onEditDevice(dev) }
                    )
                    if (idx < remoteDevices.lastIndex) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "手动添加其他设备",
                    summary = "列表中找不到设备时，可输入设备 ID 添加",
                    onClick = onShowManualTargetDialog
                )
            }
        }
    }

    item(key = "va_rules_title") { SmallTitle(text = "转发规则 (${rules.size})", modifier = Modifier.animateItem()) }

    item(key = "va_rules_card") {
        Card(
            modifier = Modifier
                .animateItem()
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        ) {
            if (rules.isEmpty()) {
                BasicComponent(
                    title = "暂无转发规则",
                    summary = "点击上方任意设备，即可挑选要同步的应用或设置关键词过滤"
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
                        matchedTarget == null -> "未知设备" to BadgeTone.NEUTRAL
                        matchedTarget.continuityReachable -> "可转发" to BadgeTone.SUCCESS
                        matchedTarget.isOnline -> "在线" to BadgeTone.PRIMARY
                        else -> "离线" to BadgeTone.NEUTRAL
                    }
                    val statusText = if (rule.status == "active") "生效中" else rule.status
                    val statusTone = if (rule.status == "active") BadgeTone.SUCCESS else BadgeTone.WARNING
                    val breakdown = PresetAppCatalog.summarizeRuleBreakdown(rule, appLabelMap)
                    val showCustomNote = rule.ruleText.isNotBlank() &&
                        !isRuleTextRedundant(rule.ruleText, breakdown)
                    val detailText = buildString {
                        if (breakdown.isNotBlank()) {
                            if (breakdown.contains('\n')) {
                                append("同步内容:\n$breakdown")
                            } else {
                                append("同步内容: $breakdown")
                            }
                        }
                        if (showCustomNote) {
                            if (isNotEmpty()) append('\n')
                            append("备注: ${rule.ruleText}")
                        }
                    }
                    DeviceListItemRow(
                        title = "$displaySourceName → ${rule.targetName.ifBlank { rule.targetId }}",
                        badges = listOf(
                            statusText to statusTone,
                            targetState to targetTone
                        ),
                        subtitle = detailText.ifBlank { "点击查看或修改规则" },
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
