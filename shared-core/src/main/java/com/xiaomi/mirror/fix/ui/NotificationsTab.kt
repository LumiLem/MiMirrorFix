@file:Suppress("DEPRECATION")

package com.xiaomi.mirror.fix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import com.xiaomi.mirror.fix.bridge.MilinkNotificationHelper
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
fun NotificationsTab(
    innerPadding: PaddingValues,
    scrollBehavior: ScrollBehavior,
    isRefreshing: Boolean,
    vaStatus: VoiceAssistStatus,
    milinkStatus: MilinkStatusSnapshot,
    nativeNotifyState: NativeNotifyState,
    devices: List<RemoteDeviceInfo>,
    rules: List<ForwardRuleInfo>,
    installedApps: List<InstalledAppInfo>,
    busyMessage: String?,
    solutionMode: NotificationSolutionMode,
    onChangeSolutionMode: (NotificationSolutionMode) -> Unit,
    deviceRoleOverride: DeviceRoleOverride,
    onChangeDeviceRoleOverride: (DeviceRoleOverride) -> Unit,
    bypassLockScreen: Boolean,
    onToggleBypassLockScreen: (Boolean) -> Unit,
    syncFocusIsland: Boolean,
    onToggleSyncFocusIsland: (Boolean) -> Unit,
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
    onRemoveNativeSubscription: (feature: String, deviceId: String) -> Unit,
    onRefresh: () -> Unit,
    onGrantNls: () -> Unit,
    onOpenNlsSettings: () -> Unit,
    onToggleLegacyShareNotification: (Boolean) -> Unit,
    onUpsertRule: (
        target: RemoteDeviceInfo,
        draft: PresetAppCatalog.RuleDraft
    ) -> Unit,
    onDeleteRule: (ForwardRuleInfo) -> Unit
) {
    var editingDevice by remember { mutableStateOf<RemoteDeviceInfo?>(null) }
    var showManualTargetDialog by remember { mutableStateOf(false) }
    var editingNativeTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showManualNativeDialog by remember { mutableStateOf(false) }
    var showPhoneReceiveExpanded by remember { mutableStateOf(false) }
    var showTabletVaRulesExpanded by remember { mutableStateOf(false) }

    val detectedIsTablet = remember(nativeNotifyState.isTablet) {
        MilinkNotificationHelper.isPadBuild() || nativeNotifyState.isTablet
    }
    val effectiveIsTablet = when (deviceRoleOverride) {
        DeviceRoleOverride.AUTO -> detectedIsTablet
        DeviceRoleOverride.PHONE -> false
        DeviceRoleOverride.TABLET -> true
    }

    val legacyNotifySwitch = milinkStatus.connectivity.find { it.key == "share_notification" }
    val appLabelMap = remember(installedApps) { PresetAppCatalog.buildAppLabelMap(installedApps) }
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
                    subscribeStatus = 1,
                    source = "subscribed"
                )
            }
        }
        map.values.sortedWith(
            compareByDescending<NativeNotifyDeviceInfo> { dev ->
                nativeNotifyState.receiveSubscriptions.any { it.deviceId == dev.deviceId && it.apps.isNotEmpty() }
            }.thenByDescending { it.isOnline }.thenBy { it.deviceName.lowercase() }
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
                    .thenByDescending { it.isOnline }
                    .thenByDescending { it.deviceId in activeTargets }
                    .thenBy { it.name.lowercase() }
            )
    }
    val deviceMap = remember(devices) { devices.associateBy { it.deviceId } }

    PullToRefresh(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        contentPadding = PaddingValues(top = innerPadding.calculateTopPadding()),
        topAppBarScrollBehavior = scrollBehavior
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .scrollEndHaptic()
                .overScrollVertical(),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 20.dp
            )
        ) {
            if (!busyMessage.isNullOrBlank()) {
                item {
                    Spacer(modifier = Modifier.height(6.dp))
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                    ) {
                        BasicComponent(
                            title = "操作状态",
                            summary = busyMessage
                        )
                    }
                }
            }

            item { SmallTitle(text = "跨设备方案与本机形态") }

            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    val nativeActiveCount = nativeNotifyState.receiveSubscriptions.count { it.apps.isNotEmpty() }
                    val detectedLabel = if (detectedIsTablet) "平板端" else "手机端"
                    val roleItems = listOf(
                        "自动识别（当前：$detectedLabel）",
                        DeviceRoleOverride.PHONE.label,
                        DeviceRoleOverride.TABLET.label
                    )
                    val roleIndex = DeviceRoleOverride.entries.indexOf(deviceRoleOverride).coerceAtLeast(0)
                    OverlayDropdownPreference(
                        title = "本机设备形态",
                        summary = if (effectiveIsTablet) {
                            "当前按「平板端」展示：优先解锁原生近场接收与订阅手机"
                        } else {
                            "当前按「手机端」展示：优先配置超级小爱发送规则与原生发送端配合"
                        },
                        items = roleItems,
                        selectedIndex = roleIndex,
                        onSelectedIndexChange = { idx ->
                            DeviceRoleOverride.entries.getOrNull(idx)?.let(onChangeDeviceRoleOverride)
                        }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    val solutionItems = NotificationSolutionMode.entries.map { it.label }
                    val solutionIndex = NotificationSolutionMode.entries.indexOf(solutionMode).coerceAtLeast(0)
                    OverlayDropdownPreference(
                        title = "跨设备通知方案选择",
                        summary = "${solutionMode.description}。两套通道底层各自独立，无额外共存开关，避免对同一设备同一应用双开即可。",
                        items = solutionItems,
                        selectedIndex = solutionIndex,
                        onSelectedIndexChange = { idx ->
                            NotificationSolutionMode.entries.getOrNull(idx)?.let(onChangeSolutionMode)
                        }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StatusBadge(
                            text = "本机:$detectedLabel${if (deviceRoleOverride != DeviceRoleOverride.AUTO) "(手动)" else ""}",
                            tone = BadgeTone.PRIMARY
                        )
                        if (effectiveIsTablet || nativeNotifyState.padReceiveEnabled) {
                            StatusBadge(
                                text = if (nativeNotifyState.padReceiveEnabled) "原生接收:已开" else "原生接收:未开",
                                tone = if (nativeNotifyState.padReceiveEnabled) BadgeTone.SUCCESS else BadgeTone.NEUTRAL
                            )
                        }
                        if (effectiveIsTablet) {
                            StatusBadge(
                                text = "原生订阅:$nativeActiveCount",
                                tone = if (nativeActiveCount > 0) BadgeTone.SUCCESS else BadgeTone.NEUTRAL
                            )
                        } else {
                            StatusBadge(
                                text = "原生被订阅:${nativeNotifyState.sendSubscriptions.size}",
                                tone = if (nativeNotifyState.sendSubscriptions.isNotEmpty()) BadgeTone.PRIMARY else BadgeTone.NEUTRAL
                            )
                        }
                        StatusBadge(
                            text = "小爱规则:${rules.size}",
                            tone = if (rules.isNotEmpty()) BadgeTone.PRIMARY else BadgeTone.NEUTRAL
                        )
                    }
                }
            }

            val showNativeSection = solutionMode != NotificationSolutionMode.VOICEASSIST_ONLY
            val showVoiceAssistSection = solutionMode != NotificationSolutionMode.NATIVE_ONLY
            val voiceAssistFirst = !effectiveIsTablet && solutionMode == NotificationSolutionMode.AUTO

            if (voiceAssistFirst) {
                if (showVoiceAssistSection) {
                    voiceAssistSection(
                        isTabletView = effectiveIsTablet,
                        solutionMode = solutionMode,
                        vaStatus = vaStatus,
                        remoteDevices = remoteDevices,
                        rules = rules,
                        appLabelMap = appLabelMap,
                        deviceMap = deviceMap,
                        bypassLockScreen = bypassLockScreen,
                        syncFocusIsland = syncFocusIsland,
                        showTabletVaRulesExpanded = showTabletVaRulesExpanded,
                        onToggleTabletVaRulesExpanded = { showTabletVaRulesExpanded = it },
                        onToggleBypassLockScreen = onToggleBypassLockScreen,
                        onToggleSyncFocusIsland = onToggleSyncFocusIsland,
                        onGrantNls = onGrantNls,
                        onOpenNlsSettings = onOpenNlsSettings,
                        onRefresh = onRefresh,
                        onShowManualTargetDialog = { showManualTargetDialog = true },
                        onEditDevice = { editingDevice = it }
                    )
                }
                if (showNativeSection) {
                    nativeNotifySection(
                        isTabletView = effectiveIsTablet,
                        solutionMode = solutionMode,
                        nativeNotifyState = nativeNotifyState,
                        legacyNotifySwitch = legacyNotifySwitch,
                        mergedNativeDevices = mergedNativeDevices,
                        nativeReceiveSubMap = nativeReceiveSubMap,
                        appLabelMap = appLabelMap,
                        unlockPadNativeNotify = unlockPadNativeNotify,
                        nativeBypassLockScreen = nativeBypassLockScreen,
                        nativeAllApps = nativeAllApps,
                        nativeBidirectional = nativeBidirectional,
                        showPhoneReceiveExpanded = showPhoneReceiveExpanded,
                        onTogglePhoneReceiveExpanded = { showPhoneReceiveExpanded = it },
                        onToggleUnlockPadNativeNotify = onToggleUnlockPadNativeNotify,
                        onTogglePadReceiveState = onTogglePadReceiveState,
                        onToggleNativeBypassLockScreen = onToggleNativeBypassLockScreen,
                        onToggleNativeAllApps = onToggleNativeAllApps,
                        onToggleNativeBidirectional = onToggleNativeBidirectional,
                        onToggleLegacyShareNotification = onToggleLegacyShareNotification,
                        onOpenNativeNotificationSettings = onOpenNativeNotificationSettings,
                        onStartNativeDiscovery = onStartNativeDiscovery,
                        onShowManualNativeDialog = { showManualNativeDialog = true },
                        onEditNativeTarget = { editingNativeTarget = it },
                        onRemoveNativeSubscription = onRemoveNativeSubscription
                    )
                }
            } else {
                if (showNativeSection) {
                    nativeNotifySection(
                        isTabletView = effectiveIsTablet,
                        solutionMode = solutionMode,
                        nativeNotifyState = nativeNotifyState,
                        legacyNotifySwitch = legacyNotifySwitch,
                        mergedNativeDevices = mergedNativeDevices,
                        nativeReceiveSubMap = nativeReceiveSubMap,
                        appLabelMap = appLabelMap,
                        unlockPadNativeNotify = unlockPadNativeNotify,
                        nativeBypassLockScreen = nativeBypassLockScreen,
                        nativeAllApps = nativeAllApps,
                        nativeBidirectional = nativeBidirectional,
                        showPhoneReceiveExpanded = showPhoneReceiveExpanded,
                        onTogglePhoneReceiveExpanded = { showPhoneReceiveExpanded = it },
                        onToggleUnlockPadNativeNotify = onToggleUnlockPadNativeNotify,
                        onTogglePadReceiveState = onTogglePadReceiveState,
                        onToggleNativeBypassLockScreen = onToggleNativeBypassLockScreen,
                        onToggleNativeAllApps = onToggleNativeAllApps,
                        onToggleNativeBidirectional = onToggleNativeBidirectional,
                        onToggleLegacyShareNotification = onToggleLegacyShareNotification,
                        onOpenNativeNotificationSettings = onOpenNativeNotificationSettings,
                        onStartNativeDiscovery = onStartNativeDiscovery,
                        onShowManualNativeDialog = { showManualNativeDialog = true },
                        onEditNativeTarget = { editingNativeTarget = it },
                        onRemoveNativeSubscription = onRemoveNativeSubscription
                    )
                }
                if (showVoiceAssistSection) {
                    voiceAssistSection(
                        isTabletView = effectiveIsTablet,
                        solutionMode = solutionMode,
                        vaStatus = vaStatus,
                        remoteDevices = remoteDevices,
                        rules = rules,
                        appLabelMap = appLabelMap,
                        deviceMap = deviceMap,
                        bypassLockScreen = bypassLockScreen,
                        syncFocusIsland = syncFocusIsland,
                        showTabletVaRulesExpanded = showTabletVaRulesExpanded,
                        onToggleTabletVaRulesExpanded = { showTabletVaRulesExpanded = it },
                        onToggleBypassLockScreen = onToggleBypassLockScreen,
                        onToggleSyncFocusIsland = onToggleSyncFocusIsland,
                        onGrantNls = onGrantNls,
                        onOpenNlsSettings = onOpenNlsSettings,
                        onRefresh = onRefresh,
                        onShowManualTargetDialog = { showManualTargetDialog = true },
                        onEditDevice = { editingDevice = it }
                    )
                }
            }
        }
    }

    val currentRuleForDevice = editingDevice?.let { dev -> rules.find { it.targetId == dev.deviceId } }

    RuleEditorDialog(
        device = editingDevice,
        existingRule = currentRuleForDevice,
        installedApps = installedApps,
        onDismiss = { editingDevice = null },
        onDelete = { rule ->
            onDeleteRule(rule)
            editingDevice = null
        },
        onSave = { dev, draft ->
            onUpsertRule(dev, draft)
            editingDevice = null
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
        nativeAllAppsEnabled = nativeAllApps,
        onDismiss = { editingNativeTarget = null },
        onSave = { deviceId, packages ->
            onSaveNativeSubscription(deviceId, packages)
            editingNativeTarget = null
        },
        onRemove = { deviceId ->
            onRemoveNativeSubscription("notification_receive_feature", deviceId)
            editingNativeTarget = null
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

private fun LazyListScope.nativeNotifySection(
    isTabletView: Boolean,
    solutionMode: NotificationSolutionMode,
    nativeNotifyState: NativeNotifyState,
    legacyNotifySwitch: ConnectivitySwitchState?,
    mergedNativeDevices: List<NativeNotifyDeviceInfo>,
    nativeReceiveSubMap: Map<String, NativeSubscriptionEntry>,
    appLabelMap: Map<String, String>,
    unlockPadNativeNotify: Boolean,
    nativeBypassLockScreen: Boolean,
    nativeAllApps: Boolean,
    nativeBidirectional: Boolean,
    showPhoneReceiveExpanded: Boolean,
    onTogglePhoneReceiveExpanded: (Boolean) -> Unit,
    onToggleUnlockPadNativeNotify: (Boolean) -> Unit,
    onTogglePadReceiveState: (Boolean) -> Unit,
    onToggleNativeBypassLockScreen: (Boolean) -> Unit,
    onToggleNativeAllApps: (Boolean) -> Unit,
    onToggleNativeBidirectional: (Boolean) -> Unit,
    onToggleLegacyShareNotification: (Boolean) -> Unit,
    onOpenNativeNotificationSettings: () -> Unit,
    onStartNativeDiscovery: () -> Unit,
    onShowManualNativeDialog: () -> Unit,
    onEditNativeTarget: (Pair<String, String>) -> Unit,
    onRemoveNativeSubscription: (feature: String, deviceId: String) -> Unit
) {
    val sectionTitle = if (isTabletView) {
        "小米原生跨设备通知 · 平板接收端解锁 (com.milink.service)"
    } else {
        "小米原生跨设备通知 · 手机发送端配合 (com.milink.service)"
    }
    item { SmallTitle(text = sectionTitle) }

    item {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        ) {
            val nativeBridgeSummary = if (nativeNotifyState.alive) {
                buildString {
                    append("进程:${nativeNotifyState.processName.ifBlank { "crossdeviceservice" }} · ")
                    append("识别:${if (nativeNotifyState.isTablet) "平板" else "手机"} · ")
                    append("互联总开关:${if (nativeNotifyState.connectionServiceEnabled) "已开" else "关闭"} · ")
                    append("隐私:${if (nativeNotifyState.privacyEnabled) "已授权" else "未开启"}")
                    append("\n近场接收:${if (nativeNotifyState.padReceiveEnabled) "开启" else "关闭"}")
                    append(" · 发送监听权:${if (nativeNotifyState.nlsEnabled) "已授权" else "未开启"}")
                }
            } else {
                nativeNotifyState.error ?: "设备互联通知通道未连接（请在 LSPosed 勾选 com.milink.service 并重启设备互联）"
            }

            BasicComponent(
                title = if (nativeNotifyState.alive) "原生跨设备通知通道已挂载" else "原生通知通道未连接",
                summary = nativeBridgeSummary
            )

            val showTabletControls = isTabletView ||
                nativeBidirectional ||
                solutionMode == NotificationSolutionMode.BOTH_ALL ||
                showPhoneReceiveExpanded

            if (isTabletView) {
                SwitchPreference(
                    title = "解锁平板原生跨设备通知功能",
                    summary = if (unlockPadNativeNotify) {
                        "已开启：放开平板设置入口、本机发现支持及云端订阅校验本地兜底"
                    } else {
                        "已关闭：恢复系统默认限制（平板端不可用原生跨设备通知）"
                    },
                    checked = unlockPadNativeNotify,
                    onCheckedChange = onToggleUnlockPadNativeNotify
                )

                SwitchPreference(
                    title = "平板近场接收开关 (WLAN 直连)",
                    summary = if (nativeNotifyState.padReceiveEnabled) {
                        "已开启：接收同账号局域网手机推送过来的跨设备通知，支持点击打开手机小窗"
                    } else {
                        "已关闭：屏蔽所有来自附近设备的近场通知弹窗"
                    },
                    checked = nativeNotifyState.padReceiveEnabled,
                    onCheckedChange = onTogglePadReceiveState
                )
            }

            SwitchPreference(
                title = if (isTabletView) "去除亮屏解锁限制（配合发送端）" else "去除发送端亮屏解锁限制（亮屏也同步）",
                summary = if (nativeBypassLockScreen) {
                    "已开启：本机作为发送端亮屏解锁使用时也会实时同步通知"
                } else {
                    "已关闭：遵守原生策略，仅在发送端息屏或锁屏状态下转发通知"
                },
                checked = nativeBypassLockScreen,
                onCheckedChange = onToggleNativeBypassLockScreen
            )

            SwitchPreference(
                title = "突破 6 应用白名单限制（全应用可扩展）",
                summary = if (nativeAllApps) {
                    if (isTabletView) {
                        "已开启：除微信/QQ/飞书/钉钉/企微/短信外，支持订阅并展示任意第三方应用通知（需手机也启用）"
                    } else {
                        "已开启：允许平板端订阅除微信/QQ/飞书/钉钉/企微/短信外的任意本机第三方应用并放行推送"
                    }
                } else {
                    "已关闭：仅允许系统原生白名单内的 6 款预置应用流转"
                },
                checked = nativeAllApps,
                onCheckedChange = onToggleNativeAllApps
            )

            SwitchPreference(
                title = "允许「平板 ↔ 手机」双向发现与反向同步（可选）",
                summary = if (nativeBidirectional) {
                    "已开启：手机可发现并订阅平板，平板也可作为发送端向手机反向推送通知"
                } else {
                    "已关闭（默认）：主要面向「手机 → 平板」发送/接收，减少额外发现开销"
                },
                checked = nativeBidirectional,
                onCheckedChange = onToggleNativeBidirectional
            )

            if (legacyNotifySwitch != null) {
                SwitchPreference(
                    title = "系统跨设备通知开关 (share_notification)",
                    summary = "同步控制设备互联跨设备通知发送总开关 (${if (legacyNotifySwitch.checked) "开启" else "关闭"})",
                    checked = legacyNotifySwitch.checked,
                    onCheckedChange = onToggleLegacyShareNotification
                )
            }

            ArrowPreference(
                title = "打开系统原生「跨设备通知」设置页",
                summary = "直接拉起系统设备互联的跨设备通知收发管理界面 (FeatureNotificationActivity)",
                onClick = onOpenNativeNotificationSettings
            )

            if (!isTabletView) {
                if (showTabletControls) {
                    SwitchPreference(
                        title = "解锁平板/本机原生跨设备接收能力",
                        summary = "手机默认作发送端一般无需开启；开启双向反向接收或调试时可启用",
                        checked = unlockPadNativeNotify,
                        onCheckedChange = onToggleUnlockPadNativeNotify
                    )
                    SwitchPreference(
                        title = "本机近场接收开关 (WLAN 直连)",
                        summary = if (nativeNotifyState.padReceiveEnabled) {
                            "已开启：接收附近设备（如平板反向）推送的近场通知"
                        } else {
                            "已关闭：手机端默认不额外接收来自平板的近场通知"
                        },
                        checked = nativeNotifyState.padReceiveEnabled,
                        onCheckedChange = onTogglePadReceiveState
                    )
                    if (!nativeBidirectional && solutionMode != NotificationSolutionMode.BOTH_ALL) {
                        ArrowPreference(
                            title = "收起本机原生接收 / 平板解锁选项",
                            summary = "手机主要作为发送端配合平板订阅，通常无需配置接收侧",
                            onClick = { onTogglePhoneReceiveExpanded(false) }
                        )
                    }
                } else {
                    ArrowPreference(
                        title = "显示本机原生接收 / 平板解锁选项",
                        summary = "当前识别为手机（发送端主导），默认已隐藏仅平板接收端需用的解锁选项",
                        onClick = { onTogglePhoneReceiveExpanded(true) }
                    )
                }
            }
        }
    }

    val showReceiveDevicesSection = isTabletView ||
        nativeBidirectional ||
        solutionMode == NotificationSolutionMode.BOTH_ALL ||
        showPhoneReceiveExpanded ||
        nativeNotifyState.receiveSubscriptions.isNotEmpty()

    if (showReceiveDevicesSection) {
        item {
            SmallTitle(
                text = if (isTabletView) "原生通知订阅设备（从手机订阅 → 本平板接收）"
                else "原生通知订阅设备（反向接收平板通知）"
            )
        }

        if (mergedNativeDevices.isEmpty()) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    insideMargin = PaddingValues(16.dp)
                ) {
                    Text(
                        text = "暂未扫描到附近的同账号设备。请确保两端登录同一小米账号、开启蓝牙与同一 WLAN，并在「设备互联」页开启互联服务总开关。",
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TextButton(
                            text = "立即扫描附近设备",
                            onClick = onStartNativeDiscovery,
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "手动输入设备 ID",
                            onClick = onShowManualNativeDialog,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        } else {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    mergedNativeDevices.forEachIndexed { idx, dev ->
                        val sub = nativeReceiveSubMap[dev.deviceId]
                        val subCount = sub?.apps?.size ?: 0
                        val badges = buildList {
                            add(dev.deviceTypeName to BadgeTone.PRIMARY)
                            add(
                                if (dev.isOnline) "近场在线" to BadgeTone.SUCCESS
                                else "已缓存/离线" to BadgeTone.NEUTRAL
                            )
                            add(
                                if (subCount > 0) "已订阅 $subCount 个应用" to BadgeTone.SUCCESS
                                else "未订阅" to BadgeTone.WARNING
                            )
                        }
                        val previewApps = sub?.apps?.take(4)
                            ?.joinToString("、") { pkg -> appLabelMap[pkg] ?: pkg }
                            .orEmpty()
                        val subtitle = if (subCount > 0) {
                            "已订阅: $previewApps${if (subCount > 4) " 等共${subCount}个" else ""} · 点击修改或扩容第三方应用"
                        } else {
                            "设备 ID: ${dev.deviceId} · 点击配置并向该设备发起跨设备通知订阅"
                        }
                        DeviceListItemRow(
                            title = dev.deviceName.ifBlank { dev.deviceId },
                            badges = badges,
                            subtitle = subtitle,
                            onClick = {
                                onEditNativeTarget(dev.deviceId to dev.deviceName.ifBlank { dev.deviceId })
                            }
                        )
                        if (idx < mergedNativeDevices.lastIndex) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    ArrowPreference(
                        title = "重新扫描附近可订阅设备",
                        summary = "主动触发 Lyra 发现（蓝牙/WLAN）并刷新在线列表",
                        onClick = onStartNativeDiscovery
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    ArrowPreference(
                        title = "手动指定设备 ID 进行订阅",
                        summary = "若列表未显示目标设备，可直接填入 deviceId 管理订阅",
                        onClick = onShowManualNativeDialog
                    )
                }
            }
        }
    }

    if (!isTabletView || nativeNotifyState.sendSubscriptions.isNotEmpty()) {
        item { SmallTitle(text = "正在向外发送本机原生通知 (${nativeNotifyState.sendSubscriptions.size})") }
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                if (nativeNotifyState.sendSubscriptions.isEmpty()) {
                    BasicComponent(
                        title = "暂无远端设备订阅本机",
                        summary = "原生方案由平板端主动发现并订阅手机。请在平板端开启「解锁平板原生跨设备通知功能」后扫描订阅本机；如需突破 6 应用/亮屏限制，保留上方发送端开关即可。"
                    )
                } else {
                    nativeNotifyState.sendSubscriptions.forEachIndexed { idx, entry ->
                        val previewApps = entry.apps.take(4)
                            .joinToString("、") { pkg -> appLabelMap[pkg] ?: pkg }
                        DeviceListItemRow(
                            title = "${entry.deviceName.ifBlank { entry.deviceId }} (${entry.deviceTypeName})",
                            badges = listOf(
                                (if (entry.deviceSwitch == 1) "发送开启" else "发送暂停") to
                                    (if (entry.deviceSwitch == 1) BadgeTone.SUCCESS else BadgeTone.NEUTRAL),
                                "订阅 ${entry.apps.size} 应用" to BadgeTone.PRIMARY
                            ),
                            subtitle = "接收本机应用: ${previewApps.ifBlank { "无" }}${if (entry.apps.size > 4) " 等" else ""}（点击移除该订阅端）",
                            onClick = {
                                onRemoveNativeSubscription("notification_trans_feature", entry.deviceId)
                            }
                        )
                        if (idx < nativeNotifyState.sendSubscriptions.lastIndex) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.voiceAssistSection(
    isTabletView: Boolean,
    solutionMode: NotificationSolutionMode,
    vaStatus: VoiceAssistStatus,
    remoteDevices: List<RemoteDeviceInfo>,
    rules: List<ForwardRuleInfo>,
    appLabelMap: Map<String, String>,
    deviceMap: Map<String, RemoteDeviceInfo>,
    bypassLockScreen: Boolean,
    syncFocusIsland: Boolean,
    showTabletVaRulesExpanded: Boolean,
    onToggleTabletVaRulesExpanded: (Boolean) -> Unit,
    onToggleBypassLockScreen: (Boolean) -> Unit,
    onToggleSyncFocusIsland: (Boolean) -> Unit,
    onGrantNls: () -> Unit,
    onOpenNlsSettings: () -> Unit,
    onRefresh: () -> Unit,
    onShowManualTargetDialog: () -> Unit,
    onEditDevice: (RemoteDeviceInfo) -> Unit
) {
    val compactOnTablet = isTabletView &&
        solutionMode == NotificationSolutionMode.AUTO &&
        !showTabletVaRulesExpanded &&
        rules.isEmpty()

    if (compactOnTablet) {
        item { SmallTitle(text = "超级小爱跨设备通知 · 平板接收协同 (com.miui.voiceassist)") }
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                BasicComponent(
                    title = if (vaStatus.alive) "超级小爱 Bridge 已挂载（接收侧就绪）" else "超级小爱 Bridge 未连接",
                    summary = "超级小爱规则通常在发送端（手机）配置；平板作为接收端只需保持 Bridge 挂载即可自动同步超级岛样式，一般无需本机新建规则。"
                )
                SwitchPreference(
                    title = "跨端同步超级岛 / 焦点通知样式",
                    summary = if (syncFocusIsland) {
                        "已开启：收到手机转发的超级岛/焦点通知时，自动在平板端还原焦点样式"
                    } else {
                        "已关闭：按常规通知样式显示手机发来的超级小爱转发通知"
                    },
                    checked = syncFocusIsland,
                    onCheckedChange = onToggleSyncFocusIsland
                )
                ArrowPreference(
                    title = "展开平板端超级小爱规则配置",
                    summary = "仅需配置「平板 → 手机/电脑」反向转发通知时展开",
                    onClick = { onToggleTabletVaRulesExpanded(true) }
                )
            }
        }
        return
    }

    val headerTitle = if (isTabletView) {
        "超级小爱跨设备通知引擎 · 平板反向转发 (com.miui.voiceassist)"
    } else {
        "超级小爱跨设备通知引擎 · 手机发送规则 (com.miui.voiceassist)"
    }
    item { SmallTitle(text = headerTitle) }

    item {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        ) {
            val bridgeSummary = if (vaStatus.alive) {
                buildString {
                    append("PID ${vaStatus.pid} · ")
                    append("规则库:${if (vaStatus.hasStore) "已就绪" else "待初始化"} · ")
                    append("设备通道:${if (vaStatus.hasDeviceService) "已就绪" else "待初始化"} · ")
                    append("监听权:${if (vaStatus.nlsGranted) "已授权" else "未授权"}")
                    if (vaStatus.localDeviceName.isNotBlank()) {
                        append("\n本机: ${vaStatus.localDeviceName}")
                    }
                    if (isTabletView) {
                        append("\n提示：若平板仅用于接收手机通知，无需在此建立规则")
                    }
                }
            } else {
                vaStatus.error ?: "超级小爱 Bridge 未连接（请在 LSPosed 勾选 com.miui.voiceassist 并重启超级小爱）"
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
                    summary = "若系统限制一键授权，可手动勾选「超级小爱」",
                    onClick = onOpenNlsSettings
                )
            }

            SwitchPreference(
                title = "去除仅锁屏转发限制（亮屏也转发）",
                summary = if (bypassLockScreen) {
                    "已开启：亮屏解锁状态下也会按规则实时转发通知"
                } else {
                    "已关闭：仅锁屏/息屏或跨屏镜像中转发（原生防打扰策略）"
                },
                checked = bypassLockScreen,
                onCheckedChange = onToggleBypassLockScreen
            )
            SwitchPreference(
                title = "跨端同步超级岛 / 焦点通知样式",
                summary = if (syncFocusIsland) {
                    "已开启：原通知为超级岛/焦点通知时，在对端同步还原样式（需收发双端装模块）"
                } else {
                    "已关闭：除短信验证码外，其余焦点通知按普通通知样式转发"
                },
                checked = syncFocusIsland,
                onCheckedChange = onToggleSyncFocusIsland
            )

            if (isTabletView && solutionMode == NotificationSolutionMode.AUTO && rules.isEmpty()) {
                ArrowPreference(
                    title = "收起平板端超级小爱规则配置",
                    summary = "仅保留接收侧超级岛协同，精简页面展示",
                    onClick = { onToggleTabletVaRulesExpanded(false) }
                )
            }
        }
    }

    item { SmallTitle(text = "可接收设备（点击配置或新建规则）") }

    if (!vaStatus.alive || (!vaStatus.hasDeviceService && remoteDevices.isEmpty())) {
        item {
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
        item {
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
        item {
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

    item { SmallTitle(text = "已生效转发规则 (${rules.size})") }

    item {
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

internal enum class BadgeTone {
    SUCCESS,
    PRIMARY,
    WARNING,
    NEUTRAL
}

private fun isRuleTextRedundant(ruleText: String, breakdown: String): Boolean {
    val normNote = ruleText.replace(Regex("[\\s·•.,，。:：()（）]+"), "").lowercase()
    val normBreakdown = breakdown.replace(Regex("[\\s·•.,，。:：()（）]+"), "").lowercase()
    if (normNote.isEmpty()) return true
    if (normBreakdown.isEmpty()) return false
    return normNote == normBreakdown || normBreakdown.contains(normNote)
}

@Composable
internal fun DeviceListItemRow(
    title: String,
    badges: List<Pair<String, BadgeTone>>,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface
            )
            if (badges.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    badges.forEach { (text, tone) ->
                        StatusBadge(text = text, tone = tone)
                    }
                }
            }
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
        }
        Text(
            text = "›",
            fontSize = 20.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
    }
}

@Composable
internal fun StatusBadge(
    text: String,
    tone: BadgeTone
) {
    val isLight = MiuixTheme.colorScheme.background.luminance() > 0.5f
    val (bg, fg) = when (tone) {
        BadgeTone.SUCCESS -> if (isLight) {
            Color(0xFFDFFAE4) to Color(0xFF1A7F37)
        } else {
            Color(0xFF1B3A24) to Color(0xFF6FE393)
        }
        BadgeTone.PRIMARY -> if (isLight) {
            MiuixTheme.colorScheme.primary.copy(alpha = 0.12f) to MiuixTheme.colorScheme.primary
        } else {
            MiuixTheme.colorScheme.primary.copy(alpha = 0.22f) to MiuixTheme.colorScheme.primary
        }
        BadgeTone.WARNING -> if (isLight) {
            Color(0xFFFFF1D6) to Color(0xFF9A5B00)
        } else {
            Color(0xFF3E2E14) to Color(0xFFFFCA6E)
        }
        BadgeTone.NEUTRAL -> if (isLight) {
            Color(0xFFECEEF1) to MiuixTheme.colorScheme.onSurfaceVariantSummary
        } else {
            Color(0xFF2B2E33) to MiuixTheme.colorScheme.onSurfaceVariantSummary
        }
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private enum class AppPickTarget {
    NORMAL_APPS,
    ISLAND_APPS,
    EXCLUDED_APPS
}

@Composable
private fun RuleEditorDialog(
    device: RemoteDeviceInfo?,
    existingRule: ForwardRuleInfo?,
    installedApps: List<InstalledAppInfo>,
    onDismiss: () -> Unit,
    onDelete: (ForwardRuleInfo) -> Unit,
    onSave: (
        target: RemoteDeviceInfo,
        draft: PresetAppCatalog.RuleDraft
    ) -> Unit
) {
    val dev = device
    val ruleKey = existingRule?.let { "${it.ruleId}:${it.ruleText}:${it.andGroups.hashCode()}" } ?: "new"
    val parsed = remember(dev?.deviceId, ruleKey) {
        PresetAppCatalog.parseExistingRule(existingRule)
    }

    var mode by remember(dev?.deviceId, ruleKey) { mutableStateOf(parsed.mode) }
    var selectedApps by remember(dev?.deviceId, ruleKey) { mutableStateOf(parsed.selectedApps) }
    var selectedIslandApps by remember(dev?.deviceId, ruleKey) { mutableStateOf(parsed.selectedIslandApps) }
    var excludedApps by remember(dev?.deviceId, ruleKey) { mutableStateOf(parsed.excludedApps) }
    var includeSmsVerifyCode by remember(dev?.deviceId, ruleKey) { mutableStateOf(parsed.includeSmsVerifyCode) }
    var senderRegex by remember(dev?.deviceId, ruleKey) { mutableStateOf(parsed.senderRegex) }
    var includeTextRegex by remember(dev?.deviceId, ruleKey) { mutableStateOf(parsed.includeTextRegex) }
    var excludeTextRegex by remember(dev?.deviceId, ruleKey) { mutableStateOf(parsed.excludeTextRegex) }
    var customRuleText by remember(dev?.deviceId, ruleKey) { mutableStateOf("") }
    var pickerTarget by remember(dev?.deviceId, ruleKey) { mutableStateOf<AppPickTarget?>(null) }
    var showDeleteConfirm by remember(dev?.deviceId, ruleKey) { mutableStateOf(false) }

    val appLabelMap = remember(installedApps) { PresetAppCatalog.buildAppLabelMap(installedApps) }
    val draft = PresetAppCatalog.RuleDraft(
        mode = mode,
        selectedApps = selectedApps,
        selectedIslandApps = selectedIslandApps,
        excludedApps = excludedApps,
        includeSmsVerifyCode = includeSmsVerifyCode,
        senderRegex = senderRegex,
        includeTextRegex = includeTextRegex,
        excludeTextRegex = excludeTextRegex,
        customRuleText = customRuleText
    )
    val validationError = remember(draft) { PresetAppCatalog.validateRuleDraft(draft) }
    val senderError = remember(senderRegex) { PresetAppCatalog.validateRegex(senderRegex) }
    val includeError = remember(includeTextRegex) { PresetAppCatalog.validateRegex(includeTextRegex) }
    val excludeError = remember(excludeTextRegex) { PresetAppCatalog.validateRegex(excludeTextRegex) }
    val autoPreviewDesc = remember(draft, appLabelMap) {
        PresetAppCatalog.buildAndGroupsForPreset(draft, appLabelMap).second
    }
    val hasSpacedKeywords = remember(senderRegex, includeTextRegex, excludeTextRegex) {
        listOf(senderRegex, includeTextRegex, excludeTextRegex).any { text ->
            text.isNotBlank() && Regex("[\\s,，、]").containsMatchIn(text.trim())
        }
    }

    OverlayDialog(
        show = dev != null,
        title = if (dev != null) "配置通知转发 → ${dev.name}" else "",
        summary = if (existingRule != null && existingRule.ruleText.isNotBlank()) {
            "当前生效: ${existingRule.ruleText}"
        } else {
            "直接写入超级小爱 NotificationSubscriptionStore，实时生效"
        },
        insideMargin = DpSize(0.dp, 24.dp),
        onDismissRequest = onDismiss
    ) {
        if (dev != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 500.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .overScrollVertical(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    item {
                        Text(
                            text = "转发范围模板",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)
                        )
                    }
                    items(RulePresetMode.entries) { candidate ->
                        CheckboxPreference(
                            title = candidate.label,
                            summary = candidate.desc,
                            checked = mode == candidate,
                            insideMargin = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                            onCheckedChange = { checked ->
                                if (checked) mode = candidate
                            }
                        )
                    }

                    if (mode == RulePresetMode.CUSTOM_APPS) {
                        item {
                            val selectedSummary = PresetAppCatalog
                                .formatAppListShort(selectedApps, appLabelMap, limit = 5)
                                .ifBlank { "点击选择要转发全部通知的应用" }
                            ArrowPreference(
                                title = "全部通知应用 (${selectedApps.size} 个)",
                                summary = selectedSummary,
                                insideMargin = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                                onClick = { pickerTarget = AppPickTarget.NORMAL_APPS }
                            )
                        }
                        item {
                            val islandSummary = PresetAppCatalog
                                .formatAppListShort(selectedIslandApps, appLabelMap, limit = 5)
                                .ifBlank { "可选：额外指定仅转发超级岛焦点通知的应用" }
                            ArrowPreference(
                                title = "仅焦点通知应用 (${selectedIslandApps.size} 个)",
                                summary = islandSummary,
                                insideMargin = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                                onClick = { pickerTarget = AppPickTarget.ISLAND_APPS }
                            )
                        }
                    }

                    if (mode == RulePresetMode.CUSTOM_APPS || mode == RulePresetMode.ISLAND_ONLY) {
                        item {
                            SwitchPreference(
                                title = "附带短信验证码",
                                summary = "额外转发短信 (com.android.mms) 验证码",
                                checked = includeSmsVerifyCode,
                                insideMargin = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                                onCheckedChange = { includeSmsVerifyCode = it }
                            )
                        }
                    }

                    item {
                        val excludedSummary = PresetAppCatalog
                            .formatAppListShort(excludedApps, appLabelMap, limit = 5)
                            .ifBlank { "点击选择不希望转发的应用" }
                        ArrowPreference(
                            title = "全局排除应用 (${excludedApps.size} 个)",
                            summary = excludedSummary,
                            insideMargin = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                            onClick = { pickerTarget = AppPickTarget.EXCLUDED_APPS }
                        )
                    }

                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 2.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            TextField(
                                value = senderRegex,
                                onValueChange = { senderRegex = it },
                                label = "仅允许发送人（正则或空格/逗号分隔，如 张三|老板）",
                                useLabelAsPlaceholder = true,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (senderError != null) {
                                Text(
                                    text = "正则语法错误: $senderError",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 2.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            TextField(
                                value = includeTextRegex,
                                onValueChange = { includeTextRegex = it },
                                label = "必须包含关键词（如 验证码|加急 或空格分隔）",
                                useLabelAsPlaceholder = true,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (includeError != null) {
                                Text(
                                    text = "正则语法错误: $includeError",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 2.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            TextField(
                                value = excludeTextRegex,
                                onValueChange = { excludeTextRegex = it },
                                label = "屏蔽关键词（如 广告|推广|营销）",
                                useLabelAsPlaceholder = true,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (excludeError != null) {
                                Text(
                                    text = "正则语法错误: $excludeError",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                    if (hasSpacedKeywords) {
                        item {
                            TextButton(
                                text = "将空格/逗号分隔的关键词快捷转为 | 正则",
                                onClick = {
                                    senderRegex = PresetAppCatalog.keywordsToRegex(senderRegex)
                                    includeTextRegex = PresetAppCatalog.keywordsToRegex(includeTextRegex)
                                    excludeTextRegex = PresetAppCatalog.keywordsToRegex(excludeTextRegex)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp)
                            )
                        }
                    }
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            TextField(
                                value = customRuleText,
                                onValueChange = { customRuleText = it },
                                label = "规则备注名（可选，留空按条件自动生成摘要）",
                                useLabelAsPlaceholder = true,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = validationError ?: "保存后规则描述: ${customRuleText.trim().ifBlank { autoPreviewDesc }}",
                                fontSize = 12.sp,
                                color = if (validationError != null) {
                                    MiuixTheme.colorScheme.onErrorContainer
                                } else {
                                    MiuixTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (existingRule != null) {
                        TextButton(
                            text = "删除规则",
                            onClick = { showDeleteConfirm = true },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        TextButton(
                            text = "取消",
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    TextButton(
                        text = "保存并生效",
                        onClick = {
                            if (validationError == null) {
                                onSave(dev, draft)
                            }
                        },
                        colors = if (validationError == null) {
                            ButtonDefaults.textButtonColorsPrimary()
                        } else {
                            ButtonDefaults.textButtonColors()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    if (existingRule != null) {
        OverlayDialog(
            show = showDeleteConfirm,
            title = "确认删除转发规则？",
            summary = "将移除「${dev?.name ?: existingRule.targetName}」的转发规则 (${existingRule.ruleId})，删除后该设备将不再收到通知转发。",
            onDismissRequest = { showDeleteConfirm = false }
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(
                    text = "取消",
                    onClick = { showDeleteConfirm = false },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "确认删除",
                    onClick = {
                        showDeleteConfirm = false
                        onDelete(existingRule)
                    },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    val activeTarget = pickerTarget
    val pickerTitle = when (activeTarget) {
        AppPickTarget.NORMAL_APPS -> "勾选转发全部通知的应用"
        AppPickTarget.ISLAND_APPS -> "勾选仅转发焦点通知的应用"
        AppPickTarget.EXCLUDED_APPS -> "选择全局排除的应用"
        null -> ""
    }
    val initialForPicker = when (activeTarget) {
        AppPickTarget.NORMAL_APPS -> selectedApps
        AppPickTarget.ISLAND_APPS -> selectedIslandApps
        AppPickTarget.EXCLUDED_APPS -> excludedApps
        null -> emptyList()
    }
    AppMultiPickerDialog(
        show = activeTarget != null,
        title = pickerTitle,
        apps = installedApps,
        initialSelected = initialForPicker,
        onDismiss = { pickerTarget = null },
        onConfirm = { picked ->
            when (activeTarget) {
                AppPickTarget.NORMAL_APPS -> {
                    selectedApps = picked
                    val pickedSet = picked.toSet()
                    selectedIslandApps = selectedIslandApps.filter { it !in pickedSet }
                }
                AppPickTarget.ISLAND_APPS -> {
                    selectedIslandApps = picked
                    val pickedSet = picked.toSet()
                    selectedApps = selectedApps.filter { it !in pickedSet }
                }
                AppPickTarget.EXCLUDED_APPS -> excludedApps = picked
                null -> Unit
            }
            pickerTarget = null
        }
    )
}

@Composable
private fun AppMultiPickerDialog(
    show: Boolean,
    title: String,
    apps: List<InstalledAppInfo>,
    initialSelected: List<String>,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit
) {
    var query by remember(show) { mutableStateOf("") }
    var showSystemApps by remember(show) { mutableStateOf(false) }
    var currentSelected by remember(show, initialSelected) { mutableStateOf(initialSelected.toSet()) }
    val pinnedInitial = remember(show, initialSelected) { initialSelected.toSet() }

    val mergedApps = remember(apps, pinnedInitial) {
        val installedSet = apps.asSequence().map { it.packageName }.toSet()
        val missingFromDevice = pinnedInitial
            .filter { it !in installedSet }
            .map { pkg ->
                val known = PresetAppCatalog.defaultImPackages[pkg]
                    ?: PresetAppCatalog.defaultIslandPackages[pkg]
                    ?: if (pkg == PresetAppCatalog.SMS_PACKAGE) "短信" else pkg
                InstalledAppInfo(
                    packageName = pkg,
                    label = "$known [本机未安装]",
                    isSystem = false
                )
            }
        (missingFromDevice + apps).sortedWith(
            compareByDescending<InstalledAppInfo> { it.packageName in pinnedInitial }
                .thenByDescending { PresetAppCatalog.isPresetApp(it.packageName) }
                .thenBy { it.isSystem }
                .thenBy { it.label.lowercase() }
        )
    }

    val filtered = remember(mergedApps, query, showSystemApps, currentSelected) {
        val q = query.trim().lowercase()
        mergedApps.filter { app ->
            val sysVisible = showSystemApps || !app.isSystem ||
                PresetAppCatalog.isPresetApp(app.packageName) || app.packageName in currentSelected
            val matchQuery = q.isEmpty() ||
                app.label.lowercase().contains(q) ||
                app.packageName.lowercase().contains(q)
            sysVisible && matchQuery
        }
    }

    OverlayDialog(
        show = show,
        title = title,
        summary = "已勾选 ${currentSelected.size} 个应用（已选置顶显示）",
        insideMargin = DpSize(0.dp, 24.dp),
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 480.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TextField(
                value = query,
                onValueChange = { query = it },
                label = "搜索应用名或包名",
                useLabelAsPlaceholder = true,
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
            )
            SwitchPreference(
                title = "显示系统应用",
                summary = "包含日历、时钟、邮件、笔记等系统可启动应用",
                checked = showSystemApps,
                insideMargin = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
                onCheckedChange = { showSystemApps = it }
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(
                    text = "清空",
                    onClick = { currentSelected = emptySet() },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "+常用IM",
                    onClick = {
                        val available = apps.map { it.packageName }.toSet()
                        val imInstalled = PresetAppCatalog.defaultImPackages.keys.filter { it in available }
                        currentSelected = currentSelected + if (imInstalled.isNotEmpty()) imInstalled else PresetAppCatalog.defaultImPackages.keys
                    },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "+常用焦点",
                    onClick = {
                        val available = apps.map { it.packageName }.toSet()
                        val islandInstalled = PresetAppCatalog.defaultIslandPackages.keys.filter { it in available }
                        currentSelected = currentSelected + if (islandInstalled.isNotEmpty()) islandInstalled else PresetAppCatalog.defaultIslandPackages.keys
                    },
                    modifier = Modifier.weight(1f)
                )
            }
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .overScrollVertical()
            ) {
                items(filtered, key = { it.packageName }) { app ->
                    val checked = app.packageName in currentSelected
                    val sysTag = if (app.isSystem) " [系统]" else ""
                    CheckboxPreference(
                        title = "${app.label}$sysTag",
                        summary = app.packageName,
                        checked = checked,
                        insideMargin = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                        onCheckedChange = { isChecked ->
                            currentSelected = if (isChecked) {
                                currentSelected + app.packageName
                            } else {
                                currentSelected - app.packageName
                            }
                        }
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TextButton(
                    text = "取消",
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "确定 (${currentSelected.size})",
                    onClick = { onConfirm(currentSelected.toList()) },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ManualDeviceDialog(
    show: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit
) {
    var deviceId by remember(show) { mutableStateOf("") }
    var deviceName by remember(show) { mutableStateOf("") }

    OverlayDialog(
        show = show,
        title = "手动添加目标设备",
        summary = "输入平板的 Xiaomi 设备 ID 与显示名称",
        onDismissRequest = onDismiss
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TextField(
                value = deviceId,
                onValueChange = { deviceId = it },
                label = "目标设备 ID（必填）",
                useLabelAsPlaceholder = true,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            TextField(
                value = deviceName,
                onValueChange = { deviceName = it },
                label = "设备备注名（如 Xiaomi Pad）",
                useLabelAsPlaceholder = true,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(
                    text = "取消",
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "下一步",
                    onClick = {
                        if (deviceId.isNotBlank()) {
                            onConfirm(deviceId.trim(), deviceName.trim())
                        }
                    },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun NativeSubscriptionEditorDialog(
    target: Pair<String, String>?,
    existingSub: NativeSubscriptionEntry?,
    installedApps: List<InstalledAppInfo>,
    nativeAllAppsEnabled: Boolean,
    onDismiss: () -> Unit,
    onSave: (deviceId: String, packages: List<String>) -> Unit,
    onRemove: (deviceId: String) -> Unit
) {
    val devId = target?.first
    val devName = target?.second ?: ""
    val subKey = existingSub?.apps?.joinToString(",") ?: "new"
    var selectedPackages by remember(devId, subKey) {
        val initList = if (existingSub != null && existingSub.apps.isNotEmpty()) {
            existingSub.apps
        } else {
            nativePresetAppPackages
        }
        mutableStateOf(initList.distinct())
    }
    var showAppPicker by remember(devId) { mutableStateOf(false) }
    var extraPkgInput by remember(devId) { mutableStateOf("") }
    var showDeleteConfirm by remember(devId) { mutableStateOf(false) }

    val appLabelMap = remember(installedApps) { PresetAppCatalog.buildAppLabelMap(installedApps) }
    val allUserApps = remember(installedApps) {
        val userPkgs = installedApps.filter { !it.isSystem || it.packageName in nativePresetAppPackages }
            .map { it.packageName }
        (nativePresetAppPackages + userPkgs).distinct()
    }

    OverlayDialog(
        show = devId != null,
        title = if (devId != null) "原生通知订阅 ← $devName" else "",
        summary = "当前已选 ${selectedPackages.size} 个应用（${if (nativeAllAppsEnabled) "已启用全应用扩展" else "仅限系统预置 6 款"}）",
        insideMargin = DpSize(0.dp, 24.dp),
        onDismissRequest = onDismiss
    ) {
        if (devId != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 500.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "快速应用集预设",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(
                        text = "预置6款",
                        onClick = { selectedPackages = nativePresetAppPackages },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "全部第三方 (${allUserApps.size})",
                        onClick = {
                            selectedPackages = if (nativeAllAppsEnabled) allUserApps else nativePresetAppPackages
                        },
                        enabled = nativeAllAppsEnabled,
                        modifier = Modifier.weight(1f)
                    )
                }

                ArrowPreference(
                    title = "从已安装列表中勾选 (${selectedPackages.size} 个)",
                    summary = selectedPackages.take(6)
                        .joinToString("、") { appLabelMap[it] ?: it }
                        .ifBlank { "点击选择要订阅的应用" },
                    insideMargin = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                    onClick = { showAppPicker = true }
                )

                if (nativeAllAppsEnabled) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextField(
                            value = extraPkgInput,
                            onValueChange = { extraPkgInput = it },
                            label = "追加手机端独有包名（如 com.example.app）",
                            useLabelAsPlaceholder = true,
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "添加",
                            onClick = {
                                val pkg = extraPkgInput.trim()
                                if (pkg.isNotEmpty() && pkg !in selectedPackages) {
                                    selectedPackages = selectedPackages + pkg
                                    extraPkgInput = ""
                                }
                            }
                        )
                    }
                } else {
                    Text(
                        text = "提示：开启上方「突破 6 应用白名单限制」开关后，可订阅对端手机安装的任意第三方应用。",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                }

                Text(
                    text = "说明：保存后将通过 Continuity 向「$devName」发起近场订阅。首次连接时手机端会弹出授权确认窗，允许后再点一次保存即可开始流转。",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (existingSub != null) {
                        TextButton(
                            text = "移除订阅",
                            onClick = { showDeleteConfirm = true },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        TextButton(
                            text = "取消",
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    TextButton(
                        text = "保存订阅 (${selectedPackages.size})",
                        onClick = {
                            val toSave = if (nativeAllAppsEnabled) {
                                selectedPackages
                            } else {
                                selectedPackages.filter { it in nativePresetAppPackages }
                            }
                            onSave(devId, toSave)
                        },
                        enabled = selectedPackages.isNotEmpty(),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    AppMultiPickerDialog(
        show = showAppPicker,
        title = "选择要从「$devName」订阅的应用",
        apps = if (nativeAllAppsEnabled) {
            installedApps
        } else {
            installedApps.filter { it.packageName in nativePresetAppPackages }
        },
        initialSelected = selectedPackages,
        onDismiss = { showAppPicker = false },
        onConfirm = { picked ->
            selectedPackages = picked.distinct()
            showAppPicker = false
        }
    )

    OverlayDialog(
        show = showDeleteConfirm,
        title = "确认移除订阅？",
        summary = "将退订并从本地移除与「$devName」($devId) 的原生通知订阅关系",
        onDismissRequest = { showDeleteConfirm = false }
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(
                text = "取消",
                onClick = { showDeleteConfirm = false },
                modifier = Modifier.weight(1f)
            )
            TextButton(
                text = "确认移除",
                onClick = {
                    showDeleteConfirm = false
                    if (devId != null) onRemove(devId)
                },
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier.weight(1f)
            )
        }
    }
}
