@file:Suppress("DEPRECATION")

package com.xiaomi.mirror.fix.ui

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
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
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun InterconnectTab(
    innerPadding: PaddingValues,
    scrollBehavior: ScrollBehavior,
    isRefreshing: Boolean,
    milinkStatus: MilinkStatusSnapshot,
    busyMessage: String?,
    milinkDeleteEnabled: Boolean,
    onToggleMilinkDelete: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onToggleConnectivity: (key: String, newValue: Boolean, forceSecure: Boolean) -> Unit,
    onToggleCast: (key: String, newValue: Boolean) -> Unit,
    onSetDesktopPosition: (position: String) -> Unit,
    onToggleFeatureDevice: (feature: String, deviceId: String, newEnabled: Boolean) -> Unit,
    onQueryFeatureDevice: (feature: String, deviceId: String, onResult: (String) -> Unit) -> Unit,
    onDeleteAllowedDevice: (feature: String, deviceId: String) -> Unit,
    onRunAdvancedHandler: (handler: String, payload: JSONObject, onResult: (title: String, body: String) -> Unit) -> Unit,
    onOpenMilinkSettings: () -> Unit
) {
    var forceSecureMode by remember { mutableStateOf(true) }
    var showRawDialogTitle by remember { mutableStateOf<String?>(null) }
    var showRawDialogText by remember { mutableStateOf("") }
    var showAdvancedDialog by remember { mutableStateOf(false) }
    var inspectingDevice by remember { mutableStateOf<Pair<String, MilinkDeviceEntry>?>(null) }

    val grouped = remember(milinkStatus.connectivity) {
        milinkStatus.connectivity.groupBy { it.category }
    }
    val positionItems = remember { listOf("左侧 (left)", "右侧 (right)") }
    val selectedPositionIdx = if (milinkStatus.desktopPosition == "right") 1 else 0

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

            item { SmallTitle(text = "设备互联进程状态 (com.milink.service)") }

            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    BasicComponent(
                        title = if (milinkStatus.alive) "设备互联 Bridge 已连接" else "设备互联 Bridge 未连接",
                        summary = if (milinkStatus.alive) {
                            "PID ${milinkStatus.pid} · Android API ${milinkStatus.sdkInt} · lyra通知状态标志=${milinkStatus.lyraUserSetCrossNotify}"
                        } else {
                            milinkStatus.error ?: "请确保在 LSPosed 勾选 com.milink.service 后重启设备互联"
                        }
                    )
                    SwitchPreference(
                        title = "系统受限项强写 Settings.Secure",
                        summary = "当机型隐藏或 Handler 拦截某开关时自动同步写入真实 Settings.Secure 键与广播",
                        checked = forceSecureMode,
                        onCheckedChange = { forceSecureMode = it }
                    )
                    SwitchPreference(
                        title = "长按已允许设备快捷删除",
                        summary = "在系统「设置 > 设备互联」设备列表中长按设备项，弹出确认框并移除设备",
                        checked = milinkDeleteEnabled,
                        onCheckedChange = onToggleMilinkDelete
                    )
                    ArrowPreference(
                        title = "打开系统「设置 > 设备互联」页面",
                        summary = "查看原生允许设备列表，支持长按列表项直接删除设备",
                        onClick = onOpenMilinkSettings
                    )
                }
            }

            grouped.forEach { (category, itemsList) ->
                item { SmallTitle(text = category) }
                item {
                    Card(
                        modifier = Modifier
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

            item { SmallTitle(text = "投屏与妙享桌面布局 AppFunctions") }

            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    milinkStatus.castSettings.forEach { cast ->
                        SwitchPreference(
                            title = cast.title,
                            summary = "${if (cast.active) "开启" else "关闭"} · ${cast.summary}",
                            checked = cast.active,
                            onCheckedChange = { newVal -> onToggleCast(cast.key, newVal) }
                        )
                    }
                    OverlayDropdownPreference(
                        title = "Pad 妙享桌面手机窗口默认位置",
                        summary = if (milinkStatus.desktopPositionSupported) {
                            "当前: ${milinkStatus.desktopPosition} (desktopPosition)"
                        } else {
                            "当前设备暂未下发位置配置（仅支持妙享桌面受控端 / 平板侧生效）"
                        },
                        items = positionItems,
                        selectedIndex = selectedPositionIdx,
                        onSelectedIndexChange = { idx ->
                            onSetDesktopPosition(if (idx == 1) "right" else "left")
                        }
                    )
                }
            }

            item { SmallTitle(text = "妙享桌面设备列表 (${milinkStatus.desktopDevices.size} 台)") }

            item {
                MilinkDeviceSectionCard(
                    feature = "share_launcher",
                    devices = milinkStatus.desktopDevices,
                    emptyText = "暂无已记录的妙享桌面设备（可在连接平板/电脑后下拉刷新）",
                    onSelectDevice = { dev -> inspectingDevice = "share_launcher" to dev }
                )
            }

            item { SmallTitle(text = "无感解锁设备列表 (${milinkStatus.unlockDevices.size} 台)") }

            item {
                MilinkDeviceSectionCard(
                    feature = "share_unlock",
                    devices = milinkStatus.unlockDevices,
                    emptyText = "暂无已记录的无感解锁关联设备",
                    onSelectDevice = { dev -> inspectingDevice = "share_unlock" to dev }
                )
            }

            item { SmallTitle(text = "原始接口数据与底层 AppFunction 调试") }

            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    ArrowPreference(
                        title = "查看 desktopDeviceSwitch 原始返回",
                        summary = milinkStatus.desktopDevicesRaw.lineSequence().firstOrNull().orEmpty()
                            .ifBlank { "点击查看接口原始文本" },
                        onClick = {
                            showRawDialogTitle = "desktopDeviceSwitch 原始返回"
                            showRawDialogText = milinkStatus.desktopDevicesRaw.ifBlank { "(空或暂未查询到设备)" }
                        }
                    )
                    ArrowPreference(
                        title = "查看 unlockSwitch 原始返回",
                        summary = milinkStatus.unlockDevicesRaw.lineSequence().firstOrNull().orEmpty()
                            .ifBlank { "点击查看接口原始文本" },
                        onClick = {
                            showRawDialogTitle = "unlockSwitch 原始返回"
                            showRawDialogText = milinkStatus.unlockDevicesRaw.ifBlank { "(空或暂未查询到设备)" }
                        }
                    )
                    ArrowPreference(
                        title = "高级 AppFunction Handler 调用器",
                        summary = "按模块预设快捷调用 deviceControl / tvControl / screenMedia / desktopDevice / unlock",
                        onClick = { showAdvancedDialog = true }
                    )
                }
            }
        }
    }

    OverlayDialog(
        show = showRawDialogTitle != null,
        title = showRawDialogTitle ?: "",
        summary = showRawDialogText,
        onDismissRequest = { showRawDialogTitle = null }
    ) {
        TextButton(
            text = "关闭",
            onClick = { showRawDialogTitle = null },
            colors = ButtonDefaults.textButtonColorsPrimary(),
            modifier = Modifier.fillMaxWidth()
        )
    }

    inspectingDevice?.let { (feature, dev) ->
        FeatureDeviceActionDialog(
            feature = feature,
            device = dev,
            onDismiss = { inspectingDevice = null },
            onToggle = { newEnabled ->
                onToggleFeatureDevice(feature, dev.deviceId, newEnabled)
                inspectingDevice = null
            },
            onQuery = { onResult ->
                onQueryFeatureDevice(feature, dev.deviceId, onResult)
            },
            onDelete = {
                onDeleteAllowedDevice(feature, dev.deviceId)
                inspectingDevice = null
            }
        )
    }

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

