package com.xiaomi.mirror.fix.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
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

enum class NavigationBarStyle(val key: String, val label: String, val desc: String) {
    OS4_GLASS("os4", "HyperOS 4 玻璃胶囊 (默认)", "悬浮玻璃胶囊底栏 + 渐进模糊顶栏 + 玻璃浮层"),
    OS3_FLOATING("os3", "HyperOS 3 悬浮胶囊", "传统悬浮胶囊底栏 + 模糊顶栏"),
    CLASSIC("classic", "经典贴底导航栏", "经典全宽贴底导航栏");

    companion object {
        fun fromKey(key: String?): NavigationBarStyle =
            entries.find { it.key == key } ?: OS4_GLASS
    }
}

enum class PaletteStyleOption(val key: String, val label: String, val style: ThemePaletteStyle) {
    TONAL_SPOT("tonal_spot", "默认平衡 (TonalSpot)", ThemePaletteStyle.TonalSpot),
    VIBRANT("vibrant", "鲜艳高彩度 (Vibrant)", ThemePaletteStyle.Vibrant),
    EXPRESSIVE("expressive", "创意多色相 (Expressive)", ThemePaletteStyle.Expressive),
    NEUTRAL("neutral", "柔和低彩度 (Neutral)", ThemePaletteStyle.Neutral),
    FIDELITY("fidelity", "贴合原色 (Fidelity)", ThemePaletteStyle.Fidelity);

    companion object {
        fun fromKey(key: String?): PaletteStyleOption =
            entries.find { it.key == key } ?: TONAL_SPOT
    }
}

@Immutable
data class UiAppearanceConfig(
    val colorSchemeMode: ColorSchemeMode = ColorSchemeMode.System,
    val paletteStyle: PaletteStyleOption = PaletteStyleOption.TONAL_SPOT,
    val useSpec2025: Boolean = true,
    val glassEffectsEnabled: Boolean = true,
    val barStyle: NavigationBarStyle = NavigationBarStyle.OS4_GLASS,
    val squircleEnabled: Boolean = true
)

val LocalUiAppearance = staticCompositionLocalOf { UiAppearanceConfig() }
val LocalOverlayBackdrop = compositionLocalOf<Backdrop?> { null }

@Composable
fun rememberBlurBackdrop(enabled: Boolean = LocalUiAppearance.current.glassEffectsEnabled): LayerBackdrop? {
    if (!enabled || !isRuntimeShaderSupported()) return null
    return rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
}

@Composable
fun isInDarkTheme(): Boolean = when (LocalUiAppearance.current.colorSchemeMode) {
    ColorSchemeMode.Light, ColorSchemeMode.MonetLight -> false
    ColorSchemeMode.Dark, ColorSchemeMode.MonetDark -> true
    else -> isSystemInDarkTheme()
}

@Composable
fun MiMirrorFixTheme(
    appearance: UiAppearanceConfig,
    content: @Composable () -> Unit
) {
    val colorSpec = if (appearance.useSpec2025) ThemeColorSpec.Spec2025 else ThemeColorSpec.Spec2021
    val controller = remember(
        appearance.colorSchemeMode,
        appearance.paletteStyle,
        colorSpec
    ) {
        ThemeController(
            colorSchemeMode = appearance.colorSchemeMode,
            colorSpec = colorSpec,
            paletteStyle = appearance.paletteStyle.style
        )
    }
    CompositionLocalProvider(
        LocalUiAppearance provides appearance,
        LocalSquircleEnabled provides appearance.squircleEnabled
    ) {
        MiuixTheme(controller = controller, content = content)
    }
}
