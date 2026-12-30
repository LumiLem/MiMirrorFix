package com.xiaomi.mirror.fix.ui.notifications

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.xiaomi.mirror.fix.bridge.BridgeProtocol
import com.xiaomi.mirror.fix.bridge.MilinkNotificationHelper
import com.xiaomi.mirror.fix.ui.ForwardRuleInfo
import com.xiaomi.mirror.fix.ui.InstalledAppInfo
import com.xiaomi.mirror.fix.ui.MilinkStatusSnapshot
import com.xiaomi.mirror.fix.ui.MirrorStatus
import com.xiaomi.mirror.fix.ui.NativeNotifyDeviceInfo
import com.xiaomi.mirror.fix.ui.NativeNotifyState
import com.xiaomi.mirror.fix.ui.NativeSubscriptionEntry
import com.xiaomi.mirror.fix.ui.NotificationSolutionMode
import com.xiaomi.mirror.fix.ui.PresetAppCatalog
import com.xiaomi.mirror.fix.ui.RemoteAppCatalogSnapshot
import com.xiaomi.mirror.fix.ui.RemoteDeviceInfo
import com.xiaomi.mirror.fix.ui.VoiceAssistStatus
import com.xiaomi.mirror.fix.ui.components.AppSymbols
import com.xiaomi.mirror.fix.ui.components.BadgeTone
import com.xiaomi.mirror.fix.ui.components.StatusBadge
import com.xiaomi.mirror.fix.ui.layout.AdaptiveDropdownPreference
import com.xiaomi.mirror.fix.ui.layout.AdaptiveTabScaffold
import com.xiaomi.mirror.fix.ui.layout.AdaptiveTopBarIconButton
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.SwitchPreference

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotificationsTab(
    outerPadding: PaddingValues,
    vaStatus: VoiceAssistStatus,
    milinkStatus: MilinkStatusSnapshot,
    mirrorStatus: MirrorStatus,
    nativeNotifyState: NativeNotifyState,
    remoteAppCatalogs: Map<String, RemoteAppCatalogSnapshot>,
    devices: List<RemoteDeviceInfo>,
    rules: List<ForwardRuleInfo>,
    installedApps: List<InstalledAppInfo>,
    solutionMode: NotificationSolutionMode,
    mirrorInstalled: Boolean,
    scopeManagementSupported: Boolean,
    grantedScopes: Set<String>,
    onRequestScope: (List<String>) -> Unit,
    onChangeSolutionMode: (NotificationSolutionMode) -> Unit,
    throttleBurstProgress: Boolean = true,
    onToggleThrottleBurstProgress: (Boolean) -> Unit = {},
    bypassLockScreen: Boolean,
    onToggleBypassLockScreen: (Boolean) -> Unit,
    bypassLockScreenFocus: Boolean,
    onToggleBypassLockScreenFocus: (Boolean) -> Unit,
    syncFocusIsland: Boolean,
    onToggleSyncFocusIsland: (Boolean) -> Unit,
    bypassDesktopFilter: Boolean = false,
    onToggleBypassDesktopFilter: (Boolean) -> Unit = {},
    focusSystemUiEnhanced: Boolean,
    onToggleFocusSystemUiEnhanced: (Boolean) -> Unit,
    unlockPadNativeNotify: Boolean,
    onToggleUnlockPadNativeNotify: (Boolean) -> Unit,
    nativeBypassLockScreen: Boolean,
    onToggleNativeBypassLockScreen: (Boolean) -> Unit,
    nativeAllApps: Boolean,
    onToggleNativeAllApps: (Boolean) -> Unit,
    nativeBidirectional: Boolean,
    onToggleNativeBidirectional: (Boolean) -> Unit,
    onTogglePadReceiveState: (Boolean) -> Unit,
    onStartNativeDiscovery: () -> Unit,
    onOpenNativeNotificationSettings: () -> Unit,
    onSaveNativeSubscription: (deviceId: String, packages: List<String>) -> Unit,
    onSetNativeDeviceSwitch: (feature: String, deviceId: String, enabled: Boolean) -> Unit,
    onRemoveNativeSubscription: (feature: String, deviceId: String) -> Unit,
    onFetchRemoteApps: (deviceId: String, forceRefresh: Boolean) -> Unit,
    onRefresh: () -> Unit,
    onRefreshVoiceAssistDevices: () -> Unit,
    onGrantNls: () -> Unit,
    onOpenNlsSettings: () -> Unit,
    onToggleLegacyShareNotification: (Boolean) -> Unit,
    onUpsertRule: (
        target: RemoteDeviceInfo,
        oldRuleId: String?,
        draft: PresetAppCatalog.RuleDraft
    ) -> Unit,
    onDeleteRule: (ForwardRuleInfo) -> Unit,
    onClearRules: () -> Unit,
    onSaveIncomingBlockedPackages: (List<String>) -> Unit,
    onOpenAppDetails: (String) -> Unit,
    onOpenHistory: () -> Unit = {}
) {
    var editingDevice by remember { mutableStateOf<RemoteDeviceInfo?>(null) }
    var showManualTargetDialog by remember { mutableStateOf(false) }
    var editingNativeTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showManualNativeDialog by remember { mutableStateOf(false) }
    var editingSendTarget by remember { mutableStateOf<NativeSubscriptionEntry?>(null) }
    var showTabletVaRulesExpanded by remember { mutableStateOf(false) }
    var showClearRulesConfirm by remember { mutableStateOf(false) }
    var showIncomingBlockDialog by remember { mutableStateOf(false) }

    val isTablet = remember(nativeNotifyState.isTablet) {
        MilinkNotificationHelper.isPadBuild() || nativeNotifyState.isTablet
    }

    val legacyNotifySwitch = milinkStatus.connectivity.find { it.key == "share_notification" }
    val mergedRemoteLabels = remember(
        nativeNotifyState.remoteAppLabels,
        remoteAppCatalogs,
        vaStatus.recentIncomingApps
    ) {
        buildMap {
            vaStatus.recentIncomingApps.forEach { recent ->
                if (recent.appName.isNotBlank()) put(recent.packageName, recent.appName)
            }
            putAll(nativeNotifyState.remoteAppLabels)
            remoteAppCatalogs.values.forEach { snap ->
                snap.apps.forEach { put(it.packageName, it.label) }
            }
        }
    }
    val appLabelMap = remember(installedApps, mergedRemoteLabels) {
        PresetAppCatalog.buildAppLabelMap(installedApps, mergedRemoteLabels)
    }
    LaunchedEffect(editingNativeTarget?.first) {
        val devId = editingNativeTarget?.first
        if (devId != null) {
            onFetchRemoteApps(devId, true)
        }
    }
    val mergedNativeDevices = remember(nativeNotifyState) {
        val map = linkedMapOf<String, NativeNotifyDeviceInfo>()
        nativeNotifyState.discoveredDevices.forEach { map[it.deviceId] = it }
        nativeNotifyState.receiveSubscriptions.forEach { sub ->
            if (!map.containsKey(sub.deviceId)) {
                map[sub.deviceId] = NativeNotifyDeviceInfo(
                    deviceId = sub.deviceId,
                    deviceName = sub.deviceName,
                    deviceType = sub.deviceType,
                    deviceTypeName = sub.deviceTypeName,
                    isOnline = false,
                    nearbyOnline = false,
                    cloudOnline = false,
                    subscribeStatus = 1,
                    source = "subscribed"
                )
            }
        }
        map.values.sortedWith(
            compareByDescending<NativeNotifyDeviceInfo> { dev ->
                nativeNotifyState.receiveSubscriptions.any { it.deviceId == dev.deviceId && it.apps.isNotEmpty() }
            }.thenByDescending { it.nearbyOnline }
                .thenByDescending { it.cloudOnline }
                .thenBy { it.deviceName.lowercase() }
        )
    }
    val nativeReceiveSubMap = remember(nativeNotifyState.receiveSubscriptions) {
        nativeNotifyState.receiveSubscriptions.associateBy { it.deviceId }
    }
    val remoteDevices = remember(devices, rules) {
        val activeTargets = rules.asSequence().filter { it.status == "active" }.map { it.targetId }.toSet()
        devices.filter { !it.isCurrentDevice }
            .sortedWith(
                compareByDescending<RemoteDeviceInfo> { it.continuityReachable }
                    .thenByDescending { it.isOnline || it.mitalkOnline }
                    .thenByDescending { it.deviceId in activeTargets }
                    .thenBy { it.name.lowercase() }
            )
    }
    val deviceMap = remember(devices) { devices.associateBy { it.deviceId } }

    val showNativeSection = solutionMode != NotificationSolutionMode.VOICEASSIST_ONLY
    val showVoiceAssistSection = solutionMode != NotificationSolutionMode.NATIVE_ONLY
    val nativeActiveCount = nativeNotifyState.receiveSubscriptions.count { it.apps.isNotEmpty() }

    val renderSolutionCard: LazyListScope.() -> Unit = {
        item(key = "solution_title") { SmallTitle(text = "方案选择", modifier = Modifier.animateItem()) }
        item(key = "solution_card") {
            Card(
                modifier = Modifier
                    .animateItem()
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                val solutionItems = NotificationSolutionMode.entries.map { it.label }
                val solutionIndex = NotificationSolutionMode.entries.indexOf(solutionMode).coerceAtLeast(0)
                AdaptiveDropdownPreference(
                    title = "通知方案",
                    summary = solutionMode.description,
                    items = solutionItems,
                    selectedIndex = solutionIndex,
                    onSelectedIndexChange = { idx ->
                        NotificationSolutionMode.entries.getOrNull(idx)?.let(onChangeSolutionMode)
                    }
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                SwitchPreference(
                    title = "高频刷屏通知节流",
                    summary = if (throttleBurstProgress) {
                        "已开启：下载进度或 4 秒内连续刷屏自动降频同步，完成或失败立即放行"
                    } else {
                        "已关闭：所有通知按原始频率实时转发（可能增加耗电与刷屏）"
                    },
                    checked = throttleBurstProgress,
                    onCheckedChange = onToggleThrottleBurstProgress
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusBadge(
                        text = if (isTablet) "当前: 平板" else "当前: 手机",
                        tone = BadgeTone.PRIMARY
                    )
                    if (solutionMode != NotificationSolutionMode.VOICEASSIST_ONLY) {
                        StatusBadge(
                            text = "接收订阅: $nativeActiveCount",
                            tone = if (nativeActiveCount > 0) BadgeTone.SUCCESS else BadgeTone.NEUTRAL
                        )
                        StatusBadge(
                            text = "向外发送: ${nativeNotifyState.sendSubscriptions.size}",
                            tone = if (nativeNotifyState.sendSubscriptions.isNotEmpty()) BadgeTone.PRIMARY else BadgeTone.NEUTRAL
                        )
                    }
                    if (solutionMode != NotificationSolutionMode.NATIVE_ONLY) {
                        StatusBadge(
                            text = "小爱规则: ${rules.size}",
                            tone = if (rules.isNotEmpty()) BadgeTone.PRIMARY else BadgeTone.NEUTRAL
                        )
                    }
                }
            }
        }
    }

    val milinkScopeMissing = scopeManagementSupported && BridgeProtocol.MILINK_PACKAGE !in grantedScopes
    val vaScopeMissing = scopeManagementSupported && BridgeProtocol.VOICEASSIST_PACKAGE !in grantedScopes
    val mirrorGranted = scopeManagementSupported && BridgeProtocol.MIRROR_PACKAGE in grantedScopes
    val mirrorScopeMissing = mirrorInstalled && scopeManagementSupported && !mirrorGranted
    val mirrorScopeMissingForPad = isTablet && mirrorScopeMissing

    val renderNativeCore: LazyListScope.() -> Unit = {
        nativeNotifyCoreItems(
            isTablet = isTablet,
            nativeNotifyState = nativeNotifyState,
            milinkNeedsRestart = milinkStatus.needsRestart,
            milinkScopeMissing = milinkScopeMissing,
            mirrorInstalled = mirrorInstalled,
            mirrorAlive = mirrorStatus.alive,
            mirrorScopeMissingForPad = mirrorScopeMissingForPad,
            legacyNotifySwitch = legacyNotifySwitch,
            unlockPadNativeNotify = unlockPadNativeNotify,
            nativeBypassLockScreen = nativeBypassLockScreen,
            nativeAllApps = nativeAllApps,
            nativeBidirectional = nativeBidirectional,
            onToggleUnlockPadNativeNotify = onToggleUnlockPadNativeNotify,
            onToggleNativeBypassLockScreen = onToggleNativeBypassLockScreen,
            onToggleNativeAllApps = onToggleNativeAllApps,
            onToggleNativeBidirectional = onToggleNativeBidirectional,
            onToggleLegacyShareNotification = onToggleLegacyShareNotification,
            onRequestMilinkScope = { onRequestScope(listOf(BridgeProtocol.MILINK_PACKAGE)) },
            onRequestMirrorScope = { onRequestScope(listOf(BridgeProtocol.MIRROR_PACKAGE)) },
            onOpenNativeNotificationSettings = onOpenNativeNotificationSettings,
            onOpenMilinkAppDetails = { onOpenAppDetails(BridgeProtocol.MILINK_PACKAGE) }
        )
    }

    val renderNativeDevices: LazyListScope.() -> Unit = {
        nativeNotifyDeviceItems(
            isTablet = isTablet,
            nativeNotifyState = nativeNotifyState,
            mergedNativeDevices = mergedNativeDevices,
            nativeReceiveSubMap = nativeReceiveSubMap,
            appLabelMap = appLabelMap,
            nativeBidirectional = nativeBidirectional,
            onTogglePadReceiveState = onTogglePadReceiveState,
            onStartNativeDiscovery = onStartNativeDiscovery,
            onShowManualNativeDialog = { showManualNativeDialog = true },
            onEditNativeTarget = { editingNativeTarget = it },
            onEditSendTarget = { editingSendTarget = it }
        )
    }

    val renderVoiceAssistCore: LazyListScope.() -> Unit = {
        voiceAssistCoreItems(
            isTabletView = isTablet,
            solutionMode = solutionMode,
            vaStatus = vaStatus,
            vaScopeMissing = vaScopeMissing,
            mirrorInstalled = mirrorInstalled,
            mirrorStatus = mirrorStatus,
            mirrorGranted = mirrorGranted,
            mirrorScopeMissing = mirrorScopeMissing,
            rules = rules,
            appLabelMap = appLabelMap,
            bypassLockScreen = bypassLockScreen,
            bypassLockScreenFocus = bypassLockScreenFocus,
            syncFocusIsland = syncFocusIsland,
            bypassDesktopFilter = bypassDesktopFilter,
            focusSystemUiEnhanced = focusSystemUiEnhanced,
            showTabletVaRulesExpanded = showTabletVaRulesExpanded,
            onToggleTabletVaRulesExpanded = { showTabletVaRulesExpanded = it },
            onToggleBypassLockScreen = onToggleBypassLockScreen,
            onToggleBypassLockScreenFocus = onToggleBypassLockScreenFocus,
            onToggleSyncFocusIsland = onToggleSyncFocusIsland,
            onToggleBypassDesktopFilter = onToggleBypassDesktopFilter,
            onToggleFocusSystemUiEnhanced = onToggleFocusSystemUiEnhanced,
            onEditIncomingBlockedApps = { showIncomingBlockDialog = true },
            onRequestVaScope = { onRequestScope(listOf(BridgeProtocol.VOICEASSIST_PACKAGE)) },
            onRequestMirrorScope = { onRequestScope(listOf(BridgeProtocol.MIRROR_PACKAGE)) },
            onGrantNls = onGrantNls,
            onOpenNlsSettings = onOpenNlsSettings,
            onOpenNativeNotificationSettings = onOpenNativeNotificationSettings,
            legacyNotifyChecked = legacyNotifySwitch?.checked,
            onOpenVaAppDetails = { onOpenAppDetails(BridgeProtocol.VOICEASSIST_PACKAGE) },
            onOpenMirrorAppDetails = { onOpenAppDetails(BridgeProtocol.MIRROR_PACKAGE) }
        )
    }

    val renderVoiceAssistDevices: LazyListScope.() -> Unit = {
        voiceAssistDeviceItems(
            isTabletView = isTablet,
            solutionMode = solutionMode,
            vaStatus = vaStatus,
            vaScopeMissing = vaScopeMissing,
            remoteDevices = remoteDevices,
            rules = rules,
            appLabelMap = appLabelMap,
            deviceMap = deviceMap,
            showTabletVaRulesExpanded = showTabletVaRulesExpanded,
            onRequestVaScope = { onRequestScope(listOf(BridgeProtocol.VOICEASSIST_PACKAGE)) },
            onRefresh = onRefresh,
            onRefreshDevices = onRefreshVoiceAssistDevices,
            onShowManualTargetDialog = { showManualTargetDialog = true },
            onEditDevice = { editingDevice = it },
            onRequestClearRules = { showClearRulesConfirm = true }
        )
    }

    AdaptiveTabScaffold(
        title = "跨设备通知",
        outerPadding = outerPadding,
        actions = {
            AdaptiveTopBarIconButton(
                onClick = onOpenHistory,
                imageVector = AppSymbols.History,
                contentDescription = "收发历史"
            )
        },
        content = {
            renderSolutionCard()
            if (isTablet) {
                if (showNativeSection) {
                    renderNativeCore()
                    renderNativeDevices()
                }
                if (showVoiceAssistSection) {
                    renderVoiceAssistCore()
                    renderVoiceAssistDevices()
                }
            } else {
                if (showVoiceAssistSection) {
                    renderVoiceAssistCore()
                    renderVoiceAssistDevices()
                }
                if (showNativeSection) {
                    renderNativeCore()
                    renderNativeDevices()
                }
            }
        },
        dialogs = {
            val activeRule = editingDevice?.let { dev ->
                rules.find { it.targetId == dev.deviceId && it.status == "active" }
                    ?: rules.find { it.targetId == dev.deviceId }
            }
            RuleEditorDialog(
                device = editingDevice,
                existingRule = activeRule,
                installedApps = installedApps,
                onDismiss = { editingDevice = null },
                onDelete = { rule ->
                    onDeleteRule(rule)
                    editingDevice = null
                },
                onSave = { dev, draft ->
                    onUpsertRule(dev, activeRule?.ruleId, draft)
                    editingDevice = null
                }
            )

            ConfirmDestructiveDialog(
                show = showClearRulesConfirm,
                title = "清空全部转发规则？",
                summary = "确定移除所有设备的超级小爱转发规则？将同时收回对应设备的转发授权，停止向所有设备转发。",
                confirmText = "确认清空",
                onDismiss = { showClearRulesConfirm = false },
                onConfirm = {
                    showClearRulesConfirm = false
                    onClearRules()
                }
            )

            val cachedPeerApps = remember(remoteAppCatalogs, mergedRemoteLabels) {
                val byPkg = linkedMapOf<String, InstalledAppInfo>()
                remoteAppCatalogs.values.forEach { snap ->
                    snap.apps.forEach { app -> byPkg.putIfAbsent(app.packageName, app) }
                }
                mergedRemoteLabels.forEach { (pkg, label) ->
                    if (label.isNotBlank() && !byPkg.containsKey(pkg)) {
                        byPkg[pkg] = InstalledAppInfo(packageName = pkg, label = label, isSystem = false)
                    }
                }
                byPkg.values.toList()
            }
            IncomingBlockedAppsDialog(
                show = showIncomingBlockDialog,
                blockedPackages = vaStatus.blockedIncomingPackages,
                recentIncomingApps = vaStatus.recentIncomingApps,
                installedApps = installedApps,
                peerRemoteApps = cachedPeerApps,
                onDismiss = { showIncomingBlockDialog = false },
                onSave = { pkgs ->
                    showIncomingBlockDialog = false
                    onSaveIncomingBlockedPackages(pkgs)
                }
            )

            ManualDeviceDialog(
                show = showManualTargetDialog,
                onDismiss = { showManualTargetDialog = false },
                onConfirm = { devId, devName ->
                    showManualTargetDialog = false
                    editingDevice = RemoteDeviceInfo(
                        deviceId = devId,
                        name = devName.ifBlank { devId },
                        source = "manual",
                        continuityId = "",
                        isCurrentDevice = false,
                        isOnline = true,
                        mitalkOnline = false,
                        continuityReachable = false,
                        permissionGranted = false
                    )
                }
            )

            NativeSubscriptionEditorDialog(
                target = editingNativeTarget,
                existingSub = editingNativeTarget?.first?.let { nativeReceiveSubMap[it] },
                installedApps = installedApps,
                remoteCatalog = editingNativeTarget?.first?.let { remoteAppCatalogs[it] },
                remoteLabels = mergedRemoteLabels,
                nativeAllAppsEnabled = nativeAllApps,
                onDismiss = { editingNativeTarget = null },
                onRefreshRemoteApps = { deviceId -> onFetchRemoteApps(deviceId, true) },
                onToggleReceiveSwitch = { deviceId, enabled ->
                    onSetNativeDeviceSwitch("notification_receive_feature", deviceId, enabled)
                },
                onSave = { deviceId, packages ->
                    onSaveNativeSubscription(deviceId, packages)
                    editingNativeTarget = null
                },
                onRemove = { deviceId ->
                    onRemoveNativeSubscription("notification_receive_feature", deviceId)
                    editingNativeTarget = null
                }
            )

            NativeSendTargetDialog(
                entry = editingSendTarget?.let { cur ->
                    nativeNotifyState.sendSubscriptions.find { it.deviceId == cur.deviceId } ?: cur
                },
                appLabelMap = appLabelMap,
                onDismiss = { editingSendTarget = null },
                onToggleSwitch = { deviceId, enabled ->
                    onSetNativeDeviceSwitch("notification_trans_feature", deviceId, enabled)
                },
                onRemove = { deviceId ->
                    onRemoveNativeSubscription("notification_trans_feature", deviceId)
                    editingSendTarget = null
                }
            )

            ManualDeviceDialog(
                show = showManualNativeDialog,
                onDismiss = { showManualNativeDialog = false },
                onConfirm = { devId, devName ->
                    showManualNativeDialog = false
                    editingNativeTarget = devId to devName.ifBlank { devId }
                }
            )
        }
    )
}
