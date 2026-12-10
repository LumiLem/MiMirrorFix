package com.xiaomi.mirror.fix.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle
import top.yukonga.miuix.kmp.theme.platformDynamicColors
import top.yukonga.miuix.kmp.utils.PagerInterceptionMode

const val MIN_DENSITY_SCALE = 0.8f
const val MAX_DENSITY_SCALE = 1.1f
const val DEFAULT_DENSITY_SCALE = 1.0f
const val DEFAULT_CUSTOM_SEED_ARGB = 0xFF3482FFL
const val KEY_PREDICTIVE_BACK_ENABLED = "ui_predictive_back_enabled"

fun normalizeDensityScale(value: Float): Float =
    if (value.isFinite()) value.coerceIn(MIN_DENSITY_SCALE, MAX_DENSITY_SCALE) else DEFAULT_DENSITY_SCALE

enum class ThemeBaseMode(val key: String, val label: String) {
    SYSTEM("system", "跟随系统"),
    LIGHT("light", "浅色"),
    DARK("dark", "深色");

    companion object {
        fun fromKey(key: String?): ThemeBaseMode =
            entries.find { it.key == key } ?: SYSTEM
    }
}

enum class ThemeAccentPreset(
    val key: String,
    val label: String,
    val seedColor: Color?
) {
    WALLPAPER("wallpaper", "系统壁纸取色", null),
    BLUE("blue", "经典蓝", Color(0xFF3482FF)),
    GREEN("green", "森系绿", Color(0xFF36D167)),
    PURPLE("purple", "暮光紫", Color(0xFF7C4DFF)),
    YELLOW("yellow", "琥珀金", Color(0xFFFFB21D)),
    ORANGE("orange", "珊瑚橙", Color(0xFFFF5722)),
    PINK("pink", "樱花粉", Color(0xFFE91E63)),
    TEAL("teal", "青碧蓝", Color(0xFF00BCD4)),
    CUSTOM("custom", "自定义色盘...", null);

    companion object {
        fun fromKey(key: String?): ThemeAccentPreset =
            entries.find { it.key == key } ?: WALLPAPER
    }
}

enum class NavigationBarStyle(val key: String, val label: String, val desc: String) {
    OS4_GLASS("os4", "Glass (OS4 玻璃胶囊)", "悬浮玻璃胶囊底栏 + 渐进模糊顶栏"),
    ORIGINAL("classic", "Original (普通底栏)", "贴底全宽标准导航栏 + 模糊顶栏"),
    IOS_LIKE("ios_like", "iOS-like (液态玻璃)", "可拖拽高光液态玻璃悬浮底栏");

    companion object {
        fun fromKey(key: String?): NavigationBarStyle = when (key) {
            "classic", "original" -> ORIGINAL
            "ios_like", "liquid_glass" -> IOS_LIKE
            else -> OS4_GLASS
        }
    }
}

enum class NavigationTransitionStyle(val key: String, val label: String, val desc: String) {
    MIUIX("miuix", "Miuix 默认", "HyperOS 风格侧滑覆盖与渐变遮罩"),
    AOSP("aosp", "AOSP 原生", "系统级缩放卡片预览与经典滑入动画");

    companion object {
        fun fromKey(key: String?): NavigationTransitionStyle =
            entries.find { it.key == key } ?: MIUIX
    }
}

enum class PaletteStyleOption(
    val key: String,
    val label: String,
    val style: ThemePaletteStyle,
    val supportsSpec2025: Boolean
) {
    TONAL_SPOT("tonal_spot", "色调点 (平衡)", ThemePaletteStyle.TonalSpot, true),
    VIBRANT("vibrant", "鲜明 (高饱和)", ThemePaletteStyle.Vibrant, true),
    EXPRESSIVE("expressive", "表现力 (多彩)", ThemePaletteStyle.Expressive, true),
    NEUTRAL("neutral", "中性 (柔和)", ThemePaletteStyle.Neutral, true),
    FIDELITY("fidelity", "保真 (贴合原色)", ThemePaletteStyle.Fidelity, false),
    RAINBOW("rainbow", "彩虹 (广谱多色)", ThemePaletteStyle.Rainbow, false),
    CONTENT("content", "内容自适应", ThemePaletteStyle.Content, false),
    CMF("cmf", "质感 (CMF · 2026)", ThemePaletteStyle.Cmf, false);

    companion object {
        fun fromKey(key: String?): PaletteStyleOption =
            entries.find { it.key == key } ?: TONAL_SPOT
    }
}

