package com.xiaomi.mirror.fix.ui.notifications

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.util.Base64
import android.util.LruCache
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaomi.mirror.fix.bridge.NotifyHistoryStore
import com.xiaomi.mirror.fix.ui.BridgeClient
import com.xiaomi.mirror.fix.ui.HistoryRetentionPolicy
import com.xiaomi.mirror.fix.ui.NotifyHistoryEntry
import com.xiaomi.mirror.fix.ui.NotifyHistorySnapshot
import com.xiaomi.mirror.fix.ui.components.AppStatusColors
import com.xiaomi.mirror.fix.ui.components.AppSymbols
import com.xiaomi.mirror.fix.ui.components.BadgeTone
import com.xiaomi.mirror.fix.ui.components.StatusBadge
import com.xiaomi.mirror.fix.ui.layout.AdaptiveSubpageScaffold
import com.xiaomi.mirror.fix.ui.layout.AdaptiveTopBarIconButton
import com.xiaomi.mirror.fix.ui.theme.LocalAppDarkMode
import com.xiaomi.mirror.fix.ui.theme.LocalPageContentBackdrop
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SnackbarDuration
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale

private const val SILENT_REFRESH_INTERVAL_MS = 20_000L
private const val PAGE_CHUNK_SIZE = 200
private const val SEARCH_RENDER_LIMIT = 200

/** 分享与剪贴板单次可承载的文本上限，超出时提示改用「另存为文件」。 */
private const val SHARE_TEXT_LIMIT = 150_000

/** 清空请求：channel 为 null 表示两个通道一起清空。 */
private data class HistoryClearRequest(val channel: String?, val label: String)

/**
 * 通知收发历史页。
 *
 * 页面主体只保留列表与顶栏搜索入口；可调节项（记录开关、隐私模式、筛选、导出、清空）全部收进右上角菜单，
 * 与 KernelSU / InstallerX 的日志页保持一致：列表永远是视觉主体，设置不再挤占列表高度。
 * 搜索不藏在菜单里：点击顶栏胶囊后进入覆盖式搜索页（同 KernelSU / YumeBox 的 SearchPager），
 * 搜索框上移、原页面淡出为空白页，命中后才显示结果。
 */
