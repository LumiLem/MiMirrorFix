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
import com.xiaomi.mirror.fix.ui.MirrorStatus
import com.xiaomi.mirror.fix.ui.NotificationSolutionMode
import com.xiaomi.mirror.fix.ui.PresetAppCatalog
import com.xiaomi.mirror.fix.ui.RemoteDeviceInfo
import com.xiaomi.mirror.fix.ui.VoiceAssistStatus
import com.xiaomi.mirror.fix.ui.isDualPhoneVoiceAssistPair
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
    legacyNotifyChecked: Boolean? = null,
    onOpenNativeNotificationSettings: () -> Unit
) {
    if (solutionMode == NotificationSolutionMode.VOICEASSIST_ONLY) {
        ArrowPreference(
            title = "系统「跨设备通知」设置",
            summary = when (legacyNotifyChecked) {
                true -> "系统自带通知当前已开启，可前往系统设置查看或管理"
                false -> "系统自带通知当前未开启，可前往系统设置查看或管理"
                null -> "点击前往系统「跨设备通知」设置页面"
            },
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
            focusSystemUiEnhanced -> "已开启（增强模式）：还原图标位置与卡片样式"
            else -> "已开启（标准模式）：同步样式，图标显示在左侧"
        },
        checked = syncFocusIsland,
        onCheckedChange = onToggleSyncFocusIsland
    )
    SwitchPreference(
        title = "焦点通知增强模式",
        summary = when {
            focusSystemUiEnhanced && syncFocusIsland ->
                "已开启 · 需在接收端（如平板）勾选并重启「系统界面」"
            focusSystemUiEnhanced ->
                "未生效 · 请先开启上方「同步焦点与超级岛样式」"
            else ->
                "默认关闭 · 开启后可在接收端还原右侧原生图标位置"
        },
        checked = focusSystemUiEnhanced,
        onCheckedChange = onToggleFocusSystemUiEnhanced
    )
}

@Composable
private fun IncomingBlockedAppsPreference(
    isTabletView: Boolean,
    vaStatus: VoiceAssistStatus,
    vaScopeMissing: Boolean,
    appLabelMap: Map<String, String>,
    onEditIncomingBlockedApps: () -> Unit,
    onRequestVaScope: () -> Unit,
    onOpenVaAppDetails: () -> Unit
) {
    val blockedCount = vaStatus.blockedIncomingPackages.size
    val showEntry = isTabletView ||
        vaStatus.recentIncomingApps.isNotEmpty() ||
        blockedCount > 0
    if (!showEntry) return

    val blockedPreview = PresetAppCatalog.formatAppListShort(
        vaStatus.blockedIncomingPackages,
        appLabelMap,
        limit = 3
    )
    val summary = when {
        !vaStatus.alive && vaScopeMissing ->
            "需先在 LSPosed 勾选本机「超级小爱」作用域，点击申请"
        !vaStatus.alive ->
            "需先在 LSPosed 勾选并重启本机「超级小爱」"
        vaStatus.needsRestart ->
            "超级小爱需要重启后才能修改或生效"
        blockedCount == 0 && isTabletView ->
            "未屏蔽 · 点击选择不想在本机提醒的手机应用"
        blockedCount == 0 ->
            "未屏蔽（仅针对其他设备发给本机的通知，与发送排除规则无关）"
        isTabletView ->
            "已屏蔽 $blockedCount 个：$blockedPreview"
        else ->
            "仅对其他设备发给本机的通知生效 · 已屏蔽 $blockedCount 个：$blockedPreview"
    }
    val clickAction = when {
        !vaStatus.alive && vaScopeMissing -> onRequestVaScope
        !vaStatus.alive || vaStatus.needsRestart -> onOpenVaAppDetails
        else -> onEditIncomingBlockedApps
    }
    ArrowPreference(
        title = "本机拒收的应用",
        summary = summary,
        onClick = clickAction
    )
}

