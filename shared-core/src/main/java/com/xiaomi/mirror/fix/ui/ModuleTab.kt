package com.xiaomi.mirror.fix.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaomi.mirror.fix.bridge.BridgeProtocol
import com.xiaomi.mirror.fix.bridge.FeatureConfig
import com.xiaomi.mirror.fix.ui.components.AppSymbols
import com.xiaomi.mirror.fix.ui.layout.AdaptiveDropdownPreference
import com.xiaomi.mirror.fix.ui.layout.AdaptiveGlassDialog
import com.xiaomi.mirror.fix.ui.layout.AdaptiveTabScaffold
import com.xiaomi.mirror.fix.ui.layout.LocalIsWideScreen
import com.xiaomi.mirror.fix.ui.theme.LocalAppDarkMode
import com.xiaomi.mirror.fix.ui.theme.MAX_DENSITY_SCALE
import com.xiaomi.mirror.fix.ui.theme.MIN_DENSITY_SCALE
import com.xiaomi.mirror.fix.ui.theme.NavigationBarStyle
import com.xiaomi.mirror.fix.ui.theme.PaletteStyleOption
import com.xiaomi.mirror.fix.ui.theme.ThemeAccentPreset
import com.xiaomi.mirror.fix.ui.theme.ThemeBaseMode
import com.xiaomi.mirror.fix.ui.theme.UiAppearanceConfig
import com.xiaomi.mirror.fix.ui.theme.normalizeDensityScale
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.ColorPalette
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PagerInterceptionMode
import top.yukonga.miuix.kmp.utils.PressFeedbackType
import kotlin.math.roundToInt

private val DensityScaleKeyPoints = listOf(80f, 90f, 100f, 110f)
private val ThemeIllustrationGradientColors = listOf(Color(0xFF406EFF), Color(0xFF55B9FA))
private val ThemeIllustrationRowTops = floatArrayOf(148f, 356f)
private val ThemeIllustrationLineOffsets = floatArrayOf(52f, 100f)
private val ThemeIllustrationLineWidths = floatArrayOf(460f, 312f)

private val ScaleDigitsOnlyTransformation = InputTransformation {
    val chars = asCharSequence()
    if (chars.length > 3 || !chars.all { it.isDigit() }) {
        revertAllChanges()
    }
}

