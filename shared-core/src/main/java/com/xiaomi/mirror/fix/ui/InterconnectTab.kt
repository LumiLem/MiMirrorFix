package com.xiaomi.mirror.fix.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaomi.mirror.fix.bridge.BridgeProtocol
import com.xiaomi.mirror.fix.bridge.MilinkNotificationHelper
import com.xiaomi.mirror.fix.ui.components.BadgeTone
import com.xiaomi.mirror.fix.ui.components.DeviceListItemRow
import com.xiaomi.mirror.fix.ui.layout.AdaptiveDropdownPreference
import com.xiaomi.mirror.fix.ui.layout.AdaptiveGlassDialog
import com.xiaomi.mirror.fix.ui.layout.AdaptiveSheetOrDialog
import com.xiaomi.mirror.fix.ui.layout.AdaptiveTabScaffold
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun InterconnectTab(
    outerPadding: PaddingValues,
    milinkStatus: MilinkStatusSnapshot,
    milinkDeleteEnabled: Boolean,
    scopeManagementSupported: Boolean,
    grantedScopes: Set<String>,
    onToggleMilinkDelete: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onRequestScope: (List<String>) -> Unit,
    onToggleConnectivity: (key: String, newValue: Boolean, forceSecure: Boolean) -> Unit,
    onToggleCast: (key: String, newValue: Boolean) -> Unit,
    onSetDesktopPosition: (position: String) -> Unit,
    onToggleFeatureDevice: (feature: String, deviceId: String, newEnabled: Boolean) -> Unit,
    onQueryFeatureDevice: (feature: String, deviceId: String, onResult: (String) -> Unit) -> Unit,
    onDeleteAllowedDevice: (feature: String, deviceId: String) -> Unit,
    onRunAdvancedHandler: (handler: String, payload: JSONObject, onResult: (title: String, body: String) -> Unit) -> Unit,
    onOpenMilinkSettings: () -> Unit,
    onOpenMilinkAppDetails: () -> Unit = {}
) {
    var forceSecureMode by remember { mutableStateOf(true) }
    var showDiagnostics by remember { mutableStateOf(false) }
    var showRawDialogTitle by remember { mutableStateOf<String?>(null) }
    var showRawDialogText by remember { mutableStateOf("") }
    var showAdvancedDialog by remember { mutableStateOf(false) }
    var inspectingDevice by remember { mutableStateOf<Pair<String, MilinkDeviceEntry>?>(null) }

    val isTablet = remember { MilinkNotificationHelper.isPadBuild() }
    val grouped = remember(milinkStatus.connectivity, isTablet) {
        milinkStatus.connectivity
            .filter { sw ->
                !(isTablet && sw.key == "connect_car" && !sw.supported && !sw.checked)
            }
            .groupBy { it.category }
    }
    val positionItems = remember { listOf("左侧", "右侧") }
    val selectedPositionIdx = if (milinkStatus.desktopPosition == "right") 1 else 0

    val renderLeftCore: LazyListScope.() -> Unit = {
        item(key = "milink_status_title") { SmallTitle(text = "设备互联状态") }

        item(key = "milink_status_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                val milinkMissing = scopeManagementSupported && BridgeProtocol.MILINK_PACKAGE !in grantedScopes
                BasicComponent(
                    title = when {
                        milinkStatus.alive && milinkStatus.needsRestart -> "设备互联需要重启"
                        milinkStatus.alive -> "设备互联已连接"
                        milinkMissing -> "设备互联未启用"
                        else -> "设备互联未连接"
                    },
                    summary = when {
                        milinkStatus.alive && milinkStatus.needsRestart ->
                            "模块刚更新，点击前往强行停止「设备互联」后生效"
                        milinkStatus.alive ->
                            "运行正常 · 点击可刷新当前状态与开关"
                        milinkMissing ->
                            "未在 LSPosed 勾选设备互联，点击一键申请作用域"
                        scopeManagementSupported ->
                            "作用域已勾选，请强行停止重启「设备互联」或点击重试"
                        else ->
                            milinkStatus.error ?: "请在 LSPosed 勾选设备互联 (${BridgeProtocol.MILINK_PACKAGE}) 后重启该应用"
                    },
                    onClick = {
                        when {
                            milinkStatus.alive && milinkStatus.needsRestart -> onOpenMilinkAppDetails()
                            milinkMissing -> onRequestScope(listOf(BridgeProtocol.MILINK_PACKAGE))
                            else -> onRefresh()
                        }
                    }
                )
                SwitchPreference(
                    title = "长按列表快捷删除设备",
                    summary = "在系统「设置 > 设备互联」中长按已允许的设备即可移除",
                    checked = milinkDeleteEnabled,
                    onCheckedChange = onToggleMilinkDelete
                )
                ArrowPreference(
                    title = "打开系统「设备互联」",
                    summary = "查看系统允许的设备列表与详细连接选项",
                    onClick = onOpenMilinkSettings
                )
            }
        }

        grouped.forEach { (category, itemsList) ->
            item(key = "conn_title_$category") { SmallTitle(text = category, modifier = Modifier.animateItem()) }
            item(key = "conn_card_$category") {
                Card(
                    modifier = Modifier
                        .animateItem()
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    itemsList.forEach { sw ->
                        val statusTag = formatSwitchStatusLine(sw)
                        SwitchPreference(
                            title = sw.title,
                            summary = "$statusTag\n${sw.summary}",
                            checked = sw.checked,
                            onCheckedChange = { newVal ->
                                onToggleConnectivity(sw.key, newVal, forceSecureMode)
                            }
                        )
                    }
                }
            }
        }
    }

    val renderRightCastAndDevices: LazyListScope.() -> Unit = {
        item(key = "cast_title") { SmallTitle(text = "投屏与妙享桌面", modifier = Modifier.animateItem()) }

        item(key = "cast_card") {
            Card(
                modifier = Modifier
                    .animateItem()
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                milinkStatus.castSettings.forEach { cast ->
                    if (cast.key == "screen_projection" && !cast.active) {
                        BasicComponent(
                            title = cast.title,
                            summary = "当前未在投屏 · 投屏中可在此快捷结束"
                        )
                    } else {
                        SwitchPreference(
                            title = cast.title,
                            summary = if (cast.key == "screen_projection") {
                                "正在投屏 · 关闭可结束当前电视投屏"
                            } else {
                                "${if (cast.active) "已开启" else "已关闭"} · ${cast.summary}"
                            },
                            checked = cast.active,
                            onCheckedChange = { newVal -> onToggleCast(cast.key, newVal) }
                        )
                    }
                }
                if (isTablet || milinkStatus.desktopPositionSupported) {
                    AdaptiveDropdownPreference(
                        title = "平板妙享桌面窗口位置",
                        summary = if (milinkStatus.desktopPositionSupported) {
                            "默认显示在${if (milinkStatus.desktopPosition == "right") "右侧" else "左侧"}"
                        } else {
                            "未检测到位置配置（通常在平板端使用妙享桌面时生效）"
                        },
                        items = positionItems,
                        selectedIndex = selectedPositionIdx,
                        onSelectedIndexChange = { idx ->
                            onSetDesktopPosition(if (idx == 1) "right" else "left")
                        }
                    )
                }
            }
        }

        item(key = "desktop_devices_title") {
            DeviceListSectionHeader(
                title = "妙享桌面设备 (${milinkStatus.desktopDevices.size} 台)",
                modifier = Modifier.animateItem(),
                onRefresh = onRefresh
            )
        }

        item(key = "desktop_devices_card") {
            MilinkDeviceSectionCard(
                feature = "share_launcher",
                devices = milinkStatus.desktopDevices,
                emptyText = "暂无设备记录（连接平板或电脑后点击刷新）",
                modifier = Modifier.animateItem(),
                onSelectDevice = { dev -> inspectingDevice = "share_launcher" to dev }
            )
        }

        item(key = "unlock_devices_title") {
            DeviceListSectionHeader(
                title = "无感解锁设备 (${milinkStatus.unlockDevices.size} 台)",
                modifier = Modifier.animateItem(),
                onRefresh = onRefresh
            )
        }

        item(key = "unlock_devices_card") {
            MilinkDeviceSectionCard(
                feature = "share_unlock",
                devices = milinkStatus.unlockDevices,
                emptyText = "暂无无感解锁设备记录",
                modifier = Modifier.animateItem(),
                onSelectDevice = { dev -> inspectingDevice = "share_unlock" to dev }
            )
        }

        if (milinkStatus.otherFeatureDevices.isNotEmpty()) {
            item(key = "other_feature_devices_title") {
                DeviceListSectionHeader(
                    title = "其他互联授权设备 (${milinkStatus.otherFeatureDevices.size} 条)",
                    modifier = Modifier.animateItem(),
                    onRefresh = onRefresh
                )
            }

            item(key = "other_feature_devices_card") {
                Card(
                    modifier = Modifier
                        .animateItem()
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    milinkStatus.otherFeatureDevices.forEachIndexed { index, item ->
                        val dev = item.device
                        val badges = listOf(
                            item.featureLabel to BadgeTone.PRIMARY,
                            dev.deviceTypeName to BadgeTone.NEUTRAL,
                            if (dev.enabled) "已开启" to BadgeTone.SUCCESS else "已关闭" to BadgeTone.WARNING
                        )
                        val timeDesc = formatDeviceLastUsed(dev.lastUsedTime)
                        val subtitle = buildString {
                            append("ID: ${dev.deviceId}")
                            if (timeDesc.isNotEmpty()) append("\n最近使用: $timeDesc")
                        }
                        DeviceListItemRow(
                            title = dev.deviceName.ifBlank { dev.deviceId },
                            badges = badges,
                            subtitle = subtitle,
                            onClick = { inspectingDevice = item.feature to dev }
                        )
                        if (index < milinkStatus.otherFeatureDevices.lastIndex) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        }
                    }
                }
            }
        }

        item(key = "debug_title") { SmallTitle(text = "高级与调试", modifier = Modifier.animateItem()) }

        item(key = "debug_card") {
            Card(
                modifier = Modifier
                    .animateItem()
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                SwitchPreference(
                    title = "展开高级选项与诊断",
                    summary = if (milinkStatus.alive) {
                        "包含受限开关强写、进程信息 (PID ${milinkStatus.pid}) 与指令调试"
                    } else {
                        "包含受限开关强写、原始数据与指令调试"
                    },
                    checked = showDiagnostics,
                    onCheckedChange = { showDiagnostics = it }
                )
                if (showDiagnostics) {
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = "受限开关强制生效",
                        summary = "当机型限制隐藏部分开关时，同步写入系统底层设置使其生效",
                        checked = forceSecureMode,
                        onCheckedChange = { forceSecureMode = it }
                    )
                    ArrowPreference(
                        title = "查看妙享桌面设备原始数据",
                        summary = milinkStatus.desktopDevicesRaw.lineSequence().firstOrNull().orEmpty()
                            .ifBlank { "查看接口返回的完整内容" },
                        onClick = {
                            showRawDialogTitle = "妙享桌面设备原始数据"
                            showRawDialogText = milinkStatus.desktopDevicesRaw.ifBlank { "(暂无数据)" }
                        }
                    )
                    ArrowPreference(
                        title = "查看无感解锁设备原始数据",
                        summary = milinkStatus.unlockDevicesRaw.lineSequence().firstOrNull().orEmpty()
                            .ifBlank { "查看接口返回的完整内容" },
                        onClick = {
                            showRawDialogTitle = "无感解锁设备原始数据"
                            showRawDialogText = milinkStatus.unlockDevicesRaw.ifBlank { "(暂无数据)" }
                        }
                    )
                    ArrowPreference(
                        title = "手动调用互联指令",
                        summary = "直接向设备互联内部组件发送测试指令",
                        onClick = { showAdvancedDialog = true }
                    )
                }
            }
        }
    }

    AdaptiveTabScaffold(
        title = "设备互联",
        outerPadding = outerPadding,
        content = {
            renderLeftCore()
            renderRightCastAndDevices()
        },
        dialogs = {
            var lastRawTitle by remember { mutableStateOf("") }
            if (showRawDialogTitle != null) {
                lastRawTitle = showRawDialogTitle!!
            }
            AdaptiveGlassDialog(
                show = showRawDialogTitle != null,
                title = lastRawTitle,
                onDismissRequest = { showRawDialogTitle = null }
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .heightIn(max = 360.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = showRawDialogText,
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                    GlassDialogButton(
                        onClick = { showRawDialogTitle = null },
                        role = GlassDialogButtonRole.Primary,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("关闭", style = MiuixTheme.textStyles.button) }
                }
            }

            FeatureDeviceActionDialog(
                inspecting = inspectingDevice,
                onDismiss = { inspectingDevice = null },
                onToggle = { feature, devId, newEnabled ->
                    onToggleFeatureDevice(feature, devId, newEnabled)
                    inspectingDevice = null
                },
                onQuery = { feature, devId, onResult ->
                    onQueryFeatureDevice(feature, devId, onResult)
                },
                onDelete = { feature, devId ->
                    onDeleteAllowedDevice(feature, devId)
                    inspectingDevice = null
                }
            )

            AdvancedHandlerDialog(
                show = showAdvancedDialog,
                knownDevices = milinkStatus.desktopDevices,
                onDismiss = { showAdvancedDialog = false },
                onExecute = { handler, payload ->
                    showAdvancedDialog = false
                    onRunAdvancedHandler(handler, payload) { title, body ->
                        showRawDialogTitle = title
                        showRawDialogText = body
                    }
                }
            )
        }
    )
}

