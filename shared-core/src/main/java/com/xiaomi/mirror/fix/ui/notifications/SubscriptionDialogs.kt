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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaomi.mirror.fix.ui.ForwardRuleInfo
import com.xiaomi.mirror.fix.ui.InstalledAppInfo
import com.xiaomi.mirror.fix.ui.NativeSubscriptionEntry
import com.xiaomi.mirror.fix.ui.PresetAppCatalog
import com.xiaomi.mirror.fix.ui.RemoteAppCatalogSnapshot
import com.xiaomi.mirror.fix.ui.RemoteDeviceInfo
import com.xiaomi.mirror.fix.ui.RulePresetMode
import com.xiaomi.mirror.fix.ui.layout.AdaptiveGlassDialog
import com.xiaomi.mirror.fix.ui.layout.AdaptiveSheetOrDialog
import com.xiaomi.mirror.fix.ui.nativePresetAppPackages
import top.yukonga.miuix.kmp.basic.BasicComponent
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
private fun ConfirmDestructiveDialog(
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

    AdaptiveSheetOrDialog(
        show = device != null,
        title = if (dev != null) "配置通知转发 → ${dev.name}" else "",
        summary = if (existingRule != null && existingRule.ruleText.isNotBlank()) {
            "当前生效: ${existingRule.ruleText}"
        } else {
            "直接写入超级小爱 NotificationSubscriptionStore，实时生效"
        },
        onDismissRequest = onDismiss,
        onDismissFinished = { if (device == null) lastDev = null }
    ) {
        if (dev != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp),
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
                        RegexRuleField(
                            value = senderRegex,
                            onValueChange = { senderRegex = it },
                            label = "仅允许发送人（正则或空格/逗号分隔，如 张三|老板）",
                            error = senderError
                        )
                    }
                    item {
                        RegexRuleField(
                            value = includeTextRegex,
                            onValueChange = { includeTextRegex = it },
                            label = "必须包含关键词（如 验证码|加急 或空格分隔）",
                            error = includeError
                        )
                    }
                    item {
                        RegexRuleField(
                            value = excludeTextRegex,
                            onValueChange = { excludeTextRegex = it },
                            label = "屏蔽关键词（如 广告|推广|营销）",
                            error = excludeError
                        )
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
            title = "确认删除转发规则？",
            summary = "将移除「${dev?.name ?: existingRule.targetName}」的转发规则 (${existingRule.ruleId})，删除后该设备将不再收到通知转发。",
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
                text = "正则语法错误: $error",
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onErrorContainer
            )
        }
    }
}

@Composable
internal fun AppMultiPickerDialog(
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

    AdaptiveSheetOrDialog(
        show = show,
        title = title,
        summary = summaryText,
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp),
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
                GlassDialogButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("取消", style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = { onConfirm(currentSelected.toList()) },
                    role = GlassDialogButtonRole.Primary,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("确定 (${currentSelected.size})", style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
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

@Composable
internal fun NativeSubscriptionEditorDialog(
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
    var lastTarget by remember { mutableStateOf(target) }
    if (target != null) lastTarget = target
    val devId = lastTarget?.first
    val devName = lastTarget?.second ?: ""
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

    AdaptiveSheetOrDialog(
        show = target != null,
        title = if (devId != null) "原生通知订阅 ← $devName" else "",
        summary = "当前已选 ${selectedPackages.size} 个应用（${if (nativeAllAppsEnabled) "已启用全应用扩展" else "仅限系统预置 6 款"}）",
        onDismissRequest = onDismiss,
        onDismissFinished = { if (target == null) lastTarget = null }
    ) {
        if (devId != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 540.dp),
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
                        GlassDialogButton(
                            onClick = { showDeleteConfirm = true },
                            role = GlassDialogButtonRole.Destructive,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("移除订阅", style = MiuixTheme.textStyles.button)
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
                            val toSave = if (nativeAllAppsEnabled) {
                                selectedPackages
                            } else {
                                selectedPackages.filter { it in nativePresetAppPackages }
                            }
                            onSave(devId, toSave)
                        },
                        enabled = selectedPackages.isNotEmpty(),
                        role = GlassDialogButtonRole.Primary,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("保存订阅 (${selectedPackages.size})", style = MiuixTheme.textStyles.button)
                    }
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

    ConfirmDestructiveDialog(
        show = showDeleteConfirm,
        title = "确认移除订阅？",
        summary = "将退订并从本地移除与「$devName」($devId) 的原生通知订阅关系",
        confirmText = "确认移除",
        onDismiss = { showDeleteConfirm = false },
        onConfirm = {
            showDeleteConfirm = false
            if (devId != null) onRemove(devId)
        }
    )
}

@Composable
internal fun NativeSendTargetDialog(
    entry: NativeSubscriptionEntry?,
    appLabelMap: Map<String, String>,
    onDismiss: () -> Unit,
    onToggleSwitch: (deviceId: String, enabled: Boolean) -> Unit,
    onRemove: (deviceId: String) -> Unit
) {
    var lastEntry by remember { mutableStateOf(entry) }
    if (entry != null) lastEntry = entry
    val activeEntry = lastEntry
    var showRemoveConfirm by remember(activeEntry?.deviceId) { mutableStateOf(false) }
    val devId = activeEntry?.deviceId
    val devName = activeEntry?.deviceName?.ifBlank { activeEntry.deviceId } ?: ""

    AdaptiveSheetOrDialog(
        show = entry != null,
        title = if (activeEntry != null) "发送到 → $devName" else "",
        summary = if (activeEntry != null) {
            "${activeEntry.deviceTypeName} · 已订阅本机 ${activeEntry.apps.size} 个应用"
        } else {
            ""
        },
        onDismissRequest = onDismiss,
        onDismissFinished = { if (entry == null) lastEntry = null }
    ) {
        if (activeEntry != null && devId != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SwitchPreference(
                    title = "向该设备发送本机通知",
                    summary = if (activeEntry.deviceSwitch == 1) {
                        "已开启：按规则向「$devName」同步本机通知"
                    } else {
                        "已暂停：暂不向「$devName」推送（保留对方订阅关系）"
                    },
                    checked = activeEntry.deviceSwitch == 1,
                    insideMargin = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
                    onCheckedChange = { enabled -> onToggleSwitch(devId, enabled) }
                )

                Text(
                    text = "对方已订阅的本机应用 (${activeEntry.apps.size})",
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
                    items(activeEntry.apps) { pkg ->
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
                    GlassDialogButton(
                        onClick = { showRemoveConfirm = true },
                        role = GlassDialogButtonRole.Destructive,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("移除接收端", style = MiuixTheme.textStyles.button)
                    }
                    GlassDialogButton(
                        onClick = onDismiss,
                        role = GlassDialogButtonRole.Primary,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("关闭", style = MiuixTheme.textStyles.button)
                    }
                }
            }
        }
    }

    ConfirmDestructiveDialog(
        show = showRemoveConfirm,
        title = "确认移除接收端？",
        summary = "将从本机发送列表中移除「$devName」($devId)，对方如需继续接收需重新发起订阅",
        confirmText = "确认移除",
        onDismiss = { showRemoveConfirm = false },
        onConfirm = {
            showRemoveConfirm = false
            if (devId != null) onRemove(devId)
        }
    )
}