@Composable
private fun MilinkDeviceSectionCard(
    feature: String,
    devices: List<MilinkDeviceEntry>,
    emptyText: String,
    onSelectDevice: (MilinkDeviceEntry) -> Unit
) {
    Card(
        modifier = Modifier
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
                    if (timeDesc.isNotEmpty()) append(" · 最近使用: $timeDesc")
                    if (feature == "share_unlock" && dev.extra.isNotBlank()) {
                        append(" · ${dev.extra}")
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
    feature: String,
    device: MilinkDeviceEntry,
    onDismiss: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onQuery: ((String) -> Unit) -> Unit,
    onDelete: () -> Unit
) {
    val featureLabel = if (feature == "share_unlock") "无感解锁" else "妙享桌面"
    var liveQueryResult by remember(device.deviceId, feature) { mutableStateOf<String?>(null) }
    var confirmDelete by remember(device.deviceId, feature) { mutableStateOf(false) }

    val detailText = buildString {
        append("设备名称: ${device.deviceName}\n")
        append("设备类型: ${device.deviceTypeName} (deviceType=${device.deviceType})\n")
        append("设备 ID: ${device.deviceId}\n")
        append("当前状态: ${if (device.enabled) "已开启 (status=1)" else "已关闭 (status=${device.status})"}")
        if (feature == "share_launcher") {
            append(" · ${if (device.synergyActive) "协同中" else "待机"}")
        }
        val lastUsed = formatDeviceLastUsed(device.lastUsedTime)
        if (lastUsed.isNotEmpty()) {
            append("\n最近使用: $lastUsed")
        }
        if (!liveQueryResult.isNullOrBlank()) {
            append("\n\n实时查询结果:\n$liveQueryResult")
        }
        if (confirmDelete) {
            append("\n\n确认删除后，设备互联将从「$featureLabel」允许设备列表中移除该设备。")
        }
    }

    OverlayDialog(
        show = true,
        title = "$featureLabel · ${device.deviceName}",
        summary = detailText,
        insideMargin = DpSize(0.dp, 24.dp),
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!confirmDelete) {
                TextButton(
                    text = if (device.enabled) "关闭该设备的$featureLabel" else "开启该设备的$featureLabel",
                    onClick = { onToggle(!device.enabled) },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TextButton(
                        text = "实时查询状态",
                        onClick = { onQuery { result -> liveQueryResult = result } },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "删除设备",
                        onClick = { confirmDelete = true },
                        modifier = Modifier.weight(1f)
                    )
                }
                TextButton(
                    text = "关闭",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { confirmDelete = false },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "确认删除",
                        onClick = onDelete,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f)
                    )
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

    OverlayDialog(
        show = show,
        title = "AppFunction 底层调试调用",
        summary = "经由 com.milink.service 进程调用内部 Handler，执行后弹窗展示完整结果",
        insideMargin = DpSize(0.dp, 24.dp),
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 500.dp)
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
            Spacer(modifier = Modifier.height(4.dp))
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
                    text = "执行",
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
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

private fun formatSwitchStatusLine(sw: ConnectivitySwitchState): String = buildString {
    val stateLabel = when {
        sw.handlerSupported -> if (sw.checked) "开启" else "关闭"
        sw.nativeOnly -> when (sw.secureValue) {
            1 -> "开启"
            0 -> "关闭"
            else -> "未写入"
        }
        sw.secureValue >= 0 -> if (sw.checked) "开启" else "关闭"
        else -> "未写入(系统默认1)"
    }
    append("当前: $stateLabel")
    when {
        sw.handlerSupported -> append(" · AppFunction 可控")
        sw.nativeOnly -> append(" · Secure 直写")
        sw.secureValue >= 0 -> append(" · Secure 直控 (${sw.secureKey})")
        else -> {
            val reason = sw.rawMessage
                .lineSequence()
                .firstOrNull()
                ?.trim()
                ?.takeIf { it.isNotEmpty() && !it.startsWith("{") }
                ?: "Handler 判定受限"
            append(" · $reason")
        }
    }
    if (sw.secureValue >= 0 && sw.handlerSupported) {
        append(" · Secure=${sw.secureValue}")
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