@Composable
private fun MilinkDeviceSectionCard(
    feature: String,
    devices: List<MilinkDeviceEntry>,
    emptyText: String,
    modifier: Modifier = Modifier,
    onSelectDevice: (MilinkDeviceEntry) -> Unit
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
    ) {
        if (devices.isEmpty()) {
            BasicComponent(
                title = "暂无设备",
                summary = emptyText
            )
        } else {
            devices.forEachIndexed { index, dev ->
                val badges = buildList {
                    add(dev.deviceTypeName to BadgeTone.PRIMARY)
                    if (dev.synergyActive) {
                        add("协同中" to BadgeTone.SUCCESS)
                    }
                    add(if (dev.enabled) "已开启" to BadgeTone.SUCCESS else "已关闭" to BadgeTone.WARNING)
                }
                val timeDesc = formatDeviceLastUsed(dev.lastUsedTime)
                val subtitle = buildString {
                    append("ID: ${dev.deviceId}")
                    if (timeDesc.isNotEmpty()) append("\n最近使用: $timeDesc")
                    if (feature == "share_unlock" && dev.extra.isNotBlank()) {
                        append("\n${dev.extra}")
                    }
                }
                DeviceListItemRow(
                    title = dev.deviceName.ifBlank { dev.deviceId },
                    badges = badges,
                    subtitle = subtitle,
                    onClick = { onSelectDevice(dev) }
                )
                if (index < devices.lastIndex) {
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                }
            }
        }
    }
}

