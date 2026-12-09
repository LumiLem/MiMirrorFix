package com.xiaomi.mirror.fix.ui

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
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
import com.xiaomi.mirror.fix.bridge.BridgeProtocol
import com.xiaomi.mirror.fix.bridge.FeatureConfig
import com.xiaomi.mirror.fix.bridge.MilinkNotificationHelper
import com.xiaomi.mirror.fix.ui.components.AppStatusColors
import com.xiaomi.mirror.fix.ui.components.AppSymbols
import com.xiaomi.mirror.fix.ui.layout.AdaptiveDropdownPreference
import com.xiaomi.mirror.fix.ui.layout.AdaptiveTabScaffold
import com.xiaomi.mirror.fix.ui.layout.LocalIsWideScreen
import com.xiaomi.mirror.fix.ui.theme.AppearanceDialogs
import com.xiaomi.mirror.fix.ui.theme.LocalAppDarkMode
import com.xiaomi.mirror.fix.ui.theme.UiAppearanceConfig
import com.xiaomi.mirror.fix.ui.theme.appearanceSettingsItems
import com.xiaomi.mirror.fix.ui.theme.rememberAppearanceDialogsState
import com.xiaomi.mirror.fix.ui.update.UpdateChannel
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType

@Composable
fun ModuleTab(
    outerPadding: PaddingValues,
    modulePackageName: String,
    moduleVersionLabel: String,
    vaStatus: VoiceAssistStatus,
    milinkStatus: MilinkStatusSnapshot,
    mirrorStatus: MirrorStatus,
    nativeNotifyState: NativeNotifyState,
    solutionMode: NotificationSolutionMode,
    remoteDevices: List<RemoteDeviceInfo>,
    rules: List<ForwardRuleInfo>,
    vaInstalled: Boolean,
    milinkInstalled: Boolean,
    mirrorInstalled: Boolean,
    launcherVisible: Boolean,
    featureStates: Map<String, Boolean>,
    frameworkSummary: String,
    isInitializing: Boolean,
    scopeManagementSupported: Boolean,
    grantedScopes: Set<String>,
    appearance: UiAppearanceConfig,
    updateChannel: UpdateChannel,
    autoCheckUpdate: Boolean,
    isCheckingUpdate: Boolean,
    updateStatusSummary: String,
    onUpdateAppearance: (UiAppearanceConfig) -> Unit,
    onChangeUpdateChannel: (UpdateChannel) -> Unit,
    onToggleAutoCheckUpdate: (Boolean) -> Unit,
    onCheckUpdate: () -> Unit,
    onOpenReleasesPage: () -> Unit,
    onToggleFeature: (String, Boolean) -> Unit,
    onToggleLauncherIcon: (Boolean) -> Unit,
    onSwitchTab: (Int) -> Unit,
    onRefreshAll: () -> Unit,
    onRequestScope: (List<String>) -> Unit,
    onOpenAppDetails: (String) -> Unit
) {
    val isDark = LocalAppDarkMode.current
    val isWideScreen = LocalIsWideScreen.current
    val shaderSupported = isRuntimeShaderSupported()
    val appearanceDialogsState = rememberAppearanceDialogsState(
        appearance = appearance,
        onUpdateAppearance = onUpdateAppearance
    )

    val mountedCount = listOf(mirrorStatus.alive, milinkStatus.alive, vaStatus.alive).count { it }
    val archLabel = if (modulePackageName == BridgeProtocol.PKG_LIBXPOSED) {
        "现代 Xposed (API 102)"
    } else {
        "传统 Xposed (API 82)"
    }
    val isActivated = mountedCount > 0
    val enabledConnectivityCount = remember(milinkStatus) {
        milinkStatus.connectivity.count { it.checked }
    }
    val nativeReceiveCount = remember(nativeNotifyState) {
        nativeNotifyState.receiveSubscriptions.count { it.apps.isNotEmpty() }
    }
    val nativeSendCount = nativeNotifyState.sendSubscriptions.size
    val isPadDevice = remember(nativeNotifyState.isTablet) {
        MilinkNotificationHelper.isPadBuild() || nativeNotifyState.isTablet
    }
    val systemUiEnhanced = featureStates[FeatureConfig.KEY_FOCUS_SYSTEMUI_ENHANCED]
        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_FOCUS_SYSTEMUI_ENHANCED)
    val padNativeUnlocked = featureStates[FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY]
        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY)
    val lowVersionMirrorFixEnabled = listOf(
        FeatureConfig.KEY_FIX_LOCK_PASSWORD,
        FeatureConfig.KEY_FIX_TRANSITION_READY,
        FeatureConfig.KEY_FIX_SUBSCREEN_SUPPORT,
        FeatureConfig.KEY_FIX_FOREGROUND_COMPAT
    ).any { featureStates[it] ?: FeatureConfig.getDefaultValue(it) }
    val systemServerFixEnabled = featureStates[FeatureConfig.KEY_FIX_SYSTEM_SERVER_TASK]
        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_FIX_SYSTEM_SERVER_TASK)
    val isLowVersionCompat = FeatureConfig.isLowVersionCompatSdk()
    val anyCompatFixEnabled = lowVersionMirrorFixEnabled || systemServerFixEnabled
    var showCompatFixesExpanded by remember { mutableStateOf(false) }

    val renderOverviewFixesAndScopes: LazyListScope.() -> Unit = {
        item(key = "module_bento") {
            Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                ModuleStatusBentoGrid(
                    isActivated = isActivated,
                    isDark = isDark,
                    mountedCount = mountedCount,
                    versionLabel = "$moduleVersionLabel\n$archLabel",
                    solutionMode = solutionMode,
                    activeRuleCount = rules.count { it.status == "active" && !it.paused },
                    nativeReceiveCount = nativeReceiveCount,
                    nativeSendCount = nativeSendCount,
                    enabledSwitchCount = enabledConnectivityCount,
                    remoteDeviceCount = remoteDevices.count { !it.isCurrentDevice },
                    onRefresh = onRefreshAll,
                    onClickRules = { onSwitchTab(0) },
                    onClickSwitches = { onSwitchTab(1) }
                )
            }
        }

        val missingCoreScopes = buildList {
            if (milinkInstalled && BridgeProtocol.MILINK_PACKAGE !in grantedScopes) {
                add(BridgeProtocol.MILINK_PACKAGE to "设备互联")
            }
            if (solutionMode != NotificationSolutionMode.NATIVE_ONLY &&
                vaInstalled && BridgeProtocol.VOICEASSIST_PACKAGE !in grantedScopes
            ) {
                add(BridgeProtocol.VOICEASSIST_PACKAGE to "超级小爱")
            }
        }
        val missingFeatureScopes = buildList {
            if (isPadDevice && systemUiEnhanced && BridgeProtocol.SYSTEMUI_PACKAGE !in grantedScopes) {
                add(BridgeProtocol.SYSTEMUI_PACKAGE to "系统界面")
            }
            if (isPadDevice && mirrorInstalled &&
                (padNativeUnlocked || solutionMode != NotificationSolutionMode.VOICEASSIST_ONLY) &&
                BridgeProtocol.MIRROR_PACKAGE !in grantedScopes
            ) {
                add(BridgeProtocol.MIRROR_PACKAGE to "跨屏协同")
            }
        }
        val stalePackages = buildList {
            if (milinkStatus.alive && milinkStatus.needsRestart) {
                add(BridgeProtocol.MILINK_PACKAGE to "设备互联")
            }
            if (vaStatus.alive && vaStatus.needsRestart) {
                add(BridgeProtocol.VOICEASSIST_PACKAGE to "超级小爱")
            }
            if (mirrorStatus.alive && mirrorStatus.needsRestart) {
                add(BridgeProtocol.MIRROR_PACKAGE to "跨屏协同")
            }
        }
        val needsNlsAlert = solutionMode != NotificationSolutionMode.NATIVE_ONLY && vaStatus.alive && !vaStatus.nlsGranted
        val needsFeatureScopeAlert = isActivated && scopeManagementSupported && missingFeatureScopes.isNotEmpty()
        if (!isInitializing && (!isActivated || stalePackages.isNotEmpty() || needsNlsAlert || needsFeatureScopeAlert)) {
            item(key = "module_alert") {
                val canRequestCore = !isActivated && scopeManagementSupported && missingCoreScopes.isNotEmpty()
                val alertTitle = when {
                    canRequestCore -> "尚未勾选所需作用域"
                    !isActivated && scopeManagementSupported -> "作用域已勾选 · 待重启生效"
                    !isActivated -> "暂未检测到应用连接"
                    stalePackages.isNotEmpty() -> "部分应用需要重启生效"
                    needsNlsAlert -> "超级小爱通知权限未开启"
                    else -> "已启用功能缺少对应作用域"
                }
                val alertBody = when {
                    canRequestCore ->
                        "当前未勾选「${missingCoreScopes.joinToString("、") { it.second }}」作用域，点击向 LSPosed 一键申请。"
                    !isActivated && scopeManagementSupported ->
                        "核心作用域已勾选，请在下方作用域列表点击对应应用「强行停止」重启，或点击此处刷新。"
                    !isActivated ->
                        "请在 LSPosed 按需勾选下方对应作用域，并点击应用详情「强行停止」重启使其生效。"
                    stalePackages.isNotEmpty() ->
                        "模块刚更新，「${stalePackages.joinToString("、") { it.second }}」仍在运行旧版本，点击前往强行停止重启。"
                    needsNlsAlert ->
                        "开启超级小爱的通知使用权后，才能实时转发通知。点击前往「跨设备通知」授权。"
                    else ->
                        "当前已开启功能需要「${missingFeatureScopes.joinToString("、") { it.second }}」作用域，点击向 LSPosed 申请。"
                }
                val alertClick: () -> Unit = when {
                    canRequestCore -> ({ onRequestScope(missingCoreScopes.map { it.first }) })
                    !isActivated -> onRefreshAll
                    stalePackages.isNotEmpty() -> ({ onOpenAppDetails(stalePackages.first().first) })
                    needsNlsAlert -> ({ onSwitchTab(0) })
                    else -> ({ onRequestScope(missingFeatureScopes.map { it.first }) })
                }
                Card(
                    modifier = Modifier
                        .animateItem()
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    colors = CardDefaults.defaultColors(
                        color = MiuixTheme.colorScheme.errorContainer,
                        contentColor = MiuixTheme.colorScheme.onErrorContainer
                    ),
                    pressFeedbackType = PressFeedbackType.Tilt,
                    onClick = alertClick
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = alertTitle,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            text = alertBody,
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                        )
                    }
                }
            }
        }

        val coreFixesTitle = if (isLowVersionCompat) {
            "跨屏协同修复（Android ${Build.VERSION.RELEASE} 已默认开启）"
        } else {
            "低版本跨屏协同修复"
        }
        item(key = "core_fixes_title") { SmallTitle(text = coreFixesTitle, modifier = Modifier.animateItem()) }

        item(key = "core_fixes_card") {
            Card(
                modifier = Modifier
                    .animateItem()
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                if (!isLowVersionCompat && !anyCompatFixEnabled) {
                    SwitchPreference(
                        title = "展开低版本兼容修复（Android 13–15）",
                        summary = "当前系统无需启用，默认全部关闭；如有旧版兼容问题可展开调整",
                        checked = showCompatFixesExpanded,
                        onCheckedChange = { showCompatFixesExpanded = it }
                    )
                    if (showCompatFixesExpanded) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }
                if (isLowVersionCompat || anyCompatFixEnabled || showCompatFixesExpanded) {
                    SwitchPreference(
                        title = "屏蔽「请先设置锁屏密码」误报",
                        summary = "关闭误判的锁屏密码提醒弹窗，兼容新版与旧版跨屏协同",
                        checked = featureStates[FeatureConfig.KEY_FIX_LOCK_PASSWORD]
                            ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_FIX_LOCK_PASSWORD),
                        onCheckedChange = { onToggleFeature(FeatureConfig.KEY_FIX_LOCK_PASSWORD, it) }
                    )
                    SwitchPreference(
                        title = "修复旧版系统连接一直转圈",
                        summary = "解决旧版系统开启跨屏协同后卡在准备状态无法连接的问题",
                        checked = featureStates[FeatureConfig.KEY_FIX_TRANSITION_READY]
                            ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_FIX_TRANSITION_READY),
                        onCheckedChange = { onToggleFeature(FeatureConfig.KEY_FIX_TRANSITION_READY, it) }
                    )
                    SwitchPreference(
                        title = "解除小窗镜像应用限制",
                        summary = "允许所有应用从小窗直接投屏到电脑或平板继续使用",
                        checked = featureStates[FeatureConfig.KEY_FIX_SUBSCREEN_SUPPORT]
                            ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_FIX_SUBSCREEN_SUPPORT),
                        onCheckedChange = { onToggleFeature(FeatureConfig.KEY_FIX_SUBSCREEN_SUPPORT, it) }
                    )
                    SwitchPreference(
                        title = "Android 13 前台窗口兼容",
                        summary = if (FeatureConfig.isAndroid13OrLower()) {
                            "Android 13 已默认开启，兼容切换跨屏窗口时的字段缺失"
                        } else {
                            "兼容旧系统切换跨屏窗口时的字段缺失（Android 14+ 自动跳过）"
                        },
                        checked = featureStates[FeatureConfig.KEY_FIX_FOREGROUND_COMPAT]
                            ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_FIX_FOREGROUND_COMPAT),
                        onCheckedChange = { onToggleFeature(FeatureConfig.KEY_FIX_FOREGROUND_COMPAT, it) }
                    )
                    SwitchPreference(
                        title = "系统跨屏窗口迁移与权限解锁",
                        summary = "允许应用窗口无缝迁移至跨屏虚拟屏，修改后即时或重启生效",
                        checked = featureStates[FeatureConfig.KEY_FIX_SYSTEM_SERVER_TASK]
                            ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_FIX_SYSTEM_SERVER_TASK),
                        onCheckedChange = { onToggleFeature(FeatureConfig.KEY_FIX_SYSTEM_SERVER_TASK, it) }
                    )
                }
            }
        }

        item(key = "scopes_title") { SmallTitle(text = "作用域状态（按需勾选，点击可申请或重启）", modifier = Modifier.animateItem()) }

        item(key = "scopes_card") {
            Card(
                modifier = Modifier
                    .animateItem()
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                val milinkGranted = scopeManagementSupported && BridgeProtocol.MILINK_PACKAGE in grantedScopes
                val milinkMissing = scopeManagementSupported && milinkInstalled && !milinkGranted
                ArrowPreference(
                    title = "${BridgeProtocol.MILINK_PACKAGE} (设备互联)",
                    summary = when {
                        !milinkInstalled -> "未安装\n负责原生跨设备通知与设备互联管理"
                        milinkMissing -> "未勾选作用域 · 点击向 LSPosed 申请\n负责原生跨设备通知与设备互联管理"
                        milinkStatus.alive && milinkStatus.needsRestart -> "模块已更新 · 点击前往重启后生效\n负责原生跨设备通知与设备互联管理"
                        milinkStatus.alive -> "${if (milinkGranted) "已勾选 · " else ""}已连接 (PID ${milinkStatus.pid}) · 点击重启\n负责原生跨设备通知与设备互联管理"
                        milinkGranted -> "已勾选 · 待重启生效 · 点击打开应用详情\n负责原生跨设备通知与设备互联管理"
                        else -> "未连接 · 请在 LSPosed 勾选后点击重启\n负责原生跨设备通知与设备互联管理"
                    },
                    onClick = {
                        if (milinkMissing) {
                            onRequestScope(listOf(BridgeProtocol.MILINK_PACKAGE))
                        } else {
                            onOpenAppDetails(BridgeProtocol.MILINK_PACKAGE)
                        }
                    }
                )

                val vaGranted = scopeManagementSupported && BridgeProtocol.VOICEASSIST_PACKAGE in grantedScopes
                val vaMissing = scopeManagementSupported && vaInstalled && !vaGranted
                ArrowPreference(
                    title = "${BridgeProtocol.VOICEASSIST_PACKAGE} (超级小爱)",
                    summary = when {
                        !vaInstalled -> "未安装\n不影响原生通知与设备互联管理"
                        vaMissing -> "未勾选作用域 · 点击向 LSPosed 申请\n负责超级小爱转发规则管理与焦点样式同步"
                        vaStatus.alive && vaStatus.needsRestart -> "模块已更新 · 点击前往重启后生效\n负责超级小爱转发规则管理与焦点样式同步"
                        vaStatus.alive -> "${if (vaGranted) "已勾选 · " else ""}已连接 (PID ${vaStatus.pid}) · 点击重启\n负责超级小爱转发规则管理与焦点样式同步"
                        vaGranted -> "已勾选 · 待重启生效 · 点击打开应用详情\n负责超级小爱转发规则管理与超级岛样式同步"
                        else -> "未连接 · 请在 LSPosed 勾选后点击重启\n负责超级小爱转发规则管理与超级岛样式同步"
                    },
                    onClick = {
                        if (vaMissing) {
                            onRequestScope(listOf(BridgeProtocol.VOICEASSIST_PACKAGE))
                        } else {
                            onOpenAppDetails(BridgeProtocol.VOICEASSIST_PACKAGE)
                        }
                    }
                )

                val mirrorGranted = scopeManagementSupported && BridgeProtocol.MIRROR_PACKAGE in grantedScopes
                val mirrorMissing = scopeManagementSupported && mirrorInstalled && !mirrorGranted
                val padNeedsMirror = isPadDevice && (padNativeUnlocked || solutionMode != NotificationSolutionMode.VOICEASSIST_ONLY)
                ArrowPreference(
                    title = "${BridgeProtocol.MIRROR_PACKAGE} (跨屏协同 · 按需勾选)",
                    summary = when {
                        !mirrorInstalled -> "未安装（非必选）\n仅低版本跨屏修复或平板通知调起镜像时使用"
                        mirrorMissing && padNeedsMirror -> "未勾选 · 平板原生通知调起镜像需要此作用域，点击向 LSPosed 申请\n同时用于低版本跨屏兼容修复"
                        mirrorMissing && lowVersionMirrorFixEnabled -> "未勾选 · 已开启跨屏修复，点击向 LSPosed 申请\n仅低版本跨屏修复或平板通知调起镜像时使用"
                        mirrorMissing -> "未勾选（按需）· 点击向 LSPosed 申请\n仅低版本跨屏修复或平板通知调起镜像时使用"
                        mirrorStatus.alive && mirrorStatus.needsRestart -> "模块已更新 · 点击前往重启后生效\n负责低版本跨屏修复，及平板通知点击调起镜像"
                        mirrorStatus.alive -> "${if (mirrorGranted) "已勾选 · " else ""}已连接 (PID ${mirrorStatus.pid}) · 点击重启\n负责低版本跨屏修复，及平板通知点击调起镜像"
                        mirrorGranted -> "已勾选 · 待重启生效 · 点击打开应用详情\n负责低版本跨屏修复，及平板通知点击调起镜像"
                        else -> "非必选 · 按需在 LSPosed 勾选后重启\n用于低版本跨屏修复，或平板原生通知调起镜像"
                    },
                    onClick = {
                        if (mirrorMissing) {
                            onRequestScope(listOf(BridgeProtocol.MIRROR_PACKAGE))
                        } else {
                            onOpenAppDetails(BridgeProtocol.MIRROR_PACKAGE)
                        }
                    }
                )

                val androidGranted = scopeManagementSupported && "android" in grantedScopes
                val androidMissing = scopeManagementSupported && !androidGranted
                if (androidMissing) {
                    ArrowPreference(
                        title = "android (系统框架 · 按需勾选)",
                        summary = if (systemServerFixEnabled) {
                            "未勾选 · 已开启系统窗口迁移修复，点击向 LSPosed 申请\n低版本 HyperOS 装新版互联后用于跨屏窗口迁移与权限放行（需重启设备生效）"
                        } else {
                            "未勾选（仅低版本兼容用）· 点击向 LSPosed 申请\n低版本 HyperOS 装新版互联后用于跨屏窗口迁移与权限放行"
                        },
                        onClick = { onRequestScope(listOf("android")) }
                    )
                } else {
                    BasicComponent(
                        title = "android (系统框架 · 按需勾选)",
                        summary = if (androidGranted) {
                            "已勾选 · 修改跨屏迁移开关后建议重启系统生效\n低版本 HyperOS 装新版互联后用于跨屏窗口迁移与权限放行"
                        } else {
                            "非必选（仅低版本兼容用）\n低版本 HyperOS 装新版互联后用于跨屏窗口迁移与权限放行"
                        }
                    )
                }

                val systemUiGranted = scopeManagementSupported && BridgeProtocol.SYSTEMUI_PACKAGE in grantedScopes
                val systemUiMissing = scopeManagementSupported && !systemUiGranted
                ArrowPreference(
                    title = "${BridgeProtocol.SYSTEMUI_PACKAGE} (系统界面 · 可选增强)",
                    summary = when {
                        systemUiMissing && systemUiEnhanced && isPadDevice ->
                            "未勾选作用域 · 已开启增强模式，点击向 LSPosed 申请"
                        systemUiMissing ->
                            "未勾选（可选）· 仅接收端开启焦点增强时需要"
                        systemUiGranted && systemUiEnhanced ->
                            "已勾选 · 已开启增强模式 · 点击重启系统界面"
                        systemUiGranted ->
                            "已勾选 · 默认增强关闭 · 点击可打开系统界面详情"
                        systemUiEnhanced ->
                            "已开启增强模式 · 请在接收端勾选并重启系统界面"
                        else ->
                            "默认无需勾选 · 仅接收端开启「焦点通知增强模式」时需要"
                    },
                    onClick = {
                        if (systemUiMissing) {
                            onRequestScope(listOf(BridgeProtocol.SYSTEMUI_PACKAGE))
                        } else {
                            onOpenAppDetails(BridgeProtocol.SYSTEMUI_PACKAGE)
                        }
                    }
                )
            }
        }
    }

    val renderEntryAndAbout: LazyListScope.() -> Unit = {
        item(key = "entry_title") { SmallTitle(text = "入口与管理", modifier = Modifier.animateItem()) }

        item(key = "entry_card") {
            Card(
                modifier = Modifier
                    .animateItem()
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                SwitchPreference(
                    title = "在「设置 > 设备互联」显示入口",
                    summary = "在设备互联主页、手机跨设备通知收发页及平板通知通用页显示本控制台入口，重进设置页生效",
                    checked = featureStates[FeatureConfig.KEY_INJECT_MILINK_SETTINGS]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_INJECT_MILINK_SETTINGS),
                    onCheckedChange = { onToggleFeature(FeatureConfig.KEY_INJECT_MILINK_SETTINGS, it) }
                )
                SwitchPreference(
                    title = "显示桌面图标",
                    summary = "隐藏后可从 LSPosed 或「设置 > 设备互联」进入",
                    checked = launcherVisible,
                    onCheckedChange = onToggleLauncherIcon
                )
                ArrowPreference(
                    title = "重新检测模块状态",
                    summary = "刷新各个系统应用中的模块运行与连接情况",
                    onClick = onRefreshAll
                )
            }
        }

        item(key = "about_title") { SmallTitle(text = "关于", modifier = Modifier.animateItem()) }

        item(key = "about_card") {
            Card(
                modifier = Modifier
                    .animateItem()
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                BasicComponent(
                    title = "小米跨设备通知增强 (MiMirrorFix)",
                    summary = buildString {
                        append("版本 $moduleVersionLabel · 作者: 柠小芒\n")
                        if (frameworkSummary.isNotBlank()) {
                            append("框架: $frameworkSummary\n")
                        }
                        append("包名: $modulePackageName")
                    }
                )
                ArrowPreference(
                    title = "检查更新",
                    summary = if (isCheckingUpdate) {
                        "正在检查更新..."
                    } else {
                        updateStatusSummary
                    },
                    enabled = !isCheckingUpdate,
                    onClick = onCheckUpdate
                )
                AdaptiveDropdownPreference(
                    title = "更新通道",
                    summary = updateChannel.summary,
                    items = remember { UpdateChannel.entries.map { it.label } },
                    selectedIndex = UpdateChannel.entries.indexOf(updateChannel).coerceAtLeast(0),
                    onSelectedIndexChange = { idx ->
                        UpdateChannel.entries.getOrNull(idx)?.let(onChangeUpdateChannel)
                    }
                )
                SwitchPreference(
                    title = "打开时自动检查更新",
                    summary = "仅打开应用时检查一次，不会在后台联网",
                    checked = autoCheckUpdate,
                    onCheckedChange = onToggleAutoCheckUpdate
                )
                ArrowPreference(
                    title = "项目发布页",
                    summary = "前往 GitHub 查看历史版本与说明",
                    onClick = onOpenReleasesPage
                )
            }
        }
    }

    AdaptiveTabScaffold(
        title = "设置",
        outerPadding = outerPadding,
        content = {
            renderOverviewFixesAndScopes()
            appearanceSettingsItems(
                appearance = appearance,
                isDark = isDark,
                isWideScreen = isWideScreen,
                shaderSupported = shaderSupported,
                dialogsState = appearanceDialogsState,
                onUpdateAppearance = onUpdateAppearance
            )
            renderEntryAndAbout()
        },
        dialogs = {
            AppearanceDialogs(
                appearance = appearance,
                onUpdateAppearance = onUpdateAppearance,
                state = appearanceDialogsState
            )
        }
    )
}

