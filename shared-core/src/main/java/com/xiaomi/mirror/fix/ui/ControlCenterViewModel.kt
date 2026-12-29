package com.xiaomi.mirror.fix.ui

import android.app.Activity
import android.content.Context
import android.os.Build
import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.xiaomi.mirror.fix.bridge.BridgeProtocol
import com.xiaomi.mirror.fix.bridge.FeatureConfig
import com.xiaomi.mirror.fix.bridge.MilinkNotificationHelper
import com.xiaomi.mirror.fix.hook.ImeBottomHooks
import com.xiaomi.mirror.fix.ui.theme.DEFAULT_CUSTOM_SEED_ARGB
import com.xiaomi.mirror.fix.ui.theme.DEFAULT_DENSITY_SCALE
import com.xiaomi.mirror.fix.ui.theme.KEY_PREDICTIVE_BACK_ENABLED
import com.xiaomi.mirror.fix.ui.theme.NavigationBarStyle
import com.xiaomi.mirror.fix.ui.theme.NavigationTransitionStyle
import com.xiaomi.mirror.fix.ui.theme.PaletteStyleOption
import com.xiaomi.mirror.fix.ui.theme.ThemeAccentPreset
import com.xiaomi.mirror.fix.ui.theme.ThemeBaseMode
import com.xiaomi.mirror.fix.ui.theme.UiAppearanceConfig
import com.xiaomi.mirror.fix.ui.theme.normalizeDensityScale
import com.xiaomi.mirror.fix.ui.update.AppUpdateChecker
import com.xiaomi.mirror.fix.ui.update.UpdateChannel
import com.xiaomi.mirror.fix.ui.update.UpdateCheckResult
import com.xiaomi.mirror.fix.ui.update.UpdateDialogState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.utils.PagerInterceptionMode

data class StatusToastEvent(
    val message: String,
    val longDuration: Boolean = false
)

/**
 * 控制台跨 Tab 共享状态容器与异步业务协调器：
 * 脱离 Composable 生命周期持有宿主机探测快照、开关配置、更新检查与收发历史状态，
 * 在平板旋转/分屏重建时保留实时数据并避免重复拉取。
 */