@Composable
private fun FeatureDeviceActionDialog(
    inspecting: Pair<String, MilinkDeviceEntry>?,
    onDismiss: () -> Unit,
    onToggle: (feature: String, deviceId: String, Boolean) -> Unit,
    onQuery: (feature: String, deviceId: String, (String) -> Unit) -> Unit,
    onDelete: (feature: String, deviceId: String) -> Unit
) {
    var lastInspect by remember { mutableStateOf(inspecting) }
    if (inspecting != null) lastInspect = inspecting
    val active = lastInspect

    val feature = active?.first ?: "share_launcher"
    val device = active?.second
    val featureLabel = milinkFeatureLabel(feature)
    val supportsLiveQuery = feature == "share_launcher" || feature == "share_unlock"
    var liveQueryResult by remember(device?.deviceId, feature) { mutableStateOf<String?>(null) }
    var confirmDelete by remember(device?.deviceId, feature) { mutableStateOf(false) }

    val detailText = if (device != null) {
        buildString {
            append("名称: ${device.deviceName}\n")
            append("类型: ${device.deviceTypeName}\n")
            append("设备 ID: ${device.deviceId}\n")
            append("状态: ${if (device.enabled) "已开启" else "已关闭"}")
            if (feature == "share_launcher") {
                append(" · ${if (device.synergyActive) "协同中" else "待机"}")
            }
            val lastUsed = formatDeviceLastUsed(device.lastUsedTime)
            if (lastUsed.isNotEmpty()) {
                append("\n最近使用: $lastUsed")
            }
            if (!liveQueryResult.isNullOrBlank()) {
                append("\n\n实时状态:\n$liveQueryResult")
            }
            if (confirmDelete) {
                append("\n\n确认删除后，将从「$featureLabel」允许列表中移除该设备。")
            }
        }
    } else ""

    AdaptiveGlassDialog(
        show = inspecting != null,
        title = if (device != null) "$featureLabel · ${device.deviceName}" else "",
        onDismissRequest = onDismiss,
        onDismissFinished = { if (inspecting == null) lastInspect = null }
    ) {
        if (device != null) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = detailText,
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
                if (!confirmDelete) {
                    GlassDialogButton(
                        onClick = { onToggle(feature, device.deviceId, !device.enabled) },
                        role = GlassDialogButtonRole.Primary,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (device.enabled) "关闭该设备的$featureLabel" else "开启该设备的$featureLabel",
                            style = MiuixTheme.textStyles.button
                        )
                    }
                    if (supportsLiveQuery) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            GlassDialogButton(
                                onClick = { onQuery(feature, device.deviceId) { result -> liveQueryResult = result } },
                                modifier = Modifier.weight(1f)
                            ) { Text("实时查询", style = MiuixTheme.textStyles.button) }
                            GlassDialogButton(
                                onClick = { confirmDelete = true },
                                role = GlassDialogButtonRole.Destructive,
                                modifier = Modifier.weight(1f)
                            ) { Text("删除设备", style = MiuixTheme.textStyles.button) }
                        }
                    } else {
                        GlassDialogButton(
                            onClick = { confirmDelete = true },
                            role = GlassDialogButtonRole.Destructive,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("删除设备", style = MiuixTheme.textStyles.button) }
                    }
                    GlassDialogButton(
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("关闭", style = MiuixTheme.textStyles.button) }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        GlassDialogButton(
                            onClick = { confirmDelete = false },
                            modifier = Modifier.weight(1f)
                        ) { Text("取消", style = MiuixTheme.textStyles.button) }
                        GlassDialogButton(
                            onClick = { onDelete(feature, device.deviceId) },
                            role = GlassDialogButtonRole.Destructive,
                            modifier = Modifier.weight(1f)
                        ) { Text("确认删除", style = MiuixTheme.textStyles.button) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdvancedHandlerDialog(
    show: Boolean,
    knownDevices: List<MilinkDeviceEntry>,
    onDismiss: () -> Unit,
    onExecute: (String, JSONObject) -> Unit
) {
    val handlers = remember {
        listOf("deviceControl", "tvControl", "screenMedia", "desktopDevice", "unlock")
    }
    val presetsByHandler = remember {
        mapOf(
            "deviceControl" to listOf("get_status", "ring", "stop_ring", "start_network_sharing"),
            "tvControl" to listOf("scan_devices", "pause", "volume_up", "switch_channel"),
            "screenMedia" to listOf("scan_devices", "screen_cast", "app_relay", "media_relay"),
            "desktopDevice" to listOf("list", "query", "set"),
            "unlock" to listOf("list", "query", "set")
        )
    }

    var selectedIdx by remember { mutableIntStateOf(0) }
    val selectedHandler = handlers[selectedIdx]
    val presets = presetsByHandler[selectedHandler] ?: listOf("get_status")

    var opText by remember { mutableStateOf("get_status") }
    var deviceText by remember { mutableStateOf("") }
    var extraText by remember { mutableStateOf("") }

    AdaptiveSheetOrDialog(
        show = show,
        title = "互联指令调试",
        summary = "直接向设备互联内部组件发送指令",
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
            handlers.forEachIndexed { idx, name ->
                CheckboxPreference(
                    title = name,
                    summary = when (name) {
                        "deviceControl" -> "耳机/手表/手机控制与状态 (get_status / ring / stop_ring)"
                        "tvControl" -> "电视控制与扫描 (scan_devices / pause / volume_up)"
                        "screenMedia" -> "投屏与接力 (scan_devices / screen_cast / app_relay)"
                        "desktopDevice" -> "妙享桌面设备列表与开关 (list / query / set)"
                        else -> "无感解锁设备列表与开关 (list / query / set)"
                    },
                    checked = selectedIdx == idx,
                    insideMargin = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
                    onCheckedChange = { checked ->
                        if (checked && selectedIdx != idx) {
                            selectedIdx = idx
                            opText = (presetsByHandler[name] ?: listOf("list")).first()
                        }
                    }
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "常用 action 快捷预设:",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                presets.chunked(2).forEach { rowPresets ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowPresets.forEach { preset ->
                            TextButton(
                                text = preset,
                                onClick = { opText = preset },
                                colors = if (opText == preset) {
                                    ButtonDefaults.textButtonColorsPrimary()
                                } else {
                                    ButtonDefaults.textButtonColors()
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (rowPresets.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            TextField(
                value = opText,
                onValueChange = { opText = it },
                label = "action / op",
                useLabelAsPlaceholder = true,
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
            )
            TextField(
                value = deviceText,
                onValueChange = { deviceText = it },
                label = "device 名称或设备 ID（可选）",
                useLabelAsPlaceholder = true,
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
            )
            if (knownDevices.isNotEmpty() && (selectedHandler == "desktopDevice" || selectedHandler == "unlock")) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    knownDevices.take(2).forEach { dev ->
                        TextButton(
                            text = "填 ${dev.deviceName}",
                            onClick = { deviceText = dev.deviceId },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
            TextField(
                value = extraText,
                onValueChange = { extraText = it },
                label = if (selectedHandler == "desktopDevice" || selectedHandler == "unlock") {
                    "value（set 时填 true / false）"
                } else {
                    "deviceType（如 phone / pad / tv，可选）"
                },
                useLabelAsPlaceholder = true,
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
            )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlassDialogButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) { Text("取消", style = MiuixTheme.textStyles.button) }
                GlassDialogButton(
                    onClick = {
                        val payload = JSONObject().apply {
                            put("op", opText.trim())
                            if (deviceText.isNotBlank()) put("device", deviceText.trim())
                            if (extraText.isNotBlank()) {
                                if (selectedHandler == "desktopDevice" || selectedHandler == "unlock") {
                                    put("value", extraText.trim())
                                } else {
                                    put("deviceType", extraText.trim())
                                }
                            }
                        }
                        onExecute(selectedHandler, payload)
                    },
                    role = GlassDialogButtonRole.Primary,
                    modifier = Modifier.weight(1f)
                ) { Text("执行", style = MiuixTheme.textStyles.button) }
            }
        }
    }
}

@Composable
private fun DeviceListSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    onRefresh: () -> Unit
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(end = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        SmallTitle(text = title)
        TextButton(
            text = "刷新",
            onClick = onRefresh,
            insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

private fun formatSwitchStatusLine(sw: ConnectivitySwitchState): String = buildString {
    val stateLabel = when {
        sw.handlerSupported -> if (sw.checked) "已开启" else "已关闭"
        sw.nativeOnly -> when (sw.secureValue) {
            1 -> "已开启"
            0 -> "已关闭"
            else -> "未开启"
        }
        sw.secureValue >= 0 -> if (sw.checked) "已开启" else "已关闭"
        else -> "系统默认"
    }
    append(stateLabel)
    if (!sw.handlerSupported && sw.nativeOnly) {
        append(" · 仅写入系统底层设置")
    }
}

private fun formatDeviceLastUsed(timestampMs: Long): String {
    if (timestampMs <= 0L) return ""
    return try {
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(timestampMs))
    } catch (_: Throwable) {
        ""
    }
}