@Composable
private fun MirrorDeepLinkScopePreference(
    mirrorInstalled: Boolean,
    mirrorStatus: MirrorStatus,
    mirrorGranted: Boolean,
    mirrorScopeMissing: Boolean,
    onRequestMirrorScope: () -> Unit,
    onOpenMirrorAppDetails: () -> Unit
) {
    if (!mirrorInstalled) return
    val needsRestart = mirrorStatus.alive && mirrorStatus.needsRestart
    val pendingRestart = mirrorGranted && !mirrorStatus.alive
    val (title, summary, action) = when {
        mirrorScopeMissing -> Triple(
            "优化点击通知跳转",
            "勾选「跨屏协同」后，点击超级岛或通知可直达对应页面",
            onRequestMirrorScope
        )
        needsRestart -> Triple(
            "重启「跨屏协同」生效",
            "模块已更新，点击前往重启后生效",
            onOpenMirrorAppDetails
        )
        pendingRestart -> Triple(
            "重启「跨屏协同」生效",
            "作用域已勾选，点击前往重启后生效",
            onOpenMirrorAppDetails
        )
        else -> return
    }
    ArrowPreference(
        title = title,
        summary = summary,
        onClick = action
    )
}

internal fun LazyListScope.voiceAssistCoreItems(
    isTabletView: Boolean,
    solutionMode: NotificationSolutionMode,
    vaStatus: VoiceAssistStatus,
    vaScopeMissing: Boolean,
    mirrorInstalled: Boolean,
    mirrorStatus: MirrorStatus,
    mirrorGranted: Boolean,
    mirrorScopeMissing: Boolean,
    rules: List<ForwardRuleInfo>,
    appLabelMap: Map<String, String>,
    bypassLockScreen: Boolean,
    bypassLockScreenFocus: Boolean,
    syncFocusIsland: Boolean,
    bypassDesktopFilter: Boolean = false,
    focusSystemUiEnhanced: Boolean,
    showTabletVaRulesExpanded: Boolean,
    onToggleTabletVaRulesExpanded: (Boolean) -> Unit,
    onToggleBypassLockScreen: (Boolean) -> Unit,
    onToggleBypassLockScreenFocus: (Boolean) -> Unit,
    onToggleSyncFocusIsland: (Boolean) -> Unit,
    onToggleBypassDesktopFilter: (Boolean) -> Unit = {},
    onToggleFocusSystemUiEnhanced: (Boolean) -> Unit,
    onEditIncomingBlockedApps: () -> Unit,
    onRequestVaScope: () -> Unit,
    onRequestMirrorScope: () -> Unit,
    onGrantNls: () -> Unit,
    onOpenNlsSettings: () -> Unit,
    onOpenNativeNotificationSettings: () -> Unit,
    legacyNotifyChecked: Boolean? = null,
    onOpenVaAppDetails: () -> Unit = {},
    onOpenMirrorAppDetails: () -> Unit = {}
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
                        vaStatus.alive && vaStatus.needsRestart -> "超级小爱需要重启"
                        vaStatus.alive -> "超级小爱已连接"
                        vaScopeMissing -> "超级小爱未启用"
                        else -> "超级小爱未连接"
                    },
                    summary = when {
                        vaStatus.alive && vaStatus.needsRestart ->
                            "模块刚更新，点击前往重启后生效"
                        vaScopeMissing && !vaStatus.alive ->
                            "未在 LSPosed 勾选超级小爱，点击一键申请"
                        else ->
                            "转发规则在手机端设置，平板保持连接即可还原超级岛样式"
                    },
                    onClick = when {
                        vaStatus.alive && vaStatus.needsRestart -> onOpenVaAppDetails
                        vaScopeMissing && !vaStatus.alive -> onRequestVaScope
                        else -> null
                    }
                )
                FocusIslandPreferences(
                    syncFocusIsland = syncFocusIsland,
                    onToggleSyncFocusIsland = onToggleSyncFocusIsland,
                    focusSystemUiEnhanced = focusSystemUiEnhanced,
                    onToggleFocusSystemUiEnhanced = onToggleFocusSystemUiEnhanced,
                    disabledSummary = "已关闭：按普通通知样式显示"
                )
                MirrorDeepLinkScopePreference(
                    mirrorInstalled = mirrorInstalled,
                    mirrorStatus = mirrorStatus,
                    mirrorGranted = mirrorGranted,
                    mirrorScopeMissing = mirrorScopeMissing,
                    onRequestMirrorScope = onRequestMirrorScope,
                    onOpenMirrorAppDetails = onOpenMirrorAppDetails
                )
                IncomingBlockedAppsPreference(
                    isTabletView = true,
                    vaStatus = vaStatus,
                    vaScopeMissing = vaScopeMissing,
                    appLabelMap = appLabelMap,
                    onEditIncomingBlockedApps = onEditIncomingBlockedApps,
                    onRequestVaScope = onRequestVaScope,
                    onOpenVaAppDetails = onOpenVaAppDetails
                )
                ArrowPreference(
                    title = "展开平板反向转发设置",
                    summary = "仅需要将平板通知转发回手机时使用",
                    onClick = { onToggleTabletVaRulesExpanded(true) }
                )
                VoiceAssistSystemNotificationEntry(
                    solutionMode = solutionMode,
                    legacyNotifyChecked = legacyNotifyChecked,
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
            val bridgeTitle = when {
                vaStatus.alive && vaStatus.needsRestart -> "超级小爱需要重启"
                vaStatus.alive && !vaStatus.nlsGranted -> "超级小爱未开通知权限"
                vaStatus.alive -> "超级小爱已连接"
                vaScopeMissing -> "超级小爱未启用"
                else -> "超级小爱未连接"
            }
            val bridgeSummary = if (vaStatus.alive) {
                when {
                    vaStatus.needsRestart ->
                        "模块刚更新，点击前往重启后生效"
                    !vaStatus.nlsGranted ->
                        "请开启通知使用权，否则无法读取新通知"
                    !vaStatus.hasListener ->
                        "通知监听未就绪，点击前往重启超级小爱"
                    !vaStatus.hasDeviceService ->
                        "正在初始化设备连接，可先打开一次超级小爱"
                    else ->
                        buildString {
                            append("状态正常")
                            if (vaStatus.localDeviceName.isNotBlank()) {
                                append(" · ${vaStatus.localDeviceName}")
                            }
                        }
                }
            } else if (vaScopeMissing) {
                "未在 LSPosed 勾选超级小爱，点击一键申请作用域"
            } else {
                vaStatus.error ?: "请在 LSPosed 勾选超级小爱并重启该应用"
            }
            val bridgeClick: (() -> Unit)? = when {
                vaStatus.alive && (vaStatus.needsRestart || !vaStatus.hasListener) -> onOpenVaAppDetails
                vaScopeMissing && !vaStatus.alive -> onRequestVaScope
                else -> null
            }

            BasicComponent(
                title = bridgeTitle,
                summary = bridgeSummary,
                onClick = bridgeClick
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
            if (syncFocusIsland && !bypassLockScreen) {
                SwitchPreference(
                    title = "亮屏时仍同步超级岛",
                    summary = if (bypassLockScreenFocus) {
                        "已开启 · 手机亮屏使用时也实时同步打车、外卖、导航等焦点通知"
                    } else {
                        "已关闭 · 遵循上方仅锁屏转发限制"
                    },
                    checked = bypassLockScreenFocus,
                    onCheckedChange = onToggleBypassLockScreenFocus
                )
            }
            SwitchPreference(
                title = "电脑端通知与平板一致",
                summary = if (bypassDesktopFilter) {
                    "已开启 · 解除电脑端重要度与悬浮拦截，按规则完整转发普通与焦点通知"
                } else {
                    "已关闭 · 电脑端沿用官方过滤（超级岛更新仍自动放行，普通默认重要度通知可能被跳过）"
                },
                checked = bypassDesktopFilter,
                onCheckedChange = onToggleBypassDesktopFilter
            )
            MirrorDeepLinkScopePreference(
                mirrorInstalled = mirrorInstalled,
                mirrorStatus = mirrorStatus,
                mirrorGranted = mirrorGranted,
                mirrorScopeMissing = mirrorScopeMissing,
                onRequestMirrorScope = onRequestMirrorScope,
                onOpenMirrorAppDetails = onOpenMirrorAppDetails
            )
            IncomingBlockedAppsPreference(
                isTabletView = isTabletView,
                vaStatus = vaStatus,
                vaScopeMissing = vaScopeMissing,
                appLabelMap = appLabelMap,
                onEditIncomingBlockedApps = onEditIncomingBlockedApps,
                onRequestVaScope = onRequestVaScope,
                onOpenVaAppDetails = onOpenVaAppDetails
            )

            VoiceAssistSystemNotificationEntry(
                solutionMode = solutionMode,
                legacyNotifyChecked = legacyNotifyChecked,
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
    onRefreshDevices: () -> Unit,
    onShowManualTargetDialog: () -> Unit,
    onEditDevice: (RemoteDeviceInfo) -> Unit,
    onRequestClearRules: () -> Unit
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
                        onClick = onRefreshDevices,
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
                    val targetRule = rules.find { it.targetId == dev.deviceId && it.status == "active" }
                        ?: rules.find { it.targetId == dev.deviceId }
                    val reachability = resolveVaTargetReachability(
                        device = dev,
                        localDeviceId = vaStatus.localDeviceId,
                        isLocalTablet = isTabletView
                    )
                    val subtitle = when {
                        targetRule?.paused == true ->
                            "已暂停转发 · 点击恢复或修改规则"
                        reachability.limitedCloudOnly ->
                            "仅支持附近直连 · 请确认同 Wi-Fi 且开启蓝牙"
                        reachability.dualPhoneCloud ->
                            if (targetRule != null) {
                                "双手机支持云端转发 · 已配置规则"
                            } else {
                                "双手机支持云端转发 · 点击设置"
                            }
                        reachability.offline ->
                            if (targetRule != null) {
                                "设备已离线 · 已配置规则"
                            } else {
                                "设备已离线 · 点击可预先配置规则"
                            }
                        targetRule != null ->
                            "已配置转发规则 · 点击修改"
                        else ->
                            "尚未配置规则 · 点击设置"
                    }
                    DeviceListItemRow(
                        title = dev.name.ifBlank { dev.deviceId },
                        badges = listOf(
                            reachability.label to reachability.tone,
                            if (dev.permissionGranted) "已授权" to BadgeTone.SUCCESS
                            else "未授权" to BadgeTone.WARNING
                        ),
                        subtitle = subtitle,
                        onClick = { onEditDevice(dev) }
                    )
                    if (idx < remoteDevices.lastIndex) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "重新扫描设备",
                    summary = "主动刷新同账号设备列表与当前连接状态",
                    onClick = onRefreshDevices
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "手动添加其他设备",
                    summary = "列表中找不到设备时，可输入设备 ID 添加",
                    onClick = onShowManualTargetDialog
                )
            }
        }
    }

    item(key = "va_rules_title") {
        Row(
            modifier = Modifier
                .animateItem()
                .fillMaxWidth()
                .padding(end = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            SmallTitle(text = "转发规则 (${rules.size})")
            if (rules.isNotEmpty()) {
                TextButton(
                    text = "全部清空",
                    onClick = onRequestClearRules,
                    insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }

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
                    val targetReachability = resolveVaTargetReachability(
                        device = matchedTarget,
                        localDeviceId = vaStatus.localDeviceId,
                        isLocalTablet = isTabletView
                    )
                    val statusText = when {
                        rule.paused -> "已暂停"
                        rule.status == "active" -> "生效中"
                        else -> rule.status
                    }
                    val statusTone = if (rule.status == "active" && !rule.paused) BadgeTone.SUCCESS else BadgeTone.WARNING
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
                            targetReachability.label to targetReachability.tone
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
                                    isOnline = false,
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

private data class VaTargetReachability(
    val label: String,
    val tone: BadgeTone,
    val dualPhoneCloud: Boolean = false,
    val limitedCloudOnly: Boolean = false,
    val offline: Boolean = false
)

private fun resolveVaTargetReachability(
    device: RemoteDeviceInfo?,
    localDeviceId: String,
    isLocalTablet: Boolean
): VaTargetReachability =
    when {
        device == null -> VaTargetReachability("待发现", BadgeTone.NEUTRAL)
        device.continuityReachable -> VaTargetReachability("附近直连", BadgeTone.SUCCESS)
        device.isOnline || device.mitalkOnline -> {
            val dualPhone = isDualPhoneVoiceAssistPair(localDeviceId, isLocalTablet, device.deviceId)
            VaTargetReachability(
                label = "云端在线",
                tone = if (dualPhone) BadgeTone.PRIMARY else BadgeTone.WARNING,
                dualPhoneCloud = dualPhone,
                limitedCloudOnly = !dualPhone
            )
        }
        else -> VaTargetReachability("离线", BadgeTone.NEUTRAL, offline = true)
    }

private fun isRuleTextRedundant(ruleText: String, breakdown: String): Boolean {
    val normNote = ruleText.replace(Regex("[\\s·•.,，。:：()（）]+"), "").lowercase()
    val normBreakdown = breakdown.replace(Regex("[\\s·•.,，。:：()（）]+"), "").lowercase()
    if (normNote.isEmpty()) return true
    if (normBreakdown.isEmpty()) return false
    return normNote == normBreakdown || normBreakdown.contains(normNote)
}