class ControlCenterViewModel(
    private val appContext: Context
) : ViewModel() {

    class Factory(private val context: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ControlCenterViewModel(context.applicationContext) as T
        }
    }

    private val vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val client = BridgeClient(appContext)
    private val uiPrefs = appContext.getSharedPreferences("mimirror_ui_prefs", Context.MODE_PRIVATE)

    private val _statusEvents = MutableSharedFlow<StatusToastEvent>(extraBufferCapacity = 16)
    val statusEvents: SharedFlow<StatusToastEvent> = _statusEvents.asSharedFlow()

    val moduleVersionLabel: String = client.getModuleVersionLabel()
    val vaInstalled: Boolean = client.isPackageInstalled(BridgeProtocol.VOICEASSIST_PACKAGE)
    val milinkInstalled: Boolean = client.isPackageInstalled(BridgeProtocol.MILINK_PACKAGE)
    val mirrorInstalled: Boolean = client.isPackageInstalled(BridgeProtocol.MIRROR_PACKAGE)
    val phraseInstalled: Boolean = client.isPackageInstalled(BridgeProtocol.PHRASE_PACKAGE)

    var enabledThirdPartyImes by mutableStateOf(detectEnabledThirdPartyImePackages())
        private set

    var appearance by mutableStateOf(loadInitialAppearance())
        private set
    var savedRailExpanded by mutableStateOf(
        if (uiPrefs.contains("ui_rail_expanded")) uiPrefs.getBoolean("ui_rail_expanded", false) else null
    )
        private set
    var solutionMode by mutableStateOf(
        NotificationSolutionMode.fromKey(
            uiPrefs.getString("notification_solution_mode", null),
            MilinkNotificationHelper.isPadBuild()
        )
    )
        private set
    var updateChannel by mutableStateOf(
        UpdateChannel.fromKey(
            uiPrefs.getString("update_channel", null),
            AppUpdateChecker.resolveLocalVersion(appContext).isBeta
        )
    )
        private set
    var autoCheckUpdate by mutableStateOf(uiPrefs.getBoolean("update_auto_check", true))
        private set

    var isRefreshing by mutableStateOf(false)
        private set
    var initialProbeDone by mutableStateOf(false)
        private set
    var milinkStatus by mutableStateOf(MilinkStatusSnapshot())
        private set
    var nativeNotifyState by mutableStateOf(NativeNotifyState())
        private set
    var remoteAppCatalogs by mutableStateOf<Map<String, RemoteAppCatalogSnapshot>>(emptyMap())
        private set
    var vaStatus by mutableStateOf(VoiceAssistStatus())
        private set
    var mirrorStatus by mutableStateOf(MirrorStatus())
        private set
    var remoteDevices by mutableStateOf(emptyList<RemoteDeviceInfo>())
        private set
    var forwardRules by mutableStateOf(emptyList<ForwardRuleInfo>())
        private set
    var installedApps by mutableStateOf(emptyList<InstalledAppInfo>())
        private set
    var launcherVisible by mutableStateOf(client.isLauncherIconVisible())
        private set
    var featureStates by mutableStateOf(
        FeatureConfig.ALL_KEYS.associateWith { key ->
            FeatureConfig.uiGetBoolean(appContext, key, FeatureConfig.getDefaultValue(key))
        }
    )
        private set
    var frameworkSummary by mutableStateOf(FeatureConfig.getUiFrameworkSummary())
        private set
    var scopeManagementSupported by mutableStateOf(FeatureConfig.supportsUiScopeManagement())
        private set
    var serviceBindingPending by mutableStateOf(FeatureConfig.isUiServiceBindingPending())
        private set
    var grantedScopes by mutableStateOf(FeatureConfig.getUiGrantedScopes())
        private set

    var isCheckingUpdate by mutableStateOf(false)
        private set
    var updateStatusSummary by mutableStateOf("点击检查是否有新版本")
        private set
    var updateDialogState by mutableStateOf<UpdateDialogState?>(null)
        private set
    var latestAvailableUpdate by mutableStateOf<UpdateDialogState.Available?>(null)
        private set

    var historySnapshot by mutableStateOf(NotifyHistorySnapshot())
        private set

    var showBackupMenuDialog by mutableStateOf(false)
    var pendingBackupRestore by mutableStateOf<ConfigBackupPayload?>(null)
    var isRestoringBackup by mutableStateOf(false)
        private set

    val isPadDevice: Boolean
        get() = MilinkNotificationHelper.isPadBuild() || nativeNotifyState.isTablet

    private var didInitialLoad = false
    private val uiStateListener = FeatureConfig.UiStateListener {
        syncUiStoreState()
    }

    init {
        syncSolutionModeToConfig(solutionMode)
        FeatureConfig.addUiStateListener(uiStateListener)
        syncUiStoreState()
    }

    override fun onCleared() {
        FeatureConfig.removeUiStateListener(uiStateListener)
        vmScope.cancel()
        super.onCleared()
    }

    fun ensureInitialLoad() {
        if (didInitialLoad) return
        didInitialLoad = true
        refreshAll()
        if (autoCheckUpdate) {
            val lastCheckMs = uiPrefs.getLong("update_last_auto_check_ms", 0L)
            if (System.currentTimeMillis() - lastCheckMs >= 12L * 60L * 60L * 1000L) {
                checkForUpdate(manual = false)
            }
        }
    }

    fun showStatus(message: String, longDuration: Boolean = false) {
        _statusEvents.tryEmit(StatusToastEvent(message, longDuration))
    }

    fun syncUiStoreState() {
        frameworkSummary = FeatureConfig.getUiFrameworkSummary()
        scopeManagementSupported = FeatureConfig.supportsUiScopeManagement()
        serviceBindingPending = FeatureConfig.isUiServiceBindingPending()
        grantedScopes = FeatureConfig.getUiGrantedScopes()
    }

    fun updateAppearance(updated: UiAppearanceConfig) {
        val normalized = updated.copy(densityScale = normalizeDensityScale(updated.densityScale))
        appearance = normalized
        uiPrefs.edit()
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
    }

    fun updateRailExpanded(expanded: Boolean) {
        savedRailExpanded = expanded
        uiPrefs.edit().putBoolean("ui_rail_expanded", expanded).apply()
    }

    fun changeSolutionMode(mode: NotificationSolutionMode, checkScopes: Boolean = true) {
        solutionMode = mode
        uiPrefs.edit().putString("notification_solution_mode", mode.key).apply()
        syncSolutionModeToConfig(mode)
        if (checkScopes && scopeManagementSupported) {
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
    }

    fun changeUpdateChannel(channel: UpdateChannel, recheckManually: Boolean = true) {
        updateChannel = channel
        uiPrefs.edit().putString("update_channel", channel.key).apply()
        if (recheckManually) {
            latestAvailableUpdate = null
            updateStatusSummary = "已切换为「${channel.label}」· 正在检查..."
            checkForUpdate(manual = true, channelOverride = channel)
        }
    }

    fun toggleAutoCheckUpdate(enabled: Boolean) {
        autoCheckUpdate = enabled
        uiPrefs.edit().putBoolean("update_auto_check", enabled).apply()
    }

    fun dismissUpdateDialog() {
        updateDialogState = null
    }

    fun refreshAll() {
        if (isRefreshing) return
        vmScope.launch {
            isRefreshing = true
            try {
                syncUiStoreState()
                enabledThirdPartyImes = detectEnabledThirdPartyImePackages()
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
        vmScope.launch {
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

    fun checkForUpdate(manual: Boolean, channelOverride: UpdateChannel = updateChannel) {
        if (isCheckingUpdate) return
        if (manual) {
            latestAvailableUpdate?.let {
                updateDialogState = it
                return
            }
        }
        vmScope.launch {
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
        BridgeProtocol.PHRASE_PACKAGE -> "常用语/剪贴板"
        "android" -> "系统框架"
        else -> pkg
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

    fun detectEnabledThirdPartyImePackages(): List<String> {
        return try {
            val imm = appContext.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                ?: return emptyList()
            imm.enabledInputMethodList
                .mapNotNull { it.packageName }
                .filter { it.isNotBlank() && !ImeBottomHooks.isMiuiBuiltinIme(it) }
                .distinct()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun toggleFeature(key: String, enabled: Boolean, onApplied: () -> Unit = {}) {
        if (key == FeatureConfig.KEY_UNLOCK_IME_BOTTOM_BAR && enabled) {
            val thirdPartyImes = detectEnabledThirdPartyImePackages()
            enabledThirdPartyImes = thirdPartyImes
            if (scopeManagementSupported) {
                val missingImes = thirdPartyImes.filter { it !in grantedScopes }
                if (missingImes.isNotEmpty()) {
                    requestScopes(missingImes) {
                        FeatureConfig.uiPutBoolean(appContext, key, true)
                        featureStates = featureStates + (key to true)
                        onApplied()
                    }
                    return
                }
            }
            FeatureConfig.uiPutBoolean(appContext, key, true)
            featureStates = featureStates + (key to true)
            if (thirdPartyImes.isEmpty() || !scopeManagementSupported) {
                showStatus(
                    "已开启；请在 LSPosed 中手动勾选目标第三方输入法并强行停止该输入法后生效",
                    longDuration = true
                )
            }
            onApplied()
            return
        }
        val requiredPkgs = if (enabled) {
            FeatureConfig.getRequiredScopesForFeature(key).filter { pkg ->
                when (pkg) {
                    BridgeProtocol.MILINK_PACKAGE -> milinkInstalled
                    BridgeProtocol.PHRASE_PACKAGE -> phraseInstalled
                    BridgeProtocol.MIRROR_PACKAGE -> mirrorInstalled
                    BridgeProtocol.VOICEASSIST_PACKAGE -> vaInstalled
                    else -> true
                }
            }
        } else {
            emptyList()
        }
        if (requiredPkgs.isNotEmpty() && scopeManagementSupported) {
            val missing = requiredPkgs.filter { it !in grantedScopes }
            if (missing.isNotEmpty()) {
                requestScopes(missing) {
                    FeatureConfig.uiPutBoolean(appContext, key, true)
                    featureStates = featureStates + (key to true)
                    onApplied()
                }
                return
            }
        }
        FeatureConfig.uiPutBoolean(appContext, key, enabled)
        featureStates = featureStates + (key to enabled)
        if (enabled && requiredPkgs.isNotEmpty() && !scopeManagementSupported) {
            if (key == FeatureConfig.KEY_UNLOCK_SUPER_CLIPBOARD) {
                showStatus(
                    "已保存开关；请确认已在 LSPosed 勾选「系统框架、设备互联、常用语/剪贴板」并重启生效",
                    longDuration = true
                )
            } else {
                val requiredPkg = requiredPkgs.first()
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
        }
        onApplied()
    }

    fun toggleFocusSystemUiEnhanced(enabled: Boolean) {
        toggleFeature(FeatureConfig.KEY_FOCUS_SYSTEMUI_ENHANCED, enabled) {
            val syncEnabled = featureStates[FeatureConfig.KEY_FORWARD_FOCUS_ISLAND]
                ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_FORWARD_FOCUS_ISLAND)
            if (enabled && !syncEnabled) {
                toggleFeature(FeatureConfig.KEY_FORWARD_FOCUS_ISLAND, true)
            }
        }
    }

    fun toggleUnlockPadNativeNotify(enabled: Boolean) {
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
                        vmScope.launch {
                            nativeNotifyState = client.fetchNativeNotifyState()
                        }
                    } else if (!ok) {
                        showStatus(error?.ifBlank { null } ?: "未授权「设备互联」作用域，无法开启", longDuration = true)
                    }
                }
                return
            }
        }
        toggleFeature(FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY, enabled) {
            vmScope.launch {
                nativeNotifyState = client.fetchNativeNotifyState()
            }
        }
    }

    fun toggleNativeBidirectional(enabled: Boolean) {
        toggleFeature(FeatureConfig.KEY_NATIVE_NOTIFY_BIDIRECTIONAL, enabled) {
            vmScope.launch {
                if (enabled) {
                    client.callMilinkNotif("start_native_notify_discovery")
                }
                nativeNotifyState = client.fetchNativeNotifyState()
            }
        }
    }

    fun togglePadReceiveState(enabled: Boolean) {
        vmScope.launch {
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
    }

    fun startNativeDiscovery() {
        vmScope.launch {
            val res = client.callMilinkNotif("start_native_notify_discovery")
            showStatus(
                if (res.ok) "正在搜索附近同账号设备"
                else "搜索失败: ${res.error}",
                longDuration = !res.ok
            )
            nativeNotifyState = client.fetchNativeNotifyState()
        }
    }

    fun openNativeNotificationSettings(activity: Activity?) {
        vmScope.launch {
            val milinkMissing = scopeManagementSupported && BridgeProtocol.MILINK_PACKAGE !in grantedScopes
            val msg = client.openFeatureNotificationPage(activity, milinkMissing)
            if (msg != null) showStatus(msg, longDuration = true)
        }
    }

    fun fetchRemoteApps(deviceId: String, forceRefresh: Boolean) {
        vmScope.launch {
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
    }

    fun saveNativeSubscription(deviceId: String, packages: List<String>) {
        vmScope.launch {
            val payload = JSONObject()
                .put("deviceId", deviceId)
                .put("packages", JSONArray(packages))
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
    }

    fun setNativeDeviceSwitch(feature: String, deviceId: String, enabled: Boolean) {
        vmScope.launch {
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
    }

    fun removeNativeSubscription(feature: String, deviceId: String) {
        vmScope.launch {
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
    }

    fun refreshVoiceAssistDevices() {
        vmScope.launch {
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
    }

    fun grantNls() {
        vmScope.launch {
            val res = client.callVoiceAssist("grant_nls")
            val ok = res.ok && res.data.optBoolean("granted", false)
            showStatus(
                if (ok) "已授予超级小爱通知使用权"
                else "自动授权未生效，可前往系统设置手动开启: ${res.data.optString("error", res.error)}",
                longDuration = !ok
            )
            refreshVoiceAssistSnapshot()
        }
    }

    fun toggleLegacyShareNotification(newVal: Boolean) {
        vmScope.launch {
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
    }

    fun upsertRule(target: RemoteDeviceInfo, oldRuleId: String?, draft: PresetAppCatalog.RuleDraft) {
        vmScope.launch {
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
            refreshVoiceAssistSnapshot()
        }
    }

    fun deleteRule(rule: ForwardRuleInfo) {
        vmScope.launch {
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
            refreshVoiceAssistSnapshot()
        }
    }

    fun clearRules() {
        vmScope.launch {
            val payload = JSONObject().put("revokePermissions", true)
            val res = client.callVoiceAssist("clear_rules", payload)
            showStatus(
                if (res.ok) "已清空全部转发规则并收回授权"
                else "清空失败: ${res.error}",
                longDuration = !res.ok
            )
            refreshVoiceAssistSnapshot()
        }
    }

    fun saveIncomingBlockedPackages(packages: List<String>) {
        vmScope.launch {
            val payload = JSONObject().put("packages", JSONArray(packages))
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
            refreshVoiceAssistSnapshot()
        }
    }

    fun toggleBlockIncomingPackage(pkg: String, shouldBlock: Boolean) {
        vmScope.launch {
            val current = vaStatus.blockedIncomingPackages.toMutableList()
            if (shouldBlock) {
                if (pkg !in current) current.add(pkg)
            } else {
                current.removeAll { it == pkg }
            }
            val payload = JSONObject().put("packages", JSONArray(current))
            val res = client.callVoiceAssist("set_incoming_blocked_packages", payload)
            val actionLabel = if (shouldBlock) "加入本机拒收" else "移出本机拒收"
            showStatus(
                if (res.ok) "已将 $pkg $actionLabel" else "${actionLabel}失败: ${res.error}",
                longDuration = !res.ok
            )
            if (res.ok) {
                refreshVoiceAssistSnapshot()
            }
        }
    }

    fun toggleConnectivity(key: String, newVal: Boolean, forceSecure: Boolean) {
        vmScope.launch {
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
    }

    fun toggleCast(key: String, newVal: Boolean) {
        vmScope.launch {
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
    }

    fun setDesktopPosition(pos: String) {
        vmScope.launch {
            val payload = JSONObject().put("position", pos)
            val res = client.callMilink("set_desktop_position", payload)
            showStatus(
                if (res.ok) "妙享桌面默认位置已更新"
                else "设置失败: ${res.error}",
                longDuration = !res.ok
            )
            milinkStatus = client.fetchMilinkSnapshot()
        }
    }

    fun runAdvancedHandler(handler: String, payload: JSONObject, onResult: (String, String) -> Unit) {
        vmScope.launch {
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
    }

    fun toggleFeatureDevice(feature: String, deviceId: String, newEnabled: Boolean) {
        vmScope.launch {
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
    }

    fun queryFeatureDevice(feature: String, deviceId: String, onResult: (String) -> Unit) {
        vmScope.launch {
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
    }

    fun deleteAllowedDevice(feature: String, deviceId: String) {
        vmScope.launch {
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
    }

    fun openMilinkSettings(activity: Activity?) {
        vmScope.launch {
            val milinkMissing = scopeManagementSupported && BridgeProtocol.MILINK_PACKAGE !in grantedScopes
            val msg = client.openMilinkSettingsPage(activity, milinkMissing)
            if (msg != null) showStatus(msg, longDuration = true)
        }
    }

    fun toggleLauncherIcon(visible: Boolean) {
        client.setLauncherIconVisible(visible)
        launcherVisible = client.isLauncherIconVisible()
        showStatus(
            if (visible) "已恢复桌面图标"
            else "已隐藏桌面图标（可从 LSPosed 或「设置 > 设备互联」打开）"
        )
    }

    fun clearHistory(channel: String?) {
        vmScope.launch {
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
    }

    fun deleteHistoryEntry(entry: NotifyHistoryEntry) {
        vmScope.launch {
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
    }

    fun updateHistoryConfig(newEnabled: Boolean?, newHideContent: Boolean?) {
        vmScope.launch {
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
    }

    fun toggleHistoryDebugLog(next: Boolean) {
        vmScope.launch {
            historySnapshot = historySnapshot.copy(debugLog = next)
            val (ok, err) = client.setHistoryConfig(null, null, next)
            if (!ok) {
                showStatus("保存调试设置失败: $err", longDuration = true)
            }
            refreshHistory(silent = true)
        }
    }

    fun updateHistoryRetention(policy: HistoryRetentionPolicy) {
        vmScope.launch {
            historySnapshot = client.updateHistoryRetention(policy, historySnapshot)
        }
    }

    private fun installedVersionName(pkg: String): String = runCatching {
        appContext.packageManager.getPackageInfo(pkg, 0).versionName?.takeIf { it.isNotBlank() } ?: "未知"
    }.getOrDefault("未安装")

    fun buildExportEnvSummary(): String {
        val bypassAll = featureStates[FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN]
            ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN)
        val bypassFocus = featureStates[FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN_FOCUS]
            ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN_FOCUS)
        val syncFocus = featureStates[FeatureConfig.KEY_FORWARD_FOCUS_ISLAND]
            ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_FORWARD_FOCUS_ISLAND)
        val sysuiEnh = featureStates[FeatureConfig.KEY_FOCUS_SYSTEMUI_ENHANCED]
            ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_FOCUS_SYSTEMUI_ENHANCED)
        val nativeAll = featureStates[FeatureConfig.KEY_NATIVE_NOTIFY_ALL_APPS]
            ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_NATIVE_NOTIFY_ALL_APPS)
        val nativeBypassLock = featureStates[FeatureConfig.KEY_NATIVE_NOTIFY_BYPASS_LOCKSCREEN]
            ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_NATIVE_NOTIFY_BYPASS_LOCKSCREEN)
        val padUnlock = featureStates[FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY]
            ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY)
        val nativeBidir = featureStates[FeatureConfig.KEY_NATIVE_NOTIFY_BIDIRECTIONAL]
            ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_NATIVE_NOTIFY_BIDIRECTIONAL)
        val throttle = featureStates[FeatureConfig.KEY_THROTTLE_BURST_PROGRESS]
            ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_THROTTLE_BURST_PROGRESS)
        val vaVer = installedVersionName(BridgeProtocol.VOICEASSIST_PACKAGE)
        val milinkVer = installedVersionName(BridgeProtocol.MILINK_PACKAGE)
        val mirrorVer = installedVersionName(BridgeProtocol.MIRROR_PACKAGE)
        return "${Build.MANUFACTURER} ${Build.MODEL} / Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})" +
            " | $moduleVersionLabel (${appContext.packageName})" +
            " | 方案=${solutionMode.key}, 规则=${forwardRules.size}" +
            " | 开关[亮屏=$bypassAll, 亮屏超级岛=$bypassFocus, 超级岛=$syncFocus, 系统界面增强=$sysuiEnh, 全部应用=$nativeAll, 原生亮屏=$nativeBypassLock, 平板解锁=$padUnlock, 双向发现=$nativeBidir, 节流=$throttle, 调试日志=${historySnapshot.debugLog}]" +
            " | 宿主[小爱=$vaVer(alive=${vaStatus.alive},nls=${vaStatus.nlsGranted},listener=${vaStatus.hasListener},devSvc=${vaStatus.hasDeviceService}), " +
            "互联=$milinkVer(alive=${milinkStatus.alive}), 跨屏=$mirrorVer(alive=${mirrorStatus.alive})]"
    }

    fun buildBackupJson(): String {
        val (histEnabled, histHide, histDebug) = client.getHistorySettings()
        val app = appearance
        val backupAppearance = BackupAppearanceData(
            baseMode = app.baseMode.key,
            monetEnabled = app.monetEnabled,
            accentPreset = app.accentPreset.key,
            customSeedArgb = app.customSeedArgb,
            paletteStyle = app.paletteStyle.key,
            useSpec2025 = app.useSpec2025,
            pureBlack = app.pureBlack,
            glassEffectsEnabled = app.glassEffectsEnabled,
            barStyle = app.barStyle.key,
            squircleEnabled = app.squircleEnabled,
            scrollEndHapticEnabled = app.scrollEndHapticEnabled,
            pageUserScrollEnabled = app.pageUserScrollEnabled,
            predictiveBackEnabled = app.predictiveBackEnabled,
            navigationTransitionStyle = app.navigationTransitionStyle.key,
            swipeDismissEnabled = app.swipeDismissEnabled,
            pagerInterceptionMode = app.pagerInterceptionMode.name,
            densityScale = app.densityScale
        )
        val uiSettings = BackupUiSettings(
            solutionMode = solutionMode.key,
            updateChannel = updateChannel.key,
            autoCheckUpdate = autoCheckUpdate,
            historyEnabled = histEnabled,
            historyHideContent = histHide,
            historyDebugLog = histDebug,
            historyRetention = client.getHistoryRetentionPolicy().key,
            appearance = backupAppearance
        )
        val payload = ConfigBackupPayload(
            version = ConfigBackupCodec.CURRENT_VERSION,
            exportedAtMs = System.currentTimeMillis(),
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            moduleVersion = moduleVersionLabel,
            features = featureStates,
            ui = uiSettings,
            blockedIncomingPackages = if (vaStatus.alive) vaStatus.blockedIncomingPackages else null,
            forwardRules = if (vaStatus.alive) forwardRules else null
        )
        return ConfigBackupCodec.serialize(payload)
    }

    fun parseImportedBackup(rawJson: String) {
        when (val parsed = ConfigBackupCodec.parse(rawJson)) {
            is ConfigBackupParseResult.Ok -> {
                pendingBackupRestore = parsed.payload
            }
            is ConfigBackupParseResult.Error -> {
                showStatus(parsed.message, longDuration = true)
            }
        }
    }

    fun restoreBackup(payload: ConfigBackupPayload) {
        if (isRestoringBackup) return
        vmScope.launch {
            isRestoringBackup = true
            try {
                if (payload.features.isNotEmpty()) {
                    val updatedMap = featureStates.toMutableMap()
                    payload.features.forEach { (key, value) ->
                        if (key in FeatureConfig.ALL_KEYS) {
                            FeatureConfig.uiPutBoolean(appContext, key, value)
                            updatedMap[key] = value
                        }
                    }
                    featureStates = updatedMap
                }

                payload.ui?.let { ui ->
                    ui.appearance?.let { app ->
                        val gestureMode = runCatching {
                            PagerInterceptionMode.valueOf(app.pagerInterceptionMode)
                        }.getOrDefault(PagerInterceptionMode.CrossAxis)
                        updateAppearance(
                            UiAppearanceConfig(
                                baseMode = ThemeBaseMode.fromKey(app.baseMode),
                                monetEnabled = app.monetEnabled,
                                accentPreset = ThemeAccentPreset.fromKey(app.accentPreset),
                                customSeedArgb = app.customSeedArgb,
                                paletteStyle = PaletteStyleOption.fromKey(app.paletteStyle),
                                useSpec2025 = app.useSpec2025,
                                pureBlack = app.pureBlack,
                                glassEffectsEnabled = app.glassEffectsEnabled,
                                barStyle = NavigationBarStyle.fromKey(app.barStyle),
                                squircleEnabled = app.squircleEnabled,
                                scrollEndHapticEnabled = app.scrollEndHapticEnabled,
                                pageUserScrollEnabled = app.pageUserScrollEnabled,
                                predictiveBackEnabled = app.predictiveBackEnabled,
                                navigationTransitionStyle = NavigationTransitionStyle.fromKey(app.navigationTransitionStyle),
                                swipeDismissEnabled = app.swipeDismissEnabled,
                                pagerInterceptionMode = gestureMode,
                                densityScale = app.densityScale
                            )
                        )
                    }
                    ui.solutionMode?.let { modeKey ->
                        changeSolutionMode(NotificationSolutionMode.fromKey(modeKey, isPadDevice), checkScopes = false)
                    }
                    ui.updateChannel?.let { channelKey ->
                        changeUpdateChannel(
                            UpdateChannel.fromKey(channelKey, AppUpdateChecker.resolveLocalVersion(appContext).isBeta),
                            recheckManually = false
                        )
                    }
                    ui.autoCheckUpdate?.let { toggleAutoCheckUpdate(it) }
                    ui.historyRetention?.let { retKey ->
                        historySnapshot = client.updateHistoryRetention(
                            HistoryRetentionPolicy.fromKey(retKey),
                            historySnapshot
                        )
                    }
                    if (ui.historyEnabled != null || ui.historyHideContent != null || ui.historyDebugLog != null) {
                        client.setHistoryConfig(ui.historyEnabled, ui.historyHideContent, ui.historyDebugLog)
                        historySnapshot = historySnapshot.copy(
                            enabled = ui.historyEnabled ?: historySnapshot.enabled,
                            hideContent = ui.historyHideContent ?: historySnapshot.hideContent,
                            debugLog = ui.historyDebugLog ?: historySnapshot.debugLog
                        )
                    }
                }

                var restoredRules = 0
                var restoredBlocked = 0
                var vaSkipped = false
                val hasVaPayload = payload.blockedIncomingPackages != null || !payload.forwardRules.isNullOrEmpty()
                if (hasVaPayload) {
                    if (vaStatus.alive) {
                        payload.blockedIncomingPackages?.let { pkgs ->
                            val res = client.callVoiceAssist(
                                "set_incoming_blocked_packages",
                                JSONObject().put("packages", JSONArray(pkgs))
                            )
                            if (res.ok) {
                                restoredBlocked = pkgs.size
                            }
                        }
                        val nonSelfDevices = remoteDevices.filterNot { it.isCurrentDevice }
                        payload.forwardRules?.forEach { rule ->
                            val matchedDevice = nonSelfDevices.find { it.deviceId == rule.targetId }
                                ?: nonSelfDevices.find { rule.targetName.isNotBlank() && it.name == rule.targetName }
                            val targetId = matchedDevice?.deviceId ?: rule.targetId
                            val targetName = matchedDevice?.name ?: rule.targetName
                            if (targetId.isNotBlank()) {
                                val existingRule = forwardRules.find {
                                    it.targetId == targetId && it.ruleText == rule.ruleText
                                }
                                val req = ConfigBackupCodec.buildUpsertRulePayload(
                                    rule = rule,
                                    localDeviceId = vaStatus.localDeviceId,
                                    localDeviceName = vaStatus.localDeviceName,
                                    resolvedTargetId = targetId,
                                    resolvedTargetName = targetName,
                                    oldRuleId = existingRule?.ruleId
                                )
                                val res = client.callVoiceAssist("upsert_rule", req)
                                if (res.ok) restoredRules += 1
                            }
                        }
                    } else {
                        vaSkipped = true
                    }
                }

                pendingBackupRestore = null
                refreshAll()
                val msg = buildString {
                    append("配置已恢复（开关 ${payload.features.size} 项")
                    if (restoredRules > 0) append("，规则 $restoredRules 条")
                    if (restoredBlocked > 0) append("，拒收 $restoredBlocked 项")
                    append("）")
                    if (vaSkipped) append("；超级小爱未连接，已跳过规则与拒收名单")
                }
                showStatus(msg, longDuration = vaSkipped)
            } finally {
                isRestoringBackup = false
            }
        }
    }

    private suspend fun refreshVoiceAssistSnapshot() {
        val (vs, pair) = client.fetchVoiceAssistState()
        vaStatus = vs
        remoteDevices = pair.first
        forwardRules = pair.second
    }

    private fun syncSolutionModeToConfig(mode: NotificationSolutionMode) {
        FeatureConfig.uiPutBoolean(
            appContext,
            FeatureConfig.KEY_SOLUTION_VOICEASSIST_ENABLED,
            mode != NotificationSolutionMode.NATIVE_ONLY
        )
        FeatureConfig.uiPutBoolean(
            appContext,
            FeatureConfig.KEY_SOLUTION_NATIVE_ENABLED,
            mode != NotificationSolutionMode.VOICEASSIST_ONLY
        )
    }

    private fun loadInitialAppearance(): UiAppearanceConfig {
        val legacyModeName = uiPrefs.getString("color_scheme_mode", null)
        val legacyMode = legacyModeName?.let { runCatching { ColorSchemeMode.valueOf(it) }.getOrNull() }
        val initialBaseMode = if (uiPrefs.contains("theme_base_mode")) {
            ThemeBaseMode.fromKey(uiPrefs.getString("theme_base_mode", null))
        } else {
            when (legacyMode) {
                ColorSchemeMode.Light, ColorSchemeMode.MonetLight -> ThemeBaseMode.LIGHT
                ColorSchemeMode.Dark, ColorSchemeMode.MonetDark -> ThemeBaseMode.DARK
                else -> ThemeBaseMode.SYSTEM
            }
        }
        val initialMonetEnabled = if (uiPrefs.contains("theme_monet_enabled")) {
            uiPrefs.getBoolean("theme_monet_enabled", false)
        } else {
            false
        }
        val initialGestureMode = runCatching {
            PagerInterceptionMode.valueOf(
                uiPrefs.getString("ui_pager_gesture_mode", PagerInterceptionMode.CrossAxis.name)
                    ?: PagerInterceptionMode.CrossAxis.name
            )
        }.getOrDefault(PagerInterceptionMode.CrossAxis)
        return UiAppearanceConfig(
            baseMode = initialBaseMode,
            monetEnabled = initialMonetEnabled,
            accentPreset = ThemeAccentPreset.fromKey(uiPrefs.getString("theme_accent_preset", null)),
            customSeedArgb = uiPrefs.getLong("theme_custom_seed_argb", DEFAULT_CUSTOM_SEED_ARGB),
            paletteStyle = PaletteStyleOption.fromKey(uiPrefs.getString("theme_palette_style", null)),
            useSpec2025 = uiPrefs.getBoolean("theme_spec_2025", true),
            pureBlack = uiPrefs.getBoolean("theme_pure_black", false),
            glassEffectsEnabled = uiPrefs.getBoolean("ui_glass_enabled", true),
            barStyle = NavigationBarStyle.fromKey(uiPrefs.getString("ui_bar_style", null)),
            squircleEnabled = uiPrefs.getBoolean("ui_squircle_enabled", true),
            scrollEndHapticEnabled = uiPrefs.getBoolean("ui_scroll_end_haptic", true),
            pageUserScrollEnabled = uiPrefs.getBoolean("ui_page_user_scroll", true),
            predictiveBackEnabled = uiPrefs.getBoolean(KEY_PREDICTIVE_BACK_ENABLED, true),
            navigationTransitionStyle = NavigationTransitionStyle.fromKey(
                uiPrefs.getString("ui_nav_transition_style", null)
            ),
            swipeDismissEnabled = uiPrefs.getBoolean("ui_swipe_dismiss_enabled", true),
            pagerInterceptionMode = initialGestureMode,
            densityScale = normalizeDensityScale(uiPrefs.getFloat("ui_density_scale", DEFAULT_DENSITY_SCALE))
        )
    }
}
