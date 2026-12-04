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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaomi.mirror.fix.bridge.BridgeProtocol
import com.xiaomi.mirror.fix.bridge.FeatureConfig
import com.xiaomi.mirror.fix.shared.R
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
fun ModuleTab(
    innerPadding: PaddingValues,
    scrollBehavior: ScrollBehavior,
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
    colorSchemeMode: ColorSchemeMode,
    onChangeColorSchemeMode: (ColorSchemeMode) -> Unit,
    onToggleFeature: (String, Boolean) -> Unit,
    onToggleLauncherIcon: (Boolean) -> Unit,
    onSwitchTab: (Int) -> Unit,
    onRefreshAll: () -> Unit,
    onOpenMilinkSettings: () -> Unit,
    onOpenAppDetails: (String) -> Unit
) {
    val themeModes = remember {
        listOf(
            ColorSchemeMode.System to "跟随系统 (默认)",
            ColorSchemeMode.MonetSystem to "壁纸动态取色 (Monet)",
            ColorSchemeMode.Light to "始终浅色",
            ColorSchemeMode.Dark to "始终深色"
        )
    }
    val selectedThemeIdx = themeModes.indexOfFirst { it.first == colorSchemeMode }.coerceAtLeast(0)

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

    PullToRefresh(
        isRefreshing = isRefreshing,
        onRefresh = onRefreshAll,
        contentPadding = PaddingValues(top = innerPadding.calculateTopPadding()),
        topAppBarScrollBehavior = scrollBehavior
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .scrollEndHaptic()
                .overScrollVertical(),
            contentPadding = PaddingValues(
                start = 12.dp,
                top = innerPadding.calculateTopPadding() + 10.dp,
                end = 12.dp,
                bottom = innerPadding.calculateBottomPadding() + 20.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Bento 状态网格（对齐 HyperIsland / awesome-miuix Xposed 最佳实践）
            item {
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

            if (!isActivated || (vaStatus.alive && !vaStatus.nlsGranted)) {
                item {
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
                        modifier = Modifier.fillMaxWidth(),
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

            item { SmallTitle(text = "跨屏协同核心修复开关 (com.xiaomi.mirror / android)") }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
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

            item { SmallTitle(text = "设备互联与超级小爱模块增强") }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = "修复设备互联删除弹窗空白 / 长按快捷删除",
                        summary = "在系统「设置 > 设备互联」长按已允许设备弹出原生删除确认框（适配 HyperOS 4）",
                        checked = featureStates[FeatureConfig.KEY_FIX_MILINK_DELETE_DEVICE] ?: true,
                        onCheckedChange = { onToggleFeature(FeatureConfig.KEY_FIX_MILINK_DELETE_DEVICE, it) }
                    )
                    SwitchPreference(
                        title = "在「设置 > 设备互联」注入控制台入口",
                        summary = "在设备互联及通知设置页面底部显示快捷入口，重新打开设置页即刻生效",
                        checked = featureStates[FeatureConfig.KEY_INJECT_MILINK_SETTINGS] ?: true,
                        onCheckedChange = { onToggleFeature(FeatureConfig.KEY_INJECT_MILINK_SETTINGS, it) }
                    )
                    SwitchPreference(
                        title = "启用超级小爱跨设备通知控制桥接",
                        summary = "允许本控制台读写超级小爱转发规则库与在线设备状态",
                        checked = featureStates[FeatureConfig.KEY_ENABLE_VOICEASSIST_BRIDGE] ?: true,
                        onCheckedChange = { onToggleFeature(FeatureConfig.KEY_ENABLE_VOICEASSIST_BRIDGE, it) }
                    )
                    SwitchPreference(
                        title = "去除超级小爱「仅锁屏转发」限制",
                        summary = "开启后手机亮屏解锁状态下也会按规则转发通知（即时同步生效）",
                        checked = featureStates[FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN]
                            ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN),
                        onCheckedChange = { onToggleFeature(FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN, it) }
                    )
                    SwitchPreference(
                        title = "跨端同步超级岛 / 焦点通知样式",
                        summary = "原通知为超级岛/焦点通知时，在目标设备还原其超级岛样式（需收发双端安装模块）",
                        checked = featureStates[FeatureConfig.KEY_FORWARD_FOCUS_ISLAND]
                            ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_FORWARD_FOCUS_ISLAND),
                        onCheckedChange = { onToggleFeature(FeatureConfig.KEY_FORWARD_FOCUS_ISLAND, it) }
                    )
                }
            }

            item { SmallTitle(text = "静态作用域与强行停止重启（点击可跳转应用详情）") }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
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
                }
            }

            item { SmallTitle(text = "外观与入口设置") }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    OverlayDropdownPreference(
                        title = "主题配色模式",
                        summary = themeModes[selectedThemeIdx].second,
                        items = themeModes.map { it.second },
                        selectedIndex = selectedThemeIdx,
                        onSelectedIndexChange = { idx ->
                            onChangeColorSchemeMode(themeModes[idx].first)
                        }
                    )
                    SwitchPreference(
                        title = "在桌面显示应用图标",
                        summary = "隐藏后仍可从 LSPosed 模块设置或「设置 > 设备互联 > 跨设备通知与互联控制台」打开",
                        checked = launcherVisible,
                        onCheckedChange = onToggleLauncherIcon
                    )
                    ArrowPreference(
                        title = "打开系统「设置 > 设备互联」",
                        summary = "也可从系统设置底部注入的快捷入口打开本控制台",
                        onClick = onOpenMilinkSettings
                    )
                    ArrowPreference(
                        title = "重新检测作用域与桥接状态",
                        summary = "尝试唤醒并测试 3 个应用进程内的 Hook Bridge 连通性",
                        onClick = onRefreshAll
                    )
                }
            }

            item { SmallTitle(text = "关于模块") }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent(
                        title = "修复小米跨设备通知 (MiMirrorFix)",
                        summary = buildString {
                            append("包名: $modulePackageName · 版本: $moduleVersionLabel\n")
                            if (frameworkSummary.isNotBlank()) {
                                append("框架状态: $frameworkSummary\n")
                            }
                            append("UI 框架: Miuix 0.9.4 (HyperOS 风格) · 作者: 柠小芒")
                        }
                    )
                }
            }
        }
    }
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
                        imageVector = ImageVector.vectorResource(id = R.drawable.ic_nav_module),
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
