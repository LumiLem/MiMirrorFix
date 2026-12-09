package com.xiaomi.mirror.fix.ui.components.effect

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.xiaomi.mirror.fix.ui.layout.LocalIsWideScreen
import com.xiaomi.mirror.fix.ui.theme.LocalAppDarkMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.floor
import kotlin.time.Duration.Companion.milliseconds

/**
 * Renders the HyperOS animated gradient glow backdrop behind About hero content,
 * falling back cleanly to a multi-stop radial gradient when RuntimeShader is unavailable.
 */
@Composable
fun BgEffectBackground(
    dynamicBackground: Boolean,
    modifier: Modifier = Modifier,
    bgModifier: Modifier = Modifier,
    isFullSize: Boolean = false,
    effectBackground: Boolean = true,
    alpha: () -> Float = { 1f },
    content: @Composable BoxScope.() -> Unit
) {
    val shaderSupported = remember { isRuntimeShaderSupported() }
    val surface = MiuixTheme.colorScheme.surface
    val isDarkTheme = LocalAppDarkMode.current

    if (!shaderSupported) {
        Box(modifier = modifier.background(surface)) {
            if (effectBackground) {
                FallbackGradientField(
                    isDarkTheme = isDarkTheme,
                    surface = surface,
                    alpha = alpha,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(bgModifier)
                )
            }
            content()
        }
        return
    }

    val isWideScreen = LocalIsWideScreen.current
    val deviceType = if (isWideScreen) EffectDeviceType.PAD else EffectDeviceType.PHONE
    val painter = remember { BgEffectPainter() }
    val preset = remember(deviceType, isDarkTheme) {
        BgEffectConfig.get(deviceType, isDarkTheme)
    }
    val colorStage = remember { Animatable(0f) }
    val currentAlpha by rememberUpdatedState(alpha)

    LaunchedEffect(dynamicBackground, preset) {
        if (!dynamicBackground) return@LaunchedEffect
        val animatesColors = preset.colors1 !== preset.colors2 || preset.colors2 !== preset.colors3
        if (!animatesColors) return@LaunchedEffect

        var targetStage = floor(colorStage.value) + 1f
        while (isActive) {
            snapshotFlow { currentAlpha() > 0f }.first { it }
            delay((preset.colorInterpPeriod * 500).toLong().milliseconds)
            colorStage.animateTo(
                targetValue = targetStage,
                animationSpec = spring(dampingRatio = 0.9f, stiffness = 35f)
            )
            targetStage += 1f
        }
    }

    Box(modifier = modifier) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .then(bgModifier)
                .bgEffectDraw(
                    painter = painter,
                    preset = preset,
                    deviceType = deviceType,
                    isDarkTheme = isDarkTheme,
                    surface = surface,
                    effectBackground = effectBackground,
                    isFullSize = isFullSize,
                    playing = dynamicBackground,
                    colorStage = { colorStage.value },
                    alpha = alpha
                )
        )
        content()
    }
}

@Composable
private fun FallbackGradientField(
    isDarkTheme: Boolean,
    surface: Color,
    alpha: () -> Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val currentAlpha = alpha().coerceIn(0f, 1f)
        if (currentAlpha <= 0f) return@Canvas

        val orbs = if (isDarkTheme) {
            listOf(
                Triple(Offset(size.width * 0.22f, size.height * 0.16f), Color(0x663B2AE0), size.maxDimension * 0.58f),
                Triple(Offset(size.width * 0.80f, size.height * 0.22f), Color(0x558F36AA), size.maxDimension * 0.56f),
                Triple(Offset(size.width * 0.52f, size.height * 0.34f), Color(0x44006EDB), size.maxDimension * 0.55f)
            )
        } else {
            listOf(
                Triple(Offset(size.width * 0.20f, size.height * 0.16f), Color(0xD8FAD7E6), size.maxDimension * 0.62f),
                Triple(Offset(size.width * 0.82f, size.height * 0.18f), Color(0xD0B6BCFF), size.maxDimension * 0.60f),
                Triple(Offset(size.width * 0.50f, size.height * 0.34f), Color(0xC0D7DCFF), size.maxDimension * 0.58f)
            )
        }
        orbs.forEach { (center, color, radius) ->
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(color.copy(alpha = color.alpha * currentAlpha), Color.Transparent),
                    center = center,
                    radius = radius
                ),
                center = center,
                radius = radius
            )
        }
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.Transparent,
                0.42f to Color.Transparent,
                0.76f to surface
            )
        )
    }
}
