package com.xiaomi.mirror.fix.ui

import android.app.Activity
import android.content.Context
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.vectorResource
import com.xiaomi.mirror.fix.bridge.BridgeProtocol
import com.xiaomi.mirror.fix.bridge.FeatureConfig
import com.xiaomi.mirror.fix.bridge.MilinkNotificationHelper
import com.xiaomi.mirror.fix.shared.R
import kotlinx.coroutines.launch
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SnackbarDuration
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

class MainActivity : ComponentActivity() {

    private var resumeTick by mutableStateOf(0)
    private var hasPaused = false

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
        val initialTab = intent?.getIntExtra(BridgeProtocol.ACTION_EXTRA_INITIAL_TAB, 0) ?: 0
        val client = BridgeClient(applicationContext)
        val prefs = getSharedPreferences("mimirror_ui_prefs", Context.MODE_PRIVATE)
        val savedModeName = prefs.getString("color_scheme_mode", ColorSchemeMode.System.name)
        val initialMode = runCatching {
            ColorSchemeMode.valueOf(savedModeName ?: ColorSchemeMode.System.name)
        }.getOrDefault(ColorSchemeMode.System)
        val isPadDevice = MilinkNotificationHelper.isPadBuild()
        val initialSolutionMode = NotificationSolutionMode.fromKey(
            prefs.getString("notification_solution_mode", null),
            isPadDevice
        )

        setContent {
            var colorSchemeMode by remember { mutableStateOf(initialMode) }
            var solutionMode by remember { mutableStateOf(initialSolutionMode) }
            val systemInDark = isSystemInDarkTheme()
            val useDarkSystemBars = when (colorSchemeMode) {
                ColorSchemeMode.Light, ColorSchemeMode.MonetLight -> false
                ColorSchemeMode.Dark, ColorSchemeMode.MonetDark -> true
                else -> systemInDark
            }
            SideEffect {
                val barStyle = if (useDarkSystemBars) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
            }
            val themeController = remember(colorSchemeMode) {
                ThemeController(colorSchemeMode = colorSchemeMode)
            }

            MiuixTheme(controller = themeController) {
                ControlCenterApp(
                    client = client,
                    modulePackageName = packageName,
                    initialTab = initialTab.coerceIn(0, 2),
                    resumeTick = resumeTick,
                    colorSchemeMode = colorSchemeMode,
                    onChangeColorSchemeMode = { mode ->
                        colorSchemeMode = mode
                        prefs.edit().putString("color_scheme_mode", mode.name).apply()
                    },
                    solutionMode = solutionMode,
                    onChangeSolutionMode = { mode ->
                        solutionMode = mode
                        prefs.edit().putString("notification_solution_mode", mode.key).apply()
                    }
                )
            }
        }
    }
}