@Composable
fun NotificationHistoryScreen(
    snapshot: NotifyHistorySnapshot,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onClear: (channel: String?) -> Unit,
    onDeleteEntry: ((NotifyHistoryEntry) -> Unit)? = null,
    onUpdateConfig: (enabled: Boolean?, hideContent: Boolean?) -> Unit,
    onToggleDebugLog: (Boolean) -> Unit = {},
    onUpdateRetention: (HistoryRetentionPolicy) -> Unit = {},
    exportEnvSummary: String = "",
    onSilentRefresh: () -> Unit = {},
    blockedIncomingPackages: Set<String> = emptySet(),
    onToggleBlockIncomingPackage: ((String, Boolean) -> Unit)? = null,
    appLabels: Map<String, String> = emptyMap()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val menuAnchor = rememberGlassPopupAnchor()

    var filter by remember { mutableStateOf(HistoryFilterState()) }
    // 展开状态与 filter 一起放在 remember 里：两者必须同生共死，
    // 否则重建后会出现「搜索页开着、关键词却已丢失」的空白页。
    var searchExpanded by remember { mutableStateOf(false) }
    // 收起态搜索框在窗口中的 Y，覆盖层用它作为上移动画的起点。
    var collapsedBarTop by remember { mutableStateOf(0.dp) }
    var menuOpen by remember { mutableStateOf(false) }
    var filterDialogOpen by remember { mutableStateOf(false) }
    var inspectedEntry by remember { mutableStateOf<NotifyHistoryEntry?>(null) }
    var deleteTarget by remember { mutableStateOf<NotifyHistoryEntry?>(null) }
    var clearRequest by remember { mutableStateOf<HistoryClearRequest?>(null) }
    var pendingSavePayload by remember { mutableStateOf<String?>(null) }
    var pullRefreshing by remember { mutableStateOf(false) }
    var remoteIconRevision by remember { mutableIntStateOf(0) }
    val currentLoading by rememberUpdatedState(snapshot.loading)

    LaunchedEffect(snapshot.entries) {
        val candidatePkgs = snapshot.entries
            .asSequence()
            .map { it.packageName.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()
        if (candidatePkgs.isEmpty()) return@LaunchedEffect
        val updated = withContext(Dispatchers.IO) {
            var anyLoaded = false
            val needRemote = mutableListOf<String>()
            for (pkg in candidatePkgs) {
                if (sHistoryIconCache.get(pkg) != null) continue
                val diskBmp = readHistoryDiskIcon(context, pkg)
                if (diskBmp != null) {
                    sHistoryIconCache.put(pkg, diskBmp)
                    anyLoaded = true
                    continue
                }
                if (sRemoteIconFetchedPkgs.contains(pkg)) continue
                val installed = runCatching { context.packageManager.getApplicationInfo(pkg, 0) }.isSuccess
                if (!installed) {
                    needRemote += pkg
                }
            }
            if (needRemote.isNotEmpty()) {
                sRemoteIconFetchedPkgs.addAll(needRemote)
                val fetched = runCatching {
                    BridgeClient(context).fetchHistoryIcons(needRemote.take(40))
                }.getOrDefault(emptyMap())
                for ((pkg, b64) in fetched) {
                    val bmp = decodeBase64ImageBitmap(b64) ?: continue
                    sHistoryIconCache.put(pkg, bmp)
                    writeHistoryDiskIcon(context, pkg, b64)
                    anyLoaded = true
                }
            }
            anyLoaded
        }
        if (updated) {
            remoteIconRevision++
        }
    }

    LaunchedEffect(pullRefreshing) {
        if (!pullRefreshing) return@LaunchedEffect
        delay(250L)
        withTimeoutOrNull(8_000L) {
            snapshotFlow { currentLoading }.first { !it }
        }
        pullRefreshing = false
    }

    fun notify(message: String, durationMs: Long = 2500L) {
        scope.launch { snackbar.showTransient(message, durationMs) }
    }

    val saveDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        val payload = pendingSavePayload
        pendingSavePayload = null
        if (uri == null || payload == null) return@rememberLauncherForActivityResult
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(payload.toByteArray(Charsets.UTF_8))
                        stream.flush()
                    } ?: error("无法打开输出流")
                }.isSuccess
            }
            notify(if (saved) "已保存历史记录到所选文件" else "保存失败：无法写入所选位置", 3000L)
        }
    }

    // 页面可见期间低频静默刷新：通知送达或对端回执落地后，列表无需手动刷新即可跟上。
    LaunchedEffect(Unit) {
        while (true) {
            delay(SILENT_REFRESH_INTERVAL_MS)
            onSilentRefresh()
        }
    }

    val devices = remember(snapshot.entries) {
        val counts = LinkedHashMap<String, Pair<String, Int>>()
        snapshot.entries.forEach { entry ->
            val key = entry.deviceKey()
            if (key.isBlank()) return@forEach
            val label = entry.peerName.ifBlank { entry.peerId }
            val previous = counts[key]
            counts[key] = if (previous == null) label to 1 else previous.first to (previous.second + 1)
        }
        counts.map { (key, value) -> HistoryDeviceOption(key = key, label = value.first, count = value.second) }
    }

    val hasTransportData = remember(snapshot.entries) {
        snapshot.entries.any { it.transport.isNotBlank() }
    }

    val filterKeyWithoutQuery = remember(filter) { filter.copy(query = "") }
    var visibleLimit by remember(filterKeyWithoutQuery) { mutableStateOf(PAGE_CHUNK_SIZE) }

    val filteredEntries = remember(snapshot.entries, filter, snapshot.hideContent, appLabels) {
        // 隐私模式下按脱敏后的文本匹配，避免搜索命中被隐藏的正文（否则等于把正文内容当检索预言机）。
        // 应用名可能只存在于 appLabels 里（记录没写 appName），卡片显示的就是它，所以一并参与匹配。
        filter.filterEntries(snapshot.entries, snapshot.hideContent, appLabels)
    }

    val displayedEntries = remember(filteredEntries, visibleLimit) {
        if (filteredEntries.size > visibleLimit) filteredEntries.take(visibleLimit) else filteredEntries
    }

    val groupedEntries = remember(displayedEntries) {
        groupHistoryEntriesByDay(displayedEntries)
    }

    val groupedSearchEntries = remember(filteredEntries, searchExpanded, filter.query) {
        if (!searchExpanded || filter.query.isBlank()) {
            emptyList()
        } else {
            val capped = if (filteredEntries.size > SEARCH_RENDER_LIMIT) {
                filteredEntries.take(SEARCH_RENDER_LIMIT)
            } else {
                filteredEntries
            }
            groupHistoryEntriesByDay(capped)
        }
    }

    val failedCount = remember(snapshot.entries) {
        snapshot.entries.count { it.status == NotifyHistoryStore.STATUS_FAILED }
    }
    val blockedCount = remember(snapshot.entries) {
        snapshot.entries.count { it.status == NotifyHistoryStore.STATUS_BLOCKED }
    }
    val skippedCount = remember(snapshot.entries) {
        snapshot.entries.count { it.status == NotifyHistoryStore.STATUS_SKIPPED }
    }
    val interceptedCount = blockedCount + skippedCount
    val focusIslandCount = remember(snapshot.entries) {
        snapshot.entries.count { historyKindOf(it) == HistoryKindFilter.FOCUS_ISLAND }
    }

    fun copyEntries() {
        val payload = buildHistoryExport(filteredEntries, snapshot.hideContent, exportEnvSummary)
        if (copyToClipboard(context, "MiMirrorFix 收发历史", payload)) {
            notify("已复制 ${filteredEntries.size} 条记录到剪贴板")
        } else {
            notify("复制失败：剪贴板不可用", 3000L)
        }
    }

    fun shareEntries() {
        val payload = buildHistoryExport(filteredEntries, snapshot.hideContent, exportEnvSummary)
        val shared = if (payload.length > SHARE_TEXT_LIMIT) {
            payload.take(SHARE_TEXT_LIMIT) + "\n\n...（内容过长已截断，完整记录请使用「另存为文件」）"
        } else {
            payload
        }
        runCatching {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "MiMirrorFix 通知收发历史")
                putExtra(Intent.EXTRA_TEXT, shared)
            }
            context.startActivity(Intent.createChooser(send, "分享收发历史"))
        }.onFailure { notify("分享失败：${it.message ?: "没有可用的应用"}", 3000L) }
    }

    fun saveEntries() {
        pendingSavePayload = buildHistoryExport(filteredEntries, snapshot.hideContent, exportEnvSummary)
        val name = "notify-history-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.txt"
        runCatching { saveDocumentLauncher.launch(name) }.onFailure {
            val payload = pendingSavePayload
            pendingSavePayload = null
            scope.launch {
                val path = payload?.let { withContext(Dispatchers.IO) { saveHistoryToFile(context, it) } }
                notify(if (path != null) "已保存到 $path" else "导出失败：无法写入文件", 4000L)
            }
        }
    }

    val menuActions = HistoryMenuActions(
        onToggleRecording = { onUpdateConfig(!snapshot.enabled, null) },
        onToggleHideContent = { onUpdateConfig(null, !snapshot.hideContent) },
        onOpenFilter = {
            menuOpen = false
            filterDialogOpen = true
        },
        onUpdateRetention = { policy ->
            menuOpen = false
            onUpdateRetention(policy)
            notify("已设为保留 ${policy.label}")
        },
        onToggleDebugLog = {
            val next = !snapshot.debugLog
            menuOpen = false
            onToggleDebugLog(next)
            notify(if (next) "已开启详细调试日志" else "已关闭详细调试日志")
        },
        onCopyAll = {
            menuOpen = false
            copyEntries()
        },
        onShare = {
            menuOpen = false
            shareEntries()
        },
        onSaveToFile = {
            menuOpen = false
            saveEntries()
        },
        onClearVoiceAssist = {
            menuOpen = false
            clearRequest = HistoryClearRequest(NotifyHistoryStore.CHANNEL_VA, "超级小爱")
        },
        onClearNative = {
            menuOpen = false
            clearRequest = HistoryClearRequest(NotifyHistoryStore.CHANNEL_MILINK, "原生通知")
        }
    )

    AdaptiveSubpageScaffold(
        title = "收发历史",
        onBack = onBack,
        isRefreshing = pullRefreshing,
        onPullToRefresh = {
            pullRefreshing = true
            onRefresh()
        },
        actions = {
            if (snapshot.entries.isNotEmpty()) {
                AdaptiveTopBarIconButton(
                    onClick = { clearRequest = HistoryClearRequest(channel = null, label = "全部历史") },
                    imageVector = AppSymbols.Delete,
                    contentDescription = "清空收发历史"
                )
            }
            AdaptiveTopBarIconButton(
                onClick = { menuOpen = true },
                imageVector = AppSymbols.Tune,
                contentDescription = "记录设置、筛选与导出",
                // 锚点让菜单从按钮位置展开，圆角与按钮尺寸一致，收起时能对上按钮轮廓。
                // floating：顶栏按钮浮在滚动列表上方，弹出动画期间面板需要保持不透明（同 NetProxy/Melox）。
                modifier = Modifier.glassPopupAnchor(
                    anchor = menuAnchor,
                    cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
                    floating = true
                )
            )
        },
        bottomContent = {
            // 收起态只是入口：点击后真输入框在覆盖层里从同一位置向上移动（见 HistorySearchOverlay）。
            HistorySearchCollapsedBar(
                label = "搜索应用、包名、设备或内容",
                expanded = searchExpanded,
                onExpand = { searchExpanded = true },
                onTopPositioned = { collapsedBarTop = it },
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
            )
        },
        dialogs = {
            HistoryDetailSheet(
                entry = inspectedEntry,
                hideContent = snapshot.hideContent,
                isPackageBlocked = inspectedEntry?.packageName?.let { it in blockedIncomingPackages } ?: false,
                onDismiss = { inspectedEntry = null },
                onCopy = { payload ->
                    if (copyToClipboard(context, "MiMirrorFix 通知记录", payload)) {
                        notify("已复制详情到剪贴板")
                    } else {
                        notify("复制失败：剪贴板不可用", 3000L)
                    }
                },
                onToggleBlock = onToggleBlockIncomingPackage?.let { handler ->
                    { shouldBlock ->
                        val pkg = inspectedEntry?.packageName.orEmpty()
                        if (pkg.isNotBlank()) handler(pkg, shouldBlock)
                        inspectedEntry = null
                    }
                },
                onFilterByApp = { pkg, label ->
                    filter = filter.copy(packageName = pkg, packageLabel = label, query = "")
                    inspectedEntry = null
                    searchExpanded = false
                },
                appLabels = appLabels,
                onRequestDelete = onDeleteEntry?.let {
                    { target ->
                        inspectedEntry = null
                        deleteTarget = target
                    }
                }
            )

            HistoryFilterDialog(
                show = filterDialogOpen,
                filter = filter,
                devices = devices,
                hasTransportData = hasTransportData,
                matchCount = filteredEntries.size,
                onFilterChange = { filter = it },
                onDismiss = { filterDialogOpen = false }
            )

            val request = clearRequest
            val clearsAllChannels = request == null || request.channel == null
            ConfirmDestructiveDialog(
                show = request != null,
                title = if (clearsAllChannels) {
                    "清空全部收发历史？"
                } else {
                    "清空「${request?.label.orEmpty()}」历史？"
                },
                summary = if (clearsAllChannels) {
                    "将清空全部收发历史记录，不影响当前的转发规则和订阅设置。"
                } else {
                    "仅清空「${request?.label.orEmpty()}」的收发历史，其他记录保持不变。"
                },
                confirmText = "确认清空",
                onDismiss = { clearRequest = null },
                onConfirm = {
                    val channel = request?.channel
                    clearRequest = null
                    onClear(channel)
                }
            )

            val pendingDelete = deleteTarget
            ConfirmDestructiveDialog(
                show = pendingDelete != null,
                title = "删除这条记录？",
                summary = "将从本地记录与系统缓存中移除此条通知，删除后无法恢复。",
                confirmText = "确认删除",
                onDismiss = { deleteTarget = null },
                onConfirm = {
                    deleteTarget = null
                    if (pendingDelete != null) {
                        onDeleteEntry?.invoke(pendingDelete)
                    }
                }
            )
        },
        overlayContent = {
            HistorySearchOverlay(
                expanded = searchExpanded,
                onExpandedChange = { searchExpanded = it },
                query = filter.query,
                onQueryChange = { filter = filter.copy(query = it) },
                collapsedBarTop = collapsedBarTop,
                resultCount = filteredEntries.size,
                hasActiveFilter = filter.hasDialogFilter,
                onClearFilter = { filter = filter.clearDialogFilters() },
                results = {
                    historyEntryItems(
                        groupedEntries = groupedSearchEntries,
                        hideContent = snapshot.hideContent,
                        appLabels = appLabels,
                        iconRevision = remoteIconRevision,
                        onClick = { inspectedEntry = it }
                    )
                    if (filteredEntries.size > SEARCH_RENDER_LIMIT) {
                        item(key = "history_search_truncated_hint") {
                            Text(
                                text = "仅展示前 $SEARCH_RENDER_LIMIT 条命中，可输入更精确关键词缩小范围",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            )
            HistoryTopBarMenu(
                show = menuOpen,
                onDismiss = { menuOpen = false },
                anchor = menuAnchor,
                backdrop = LocalPageContentBackdrop.current,
                snapshot = snapshot,
                filter = filter,
                exportedCount = filteredEntries.size,
                actions = menuActions
            )
            SnackbarHost(
                state = snackbar,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
            )
        },
        // 进出搜索或调整筛选条件后回到列表顶部，避免停留在结果中段。
        scrollToTopKey = searchExpanded to filterKeyWithoutQuery
    ) {
        if (!snapshot.enabled) {
            item(key = "history_banner_disabled") {
                HistoryNoticeCard(
                    title = "通知历史记录已关闭",
                    summary = "重新开启后，新的通知发送、接收与拦截才会写入这里；已有记录会保留。",
                    actionText = "打开设置菜单",
                    onAction = { menuOpen = true }
                )
            }
        }

        val disconnected = if (snapshot.loading) null else disconnectedChannelSummary(snapshot)
        if (disconnected != null) {
            item(key = "history_banner_disconnected") {
                HistoryNoticeCard(
                    title = "部分服务未连接",
                    summary = disconnected,
                    actionText = "立即刷新",
                    onAction = onRefresh
                )
            }
        }

        item(key = "history_list_title") {
            val suffix = buildString {
                if (filter.hasActiveFilter) {
                    append(" · 筛选 ${filteredEntries.size} / ${snapshot.entries.size} 条")
                } else {
                    append(" · 共 ${snapshot.entries.size} 条")
                }
                if (failedCount > 0) append(" · 失败 $failedCount")
                if (interceptedCount > 0) append(" · 拦截 $interceptedCount")
                if (snapshot.loading) append(" · 正在加载…")
            }
            SmallTitle(text = "记录$suffix")
        }

        if (filter.hasDialogFilter || focusIslandCount > 0 || failedCount > 0 || interceptedCount > 0) {
            item(key = "history_quick_filters") {
                HistoryQuickFilterRow(
                    filter = filter,
                    focusIslandCount = focusIslandCount,
                    failedCount = failedCount,
                    blockedCount = blockedCount,
                    skippedCount = skippedCount,
                    onFilterChange = { filter = it },
                    onOpenFilter = { filterDialogOpen = true }
                )
            }
        }

        if (filteredEntries.isEmpty()) {
            item(key = "history_empty") {
                HistoryEmptyCard(
                    snapshot = snapshot,
                    filter = filter,
                    onOpenMenu = { menuOpen = true },
                    onOpenFilter = { filterDialogOpen = true }
                )
            }
        } else {
            historyEntryItems(
                groupedEntries = groupedEntries,
                hideContent = snapshot.hideContent,
                appLabels = appLabels,
                iconRevision = remoteIconRevision,
                onClick = { inspectedEntry = it }
            )
            if (filteredEntries.size > visibleLimit) {
                val remaining = filteredEntries.size - visibleLimit
                item(key = "history_load_more") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        TextButton(
                            text = "加载更多（剩余 $remaining 条）",
                            onClick = { visibleLimit += PAGE_CHUNK_SIZE },
                            insideMargin = PaddingValues(horizontal = 18.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * 页面列表与搜索覆盖层共用的一套记录渲染：分日分组标题 + 记录卡片。
 *
 * 两处必须是同一个函数，否则搜索结果的卡片样式会和主页列表慢慢分叉。
 *
 * @param groupedEntries 已按日期分组、且已应用筛选与搜索词的记录
 * @param hideContent 是否处于隐私模式，决定卡片正文显示脱敏占位
 * @param appLabels 包名 → 应用名兜底表
 * @param onClick 点击某条记录，打开详情面板
 */
private fun LazyListScope.historyEntryItems(
    groupedEntries: List<Pair<String, List<NotifyHistoryEntry>>>,
    hideContent: Boolean,
    appLabels: Map<String, String>,
    iconRevision: Int,
    onClick: (NotifyHistoryEntry) -> Unit
) {
    groupedEntries.forEach { (dayLabel, dayEntries) ->
        item(key = "history_day_$dayLabel") {
            SmallTitle(text = dayLabel)
        }
        items(
            items = dayEntries,
            key = { "${it.channel}_${it.id}" }
        ) { entry ->
            HistoryEntryCard(
                entry = entry.maskedForDisplay(hideContent),
                hideContent = hideContent,
                appLabels = appLabels,
                iconRevision = iconRevision,
                onClick = { onClick(entry) }
            )
        }
    }
}

/** 未连接服务的一句话说明；两个服务都在线时返回 null，页面不出现该提示。 */
private fun disconnectedChannelSummary(snapshot: NotifyHistorySnapshot): String? {
    if (snapshot.vaAlive && snapshot.milinkAlive) return null
    val parts = buildList {
        if (!snapshot.vaAlive) {
            add("超级小爱" + (snapshot.vaError?.let { "（$it）" } ?: "未连接"))
        }
        if (!snapshot.milinkAlive) {
            add("原生通知" + (snapshot.milinkError?.let { "（$it）" } ?: "未连接"))
        }
    }
    return parts.joinToString("；") + "。对应系统应用未启动或需要重启，重启后即可同步最新记录。"
}

/**
 * 顶部提示卡。
 *
 * 只在「记录已关闭」或「通道未连接」时出现；正常状态下页面不留常驻说明卡，
 * 避免列表被固定信息挤下去。
 */
@Composable
private fun HistoryNoticeCard(
    title: String,
    summary: String,
    actionText: String? = null,
    onAction: (() -> Unit)? = null
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = AppSymbols.Info,
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface
                )
            }
            Text(
                text = summary,
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            if (actionText != null && onAction != null) {
                TextButton(
                    text = actionText,
                    onClick = onAction,
                    insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun HistoryEmptyCard(
    snapshot: NotifyHistorySnapshot,
    filter: HistoryFilterState,
    onOpenMenu: () -> Unit,
    onOpenFilter: () -> Unit
) {
    val (title, summary) = when {
        snapshot.loading -> "正在读取历史记录…" to "正在连接系统应用获取最新记录，请稍候。"
        !snapshot.enabled -> "通知历史记录已关闭" to "在右上角菜单中重新开启，之后新的收发记录会自动出现在这里。"
        snapshot.entries.isEmpty() -> "暂无收发历史记录" to
            "更新模块后需重启一次「超级小爱」和「设备互联」，之后新的收发通知会自动记录在这里。"
        else -> "没有符合当前条件的记录" to "在搜索框里换个关键词，或在右上角菜单中调整筛选条件。"
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp),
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
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface
            )
            Text(
                text = summary,
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            if (filter.hasActiveFilter || !snapshot.enabled) {
                TextButton(
                    text = if (filter.hasActiveFilter) "调整筛选" else "打开设置菜单",
                    onClick = if (filter.hasActiveFilter) onOpenFilter else onOpenMenu,
                    insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

/**
 * 单条记录卡片。
 *
 * 首行是应用名与状态（右对齐），随后是标签行、正文预览、收发对象与设备；
 * 时间放在设备行末尾，避免和状态争抢首行的视觉位置。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryEntryCard(
    entry: NotifyHistoryEntry,
    hideContent: Boolean,
    appLabels: Map<String, String>,
    iconRevision: Int,
    onClick: () -> Unit
) {
    val appDisplay = entry.displayAppName(appLabels)
    val timeSource = effectiveTimeMs(entry)
    val timeText = remember(timeSource) { historyTimestamp(timeSource) }
    val isOutgoing = entry.direction == NotifyHistoryStore.DIR_OUTGOING
    val statusTone = statusToneOf(entry)
    val statusColor = AppStatusColors.statusTextColor(statusTone, LocalAppDarkMode.current)
    val cardReason = cardReasonSummary(entry)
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
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HistoryAppAvatar(
                packageName = entry.packageName,
                appDisplay = appDisplay,
                iconRevision = iconRevision,
                modifier = Modifier.align(Alignment.Top)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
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
                    val statusDisplay = if (entry.status == NotifyHistoryStore.STATUS_DEBUG) {
                        statusLabelOf(entry)
                    } else {
                        statusLabelOf(entry) + (if (isOutgoing) " ↑" else " ↓")
                    }
                    Text(
                        text = statusDisplay,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = statusColor,
                        maxLines = 1
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    StatusBadge(text = channelLabelOf(entry), tone = BadgeTone.NEUTRAL)
                    val kindLabel = kindLabelOf(entry)
                    if (kindLabel.isNotEmpty()) {
                        StatusBadge(
                            text = kindLabel,
                            tone = if (kindLabel == "超级岛") BadgeTone.PRIMARY else BadgeTone.SUCCESS
                        )
                    }
                    val transport = transportLabelOf(entry.transport)
                    if (transport.isNotEmpty()) {
                        StatusBadge(text = transport, tone = BadgeTone.NEUTRAL)
                    }
                    if (entry.repeatCount > 1) {
                        StatusBadge(text = "更新 ${entry.repeatCount} 次", tone = BadgeTone.NEUTRAL)
                    }
                }

                if (entry.title.isNotBlank() || entry.content.isNotBlank()) {
                    Text(
                        text = listOf(entry.title, entry.content)
                            .filter { it.isNotBlank() }
                            .joinToString(" · "),
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    // 正文为空有两种来源：当前开着隐私模式，或这条记录就是在隐私模式下写入的。
                    // 两种情况都要给一行占位，否则卡片会空一格，看不出是「被隐藏」还是「加载失败」。
                    Text(
                        text = if (hideContent) "（隐私模式已隐藏标题与正文）" else "（记录时已隐藏标题与正文）",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val peerDisplay = entry.peerName.ifBlank { entry.peerId.ifBlank { "未知设备" } }
                    Text(
                        text = "${if (isOutgoing) "发往" else "来自"}: $peerDisplay",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (timeText.isNotEmpty()) {
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(
                            text = timeText,
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 1
                        )
                    }
                }

                if (cardReason.isNotEmpty()) {
                    Text(
                        text = cardReason,
                        fontSize = 12.sp,
                        color = if (entry.status == NotifyHistoryStore.STATUS_FAILED) {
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

/** 统一的短提示：先关掉上一条，避免连续操作时提示排队。 */
private suspend fun SnackbarHostState.showTransient(message: String, durationMs: Long) {
    newestSnackbarData()?.dismiss()
    showSnackbar(
        message = message,
        withDismissAction = true,
        duration = SnackbarDuration.Custom(durationMs)
    )
}

private fun copyToClipboard(context: Context, label: String, payload: String): Boolean {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
    manager.setPrimaryClip(ClipData.newPlainText(label, payload))
    return true
}

/** 「另存为」在系统选择器不可用时的兜底：写进应用自己的外部目录并回显路径。 */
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryQuickFilterRow(
    filter: HistoryFilterState,
    focusIslandCount: Int,
    failedCount: Int,
    blockedCount: Int,
    skippedCount: Int,
    onFilterChange: (HistoryFilterState) -> Unit,
    onOpenFilter: () -> Unit
) {
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (filter.hasDialogFilter) {
            HistoryQuickChip(
                text = filter.summary,
                selected = true,
                onClick = onOpenFilter
            )
            HistoryQuickChip(
                text = "× 重置筛选",
                selected = false,
                onClick = { onFilterChange(filter.clearDialogFilters()) }
            )
        } else {
            if (focusIslandCount > 0) {
                HistoryQuickChip(
                    text = "超级岛 $focusIslandCount",
                    selected = false,
                    onClick = { onFilterChange(filter.copy(kind = HistoryKindFilter.FOCUS_ISLAND)) }
                )
            }
            if (failedCount > 0) {
                HistoryQuickChip(
                    text = "失败 $failedCount",
                    selected = false,
                    isError = true,
                    onClick = { onFilterChange(filter.copy(status = HistoryStatusFilter.FAILED)) }
                )
            }
            if (blockedCount > 0) {
                HistoryQuickChip(
                    text = "已拦截 $blockedCount",
                    selected = false,
                    onClick = { onFilterChange(filter.copy(status = HistoryStatusFilter.BLOCKED)) }
                )
            }
            if (skippedCount > 0) {
                HistoryQuickChip(
                    text = "已跳过 $skippedCount",
                    selected = false,
                    onClick = { onFilterChange(filter.copy(status = HistoryStatusFilter.SKIPPED)) }
                )
            }
        }
    }
}

@Composable
private fun HistoryQuickChip(
    text: String,
    selected: Boolean,
    isError: Boolean = false,
    onClick: () -> Unit
) {
    val bgColor = when {
        selected -> MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
        isError -> MiuixTheme.colorScheme.errorContainer
        else -> MiuixTheme.colorScheme.secondaryContainer
    }
    val textColor = when {
        selected -> MiuixTheme.colorScheme.primary
        isError -> MiuixTheme.colorScheme.onErrorContainer
        else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private val sHistoryIconCache = LruCache<String, ImageBitmap>(128)
private val sHistoryMissingIcons = Collections.synchronizedSet(HashSet<String>())
private val sRemoteIconFetchedPkgs = Collections.synchronizedSet(HashSet<String>())

private data class AvatarPalette(
    val lightBg: Color,
    val lightFg: Color,
    val darkBg: Color,
    val darkFg: Color
)

private val HISTORY_AVATAR_PALETTES = listOf(
    AvatarPalette(Color(0xFFE5F0FF), Color(0xFF1D6FE3), Color(0xFF1A2D4A), Color(0xFF7CB2FF)),
    AvatarPalette(Color(0xFFE2F6EA), Color(0xFF1B8A49), Color(0xFF173624), Color(0xFF6FE39A)),
    AvatarPalette(Color(0xFFFFEFE0), Color(0xFFC8640A), Color(0xFF3E2614), Color(0xFFFFB26B)),
    AvatarPalette(Color(0xFFF3E8FF), Color(0xFF7E3AF2), Color(0xFF2D1E47), Color(0xFFC49BFF)),
    AvatarPalette(Color(0xFFE0F7FA), Color(0xFF0B8793), Color(0xFF14353A), Color(0xFF67D7E3)),
    AvatarPalette(Color(0xFFFCE8EE), Color(0xFFC62F62), Color(0xFF3E1C29), Color(0xFFFF88B0)),
    AvatarPalette(Color(0xFFFFF5D6), Color(0xFFA66F00), Color(0xFF3B2E12), Color(0xFFFFD166)),
    AvatarPalette(Color(0xFFE8EAF6), Color(0xFF3F51B5), Color(0xFF1F2442), Color(0xFF9FA8DA))
)

private fun historyDiskIconFile(context: Context, packageName: String): File? {
    if (packageName.isBlank()) return null
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(packageName.trim().toByteArray(Charsets.UTF_8))
    val hex = digest.take(12).joinToString("") { "%02x".format(Locale.US, it) }
    val dir = File(context.cacheDir, "mmf_history_icons")
    return File(dir, "$hex.b64")
}

private fun decodeBase64ImageBitmap(b64: String): ImageBitmap? = runCatching {
    val bytes = Base64.decode(b64, Base64.DEFAULT)
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
}.getOrNull()

private fun readHistoryDiskIcon(context: Context, packageName: String): ImageBitmap? = runCatching {
    val f = historyDiskIconFile(context, packageName) ?: return@runCatching null
    if (!f.exists() || f.length() <= 0L) return@runCatching null
    decodeBase64ImageBitmap(f.readText().trim())
}.getOrNull()

private fun writeHistoryDiskIcon(context: Context, packageName: String, b64: String) {
    runCatching {
        val f = historyDiskIconFile(context, packageName) ?: return
        f.parentFile?.mkdirs()
        f.writeText(b64)
    }
}

@Composable
private fun HistoryAppAvatar(
    packageName: String,
    appDisplay: String,
    iconRevision: Int = 0,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isDark = LocalAppDarkMode.current
    val sizePx = with(LocalDensity.current) { 36.dp.roundToPx().coerceAtLeast(48) }
    val initialIcon = remember(packageName, iconRevision) {
        if (packageName.isNotBlank()) sHistoryIconCache.get(packageName) else null
    }
    val icon by produceState(initialValue = initialIcon, key1 = packageName, key2 = iconRevision) {
        if (packageName.isBlank()) return@produceState
        val memHit = sHistoryIconCache.get(packageName)
        if (memHit != null) {
            value = memHit
            return@produceState
        }
        if (sHistoryMissingIcons.contains(packageName)) {
            return@produceState
        }
        val loaded = withContext(Dispatchers.IO) {
            readHistoryDiskIcon(context, packageName) ?: runCatching {
                val drawable = context.packageManager.getApplicationIcon(packageName)
                val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                drawable.setBounds(0, 0, sizePx, sizePx)
                drawable.draw(canvas)
                bmp.asImageBitmap()
            }.getOrNull()
        }
        if (loaded != null) {
            sHistoryIconCache.put(packageName, loaded)
            value = loaded
        } else {
            sHistoryMissingIcons.add(packageName)
        }
    }

    val currentIcon = icon
    if (currentIcon != null) {
        Image(
            bitmap = currentIcon,
            contentDescription = null,
            modifier = modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
        )
    } else {
        val seed = (packageName.ifBlank { appDisplay }.hashCode() and 0x7fffffff)
        val palette = HISTORY_AVATAR_PALETTES[seed % HISTORY_AVATAR_PALETTES.size]
        val bg = if (isDark) palette.darkBg else palette.lightBg
        val fg = if (isDark) palette.darkFg else palette.lightFg
        val trimmed = appDisplay.trim()
        val hasReadableName = trimmed.isNotEmpty() && trimmed != packageName && trimmed != "系统通知"
        Box(
            modifier = modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(bg),
            contentAlignment = Alignment.Center
        ) {
            if (hasReadableName) {
                Text(
                    text = trimmed.first().uppercaseChar().toString(),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = fg
                )
            } else {
                Icon(
                    imageVector = AppSymbols.Notifications,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
