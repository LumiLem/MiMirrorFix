package com.xiaomi.mirror.fix.ui

import android.app.Activity
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.xiaomi.mirror.fix.bridge.BridgeProtocol
import com.xiaomi.mirror.fix.bridge.FeatureConfig
import com.xiaomi.mirror.fix.ui.components.AppSymbols
import com.xiaomi.mirror.fix.ui.layout.AdaptiveBottomNavigation
import com.xiaomi.mirror.fix.ui.layout.LocalAppPageInsets
import com.xiaomi.mirror.fix.ui.layout.LocalIsWideScreen
import com.xiaomi.mirror.fix.ui.layout.LocalTopAppBarCenterObstructionStart
import com.xiaomi.mirror.fix.ui.layout.LocalTopAppBarTitleAlpha
import com.xiaomi.mirror.fix.ui.layout.isInMultiWindowMode
import com.xiaomi.mirror.fix.ui.layout.rememberAppPageInsets
import com.xiaomi.mirror.fix.ui.layout.rememberWindowMetrics
import com.xiaomi.mirror.fix.ui.navigation.PredictiveNavDisplay
import com.xiaomi.mirror.fix.ui.notifications.NotificationHistoryScreen
import com.xiaomi.mirror.fix.ui.notifications.NotificationsTab
import com.xiaomi.mirror.fix.ui.theme.AppearanceSettingsScreen
import com.xiaomi.mirror.fix.ui.theme.LocalOverlayBackdrop
import com.xiaomi.mirror.fix.ui.theme.MiMirrorFixTheme
import com.xiaomi.mirror.fix.ui.theme.NavigationBarStyle
import com.xiaomi.mirror.fix.ui.theme.isInDarkTheme
import com.xiaomi.mirror.fix.ui.theme.rememberBlurBackdrop
import com.xiaomi.mirror.fix.ui.update.AboutScreen
import com.xiaomi.mirror.fix.ui.update.AppUpdateChecker
import com.xiaomi.mirror.fix.ui.update.UpdateDialogHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.basic.NavigationRail
import top.yukonga.miuix.kmp.basic.NavigationRailItem
import top.yukonga.miuix.kmp.basic.NavigationRailValue
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SnackbarDuration
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.rememberNavigationRailState
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassNavigationRail
import top.yukonga.miuix.kmp.glass.GlassNavigationRailDefaults
import top.yukonga.miuix.kmp.glass.rememberGlassNavigationRailState
import top.yukonga.miuix.kmp.nav.core.NavBackStack
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PagerGestureNestedScrollConnection
import top.yukonga.miuix.kmp.utils.PagerInterceptionMode
import top.yukonga.miuix.kmp.utils.PagerNavigationSpringSpec
import top.yukonga.miuix.kmp.utils.pagerGestureOverride
import top.yukonga.miuix.kmp.utils.springAnimateToPage

class MainActivity : ComponentActivity() {

    private var resumeTick by mutableIntStateOf(0)
    private var pendingTab by mutableIntStateOf(0)
    private var pendingTabTick by mutableIntStateOf(0)
    private var hasPaused = false

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val requestedTab = intent.getIntExtra(BridgeProtocol.ACTION_EXTRA_INITIAL_TAB, -1)
        if (requestedTab in 0..2) {
            pendingTab = requestedTab
            pendingTabTick += 1
        }
    }

    override fun onPause() {
        super.onPause()
        hasPaused = true
    }

    override fun onResume() {
        super.onResume()
        if (hasPaused) {
            hasPaused = false
            resumeTick += 1
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val initialTab = (intent?.getIntExtra(BridgeProtocol.ACTION_EXTRA_INITIAL_TAB, 0) ?: 0).coerceIn(0, 2)
        pendingTab = initialTab
        val viewModel = ViewModelProvider(
            this,
            ControlCenterViewModel.Factory(applicationContext)
        )[ControlCenterViewModel::class.java]

        setContent {
            MiMirrorFixTheme(appearance = viewModel.appearance) {
                val useDarkSystemBars = isInDarkTheme()
                LaunchedEffect(useDarkSystemBars) {
                    val barStyle = if (useDarkSystemBars) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    }
                    enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
                }

                ControlCenterApp(
                    viewModel = viewModel,
                    modulePackageName = packageName,
                    initialTab = initialTab,
                    pendingTab = pendingTab,
                    pendingTabTick = pendingTabTick,
                    resumeTick = resumeTick
                )
            }
        }
    }
}