@Composable
private fun ModuleStatusBentoGrid(
    isActivated: Boolean,
    isDark: Boolean,
    mountedCount: Int,
    versionLabel: String,
    solutionMode: NotificationSolutionMode,
    activeRuleCount: Int,
    nativeReceiveCount: Int,
    nativeSendCount: Int,
    enabledSwitchCount: Int,
    remoteDeviceCount: Int,
    onRefresh: () -> Unit,
    onClickRules: () -> Unit,
    onClickSwitches: () -> Unit
) {
    val bannerBg = AppStatusColors.bannerContainer(isActivated = isActivated, isDark = isDark)
    val accentColor = AppStatusColors.bannerAccent(isActivated = isActivated)
    val titleColor = MiuixTheme.colorScheme.onSurface

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            modifier = Modifier
                .weight(1.15f)
                .fillMaxHeight(),
            insideMargin = PaddingValues(0.dp),
            colors = CardDefaults.defaultColors(color = bannerBg),
            pressFeedbackType = PressFeedbackType.Tilt,
            showIndication = true,
            onClick = onRefresh
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .offset(x = 22.dp, y = 26.dp),
                    contentAlignment = Alignment.BottomEnd
                ) {
                    Icon(
                        imageVector = AppSymbols.ModuleSettings,
                        contentDescription = null,
                        modifier = Modifier.size(96.dp),
                        tint = accentColor.copy(alpha = 0.25f)
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = if (isActivated) "已激活" else "待检查",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = titleColor
                        )
                        Text(
                            text = if (isActivated) "已有 $mountedCount 项服务在线" else "暂未检测到服务",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (isActivated) titleColor.copy(alpha = 0.8f) else accentColor
                        )
                    }
                    Text(
                        text = versionLabel,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = titleColor.copy(alpha = 0.65f),
                        modifier = Modifier.padding(top = 14.dp)
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                pressFeedbackType = PressFeedbackType.Tilt,
                showIndication = true,
                onClick = onClickRules
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    val (notifyCardTitle, notifyCardValue) = when (solutionMode) {
                        NotificationSolutionMode.NATIVE_ONLY ->
                            "原生跨设备通知" to "$nativeReceiveCount 收 · $nativeSendCount 发"
                        NotificationSolutionMode.VOICEASSIST_ONLY ->
                            "小爱通知转发" to "$activeRuleCount 规则 · $remoteDeviceCount 设备"
                        NotificationSolutionMode.BOTH_ALL ->
                            "跨设备通知 (双方案)" to "小爱 $activeRuleCount 条\n原生 ${nativeReceiveCount + nativeSendCount} 项"
                    }
                    Text(
                        text = notifyCardTitle,
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Text(
                        text = notifyCardValue,
                        fontSize = if (solutionMode == NotificationSolutionMode.BOTH_ALL) 17.sp else 19.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                pressFeedbackType = PressFeedbackType.Tilt,
                showIndication = true,
                onClick = onClickSwitches
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "互联已开启能力",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Text(
                        text = "$enabledSwitchCount 项",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        }
    }
}
