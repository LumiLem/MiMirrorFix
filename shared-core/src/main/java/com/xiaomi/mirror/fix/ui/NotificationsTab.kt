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
    bypassLockScreen: Boolean,
    onToggleBypassLockScreen: (Boolean) -> Unit,
    syncFocusIsland: Boolean,
    onToggleSyncFocusIsland: (Boolean) -> Unit,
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

    val legacyNotifySwitch = milinkStatus.connectivity.find { it.key == "share_notification" }
    val appLabelMap = remember(installedApps) { PresetAppCatalog.buildAppLabelMap(installedApps) }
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
                                onClick = { editingDevice = dev }
                            )
                            if (idx < remoteDevices.lastIndex) {
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            }
                        }
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        ArrowPreference(
                            title = "手动添加其他目标设备",
                            summary = "若目标设备暂未出现在发现列表，可手动输入设备 ID 配置",
                            onClick = { showManualTargetDialog = true }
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
                            summary = "点击上方平板设备，即可可视化选择预设模板、勾选应用与关键词过滤"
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
                                    editingDevice = matchedTarget ?: RemoteDeviceInfo(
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
