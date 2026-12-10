package com.xiaomi.mirror.fix.ui.notifications

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaomi.mirror.fix.bridge.NotifyHistoryStore
import com.xiaomi.mirror.fix.ui.NotifyHistoryEntry
import com.xiaomi.mirror.fix.ui.NotifyHistorySnapshot
import com.xiaomi.mirror.fix.ui.components.AppSymbols
import com.xiaomi.mirror.fix.ui.components.BadgeTone
import com.xiaomi.mirror.fix.ui.components.StatusBadge
import com.xiaomi.mirror.fix.ui.layout.AdaptiveGlassDialog
import com.xiaomi.mirror.fix.ui.layout.AdaptiveSubpageScaffold
import com.xiaomi.mirror.fix.ui.layout.AdaptiveTopBarIconButton
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SnackbarDuration
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class HistoryChannelFilter(val label: String, val key: String?) {
    ALL("全部通道", null),
    VA("超级小爱", NotifyHistoryStore.CHANNEL_VA),
    MILINK("原生通知", NotifyHistoryStore.CHANNEL_MILINK)
}

private enum class HistoryDirectionFilter(val label: String) {
    ALL("全部方向"),
    OUTGOING("发出"),
    INCOMING("收到")
}

private enum class HistoryStatusFilter(val label: String, val status: String?) {
    ALL("全部状态", null),
    FAILED("失败", NotifyHistoryStore.STATUS_FAILED),
    BLOCKED("拦截", NotifyHistoryStore.STATUS_BLOCKED),
    SKIPPED("跳过", NotifyHistoryStore.STATUS_SKIPPED),
    SENT("已发出", NotifyHistoryStore.STATUS_SENT),
    RECEIVED("已收到", NotifyHistoryStore.STATUS_RECEIVED)
}

private enum class HistoryTransportFilter(val label: String, val key: String?) {
    ALL("全部途径", null),
    NEARBY("近场", NotifyHistoryStore.TRANSPORT_NEARBY),
    CLOUD("云端", NotifyHistoryStore.TRANSPORT_CLOUD),
    REDIRECT("云端转近场", NotifyHistoryStore.TRANSPORT_REDIRECT_LOCAL)
}

private data class HistoryDeviceOption(
    val key: String,
    val label: String,
    val count: Int
)

