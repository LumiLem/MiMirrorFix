// Adapted from compose-miuix-ui / Melox, Apache-2.0.
package com.xiaomi.mirror.fix.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.xiaomi.mirror.fix.ui.theme.NavigationTransitionStyle
import top.yukonga.miuix.kmp.nav.core.NavBackStack
import top.yukonga.miuix.kmp.nav.core.NavCornerClipMode
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.NavEntryBuilder
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.nav.transition.NavTransition
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal fun secondaryPageTransition(transitionStyle: NavigationTransitionStyle): NavTransition =
    if (transitionStyle == NavigationTransitionStyle.AOSP) {
        AospNavigationTransition
    } else {
        NavTransitions.MiuixDefault
    }

internal fun navigationTransitionCornerRadius(
    isWideScreen: Boolean,
    isInMultiWindow: Boolean,
    transitionStyle: NavigationTransitionStyle,
    systemCornerRadius: Dp,
): Dp = when {
    isInMultiWindow -> 0.dp
    transitionStyle == NavigationTransitionStyle.MIUIX && isWideScreen -> 0.dp
    transitionStyle == NavigationTransitionStyle.AOSP && systemCornerRadius <= 0.dp -> 32.dp
    else -> systemCornerRadius
}

/**
 * 热切换预测性返回手势与页面过渡动画，无需重建 Activity。
 */
@Composable
internal fun PredictiveNavDisplay(
    backStack: NavBackStack,
    predictiveBackEnabled: Boolean,
    transitionStyle: NavigationTransitionStyle,
    isWideScreen: Boolean,
    isInMultiWindow: Boolean,
    isDark: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: NavEntryBuilder.() -> Unit,
) {
    val hasPreviousEntries = backStack.size > 1
    val dispatcherOwner = LocalNavigationEventDispatcherOwner.current
    val systemCornerRadius = rememberNavSystemCornerRadius()
    val useAospTransition = transitionStyle == NavigationTransitionStyle.AOSP
    val cornerClipRadius = navigationTransitionCornerRadius(
        isWideScreen = isWideScreen,
        isInMultiWindow = isInMultiWindow,
        transitionStyle = transitionStyle,
        systemCornerRadius = systemCornerRadius,
    )
    val transition = secondaryPageTransition(transitionStyle)
    val effects = NavDisplayEffects(
        cornerClipRadius = cornerClipRadius,
        cornerClipMode = if (useAospTransition) NavCornerClipMode.All else NavCornerClipMode.Leading,
        dimAmount = if (useAospTransition) {
            if (isDark) 0.8f else 0.2f
        } else {
            0.5f
        },
        backdropColor = MiuixTheme.colorScheme.surface,
    )

    val pageDispatcherOwner = remember(dispatcherOwner) {
        object : NavigationEventDispatcherOwner {
            override val navigationEventDispatcher = (
                dispatcherOwner?.let { NavigationEventDispatcher(it.navigationEventDispatcher) }
                    ?: NavigationEventDispatcher()
                ).also { it.isEnabled = false }
        }
    }
    val pageDispatcher = pageDispatcherOwner.navigationEventDispatcher
    SideEffect {
        try {
            pageDispatcher.isEnabled = predictiveBackEnabled
        } catch (_: IllegalStateException) {
            // Parent dispatcher may already be disposed during teardown.
        }
    }
    DisposableEffect(pageDispatcher) {
        onDispose {
            try {
                pageDispatcher.dispose()
            } catch (_: IllegalStateException) {
                // Cascade disposed by parent.
            }
        }
    }

    BackHandler(
        enabled = !predictiveBackEnabled && hasPreviousEntries,
        onBack = onBack,
    )

    CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides pageDispatcherOwner) {
        NavDisplay(
            backStack = backStack,
            modifier = modifier,
            onBack = onBack,
            transition = transition,
            effects = effects,
            content = content,
        )
    }
}
