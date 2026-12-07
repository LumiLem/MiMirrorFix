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
import androidx.compose.runtime.LaunchedEffect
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
    remoteAppCatalogs: Map<String, RemoteAppCatalogSnapshot>,
    devices: List<RemoteDeviceInfo>,
    rules: List<ForwardRuleInfo>,
    installedApps: List<InstalledAppInfo>,
    solutionMode: NotificationSolutionMode,
    onChangeSolutionMode: (NotificationSolutionMode) -> Unit,
    bypassLockScreen: Boolean,
    onToggleBypassLockScreen: (Boolean) -> Unit,
    syncFocusIsland: Boolean,
    onToggleSyncFocusIsland: (Boolean) -> Unit,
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
    var editingSendTarget by remember { mutableStateOf<NativeSubscriptionEntry?>(null) }
    var showTabletVaRulesExpanded by remember { mutableStateOf(false) }

    val isTablet = remember(nativeNotifyState.isTablet) {
        MilinkNotificationHelper.isPadBuild() || nativeNotifyState.isTablet
    }

    val legacyNotifySwitch = milinkStatus.connectivity.find { it.key == "share_notification" }
    val mergedRemoteLabels = remember(nativeNotifyState.remoteAppLabels, remoteAppCatalogs) {
        buildMap {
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
            item { SmallTitle(text = "方案选择") }

            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    val nativeActiveCount = nativeNotifyState.receiveSubscriptions.count { it.apps.isNotEmpty() }
                    val solutionItems = NotificationSolutionMode.entries.map { it.label }
                    val solutionIndex = NotificationSolutionMode.entries.indexOf(solutionMode).coerceAtLeast(0)
                    OverlayDropdownPreference(
                        title = "通知方案",
                        summary = solutionMode.description,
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
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StatusBadge(
                            text = if (isTablet) "形态:平板" else "形态:手机",
                            tone = BadgeTone.PRIMARY
                        )
                        if (solutionMode != NotificationSolutionMode.VOICEASSIST_ONLY) {
                            StatusBadge(
                                text = "接收订阅:$nativeActiveCount",
                                tone = if (nativeActiveCount > 0) BadgeTone.SUCCESS else BadgeTone.NEUTRAL
                            )
                            StatusBadge(
                                text = "向外发送:${nativeNotifyState.sendSubscriptions.size}",
                                tone = if (nativeNotifyState.sendSubscriptions.isNotEmpty()) BadgeTone.PRIMARY else BadgeTone.NEUTRAL
                            )
                        }
                        if (solutionMode != NotificationSolutionMode.NATIVE_ONLY) {
                            StatusBadge(
                                text = "小爱规则:${rules.size}",
                                tone = if (rules.isNotEmpty()) BadgeTone.PRIMARY else BadgeTone.NEUTRAL
                            )
                        }
                    }
                }
            }

            val showNativeSection = solutionMode != NotificationSolutionMode.VOICEASSIST_ONLY
            val showVoiceAssistSection = solutionMode != NotificationSolutionMode.NATIVE_ONLY
            val renderVoiceAssist: () -> Unit = {
                voiceAssistSection(
                    isTabletView = isTablet,
                    solutionMode = solutionMode,
                    vaStatus = vaStatus,
                    remoteDevices = remoteDevices,
                    rules = rules,
                    appLabelMap = appLabelMap,
                    deviceMap = deviceMap,
                    bypassLockScreen = bypassLockScreen,
                    syncFocusIsland = syncFocusIsland,
                    focusSystemUiEnhanced = focusSystemUiEnhanced,
                    showTabletVaRulesExpanded = showTabletVaRulesExpanded,
                    onToggleTabletVaRulesExpanded = { showTabletVaRulesExpanded = it },
                    onToggleBypassLockScreen = onToggleBypassLockScreen,
                    onToggleSyncFocusIsland = onToggleSyncFocusIsland,
                    onToggleFocusSystemUiEnhanced = onToggleFocusSystemUiEnhanced,
                    onGrantNls = onGrantNls,
                    onOpenNlsSettings = onOpenNlsSettings,
                    onRefresh = onRefresh,
                    onShowManualTargetDialog = { showManualTargetDialog = true },
                    onEditDevice = { editingDevice = it }
                )
            }
            val renderNative: () -> Unit = {
                nativeNotifySection(
                    isTablet = isTablet,
                    nativeNotifyState = nativeNotifyState,
                    legacyNotifySwitch = legacyNotifySwitch,
                    mergedNativeDevices = mergedNativeDevices,
                    nativeReceiveSubMap = nativeReceiveSubMap,
                    appLabelMap = appLabelMap,
                    unlockPadNativeNotify = unlockPadNativeNotify,
                    nativeBypassLockScreen = nativeBypassLockScreen,
                    nativeAllApps = nativeAllApps,
                    nativeBidirectional = nativeBidirectional,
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
                    onEditSendTarget = { editingSendTarget = it }
                )
            }

            if (!isTablet) {
                if (showVoiceAssistSection) renderVoiceAssist()
                if (showNativeSection) renderNative()
            } else {
                if (showNativeSection) renderNative()
                if (showVoiceAssistSection) renderVoiceAssist()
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

private fun LazyListScope.nativeNotifySection(
    isTablet: Boolean,
    nativeNotifyState: NativeNotifyState,
    legacyNotifySwitch: ConnectivitySwitchState?,
    mergedNativeDevices: List<NativeNotifyDeviceInfo>,
    nativeReceiveSubMap: Map<String, NativeSubscriptionEntry>,
    appLabelMap: Map<String, String>,
    unlockPadNativeNotify: Boolean,
    nativeBypassLockScreen: Boolean,
    nativeAllApps: Boolean,
    nativeBidirectional: Boolean,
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
    onEditSendTarget: (NativeSubscriptionEntry) -> Unit
) {
    item { SmallTitle(text = "小米原生通知 · 通用与解锁 (com.milink.service)") }

    item {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        ) {
            val nativeBridgeSummary = if (nativeNotifyState.alive) {
                buildString {
                    append("${nativeNotifyState.processName.ifBlank { "crossdeviceservice" }} · ")
                    append("形态:${if (isTablet) "平板" else "手机"} · ")
                    append("互联总开关:${if (nativeNotifyState.connectionServiceEnabled) "开" else "关"} · ")
                    append("隐私:${if (nativeNotifyState.privacyEnabled) "已授权" else "未开启"}")
                }
            } else {
                nativeNotifyState.error ?: "通道未连接（请在 LSPosed 勾选 com.milink.service 并重启）"
            }

            BasicComponent(
                title = if (nativeNotifyState.alive) "原生通道已挂载" else "原生通道未连接",
                summary = nativeBridgeSummary
            )

            // 平板形态专属：系统原生隐藏了跨设备通知能力与入口，手机端原生自带因此不展示也不生效
            if (isTablet) {
                SwitchPreference(
                    title = "解锁平板原生跨设备通知",
                    summary = if (unlockPadNativeNotify) {
                        "已开启：放开平板入口、发现能力与本地订阅兜底"
                    } else {
                        "已关闭：恢复系统默认限制（平板原生通道停用）"
                    },
                    checked = unlockPadNativeNotify,
                    onCheckedChange = onToggleUnlockPadNativeNotify
                )
            }

            SwitchPreference(
                title = if (isTablet) "允许平板与手机双向同步" else "允许发现并连接平板设备",
                summary = if (isTablet) {
                    if (nativeBidirectional) {
                        "已开启：允许平板反向推送通知给手机（及被手机发现）"
                    } else {
                        "已关闭：默认仅允许接收来自手机的通知"
                    }
                } else {
                    if (nativeBidirectional) {
                        "已开启：手机可发现并连接平板（原生仅支持手机↔手机）"
                    } else {
                        "已关闭：保持原生仅手机↔手机发现范围"
                    }
                },
                checked = nativeBidirectional,
                onCheckedChange = onToggleNativeBidirectional
            )

            // 手机↔手机 / 手机↔平板 原生均仅支持 6 款预置应用，双端均有缺失故共同开放
            SwitchPreference(
                title = "突破 6 应用白名单限制",
                summary = if (nativeAllApps) {
                    "已开启：收发任意第三方应用通知（手机↔手机/平板均需双方装模块）"
                } else {
                    "已关闭：仅限微信/QQ/飞书/钉钉/企微/短信"
                },
                checked = nativeAllApps,
                onCheckedChange = onToggleNativeAllApps
            )

            if (legacyNotifySwitch != null) {
                SwitchPreference(
                    title = "系统跨设备通知总开关",
                    summary = "控制跨设备通知整体能力 (share_notification: ${if (legacyNotifySwitch.checked) "开启" else "关闭"})",
                    checked = legacyNotifySwitch.checked,
                    onCheckedChange = onToggleLegacyShareNotification
                )
            }

            ArrowPreference(
                title = "打开系统原生通知设置页",
                summary = "前往设备互联「跨设备通知」系统管理页",
                onClick = onOpenNativeNotificationSettings
            )
        }
    }

    // ==================== 本机作为接收端 ====================
    item { SmallTitle(text = "作为接收端 · 订阅并接收远端通知") }

    item {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        ) {
            if (isTablet) {
                SwitchPreference(
                    title = "平板近场接收 (WLAN 直连)",
                    summary = if (nativeNotifyState.padReceiveEnabled) {
                        "已开启：接收局域网其他设备推送的通知（支持点击开小窗）"
                    } else {
                        "已关闭：暂停在本平板弹窗显示跨设备通知"
                    },
                    checked = nativeNotifyState.padReceiveEnabled,
                    onCheckedChange = onTogglePadReceiveState
                )
            } else {
                BasicComponent(
                    title = "手机接收能力状态",
                    summary = if (nativeBidirectional) {
                        "已开启跨形态连接：下方可扫描并订阅手机或平板的通知"
                    } else {
                        "手机原生支持接收其他手机通知；如需接收平板，请在上方开启「允许发现并连接平板设备」"
                    }
                )
            }

            if (mergedNativeDevices.isEmpty()) {
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "暂未扫描到附近的同账号设备。请确保两端登录同一小米账号、开启蓝牙与同一 WLAN，并在「设备互联」开启总开关。",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TextButton(
                            text = "扫描附近设备",
                            onClick = onStartNativeDiscovery,
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "手动输入 ID",
                            onClick = onShowManualNativeDialog,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            } else {
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                mergedNativeDevices.forEachIndexed { idx, dev ->
                    val sub = nativeReceiveSubMap[dev.deviceId]
                    val subCount = sub?.apps?.size ?: 0
                    val badges = buildList {
                        add(dev.deviceTypeName to BadgeTone.PRIMARY)
                        add(
                            if (dev.isOnline) "近场在线" to BadgeTone.SUCCESS
                            else "离线/缓存" to BadgeTone.NEUTRAL
                        )
                        add(
                            when {
                                subCount <= 0 -> "未订阅" to BadgeTone.WARNING
                                sub?.deviceSwitch == 0 -> "已暂停 $subCount 应用" to BadgeTone.NEUTRAL
                                else -> "已订阅 $subCount 应用" to BadgeTone.SUCCESS
                            }
                        )
                    }
                    val previewApps = sub?.apps?.take(4)
                        ?.joinToString("、") { pkg -> appLabelMap[pkg] ?: pkg }
                        .orEmpty()
                    val subtitle = if (subCount > 0) {
                        "已订阅: $previewApps${if (subCount > 4) " 等${subCount}个" else ""} · 点击管理"
                    } else {
                        "ID: ${dev.deviceId} · 点击配置并订阅该设备通知"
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
                    summary = "触发 Lyra 蓝牙/WLAN 发现并刷新列表",
                    onClick = onStartNativeDiscovery
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "手动指定设备 ID 订阅",
                    summary = "输入远端 deviceId 管理接收订阅",
                    onClick = onShowManualNativeDialog
                )
            }
        }
    }

    // ==================== 本机作为发送端 ====================
    item { SmallTitle(text = "作为发送端 · 向远端发送本机通知") }

    item {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        ) {
            SwitchPreference(
                title = "亮屏也同步发送（去除锁屏限制）",
                summary = if (nativeBypassLockScreen) {
                    "已开启：本机亮屏解锁使用时也会同步发送"
                } else {
                    "已关闭：仅本机息屏或锁屏时发送（原生策略）"
                },
                checked = nativeBypassLockScreen,
                onCheckedChange = onToggleNativeBypassLockScreen
            )

            if (isTablet && !nativeBidirectional) {
                BasicComponent(
                    title = "平板向外发送提示",
                    summary = "当前未开启「允许平板与手机双向同步」，如需向手机发送本平板通知请在上方开启"
                )
            }

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            if (nativeNotifyState.sendSubscriptions.isEmpty()) {
                BasicComponent(
                    title = "当前无远端设备订阅本机 (0)",
                    summary = "需在接收端设备的「跨设备通知」中扫描并订阅本机；如需突破 6 应用或亮屏限制，保留上方开关即可"
                )
            } else {
                nativeNotifyState.sendSubscriptions.forEachIndexed { idx, entry ->
                    val previewApps = entry.apps.take(4)
                        .joinToString("、") { pkg -> appLabelMap[pkg] ?: pkg }
                    DeviceListItemRow(
                        title = "→ ${entry.deviceName.ifBlank { entry.deviceId }} (${entry.deviceTypeName})",
                        badges = listOf(
                            (if (entry.deviceSwitch == 1) "发送开启" else "发送暂停") to
                                (if (entry.deviceSwitch == 1) BadgeTone.SUCCESS else BadgeTone.NEUTRAL),
                            "${entry.apps.size} 应用" to BadgeTone.PRIMARY
                        ),
                        subtitle = "已订阅本机: ${previewApps.ifBlank { "无" }}${if (entry.apps.size > 4) " 等" else ""} · 点击管理或暂停/移除",
                        onClick = { onEditSendTarget(entry) }
                    )
                    if (idx < nativeNotifyState.sendSubscriptions.lastIndex) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun FocusIslandPreferences(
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
    focusSystemUiEnhanced: Boolean,
    showTabletVaRulesExpanded: Boolean,
    onToggleTabletVaRulesExpanded: (Boolean) -> Unit,
    onToggleBypassLockScreen: (Boolean) -> Unit,
    onToggleSyncFocusIsland: (Boolean) -> Unit,
    onToggleFocusSystemUiEnhanced: (Boolean) -> Unit,
    onGrantNls: () -> Unit,
    onOpenNlsSettings: () -> Unit,
    onRefresh: () -> Unit,
    onShowManualTargetDialog: () -> Unit,
    onEditDevice: (RemoteDeviceInfo) -> Unit
) {
    val compactOnTablet = isTabletView &&
        solutionMode != NotificationSolutionMode.BOTH_ALL &&
        !showTabletVaRulesExpanded &&
        rules.isEmpty()

    if (compactOnTablet) {
        item { SmallTitle(text = "超级小爱 · 平板接收 (com.miui.voiceassist)") }
        item {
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
    onConfirm: (List<String>) -> Unit,
    remoteApps: List<InstalledAppInfo>? = null,
    remoteDeviceName: String? = null,
    remoteCatalog: RemoteAppCatalogSnapshot? = null,
    remoteLabels: Map<String, String> = emptyMap(),
    onRefreshRemote: (() -> Unit)? = null
) {
    var query by remember(show) { mutableStateOf("") }
    var showSystemApps by remember(show) { mutableStateOf(false) }
    var includeLocalApps by remember(show) { mutableStateOf(false) }
    var currentSelected by remember(show, initialSelected) { mutableStateOf(initialSelected.toSet()) }
    val pinnedInitial = remember(show, initialSelected) { initialSelected.toSet() }

    val isRemoteMode = remoteApps != null
    val hasRemoteApps = !remoteApps.isNullOrEmpty()

    val basePool = remember(apps, remoteApps, isRemoteMode, hasRemoteApps, includeLocalApps) {
        when {
            !isRemoteMode -> apps
            hasRemoteApps -> {
                val remoteList = remoteApps!!
                if (!includeLocalApps) {
                    remoteList
                } else {
                    val remotePkgSet = remoteList.asSequence().map { it.packageName }.toSet()
                    val localOnly = apps
                        .filter { it.packageName !in remotePkgSet }
                        .map { it.copy(label = "${it.label} [仅本机]") }
                    remoteList + localOnly
                }
            }
            else -> {
                val presets = PresetAppCatalog.buildFallbackCatalogApps()
                val presetSet = presets.asSequence().map { it.packageName }.toSet()
                val localNonPreset = apps
                    .filter { it.packageName !in presetSet }
                    .map { app ->
                        if (PresetAppCatalog.isPresetApp(app.packageName)) app
                        else app.copy(label = "${app.label} [本机参考]")
                    }
                presets + localNonPreset
            }
        }
    }

    val mergedApps = remember(basePool, pinnedInitial, isRemoteMode, hasRemoteApps, remoteLabels) {
        val poolSet = basePool.asSequence().map { it.packageName }.toSet()
        val missingFromPool = pinnedInitial
            .filter { it !in poolSet }
            .map { pkg ->
                val known = remoteLabels[pkg]
                    ?: PresetAppCatalog.defaultImPackages[pkg]
                    ?: PresetAppCatalog.defaultIslandPackages[pkg]
                    ?: if (pkg == PresetAppCatalog.SMS_PACKAGE) "短信" else pkg
                val missingTag = when {
                    !isRemoteMode -> "本机未安装"
                    hasRemoteApps -> "对端未检测到"
                    else -> "已订阅"
                }
                InstalledAppInfo(
                    packageName = pkg,
                    label = "$known [$missingTag]",
                    isSystem = false
                )
            }
        (missingFromPool + basePool).sortedWith(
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

    val summaryText = when {
        !isRemoteMode -> "已勾选 ${currentSelected.size} 个应用（已选置顶显示）"
        remoteCatalog?.loading == true && !hasRemoteApps ->
            "已勾选 ${currentSelected.size} 个 · 正在同步「${remoteDeviceName ?: "对端"}」应用列表..."
        hasRemoteApps ->
            "已勾选 ${currentSelected.size} 个 · 来自对端「${remoteDeviceName ?: "对端"}」(${remoteApps!!.size} 个)"
        else ->
            "已勾选 ${currentSelected.size} 个 · 未连上对端，展示常用预设与本机参考"
    }

    OverlayDialog(
        show = show,
        title = title,
        summary = summaryText,
        insideMargin = DpSize(0.dp, 24.dp),
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 500.dp),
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
            if (isRemoteMode && hasRemoteApps) {
                SwitchPreference(
                    title = "附带本机独有应用",
                    summary = "默认仅展示对端设备已安装应用，开启后额外列出本机应用供参考",
                    checked = includeLocalApps,
                    insideMargin = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
                    onCheckedChange = { includeLocalApps = it }
                )
            }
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
                        val available = (remoteApps?.takeIf { it.isNotEmpty() } ?: basePool)
                            .map { it.packageName }.toSet()
                        val imInstalled = PresetAppCatalog.defaultImPackages.keys.filter { it in available }
                        currentSelected = currentSelected + if (imInstalled.isNotEmpty()) imInstalled else PresetAppCatalog.defaultImPackages.keys
                    },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    text = "+常用焦点",
                    onClick = {
                        val available = (remoteApps?.takeIf { it.isNotEmpty() } ?: basePool)
                            .map { it.packageName }.toSet()
                        val islandInstalled = PresetAppCatalog.defaultIslandPackages.keys.filter { it in available }
                        currentSelected = currentSelected + if (islandInstalled.isNotEmpty()) islandInstalled else PresetAppCatalog.defaultIslandPackages.keys
                    },
                    modifier = Modifier.weight(1f)
                )
                if (isRemoteMode && onRefreshRemote != null) {
                    TextButton(
                        text = if (remoteCatalog?.loading == true) "同步中" else "刷新对端",
                        enabled = remoteCatalog?.loading != true,
                        onClick = onRefreshRemote,
                        modifier = Modifier.weight(1f)
                    )
                }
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
        summary = "输入目标设备的 Xiaomi 设备 ID 与显示名称",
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
                label = "设备备注名（如 小米手机 / Xiaomi Pad）",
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
    remoteCatalog: RemoteAppCatalogSnapshot?,
    remoteLabels: Map<String, String>,
    nativeAllAppsEnabled: Boolean,
    onDismiss: () -> Unit,
    onRefreshRemoteApps: (deviceId: String) -> Unit,
    onToggleReceiveSwitch: (deviceId: String, enabled: Boolean) -> Unit,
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

    val remoteApps = remoteCatalog?.apps.orEmpty()
    val hasRemoteApps = remoteApps.isNotEmpty()
    val appLabelMap = remember(installedApps, remoteLabels, remoteApps) {
        val localRemote = remoteLabels + remoteApps.associate { it.packageName to it.label }
        PresetAppCatalog.buildAppLabelMap(installedApps, localRemote)
    }
    val allUserApps = remember(installedApps, remoteApps) {
        val sourcePool = if (remoteApps.isNotEmpty()) remoteApps else installedApps
        val userPkgs = sourcePool.filter { !it.isSystem || it.packageName in nativePresetAppPackages }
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
                    .heightIn(max = 520.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val syncStatusText = when {
                        remoteCatalog?.loading == true && !hasRemoteApps ->
                            "正在同步「$devName」的应用列表..."
                        hasRemoteApps && !remoteCatalog!!.stale ->
                            "已同步「$devName」应用列表 (${remoteApps.size} 个)${if (remoteCatalog.loading) " · 更新中..." else ""}"
                        hasRemoteApps && remoteCatalog!!.stale ->
                            "当前使用「$devName」缓存 (${remoteApps.size} 个)${if (remoteCatalog.loading) " · 更新中..." else ""}"
                        else ->
                            "未连上「$devName」应用目录（对方离线或未激活 MiMirrorFix），可选常用预设/本机参考"
                    }
                    Text(
                        text = syncStatusText,
                        fontSize = 12.sp,
                        color = if (hasRemoteApps) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = if (remoteCatalog?.loading == true) "同步中" else "刷新对端",
                        enabled = remoteCatalog?.loading != true,
                        onClick = { onRefreshRemoteApps(devId) }
                    )
                }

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
                        text = if (hasRemoteApps) "对端全部 (${allUserApps.size})" else "全部第三方 (${allUserApps.size})",
                        onClick = {
                            selectedPackages = if (nativeAllAppsEnabled) allUserApps else nativePresetAppPackages
                        },
                        enabled = nativeAllAppsEnabled,
                        modifier = Modifier.weight(1f)
                    )
                }

                ArrowPreference(
                    title = if (hasRemoteApps) {
                        "从「$devName」应用中勾选 (${selectedPackages.size} 个)"
                    } else {
                        "选择要订阅的应用 (${selectedPackages.size} 个)"
                    },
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
                            label = "追加发送端独有包名（如 com.example.app）",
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
                        text = "提示：开启「突破 6 应用白名单限制」后，可订阅对端设备安装的任意第三方应用（需收发双端开启）。",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                }

                if (existingSub != null) {
                    SwitchPreference(
                        title = "接收该设备通知开关",
                        summary = if (existingSub.deviceSwitch == 1) {
                            "已开启：接收来自「$devName」的已订阅通知"
                        } else {
                            "已暂停：暂不弹出「$devName」发来的通知（保留应用列表）"
                        },
                        checked = existingSub.deviceSwitch == 1,
                        insideMargin = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
                        onCheckedChange = { enabled -> onToggleReceiveSwitch(devId, enabled) }
                    )
                }

                Text(
                    text = "说明：保存后将通过 Continuity 向「$devName」发起近场订阅。首次订阅时对端设备会弹出授权确认窗，允许后再点一次保存即可开始流转。",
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
        },
        remoteApps = if (nativeAllAppsEnabled) {
            remoteApps
        } else {
            remoteApps.filter { it.packageName in nativePresetAppPackages }
        },
        remoteDeviceName = devName,
        remoteCatalog = remoteCatalog,
        remoteLabels = remoteLabels,
        onRefreshRemote = if (devId != null) {
            { onRefreshRemoteApps(devId) }
        } else null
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

@Composable
private fun NativeSendTargetDialog(
    entry: NativeSubscriptionEntry?,
    appLabelMap: Map<String, String>,
    onDismiss: () -> Unit,
    onToggleSwitch: (deviceId: String, enabled: Boolean) -> Unit,
    onRemove: (deviceId: String) -> Unit
) {
    var showRemoveConfirm by remember(entry?.deviceId) { mutableStateOf(false) }
    val devId = entry?.deviceId
    val devName = entry?.deviceName?.ifBlank { entry.deviceId } ?: ""

    OverlayDialog(
        show = entry != null,
        title = if (entry != null) "发送到 → $devName" else "",
        summary = if (entry != null) {
            "${entry.deviceTypeName} · 已订阅本机 ${entry.apps.size} 个应用"
        } else {
            ""
        },
        insideMargin = DpSize(0.dp, 24.dp),
        onDismissRequest = onDismiss
    ) {
        if (entry != null && devId != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SwitchPreference(
                    title = "向该设备发送本机通知",
                    summary = if (entry.deviceSwitch == 1) {
                        "已开启：按规则向「$devName」同步本机通知"
                    } else {
                        "已暂停：暂不向「$devName」推送（保留对方订阅关系）"
                    },
                    checked = entry.deviceSwitch == 1,
                    insideMargin = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
                    onCheckedChange = { enabled -> onToggleSwitch(devId, enabled) }
                )

                Text(
                    text = "对方已订阅的本机应用 (${entry.apps.size})",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .overScrollVertical()
                ) {
                    items(entry.apps) { pkg ->
                        val label = appLabelMap[pkg]
                        BasicComponent(
                            title = label ?: pkg,
                            summary = if (label != null && label != pkg) pkg else "",
                            insideMargin = PaddingValues(horizontal = 24.dp, vertical = 8.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "移除接收端",
                        onClick = { showRemoveConfirm = true },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "关闭",
                        onClick = onDismiss,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    OverlayDialog(
        show = showRemoveConfirm,
        title = "确认移除接收端？",
        summary = "将从本机发送列表中移除「$devName」($devId)，对方如需继续接收需重新发起订阅",
        onDismissRequest = { showRemoveConfirm = false }
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(
                text = "取消",
                onClick = { showRemoveConfirm = false },
                modifier = Modifier.weight(1f)
            )
            TextButton(
                text = "确认移除",
                onClick = {
                    showRemoveConfirm = false
                    if (devId != null) onRemove(devId)
                },
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier.weight(1f)
            )
        }
    }
}
