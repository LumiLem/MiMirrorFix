package com.xiaomi.mirror.fix.ui.theme

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import com.xiaomi.mirror.fix.ui.layout.AdaptiveDropdownPreference
import com.xiaomi.mirror.fix.ui.layout.AdaptiveGlassDialog
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.ColorPalette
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

private val GestureModeOptions = listOf(
    PagerInterceptionMode.CrossAxis to "防误触接管 (推荐)",
    PagerInterceptionMode.Native to "系统原生滑动"
)

@Stable
internal class AppearanceDialogsState(
    initialCustomSeedArgb: Long,
    initialDensityPercent: Float,
    val densityScaleTextState: TextFieldState,
    private val onApplyDensityScale: (Float) -> Unit
) {
    var showCustomColorDialog by mutableStateOf(false)
    var draftCustomColor by mutableStateOf(Color(initialCustomSeedArgb.toInt()))
    var showDensityScaleDialog by mutableStateOf(false)
    var densityScaleDraft by mutableFloatStateOf(initialDensityPercent)

    fun openCustomColor(seedArgb: Long) {
        draftCustomColor = Color(seedArgb.toInt())
        showCustomColorDialog = true
    }

    fun openDensityScale() {
        densityScaleTextState.setTextAndPlaceCursorAtEnd(densityScaleDraft.roundToInt().toString())
        showDensityScaleDialog = true
    }

    fun applyDensityScale(percent: Float) {
        val nextPercent = percent.roundToInt().coerceIn(
            (MIN_DENSITY_SCALE * 100f).roundToInt(),
            (MAX_DENSITY_SCALE * 100f).roundToInt()
        )
        val nextScale = normalizeDensityScale(nextPercent / 100f)
        densityScaleDraft = nextScale * 100f
        onApplyDensityScale(nextScale)
    }
}

@Composable
internal fun rememberAppearanceDialogsState(
    appearance: UiAppearanceConfig,
    onUpdateAppearance: (UiAppearanceConfig) -> Unit
): AppearanceDialogsState {
    val densityScaleTextState = rememberTextFieldState()
    val currentAppearance by rememberUpdatedState(appearance)
    val currentOnUpdateAppearance by rememberUpdatedState(onUpdateAppearance)
    val state = remember(densityScaleTextState) {
        AppearanceDialogsState(
            initialCustomSeedArgb = currentAppearance.customSeedArgb,
            initialDensityPercent = (currentAppearance.densityScale * 100f).roundToInt().toFloat(),
            densityScaleTextState = densityScaleTextState,
            onApplyDensityScale = { nextScale ->
                currentOnUpdateAppearance(currentAppearance.copy(densityScale = nextScale))
            }
        )
    }
    LaunchedEffect(appearance.densityScale) {
        state.densityScaleDraft = (appearance.densityScale * 100f).roundToInt().toFloat()
    }
    return state
}