private const val SILENT_REFRESH_INTERVAL_MS = 20_000L

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotificationHistoryScreen(
    snapshot: NotifyHistorySnapshot,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onClear: (channel: String?) -> Unit,
    onUpdateConfig: (enabled: Boolean?, hideContent: Boolean?) -> Unit,
    onSilentRefresh: () -> Unit = {},
    blockedIncomingPackages: Set<String> = emptySet(),
    onToggleBlockIncomingPackage: ((String, Boolean) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val localSnackbar = remember { SnackbarHostState() }

    var channelFilter by remember { mutableStateOf(HistoryChannelFilter.ALL) }
    var directionFilter by remember { mutableStateOf(HistoryDirectionFilter.ALL) }
    var statusFilter by remember { mutableStateOf(HistoryStatusFilter.ALL) }
    var transportFilter by remember { mutableStateOf(HistoryTransportFilter.ALL) }
    var deviceFilter by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var settingsExpanded by remember { mutableStateOf(false) }
    var inspectedEntry by remember { mutableStateOf<NotifyHistoryEntry?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var pendingSavePayload by remember { mutableStateOf<String?>(null) }

    val saveDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        val payload = pendingSavePayload
        pendingSavePayload = null
        if (uri != null && payload != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { os ->
                            os.write(payload.toByteArray(Charsets.UTF_8))
                            os.flush()
                        } ?: error("无法打开输出流")
                    }.isSuccess
                }
                localSnackbar.newestSnackbarData()?.dismiss()
                localSnackbar.showSnackbar(
                    message = if (ok) "已保存历史记录到所选文件" else "保存失败：无法写入所选位置",
                    withDismissAction = true,
                    duration = SnackbarDuration.Custom(3000L)
                )
            }
        }
    }

    // 页面可见期间低频静默刷新，测试通知或对端消息到达后无需手动点刷新。
    LaunchedEffect(Unit) {
        while (true) {
            delay(SILENT_REFRESH_INTERVAL_MS)
            onSilentRefresh()
        }
    }

    val availableDevices = remember(snapshot.entries) {
        val counts = LinkedHashMap<String, Pair<String, Int>>()
        snapshot.entries.forEach { item ->
            val key = item.peerId.ifBlank { item.peerName }
            if (key.isBlank()) return@forEach
            val label = item.peerName.ifBlank { item.peerId }
            val prev = counts[key]
            counts[key] = if (prev == null) label to 1 else prev.first to (prev.second + 1)
        }
        counts.map { (key, value) -> HistoryDeviceOption(key, value.first, value.second) }
    }

    val hasTransportData = remember(snapshot.entries) {
        snapshot.entries.any { it.transport.isNotBlank() }
    }

    val filteredEntries = remember(
        snapshot.entries, channelFilter, directionFilter, statusFilter, transportFilter, deviceFilter, searchQuery
    ) {
        val q = searchQuery.trim().lowercase()
        snapshot.entries.filter { item ->
            val matchChannel = channelFilter.key == null || item.channel == channelFilter.key
            val matchDirection = when (directionFilter) {
                HistoryDirectionFilter.ALL -> true
                HistoryDirectionFilter.OUTGOING -> item.direction == NotifyHistoryStore.DIR_OUTGOING
                HistoryDirectionFilter.INCOMING -> item.direction == NotifyHistoryStore.DIR_INCOMING
            }
            val matchStatus = statusFilter.status == null || item.status == statusFilter.status
            val matchTransport = transportFilter.key == null || item.transport == transportFilter.key
            val matchDevice = deviceFilter == null ||
                item.peerId.ifBlank { item.peerName } == deviceFilter
            val matchQuery = q.isEmpty() ||
                item.appName.lowercase().contains(q) ||
                item.packageName.lowercase().contains(q) ||
                item.peerName.lowercase().contains(q) ||
                item.peerId.lowercase().contains(q) ||
                item.title.lowercase().contains(q) ||
                item.content.lowercase().contains(q) ||
                item.reason.lowercase().contains(q) ||
                item.extra.lowercase().contains(q) ||
                channelLabelOf(item).contains(q)
            matchChannel && matchDirection && matchStatus && matchTransport && matchDevice && matchQuery
        }
    }

    val groupedEntries = remember(filteredEntries) {
        val groups = LinkedHashMap<String, MutableList<NotifyHistoryEntry>>()
        filteredEntries.forEach { entry ->
            val label = formatDayLabel(effectiveTimeMs(entry))
            groups.getOrPut(label) { mutableListOf() }.add(entry)
        }
        groups.toList()
    }

    AdaptiveSubpageScaffold(
        title = "收发历史",
        onBack = onBack,
        actions = {
            AdaptiveTopBarIconButton(
                onClick = onRefresh,
                imageVector = AppSymbols.Refresh,
                contentDescription = "刷新"
            )
            AdaptiveTopBarIconButton(
                onClick = { showClearConfirm = true },
                imageVector = AppSymbols.Delete,
                contentDescription = "清空"
            )
        },
        dialogs = {
            HistoryDetailDialog(
                entry = inspectedEntry,
                isPackageBlocked = inspectedEntry?.packageName?.let { it in blockedIncomingPackages } ?: false,
                onDismiss = { inspectedEntry = null },
                onToggleBlock = onToggleBlockIncomingPackage?.let { handler ->
                    { shouldBlock ->
                        val pkg = inspectedEntry?.packageName.orEmpty()
                        if (pkg.isNotBlank()) {
                            handler(pkg, shouldBlock)
                        }
                        inspectedEntry = null
                    }
                },
                onCopy = { detail ->
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("MiMirrorFix 通知记录", detail))
                    scope.launch {
                        localSnackbar.newestSnackbarData()?.dismiss()
                        localSnackbar.showSnackbar(
                            message = "已复制诊断详情到剪贴板",
                            withDismissAction = true,
                            duration = SnackbarDuration.Custom(2500L)
                        )
                    }
                }
            )

            ConfirmDestructiveDialog(
                show = showClearConfirm,
                title = if (channelFilter.key == null) "清空全部收发历史？" else "清空「${channelFilter.label}」历史？",
                summary = if (channelFilter.key == null) {
                    "将删除超级小爱和原生通知两侧缓存的全部历史记录，不影响当前规则和订阅配置。"
                } else {
                    "仅删除「${channelFilter.label}」通道的已记录历史，另一通道保持不变。"
                },
                confirmText = "确认清空",
                onDismiss = { showClearConfirm = false },
                onConfirm = {
                    showClearConfirm = false
                    onClear(channelFilter.key)
                }
            )
        },
        overlayContent = {
            SnackbarHost(
                state = localSnackbar,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
            )
        }
    ) {
        item(key = "history_status") {
            HistoryConnectionSummaryCard(snapshot = snapshot)
        }

        item(key = "history_settings_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { settingsExpanded = !settingsExpanded }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "记录设置",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Text(
                            text = buildSettingsSummary(snapshot),
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                    Icon(
                        imageVector = AppSymbols.ChevronForward,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                        modifier = Modifier
                            .size(16.dp)
                            .graphicsLayer { rotationZ = if (settingsExpanded) 90f else 0f }
                    )
                }
                if (settingsExpanded) {
                    HorizontalDivider()
                    SwitchPreference(
                        title = "记录通知收发历史",
                        summary = "分别保存超级小爱与原生通知最近 150 条记录，仅保留在对应宿主私有目录中",
                        checked = snapshot.enabled,
                        onCheckedChange = { newVal -> onUpdateConfig(newVal, null) }
                    )
                    HorizontalDivider()
                    SwitchPreference(
                        title = "隐藏通知标题与正文",
                        summary = "开启后不记录通知文本并抹除已保存的标题/内容，仅保留应用、设备与状态用于排查",
                        checked = snapshot.hideContent,
                        onCheckedChange = { newVal -> onUpdateConfig(null, newVal) }
                    )
                }
            }
        }

        item(key = "history_filter_title") {
            SmallTitle(text = "筛选与搜索")
        }

        item(key = "history_filter_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HistoryChannelFilter.entries.forEach { ch ->
                            FilterPillChip(
                                text = ch.label,
                                selected = channelFilter == ch,
                                onClick = { channelFilter = ch }
                            )
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HistoryDirectionFilter.entries.forEach { dir ->
                            FilterPillChip(
                                text = dir.label,
                                selected = directionFilter == dir,
                                onClick = { directionFilter = dir }
                            )
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HistoryStatusFilter.entries.forEach { st ->
                            FilterPillChip(
                                text = st.label,
                                selected = statusFilter == st,
                                onClick = { statusFilter = st }
                            )
                        }
                    }
                    if (hasTransportData) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HistoryTransportFilter.entries.forEach { tr ->
                                FilterPillChip(
                                    text = tr.label,
                                    selected = transportFilter == tr,
                                    onClick = { transportFilter = tr }
                                )
                            }
                        }
                    }
                    if (availableDevices.size > 1) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterPillChip(
                                text = "全部设备",
                                selected = deviceFilter == null,
                                onClick = { deviceFilter = null }
                            )
                            availableDevices.forEach { device ->
                                FilterPillChip(
                                    text = "${device.label} (${device.count})",
                                    selected = deviceFilter == device.key,
                                    onClick = {
                                        deviceFilter = if (deviceFilter == device.key) null else device.key
                                    }
                                )
                            }
                        }
                    }
                    TextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = "搜索应用、包名、设备、标题、原因或通道",
                        useLabelAsPlaceholder = true,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    val hasAnyFilter = channelFilter != HistoryChannelFilter.ALL ||
                        directionFilter != HistoryDirectionFilter.ALL ||
                        statusFilter != HistoryStatusFilter.ALL ||
                        transportFilter != HistoryTransportFilter.ALL ||
                        deviceFilter != null ||
                        searchQuery.isNotEmpty()
                    if (hasAnyFilter) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                        ) {
                            if (searchQuery.isNotEmpty()) {
                                FilterPillChip(
                                    text = "清除搜索词",
                                    selected = false,
                                    onClick = { searchQuery = "" }
                                )
                            }
                            FilterPillChip(
                                text = "重置筛选",
                                selected = false,
                                onClick = {
                                    channelFilter = HistoryChannelFilter.ALL
                                    directionFilter = HistoryDirectionFilter.ALL
                                    statusFilter = HistoryStatusFilter.ALL
                                    transportFilter = HistoryTransportFilter.ALL
                                    deviceFilter = null
                                    searchQuery = ""
                                }
                            )
                        }
                    }
                }
            }
        }

        item(key = "history_list_title") {
            val headerSuffix = if (snapshot.loading) " · 正在加载..." else ""
            SmallTitle(text = "记录列表 (${filteredEntries.size})$headerSuffix")
        }

        item(key = "history_export_row") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "导出当前筛选结果 (${filteredEntries.size} 条)",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (filteredEntries.isEmpty()) {
                                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                                } else {
                                    MiuixTheme.colorScheme.onSurface
                                }
                            )
                            Text(
                                text = "支持系统分享、复制或另存为文件${if (snapshot.hideContent) "（已按隐私模式脱敏）" else ""}",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterPillChip(
                            text = "复制全部",
                            selected = filteredEntries.isNotEmpty(),
                            onClick = {
                                if (filteredEntries.isNotEmpty()) {
                                    val payload = buildExportText(filteredEntries, snapshot.hideContent)
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("MiMirrorFix 收发历史", payload))
                                    scope.launch {
                                        localSnackbar.newestSnackbarData()?.dismiss()
                                        localSnackbar.showSnackbar(
                                            message = "已复制 ${filteredEntries.size} 条记录到剪贴板",
                                            withDismissAction = true,
                                            duration = SnackbarDuration.Custom(2500L)
                                        )
                                    }
                                }
                            }
                        )
                        FilterPillChip(
                            text = "系统分享",
                            selected = false,
                            onClick = {
                                if (filteredEntries.isNotEmpty()) {
                                    val raw = buildExportText(filteredEntries, snapshot.hideContent)
                                    val shareText = if (raw.length > 150_000) {
                                        raw.take(150_000) + "\n\n...（内容过长已截断，完整日志请使用「另存为」）"
                                    } else {
                                        raw
                                    }
                                    runCatching {
                                        val send = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_SUBJECT, "MiMirrorFix 通知收发历史")
                                            putExtra(Intent.EXTRA_TEXT, shareText)
                                        }
                                        context.startActivity(Intent.createChooser(send, "分享收发历史"))
                                    }
                                }
                            }
                        )
                        FilterPillChip(
                            text = "另存为文件",
                            selected = false,
                            onClick = {
                                if (filteredEntries.isNotEmpty()) {
                                    val payload = buildExportText(filteredEntries, snapshot.hideContent)
                                    pendingSavePayload = payload
                                    val name = "notify-history-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.txt"
                                    runCatching {
                                        saveDocumentLauncher.launch(name)
                                    }.onFailure {
                                        pendingSavePayload = null
                                        scope.launch {
                                            val path = withContext(Dispatchers.IO) {
                                                saveHistoryToFile(context, payload)
                                            }
                                            localSnackbar.newestSnackbarData()?.dismiss()
                                            localSnackbar.showSnackbar(
                                                message = if (path != null) {
                                                    "已保存到 $path"
                                                } else {
                                                    "导出失败：无法写入文件"
                                                },
                                                withDismissAction = true,
                                                duration = SnackbarDuration.Custom(4000L)
                                            )
                                        }
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }

        if (filteredEntries.isEmpty()) {
            item(key = "history_empty") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = AppSymbols.History,
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = when {
                                snapshot.loading -> "正在读取宿主历史记录..."
                                !snapshot.enabled -> "通知历史记录已关闭"
                                snapshot.entries.isEmpty() -> "暂无收发历史记录"
                                else -> "没有符合当前筛选条件的记录"
                            },
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (snapshot.entries.isEmpty()) {
                                "更新模块后需强行停止或重启一次「超级小爱」和「设备互联」，之后新的通知发送、接收与拦截都会自动记录在这里"
                            } else {
                                "可以切换筛选标签、清空搜索词或点击右上角刷新"
                            },
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }
        } else {
            groupedEntries.forEach { (dayLabel, dayEntries) ->
                item(key = "history_day_$dayLabel") {
                    SmallTitle(text = dayLabel)
                }
                items(
                    items = dayEntries,
                    key = { "${it.channel}_${it.id}" }
                ) { entry ->
                    HistoryEntryCard(
                        entry = entry,
                        hideContent = snapshot.hideContent,
                        onClick = { inspectedEntry = entry }
                    )
                }
            }
        }
    }
}

