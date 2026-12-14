package com.xiaomi.mirror.fix.ui.notifications

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaomi.mirror.fix.ui.ForwardRuleInfo
import com.xiaomi.mirror.fix.ui.InstalledAppInfo
import com.xiaomi.mirror.fix.ui.PresetAppCatalog
import com.xiaomi.mirror.fix.ui.RecentIncomingAppInfo
import com.xiaomi.mirror.fix.ui.RemoteDeviceInfo
import com.xiaomi.mirror.fix.ui.RulePresetMode
import com.xiaomi.mirror.fix.ui.layout.AdaptiveGlassDialog
import com.xiaomi.mirror.fix.ui.layout.AdaptiveSheetOrDialog
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

private enum class AppPickTarget {
    NORMAL_APPS,
    ISLAND_APPS,
    EXCLUDED_APPS
}

@Composable
internal fun ConfirmDestructiveDialog(
    show: Boolean,
    title: String,
    summary: String,
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AdaptiveGlassDialog(
        show = show,
        title = title,
        summary = summary,
        onDismissRequest = onDismiss
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassDialogButton(
                onClick = onDismiss,
                modifier = Modifier.weight(1f)
            ) {
                Text("取消", style = MiuixTheme.textStyles.button)
            }
            GlassDialogButton(
                onClick = onConfirm,
                role = GlassDialogButtonRole.Destructive,
                modifier = Modifier.weight(1f)
            ) {
                Text(confirmText, style = MiuixTheme.textStyles.button)
            }
        }
    }
}

@Composable
internal fun RuleEditorDialog(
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
    var lastDev by remember { mutableStateOf(device) }
    if (device != null) lastDev = device
    val dev = lastDev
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
    var paused by remember(dev?.deviceId, ruleKey) { mutableStateOf(parsed.paused) }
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
        customRuleText = customRuleText,
        paused = paused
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

    AdaptiveSheetOrDialog(
        show = device != null,
        title = if (dev != null) "通知转发 → ${dev.name}" else "",
        summary = if (existingRule != null && existingRule.ruleText.isNotBlank()) {
            "当前规则: ${existingRule.ruleText}"
        } else {
            "设置后立即写入超级小爱并生效"
        },
        onDismissRequest = onDismiss,
        onDismissFinished = { if (device == null) lastDev = null }
    ) {
        if (dev != null) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 460.dp)
                        .overScrollVertical(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    overscrollEffect = null
                ) {
                    if (existingRule != null) {
                        item {
                            SwitchPreference(
                                title = "启用此转发规则",
                                summary = if (!paused) {
                                    "生效中：按下方条件向「${dev.name}」转发通知"
                                } else {
                                    "已暂停：保留下方规则条件，暂不向「${dev.name}」推送"
                                },
                                checked = !paused,
                                insideMargin = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                                onCheckedChange = { enabled -> paused = !enabled }
                            )
                        }
                    }
                    item {
                        Text(
                            text = "同步范围",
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
                                title = "仅同步焦点通知 (${selectedIslandApps.size} 个)",
                                summary = islandSummary,
                                insideMargin = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                                onClick = { pickerTarget = AppPickTarget.ISLAND_APPS }
                            )
                        }
                    }

                    if (mode == RulePresetMode.CUSTOM_APPS || mode == RulePresetMode.ISLAND_ONLY) {
                        item {
                            SwitchPreference(
                                title = "同步短信验证码",
                                summary = "自动识别并转发短信中的验证码",
                                checked = includeSmsVerifyCode,
                                insideMargin = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                                onCheckedChange = { includeSmsVerifyCode = it }
                            )
                        }
                    }

                    item {
                        val excludedSummary = PresetAppCatalog
                            .formatAppListShort(excludedApps, appLabelMap, limit = 5)
                            .ifBlank { "选择不转发通知的应用" }
                        ArrowPreference(
                            title = "排除指定应用 (${excludedApps.size} 个)",
                            summary = excludedSummary,
                            insideMargin = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                            onClick = { pickerTarget = AppPickTarget.EXCLUDED_APPS }
                        )
                    }

                    item {
                        RegexRuleField(
                            value = senderRegex,
                            onValueChange = { senderRegex = it },
                            label = "仅允许发送人（可选，多个可用空格或 | 分隔）",
                            error = senderError
                        )
                    }
                    item {
                        RegexRuleField(
                            value = includeTextRegex,
                            onValueChange = { includeTextRegex = it },
                            label = "必须包含关键词（可选，如 验证码|加急）",
                            error = includeError
                        )
                    }
                    item {
                        RegexRuleField(
                            value = excludeTextRegex,
                            onValueChange = { excludeTextRegex = it },
                            label = "屏蔽关键词（可选，如 广告|推广|营销）",
                            error = excludeError
                        )
                    }
                    if (hasSpacedKeywords) {
                        item {
                            TextButton(
                                text = "一键将空格或逗号转为标准分隔符 (|)",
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
                                label = "规则备注（可选，留空自动生成）",
                                useLabelAsPlaceholder = true,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = validationError ?: "规则摘要: ${customRuleText.trim().ifBlank { autoPreviewDesc }}",
                                fontSize = 12.sp,
                                color = if (validationError != null) {
                                    MiuixTheme.colorScheme.error
                                } else {
                                    MiuixTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                                }
                            )
                            Text(
                                text = "系统说明：超级小爱默认拦截原生来电及系统互联组件通知，不参与跨端转发。",
                                fontSize = 11.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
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
                        GlassDialogButton(
                            onClick = { showDeleteConfirm = true },
                            role = GlassDialogButtonRole.Destructive,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("删除规则", style = MiuixTheme.textStyles.button)
                        }
                    } else {
                        GlassDialogButton(
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("取消", style = MiuixTheme.textStyles.button)
                        }
                    }
                    GlassDialogButton(
                        onClick = {
                            if (validationError == null) {
                                onSave(dev, draft)
                            }
                        },
                        enabled = validationError == null,
                        role = GlassDialogButtonRole.Primary,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("保存并生效", style = MiuixTheme.textStyles.button)
                    }
                }
            }
        }
    }

    if (existingRule != null) {
        ConfirmDestructiveDialog(
            show = showDeleteConfirm,
            title = "删除转发规则？",
            summary = "确定删除「${dev?.name ?: existingRule.targetName}」的转发规则？删除后将同时收回该设备的转发授权，不再向其推送通知。",
            confirmText = "确认删除",
            onDismiss = { showDeleteConfirm = false },
            onConfirm = {
                showDeleteConfirm = false
                onDelete(existingRule)
            }
        )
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
private fun RegexRuleField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    error: String?
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        TextField(
            value = value,
            onValueChange = onValueChange,
            label = label,
            useLabelAsPlaceholder = true,
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (error != null) {
            Text(
                text = "格式有误: $error",
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.error
            )
        }
    }
}

