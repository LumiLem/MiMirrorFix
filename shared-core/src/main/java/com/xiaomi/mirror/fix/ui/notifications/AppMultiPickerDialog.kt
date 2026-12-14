package com.xiaomi.mirror.fix.ui.notifications

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.unit.dp
import com.xiaomi.mirror.fix.ui.InstalledAppInfo
import com.xiaomi.mirror.fix.ui.PresetAppCatalog
import com.xiaomi.mirror.fix.ui.RemoteAppCatalogSnapshot
import com.xiaomi.mirror.fix.ui.layout.AdaptiveSheetOrDialog
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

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
                    hasRemoteApps -> "对方未安装"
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
                            summary = "默认仅显示对方已安装应用，开启后可附带本机应用",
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
                                text = if (remoteCatalog?.loading == true) "同步中" else "刷新应用",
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