private fun buildSettingsSummary(snapshot: NotifyHistorySnapshot): String {
    val state = if (snapshot.enabled) "正在记录" else "已关闭记录"
    val privacy = if (snapshot.hideContent) " · 已隐藏正文" else ""
    return "$state · 超级小爱 / 原生通知各保留最近 150 条$privacy"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryConnectionSummaryCard(snapshot: NotifyHistorySnapshot) {
    val sent = remember(snapshot.entries) {
        snapshot.entries.count { it.status == NotifyHistoryStore.STATUS_SENT }
    }
    val received = remember(snapshot.entries) {
        snapshot.entries.count { it.status == NotifyHistoryStore.STATUS_RECEIVED }
    }
    val failed = remember(snapshot.entries) {
        snapshot.entries.count { it.status == NotifyHistoryStore.STATUS_FAILED }
    }
    val intercepted = remember(snapshot.entries) {
        snapshot.entries.count {
            it.status == NotifyHistoryStore.STATUS_BLOCKED || it.status == NotifyHistoryStore.STATUS_SKIPPED
        }
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "日志采集状态",
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusBadge(
                    text = if (snapshot.vaAlive) "超级小爱: 已连接" else "超级小爱: 未连接",
                    tone = if (snapshot.vaAlive) BadgeTone.SUCCESS else BadgeTone.WARNING
                )
                StatusBadge(
                    text = if (snapshot.milinkAlive) "原生通知: 已连接" else "原生通知: 未连接",
                    tone = if (snapshot.milinkAlive) BadgeTone.SUCCESS else BadgeTone.WARNING
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusBadge(text = "共 ${snapshot.entries.size} 条", tone = BadgeTone.PRIMARY)
                StatusBadge(text = "发出 $sent", tone = BadgeTone.NEUTRAL)
                StatusBadge(text = "收到 $received", tone = BadgeTone.NEUTRAL)
                if (failed > 0) {
                    StatusBadge(text = "失败 $failed", tone = BadgeTone.WARNING)
                }
                if (intercepted > 0) {
                    StatusBadge(text = "拦截/跳过 $intercepted", tone = BadgeTone.WARNING)
                }
            }
            if (!snapshot.vaAlive || !snapshot.milinkAlive) {
                val hint = listOfNotNull(
                    snapshot.vaError?.let { "超级小爱($it)" },
                    snapshot.milinkError?.let { "原生通知($it)" }
                ).joinToString("；")
                if (hint.isNotBlank()) {
                    Text(
                        text = hint,
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterPillChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val bg = if (selected) {
        MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
    } else {
        MiuixTheme.colorScheme.secondaryContainer
    }
    val fg = if (selected) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = fg,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryEntryCard(
    entry: NotifyHistoryEntry,
    hideContent: Boolean,
    onClick: () -> Unit
) {
    val appDisplay = entry.appName.ifBlank { entry.packageName.ifBlank { "系统通知" } }
    val timeSource = effectiveTimeMs(entry)
    val timeText = remember(timeSource) { formatHistoryTimestamp(timeSource) }
    val isOutgoing = entry.direction == NotifyHistoryStore.DIR_OUTGOING

    val (statusLabel, statusTone) = when (entry.status) {
        NotifyHistoryStore.STATUS_SENT -> "已发出" to BadgeTone.SUCCESS
        NotifyHistoryStore.STATUS_RECEIVED -> "已收到" to BadgeTone.SUCCESS
        NotifyHistoryStore.STATUS_BLOCKED -> "已拦截" to BadgeTone.WARNING
        NotifyHistoryStore.STATUS_SKIPPED -> "已跳过" to BadgeTone.NEUTRAL
        NotifyHistoryStore.STATUS_FAILED -> "失败" to BadgeTone.WARNING
        else -> (entry.status.ifBlank { "记录" }) to BadgeTone.NEUTRAL
    }

    val channelLabel = channelLabelOf(entry)
    val transportLabel = when (entry.transport) {
        NotifyHistoryStore.TRANSPORT_CLOUD -> "云端"
        NotifyHistoryStore.TRANSPORT_NEARBY -> "近场"
        NotifyHistoryStore.TRANSPORT_REDIRECT_LOCAL -> "云端转近场"
        else -> ""
    }

    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = appDisplay,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = timeText,
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    StatusBadge(
                        text = if (isOutgoing) "发出 ↑" else "收到 ↓",
                        tone = if (isOutgoing) BadgeTone.PRIMARY else BadgeTone.SUCCESS
                    )
                    StatusBadge(text = channelLabel, tone = BadgeTone.NEUTRAL)
                    StatusBadge(text = statusLabel, tone = statusTone)
                    if (transportLabel.isNotEmpty()) {
                        StatusBadge(text = transportLabel, tone = BadgeTone.NEUTRAL)
                    }
                    if (entry.repeatCount > 1) {
                        StatusBadge(text = "×${entry.repeatCount}", tone = BadgeTone.NEUTRAL)
                    }
                }

                val peerDisplay = entry.peerName.ifBlank { entry.peerId.ifBlank { "未标识设备" } }
                val pkgPart = if (entry.packageName.isNotBlank() && entry.packageName != appDisplay) {
                    " · ${entry.packageName}"
                } else {
                    ""
                }
                Text(
                    text = "${if (isOutgoing) "发往" else "来自"}: $peerDisplay$pkgPart",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (entry.title.isNotBlank() || entry.content.isNotBlank()) {
                    val preview = listOf(entry.title, entry.content)
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                    Text(
                        text = preview,
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                } else if (hideContent) {
                    Text(
                        text = "（隐私模式已隐藏标题与正文）",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }

                if (entry.reason.isNotBlank()) {
                    Text(
                        text = entry.reason,
                        fontSize = 12.sp,
                        color = if (statusTone == BadgeTone.WARNING) {
                            MiuixTheme.colorScheme.error
                        } else {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                imageVector = AppSymbols.ChevronForward,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                modifier = Modifier
                    .size(16.dp)
                    .graphicsLayer { if (isRtl) scaleX = -1f }
            )
        }
    }
}

@Composable
private fun HistoryDetailDialog(
    entry: NotifyHistoryEntry?,
    isPackageBlocked: Boolean,
    onDismiss: () -> Unit,
    onCopy: (String) -> Unit,
    onToggleBlock: ((Boolean) -> Unit)? = null
) {
    val canBlock = entry != null &&
        entry.channel == NotifyHistoryStore.CHANNEL_VA &&
        entry.direction == NotifyHistoryStore.DIR_INCOMING &&
        entry.packageName.isNotBlank() &&
        onToggleBlock != null
    AdaptiveGlassDialog(
        show = entry != null,
        title = entry?.appName?.ifBlank { entry.packageName.ifBlank { "记录详情" } } ?: "记录详情",
        summary = entry?.let { formatFullTimestamp(effectiveTimeMs(it)) },
        maxWidth = 480.dp,
        onDismissRequest = onDismiss
    ) {
        if (entry != null) {
            val detailText = remember(entry) { buildDetailText(entry) }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SelectionContainer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        text = detailText,
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GlassDialogButton(
                        onClick = { onCopy(detailText) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("复制详情", style = MiuixTheme.textStyles.button)
                    }
                    if (canBlock) {
                        GlassDialogButton(
                            onClick = { onToggleBlock?.invoke(!isPackageBlocked) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                if (isPackageBlocked) "移出本机拒收" else "加入本机拒收",
                                style = MiuixTheme.textStyles.button
                            )
                        }
                    } else {
                        GlassDialogButton(
                            onClick = onDismiss,
                            role = GlassDialogButtonRole.Primary,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("关闭", style = MiuixTheme.textStyles.button)
                        }
                    }
                }
                if (canBlock) {
                    GlassDialogButton(
                        onClick = onDismiss,
                        role = GlassDialogButtonRole.Primary,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("关闭", style = MiuixTheme.textStyles.button)
                    }
                }
            }
        }
    }
}

private fun effectiveTimeMs(entry: NotifyHistoryEntry): Long =
    maxOf(entry.timestampMs, entry.lastTimestampMs)

private fun channelLabelOf(entry: NotifyHistoryEntry): String =
    if (entry.channel == NotifyHistoryStore.CHANNEL_VA) "超级小爱" else "原生通知"

private fun buildExportText(entries: List<NotifyHistoryEntry>, hideContent: Boolean): String = buildString {
    appendLine("MiMirrorFix 通知收发历史导出")
    appendLine("导出时间: ${formatFullTimestamp(System.currentTimeMillis())}")
    appendLine("记录条数: ${entries.size}${if (hideContent) "（隐私模式：标题与正文已隐藏）" else ""}")
    appendLine("----------------------------------------")
    entries.forEach { entry ->
        val direction = if (entry.direction == NotifyHistoryStore.DIR_OUTGOING) "发出" else "收到"
        appendLine("[${formatFullTimestamp(effectiveTimeMs(entry))}] ${channelLabelOf(entry)} / $direction / ${entry.status}")
        appendLine("  应用: ${entry.appName.ifBlank { entry.packageName }}")
        if (entry.packageName.isNotBlank()) appendLine("  包名: ${entry.packageName}")
        val peer = entry.peerName.ifBlank { entry.peerId }
        if (peer.isNotBlank()) appendLine("  设备: $peer")
        if (entry.transport.isNotBlank()) appendLine("  传输: ${entry.transport}")
        if (entry.title.isNotBlank()) appendLine("  标题: ${entry.title}")
        if (entry.content.isNotBlank()) appendLine("  正文: ${entry.content}")
        if (entry.reason.isNotBlank()) appendLine("  说明: ${entry.reason}")
        if (entry.extra.isNotBlank()) appendLine("  附加: ${entry.extra}")
        if (entry.repeatCount > 1) appendLine("  重复: ${entry.repeatCount} 次，最近 ${formatFullTimestamp(entry.lastTimestampMs)}")
    }
}.trimEnd()

private fun saveHistoryToFile(context: Context, payload: String): String? {
    return try {
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        val name = "notify-history-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.txt"
        val file = File(dir, name)
        file.writeText(payload)
        file.absolutePath
    } catch (_: Throwable) {
        null
    }
}

private fun buildDetailText(entry: NotifyHistoryEntry): String = buildString {
    appendLine("时间: ${formatFullTimestamp(entry.timestampMs)}")
    appendLine("通道: ${channelLabelOf(entry)}")
    appendLine("方向: ${if (entry.direction == NotifyHistoryStore.DIR_OUTGOING) "本机发出" else "本机收到"}")
    appendLine("状态: ${entry.status}")
    if (entry.repeatCount > 1) {
        appendLine("重复: ${entry.repeatCount} 次，最近 ${formatFullTimestamp(entry.lastTimestampMs)}")
    }
    if (entry.transport.isNotBlank()) {
        val tr = when (entry.transport) {
            NotifyHistoryStore.TRANSPORT_CLOUD -> "云端 (cloud)"
            NotifyHistoryStore.TRANSPORT_NEARBY -> "近场直连 (nearby)"
            NotifyHistoryStore.TRANSPORT_REDIRECT_LOCAL -> "云端转近场 (redirect_local)"
            else -> entry.transport
        }
        appendLine("传输: $tr")
    }
    if (entry.appName.isNotBlank()) appendLine("应用名: ${entry.appName}")
    if (entry.packageName.isNotBlank()) appendLine("包名: ${entry.packageName}")
    if (entry.peerName.isNotBlank()) appendLine("对端设备: ${entry.peerName}")
    if (entry.peerId.isNotBlank()) appendLine("对端 ID: ${entry.peerId}")
    if (entry.title.isNotBlank()) appendLine("标题: ${entry.title}")
    if (entry.content.isNotBlank()) appendLine("正文: ${entry.content}")
    if (entry.reason.isNotBlank()) appendLine("诊断说明: ${entry.reason}")
    if (entry.extra.isNotBlank()) append("附加信息: ${entry.extra}")
}.trim()

private fun formatHistoryTimestamp(tsMs: Long): String {
    if (tsMs <= 0L) return ""
    val nowCal = Calendar.getInstance()
    val tsCal = Calendar.getInstance().apply { timeInMillis = tsMs }
    val sameDay = nowCal.get(Calendar.YEAR) == tsCal.get(Calendar.YEAR) &&
        nowCal.get(Calendar.DAY_OF_YEAR) == tsCal.get(Calendar.DAY_OF_YEAR)
    val pattern = if (sameDay) "HH:mm:ss" else "MM-dd HH:mm:ss"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(tsMs))
}

private fun formatDayLabel(tsMs: Long): String {
    if (tsMs <= 0L) return "更早"
    val today = Calendar.getInstance()
    val target = Calendar.getInstance().apply { timeInMillis = tsMs }
    val sameYear = today.get(Calendar.YEAR) == target.get(Calendar.YEAR)
    return when {
        sameYear && today.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR) -> "今天"
        sameYear && today.get(Calendar.DAY_OF_YEAR) - target.get(Calendar.DAY_OF_YEAR) == 1 -> "昨天"
        sameYear -> SimpleDateFormat("M月d日", Locale.getDefault()).format(Date(tsMs))
        else -> SimpleDateFormat("yyyy年M月d日", Locale.getDefault()).format(Date(tsMs))
    }
}

private fun formatFullTimestamp(tsMs: Long): String {
    if (tsMs <= 0L) return ""
    return SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault()).format(Date(tsMs))
}
