package com.xiaomi.mirror.fix.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.xiaomi.mirror.fix.bridge.BridgeProtocol
import com.xiaomi.mirror.fix.bridge.FeatureConfig
import com.xiaomi.mirror.fix.bridge.MilinkNotificationHelper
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
import com.xiaomi.mirror.fix.ui.theme.DEFAULT_CUSTOM_SEED_ARGB
import com.xiaomi.mirror.fix.ui.theme.DEFAULT_DENSITY_SCALE
import com.xiaomi.mirror.fix.ui.theme.KEY_PREDICTIVE_BACK_ENABLED
import com.xiaomi.mirror.fix.ui.theme.LocalOverlayBackdrop
import com.xiaomi.mirror.fix.ui.theme.MiMirrorFixTheme
import com.xiaomi.mirror.fix.ui.theme.NavigationBarStyle
import com.xiaomi.mirror.fix.ui.theme.NavigationTransitionStyle
import com.xiaomi.mirror.fix.ui.theme.PaletteStyleOption
import com.xiaomi.mirror.fix.ui.theme.ThemeAccentPreset
import com.xiaomi.mirror.fix.ui.theme.ThemeBaseMode
import com.xiaomi.mirror.fix.ui.theme.UiAppearanceConfig
import com.xiaomi.mirror.fix.ui.theme.isInDarkTheme
import com.xiaomi.mirror.fix.ui.theme.normalizeDensityScale
import com.xiaomi.mirror.fix.ui.theme.rememberBlurBackdrop
import com.xiaomi.mirror.fix.ui.update.AboutScreen
import com.xiaomi.mirror.fix.ui.update.AppUpdateChecker
import com.xiaomi.mirror.fix.ui.update.UpdateChannel
import com.xiaomi.mirror.fix.ui.update.UpdateCheckResult
import com.xiaomi.mirror.fix.ui.update.UpdateDialogHost
import com.xiaomi.mirror.fix.ui.update.UpdateDialogState
import kotlinx.coroutines.launch
import org.json.JSONObject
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
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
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
        val client = BridgeClient(applicationContext)
        val prefs = getSharedPreferences("mimirror_ui_prefs", Context.MODE_PRIVATE)
        val legacyModeName = prefs.getString("color_scheme_mode", null)
        val legacyMode = legacyModeName?.let { runCatching { ColorSchemeMode.valueOf(it) }.getOrNull() }
        val initialBaseMode = if (prefs.contains("theme_base_mode")) {
            ThemeBaseMode.fromKey(prefs.getString("theme_base_mode", null))
        } else {
            when (legacyMode) {
                ColorSchemeMode.Light, ColorSchemeMode.MonetLight -> ThemeBaseMode.LIGHT
                ColorSchemeMode.Dark, ColorSchemeMode.MonetDark -> ThemeBaseMode.DARK
                else -> ThemeBaseMode.SYSTEM
            }
        }
        val initialMonetEnabled = if (prefs.contains("theme_monet_enabled")) {
            prefs.getBoolean("theme_monet_enabled", false)
        } else {
            false
        }
        val initialGestureMode = runCatching {
            PagerInterceptionMode.valueOf(
                prefs.getString("ui_pager_gesture_mode", PagerInterceptionMode.CrossAxis.name)
                    ?: PagerInterceptionMode.CrossAxis.name
            )
        }.getOrDefault(PagerInterceptionMode.CrossAxis)
        val initialAppearance = UiAppearanceConfig(
            baseMode = initialBaseMode,
            monetEnabled = initialMonetEnabled,
            accentPreset = ThemeAccentPreset.fromKey(prefs.getString("theme_accent_preset", null)),
            customSeedArgb = prefs.getLong("theme_custom_seed_argb", DEFAULT_CUSTOM_SEED_ARGB),
            paletteStyle = PaletteStyleOption.fromKey(prefs.getString("theme_palette_style", null)),
            useSpec2025 = prefs.getBoolean("theme_spec_2025", true),
            pureBlack = prefs.getBoolean("theme_pure_black", false),
            glassEffectsEnabled = prefs.getBoolean("ui_glass_enabled", true),
            barStyle = NavigationBarStyle.fromKey(prefs.getString("ui_bar_style", null)),
            squircleEnabled = prefs.getBoolean("ui_squircle_enabled", true),
            scrollEndHapticEnabled = prefs.getBoolean("ui_scroll_end_haptic", true),
            pageUserScrollEnabled = prefs.getBoolean("ui_page_user_scroll", true),
            predictiveBackEnabled = prefs.getBoolean(KEY_PREDICTIVE_BACK_ENABLED, true),
            navigationTransitionStyle = NavigationTransitionStyle.fromKey(prefs.getString("ui_nav_transition_style", null)),
            swipeDismissEnabled = prefs.getBoolean("ui_swipe_dismiss_enabled", true),
            pagerInterceptionMode = initialGestureMode,
            densityScale = normalizeDensityScale(prefs.getFloat("ui_density_scale", DEFAULT_DENSITY_SCALE))
        )
        val isPadDevice = MilinkNotificationHelper.isPadBuild()
        val localAppVersion = AppUpdateChecker.resolveLocalVersion(applicationContext)
        val initialUpdateChannel = UpdateChannel.fromKey(
            prefs.getString("update_channel", null),
            localAppVersion.isBeta
        )
        val initialAutoCheckUpdate = prefs.getBoolean("update_auto_check", true)
        val initialSolutionMode = NotificationSolutionMode.fromKey(
            prefs.getString("notification_solution_mode", null),
            isPadDevice
        )
        syncSolutionModeToConfig(applicationContext, initialSolutionMode)

        setContent {
            var appearance by remember { mutableStateOf(initialAppearance) }
            var solutionMode by remember { mutableStateOf(initialSolutionMode) }
            var updateChannel by remember { mutableStateOf(initialUpdateChannel) }
            var autoCheckUpdate by remember { mutableStateOf(initialAutoCheckUpdate) }
            var savedRailExpanded by remember {
                mutableStateOf(
                    if (prefs.contains("ui_rail_expanded")) {
                        prefs.getBoolean("ui_rail_expanded", false)
                    } else {
                        null
                    }
                )
            }

            MiMirrorFixTheme(appearance = appearance) {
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
                    client = client,
                    modulePackageName = packageName,
                    initialTab = initialTab,
                    pendingTab = pendingTab,
                    pendingTabTick = pendingTabTick,
                    resumeTick = resumeTick,
                    appearance = appearance,
                    onUpdateAppearance = { updated ->
                        val normalized = updated.copy(densityScale = normalizeDensityScale(updated.densityScale))
                        appearance = normalized
                        prefs.edit()
                            .putString("theme_base_mode", normalized.baseMode.key)
                            .putBoolean("theme_monet_enabled", normalized.monetEnabled)
                            .putString("theme_accent_preset", normalized.accentPreset.key)
                            .putLong("theme_custom_seed_argb", normalized.customSeedArgb)
                            .putString("color_scheme_mode", normalized.colorSchemeMode.name)
                            .putString("theme_palette_style", normalized.paletteStyle.key)
                            .putBoolean("theme_spec_2025", normalized.useSpec2025)
                            .putBoolean("theme_pure_black", normalized.pureBlack)
                            .putBoolean("ui_glass_enabled", normalized.glassEffectsEnabled)
                            .putString("ui_bar_style", normalized.barStyle.key)
                            .putBoolean("ui_squircle_enabled", normalized.squircleEnabled)
                            .putBoolean("ui_scroll_end_haptic", normalized.scrollEndHapticEnabled)
                            .putBoolean("ui_page_user_scroll", normalized.pageUserScrollEnabled)
                            .putBoolean(KEY_PREDICTIVE_BACK_ENABLED, normalized.predictiveBackEnabled)
                            .putString("ui_nav_transition_style", normalized.navigationTransitionStyle.key)
                            .putBoolean("ui_swipe_dismiss_enabled", normalized.swipeDismissEnabled)
                            .putString("ui_pager_gesture_mode", normalized.pagerInterceptionMode.name)
                            .putFloat("ui_density_scale", normalized.densityScale)
                            .apply()
                    },
                    savedRailExpanded = savedRailExpanded,
                    onUpdateRailExpanded = { expanded ->
                        savedRailExpanded = expanded
                        prefs.edit().putBoolean("ui_rail_expanded", expanded).apply()
                    },
                    solutionMode = solutionMode,
                    onChangeSolutionMode = { mode ->
                        solutionMode = mode
                        prefs.edit().putString("notification_solution_mode", mode.key).apply()
                        syncSolutionModeToConfig(applicationContext, mode)
                    },
                    updateChannel = updateChannel,
                    onChangeUpdateChannel = { channel ->
                        updateChannel = channel
                        prefs.edit().putString("update_channel", channel.key).apply()
                    },
                    autoCheckUpdate = autoCheckUpdate,
                    onToggleAutoCheckUpdate = { enabled ->
                        autoCheckUpdate = enabled
                        prefs.edit().putBoolean("update_auto_check", enabled).apply()
                    }
                )
            }
        }
    }

    private fun syncSolutionModeToConfig(context: Context, mode: NotificationSolutionMode) {
        FeatureConfig.uiPutBoolean(
            context,
            FeatureConfig.KEY_SOLUTION_VOICEASSIST_ENABLED,
            mode != NotificationSolutionMode.NATIVE_ONLY
        )
        FeatureConfig.uiPutBoolean(
            context,
            FeatureConfig.KEY_SOLUTION_NATIVE_ENABLED,
            mode != NotificationSolutionMode.VOICEASSIST_ONLY
        )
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
    client: BridgeClient,
    modulePackageName: String,
    initialTab: Int,
    pendingTab: Int,
    pendingTabTick: Int,
    resumeTick: Int,
    appearance: UiAppearanceConfig,
    onUpdateAppearance: (UiAppearanceConfig) -> Unit,
    savedRailExpanded: Boolean?,
    onUpdateRailExpanded: (Boolean) -> Unit,
    solutionMode: NotificationSolutionMode,
    onChangeSolutionMode: (NotificationSolutionMode) -> Unit,
    updateChannel: UpdateChannel,
    onChangeUpdateChannel: (UpdateChannel) -> Unit,
    autoCheckUpdate: Boolean,
    onToggleAutoCheckUpdate: (Boolean) -> Unit
) {
    val scope = rememberCoroutineScope()
    val localContext = LocalContext.current
    val appContext = localContext.applicationContext
    val activity = localContext as? Activity
    val uiPrefs = remember { appContext.getSharedPreferences("mimirror_ui_prefs", Context.MODE_PRIVATE) }
    val pagerState = rememberPagerState(initialPage = initialTab, pageCount = { 3 })
    val metrics = rememberWindowMetrics()

    var isRefreshing by remember { mutableStateOf(false) }
    var initialProbeDone by remember { mutableStateOf(false) }
    var milinkStatus by remember { mutableStateOf(MilinkStatusSnapshot()) }
    var nativeNotifyState by remember { mutableStateOf(NativeNotifyState()) }
    var remoteAppCatalogs by remember { mutableStateOf<Map<String, RemoteAppCatalogSnapshot>>(emptyMap()) }
    var vaStatus by remember { mutableStateOf(VoiceAssistStatus()) }
    var mirrorStatus by remember { mutableStateOf(MirrorStatus()) }
    var remoteDevices by remember { mutableStateOf(emptyList<RemoteDeviceInfo>()) }
    var forwardRules by remember { mutableStateOf(emptyList<ForwardRuleInfo>()) }
    var installedApps by remember { mutableStateOf(emptyList<InstalledAppInfo>()) }
    var launcherVisible by remember { mutableStateOf(client.isLauncherIconVisible()) }
    val snackbarHostState = remember { SnackbarHostState() }
    var featureStates by remember {
        mutableStateOf(
            FeatureConfig.ALL_KEYS.associateWith { key ->
                FeatureConfig.uiGetBoolean(appContext, key, FeatureConfig.getDefaultValue(key))
            }
        )
    }
    var frameworkSummary by remember { mutableStateOf(FeatureConfig.getUiFrameworkSummary()) }
    var scopeManagementSupported by remember { mutableStateOf(FeatureConfig.supportsUiScopeManagement()) }
    var serviceBindingPending by remember { mutableStateOf(FeatureConfig.isUiServiceBindingPending()) }
    var grantedScopes by remember { mutableStateOf(FeatureConfig.getUiGrantedScopes()) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var updateStatusSummary by remember { mutableStateOf("点击检查是否有新版本") }
    var updateDialogState by remember { mutableStateOf<UpdateDialogState?>(null) }
    var latestAvailableUpdate by remember { mutableStateOf<UpdateDialogState.Available?>(null) }
    var historySnapshot by remember { mutableStateOf(NotifyHistorySnapshot()) }
    // 历史卡片展示应用名而不是包名：记录里的 appName 缺失时用本机应用表兜底。
    val historyAppLabels = remember(installedApps) { PresetAppCatalog.buildAppLabelMap(installedApps) }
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

    val moduleVersionLabel = remember { client.getModuleVersionLabel() }
    val vaInstalled = remember { client.isPackageInstalled(BridgeProtocol.VOICEASSIST_PACKAGE) }
    val milinkInstalled = remember { client.isPackageInstalled(BridgeProtocol.MILINK_PACKAGE) }
    val mirrorInstalled = remember { client.isPackageInstalled(BridgeProtocol.MIRROR_PACKAGE) }

    fun syncUiStoreState() {
        frameworkSummary = FeatureConfig.getUiFrameworkSummary()
        scopeManagementSupported = FeatureConfig.supportsUiScopeManagement()
        serviceBindingPending = FeatureConfig.isUiServiceBindingPending()
        grantedScopes = FeatureConfig.getUiGrantedScopes()
    }

    DisposableEffect(Unit) {
        val listener = FeatureConfig.UiStateListener {
            syncUiStoreState()
        }
        FeatureConfig.addUiStateListener(listener)
        syncUiStoreState()
        onDispose { FeatureConfig.removeUiStateListener(listener) }
    }

    fun refreshAll() {
        if (isRefreshing) return
        scope.launch {
            isRefreshing = true
            try {
                syncUiStoreState()
                mirrorStatus = client.fetchMirrorStatus()
                milinkStatus = client.fetchMilinkSnapshot()
                val fetchedNative = client.fetchNativeNotifyState()
                nativeNotifyState = fetchedNative
                if (fetchedNative.remoteAppsCaches.isNotEmpty()) {
                    val merged = remoteAppCatalogs.toMutableMap()
                    fetchedNative.remoteAppsCaches.forEach { (devId, cachedSnap) ->
                        val prev = merged[devId]
                        if (prev == null || (prev.apps.isEmpty() && !prev.loading)) {
                            merged[devId] = cachedSnap
                        }
                    }
                    remoteAppCatalogs = merged
                }
                val (vs, pair) = client.fetchVoiceAssistState()
                vaStatus = vs
                remoteDevices = pair.first
                forwardRules = pair.second
                if (installedApps.isEmpty()) {
                    installedApps = client.loadInstalledApps()
                }
            } finally {
                syncUiStoreState()
                initialProbeDone = true
                isRefreshing = false
            }
        }
    }

    fun refreshHistory(silent: Boolean = false) {
        scope.launch {
            if (!silent && historySnapshot.entries.isEmpty()) {
                historySnapshot = client.loadCachedNotifyHistory().copy(loading = true)
            } else if (!silent) {
                historySnapshot = historySnapshot.copy(loading = true)
            }
            try {
                historySnapshot = client.fetchNotifyHistory()
            } catch (_: Throwable) {
                historySnapshot = historySnapshot.copy(loading = false)
            }
        }
    }

    fun showStatus(message: String, longDuration: Boolean = false) {
        scope.launch {
            snackbarHostState.newestSnackbarData()?.dismiss()
            snackbarHostState.showSnackbar(
                message = message,
                withDismissAction = true,
                duration = if (longDuration) SnackbarDuration.Custom(5500L) else SnackbarDuration.Custom(3000L)
            )
        }
    }

    fun openExternalUrl(rawUrl: String) {
        try {
            val uri = Uri.parse(rawUrl)
            val scheme = uri.scheme?.lowercase()
            if (scheme != "https" && scheme != "http") {
                showStatus("不支持的链接格式", longDuration = true)
                return
            }
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            (activity ?: appContext).startActivity(intent)
        } catch (t: Throwable) {
            showStatus("无法打开浏览器: ${t.message ?: "请检查系统浏览器设置"}", longDuration = true)
        }
    }

    fun checkForUpdate(manual: Boolean, channelOverride: UpdateChannel = updateChannel) {
        if (isCheckingUpdate) return
        if (manual) {
            latestAvailableUpdate?.let {
                updateDialogState = it
                return
            }
        }
        scope.launch {
            isCheckingUpdate = true
            try {
                when (val result = AppUpdateChecker.checkForUpdate(appContext, channelOverride)) {
                    is UpdateCheckResult.Available -> {
                        val available = UpdateDialogState.Available(result.currentVersionLabel, result.update)
                        latestAvailableUpdate = available
                        updateStatusSummary = "发现新版本 ${result.update.displayVersion} · 点击下载"
                        updateDialogState = available
                    }
                    is UpdateCheckResult.UpToDate -> {
                        latestAvailableUpdate = null
                        val latestHint = result.latestCheckedVersion?.let { "（最新 $it）" } ?: ""
                        updateStatusSummary = "已是最新版本$latestHint"
                        if (manual) {
                            showStatus("当前已是最新版本$latestHint")
                        }
                    }
                    is UpdateCheckResult.Error -> {
                        if (manual) {
                            updateStatusSummary = "检查失败 · 点击重试"
                            updateDialogState = UpdateDialogState.Error(result.message)
                        }
                    }
                }
                uiPrefs.edit().putLong("update_last_auto_check_ms", System.currentTimeMillis()).apply()
            } finally {
                isCheckingUpdate = false
            }
        }
    }

    fun scopeDisplayName(pkg: String): String = when (pkg) {
        BridgeProtocol.MILINK_PACKAGE -> "设备互联"
        BridgeProtocol.VOICEASSIST_PACKAGE -> "超级小爱"
        BridgeProtocol.MIRROR_PACKAGE -> "跨屏协同"
        BridgeProtocol.SYSTEMUI_PACKAGE -> "系统界面"
        "android" -> "系统框架"
        else -> pkg
    }

    val isPadDevice = remember(nativeNotifyState.isTablet) {
        MilinkNotificationHelper.isPadBuild() || nativeNotifyState.isTablet
    }

    fun requestScopes(packages: List<String>, onApproved: () -> Unit = {}) {
        val targets = packages.filter { it.isNotBlank() }.distinct()
        if (targets.isEmpty()) {
            onApproved()
            return
        }
        if (!scopeManagementSupported) {
            val names = targets.joinToString("、") { scopeDisplayName(it) }
            showStatus("请确认已在 LSPosed 中启用模块并勾选「$names」", longDuration = true)
            return
        }
        val missing = targets.filterNot { it in grantedScopes }
        if (missing.isEmpty()) {
            onApproved()
            return
        }
        FeatureConfig.requestUiScope(missing) { ok, _, error ->
            syncUiStoreState()
            if (ok) {
                val names = missing.joinToString("、") { scopeDisplayName(it) }
                val hasAndroid = "android" in missing
                val hasSystemUi = BridgeProtocol.SYSTEMUI_PACKAGE in missing
                val hasApps = missing.any { it != "android" && it != BridgeProtocol.SYSTEMUI_PACKAGE }
                val effectHint = when {
                    hasAndroid && !hasApps && !hasSystemUi -> "重启设备后生效"
                    hasAndroid -> "重启对应应用（系统框架需重启设备）后生效"
                    hasSystemUi && !hasApps -> "重启系统界面后生效"
                    else -> "重启对应应用后生效"
                }
                showStatus("已授权「$names」作用域，$effectHint")
                onApproved()
            } else {
                showStatus(error?.ifBlank { null } ?: "未授权所需作用域，操作未生效", longDuration = true)
            }
        }
    }

    fun toggleFeature(key: String, enabled: Boolean, onApplied: () -> Unit = {}) {
        val requiredPkg = if (enabled) FeatureConfig.getRequiredScopeForFeature(key) else null
        if (requiredPkg != null && scopeManagementSupported && requiredPkg !in grantedScopes) {
            requestScopes(listOf(requiredPkg)) {
                FeatureConfig.uiPutBoolean(appContext, key, true)
                featureStates = featureStates + (key to true)
                onApplied()
            }
            return
        }
        FeatureConfig.uiPutBoolean(appContext, key, enabled)
        featureStates = featureStates + (key to enabled)
        if (enabled && requiredPkg != null && !scopeManagementSupported) {
            val runtimeOffline = when (requiredPkg) {
                BridgeProtocol.MILINK_PACKAGE -> !milinkStatus.alive
                BridgeProtocol.VOICEASSIST_PACKAGE -> !vaStatus.alive
                BridgeProtocol.MIRROR_PACKAGE -> !mirrorStatus.alive
                else -> false
            }
            if (runtimeOffline) {
                showStatus("已保存开关；请确认已在 LSPosed 勾选「${scopeDisplayName(requiredPkg)}」并重启生效", longDuration = true)
            }
        }
        onApplied()
    }

    LaunchedEffect(Unit) {
        refreshAll()
        if (autoCheckUpdate) {
            val lastCheckMs = uiPrefs.getLong("update_last_auto_check_ms", 0L)
            if (System.currentTimeMillis() - lastCheckMs >= 12L * 60L * 60L * 1000L) {
                checkForUpdate(manual = false)
            }
        }
    }
    LaunchedEffect(resumeTick) {
        if (resumeTick > 0) {
            refreshAll()
            if (backStack.lastOrNull() == AppRoute.History) {
                refreshHistory(silent = true)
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
    val railExpanded = savedRailExpanded ?: metrics.expandRail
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
                    onUpdateRailExpanded(current)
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
                    onUpdateRailExpanded(current)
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
            refreshAll()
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
            when (page) {
                0 -> NotificationsTab(
                    outerPadding = contentOuterPadding,
                    vaStatus = vaStatus,
                    milinkStatus = milinkStatus,
                    mirrorStatus = mirrorStatus,
                    nativeNotifyState = nativeNotifyState,
                    remoteAppCatalogs = remoteAppCatalogs,
                    devices = remoteDevices,
                    rules = forwardRules,
                    installedApps = installedApps,
                    solutionMode = solutionMode,
                    mirrorInstalled = mirrorInstalled,
                    scopeManagementSupported = scopeManagementSupported,
                    grantedScopes = grantedScopes,
                    onRequestScope = { pkgs -> requestScopes(pkgs) },
                    onChangeSolutionMode = { mode ->
                        onChangeSolutionMode(mode)
                        if (scopeManagementSupported) {
                            val needed = buildList {
                                if (mode != NotificationSolutionMode.VOICEASSIST_ONLY) {
                                    if (milinkInstalled) add(BridgeProtocol.MILINK_PACKAGE)
                                    if (isPadDevice && mirrorInstalled) add(BridgeProtocol.MIRROR_PACKAGE)
                                }
                                if (mode != NotificationSolutionMode.NATIVE_ONLY && vaInstalled) {
                                    add(BridgeProtocol.VOICEASSIST_PACKAGE)
                                }
                            }.filter { it !in grantedScopes }
                            if (needed.isNotEmpty()) {
                                requestScopes(needed)
                            }
                        }
                    },
                    bypassLockScreen = featureStates[FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN),
                    onToggleBypassLockScreen = { enabled ->
                        toggleFeature(FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN, enabled)
                    },
                    bypassLockScreenFocus = featureStates[FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN_FOCUS]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN_FOCUS),
                    onToggleBypassLockScreenFocus = { enabled ->
                        toggleFeature(FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN_FOCUS, enabled)
                    },
                    syncFocusIsland = featureStates[FeatureConfig.KEY_FORWARD_FOCUS_ISLAND]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_FORWARD_FOCUS_ISLAND),
                    onToggleSyncFocusIsland = { enabled ->
                        toggleFeature(FeatureConfig.KEY_FORWARD_FOCUS_ISLAND, enabled)
                    },
                    focusSystemUiEnhanced = featureStates[FeatureConfig.KEY_FOCUS_SYSTEMUI_ENHANCED]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_FOCUS_SYSTEMUI_ENHANCED),
                    onToggleFocusSystemUiEnhanced = { enabled ->
                        toggleFeature(FeatureConfig.KEY_FOCUS_SYSTEMUI_ENHANCED, enabled) {
                            val syncEnabled = featureStates[FeatureConfig.KEY_FORWARD_FOCUS_ISLAND]
                                ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_FORWARD_FOCUS_ISLAND)
                            if (enabled && !syncEnabled) {
                                toggleFeature(FeatureConfig.KEY_FORWARD_FOCUS_ISLAND, true)
                            }
                        }
                    },
                    unlockPadNativeNotify = featureStates[FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY),
                    onToggleUnlockPadNativeNotify = { enabled ->
                        if (enabled && isPadDevice && mirrorInstalled && scopeManagementSupported) {
                            val requested = buildList {
                                if (milinkInstalled && BridgeProtocol.MILINK_PACKAGE !in grantedScopes) {
                                    add(BridgeProtocol.MILINK_PACKAGE)
                                }
                                if (BridgeProtocol.MIRROR_PACKAGE !in grantedScopes) {
                                    add(BridgeProtocol.MIRROR_PACKAGE)
                                }
                            }
                            if (requested.isNotEmpty()) {
                                FeatureConfig.requestUiScope(requested) { ok, _, error ->
                                    syncUiStoreState()
                                    val milinkOk = BridgeProtocol.MILINK_PACKAGE in grantedScopes
                                    if (milinkOk) {
                                        FeatureConfig.uiPutBoolean(appContext, FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY, true)
                                        featureStates = featureStates + (FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY to true)
                                        val mirrorOk = BridgeProtocol.MIRROR_PACKAGE in grantedScopes
                                        showStatus(
                                            if (mirrorOk) "已授权所需作用域并开启，重启「设备互联」与「跨屏协同」后生效"
                                            else "已开启平板原生通知；未授权「跨屏协同」时点击通知将无法调起镜像",
                                            longDuration = !mirrorOk
                                        )
                                        scope.launch {
                                            nativeNotifyState = client.fetchNativeNotifyState()
                                        }
                                    } else if (!ok) {
                                        showStatus(error?.ifBlank { null } ?: "未授权「设备互联」作用域，无法开启", longDuration = true)
                                    }
                                }
                            } else {
                                toggleFeature(FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY, true) {
                                    scope.launch {
                                        nativeNotifyState = client.fetchNativeNotifyState()
                                    }
                                }
                            }
                        } else {
                            toggleFeature(FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY, enabled) {
                                scope.launch {
                                    nativeNotifyState = client.fetchNativeNotifyState()
                                }
                            }
                        }
                    },
                    nativeBypassLockScreen = featureStates[FeatureConfig.KEY_NATIVE_NOTIFY_BYPASS_LOCKSCREEN]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_NATIVE_NOTIFY_BYPASS_LOCKSCREEN),
                    onToggleNativeBypassLockScreen = { enabled ->
                        toggleFeature(FeatureConfig.KEY_NATIVE_NOTIFY_BYPASS_LOCKSCREEN, enabled)
                    },
                    nativeAllApps = featureStates[FeatureConfig.KEY_NATIVE_NOTIFY_ALL_APPS]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_NATIVE_NOTIFY_ALL_APPS),
                    onToggleNativeAllApps = { enabled ->
                        toggleFeature(FeatureConfig.KEY_NATIVE_NOTIFY_ALL_APPS, enabled)
                    },
                    nativeBidirectional = featureStates[FeatureConfig.KEY_NATIVE_NOTIFY_BIDIRECTIONAL]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_NATIVE_NOTIFY_BIDIRECTIONAL),
                    onToggleNativeBidirectional = { enabled ->
                        toggleFeature(FeatureConfig.KEY_NATIVE_NOTIFY_BIDIRECTIONAL, enabled) {
                            scope.launch {
                                if (enabled) {
                                    client.callMilinkNotif("start_native_notify_discovery")
                                }
                                nativeNotifyState = client.fetchNativeNotifyState()
                            }
                        }
                    },
                    onTogglePadReceiveState = { enabled ->
                        scope.launch {
                            val res = client.callMilinkNotif(
                                "set_pad_receive_state",
                                JSONObject().put("enabled", enabled)
                            )
                            val ok = res.ok && res.data.optBoolean("success", false)
                            showStatus(
                                if (ok) "已${if (enabled) "开启" else "关闭"}平板通知接收"
                                else "设置失败: ${res.error}",
                                longDuration = !ok
                            )
                            nativeNotifyState = client.fetchNativeNotifyState()
                        }
                    },
                    onStartNativeDiscovery = {
                        scope.launch {
                            val res = client.callMilinkNotif("start_native_notify_discovery")
                            showStatus(
                                if (res.ok) "正在搜索附近同账号设备"
                                else "搜索失败: ${res.error}",
                                longDuration = !res.ok
                            )
                            nativeNotifyState = client.fetchNativeNotifyState()
                        }
                    },
                    onOpenNativeNotificationSettings = {
                        scope.launch {
                            val milinkMissing = scopeManagementSupported && BridgeProtocol.MILINK_PACKAGE !in grantedScopes
                            val msg = client.openFeatureNotificationPage(activity, milinkMissing)
                            if (msg != null) showStatus(msg, longDuration = true)
                        }
                    },
                    onFetchRemoteApps = { deviceId, forceRefresh ->
                        scope.launch {
                            val existing = remoteAppCatalogs[deviceId]
                            remoteAppCatalogs = remoteAppCatalogs + (
                                deviceId to (existing?.copy(loading = true, error = null)
                                    ?: RemoteAppCatalogSnapshot(loading = true))
                            )
                            val fetched = client.fetchRemoteApps(deviceId, forceRefresh)
                            val finalSnap = if (fetched.apps.isEmpty() && existing != null && existing.apps.isNotEmpty()) {
                                existing.copy(
                                    loading = false,
                                    stale = true,
                                    error = fetched.error
                                )
                            } else {
                                fetched
                            }
                            remoteAppCatalogs = remoteAppCatalogs + (deviceId to finalSnap)
                        }
                    },
                    onSaveNativeSubscription = { deviceId, packages ->
                        scope.launch {
                            val payload = JSONObject()
                                .put("deviceId", deviceId)
                                .put("packages", org.json.JSONArray(packages))
                                .put("replace", true)
                            val res = client.callMilinkNotif("native_notify_subscribe", payload)
                            val code = res.data.optInt("code", -1)
                            val ok = res.ok && res.data.optBoolean("success", false)
                            val msg = when {
                                ok -> "已保存 $deviceId 的同步应用 (${packages.size} 个)"
                                code == -2 -> "请先在对方设备上点击「允许跨设备通知」授权后再试"
                                code == -1 -> "对方设备未开启设备互联或跨设备通知"
                                else -> "保存失败 ($code): ${res.data.optString("message", res.error)}"
                            }
                            showStatus(msg, longDuration = !ok)
                            nativeNotifyState = client.fetchNativeNotifyState()
                        }
                    },
                    onSetNativeDeviceSwitch = { feature, deviceId, enabled ->
                        scope.launch {
                            val payload = JSONObject()
                                .put("feature", feature)
                                .put("deviceId", deviceId)
                                .put("enabled", enabled)
                            val res = client.callMilinkNotif("native_notify_set_device_switch", payload)
                            val ok = res.ok && res.data.optBoolean("success", false)
                            showStatus(
                                if (ok) "已${if (enabled) "开启" else "暂停"} $deviceId 的通知同步"
                                else "操作失败: ${res.error}",
                                longDuration = !ok
                            )
                            nativeNotifyState = client.fetchNativeNotifyState()
                        }
                    },
                    onRemoveNativeSubscription = { feature, deviceId ->
                        scope.launch {
                            val payload = JSONObject()
                                .put("feature", feature)
                                .put("deviceId", deviceId)
                            val res = client.callMilinkNotif("native_notify_remove_sub", payload)
                            showStatus(
                                if (res.ok) "已移除设备 $deviceId"
                                else "移除失败: ${res.error}",
                                longDuration = !res.ok
                            )
                            nativeNotifyState = client.fetchNativeNotifyState()
                        }
                    },
                    onRefresh = { refreshAll() },
                    onRefreshVoiceAssistDevices = {
                        scope.launch {
                            val (vs, pair) = client.fetchVoiceAssistState(forceDeviceRefresh = true)
                            vaStatus = vs
                            remoteDevices = pair.first
                            forwardRules = pair.second
                            showStatus(
                                when {
                                    !vs.alive -> vs.error ?: "超级小爱未连接，请在 LSPosed 勾选并重启"
                                    pair.first.none { !it.isCurrentDevice } -> "已完成扫描，暂未发现其他同账号设备"
                                    else -> "已刷新设备与状态"
                                },
                                longDuration = !vs.alive
                            )
                        }
                    },
                    onGrantNls = {
                        scope.launch {
                            val res = client.callVoiceAssist("grant_nls")
                            val ok = res.ok && res.data.optBoolean("granted", false)
                            showStatus(
                                if (ok) "已授予超级小爱通知使用权"
                                else "自动授权未生效，可前往系统设置手动开启: ${res.data.optString("error", res.error)}",
                                longDuration = !ok
                            )
                            val (vs, pair) = client.fetchVoiceAssistState()
                            vaStatus = vs
                            remoteDevices = pair.first
                            forwardRules = pair.second
                        }
                    },
                    onOpenNlsSettings = { client.openSystemNotificationListenerSettings() },
                    onToggleLegacyShareNotification = { newVal ->
                        scope.launch {
                            val payload = JSONObject()
                                .put("target", "share_notification")
                                .put("value", newVal)
                                .put("forceSecure", true)
                            val res = client.callMilink("set_connectivity", payload)
                            showStatus(
                                if (res.ok) "系统跨设备通知已${if (newVal) "开启" else "关闭"}"
                                else "操作失败: ${res.error}",
                                longDuration = !res.ok
                            )
                            milinkStatus = client.fetchMilinkSnapshot()
                        }
                    },
                    onUpsertRule = { target, oldRuleId, draft ->
                        scope.launch {
                            val appLabels = PresetAppCatalog.buildAppLabelMap(installedApps)
                            val (groups, desc) = PresetAppCatalog.buildAndGroupsForPreset(draft, appLabels)
                            val payload = JSONObject().apply {
                                put("sourceDeviceId", vaStatus.localDeviceId)
                                put("sourceDeviceName", vaStatus.localDeviceName)
                                put("targetDeviceId", target.deviceId)
                                put("targetDeviceName", target.name)
                                put("andGroups", groups)
                                put("ruleText", draft.customRuleText.trim().ifBlank { desc })
                                put("paused", draft.paused)
                                if (!oldRuleId.isNullOrBlank()) {
                                    put("oldRuleId", oldRuleId)
                                }
                            }
                            val res = client.callVoiceAssist("upsert_rule", payload)
                            showStatus(
                                when {
                                    !res.ok -> "保存规则失败: ${res.error}"
                                    draft.paused -> "已保存规则（当前处于暂停状态）"
                                    else -> "已保存转发规则"
                                },
                                longDuration = !res.ok
                            )
                            val (vs, pair) = client.fetchVoiceAssistState()
                            vaStatus = vs
                            remoteDevices = pair.first
                            forwardRules = pair.second
                        }
                    },
                    onDeleteRule = { rule ->
                        scope.launch {
                            val payload = JSONObject().apply {
                                put("ruleId", rule.ruleId)
                                put("sourceDeviceId", rule.sourceId)
                                put("targetDeviceId", rule.targetId)
                                put("revokeTargetId", rule.targetId)
                            }
                            val res = client.callVoiceAssist("delete_rule", payload)
                            showStatus(
                                if (res.ok) "已删除转发规则并收回授权"
                                else "删除失败: ${res.error}",
                                longDuration = !res.ok
                            )
                            val (vs, pair) = client.fetchVoiceAssistState()
                            vaStatus = vs
                            remoteDevices = pair.first
                            forwardRules = pair.second
                        }
                    },
                    onClearRules = {
                        scope.launch {
                            val payload = JSONObject().put("revokePermissions", true)
                            val res = client.callVoiceAssist("clear_rules", payload)
                            showStatus(
                                if (res.ok) "已清空全部转发规则并收回授权"
                                else "清空失败: ${res.error}",
                                longDuration = !res.ok
                            )
                            val (vs, pair) = client.fetchVoiceAssistState()
                            vaStatus = vs
                            remoteDevices = pair.first
                            forwardRules = pair.second
                        }
                    },
                    onSaveIncomingBlockedPackages = { packages ->
                        scope.launch {
                            val payload = JSONObject().put("packages", org.json.JSONArray(packages))
                            val res = client.callVoiceAssist("set_incoming_blocked_packages", payload)
                            showStatus(
                                if (res.ok) {
                                    if (packages.isEmpty()) "已清空本机拒收列表"
                                    else "已保存本机拒收应用 (${packages.size} 个)"
                                } else {
                                    "保存失败: ${res.error}"
                                },
                                longDuration = !res.ok
                            )
                            val (vs, pair) = client.fetchVoiceAssistState()
                            vaStatus = vs
                            remoteDevices = pair.first
                            forwardRules = pair.second
                        }
                    },
                    onOpenAppDetails = { pkg -> client.openAppDetailsSettings(pkg) },
                    onOpenHistory = {
                        pushRoute(AppRoute.History)
                        refreshHistory()
                    }
                )

                1 -> InterconnectTab(
                    outerPadding = contentOuterPadding,
                    milinkStatus = milinkStatus,
                    milinkDeleteEnabled = featureStates[FeatureConfig.KEY_FIX_MILINK_DELETE_DEVICE]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_FIX_MILINK_DELETE_DEVICE),
                    scopeManagementSupported = scopeManagementSupported,
                    grantedScopes = grantedScopes,
                    onToggleMilinkDelete = { enabled ->
                        toggleFeature(FeatureConfig.KEY_FIX_MILINK_DELETE_DEVICE, enabled)
                    },
                    onRefresh = { refreshAll() },
                    onRequestScope = { pkgs -> requestScopes(pkgs) },
                    onToggleConnectivity = { key, newVal, forceSecure ->
                        scope.launch {
                            val payload = JSONObject()
                                .put("target", key)
                                .put("value", newVal)
                                .put("forceSecure", forceSecure)
                            val res = client.callMilink("set_connectivity", payload)
                            val label = milinkStatus.connectivity.find { it.key == key }?.title ?: key
                            showStatus(
                                if (res.ok) "$label 已${if (newVal) "开启" else "关闭"}"
                                else "设置失败: ${res.error}",
                                longDuration = !res.ok
                            )
                            milinkStatus = client.fetchMilinkSnapshot()
                        }
                    },
                    onToggleCast = { key, newVal ->
                        scope.launch {
                            val payload = JSONObject()
                                .put("target", key)
                                .put("value", newVal)
                            val res = client.callMilink("set_cast", payload)
                            showStatus(
                                if (res.ok) "投屏设置已更新"
                                else "操作失败: ${res.error}",
                                longDuration = !res.ok
                            )
                            milinkStatus = client.fetchMilinkSnapshot()
                        }
                    },
                    onSetDesktopPosition = { pos ->
                        scope.launch {
                            val payload = JSONObject().put("position", pos)
                            val res = client.callMilink("set_desktop_position", payload)
                            showStatus(
                                if (res.ok) "妙享桌面默认位置已更新"
                                else "设置失败: ${res.error}",
                                longDuration = !res.ok
                            )
                            milinkStatus = client.fetchMilinkSnapshot()
                        }
                    },
                    onRunAdvancedHandler = { handler, payload, onResult ->
                        scope.launch {
                            val action = when (handler) {
                                "desktopDevice" -> "desktop_device_action"
                                "unlock" -> "unlock_action"
                                else -> "invoke_handler"
                            }
                            val req = JSONObject(payload.toString()).apply {
                                if (action == "invoke_handler") put("handler", handler)
                            }
                            val res = client.callMilink(action, req)
                            val body = if (res.ok) {
                                val raw = res.data.optString("raw", "")
                                if (raw.isNotBlank()) raw else res.data.toString(2)
                            } else {
                                "调用失败: ${res.error}"
                            }
                            showStatus(
                                if (res.ok) "已完成操作"
                                else "操作失败: ${res.error}",
                                longDuration = !res.ok
                            )
                            onResult("执行结果", body)
                            milinkStatus = client.fetchMilinkSnapshot()
                        }
                    },
                    onToggleFeatureDevice = { feature, deviceId, newEnabled ->
                        scope.launch {
                            val res = when (feature) {
                                "share_launcher", "share_unlock" -> {
                                    val action = if (feature == "share_unlock") "unlock_action" else "desktop_device_action"
                                    val payload = JSONObject()
                                        .put("op", "set")
                                        .put("device", deviceId)
                                        .put("value", newEnabled.toString())
                                    client.callMilink(action, payload)
                                }
                                else -> {
                                    val payload = JSONObject()
                                        .put("feature", feature)
                                        .put("deviceId", deviceId)
                                        .put("enabled", newEnabled)
                                    client.callMilink("set_allowed_device_status", payload)
                                }
                            }
                            val ok = res.ok && res.data.optBoolean("success", true)
                            showStatus(
                                if (ok) res.data.optString("raw", if (newEnabled) "已开启设备授权" else "已关闭设备授权")
                                else "更新设备状态失败: ${res.data.optString("message", res.error)}",
                                longDuration = !ok
                            )
                            milinkStatus = client.fetchMilinkSnapshot()
                        }
                    },
                    onQueryFeatureDevice = { feature, deviceId, onResult ->
                        scope.launch {
                            val action = if (feature == "share_unlock") "unlock_action" else "desktop_device_action"
                            val payload = JSONObject()
                                .put("op", "query")
                                .put("device", deviceId)
                            val res = client.callMilink(action, payload)
                            onResult(
                                if (res.ok) res.data.optString("raw", res.data.toString(2))
                                else "查询失败: ${res.error}"
                            )
                        }
                    },
                    onDeleteAllowedDevice = { feature, deviceId ->
                        scope.launch {
                            val payload = JSONObject()
                                .put("feature", feature)
                                .put("deviceId", deviceId)
                            val res = client.callMilink("delete_allowed_device", payload)
                            val ok = res.ok && res.data.optBoolean("success", true)
                            showStatus(
                                if (ok) "已移除设备 $deviceId"
                                else "移除失败: ${res.data.optString("message", res.error)}",
                                longDuration = !ok
                            )
                            milinkStatus = client.fetchMilinkSnapshot()
                        }
                    },
                    onOpenMilinkSettings = {
                        scope.launch {
                            val milinkMissing = scopeManagementSupported && BridgeProtocol.MILINK_PACKAGE !in grantedScopes
                            val msg = client.openMilinkSettingsPage(activity, milinkMissing)
                            if (msg != null) showStatus(msg, longDuration = true)
                        }
                    },
                    onOpenMilinkAppDetails = {
                        client.openAppDetailsSettings(BridgeProtocol.MILINK_PACKAGE)
                    }
                )

                else -> ModuleTab(
                    outerPadding = contentOuterPadding,
                    modulePackageName = modulePackageName,
                    moduleVersionLabel = moduleVersionLabel,
                    vaStatus = vaStatus,
                    milinkStatus = milinkStatus,
                    mirrorStatus = mirrorStatus,
                    nativeNotifyState = nativeNotifyState,
                    solutionMode = solutionMode,
                    remoteDevices = remoteDevices,
                    rules = forwardRules,
                    vaInstalled = vaInstalled,
                    milinkInstalled = milinkInstalled,
                    mirrorInstalled = mirrorInstalled,
                    launcherVisible = launcherVisible,
                    featureStates = featureStates,
                    isInitializing = serviceBindingPending || !initialProbeDone,
                    scopeManagementSupported = scopeManagementSupported,
                    grantedScopes = grantedScopes,
                    hasAvailableUpdate = latestAvailableUpdate != null,
                    onOpenAppearance = { pushRoute(AppRoute.Appearance) },
                    onOpenAbout = { pushRoute(AppRoute.About) },
                    onToggleFeature = { key, enabled -> toggleFeature(key, enabled) },
                    onToggleLauncherIcon = { visible ->
                        client.setLauncherIconVisible(visible)
                        launcherVisible = client.isLauncherIconVisible()
                        showStatus(
                            if (visible) "已恢复桌面图标"
                            else "已隐藏桌面图标（可从 LSPosed 或「设置 > 设备互联」打开）"
                        )
                    },
                    onSwitchTab = { tab -> selectTab(tab) },
                    onRefreshAll = { refreshAll() },
                    onRequestScope = { pkgs -> requestScopes(pkgs) },
                    onOpenAppDetails = { pkg -> client.openAppDetailsSettings(pkg) }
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
                            moduleVersionLabel,
                            solutionMode,
                            featureStates,
                            vaStatus.alive,
                            milinkStatus.alive,
                            mirrorStatus.alive
                        ) {
                            val syncFocus = featureStates[FeatureConfig.KEY_FORWARD_FOCUS_ISLAND]
                                ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_FORWARD_FOCUS_ISLAND)
                            val sysuiEnh = featureStates[FeatureConfig.KEY_FOCUS_SYSTEMUI_ENHANCED]
                                ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_FOCUS_SYSTEMUI_ENHANCED)
                            val bypassFocus = featureStates[FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN_FOCUS]
                                ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN_FOCUS)
                            val nativeAll = featureStates[FeatureConfig.KEY_NATIVE_NOTIFY_ALL_APPS]
                                ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_NATIVE_NOTIFY_ALL_APPS)
                            "${Build.MANUFACTURER} ${Build.MODEL} / Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})" +
                                " | $moduleVersionLabel (${appContext.packageName})" +
                                " | 方案=${solutionMode.key}" +
                                " | 超级岛=$syncFocus, 亮屏超级岛=$bypassFocus, 系统界面增强=$sysuiEnh, 全部应用=$nativeAll" +
                                " | 服务[小爱=${vaStatus.alive}, 互联=${milinkStatus.alive}, 跨屏=${mirrorStatus.alive}]"
                        }
                        NotificationHistoryScreen(
                            snapshot = historySnapshot,
                            onBack = { popRoute() },
                            onRefresh = { refreshHistory() },
                            onClear = { channel ->
                                scope.launch {
                                    val (ok, err) = client.clearNotifyHistory(channel)
                                    showStatus(
                                        when {
                                            ok && err.isBlank() -> "已清空收发历史"
                                            ok -> "已清空本地记录（部分服务未连接：$err）"
                                            else -> "清空失败: $err"
                                        },
                                        longDuration = !ok || err.isNotBlank()
                                    )
                                    refreshHistory(silent = true)
                                }
                            },
                            onDeleteEntry = { entry ->
                                scope.launch {
                                    val prev = historySnapshot
                                    historySnapshot = prev.copy(
                                        entries = prev.entries.filterNot {
                                            it.channel == entry.channel && it.id == entry.id
                                        }
                                    )
                                    val (ok, err) = client.deleteNotifyHistoryEntry(entry.channel, entry.id)
                                    showStatus(
                                        when {
                                            ok && err.isBlank() -> "已删除该条记录"
                                            ok -> "已从本地删除（系统应用未连接：$err）"
                                            else -> "删除失败: $err"
                                        },
                                        longDuration = !ok || err.isNotBlank()
                                    )
                                    refreshHistory(silent = true)
                                }
                            },
                            onUpdateConfig = { newEnabled, newHideContent ->
                                scope.launch {
                                    val prev = historySnapshot
                                    historySnapshot = prev.copy(
                                        enabled = newEnabled ?: prev.enabled,
                                        hideContent = newHideContent ?: prev.hideContent
                                    )
                                    val (ok, err) = client.setHistoryConfig(newEnabled, newHideContent)
                                    if (!ok) {
                                        showStatus("保存设置失败: $err", longDuration = true)
                                    }
                                    refreshHistory(silent = true)
                                }
                            },
                            onToggleDebugLog = { next ->
                                scope.launch {
                                    historySnapshot = historySnapshot.copy(debugLog = next)
                                    val (ok, err) = client.setHistoryConfig(null, null, next)
                                    if (!ok) {
                                        showStatus("保存调试设置失败: $err", longDuration = true)
                                    }
                                    refreshHistory(silent = true)
                                }
                            },
                            onUpdateRetention = { policy ->
                                scope.launch {
                                    historySnapshot = client.updateHistoryRetention(policy, historySnapshot)
                                }
                            },
                            exportEnvSummary = exportEnvSummary,
                            onSilentRefresh = { refreshHistory(silent = true) },
                            blockedIncomingPackages = vaStatus.blockedIncomingPackages.toSet(),
                            appLabels = historyAppLabels,
                            onToggleBlockIncomingPackage = { pkg, shouldBlock ->
                                scope.launch {
                                    val current = vaStatus.blockedIncomingPackages.toMutableList()
                                    if (shouldBlock) {
                                        if (pkg !in current) current.add(pkg)
                                    } else {
                                        current.removeAll { it == pkg }
                                    }
                                    val payload = JSONObject().put("packages", org.json.JSONArray(current))
                                    val res = client.callVoiceAssist("set_incoming_blocked_packages", payload)
                                    val actionLabel = if (shouldBlock) "加入本机拒收" else "移出本机拒收"
                                    showStatus(
                                        if (res.ok) "已将 $pkg $actionLabel" else "${actionLabel}失败: ${res.error}",
                                        longDuration = !res.ok
                                    )
                                    if (res.ok) {
                                        val (vs, pair) = client.fetchVoiceAssistState()
                                        vaStatus = vs
                                        remoteDevices = pair.first
                                        forwardRules = pair.second
                                    }
                                }
                            }
                        )
                    }

                    entry<AppRoute.Appearance>(swipeDismiss = swipeDismiss) {
                        AppearanceSettingsScreen(
                            appearance = appearance,
                            onUpdateAppearance = onUpdateAppearance,
                            onBack = { popRoute() }
                        )
                    }

                    entry<AppRoute.About>(swipeDismiss = swipeDismiss) {
                        AboutScreen(
                            modulePackageName = modulePackageName,
                            moduleVersionLabel = moduleVersionLabel,
                            frameworkSummary = frameworkSummary,
                            updateChannel = updateChannel,
                            autoCheckUpdate = autoCheckUpdate,
                            isCheckingUpdate = isCheckingUpdate,
                            updateStatusSummary = updateStatusSummary,
                            onChangeUpdateChannel = { newChannel ->
                                onChangeUpdateChannel(newChannel)
                                latestAvailableUpdate = null
                                updateStatusSummary = "已切换为「${newChannel.label}」· 正在检查..."
                                checkForUpdate(manual = true, channelOverride = newChannel)
                            },
                            onToggleAutoCheckUpdate = { enabled ->
                                onToggleAutoCheckUpdate(enabled)
                            },
                            onCheckUpdate = {
                                checkForUpdate(manual = true)
                            },
                            onOpenReleasesPage = { openExternalUrl(AppUpdateChecker.RELEASES_PAGE_URL) },
                            onBack = { popRoute() }
                        )
                    }
                }
            }
            UpdateDialogHost(
                state = updateDialogState,
                onDismiss = { updateDialogState = null },
                onOpenUrl = { url -> openExternalUrl(url) }
            )
        }
    }
}