@Composable
internal fun IncomingBlockedAppsDialog(
    show: Boolean,
    blockedPackages: List<String>,
    recentIncomingApps: List<RecentIncomingAppInfo>,
    installedApps: List<InstalledAppInfo>,
    peerRemoteApps: List<InstalledAppInfo> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (List<String>) -> Unit
) {
    val combinedApps = remember(recentIncomingApps, peerRemoteApps, installedApps) {
        val remoteLabelMap = peerRemoteApps.associate { it.packageName to it.label }
        val labelMap = PresetAppCatalog.buildAppLabelMap(installedApps, remoteLabelMap)
        val merged = linkedMapOf<String, InstalledAppInfo>()
        recentIncomingApps.forEach { recent ->
            val cleanPkg = recent.packageName.trim()
            if (cleanPkg.isNotEmpty()) {
                val baseLabel = recent.appName.ifBlank { labelMap[cleanPkg] ?: cleanPkg }
                merged[cleanPkg] = InstalledAppInfo(
                    packageName = cleanPkg,
                    label = "$baseLabel [近期收到]",
                    isSystem = false
                )
            }
        }
        peerRemoteApps.forEach { peerApp ->
            val cleanPkg = peerApp.packageName.trim()
            if (cleanPkg.isNotEmpty() && !merged.containsKey(cleanPkg)) {
                val baseLabel = peerApp.label.ifBlank { cleanPkg }
                merged[cleanPkg] = peerApp.copy(label = "$baseLabel [对方已装]")
            }
        }
        PresetAppCatalog.buildFallbackCatalogApps().forEach { preset ->
            merged.putIfAbsent(preset.packageName, preset)
        }
        installedApps.forEach { app ->
            merged.putIfAbsent(app.packageName, app)
        }
        merged.values.toList()
    }
    val recentPkgs = remember(recentIncomingApps) {
        recentIncomingApps.map { it.packageName }.toSet()
    }
    AppMultiPickerDialog(
        show = show,
        title = "本机拒收的小爱通知应用",
        apps = combinedApps,
        initialSelected = blockedPackages,
        pinnedTopPackages = recentPkgs,
        emptyActionText = "清空屏蔽",
        allowManualPackageInput = true,
        onDismiss = onDismiss,
        onConfirm = onSave
    )
}

@Composable
internal fun ManualDeviceDialog(
    show: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit
) {
    var deviceId by remember(show) { mutableStateOf("") }
    var deviceName by remember(show) { mutableStateOf("") }

    AdaptiveGlassDialog(
        show = show,
        title = "手动添加设备",
        summary = "输入目标设备 ID 与备注名称",
        onDismissRequest = onDismiss
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TextField(
                value = deviceId,
                onValueChange = { deviceId = it },
                label = "设备 ID（必填）",
                useLabelAsPlaceholder = true,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            TextField(
                value = deviceName,
                onValueChange = { deviceName = it },
                label = "备注名（如 小米手机 / Xiaomi Pad）",
                useLabelAsPlaceholder = true,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("取消", style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = {
                        if (deviceId.isNotBlank()) {
                            onConfirm(deviceId.trim(), deviceName.trim())
                        }
                    },
                    enabled = deviceId.isNotBlank(),
                    role = GlassDialogButtonRole.Primary,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("下一步", style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}
