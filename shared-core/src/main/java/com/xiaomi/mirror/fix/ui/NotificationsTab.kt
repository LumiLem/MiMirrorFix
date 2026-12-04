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
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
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
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.CheckboxPreference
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
    devices: List<RemoteDeviceInfo>,
    rules: List<ForwardRuleInfo>,
    installedApps: List<InstalledAppInfo>,
    busyMessage: String?,
    onRefresh: () -> Unit,
    onGrantNls: () -> Unit,
    onOpenNlsSettings: () -> Unit,
    onToggleLegacyShareNotification: (Boolean) -> Unit,
    onUpsertRule: (
        target: RemoteDeviceInfo,
        mode: RulePresetMode,
        selectedApps: List<String>,
        excludedApps: List<String>,
        onlyIsland: Boolean,
        includeSmsVerifyCode: Boolean,
        senderRegex: String,
        includeTextRegex: String,
        excludeTextRegex: String,
        customRuleText: String
    ) -> Unit,
    onDeleteRule: (ForwardRuleInfo) -> Unit
) {
    var editingDevice by remember { mutableStateOf<RemoteDeviceInfo?>(null) }
    var showManualTargetDialog by remember { mutableStateOf(false) }

    val legacyNotifySwitch = milinkStatus.connectivity.find { it.key == "share_notification" }
    val remoteDevices = remember(devices) { devices.filter { !it.isCurrentDevice } }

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

            item { SmallTitle(text = "超级小爱跨设备通知引擎") }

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

                    if (legacyNotifySwitch != null) {
                        SwitchPreference(
                            title = "传统跨设备通知开关 (Lyra)",
                            summary = "同步控制小米互联通信服务通知流转 (${if (legacyNotifySwitch.checked) "开启" else "关闭"})",
                            checked = legacyNotifySwitch.checked,
                            onCheckedChange = onToggleLegacyShareNotification
                        )
                    }
                }
            }

            item { SmallTitle(text = "可接收设备（点击配置或修改规则）") }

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
                                text = "手动指定设备",
                                onClick = { showManualTargetDialog = true },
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
                                onClick = { showManualTargetDialog = true },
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
                            val onlineText = buildString {
                                append(if (dev.isOnline) "在线" else "离线")
                                if (dev.continuityReachable) append(" · 互联可达")
                                if (dev.mitalkOnline) append(" · MiTalk在线")
                                append(if (dev.permissionGranted) " · 已授权" else " · 未授权")
                                if (activeRule != null) {
                                    append("\n已启用: ${activeRule.ruleText.ifBlank { "自定义规则" }}")
                                }
                            }
                            ArrowPreference(
                                title = dev.name.ifBlank { dev.deviceId },
                                summary = onlineText,
                                onClick = { editingDevice = dev }
                            )
                            if (idx < remoteDevices.lastIndex) {
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            }
                        }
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
                            summary = "点击上方平板设备，即可可视化选择预设模板、勾选应用与关键词过滤"
                        )
                    } else {
                        rules.forEachIndexed { idx, rule ->
                            val summary = buildString {
                                append("状态: ${rule.status}")
                                if (rule.ruleText.isNotBlank()) append(" · ${rule.ruleText}")
                                append("\n规则ID: ${rule.ruleId}（点击编辑或删除）")
                            }
                            val displaySourceName = if (
                                vaStatus.localDeviceId.isNotBlank() &&
                                rule.sourceId == vaStatus.localDeviceId &&
                                vaStatus.localDeviceName.isNotBlank()
                            ) {
                                vaStatus.localDeviceName
                            } else {
                                rule.sourceName.ifBlank { "本机" }
                            }
                            ArrowPreference(
                                title = "$displaySourceName → ${rule.targetName.ifBlank { rule.targetId }}",
                                summary = summary,
                                onClick = {
                                    editingDevice = RemoteDeviceInfo(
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
        onSave = { dev, mode, selectedApps, excludedApps, onlyIsland, includeSms, senderRegex, includeText, excludeText, ruleText ->
            onUpsertRule(
                dev,
                mode,
                selectedApps,
                excludedApps,
                onlyIsland,
                includeSms,
                senderRegex,
                includeText,
                excludeText,
                ruleText
            )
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
        mode: RulePresetMode,
        selectedApps: List<String>,
        excludedApps: List<String>,
        onlyIsland: Boolean,
        includeSmsVerifyCode: Boolean,
        senderRegex: String,
        includeTextRegex: String,
        excludeTextRegex: String,
        customRuleText: String
    ) -> Unit
) {
    val dev = device
    val ruleKey = existingRule?.let { "${it.ruleId}:${it.ruleText}:${it.andGroups.hashCode()}" } ?: "new"
    val parsed = remember(dev?.deviceId, ruleKey) {
        PresetAppCatalog.parseExistingRule(existingRule)
    }

    var mode by remember(dev?.deviceId, ruleKey) {
        mutableStateOf(parsed.mode)
    }
    var selectedApps by remember(dev?.deviceId, ruleKey) {
        mutableStateOf(parsed.selectedApps)
    }
    var excludedApps by remember(dev?.deviceId, ruleKey) {
        mutableStateOf(parsed.excludedApps)
    }
    var onlyIsland by remember(dev?.deviceId, ruleKey) { mutableStateOf(parsed.onlyIsland) }
    var includeSmsVerifyCode by remember(dev?.deviceId, ruleKey) {
        mutableStateOf(parsed.includeSmsVerifyCode)
    }
    var senderRegex by remember(dev?.deviceId, ruleKey) { mutableStateOf(parsed.senderRegex) }
    var includeTextRegex by remember(dev?.deviceId, ruleKey) { mutableStateOf(parsed.includeTextRegex) }
    var excludeTextRegex by remember(dev?.deviceId, ruleKey) { mutableStateOf(parsed.excludeTextRegex) }
    var showAppPicker by remember { mutableStateOf(false) }
    var pickingExcluded by remember { mutableStateOf(false) }
    val appLabelMap = remember(installedApps) {
        buildMap {
            putAll(PresetAppCatalog.defaultImPackages)
            putAll(PresetAppCatalog.defaultIslandPackages)
            put(PresetAppCatalog.SMS_PACKAGE, "短信")
            installedApps.forEach { put(it.packageName, it.label) }
        }
    }

    OverlayDialog(
        show = dev != null,
        title = if (dev != null) "配置通知转发 → ${dev.name}" else "",
        summary = if (existingRule != null && existingRule.ruleText.isNotBlank()) {
            "当前规则: ${existingRule.ruleText}"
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
                    .heightIn(max = 460.dp),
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
                        if (parsed.hasMixedCustomBranches) {
                            Text(
                                text = "提示：原规则同时包含普通应用与仅焦点应用分组，已自动合并为所选应用；保存后将按当前「仅焦点通知」开关统一生效。",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp)
                            )
                        }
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
                            val selectedSummary = selectedApps
                                .take(5)
                                .joinToString("、") { appLabelMap[it] ?: it }
                                .let { if (selectedApps.size > 5) "$it 等 ${selectedApps.size} 个应用" else it }
                                .ifBlank { "点击选择已安装应用" }
                            ArrowPreference(
                                title = "选择要转发的应用 (${selectedApps.size} 个已选)",
                                summary = selectedSummary,
                                insideMargin = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                                onClick = {
                                    pickingExcluded = false
                                    showAppPicker = true
                                }
                            )
                        }
                        item {
                            SwitchPreference(
                                title = "上述应用仅转发焦点通知 (超级岛)",
                                summary = "要求通知携带焦点标识 (isIsland=true)",
                                checked = onlyIsland,
                                insideMargin = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                                onCheckedChange = { onlyIsland = it }
                            )
                        }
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
                        val excludedSummary = if (excludedApps.isEmpty()) {
                            "点击选择不希望转发的应用"
                        } else {
                            excludedApps.take(5).joinToString("、") { appLabelMap[it] ?: it } +
                                if (excludedApps.size > 5) " 等 ${excludedApps.size} 个" else ""
                        }
                        ArrowPreference(
                            title = "全局排除应用 (${excludedApps.size} 个)",
                            summary = excludedSummary,
                            insideMargin = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                            onClick = {
                                pickingExcluded = true
                                showAppPicker = true
                            }
                        )
                    }

                    item {
                        TextField(
                            value = senderRegex,
                            onValueChange = { senderRegex = it },
                            label = "仅允许发送人正则（可选，如 张三|老板）",
                            useLabelAsPlaceholder = true,
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp)
                        )
                    }
                    item {
                        TextField(
                            value = includeTextRegex,
                            onValueChange = { includeTextRegex = it },
                            label = "必须包含关键词正则（可选，如 验证码|加急）",
                            useLabelAsPlaceholder = true,
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp)
                        )
                    }
                    item {
                        TextField(
                            value = excludeTextRegex,
                            onValueChange = { excludeTextRegex = it },
                            label = "屏蔽关键词正则（可选，如 广告|推广|营销）",
                            useLabelAsPlaceholder = true,
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp)
                        )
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
                            onClick = { onDelete(existingRule) },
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
                            val (_, autoDesc) = PresetAppCatalog.buildAndGroupsForPreset(
                                mode,
                                selectedApps,
                                excludedApps,
                                onlyIsland,
                                includeSmsVerifyCode,
                                senderRegex,
                                includeTextRegex,
                                excludeTextRegex
                            )
                            onSave(
                                dev,
                                mode,
                                selectedApps,
                                excludedApps,
                                onlyIsland,
                                includeSmsVerifyCode,
                                senderRegex,
                                includeTextRegex,
                                excludeTextRegex,
                                autoDesc
                            )
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    AppMultiPickerDialog(
        show = showAppPicker,
        title = if (pickingExcluded) "选择全局排除的应用" else "勾选允许转发通知的应用",
        apps = installedApps,
        initialSelected = if (pickingExcluded) excludedApps else selectedApps,
        onDismiss = { showAppPicker = false },
        onConfirm = { picked ->
            if (pickingExcluded) {
                excludedApps = picked
            } else {
                selectedApps = picked
            }
            showAppPicker = false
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
    var currentSelected by remember(show, initialSelected) { mutableStateOf(initialSelected.toSet()) }

    val filtered = remember(apps, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) apps else apps.filter {
            it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
    }

    OverlayDialog(
        show = show,
        title = title,
        summary = "已勾选 ${currentSelected.size} 个应用",
        insideMargin = DpSize(0.dp, 24.dp),
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 440.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .overScrollVertical()
            ) {
                items(filtered, key = { it.packageName }) { app ->
                    val checked = app.packageName in currentSelected
                    CheckboxPreference(
                        title = app.label,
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
