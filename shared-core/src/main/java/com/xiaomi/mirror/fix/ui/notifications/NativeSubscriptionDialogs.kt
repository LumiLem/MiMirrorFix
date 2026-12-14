package com.xiaomi.mirror.fix.ui.notifications

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.xiaomi.mirror.fix.ui.InstalledAppInfo
import com.xiaomi.mirror.fix.ui.NativeSubscriptionEntry
import com.xiaomi.mirror.fix.ui.PresetAppCatalog
import com.xiaomi.mirror.fix.ui.RemoteAppCatalogSnapshot
import com.xiaomi.mirror.fix.ui.layout.AdaptiveSheetOrDialog
import com.xiaomi.mirror.fix.ui.nativePresetAppPackages
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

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
                        text = if (remoteCatalog?.loading == true) "同步中" else "刷新应用",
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