internal fun LazyListScope.appearanceSettingsItems(
    appearance: UiAppearanceConfig,
    isDark: Boolean,
    isWideScreen: Boolean,
    shaderSupported: Boolean,
    dialogsState: AppearanceDialogsState,
    onUpdateAppearance: (UiAppearanceConfig) -> Unit
) {
    val accentItems = ThemeAccentPreset.entries.map { it.label }
    val selectedAccentIdx = ThemeAccentPreset.entries.indexOf(appearance.accentPreset).coerceAtLeast(0)
    val paletteItems = PaletteStyleOption.entries.map { it.label }
    val selectedPaletteIdx = PaletteStyleOption.entries.indexOf(appearance.paletteStyle).coerceAtLeast(0)
    val barStyleItems = NavigationBarStyle.entries.map { it.label }
    val selectedBarStyleIdx = NavigationBarStyle.entries.indexOf(appearance.barStyle).coerceAtLeast(0)
    val transitionStyleItems = NavigationTransitionStyle.entries.map { it.label }
    val selectedTransitionStyleIdx = NavigationTransitionStyle.entries.indexOf(appearance.navigationTransitionStyle).coerceAtLeast(0)
    val gestureItems = GestureModeOptions.map { it.second }
    val selectedGestureIdx = GestureModeOptions.indexOfFirst { it.first == appearance.pagerInterceptionMode }.coerceAtLeast(0)

    item(key = "theme_preview_title") { SmallTitle(text = "主题与色彩", modifier = Modifier.animateItem()) }

    item(key = "theme_preview_row") {
        Row(
            modifier = Modifier
                .animateItem()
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
                .animateItem()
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
                                dialogsState.openCustomColor(appearance.customSeedArgb)
                            }
                        }
                    )
                    if (appearance.accentPreset == ThemeAccentPreset.CUSTOM) {
                        ArrowPreference(
                            title = "打开调色盘",
                            summary = "从完整色谱中自由选取主题强调色",
                            onClick = { dialogsState.openCustomColor(appearance.customSeedArgb) }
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

    item(key = "interface_effects_title") { SmallTitle(text = "界面与效果", modifier = Modifier.animateItem()) }

    item(key = "interface_effects_card") {
        Card(
            modifier = Modifier
                .animateItem()
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        ) {
            val barStyleTitle = if (isWideScreen) "侧边栏与顶栏风格" else "底栏风格"
            val barStyleSummary = when {
                isWideScreen && appearance.barStyle == NavigationBarStyle.OS4_GLASS && appearance.glassEffectsEnabled ->
                    "宽屏使用 HyperOS 4 玻璃侧边栏 + 渐进模糊顶栏"
                isWideScreen && appearance.barStyle == NavigationBarStyle.OS4_GLASS ->
                    "已关闭毛玻璃效果，宽屏已回退为经典侧边栏"
                isWideScreen ->
                    "宽屏使用经典左侧边栏；「${appearance.barStyle.label}」底栏仅在窄屏生效"
                appearance.barStyle == NavigationBarStyle.IOS_LIKE && (!shaderSupported || !appearance.glassEffectsEnabled) ->
                    "未启用实时毛玻璃或系统不支持着色器，已退回纯色滑动胶囊"
                else -> appearance.barStyle.desc
            }
            AdaptiveDropdownPreference(
                title = barStyleTitle,
                summary = barStyleSummary,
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
                        text = "${dialogsState.densityScaleDraft.roundToInt()}%",
                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                        color = MiuixTheme.colorScheme.onSurfaceVariantActions
                    )
                },
                bottomAction = {
                    Slider(
                        value = dialogsState.densityScaleDraft.coerceIn(
                            MIN_DENSITY_SCALE * 100f,
                            MAX_DENSITY_SCALE * 100f
                        ),
                        onValueChange = { dialogsState.densityScaleDraft = it },
                        modifier = Modifier.fillMaxWidth(),
                        valueRange = (MIN_DENSITY_SCALE * 100f)..(MAX_DENSITY_SCALE * 100f),
                        onValueChangeFinished = { dialogsState.applyDensityScale(dialogsState.densityScaleDraft) },
                        showKeyPoints = true,
                        keyPoints = DensityScaleKeyPoints,
                        magnetThreshold = 0.01f,
                        hapticEffect = SliderDefaults.SliderHapticEffect.Step
                    )
                },
                holdDownState = dialogsState.showDensityScaleDialog,
                onClick = { dialogsState.openDensityScale() }
            )
        }
    }

    item(key = "navigation_interaction_title") { SmallTitle(text = "导航与交互", modifier = Modifier.animateItem()) }

    item(key = "navigation_interaction_card") {
        Card(
            modifier = Modifier
                .animateItem()
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        ) {
            SwitchPreference(
                title = "列表触底震动反馈",
                summary = if (appearance.scrollEndHapticEnabled) {
                    "列表滑动至顶部或底部边缘时提供轻触震动反馈"
                } else {
                    "已关闭列表滚动边缘震动反馈"
                },
                checked = appearance.scrollEndHapticEnabled,
                onCheckedChange = { onUpdateAppearance(appearance.copy(scrollEndHapticEnabled = it)) }
            )
            SwitchPreference(
                title = "左右滑动切换标签页",
                summary = if (appearance.pageUserScrollEnabled) {
                    "支持在主页横向滑动切换「跨设备通知 / 设备互联 / 设置」"
                } else {
                    "已锁定横向滑动，仅通过底部导航栏或侧边栏切换"
                },
                checked = appearance.pageUserScrollEnabled,
                onCheckedChange = { onUpdateAppearance(appearance.copy(pageUserScrollEnabled = it)) }
            )
            AnimatedVisibility(
                visible = appearance.pageUserScrollEnabled,
                enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()
            ) {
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
                        GestureModeOptions.getOrNull(idx)?.let { (mode, _) ->
                            onUpdateAppearance(appearance.copy(pagerInterceptionMode = mode))
                        }
                    }
                )
            }
            SwitchPreference(
                title = "侧滑返回二级页面",
                summary = if (appearance.swipeDismissEnabled) {
                    "在二级页面支持边缘右滑 1:1 跟手退回"
                } else {
                    "已关闭二级页内滑动退回手势"
                },
                checked = appearance.swipeDismissEnabled,
                onCheckedChange = { onUpdateAppearance(appearance.copy(swipeDismissEnabled = it)) }
            )
            SwitchPreference(
                title = "预测性返回手势",
                summary = if (appearance.predictiveBackEnabled) {
                    "启用系统边缘侧滑返回 1:1 实时预览动画"
                } else {
                    "已关闭预测性返回实时预览，即时生效无需重启"
                },
                checked = appearance.predictiveBackEnabled,
                onCheckedChange = { onUpdateAppearance(appearance.copy(predictiveBackEnabled = it)) }
            )
            AnimatedVisibility(
                visible = appearance.predictiveBackEnabled,
                enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()
            ) {
                AdaptiveDropdownPreference(
                    title = "页面过渡风格",
                    summary = appearance.navigationTransitionStyle.desc,
                    items = transitionStyleItems,
                    selectedIndex = selectedTransitionStyleIdx,
                    onSelectedIndexChange = { idx ->
                        NavigationTransitionStyle.entries.getOrNull(idx)?.let { style ->
                            onUpdateAppearance(appearance.copy(navigationTransitionStyle = style))
                        }
                    }
                )
            }
        }
    }

    item(key = "appearance_reset_card") {
        val isDefaultAppearance = appearance == UiAppearanceConfig()
        Card(
            modifier = Modifier
                .animateItem()
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(top = 4.dp)
        ) {
            ArrowPreference(
                title = "恢复默认外观",
                summary = if (isDefaultAppearance) "当前已是默认推荐设置" else "将主题、配色、模糊与交互恢复为默认",
                enabled = !isDefaultAppearance,
                onClick = { onUpdateAppearance(UiAppearanceConfig()) }
            )
        }
    }
}

