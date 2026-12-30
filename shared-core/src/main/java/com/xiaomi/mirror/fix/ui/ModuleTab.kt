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
import com.xiaomi.mirror.fix.ui.layout.AdaptiveTabScaffold
import com.xiaomi.mirror.fix.ui.theme.LocalAppDarkMode
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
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
    phraseInstalled: Boolean,
    enabledThirdPartyImes: List<String> = emptyList(),
    launcherVisible: Boolean,
    featureStates: Map<String, Boolean>,
    isInitializing: Boolean,
    scopeManagementSupported: Boolean,
    grantedScopes: Set<String>,
    hasAvailableUpdate: Boolean,
    onOpenAppearance: () -> Unit,
    onOpenBackupRestore: () -> Unit = {},
    onOpenAbout: () -> Unit,
    onToggleFeature: (String, Boolean) -> Unit,
    onToggleLauncherIcon: (Boolean) -> Unit,
    onSwitchTab: (Int) -> Unit,
    onRefreshAll: () -> Unit,
    onRequestScope: (List<String>) -> Unit,
    onOpenAppDetails: (String) -> Unit
) {
    val isDark = LocalAppDarkMode.current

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
    val mirrorPcEnhancementEnabled = listOf(
        FeatureConfig.KEY_FUSION_CENTER_MAC_COMMON_PC,
        FeatureConfig.KEY_PC_LOCKSCREEN_SUBSCREEN,
        FeatureConfig.KEY_PC_MIRROR_WLAN_CONNECT,
        FeatureConfig.KEY_FIX_SUBSCREEN_SUPPORT,
        FeatureConfig.KEY_PC_DISABLE_PROJECTION_EMBEDDING,
        FeatureConfig.KEY_PC_UNLIMIT_SCREEN_COUNT,
        FeatureConfig.KEY_PC_BYPASS_APPLOCK,
        FeatureConfig.KEY_PC_BYPASS_PRIVACY_BLOCK
    ).any { featureStates[it] ?: FeatureConfig.getDefaultValue(it) }
    val noKillOnProjectionSwitchEnabled = featureStates[FeatureConfig.KEY_SYSTEM_NO_KILL_ON_PROJECTION_SWITCH]
        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_SYSTEM_NO_KILL_ON_PROJECTION_SWITCH)
    val unlockSuperClipboardEnabled = featureStates[FeatureConfig.KEY_UNLOCK_SUPER_CLIPBOARD]
        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_UNLOCK_SUPER_CLIPBOARD)
    val unlockImeBottomBarEnabled = featureStates[FeatureConfig.KEY_UNLOCK_IME_BOTTOM_BAR]
        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_UNLOCK_IME_BOTTOM_BAR)
    val lowVersionMirrorFixEnabled = listOf(
        FeatureConfig.KEY_FIX_LOCK_PASSWORD,
        FeatureConfig.KEY_FIX_TRANSITION_READY,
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
            } else if (mirrorInstalled && mirrorPcEnhancementEnabled &&
                BridgeProtocol.MIRROR_PACKAGE !in grantedScopes
            ) {
                add(BridgeProtocol.MIRROR_PACKAGE to "跨屏协同")
            }
            if (unlockSuperClipboardEnabled && milinkInstalled &&
                BridgeProtocol.MILINK_PACKAGE !in grantedScopes
            ) {
                add(BridgeProtocol.MILINK_PACKAGE to "设备互联")
            }
            if (unlockSuperClipboardEnabled && phraseInstalled &&
                BridgeProtocol.PHRASE_PACKAGE !in grantedScopes
            ) {
                add(BridgeProtocol.PHRASE_PACKAGE to "常用语/剪贴板")
            }
            if ((noKillOnProjectionSwitchEnabled || unlockSuperClipboardEnabled) && "android" !in grantedScopes) {
                add("android" to "系统框架")
            }
            if (unlockImeBottomBarEnabled) {
                enabledThirdPartyImes.forEach { imePkg ->
                    if (imePkg !in grantedScopes) {
                        add(imePkg to imePkg)
                    }
                }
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

        item(key = "pc_mac_enhance_title") {
            SmallTitle(text = "跨屏协同增强（PC / Mac）", modifier = Modifier.animateItem())
        }

        item(key = "pc_mac_enhance_card") {
            Card(
                modifier = Modifier
                    .animateItem()
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                SwitchPreference(
                    title = "融合设备中心显示 Mac 与其他 Windows 电脑",
                    summary = "解除跨屏协同对 Mac (13–17) 与普通 PC (21) 的隐藏限制，使其显示设备卡片（需勾选跨屏协同）",
                    checked = featureStates[FeatureConfig.KEY_FUSION_CENTER_MAC_COMMON_PC]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_FUSION_CENTER_MAC_COMMON_PC),
                    onCheckedChange = { onToggleFeature(FeatureConfig.KEY_FUSION_CENTER_MAC_COMMON_PC, it) }
                )
                SwitchPreference(
                    title = "Windows 电脑锁屏免解锁打开独立应用",
                    summary = "为 Windows 电脑打开独立应用窗口时附加与平板/Mac 相同的锁屏显示标志（需勾选跨屏协同）",
                    checked = featureStates[FeatureConfig.KEY_PC_LOCKSCREEN_SUBSCREEN]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_PC_LOCKSCREEN_SUBSCREEN),
                    onCheckedChange = { onToggleFeature(FeatureConfig.KEY_PC_LOCKSCREEN_SUBSCREEN, it) }
                )
                SwitchPreference(
                    title = "小米电脑模式强制走局域网连接 (WLAN)",
                    summary = "将手机/平板主动拉起小米电脑 (device_type=4) 的纯 Wi-Fi P2P (0x20) 改为局域网 WLAN (0x80)，供不支持无线并发 P2P 的电脑或有线网使用（需勾选跨屏协同）",
                    checked = featureStates[FeatureConfig.KEY_PC_MIRROR_WLAN_CONNECT]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_PC_MIRROR_WLAN_CONNECT),
                    onCheckedChange = { onToggleFeature(FeatureConfig.KEY_PC_MIRROR_WLAN_CONNECT, it) }
                )
                SwitchPreference(
                    title = "解除副屏应用白名单限制",
                    summary = "允许所有应用（含未列入白名单的三方应用）通过独立副屏窗口打开到电脑或平板（需勾选跨屏协同）",
                    checked = featureStates[FeatureConfig.KEY_FIX_SUBSCREEN_SUPPORT]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_FIX_SUBSCREEN_SUPPORT),
                    onCheckedChange = { onToggleFeature(FeatureConfig.KEY_FIX_SUBSCREEN_SUPPORT, it) }
                )
                SwitchPreference(
                    title = "禁止投屏自动开启平行视界/全屏嵌入",
                    summary = "跳过跨屏协同连接时向系统上报 onProjectionConnected，避免强制启用投屏平行视界布局（需勾选跨屏协同）",
                    checked = featureStates[FeatureConfig.KEY_PC_DISABLE_PROJECTION_EMBEDDING]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_PC_DISABLE_PROJECTION_EMBEDDING),
                    onCheckedChange = { onToggleFeature(FeatureConfig.KEY_PC_DISABLE_PROJECTION_EMBEDDING, it) }
                )
                SwitchPreference(
                    title = "切换投屏时不强杀应用（保留会话不重载）",
                    summary = "阻止系统在小红书、微信、QQ 等嵌入规则应用切入投屏副屏时杀进程重载（需勾选系统框架 android 并重启手机生效）",
                    checked = noKillOnProjectionSwitchEnabled,
                    onCheckedChange = { onToggleFeature(FeatureConfig.KEY_SYSTEM_NO_KILL_ON_PROJECTION_SWITCH, it) }
                )
                SwitchPreference(
                    title = "解除并发副屏数量上限",
                    summary = "将默认 2–3 个并发独立应用副屏限制放宽至 8 个（需勾选跨屏协同，重启跨屏协同后生效）",
                    checked = featureStates[FeatureConfig.KEY_PC_UNLIMIT_SCREEN_COUNT]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_PC_UNLIMIT_SCREEN_COUNT),
                    onCheckedChange = { onToggleFeature(FeatureConfig.KEY_PC_UNLIMIT_SCREEN_COUNT, it) }
                )
                SwitchPreference(
                    title = "绕过独立副屏应用锁检查",
                    summary = "打开已加应用锁的应用到电脑独立窗口时不再触发手机端应用锁拦截（需勾选跨屏协同）",
                    checked = featureStates[FeatureConfig.KEY_PC_BYPASS_APPLOCK]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_PC_BYPASS_APPLOCK),
                    onCheckedChange = { onToggleFeature(FeatureConfig.KEY_PC_BYPASS_APPLOCK, it) }
                )
                SwitchPreference(
                    title = "解除隐私页拦截与黑屏提示",
                    summary = "警告：将解除密码/隐私页面的键鼠输入拦截与投屏安全黑屏通知，仅在可信个人电脑环境按需开启（需勾选跨屏协同）",
                    checked = featureStates[FeatureConfig.KEY_PC_BYPASS_PRIVACY_BLOCK]
                        ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_PC_BYPASS_PRIVACY_BLOCK),
                    onCheckedChange = { onToggleFeature(FeatureConfig.KEY_PC_BYPASS_PRIVACY_BLOCK, it) }
                )
                SwitchPreference(
                    title = "第三方输入法与全应用跨设备超级剪贴板",
                    summary = "允许第三方输入法（如微信输入法、Gboard 等）显示、保留并粘贴跨设备图片/文件，同时解除设备互联仅放行微信/QQ/邮箱的剪贴板文件白名单（需勾选系统框架、设备互联、常用语/剪贴板）",
                    checked = unlockSuperClipboardEnabled,
                    onCheckedChange = { onToggleFeature(FeatureConfig.KEY_UNLOCK_SUPER_CLIPBOARD, it) }
                )
                SwitchPreference(
                    title = "解锁第三方输入法小米底部栏（全面屏键盘优化）",
                    summary = "为未安装 WeType_UI_Enhanced 等模块的第三方输入法解锁小米底部栏与剪贴板入口、补全切换输入法列表并自动同步底栏深浅色（需勾选目标输入法并保持系统「全面屏键盘优化」开启；已用其他底栏美化模块时请关闭）",
                    checked = unlockImeBottomBarEnabled,
                    onCheckedChange = { onToggleFeature(FeatureConfig.KEY_UNLOCK_IME_BOTTOM_BAR, it) }
                )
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
                val mirrorRoleDesc = "用于点击通知直达镜像对应页面及跨屏兼容修复"
                val mirrorStateLine = when {
                    !mirrorInstalled -> "未安装（按需）"
                    mirrorMissing && padNeedsMirror -> "未勾选 · 平板点击通知拉起镜像需开启，点击申请"
                    mirrorMissing && lowVersionMirrorFixEnabled -> "未勾选 · 已开启兼容修复，点击申请作用域"
                    mirrorMissing -> "未勾选（推荐双端勾选）· 点击向 LSPosed 申请"
                    mirrorStatus.alive && mirrorStatus.needsRestart -> "模块已更新 · 点击前往重启后生效"
                    mirrorStatus.alive -> "${if (mirrorGranted) "已勾选 · " else ""}已连接 (PID ${mirrorStatus.pid}) · 点击重启"
                    mirrorGranted -> "已勾选 · 待重启生效 · 点击打开应用详情"
                    else -> "未连接 · 按需在 LSPosed 勾选后重启"
                }
                ArrowPreference(
                    title = "${BridgeProtocol.MIRROR_PACKAGE} (跨屏协同 · 按需勾选)",
                    summary = "$mirrorStateLine\n$mirrorRoleDesc",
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
                        title = "系统框架 (system / android · 按需勾选)",
                        summary = if (systemServerFixEnabled || noKillOnProjectionSwitchEnabled || unlockSuperClipboardEnabled) {
                            "未勾选 · 已开启系统框架相关功能，点击向 LSPosed 申请\n用于第三方输入法超级剪贴板、投屏切换不强杀应用及低版本跨屏窗口迁移（需重启设备生效）"
                        } else {
                            "未勾选（仅低版本兼容、投屏不强杀应用或第三方输入法超级剪贴板用）· 点击向 LSPosed 申请\n用于第三方输入法超级剪贴板、投屏切换不强杀应用及低版本跨屏窗口迁移"
                        },
                        onClick = { onRequestScope(listOf("android")) }
                    )
                } else {
                    BasicComponent(
                        title = "系统框架 (system / android · 按需勾选)",
                        summary = if (androidGranted) {
                            "已勾选 · 修改开关后建议重启系统生效\n用于第三方输入法超级剪贴板、投屏切换不强杀应用及低版本跨屏窗口迁移"
                        } else {
                            "非必选（按需勾选）\n用于第三方输入法超级剪贴板、投屏切换不强杀应用及低版本跨屏窗口迁移"
                        }
                    )
                }

                val phraseGranted = scopeManagementSupported && BridgeProtocol.PHRASE_PACKAGE in grantedScopes
                val phraseMissing = scopeManagementSupported && phraseInstalled && !phraseGranted
                ArrowPreference(
                    title = "${BridgeProtocol.PHRASE_PACKAGE} (常用语/剪贴板 · 按需勾选)",
                    summary = when {
                        !phraseInstalled -> "未安装（按需）"
                        phraseMissing && unlockSuperClipboardEnabled ->
                            "未勾选作用域 · 已开启超级剪贴板增强，点击向 LSPosed 申请"
                        phraseMissing ->
                            "未勾选（按需）· 仅开启「第三方输入法超级剪贴板」时需要"
                        phraseGranted && unlockSuperClipboardEnabled ->
                            "已勾选 · 已开启超级剪贴板增强 · 点击打开应用详情"
                        phraseGranted ->
                            "已勾选 · 超级剪贴板增强未开启 · 点击打开应用详情"
                        else ->
                            "默认无需勾选 · 仅开启「第三方输入法超级剪贴板」时需要"
                    },
                    onClick = {
                        if (phraseMissing) {
                            onRequestScope(listOf(BridgeProtocol.PHRASE_PACKAGE))
                        } else {
                            onOpenAppDetails(BridgeProtocol.PHRASE_PACKAGE)
                        }
                    }
                )

                if (unlockImeBottomBarEnabled || enabledThirdPartyImes.isNotEmpty()) {
                    if (enabledThirdPartyImes.isEmpty()) {
                        BasicComponent(
                            title = "第三方输入法（按需勾选）",
                            summary = "未检测到已启用的第三方输入法，请在 LSPosed 中手动勾选目标输入法并强行停止生效"
                        )
                    } else {
                        enabledThirdPartyImes.forEach { imePkg ->
                            val imeGranted = scopeManagementSupported && imePkg in grantedScopes
                            val imeMissing = scopeManagementSupported && !imeGranted
                            ArrowPreference(
                                title = "$imePkg (第三方输入法 · 按需勾选)",
                                summary = when {
                                    imeMissing && unlockImeBottomBarEnabled ->
                                        "未勾选作用域 · 已开启底部栏解锁，点击向 LSPosed 申请"
                                    imeMissing ->
                                        "未勾选（按需）· 仅开启「解锁第三方输入法小米底部栏」时需要"
                                    imeGranted && unlockImeBottomBarEnabled ->
                                        "已勾选 · 已开启底部栏解锁 · 点击打开应用详情重启"
                                    imeGranted ->
                                        "已勾选 · 底部栏解锁未开启 · 点击打开应用详情"
                                    else ->
                                        "如需免 WeType_UI_Enhanced 显示底部栏，请在 LSPosed 勾选并强行停止重启"
                                },
                                onClick = {
                                    if (imeMissing) {
                                        onRequestScope(listOf(imePkg))
                                    } else {
                                        onOpenAppDetails(imePkg)
                                    }
                                }
                            )
                        }
                    }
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

    val renderGeneralSettings: LazyListScope.() -> Unit = {
        item(key = "entry_title") { SmallTitle(text = "通用设置", modifier = Modifier.animateItem()) }

        item(key = "entry_card") {
            Card(
                modifier = Modifier
                    .animateItem()
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                ArrowPreference(
                    title = "主题设置",
                    summary = "颜色、模糊、缩放与手势",
                    onClick = onOpenAppearance
                )
                ArrowPreference(
                    title = "备份与恢复",
                    summary = "导出或导入开关、外观与转发规则",
                    onClick = onOpenBackupRestore
                )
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
                ArrowPreference(
                    title = "关于",
                    summary = if (hasAvailableUpdate) {
                        "MiMirrorFix $moduleVersionLabel · 发现新版本"
                    } else {
                        "MiMirrorFix $moduleVersionLabel"
                    },
                    onClick = onOpenAbout
                )
            }
        }
    }

    AdaptiveTabScaffold(
        title = "设置",
        outerPadding = outerPadding,
        content = {
            renderOverviewFixesAndScopes()
            renderGeneralSettings()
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
