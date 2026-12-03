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
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
fun InterconnectTab(
    innerPadding: PaddingValues,
    scrollBehavior: ScrollBehavior,
    isRefreshing: Boolean,
    milinkStatus: MilinkStatusSnapshot,
    busyMessage: String?,
    onRefresh: () -> Unit,
    onToggleConnectivity: (key: String, newValue: Boolean, forceSecure: Boolean) -> Unit,
    onToggleCast: (key: String, newValue: Boolean) -> Unit,
    onSetDesktopPosition: (position: String) -> Unit,
    onRunAdvancedHandler: (handler: String, payload: JSONObject) -> Unit,
    onOpenMilinkSettings: () -> Unit
) {
    var forceSecureMode by remember { mutableStateOf(true) }
    var showRawDialogTitle by remember { mutableStateOf<String?>(null) }
    var showRawDialogText by remember { mutableStateOf("") }
    var showAdvancedDialog by remember { mutableStateOf(false) }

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
                        title = "系统隐藏项强写 Settings.Secure",
                        summary = "当机型隐藏某开关时自动回退直写 Settings.Secure 与发广播",
                        checked = forceSecureMode,
                        onCheckedChange = { forceSecureMode = it }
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
                            val statusTag = buildString {
                                append(if (sw.checked) "当前: 开启" else "当前: 关闭")
                                if (sw.secureValue >= 0) append(" · Secure=${sw.secureValue}")
                                if (!sw.supported) append(" · 原生UI未公开")
                            }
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
                        summary = "当前: ${milinkStatus.desktopPosition} (desktopPosition)",
                        items = positionItems,
                        selectedIndex = selectedPositionIdx,
                        onSelectedIndexChange = { idx ->
                            onSetDesktopPosition(if (idx == 1) "right" else "left")
                        }
                    )
                }
            }

            item { SmallTitle(text = "桌面设备 / 无感解锁与高级 Handler 调试") }

            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    ArrowPreference(
                        title = "查看桌面设备列表 (desktopDeviceSwitch)",
                        summary = milinkStatus.desktopDevicesRaw.ifBlank { "点击查看接口原始返回" },
                        onClick = {
                            showRawDialogTitle = "desktopDeviceSwitch 返回内容"
                            showRawDialogText = milinkStatus.desktopDevicesRaw.ifBlank { "(空或暂未查询到设备)" }
                        }
                    )
                    ArrowPreference(
                        title = "查看无感解锁设备状态 (unlockSwitch)",
                        summary = milinkStatus.unlockDevicesRaw.ifBlank { "点击查看接口原始返回" },
                        onClick = {
                            showRawDialogTitle = "unlockSwitch 返回内容"
                            showRawDialogText = milinkStatus.unlockDevicesRaw.ifBlank { "(空或暂未查询到设备)" }
                        }
                    )
                    ArrowPreference(
                        title = "高级 AppFunction Handler 调用器",
                        summary = "直接调用 deviceControl / screenMedia / tvControl / desktopDevice / unlock",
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

    AdvancedHandlerDialog(
        show = showAdvancedDialog,
        onDismiss = { showAdvancedDialog = false },
        onExecute = { handler, payload ->
            onRunAdvancedHandler(handler, payload)
            showAdvancedDialog = false
        }
    )
}

@Composable
private fun AdvancedHandlerDialog(
    show: Boolean,
    onDismiss: () -> Unit,
    onExecute: (String, JSONObject) -> Unit
) {
    val handlers = listOf("deviceControl", "tvControl", "screenMedia", "desktopDevice", "unlock")
    var selectedIdx by remember { mutableIntStateOf(0) }
    var opText by remember { mutableStateOf("get_status") }
    var deviceText by remember { mutableStateOf("") }
    var extraText by remember { mutableStateOf("") }

    OverlayDialog(
        show = show,
        title = "AppFunction 底层调试调用",
        summary = "直接经由 com.milink.service 进程调用内部 Handler",
        insideMargin = DpSize(0.dp, 24.dp),
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            handlers.forEachIndexed { idx, name ->
                CheckboxPreference(
                    title = name,
                    summary = when (name) {
                        "deviceControl" -> "action=get_status / ring / stop_ring / start_network_sharing"
                        "tvControl" -> "action=scan_devices / switch_channel / pause / volume_up 等"
                        "screenMedia" -> "action=scan_devices / screen_cast / app_relay / media_relay"
                        "desktopDevice" -> "action=list / get_status / set"
                        else -> "action=list / get_status / set"
                    },
                    checked = selectedIdx == idx,
                    insideMargin = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                    onCheckedChange = { if (it) selectedIdx = idx }
                )
            }
            TextField(
                value = opText,
                onValueChange = { opText = it },
                label = "action / op (如 list / get_status / scan_devices)",
                useLabelAsPlaceholder = true,
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
            )
            TextField(
                value = deviceText,
                onValueChange = { deviceText = it },
                label = "device 名称或 ID（可选）",
                useLabelAsPlaceholder = true,
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
            )
            TextField(
                value = extraText,
                onValueChange = { extraText = it },
                label = "附加参数（deviceType / value，可选）",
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
                                put("deviceType", extraText.trim())
                                put("value", extraText.trim())
                            }
                        }
                        onExecute(handlers[selectedIdx], payload)
                    },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