@Composable
internal fun AppearanceDialogs(
    appearance: UiAppearanceConfig,
    onUpdateAppearance: (UiAppearanceConfig) -> Unit,
    state: AppearanceDialogsState
) {
    AdaptiveGlassDialog(
        show = state.showCustomColorDialog,
        title = "自定义强调色",
        summary = "选择主色调，系统将按当前配色风格生成整套主题颜色",
        onDismissRequest = { state.showCustomColorDialog = false }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
            ) {
                ColorPalette(
                    color = state.draftCustomColor,
                    onColorChanged = { state.draftCustomColor = it },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlassDialogButton(
                    onClick = { state.showCustomColorDialog = false },
                    modifier = Modifier.weight(1f)
                ) { Text("取消", style = MiuixTheme.textStyles.button) }
                GlassDialogButton(
                    onClick = {
                        val argb = state.draftCustomColor.toArgb().toLong() and 0xFFFFFFFFL
                        onUpdateAppearance(
                            appearance.copy(
                                accentPreset = ThemeAccentPreset.CUSTOM,
                                customSeedArgb = argb
                            )
                        )
                        state.showCustomColorDialog = false
                    },
                    role = GlassDialogButtonRole.Primary,
                    modifier = Modifier.weight(1f)
                ) { Text("应用", style = MiuixTheme.textStyles.button) }
            }
        }
    }

    DensityScaleDialog(
        show = state.showDensityScaleDialog,
        textState = state.densityScaleTextState,
        currentPercent = { state.densityScaleDraft },
        onDismiss = { state.showDensityScaleDialog = false },
        onConfirm = { percent ->
            state.applyDensityScale(percent)
            state.showDensityScaleDialog = false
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