private sealed interface AppRoute : NavKey {
    data object Main : AppRoute
    data object History : AppRoute
    data object Appearance : AppRoute
    data object About : AppRoute
}

private fun AppRoute.routeKey(): String = when (this) {
    AppRoute.Main -> "main"
    AppRoute.History -> "history"
    AppRoute.Appearance -> "appearance"
    AppRoute.About -> "about"
}

private fun routeFromKey(key: String): AppRoute = when (key) {
    "history" -> AppRoute.History
    "appearance" -> AppRoute.Appearance
    "about" -> AppRoute.About
    else -> AppRoute.Main
}

@Composable
private fun ControlCenterApp(
    viewModel: ControlCenterViewModel,
    modulePackageName: String,
    initialTab: Int,
    pendingTab: Int,
    pendingTabTick: Int,
    resumeTick: Int
) {
    val scope = rememberCoroutineScope()
    val localContext = LocalContext.current
    val activity = localContext as? Activity
    val pagerState = rememberPagerState(initialPage = initialTab, pageCount = { 3 })
    val metrics = rememberWindowMetrics()
    val snackbarHostState = remember { SnackbarHostState() }
    val appearance = viewModel.appearance

    val historyAppLabels = remember(viewModel.installedApps) {
        PresetAppCatalog.buildAppLabelMap(viewModel.installedApps)
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val payload = viewModel.buildBackupJson()
                    localContext.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(payload.toByteArray(Charsets.UTF_8))
                        stream.flush()
                    } ?: error("无法打开输出流")
                }.isSuccess
            }
            viewModel.showStatus(
                if (saved) "已导出配置备份" else "导出失败：无法写入所选文件",
                longDuration = !saved
            )
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    localContext.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                        it.readText()
                    }
                }.getOrNull()
            }
            if (raw == null) {
                viewModel.showStatus("读取备份文件失败", longDuration = true)
            } else {
                viewModel.parseImportedBackup(raw)
            }
        }
    }

    val backStack: NavBackStack = rememberSaveable(
        saver = listSaver(
            save = { stack -> stack.map { (it as? AppRoute)?.routeKey() ?: "main" } },
            restore = { saved ->
                val keys = saved.map { routeFromKey(it) }
                if (keys.isEmpty()) navBackStackOf(AppRoute.Main) else navBackStackOf(*keys.toTypedArray())
            }
        )
    ) {
        navBackStackOf(AppRoute.Main)
    }

    fun pushRoute(route: AppRoute) {
        if (route !in backStack) {
            backStack.add(route)
        }
    }

    fun popRoute() {
        if (backStack.size > 1) {
            backStack.removeLastOrNull()
        }
    }

    fun openExternalUrl(rawUrl: String) {
        try {
            val uri = Uri.parse(rawUrl)
            val scheme = uri.scheme?.lowercase()
            if (scheme != "https" && scheme != "http") {
                viewModel.showStatus("不支持的链接格式", longDuration = true)
                return
            }
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            (activity ?: localContext.applicationContext).startActivity(intent)
        } catch (t: Throwable) {
            viewModel.showStatus("无法打开浏览器: ${t.message ?: "请检查系统浏览器设置"}", longDuration = true)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.statusEvents.collect { event ->
            snackbarHostState.newestSnackbarData()?.dismiss()
            snackbarHostState.showSnackbar(
                message = event.message,
                withDismissAction = true,
                duration = if (event.longDuration) SnackbarDuration.Custom(5500L) else SnackbarDuration.Custom(3000L)
            )
        }
    }

    LaunchedEffect(Unit) {
        viewModel.ensureInitialLoad()
    }

    LaunchedEffect(resumeTick) {
        if (resumeTick > 0) {
            viewModel.refreshAll()
            if (backStack.lastOrNull() == AppRoute.History) {
                viewModel.refreshHistory(silent = true)
            }
        }
    }

    val isPagerBackEnabled by remember {
        derivedStateOf {
            backStack.size == 1 && backStack.lastOrNull() == AppRoute.Main && pagerState.currentPage != 0
        }
    }
    val backState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = backState,
        isBackEnabled = appearance.predictiveBackEnabled && isPagerBackEnabled,
        onBackCompleted = {
            scope.launch { pagerState.springAnimateToPage(0) }
        }
    )
    BackHandler(enabled = !appearance.predictiveBackEnabled && isPagerBackEnabled) {
        scope.launch { pagerState.springAnimateToPage(0) }
    }

    val navItems = remember {
        listOf(
            NavigationItem("跨设备通知", AppSymbols.Notifications),
            NavigationItem("设备互联", AppSymbols.Interconnect),
            NavigationItem("设置", AppSymbols.ModuleSettings)
        )
    }
    val glassNavItems = remember(navItems) {
        navItems.map { GlassNavigationItem(icon = it.icon, label = it.label) }
    }

    val useGlassRail = metrics.isWideScreen &&
        appearance.glassEffectsEnabled &&
        appearance.barStyle == NavigationBarStyle.OS4_GLASS
    val railExpanded = viewModel.savedRailExpanded ?: metrics.expandRail
    val currentRailExpanded by rememberUpdatedState(railExpanded)
    val glassRailState = rememberGlassNavigationRailState(initialExpanded = railExpanded)
    val classicRailState = rememberNavigationRailState(
        initialValue = if (railExpanded) NavigationRailValue.Expanded else NavigationRailValue.Collapsed
    )
    LaunchedEffect(railExpanded) {
        if (glassRailState.expanded != railExpanded) {
            glassRailState.expanded = railExpanded
        }
        if (classicRailState.isExpanded != railExpanded) {
            if (railExpanded) classicRailState.expand() else classicRailState.collapse()
        }
    }
    LaunchedEffect(glassRailState) {
        var lastSeen = glassRailState.expanded
        snapshotFlow { glassRailState.expanded }.collect { current ->
            if (current != lastSeen) {
                lastSeen = current
                if (current != currentRailExpanded) {
                    viewModel.updateRailExpanded(current)
                }
            }
        }
    }
    LaunchedEffect(classicRailState) {
        var lastSeen = classicRailState.isExpanded
        snapshotFlow { classicRailState.isExpanded }.collect { current ->
            if (current != lastSeen) {
                lastSeen = current
                if (current != currentRailExpanded) {
                    viewModel.updateRailExpanded(current)
                }
            }
        }
    }

    val pageInsets = rememberAppPageInsets(
        startAlreadyReserved = metrics.isWideScreen && !useGlassRail,
        overlayStart = {
            if (useGlassRail) {
                (GlassNavigationRailDefaults.Margin + GlassNavigationRailDefaults.ExpandedWidth) * glassRailState.progress
            } else {
                0.dp
            }
        }
    )
    val centerObstructionStart: () -> Dp = remember(useGlassRail, glassRailState) {
        if (useGlassRail) {
            {
                if (!glassRailState.expanded && glassRailState.collapsedWidth > 0.dp) {
                    glassRailState.collapsedStart
                } else {
                    Dp.Unspecified
                }
            }
        } else {
            { Dp.Unspecified }
        }
    }

    val overlayBackdrop = rememberBlurBackdrop(appearance.glassEffectsEnabled)
    val railOrBottomBackdrop = rememberBlurBackdrop(appearance.glassEffectsEnabled)

    val selectTab: (Int) -> Unit = { idx ->
        if (idx in 0..2 && idx != pagerState.currentPage) {
            scope.launch {
                if (useGlassRail && glassRailState.expanded) {
                    pagerState.scrollToPage(idx)
                } else {
                    pagerState.springAnimateToPage(idx)
                }
            }
        }
    }

    LaunchedEffect(pendingTabTick) {
        if (pendingTabTick > 0) {
            selectTab(pendingTab)
            viewModel.refreshAll()
        }
    }

    val renderPager: @Composable (PaddingValues) -> Unit = { contentOuterPadding ->
        val flingBehavior = PagerDefaults.flingBehavior(
            state = pagerState,
            snapAnimationSpec = PagerNavigationSpringSpec
        )
        val nativeConnection = PagerDefaults.pageNestedScrollConnection(pagerState, Orientation.Horizontal)
        val isCrossAxisGesture = appearance.pagerInterceptionMode == PagerInterceptionMode.CrossAxis
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxSize()
                .pagerGestureOverride(
                    pagerState = pagerState,
                    flingBehavior = flingBehavior,
                    mode = appearance.pagerInterceptionMode,
                    enabled = appearance.pageUserScrollEnabled
                ),
            userScrollEnabled = appearance.pageUserScrollEnabled && !isCrossAxisGesture,
            pageNestedScrollConnection = if (isCrossAxisGesture) {
                PagerGestureNestedScrollConnection
            } else {
                nativeConnection
            },
            flingBehavior = flingBehavior,
            verticalAlignment = Alignment.Top,
            beyondViewportPageCount = 1
        ) { page ->
            val featureStates = viewModel.featureStates
            when (page) {
                0 -> NotificationsTab(
                    outerPadding = contentOuterPadding,
                    vaStatus = viewModel.vaStatus,
                    milinkStatus = viewModel.milinkStatus,
                    mirrorStatus = viewModel.mirrorStatus,
                    nativeNotifyState = viewModel.nativeNotifyState,
                    remoteAppCatalogs = viewModel.remoteAppCatalogs,
                    devices = viewModel.remoteDevices,
                    rules = viewModel.forwardRules,
                    installedApps = viewModel.installedApps,
                    solutionMode = viewModel.solutionMode,
                    mirrorInstalled = viewModel.mirrorInstalled,
                    scopeManagementSupported = viewModel.scopeManagementSupported,
                    grantedScopes = viewModel.grantedScopes,
                    onRequestScope = { pkgs -> viewModel.requestScopes(pkgs) },
                    onChangeSolutionMode = { mode -> viewModel.changeSolutionMode(mode) },
                    throttleBurstProgress = featureStates[FeatureConfig.KEY_THROTTLE_BURST_PROGRESS]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_THROTTLE_BURST_PROGRESS),
                    onToggleThrottleBurstProgress = { enabled ->
                        viewModel.toggleFeature(FeatureConfig.KEY_THROTTLE_BURST_PROGRESS, enabled)
                    },
                    bypassLockScreen = featureStates[FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN),
                    onToggleBypassLockScreen = { enabled ->
                        viewModel.toggleFeature(FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN, enabled)
                    },
                    bypassLockScreenFocus = featureStates[FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN_FOCUS]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN_FOCUS),
                    onToggleBypassLockScreenFocus = { enabled ->
                        viewModel.toggleFeature(FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN_FOCUS, enabled)
                    },
                    syncFocusIsland = featureStates[FeatureConfig.KEY_FORWARD_FOCUS_ISLAND]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_FORWARD_FOCUS_ISLAND),
                    onToggleSyncFocusIsland = { enabled ->
                        viewModel.toggleFeature(FeatureConfig.KEY_FORWARD_FOCUS_ISLAND, enabled)
                    },
                    bypassDesktopFilter = featureStates[FeatureConfig.KEY_BYPASS_VA_DESKTOP_FILTER]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_BYPASS_VA_DESKTOP_FILTER),
                    onToggleBypassDesktopFilter = { enabled ->
                        viewModel.toggleFeature(FeatureConfig.KEY_BYPASS_VA_DESKTOP_FILTER, enabled)
                    },
                    focusSystemUiEnhanced = featureStates[FeatureConfig.KEY_FOCUS_SYSTEMUI_ENHANCED]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_FOCUS_SYSTEMUI_ENHANCED),
                    onToggleFocusSystemUiEnhanced = { enabled ->
                        viewModel.toggleFocusSystemUiEnhanced(enabled)
                    },
                    unlockPadNativeNotify = featureStates[FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY),
                    onToggleUnlockPadNativeNotify = { enabled ->
                        viewModel.toggleUnlockPadNativeNotify(enabled)
                    },
                    nativeBypassLockScreen = featureStates[FeatureConfig.KEY_NATIVE_NOTIFY_BYPASS_LOCKSCREEN]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_NATIVE_NOTIFY_BYPASS_LOCKSCREEN),
                    onToggleNativeBypassLockScreen = { enabled ->
                        viewModel.toggleFeature(FeatureConfig.KEY_NATIVE_NOTIFY_BYPASS_LOCKSCREEN, enabled)
                    },
                    nativeAllApps = featureStates[FeatureConfig.KEY_NATIVE_NOTIFY_ALL_APPS]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_NATIVE_NOTIFY_ALL_APPS),
                    onToggleNativeAllApps = { enabled ->
                        viewModel.toggleFeature(FeatureConfig.KEY_NATIVE_NOTIFY_ALL_APPS, enabled)
                    },
                    nativeBidirectional = featureStates[FeatureConfig.KEY_NATIVE_NOTIFY_BIDIRECTIONAL]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_NATIVE_NOTIFY_BIDIRECTIONAL),
                    onToggleNativeBidirectional = { enabled ->
                        viewModel.toggleNativeBidirectional(enabled)
                    },
                    onTogglePadReceiveState = { enabled ->
                        viewModel.togglePadReceiveState(enabled)
                    },
                    onStartNativeDiscovery = { viewModel.startNativeDiscovery() },
                    onOpenNativeNotificationSettings = { viewModel.openNativeNotificationSettings(activity) },
                    onFetchRemoteApps = { deviceId, forceRefresh ->
                        viewModel.fetchRemoteApps(deviceId, forceRefresh)
                    },
                    onSaveNativeSubscription = { deviceId, packages ->
                        viewModel.saveNativeSubscription(deviceId, packages)
                    },
                    onSetNativeDeviceSwitch = { feature, deviceId, enabled ->
                        viewModel.setNativeDeviceSwitch(feature, deviceId, enabled)
                    },
                    onRemoveNativeSubscription = { feature, deviceId ->
                        viewModel.removeNativeSubscription(feature, deviceId)
                    },
                    onRefresh = { viewModel.refreshAll() },
                    onRefreshVoiceAssistDevices = { viewModel.refreshVoiceAssistDevices() },
                    onGrantNls = { viewModel.grantNls() },
                    onOpenNlsSettings = { viewModel.client.openSystemNotificationListenerSettings() },
                    onToggleLegacyShareNotification = { newVal -> viewModel.toggleLegacyShareNotification(newVal) },
                    onUpsertRule = { target, oldRuleId, draft ->
                        viewModel.upsertRule(target, oldRuleId, draft)
                    },
                    onDeleteRule = { rule -> viewModel.deleteRule(rule) },
                    onClearRules = { viewModel.clearRules() },
                    onSaveIncomingBlockedPackages = { packages -> viewModel.saveIncomingBlockedPackages(packages) },
                    onOpenAppDetails = { pkg -> viewModel.client.openAppDetailsSettings(pkg) },
                    onOpenHistory = {
                        pushRoute(AppRoute.History)
                        viewModel.refreshHistory()
                    }
                )

                1 -> InterconnectTab(
                    outerPadding = contentOuterPadding,
                    milinkStatus = viewModel.milinkStatus,
                    milinkDeleteEnabled = featureStates[FeatureConfig.KEY_FIX_MILINK_DELETE_DEVICE]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_FIX_MILINK_DELETE_DEVICE),
                    scopeManagementSupported = viewModel.scopeManagementSupported,
                    grantedScopes = viewModel.grantedScopes,
                    onToggleMilinkDelete = { enabled ->
                        viewModel.toggleFeature(FeatureConfig.KEY_FIX_MILINK_DELETE_DEVICE, enabled)
                    },
                    onRefresh = { viewModel.refreshAll() },
                    onRequestScope = { pkgs -> viewModel.requestScopes(pkgs) },
                    onToggleConnectivity = { key, newVal, forceSecure ->
                        viewModel.toggleConnectivity(key, newVal, forceSecure)
                    },
                    onToggleCast = { key, newVal -> viewModel.toggleCast(key, newVal) },
                    onSetDesktopPosition = { pos -> viewModel.setDesktopPosition(pos) },
                    onRunAdvancedHandler = { handler, payload, onResult ->
                        viewModel.runAdvancedHandler(handler, payload, onResult)
                    },
                    onToggleFeatureDevice = { feature, deviceId, newEnabled ->
                        viewModel.toggleFeatureDevice(feature, deviceId, newEnabled)
                    },
                    onQueryFeatureDevice = { feature, deviceId, onResult ->
                        viewModel.queryFeatureDevice(feature, deviceId, onResult)
                    },
                    onDeleteAllowedDevice = { feature, deviceId ->
                        viewModel.deleteAllowedDevice(feature, deviceId)
                    },
                    onOpenMilinkSettings = { viewModel.openMilinkSettings(activity) },
                    onOpenMilinkAppDetails = {
                        viewModel.client.openAppDetailsSettings(BridgeProtocol.MILINK_PACKAGE)
                    }
                )

                else -> ModuleTab(
                    outerPadding = contentOuterPadding,
                    modulePackageName = modulePackageName,
                    moduleVersionLabel = viewModel.moduleVersionLabel,
                    vaStatus = viewModel.vaStatus,
                    milinkStatus = viewModel.milinkStatus,
                    mirrorStatus = viewModel.mirrorStatus,
                    nativeNotifyState = viewModel.nativeNotifyState,
                    solutionMode = viewModel.solutionMode,
                    remoteDevices = viewModel.remoteDevices,
                    rules = viewModel.forwardRules,
                    vaInstalled = viewModel.vaInstalled,
                    milinkInstalled = viewModel.milinkInstalled,
                    mirrorInstalled = viewModel.mirrorInstalled,
                    phraseInstalled = viewModel.phraseInstalled,
                    enabledThirdPartyImes = viewModel.enabledThirdPartyImes,
                    launcherVisible = viewModel.launcherVisible,
                    featureStates = featureStates,
                    isInitializing = viewModel.serviceBindingPending || !viewModel.initialProbeDone,
                    scopeManagementSupported = viewModel.scopeManagementSupported,
                    grantedScopes = viewModel.grantedScopes,
                    hasAvailableUpdate = viewModel.latestAvailableUpdate != null,
                    onOpenAppearance = { pushRoute(AppRoute.Appearance) },
                    onOpenBackupRestore = { viewModel.showBackupMenuDialog = true },
                    onOpenAbout = { pushRoute(AppRoute.About) },
                    onToggleFeature = { key, enabled -> viewModel.toggleFeature(key, enabled) },
                    onToggleLauncherIcon = { visible -> viewModel.toggleLauncherIcon(visible) },
                    onSwitchTab = { tab -> selectTab(tab) },
                    onRefreshAll = { viewModel.refreshAll() },
                    onRequestScope = { pkgs -> viewModel.requestScopes(pkgs) },
                    onOpenAppDetails = { pkg -> viewModel.client.openAppDetailsSettings(pkg) }
                )
            }
        }
    }

    CompositionLocalProvider(
        LocalIsWideScreen provides metrics.isWideScreen,
        LocalAppPageInsets provides pageInsets,
        LocalTopAppBarTitleAlpha provides { 1f },
        LocalTopAppBarCenterObstructionStart provides centerObstructionStart,
        LocalOverlayBackdrop provides overlayBackdrop
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MiuixTheme.colorScheme.surface,
            contentWindowInsets = WindowInsets(0)
        ) {
            val swipeDismiss = if (appearance.swipeDismissEnabled) {
                if (LocalLayoutDirection.current == LayoutDirection.Rtl) {
                    NavSwipeDirection.RightToLeft
                } else {
                    NavSwipeDirection.LeftToRight
                }
            } else {
                NavSwipeDirection.None
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (overlayBackdrop != null) Modifier.layerBackdrop(overlayBackdrop) else Modifier)
            ) {
                PredictiveNavDisplay(
                    backStack = backStack,
                    predictiveBackEnabled = appearance.predictiveBackEnabled,
                    transitionStyle = appearance.navigationTransitionStyle,
                    isWideScreen = metrics.isWideScreen,
                    isInMultiWindow = isInMultiWindowMode(),
                    isDark = isInDarkTheme(),
                    onBack = { popRoute() }
                ) {
                    entry<AppRoute.Main>(swipeDismiss = NavSwipeDirection.None) {
                        if (metrics.isWideScreen) {
                            Row(modifier = Modifier.fillMaxSize()) {
                                if (!useGlassRail) {
                                    NavigationRail(
                                        modifier = Modifier
                                            .background(MiuixTheme.colorScheme.surface)
                                            .windowInsetsPadding(pageInsets.windowInsets.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)),
                                        defaultWindowInsetsPadding = false,
                                        state = classicRailState
                                    ) {
                                        navItems.forEachIndexed { index, item ->
                                            NavigationRailItem(
                                                selected = pagerState.currentPage == index,
                                                onClick = { selectTab(index) },
                                                icon = item.icon,
                                                label = item.label
                                            )
                                        }
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .then(
                                            if (!useGlassRail) {
                                                Modifier.consumeWindowInsets(
                                                    pageInsets.windowInsets.only(WindowInsetsSides.Start)
                                                )
                                            } else {
                                                Modifier.background(MiuixTheme.colorScheme.surface)
                                            }
                                        )
                                        .clipToBounds()
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .then(if (railOrBottomBackdrop != null) Modifier.layerBackdrop(railOrBottomBackdrop) else Modifier)
                                    ) {
                                        renderPager(pageInsets.safeInsets.asPaddingValues())
                                    }
                                    if (useGlassRail) {
                                        GlassNavigationRail(
                                            items = glassNavItems,
                                            selectedIndex = pagerState.currentPage,
                                            onSelect = { idx ->
                                                if (idx < glassNavItems.size) {
                                                    selectTab(idx)
                                                }
                                            },
                                            backdrop = railOrBottomBackdrop,
                                            modifier = Modifier.windowInsetsPadding(pageInsets.windowInsets),
                                            state = glassRailState,
                                            defaultWindowInsetsPadding = false
                                        )
                                    }
                                    SnackbarHost(
                                        state = snackbarHostState,
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .windowInsetsPadding(pageInsets.contentInsets)
                                    )
                                }
                            }
                        } else {
                            Scaffold(
                                modifier = Modifier.fillMaxSize(),
                                containerColor = Color.Transparent,
                                contentWindowInsets = pageInsets.safeInsets,
                                popupHost = {},
                                snackbarHost = { SnackbarHost(state = snackbarHostState) },
                                bottomBar = {
                                    AdaptiveBottomNavigation(
                                        items = navItems,
                                        selectedIndex = pagerState.currentPage,
                                        onSelect = selectTab,
                                        backdrop = railOrBottomBackdrop
                                    )
                                }
                            ) { innerPadding ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .then(if (railOrBottomBackdrop != null) Modifier.layerBackdrop(railOrBottomBackdrop) else Modifier)
                                ) {
                                    renderPager(innerPadding)
                                }
                            }
                        }
                    }

                    entry<AppRoute.History>(swipeDismiss = swipeDismiss) {
                        val exportEnvSummary = remember(
                            viewModel.moduleVersionLabel,
                            viewModel.solutionMode,
                            viewModel.featureStates,
                            viewModel.forwardRules.size,
                            viewModel.historySnapshot.debugLog,
                            viewModel.vaStatus,
                            viewModel.milinkStatus,
                            viewModel.mirrorStatus
                        ) {
                            viewModel.buildExportEnvSummary()
                        }
                        NotificationHistoryScreen(
                            snapshot = viewModel.historySnapshot,
                            onBack = { popRoute() },
                            onRefresh = { viewModel.refreshHistory() },
                            onClear = { channel -> viewModel.clearHistory(channel) },
                            onDeleteEntry = { entry -> viewModel.deleteHistoryEntry(entry) },
                            onUpdateConfig = { newEnabled, newHideContent ->
                                viewModel.updateHistoryConfig(newEnabled, newHideContent)
                            },
                            onToggleDebugLog = { next -> viewModel.toggleHistoryDebugLog(next) },
                            onUpdateRetention = { policy -> viewModel.updateHistoryRetention(policy) },
                            exportEnvSummary = exportEnvSummary,
                            onSilentRefresh = { viewModel.refreshHistory(silent = true) },
                            blockedIncomingPackages = viewModel.vaStatus.blockedIncomingPackages.toSet(),
                            appLabels = historyAppLabels,
                            onToggleBlockIncomingPackage = { pkg, shouldBlock ->
                                viewModel.toggleBlockIncomingPackage(pkg, shouldBlock)
                            }
                        )
                    }

                    entry<AppRoute.Appearance>(swipeDismiss = swipeDismiss) {
                        AppearanceSettingsScreen(
                            appearance = appearance,
                            onUpdateAppearance = { updated -> viewModel.updateAppearance(updated) },
                            onBack = { popRoute() }
                        )
                    }

                    entry<AppRoute.About>(swipeDismiss = swipeDismiss) {
                        AboutScreen(
                            modulePackageName = modulePackageName,
                            moduleVersionLabel = viewModel.moduleVersionLabel,
                            frameworkSummary = viewModel.frameworkSummary,
                            updateChannel = viewModel.updateChannel,
                            autoCheckUpdate = viewModel.autoCheckUpdate,
                            isCheckingUpdate = viewModel.isCheckingUpdate,
                            updateStatusSummary = viewModel.updateStatusSummary,
                            onChangeUpdateChannel = { newChannel -> viewModel.changeUpdateChannel(newChannel) },
                            onToggleAutoCheckUpdate = { enabled -> viewModel.toggleAutoCheckUpdate(enabled) },
                            onCheckUpdate = { viewModel.checkForUpdate(manual = true) },
                            onOpenReleasesPage = { openExternalUrl(AppUpdateChecker.RELEASES_PAGE_URL) },
                            onBack = { popRoute() }
                        )
                    }
                }
            }
            UpdateDialogHost(
                state = viewModel.updateDialogState,
                onDismiss = { viewModel.dismissUpdateDialog() },
                onOpenUrl = { url -> openExternalUrl(url) }
            )
            ConfigBackupDialogHost(
                showMenu = viewModel.showBackupMenuDialog,
                pendingRestore = viewModel.pendingBackupRestore,
                vaAlive = viewModel.vaStatus.alive,
                isRestoring = viewModel.isRestoringBackup,
                onDismissMenu = { viewModel.showBackupMenuDialog = false },
                onExportClick = {
                    val fileName = "MiMirrorFix-backup-${
                        SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                    }.json"
                    runCatching { exportBackupLauncher.launch(fileName) }.onFailure {
                        viewModel.showStatus("无法打开系统文件选择器", longDuration = true)
                    }
                },
                onImportClick = {
                    runCatching {
                        importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    }.onFailure {
                        viewModel.showStatus("无法打开系统文件选择器", longDuration = true)
                    }
                },
                onDismissRestore = { viewModel.pendingBackupRestore = null },
                onConfirmRestore = { payload -> viewModel.restoreBackup(payload) }
            )
        }
    }
}
