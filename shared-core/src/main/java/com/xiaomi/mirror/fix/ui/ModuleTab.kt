package com.xiaomi.mirror.fix.ui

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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaomi.mirror.fix.bridge.BridgeProtocol
import com.xiaomi.mirror.fix.bridge.FeatureConfig
import com.xiaomi.mirror.fix.ui.components.AppSymbols
import com.xiaomi.mirror.fix.ui.layout.AdaptiveDropdownPreference
import com.xiaomi.mirror.fix.ui.layout.AdaptiveTabScaffold
import com.xiaomi.mirror.fix.ui.theme.NavigationBarStyle
import com.xiaomi.mirror.fix.ui.theme.PaletteStyleOption
import com.xiaomi.mirror.fix.ui.theme.UiAppearanceConfig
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
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType

@Composable
fun ModuleTab(
    outerPadding: PaddingValues,
    isRefreshing: Boolean,
    modulePackageName: String,
    moduleVersionLabel: String,
    vaStatus: VoiceAssistStatus,
    milinkStatus: MilinkStatusSnapshot,
    mirrorStatus: MirrorStatus,
    remoteDevices: List<RemoteDeviceInfo>,
    rules: List<ForwardRuleInfo>,
    vaInstalled: Boolean,
    milinkInstalled: Boolean,
    mirrorInstalled: Boolean,
    launcherVisible: Boolean,
    featureStates: Map<String, Boolean>,
    frameworkSummary: String,
    appearance: UiAppearanceConfig,
    onUpdateAppearance: (UiAppearanceConfig) -> Unit,
    onToggleFeature: (String, Boolean) -> Unit,
    onToggleLauncherIcon: (Boolean) -> Unit,
    onSwitchTab: (Int) -> Unit,
    onRefreshAll: () -> Unit,
    onOpenAppDetails: (String) -> Unit
) {
    val themeModes = remember {
        listOf(
            ColorSchemeMode.System to "跟随系统 (默认)",
            ColorSchemeMode.MonetSystem to "壁纸动态取色 (跟随系统)",
            ColorSchemeMode.MonetLight to "壁纸动态取色 (浅色)",
            ColorSchemeMode.MonetDark to "壁纸动态取色 (深色)",
            ColorSchemeMode.Light to "始终浅色",
            ColorSchemeMode.Dark to "始终深色"
        )
    }
    val selectedThemeIdx = themeModes.indexOfFirst { it.first == appearance.colorSchemeMode }.coerceAtLeast(0)
    val isMonetActive = appearance.colorSchemeMode in setOf(
        ColorSchemeMode.MonetSystem,
        ColorSchemeMode.MonetLight,
        ColorSchemeMode.MonetDark
    )
    val paletteItems = remember { PaletteStyleOption.entries.map { it.label } }
    val selectedPaletteIdx = PaletteStyleOption.entries.indexOf(appearance.paletteStyle).coerceAtLeast(0)
    val barStyleItems = remember { NavigationBarStyle.entries.map { it.label } }
    val selectedBarStyleIdx = NavigationBarStyle.entries.indexOf(appearance.barStyle).coerceAtLeast(0)
    val shaderSupported = isRuntimeShaderSupported()

    val mountedCount = listOf(mirrorStatus.alive, milinkStatus.alive, vaStatus.alive).count { it }
    val archLabel = if (modulePackageName == BridgeProtocol.PKG_LIBXPOSED) {
        "LibXposed API 102"
    } else {
        "Traditional Xposed API 82"
    }
    val isActivated = mountedCount > 0
    val enabledConnectivityCount = remember(milinkStatus) {
        milinkStatus.connectivity.count { it.checked }
    }

    val renderOverviewAndCoreFixes: LazyListScope.() -> Unit = {
        item(key = "module_bento") {
            Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                ModuleStatusBentoGrid(
                    isActivated = isActivated,
                    mountedCount = mountedCount,
                    versionLabel = "$moduleVersionLabel · $archLabel",
                    activeRuleCount = rules.size,
                    enabledSwitchCount = enabledConnectivityCount,
                    remoteDeviceCount = remoteDevices.count { !it.isCurrentDevice },
                    onRefresh = onRefreshAll,
                    onClickRules = { onSwitchTab(0) },
                    onClickSwitches = { onSwitchTab(1) }
                )
            }
        }

        if (!isActivated || (vaStatus.alive && !vaStatus.nlsGranted)) {
            item(key = "module_alert") {
                val alertTitle = if (!isActivated) {
                    "未检测到宿主桥接"
                } else {
                    "超级小爱通知监听权限尚未授予"
                }
                val alertBody = if (!isActivated) {
                    "请在 LSPosed 勾选下方推荐作用域，然后点击对应宿主条目打开应用详情强行停止重启。"
                } else {
                    "超级小爱需要通知使用权才可实时转发通知。点击跳转「跨设备通知」一键授权或前往系统设置勾选。"
                }
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    colors = CardDefaults.defaultColors(
                        color = MiuixTheme.colorScheme.errorContainer,
                        contentColor = MiuixTheme.colorScheme.onErrorContainer
                    ),
                    pressFeedbackType = PressFeedbackType.Tilt,
                    onClick = if (isActivated) ({ onSwitchTab(0) }) else onRefreshAll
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

        item(key = "core_fixes_title") { SmallTitle(text = "跨屏协同核心修复开关 (com.xiaomi.mirror / android)") }

        item(key = "core_fixes_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                SwitchPreference(
                    title = "屏蔽「请先设置锁屏密码」误报",
                    summary = "绕过 RemoteTrustManager 锁屏校验并拦截误判提示弹窗（兼容 18.03+ 与旧版）",
                    checked = featureStates[FeatureConfig.KEY_FIX_LOCK_PASSWORD] ?: true,
                    onCheckedChange = { onToggleFeature(FeatureConfig.KEY_FIX_LOCK_PASSWORD, it) }
                )
                SwitchPreference(
                    title = "修复低版本系统过渡状态卡死",
                    summary = "放行 getTransitionReadyState 检测，解决旧版 MIUI/HyperOS 跨屏一直转圈",
                    checked = featureStates[FeatureConfig.KEY_FIX_TRANSITION_READY] ?: true,
                    onCheckedChange = { onToggleFeature(FeatureConfig.KEY_FIX_TRANSITION_READY, it) }
                )
                SwitchPreference(
                    title = "解除小窗镜像应用限制 (SupportSubScreen)",
                    summary = "开启全应用副屏小窗投送，解决从小窗切换后画面消失提示不支持的问题",
                    checked = featureStates[FeatureConfig.KEY_FIX_SUBSCREEN_SUPPORT] ?: true,
                    onCheckedChange = { onToggleFeature(FeatureConfig.KEY_FIX_SUBSCREEN_SUPPORT, it) }
                )
                SwitchPreference(
                    title = "Android 13 ForegroundInfo 缺失字段兼容",
                    summary = "兼容缺失 mForegroundDisplayId 的低版本系统（Android 14+ 自动保留原生行为）",
                    checked = featureStates[FeatureConfig.KEY_FIX_FOREGROUND_COMPAT] ?: true,
                    onCheckedChange = { onToggleFeature(FeatureConfig.KEY_FIX_FOREGROUND_COMPAT, it) }
                )
                SwitchPreference(
                    title = "系统框架虚拟屏 Task 迁移与权限绕过",
                    summary = "接管 ATMS.moveRootTaskToDisplay 与副屏启动权限校验，切换后即时同步或重启生效",
                    checked = featureStates[FeatureConfig.KEY_FIX_SYSTEM_SERVER_TASK] ?: true,
                    onCheckedChange = { onToggleFeature(FeatureConfig.KEY_FIX_SYSTEM_SERVER_TASK, it) }
                )
            }
        }
    }

    val renderScopesAppearanceAndAbout: LazyListScope.() -> Unit = {
        item(key = "scopes_title") { SmallTitle(text = "静态作用域与强行停止重启（点击可跳转应用详情）") }

        item(key = "scopes_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                BasicComponent(
                    title = "android (系统框架 system_server)",
                    summary = "必选核心作用域 · 跨屏协同虚拟屏幕 Task 迁移与特权绕过（更新模块或改作用域后需重启设备）"
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "${BridgeProtocol.MIRROR_PACKAGE} (跨屏协同服务)",
                    summary = when {
                        !mirrorInstalled -> "未检测到跨屏协同服务包"
                        mirrorStatus.alive -> "已挂载 (PID ${mirrorStatus.pid}) · 点击强行停止重启"
                        else -> "未检测到桥接 · 请在 LSPosed 勾选并点击强行停止重启"
                    },
                    onClick = { onOpenAppDetails(BridgeProtocol.MIRROR_PACKAGE) }
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "${BridgeProtocol.MILINK_PACKAGE} (设备互联)",
                    summary = when {
                        !milinkInstalled -> "未安装"
                        milinkStatus.alive -> "已挂载 (PID ${milinkStatus.pid}) · 点击强行停止重启"
                        else -> "已安装但未挂载 · 请在 LSPosed 勾选并点击强行停止重启"
                    },
                    onClick = { onOpenAppDetails(BridgeProtocol.MILINK_PACKAGE) }
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "${BridgeProtocol.VOICEASSIST_PACKAGE} (超级小爱)",
                    summary = when {
                        !vaInstalled -> "未安装超级小爱 · 相关功能已优雅降级"
                        vaStatus.alive -> "已挂载 (PID ${vaStatus.pid}) · 点击强行停止重启"
                        else -> "已安装但未挂载 · 请在 LSPosed 勾选并点击强行停止重启"
                    },
                    onClick = { onOpenAppDetails(BridgeProtocol.VOICEASSIST_PACKAGE) }
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                val systemUiEnhanced = featureStates[FeatureConfig.KEY_FOCUS_SYSTEMUI_ENHANCED]
                    ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_FOCUS_SYSTEMUI_ENHANCED)
                BasicComponent(
                    title = "${BridgeProtocol.SYSTEMUI_PACKAGE} (系统界面 · 可选增强)",
                    summary = if (systemUiEnhanced) {
                        "增强模式已开启 · 请在 LSPosed 勾选本作用域并重启系统界面（或重启设备），以还原跨端焦点通知右侧原生图标排版"
                    } else {
                        "默认无需勾选 · 仅在开启「跨设备通知 > 焦点通知增强模式」时需要勾选并重启系统界面"
                    }
                )
            }
        }

        item(key = "appearance_title") { SmallTitle(text = "外观、HyperOS 4 动效与入口设置") }

        item(key = "appearance_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                AdaptiveDropdownPreference(
                    title = "主题配色模式",
                    summary = themeModes[selectedThemeIdx].second,
                    items = themeModes.map { it.second },
                    selectedIndex = selectedThemeIdx,
                    onSelectedIndexChange = { idx ->
                        onUpdateAppearance(appearance.copy(colorSchemeMode = themeModes[idx].first))
                    }
                )
                if (isMonetActive) {
                    AdaptiveDropdownPreference(
                        title = "Monet 动态调色板风格",
                        summary = appearance.paletteStyle.label,
                        items = paletteItems,
                        selectedIndex = selectedPaletteIdx,
                        onSelectedIndexChange = { idx ->
                            PaletteStyleOption.entries.getOrNull(idx)?.let { opt ->
                                onUpdateAppearance(appearance.copy(paletteStyle = opt))
                            }
                        }
                    )
                    SwitchPreference(
                        title = "启用 Spec2025 动态色彩规范",
                        summary = if (appearance.useSpec2025) "已开启：更柔和自然的现代对比度映射" else "已关闭：使用经典 Spec2021 色彩映射",
                        checked = appearance.useSpec2025,
                        onCheckedChange = { onUpdateAppearance(appearance.copy(useSpec2025 = it)) }
                    )
                }
                AdaptiveDropdownPreference(
                    title = "导航栏与顶栏风格",
                    summary = appearance.barStyle.desc,
                    items = barStyleItems,
                    selectedIndex = selectedBarStyleIdx,
                    onSelectedIndexChange = { idx ->
                        NavigationBarStyle.entries.getOrNull(idx)?.let { style ->
                            onUpdateAppearance(appearance.copy(barStyle = style))
                        }
                    }
                )
                SwitchPreference(
                    title = "实时毛玻璃与渐进模糊 (HyperOS 4)",
                    summary = when {
                        !shaderSupported -> "当前系统版本低于 Android 13，已自动退化为不透明纯色表面"
                        appearance.glassEffectsEnabled -> "已开启：Glass 顶栏渐进模糊、悬浮玻璃底栏/侧栏及玻璃浮层生效"
                        else -> "已关闭：全部表面使用纯净高对比度不透明填色"
                    },
                    checked = appearance.glassEffectsEnabled,
                    onCheckedChange = { onUpdateAppearance(appearance.copy(glassEffectsEnabled = it)) }
                )
                SwitchPreference(
                    title = "平滑连续曲率圆角 (Squircle)",
                    summary = if (appearance.squircleEnabled) {
                        "已开启：与 HyperOS 一致的平滑曲率过渡（Android 13+ Shader 加速）"
                    } else {
                        "已关闭：使用标准几何圆角 (RoundedCornerShape)"
                    },
                    checked = appearance.squircleEnabled,
                    onCheckedChange = { onUpdateAppearance(appearance.copy(squircleEnabled = it)) }
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                SwitchPreference(
                    title = "在「设置 > 设备互联」注入控制台入口",
                    summary = "在设备互联主页面与同步本机通知页显示直达本控制台的入口，重新打开设置页生效",
                    checked = featureStates[FeatureConfig.KEY_INJECT_MILINK_SETTINGS] ?: true,
                    onCheckedChange = { onToggleFeature(FeatureConfig.KEY_INJECT_MILINK_SETTINGS, it) }
                )
                SwitchPreference(
                    title = "在桌面显示应用图标",
                    summary = "隐藏后仍可从 LSPosed 模块设置或「设置 > 设备互联 > 更多设备互联设置」打开",
                    checked = launcherVisible,
                    onCheckedChange = onToggleLauncherIcon
                )
                ArrowPreference(
                    title = "重新检测作用域与桥接状态",
                    summary = "尝试唤醒并测试全部宿主进程内的 Hook Bridge 连通性",
                    onClick = onRefreshAll
                )
            }
        }

        item(key = "about_title") { SmallTitle(text = "关于模块") }

        item(key = "about_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                BasicComponent(
                    title = "修复小米跨设备通知 (MiMirrorFix)",
                    summary = buildString {
                        append("包名: $modulePackageName · 版本: $moduleVersionLabel\n")
                        if (frameworkSummary.isNotBlank()) {
                            append("框架状态: $frameworkSummary\n")
                        }
                        append("UI 框架: Miuix 0.9.5-rc05 (HyperOS 4 Glass / 平板自适应) · 作者: 柠小芒")
                    }
                )
            }
        }
    }

    AdaptiveTabScaffold(
        title = "模块设置",
        subtitle = archLabel,
        outerPadding = outerPadding,
        isRefreshing = isRefreshing,
        onRefresh = onRefreshAll,
        singleColumnContent = {
            renderOverviewAndCoreFixes()
            renderScopesAppearanceAndAbout()
        },
        dualLeftContent = renderOverviewAndCoreFixes,
        dualRightContent = renderScopesAppearanceAndAbout
    )
}