@Immutable
data class UiAppearanceConfig(
    val baseMode: ThemeBaseMode = ThemeBaseMode.SYSTEM,
    val monetEnabled: Boolean = false,
    val accentPreset: ThemeAccentPreset = ThemeAccentPreset.WALLPAPER,
    val customSeedArgb: Long = DEFAULT_CUSTOM_SEED_ARGB,
    val paletteStyle: PaletteStyleOption = PaletteStyleOption.TONAL_SPOT,
    val useSpec2025: Boolean = true,
    val pureBlack: Boolean = false,
    val glassEffectsEnabled: Boolean = true,
    val barStyle: NavigationBarStyle = NavigationBarStyle.OS4_GLASS,
    val squircleEnabled: Boolean = true,
    val scrollEndHapticEnabled: Boolean = true,
    val pageUserScrollEnabled: Boolean = true,
    val predictiveBackEnabled: Boolean = true,
    val navigationTransitionStyle: NavigationTransitionStyle = NavigationTransitionStyle.MIUIX,
    val swipeDismissEnabled: Boolean = true,
    val pagerInterceptionMode: PagerInterceptionMode = PagerInterceptionMode.CrossAxis,
    val densityScale: Float = DEFAULT_DENSITY_SCALE
) {
    val colorSchemeMode: ColorSchemeMode
        get() = when (baseMode) {
            ThemeBaseMode.LIGHT -> if (monetEnabled) ColorSchemeMode.MonetLight else ColorSchemeMode.Light
            ThemeBaseMode.DARK -> if (monetEnabled) ColorSchemeMode.MonetDark else ColorSchemeMode.Dark
            ThemeBaseMode.SYSTEM -> if (monetEnabled) ColorSchemeMode.MonetSystem else ColorSchemeMode.System
        }

    fun resolveIsDark(systemDark: Boolean): Boolean = when (baseMode) {
        ThemeBaseMode.LIGHT -> false
        ThemeBaseMode.DARK -> true
        ThemeBaseMode.SYSTEM -> systemDark
    }
}

val LocalUiAppearance = staticCompositionLocalOf { UiAppearanceConfig() }
val LocalAppDarkMode = staticCompositionLocalOf { false }
val LocalAppMonetEnabled = staticCompositionLocalOf { false }
val LocalPlatformDensity = staticCompositionLocalOf<Density?> { null }
val LocalOverlayBackdrop = compositionLocalOf<Backdrop?> { null }

/**
 * 页面内容图层（列表区域）的 backdrop，用于页内内联渲染的玻璃弹层。
 *
 * 它与 [LocalOverlayBackdrop] 的区别：后者录制的是整个 Activity 内容（包含页内覆盖层），
 * 内联弹窗采样它会采样到自己，小米 hwui 的背景模糊链会递归到栈溢出；
 * 这里的图层只录制列表区域，页内弹层始终是它的兄弟节点，采样安全。
 */
val LocalPageContentBackdrop = compositionLocalOf<Backdrop?> { null }

@Composable
fun rememberBlurBackdrop(enabled: Boolean = LocalUiAppearance.current.glassEffectsEnabled): LayerBackdrop? {
    if (!enabled || !isRuntimeShaderSupported()) return null
    return rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
}

@Composable
fun isInDarkTheme(): Boolean = LocalAppDarkMode.current

@Composable
fun MiMirrorFixTheme(
    appearance: UiAppearanceConfig,
    content: @Composable () -> Unit
) {
    val isDark = appearance.resolveIsDark(isSystemInDarkTheme())
    val colorSchemeMode = appearance.colorSchemeMode
    val colorSpec = if (appearance.useSpec2025 && appearance.paletteStyle.supportsSpec2025) {
        ThemeColorSpec.Spec2025
    } else {
        ThemeColorSpec.Spec2021
    }
    val systemSeedColor = if (appearance.monetEnabled && appearance.accentPreset == ThemeAccentPreset.WALLPAPER) {
        platformDynamicColors(isDark).primary
    } else {
        null
    }
    val keyColor = when {
        !appearance.monetEnabled -> null
        appearance.accentPreset == ThemeAccentPreset.WALLPAPER -> systemSeedColor
        appearance.accentPreset == ThemeAccentPreset.CUSTOM -> Color(appearance.customSeedArgb.toInt())
        else -> appearance.accentPreset.seedColor
    }
    val controller = remember(
        colorSchemeMode,
        keyColor,
        appearance.paletteStyle,
        colorSpec,
        isDark
    ) {
        ThemeController(
            colorSchemeMode = colorSchemeMode,
            keyColor = keyColor,
            colorSpec = colorSpec,
            paletteStyle = appearance.paletteStyle.style,
            isDark = isDark
        )
    }

    val platformDensity = LocalDensity.current
    val normalizedScale = normalizeDensityScale(appearance.densityScale)
    val scaledDensity = remember(platformDensity, normalizedScale) {
        if (normalizedScale == DEFAULT_DENSITY_SCALE) {
            platformDensity
        } else {
            Density(
                density = platformDensity.density * normalizedScale,
                fontScale = platformDensity.fontScale
            )
        }
    }

    val rawColors = controller.currentColors()
    val themedColors = remember(rawColors, isDark, appearance.pureBlack) {
        if (appearance.pureBlack && isDark) {
            rawColors.copy(
                background = Color.Black,
                surface = Color.Black
            )
        } else {
            rawColors
        }
    }

    MiuixTheme(colors = themedColors) {
        CompositionLocalProvider(
            LocalUiAppearance provides appearance,
            LocalAppDarkMode provides isDark,
            LocalAppMonetEnabled provides appearance.monetEnabled,
            LocalPlatformDensity provides platformDensity,
            LocalDensity provides scaledDensity,
            LocalSquircleEnabled provides appearance.squircleEnabled,
            content = content
        )
    }
}
