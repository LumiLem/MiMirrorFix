package com.xiaomi.mirror.fix.ui.notifications

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import com.xiaomi.mirror.fix.ui.RecentIncomingAppInfo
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
                merged[cleanPkg] = peerApp.copy(label = "$baseLabel [对端设备]")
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

@OptIn(ExperimentalLayoutApi::class)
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
    onRefreshRemote: (() -> Unit)? = null,
    pinnedTopPackages: Set<String> = emptySet(),
    emptyActionText: String = "清空",
    allowManualPackageInput: Boolean = false
) {
    var query by remember(show) { mutableStateOf("") }
    var manualPkgInput by remember(show) { mutableStateOf("") }
    var showSystemApps by remember(show) { mutableStateOf(false) }
    var includeLocalApps by remember(show) { mutableStateOf(false) }
    var currentSelected by remember(show, initialSelected) { mutableStateOf(initialSelected.toSet()) }
    var manualAddedPkgs by remember(show) { mutableStateOf(emptySet<String>()) }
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

    val extraPinned = pinnedInitial + manualAddedPkgs
    val mergedApps = remember(basePool, extraPinned, pinnedTopPackages, isRemoteMode, hasRemoteApps, remoteLabels) {
        val poolSet = basePool.asSequence().map { it.packageName }.toSet()
        val missingFromPool = extraPinned
            .filter { it !in poolSet }
            .map { pkg ->
                val known = remoteLabels[pkg]
                    ?: PresetAppCatalog.defaultImPackages[pkg]
                    ?: PresetAppCatalog.defaultIslandPackages[pkg]
                    ?: if (pkg == PresetAppCatalog.SMS_PACKAGE) "短信" else pkg
                val missingTag = when {
                    allowManualPackageInput -> "已添加"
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
            compareByDescending<InstalledAppInfo> { it.packageName in extraPinned }
                .thenByDescending { it.packageName in pinnedTopPackages }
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
        !isRemoteMode -> "已选择 ${currentSelected.size} 个应用"
        remoteCatalog?.loading == true && !hasRemoteApps ->
            "已选择 ${currentSelected.size} 个应用\n正在获取「${remoteDeviceName ?: "对方设备"}」的应用列表..."
        hasRemoteApps ->
            "已选择 ${currentSelected.size} 个应用\n来源: 「${remoteDeviceName ?: "对方设备"}」(${remoteApps!!.size} 个)"
        else ->
            "已选择 ${currentSelected.size} 个应用\n暂未获取到对方应用列表，提供常用预设供选"
    }

    AdaptiveSheetOrDialog(
        show = show,
        title = title,
        summary = summaryText,
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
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
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 460.dp)
                    .overScrollVertical(),
                overscrollEffect = null
            ) {
                if (allowManualPackageInput) {
                    item(key = "picker_manual_input") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextField(
                                value = manualPkgInput,
                                onValueChange = { manualPkgInput = it },
                                label = "未列表应用可输入包名，如 com.example.app",
                                useLabelAsPlaceholder = true,
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                text = "添加",
                                enabled = manualPkgInput.trim().isNotEmpty(),
                                onClick = {
                                    val pkg = manualPkgInput.trim()
                                    if (pkg.isNotEmpty()) {
                                        currentSelected = currentSelected + pkg
                                        manualAddedPkgs = manualAddedPkgs + pkg
                                        manualPkgInput = ""
                                    }
                                }
                            )
                        }
                    }
                }
                item(key = "picker_sys_toggle") {
                    SwitchPreference(
                        title = "显示系统应用",
                        summary = "包含日历、时钟、邮件、笔记等系统可启动应用",
                        checked = showSystemApps,
                        insideMargin = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
                        onCheckedChange = { showSystemApps = it }
                    )
                }
                if (isRemoteMode && hasRemoteApps) {
                    item(key = "picker_local_toggle") {
                        SwitchPreference(
                            title = "附带本机独有应用",
                            summary = "默认仅展示对端设备已安装应用，开启后额外列出本机应用供参考",
                            checked = includeLocalApps,
                            insideMargin = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
                            onCheckedChange = { includeLocalApps = it }
                        )
                    }
                }
                item(key = "picker_quick_actions") {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextButton(
                            text = emptyActionText,
                            onClick = { currentSelected = emptySet() },
                            insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                        )
                        TextButton(
                            text = "+常用IM",
                            onClick = {
                                val available = (remoteApps?.takeIf { it.isNotEmpty() } ?: basePool)
                                    .map { it.packageName }.toSet()
                                val imInstalled = PresetAppCatalog.defaultImPackages.keys.filter { it in available }
                                currentSelected = currentSelected + if (imInstalled.isNotEmpty()) imInstalled else PresetAppCatalog.defaultImPackages.keys
                            },
                            insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                        )
                        TextButton(
                            text = "+常用焦点",
                            onClick = {
                                val available = (remoteApps?.takeIf { it.isNotEmpty() } ?: basePool)
                                    .map { it.packageName }.toSet()
                                val islandInstalled = PresetAppCatalog.defaultIslandPackages.keys.filter { it in available }
                                currentSelected = currentSelected + if (islandInstalled.isNotEmpty()) islandInstalled else PresetAppCatalog.defaultIslandPackages.keys
                            },
                            insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                        )
                        if (isRemoteMode && onRefreshRemote != null) {
                            TextButton(
                                text = if (remoteCatalog?.loading == true) "同步中" else "刷新对端",
                                enabled = remoteCatalog?.loading != true,
                                onClick = onRefreshRemote,
                                insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
                items(filtered, key = { it.packageName }) { app ->
                    val checked = app.packageName in currentSelected
                    val sysTag = if (app.isSystem) " [系统]" else ""
                    CheckboxPreference(
                        title = "${app.label}$sysTag",
                        summary = app.packageName,
                        checked = checked,
                        modifier = Modifier.animateItem(),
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
        title = if (devId != null) "订阅通知 ← $devName" else "",
        summary = "已选 ${selectedPackages.size} 个应用 · ${if (nativeAllAppsEnabled) "支持全部应用" else "仅限默认 6 款"}",
        onDismissRequest = onDismiss,
        onDismissFinished = { if (target == null) lastTarget = null }
    ) {
        if (devId != null) {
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val syncStatusText = when {
                        remoteCatalog?.loading == true && !hasRemoteApps ->
                            "正在获取「$devName」的应用列表..."
                        hasRemoteApps && !remoteCatalog!!.stale ->
                            "已同步「$devName」应用 (${remoteApps.size} 个)${if (remoteCatalog.loading) " · 刷新中..." else ""}"
                        hasRemoteApps && remoteCatalog!!.stale ->
                            "使用缓存的「$devName」应用 (${remoteApps.size} 个)${if (remoteCatalog.loading) " · 刷新中..." else ""}"
                        else ->
                            "未连上「$devName」应用目录，暂显示常用预设"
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
                    text = "快速选择",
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
                        text = "默认 6 款",
                        onClick = { selectedPackages = nativePresetAppPackages },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = if (hasRemoteApps) "全部应用 (${allUserApps.size})" else "全部第三方 (${allUserApps.size})",
                        onClick = {
                            selectedPackages = if (nativeAllAppsEnabled) allUserApps else nativePresetAppPackages
                        },
                        enabled = nativeAllAppsEnabled,
                        modifier = Modifier.weight(1f)
                    )
                }

                ArrowPreference(
                    title = if (hasRemoteApps) {
                        "从「$devName」选择应用 (${selectedPackages.size} 个)"
                    } else {
                        "选择要订阅的应用 (${selectedPackages.size} 个)"
                    },
                    summary = selectedPackages.take(6)
                        .joinToString("、") { appLabelMap[it] ?: it }
                        .ifBlank { "点击选择要接收通知的应用" },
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
                            label = "手动添加应用包名（如 com.example.app）",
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
                        text = "提示：在上一页开启「支持全部第三方应用」后，即可选择对方设备上的更多应用（需双端开启）。",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                }

                if (existingSub != null) {
                    SwitchPreference(
                        title = "接收该设备通知",
                        summary = if (existingSub.deviceSwitch == 1) {
                            "正在接收来自「$devName」的通知"
                        } else {
                            "已暂停接收（保留已选应用列表）"
                        },
                        checked = existingSub.deviceSwitch == 1,
                        insideMargin = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
                        onCheckedChange = { enabled -> onToggleReceiveSwitch(devId, enabled) }
                    )
                }

                Text(
                    text = "说明：保存后会向「$devName」请求同步通知。首次连接时对方设备会弹窗提示授权，点击「允许」后再次点击保存即可开始同步。",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
                }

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
        summary = "将取消与「$devName」($devId) 的通知同步关系",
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
                modifier = Modifier.fillMaxWidth(),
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
                        .heightIn(max = 360.dp)
                        .overScrollVertical(),
                    overscrollEffect = null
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
        summary = "将不再向「$devName」($devId) 发送本机通知，如需恢复可在对方设备重新订阅",
        confirmText = "确认移除",
        onDismiss = { showRemoveConfirm = false },
        onConfirm = {
            showRemoveConfirm = false
            if (devId != null) onRemove(devId)
        }
    )
}