@Composable
private fun ModuleStatusBentoGrid(
    isActivated: Boolean,
    mountedCount: Int,
    versionLabel: String,
    activeRuleCount: Int,
    enabledSwitchCount: Int,
    remoteDeviceCount: Int,
    onRefresh: () -> Unit,
    onClickRules: () -> Unit,
    onClickSwitches: () -> Unit
) {
    val isLight = MiuixTheme.colorScheme.background.luminance() > 0.5f
    val bannerBg = when {
        isActivated && isLight -> Color(0xFFDFFAE4)
        isActivated -> Color(0xFF1B3A24)
        isLight -> Color(0xFFFFE5E3)
        else -> Color(0xFF3E1C1A)
    }
    val accentColor = if (isActivated) Color(0xFF36D167) else Color(0xFFFF5A52)
    val titleColor = if (isLight) Color(0xFF101010) else Color(0xFFF5F5F5)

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
                            text = if (isActivated) "模块已激活" else "待激活 / 检查",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = titleColor
                        )
                        Text(
                            text = "桥接在线: $mountedCount/3",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (isActivated) titleColor.copy(alpha = 0.8f) else accentColor
                        )
                    }
                    Text(
                        text = versionLabel,
                        fontSize = 12.sp,
                        color = titleColor.copy(alpha = 0.65f),
                        modifier = Modifier.padding(top = 18.dp)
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
                    Text(
                        text = "超级小爱规则 / 设备",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Text(
                        text = "$activeRuleCount 条 · $remoteDeviceCount 台",
                        fontSize = 20.sp,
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
                        text = "互联已启开关",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Text(
                        text = "$enabledSwitchCount 项开启",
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