@Composable
fun ModuleTab(
    outerPadding: PaddingValues,
    isRefreshing: Boolean,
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
    appearance: UiAppearanceConfig,
    onUpdateAppearance: (UiAppearanceConfig) -> Unit,
    onToggleFeature: (String, Boolean) -> Unit,
    onToggleLauncherIcon: (Boolean) -> Unit,
    onSwitchTab: (Int) -> Unit,
    onRefreshAll: () -> Unit,
    onOpenAppDetails: (String) -> Unit
) {
    val isDark = LocalAppDarkMode.current
    val isWideScreen = LocalIsWideScreen.current
    val shaderSupported = isRuntimeShaderSupported()

    val accentItems = remember { ThemeAccentPreset.entries.map { it.label } }
    val selectedAccentIdx = ThemeAccentPreset.entries.indexOf(appearance.accentPreset).coerceAtLeast(0)
    val paletteItems = remember { PaletteStyleOption.entries.map { it.label } }
    val selectedPaletteIdx = PaletteStyleOption.entries.indexOf(appearance.paletteStyle).coerceAtLeast(0)
    val barStyleItems = remember { NavigationBarStyle.entries.map { it.label } }
    val selectedBarStyleIdx = NavigationBarStyle.entries.indexOf(appearance.barStyle).coerceAtLeast(0)
    val gestureModeOptions = remember {
        listOf(
            PagerInterceptionMode.CrossAxis to "防误触接管 (推荐)",
            PagerInterceptionMode.Native to "系统原生滑动"
        )
    }
    val gestureItems = remember { gestureModeOptions.map { it.second } }
    val selectedGestureIdx = gestureModeOptions.indexOfFirst { it.first == appearance.pagerInterceptionMode }.coerceAtLeast(0)

    var showCustomColorDialog by remember { mutableStateOf(false) }
    var draftCustomColor by remember { mutableStateOf(Color(appearance.customSeedArgb.toInt())) }
    var showDensityScaleDialog by remember { mutableStateOf(false) }
    var densityScaleDraft by remember { mutableFloatStateOf((appearance.densityScale * 100f).roundToInt().toFloat()) }
    val densityScaleTextState = rememberTextFieldState()

    LaunchedEffect(appearance.densityScale) {
        densityScaleDraft = (appearance.densityScale * 100f).roundToInt().toFloat()
    }

    fun updateDensityScale(percent: Float) {
        val nextPercent = percent.roundToInt().coerceIn(
            (MIN_DENSITY_SCALE * 100f).roundToInt(),
            (MAX_DENSITY_SCALE * 100f).roundToInt()
        )
        val nextScale = normalizeDensityScale(nextPercent / 100f)
        densityScaleDraft = nextScale * 100f
        onUpdateAppearance(appearance.copy(densityScale = nextScale))
    }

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

    val renderOverviewFixesAndScopes: LazyListScope.() -> Unit = {
        item(key = "module_bento") {
            Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                ModuleStatusBentoGrid(
                    isActivated = isActivated,
                    isDark = isDark,
                    mountedCount = mountedCount,
                    versionLabel = "$moduleVersionLabel\n$archLabel",
                    solutionMode = solutionMode,
                    activeRuleCount = rules.size,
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

        if (!isActivated || (solutionMode != NotificationSolutionMode.NATIVE_ONLY && vaStatus.alive && !vaStatus.nlsGranted)) {
            item(key = "module_alert") {
                val alertTitle = if (!isActivated) {
                    "暂未检测到应用连接"
                } else {
                    "超级小爱通知权限未开启"
                }
                val alertBody = if (!isActivated) {
                    "请在 LSPosed 按需勾选下方对应作用域，并点击应用详情「强行停止」重启使其生效。"
                } else {
                    "开启超级小爱的通知使用权后，才能实时转发通知。点击前往「跨设备通知」授权。"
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

        item(key = "core_fixes_title") { SmallTitle(text = "跨屏协同修复（默认关闭 · 仅低版本系统装新版互联时按需开启）") }

        item(key = "core_fixes_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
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
                    summary = "兼容旧系统切换跨屏窗口时的字段缺失（Android 14+ 自动跳过）",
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

        item(key = "scopes_title") { SmallTitle(text = "作用域说明与状态（按需勾选，点击应用可前往重启）") }

        item(key = "scopes_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                ArrowPreference(
                    title = "${BridgeProtocol.MILINK_PACKAGE} (设备互联)",
                    summary = when {
                        !milinkInstalled -> "未安装\n负责原生跨设备通知与设备互联管理"
                        milinkStatus.alive -> "已连接 (PID ${milinkStatus.pid}) · 点击重启\n负责原生跨设备通知与设备互联管理"
                        else -> "未连接 · 请在 LSPosed 勾选后点击重启\n负责原生跨设备通知与设备互联管理"
                    },
                    onClick = { onOpenAppDetails(BridgeProtocol.MILINK_PACKAGE) }
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "${BridgeProtocol.VOICEASSIST_PACKAGE} (超级小爱)",
                    summary = when {
                        !vaInstalled -> "未安装\n不影响原生通知与设备互联管理"
                        vaStatus.alive -> "已连接 (PID ${vaStatus.pid}) · 点击重启\n负责超级小爱转发规则管理与焦点样式同步"
                        else -> "未连接 · 请在 LSPosed 勾选后点击重启\n负责超级小爱转发规则管理与超级岛样式同步"
                    },
                    onClick = { onOpenAppDetails(BridgeProtocol.VOICEASSIST_PACKAGE) }
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "${BridgeProtocol.MIRROR_PACKAGE} (跨屏协同 · 按需勾选)",
                    summary = when {
                        !mirrorInstalled -> "未安装（非必选）\n仅低版本跨屏修复或平板通知调起镜像时使用"
                        mirrorStatus.alive -> "已连接 (PID ${mirrorStatus.pid}) · 点击重启\n负责低版本跨屏修复，及平板通知点击调起镜像"
                        else -> "非必选 · 按需在 LSPosed 勾选后重启\n用于低版本跨屏修复，或平板原生通知调起镜像"
                    },
                    onClick = { onOpenAppDetails(BridgeProtocol.MIRROR_PACKAGE) }
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                BasicComponent(
                    title = "android (系统框架 · 按需勾选)",
                    summary = "非必选（仅低版本兼容用）\n低版本 HyperOS 装新版互联后用于跨屏窗口迁移与权限放行"
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                val systemUiEnhanced = featureStates[FeatureConfig.KEY_FOCUS_SYSTEMUI_ENHANCED]
                    ?: FeatureConfig.getDefaultValue(FeatureConfig.KEY_FOCUS_SYSTEMUI_ENHANCED)
                BasicComponent(
                    title = "${BridgeProtocol.SYSTEMUI_PACKAGE} (系统界面 · 可选增强)",
                    summary = if (systemUiEnhanced) {
                        "已开启增强模式\n请在 LSPosed 勾选并重启系统界面，以还原焦点右侧图标"
                    } else {
                        "默认无需勾选（可选增强）\n仅开启「跨设备通知 > 焦点通知增强模式」时需要勾选"
                    }
                )
            }
        }
    }

    val renderAppearanceEntryAndAbout: LazyListScope.() -> Unit = {
        item(key = "theme_preview_title") { SmallTitle(text = "主题与色彩") }

        item(key = "theme_preview_row") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ThemeModePreview(
                    title = "浅色",
                    dark = false,
                    wide = isWideScreen,
                    isSelected = !isDark,
                    onClick = { onUpdateAppearance(appearance.copy(baseMode = ThemeBaseMode.LIGHT)) },
                    modifier = Modifier.weight(1f)
                )
                ThemeModePreview(
                    title = "深色",
                    dark = true,
                    wide = isWideScreen,
                    isSelected = isDark,
                    onClick = { onUpdateAppearance(appearance.copy(baseMode = ThemeBaseMode.DARK)) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item(key = "theme_mode_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                SwitchPreference(
                    title = "跟随系统",
                    summary = if (appearance.baseMode == ThemeBaseMode.SYSTEM) {
                        "随系统自动切换深浅色"
                    } else {
                        "已固定为${appearance.baseMode.label}外观"
                    },
                    checked = appearance.baseMode == ThemeBaseMode.SYSTEM,
                    onCheckedChange = { followSystem ->
                        val nextBase = when {
                            followSystem -> ThemeBaseMode.SYSTEM
                            isDark -> ThemeBaseMode.DARK
                            else -> ThemeBaseMode.LIGHT
                        }
                        onUpdateAppearance(appearance.copy(baseMode = nextBase))
                    }
                )
                SwitchPreference(
                    title = "Monet 动态取色",
                    summary = if (appearance.monetEnabled) {
                        "可用时从系统壁纸或强调色生成主题色彩"
                    } else {
                        "已关闭，使用经典高对比度配色"
                    },
                    checked = appearance.monetEnabled,
                    onCheckedChange = { onUpdateAppearance(appearance.copy(monetEnabled = it)) }
                )
                AnimatedVisibility(
                    visible = appearance.monetEnabled,
                    enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                    exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()
                ) {
                    Column {
                        AdaptiveDropdownPreference(
                            title = "主题强调色",
                            summary = if (appearance.accentPreset == ThemeAccentPreset.CUSTOM) {
                                "自定义: #${(appearance.customSeedArgb and 0xFFFFFFL).toString(16).uppercase().padStart(6, '0')}"
                            } else {
                                appearance.accentPreset.label
                            },
                            items = accentItems,
                            selectedIndex = selectedAccentIdx,
                            onSelectedIndexChange = { idx ->
                                val preset = ThemeAccentPreset.entries.getOrNull(idx) ?: return@AdaptiveDropdownPreference
                                onUpdateAppearance(appearance.copy(accentPreset = preset))
                                if (preset == ThemeAccentPreset.CUSTOM) {
                                    draftCustomColor = Color(appearance.customSeedArgb.toInt())
                                    showCustomColorDialog = true
                                }
                            }
                        )
                        if (appearance.accentPreset == ThemeAccentPreset.CUSTOM) {
                            ArrowPreference(
                                title = "打开调色盘",
                                summary = "从完整色谱中自由选取主题强调色",
                                onClick = {
                                    draftCustomColor = Color(appearance.customSeedArgb.toInt())
                                    showCustomColorDialog = true
                                }
                            )
                        }
                        AdaptiveDropdownPreference(
                            title = "配色风格",
                            summary = appearance.paletteStyle.label,
                            items = paletteItems,
                            selectedIndex = selectedPaletteIdx,
                            onSelectedIndexChange = { idx ->
                                PaletteStyleOption.entries.getOrNull(idx)?.let { opt ->
                                    onUpdateAppearance(appearance.copy(paletteStyle = opt))
                                }
                            }
                        )
                        val isCmf = appearance.paletteStyle == PaletteStyleOption.CMF
                        val specSupported = appearance.paletteStyle.supportsSpec2025
                        SwitchPreference(
                            title = "新版动态色彩曲线",
                            summary = when {
                                isCmf -> "质感风格已自动采用最新色彩规范"
                                !specSupported -> "当前风格使用经典色彩曲线"
                                appearance.useSpec2025 -> "色彩层次更丰富、对比更自然"
                                else -> "已关闭，使用经典色彩映射"
                            },
                            checked = appearance.useSpec2025 && specSupported,
                            enabled = specSupported,
                            onCheckedChange = { onUpdateAppearance(appearance.copy(useSpec2025 = it)) }
                        )
                    }
                }
                SwitchPreference(
                    title = "纯黑深色背景",
                    summary = if (appearance.pureBlack) {
                        "深色模式下使用纯黑背景（AMOLED 更省电）"
                    } else {
                        "深色模式下使用系统标准深灰背景"
                    },
                    checked = appearance.pureBlack,
                    onCheckedChange = { onUpdateAppearance(appearance.copy(pureBlack = it)) }
                )
            }
        }

        item(key = "interface_interaction_title") { SmallTitle(text = "材质与交互") }

        item(key = "interface_interaction_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                AdaptiveDropdownPreference(
                    title = "导航栏风格",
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
                    title = "实时毛玻璃效果",
                    summary = when {
                        !shaderSupported -> "当前系统版本不支持实时模糊，已使用纯色表面"
                        appearance.glassEffectsEnabled -> "为顶栏、底栏与弹窗启用玻璃质感与渐进模糊"
                        else -> "已关闭模糊，使用清爽不透明纯色表面"
                    },
                    checked = appearance.glassEffectsEnabled && shaderSupported,
                    enabled = shaderSupported,
                    onCheckedChange = { onUpdateAppearance(appearance.copy(glassEffectsEnabled = it)) }
                )
                SwitchPreference(
                    title = "平滑圆角 (Squircle)",
                    summary = if (appearance.squircleEnabled && shaderSupported) {
                        "卡片与按钮采用 HyperOS 风格平滑连续曲率圆角"
                    } else if (!shaderSupported) {
                        "当前系统版本不支持，已使用标准圆角"
                    } else {
                        "已关闭，使用标准几何圆角"
                    },
                    checked = appearance.squircleEnabled && shaderSupported,
                    enabled = shaderSupported,
                    onCheckedChange = { onUpdateAppearance(appearance.copy(squircleEnabled = it)) }
                )
                ArrowPreference(
                    title = "界面缩放",
                    summary = "调整内容大小与屏幕密度（点击可输入精确百分比）",
                    endActions = {
                        Text(
                            text = "${densityScaleDraft.roundToInt()}%",
                            fontSize = MiuixTheme.textStyles.body2.fontSize,
                            color = MiuixTheme.colorScheme.onSurfaceVariantActions
                        )
                    },
                    bottomAction = {
                        Slider(
                            value = densityScaleDraft.coerceIn(
                                MIN_DENSITY_SCALE * 100f,
                                MAX_DENSITY_SCALE * 100f
                            ),
                            onValueChange = { densityScaleDraft = it },
                            modifier = Modifier.fillMaxWidth(),
                            valueRange = (MIN_DENSITY_SCALE * 100f)..(MAX_DENSITY_SCALE * 100f),
                            onValueChangeFinished = { updateDensityScale(densityScaleDraft) },
                            showKeyPoints = true,
                            keyPoints = DensityScaleKeyPoints,
                            magnetThreshold = 0.01f,
                            hapticEffect = SliderDefaults.SliderHapticEffect.Step
                        )
                    },
                    holdDownState = showDensityScaleDialog,
                    onClick = {
                        densityScaleTextState.setTextAndPlaceCursorAtEnd(densityScaleDraft.roundToInt().toString())
                        showDensityScaleDialog = true
                    }
                )
                AdaptiveDropdownPreference(
                    title = "左右滑动手势",
                    summary = if (appearance.pagerInterceptionMode == PagerInterceptionMode.CrossAxis) {
                        "智能区分上下滚动与左右切页，减少误触"
                    } else {
                        "使用系统默认左右滑动方式"
                    },
                    items = gestureItems,
                    selectedIndex = selectedGestureIdx,
                    onSelectedIndexChange = { idx ->
                        gestureModeOptions.getOrNull(idx)?.let { (mode, _) ->
                            onUpdateAppearance(appearance.copy(pagerInterceptionMode = mode))
                        }
                    }
                )
                val isDefaultAppearance = appearance == UiAppearanceConfig()
                ArrowPreference(
                    title = "恢复默认外观",
                    summary = if (isDefaultAppearance) "当前已是默认推荐设置" else "将主题、配色、模糊与缩放恢复为默认",
                    enabled = !isDefaultAppearance,
                    onClick = { onUpdateAppearance(UiAppearanceConfig()) }
                )
            }
        }

        item(key = "entry_title") { SmallTitle(text = "入口与管理") }

        item(key = "entry_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                SwitchPreference(
                    title = "在「设置 > 设备互联」显示入口",
                    summary = "在系统设备互联及跨设备通知页显示本控制台快捷入口，重进设置页生效",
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

        item(key = "about_title") { SmallTitle(text = "关于") }

        item(key = "about_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                BasicComponent(
                    title = "修复小米跨设备通知 (MiMirrorFix)",
                    summary = buildString {
                        append("版本: $moduleVersionLabel\n")
                        append("作者: 柠小芒\n")
                        if (frameworkSummary.isNotBlank()) {
                            append("框架: $frameworkSummary\n")
                        }
                        append("包名: $modulePackageName")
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
            renderOverviewFixesAndScopes()
            renderAppearanceEntryAndAbout()
        },
        dualLeftContent = renderOverviewFixesAndScopes,
        dualRightContent = renderAppearanceEntryAndAbout,
        dialogs = {
            AdaptiveGlassDialog(
                show = showCustomColorDialog,
                title = "自定义强调色",
                summary = "选择主色调，系统将按当前配色风格生成整套主题颜色",
                onDismissRequest = { showCustomColorDialog = false }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    ColorPalette(
                        color = draftCustomColor,
                        onColorChanged = { draftCustomColor = it },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        GlassDialogButton(
                            onClick = { showCustomColorDialog = false },
                            modifier = Modifier.weight(1f)
                        ) { Text("取消", style = MiuixTheme.textStyles.button) }
                        GlassDialogButton(
                            onClick = {
                                val argb = draftCustomColor.toArgb().toLong() and 0xFFFFFFFFL
                                onUpdateAppearance(
                                    appearance.copy(
                                        accentPreset = ThemeAccentPreset.CUSTOM,
                                        customSeedArgb = argb
                                    )
                                )
                                showCustomColorDialog = false
                            },
                            role = GlassDialogButtonRole.Primary,
                            modifier = Modifier.weight(1f)
                        ) { Text("应用", style = MiuixTheme.textStyles.button) }
                    }
                }
            }

            DensityScaleDialog(
                show = showDensityScaleDialog,
                textState = densityScaleTextState,
                currentPercent = { densityScaleDraft },
                onDismiss = { showDensityScaleDialog = false },
                onConfirm = { percent ->
                    updateDensityScale(percent)
                    showDensityScaleDialog = false
                }
            )
        }
    )
}

@Composable
private fun ThemeModePreview(
    title: String,
    dark: Boolean,
    wide: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.semantics(mergeDescendants = true) {
            role = Role.RadioButton
            selected = isSelected
        },
        cornerRadius = 24.dp,
        insideMargin = PaddingValues(vertical = 6.dp),
        colors = CardDefaults.defaultColors(color = Color.Transparent),
        onClick = onClick
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .squircleBorder(
                    width = 3.dp,
                    color = if (isSelected) MiuixTheme.colorScheme.primary else Color.Transparent,
                    cornerRadius = 24.dp
                )
                .padding(6.dp)
        ) {
            ThemeModeIllustration(dark = dark, wide = wide)
        }
        Text(
            text = title,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            color = if (isSelected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceSecondary,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun ThemeModeIllustration(
    dark: Boolean,
    wide: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(if (wide) 2f else 1.15f)
            .squircleClip(18.dp)
    ) {
        drawRect(brush = Brush.verticalGradient(ThemeIllustrationGradientColors))
        val illustrationWidth = size.width * if (wide) 0.7f else 1f
        val start = (size.width - illustrationWidth) / 2f
        val unitX = illustrationWidth / 680f
        val unitY = size.height / 680f
        val cornerUnit = minOf(unitX, unitY)
        val panelColor = if (dark) Color.Black.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.22f)
        val lineColor = if (dark) Color.White.copy(alpha = 0.38f) else Color(0xFF285ABC).copy(alpha = 0.6f)
        for (top in ThemeIllustrationRowTops) {
            drawRoundRect(
                color = panelColor,
                topLeft = Offset(start + 48f * unitX, top * unitY),
                size = Size(584f * unitX, 176f * unitY),
                cornerRadius = CornerRadius(44f * cornerUnit)
            )
            for (i in ThemeIllustrationLineOffsets.indices) {
                drawRoundRect(
                    color = lineColor,
                    topLeft = Offset(start + 112f * unitX, (top + ThemeIllustrationLineOffsets[i]) * unitY),
                    size = Size(ThemeIllustrationLineWidths[i] * unitX, 24f * unitY),
                    cornerRadius = CornerRadius(12f * cornerUnit)
                )
            }
        }
    }
}

@Composable
private fun DensityScaleDialog(
    show: Boolean,
    textState: TextFieldState,
    currentPercent: () -> Float,
    onDismiss: () -> Unit,
    onConfirm: (Float) -> Unit
) {
    AdaptiveGlassDialog(
        show = show,
        title = "界面缩放",
        summary = "输入 80% ~ 110% 之间的缩放比例",
        onDismissRequest = onDismiss
    ) {
        val focusRequester = remember { FocusRequester() }
        val keyboardController = LocalSoftwareKeyboardController.current
        LaunchedEffect(show) {
            if (show) {
                focusRequester.requestFocus()
                keyboardController?.show()
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassTextField(
                state = textState,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
                inputTransformation = ScaleDigitsOnlyTransformation,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                lineLimits = TextFieldLineLimits.SingleLine,
                trailingIcon = {
                    Text(
                        text = "%",
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MiuixTheme.colorScheme.onSurfaceVariantActions
                    )
                }
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlassDialogButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) { Text("取消", style = MiuixTheme.textStyles.button) }
                GlassDialogButton(
                    onClick = {
                        val percent = textState.text.toString().toIntOrNull()?.toFloat() ?: currentPercent()
                        onConfirm(percent)
                    },
                    role = GlassDialogButtonRole.Primary,
                    modifier = Modifier.weight(1f)
                ) { Text("确定", style = MiuixTheme.textStyles.button) }
            }
        }
    }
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
    val bannerBg = when {
        isActivated && !isDark -> Color(0xFFDFFAE4)
        isActivated -> Color(0xFF1B3A24)
        !isDark -> Color(0xFFFFE5E3)
        else -> Color(0xFF3E1C1A)
    }
    val accentColor = if (isActivated) Color(0xFF36D167) else Color(0xFFFF5A52)
    val titleColor = if (!isDark) Color(0xFF101010) else Color(0xFFF5F5F5)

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
                            "原生跨设备通知" to "$nativeReceiveCount 收 / $nativeSendCount 发"
                        NotificationSolutionMode.VOICEASSIST_ONLY ->
                            "小爱通知转发" to "$activeRuleCount 规则 / $remoteDeviceCount 设备"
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