@Composable
private fun ControlCenterApp(
    client: BridgeClient,
    modulePackageName: String,
    initialTab: Int,
    resumeTick: Int,
    colorSchemeMode: ColorSchemeMode,
    onChangeColorSchemeMode: (ColorSchemeMode) -> Unit,
    solutionMode: NotificationSolutionMode,
    onChangeSolutionMode: (NotificationSolutionMode) -> Unit
) {
    val scope = rememberCoroutineScope()
    val localContext = LocalContext.current
    val appContext = localContext.applicationContext
    val activity = localContext as? Activity
    val scrollBehavior = MiuixScrollBehavior()
    val pagerState = rememberPagerState(initialPage = initialTab, pageCount = { 3 })

    var isRefreshing by remember { mutableStateOf(false) }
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

    val moduleVersionLabel = remember { client.getModuleVersionLabel() }
    val vaInstalled = remember { client.isPackageInstalled(BridgeProtocol.VOICEASSIST_PACKAGE) }
    val milinkInstalled = remember { client.isPackageInstalled(BridgeProtocol.MILINK_PACKAGE) }
    val mirrorInstalled = remember { client.isPackageInstalled(BridgeProtocol.MIRROR_PACKAGE) }

    fun refreshAll() {
        if (isRefreshing) return
        scope.launch {
            isRefreshing = true
            try {
                frameworkSummary = FeatureConfig.getUiFrameworkSummary()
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
                frameworkSummary = FeatureConfig.getUiFrameworkSummary()
                isRefreshing = false
            }
        }
    }

    fun toggleFeature(key: String, enabled: Boolean) {
        FeatureConfig.uiPutBoolean(appContext, key, enabled)
        featureStates = featureStates + (key to enabled)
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

    LaunchedEffect(Unit) {
        refreshAll()
    }
    LaunchedEffect(resumeTick) {
        if (resumeTick > 0) {
            refreshAll()
        }
    }

    val pageTitle = when (pagerState.currentPage) {
        0 -> "跨设备通知"
        1 -> "设备互联"
        else -> "模块设置"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = pageTitle,
                scrollBehavior = scrollBehavior,
                actions = {
                    IconButton(onClick = { refreshAll() }) {
                        Icon(
                            imageVector = ImageVector.vectorResource(id = R.drawable.ic_refresh),
                            contentDescription = "刷新",
                            tint = MiuixTheme.colorScheme.onSurface
                        )
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(modifier = Modifier.fillMaxWidth()) {
                NavigationBarItem(
                    selected = pagerState.currentPage == 0,
                    onClick = { scope.launch { pagerState.animateScrollToPage(0) } },
                    icon = ImageVector.vectorResource(id = R.drawable.ic_nav_notify),
                    label = "跨设备通知"
                )
                NavigationBarItem(
                    selected = pagerState.currentPage == 1,
                    onClick = { scope.launch { pagerState.animateScrollToPage(1) } },
                    icon = ImageVector.vectorResource(id = R.drawable.ic_nav_devices),
                    label = "设备互联"
                )
                NavigationBarItem(
                    selected = pagerState.currentPage == 2,
                    onClick = { scope.launch { pagerState.animateScrollToPage(2) } },
                    icon = ImageVector.vectorResource(id = R.drawable.ic_nav_module),
                    label = "模块"
                )
            }
        },
        snackbarHost = { SnackbarHost(state = snackbarHostState) }
    ) { innerPadding ->
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            when (page) {
                0 -> NotificationsTab(
                    innerPadding = innerPadding,
                    scrollBehavior = scrollBehavior,
                    isRefreshing = isRefreshing,
                    vaStatus = vaStatus,
                    milinkStatus = milinkStatus,
                    nativeNotifyState = nativeNotifyState,
                    remoteAppCatalogs = remoteAppCatalogs,
                    devices = remoteDevices,
                    rules = forwardRules,
                    installedApps = installedApps,
                    solutionMode = solutionMode,
                    onChangeSolutionMode = onChangeSolutionMode,
                    bypassLockScreen = featureStates[FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN),
                    onToggleBypassLockScreen = { enabled ->
                        toggleFeature(FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN, enabled)
                    },
                    syncFocusIsland = featureStates[FeatureConfig.KEY_FORWARD_FOCUS_ISLAND]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_FORWARD_FOCUS_ISLAND),
                    onToggleSyncFocusIsland = { enabled ->
                        toggleFeature(FeatureConfig.KEY_FORWARD_FOCUS_ISLAND, enabled)
                    },
                    focusSystemUiEnhanced = featureStates[FeatureConfig.KEY_FOCUS_SYSTEMUI_ENHANCED]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_FOCUS_SYSTEMUI_ENHANCED),
                    onToggleFocusSystemUiEnhanced = { enabled ->
                        toggleFeature(FeatureConfig.KEY_FOCUS_SYSTEMUI_ENHANCED, enabled)
                    },
                    unlockPadNativeNotify = featureStates[FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY),
                    onToggleUnlockPadNativeNotify = { enabled ->
                        toggleFeature(FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY, enabled)
                        scope.launch {
                            nativeNotifyState = client.fetchNativeNotifyState()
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
                        toggleFeature(FeatureConfig.KEY_NATIVE_NOTIFY_BIDIRECTIONAL, enabled)
                        scope.launch {
                            if (enabled) {
                                client.callMilinkNotif("start_native_notify_discovery")
                            }
                            nativeNotifyState = client.fetchNativeNotifyState()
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
                                if (ok) "平板近场跨设备通知接收已${if (enabled) "开启" else "关闭"}"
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
                                if (res.ok) "已触发近场设备扫描，请确保双方设备登录同一小米账号并开启互联"
                                else "扫描失败: ${res.error}",
                                longDuration = !res.ok
                            )
                            nativeNotifyState = client.fetchNativeNotifyState()
                        }
                    },
                    onOpenNativeNotificationSettings = {
                        scope.launch {
                            val msg = client.openFeatureNotificationPage(activity)
                            if (msg != null) showStatus(msg, longDuration = true)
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
                                ok -> "已保存对 $deviceId 的订阅 (${packages.size} 个应用)"
                                code == -2 -> "请在对端设备上点击弹窗「允许跨设备通知」授权后重试"
                                code == -1 -> "对端设备跨设备互联或通知开关未开启"
                                else -> "订阅返回 ($code): ${res.data.optString("message", res.error)}"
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
                                if (ok) "已${if (enabled) "开启" else "暂停"}设备 $deviceId 的通知同步"
                                else "切换失败: ${res.error}",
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
                                if (res.ok) "已移除原生通知订阅设备 $deviceId"
                                else "移除失败: ${res.error}",
                                longDuration = !res.ok
                            )
                            nativeNotifyState = client.fetchNativeNotifyState()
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
                    onRefresh = { refreshAll() },
                    onGrantNls = {
                        scope.launch {
                            val res = client.callVoiceAssist("grant_nls")
                            val ok = res.ok && res.data.optBoolean("granted", false)
                            showStatus(
                                if (ok) "通知监听权限已自动授予并触发重绑"
                                else "自动授权未生效: ${res.data.optString("error", res.error)}",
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
                    onUpsertRule = { target, draft ->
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
                            }
                            val res = client.callVoiceAssist("upsert_rule", payload)
                            showStatus(
                                if (res.ok) "规则已写入超级小爱 (ID: ${res.data.optString("ruleId")})"
                                else "写入规则失败: ${res.error}",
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
                            }
                            val res = client.callVoiceAssist("delete_rule", payload)
                            showStatus(
                                if (res.ok) "已移除转发规则 ${rule.ruleId}"
                                else "删除失败: ${res.error}",
                                longDuration = !res.ok
                            )
                            val (vs, pair) = client.fetchVoiceAssistState()
                            vaStatus = vs
                            remoteDevices = pair.first
                            forwardRules = pair.second
                        }
                    }
                )

                1 -> InterconnectTab(
                    innerPadding = innerPadding,
                    scrollBehavior = scrollBehavior,
                    isRefreshing = isRefreshing,
                    milinkStatus = milinkStatus,
                    milinkDeleteEnabled = featureStates[FeatureConfig.KEY_FIX_MILINK_DELETE_DEVICE]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_FIX_MILINK_DELETE_DEVICE),
                    onToggleMilinkDelete = { enabled ->
                        toggleFeature(FeatureConfig.KEY_FIX_MILINK_DELETE_DEVICE, enabled)
                    },
                    onRefresh = { refreshAll() },
                    onToggleConnectivity = { key, newVal, forceSecure ->
                        scope.launch {
                            val payload = JSONObject()
                                .put("target", key)
                                .put("value", newVal)
                                .put("forceSecure", forceSecure)
                            val res = client.callMilink("set_connectivity", payload)
                            showStatus(
                                if (res.ok) "$key -> ${if (newVal) "开启" else "关闭"} (${res.data.optString("raw")})"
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
                                if (res.ok) "投屏设置已更新: ${res.data.optString("raw")}"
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
                                if (res.ok) "妙享桌面默认位置已设为 $pos"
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
                                if (res.ok) "$handler (${payload.optString("op")}) 已完成"
                                else "$handler 调用失败: ${res.error}",
                                longDuration = !res.ok
                            )
                            onResult("$handler (${payload.optString("op")}) 返回", body)
                            milinkStatus = client.fetchMilinkSnapshot()
                        }
                    },
                    onToggleFeatureDevice = { feature, deviceId, newEnabled ->
                        scope.launch {
                            val action = if (feature == "share_unlock") "unlock_action" else "desktop_device_action"
                            val payload = JSONObject()
                                .put("op", "set")
                                .put("device", deviceId)
                                .put("value", newEnabled.toString())
                            val res = client.callMilink(action, payload)
                            showStatus(
                                if (res.ok) res.data.optString("raw", if (newEnabled) "已开启设备授权" else "已关闭设备授权")
                                else "更新设备状态失败: ${res.error}",
                                longDuration = !res.ok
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
                            showStatus(
                                if (res.ok) "已移除设备 $deviceId ($feature)"
                                else "移除设备失败: ${res.error}",
                                longDuration = !res.ok
                            )
                            milinkStatus = client.fetchMilinkSnapshot()
                        }
                    },
                    onOpenMilinkSettings = {
                        scope.launch {
                            val msg = client.openMilinkSettingsPage(activity)
                            if (msg != null) showStatus(msg, longDuration = true)
                        }
                    }
                )

                else -> ModuleTab(
                    innerPadding = innerPadding,
                    scrollBehavior = scrollBehavior,
                    isRefreshing = isRefreshing,
                    modulePackageName = modulePackageName,
                    moduleVersionLabel = moduleVersionLabel,
                    vaStatus = vaStatus,
                    milinkStatus = milinkStatus,
                    mirrorStatus = mirrorStatus,
                    remoteDevices = remoteDevices,
                    rules = forwardRules,
                    vaInstalled = vaInstalled,
                    milinkInstalled = milinkInstalled,
                    mirrorInstalled = mirrorInstalled,
                    launcherVisible = launcherVisible,
                    featureStates = featureStates,
                    frameworkSummary = frameworkSummary,
                    colorSchemeMode = colorSchemeMode,
                    onChangeColorSchemeMode = onChangeColorSchemeMode,
                    onToggleFeature = { key, enabled -> toggleFeature(key, enabled) },
                    onToggleLauncherIcon = { visible ->
                        client.setLauncherIconVisible(visible)
                        launcherVisible = client.isLauncherIconVisible()
                        showStatus(
                            if (visible) "已恢复桌面图标"
                            else "已隐藏桌面图标（可从 LSPosed 或系统设备互联进入）"
                        )
                    },
                    onSwitchTab = { tab -> scope.launch { pagerState.animateScrollToPage(tab) } },
                    onRefreshAll = { refreshAll() },
                    onOpenAppDetails = { pkg -> client.openAppDetailsSettings(pkg) }
                )
            }
        }
    }
}
