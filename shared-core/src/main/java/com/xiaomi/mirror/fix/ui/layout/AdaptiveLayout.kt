@file:OptIn(ExperimentalScrollBarApi::class)

package com.xiaomi.mirror.fix.ui.layout

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.xiaomi.mirror.fix.ui.components.AppSymbols
import com.xiaomi.mirror.fix.ui.theme.LocalOverlayBackdrop
import com.xiaomi.mirror.fix.ui.theme.LocalUiAppearance
import com.xiaomi.mirror.fix.ui.theme.NavigationBarStyle
import com.xiaomi.mirror.fix.ui.theme.isInDarkTheme
import com.xiaomi.mirror.fix.ui.theme.rememberBlurBackdrop
import top.yukonga.miuix.kmp.basic.FloatingNavigationBar
import top.yukonga.miuix.kmp.basic.FloatingNavigationBarItem
import top.yukonga.miuix.kmp.basic.FloatingToolbarDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.basic.VerticalDivider
import top.yukonga.miuix.kmp.basic.VerticalScrollBar
import top.yukonga.miuix.kmp.basic.rememberScrollBarAdapter
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.interfaces.ExperimentalScrollBarApi
import top.yukonga.miuix.kmp.material.EdgeStroke
import top.yukonga.miuix.kmp.material.EdgeStrokes
import top.yukonga.miuix.kmp.material.edgeStroke
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Immutable
data class WindowMetrics(
    val widthDp: Dp,
    val heightDp: Dp,
    val isWideScreen: Boolean,
    val expandRail: Boolean,
    val isDualPane: Boolean
)

@Composable
fun rememberWindowMetrics(): WindowMetrics {
    val windowInfo = LocalWindowInfo.current
    val density = LocalDensity.current
    return remember(windowInfo, density) {
        computedStateOf {
            val size = windowInfo.containerSize
            if (size.width <= 0 || size.height <= 0) {
                WindowMetrics(0.dp, 0.dp, isWideScreen = false, expandRail = false, isDualPane = false)
            } else {
                with(density) {
                    val widthDp = size.width.toDp()
                    val heightDp = size.height.toDp()
                    val ratio = heightDp / widthDp
                    val wide = widthDp >= 840.dp || (widthDp >= 600.dp && ratio < 1.2f)
                    val expand = widthDp >= 1200.dp
                    val dualPane = widthDp >= 780.dp
                    WindowMetrics(
                        widthDp = widthDp,
                        heightDp = heightDp,
                        isWideScreen = wide,
                        expandRail = expand,
                        isDualPane = dualPane
                    )
                }
            }
        }
    }.value
}

@Composable
fun isInMultiWindowMode(): Boolean {
    val activity = LocalContext.current as? Activity
    return activity?.isInMultiWindowMode == true
}

@Stable
class AppPageInsets(
    val windowInsets: WindowInsets,
    val safeInsets: WindowInsets,
    private val overlayStart: () -> Dp
) {
    val contentInsets: WindowInsets = object : WindowInsets {
        override fun getLeft(density: Density, layoutDirection: LayoutDirection): Int =
            safeInsets.getLeft(density, layoutDirection) +
                if (layoutDirection == LayoutDirection.Ltr) with(density) { overlayStart().roundToPx() } else 0

        override fun getRight(density: Density, layoutDirection: LayoutDirection): Int =
            safeInsets.getRight(density, layoutDirection) +
                if (layoutDirection == LayoutDirection.Rtl) with(density) { overlayStart().roundToPx() } else 0

        override fun getTop(density: Density): Int = safeInsets.getTop(density)

        override fun getBottom(density: Density): Int = safeInsets.getBottom(density)
    }
}

val LocalAppPageInsets = staticCompositionLocalOf {
    AppPageInsets(WindowInsets(0), WindowInsets(0)) { 0.dp }
}
val LocalIsWideScreen = staticCompositionLocalOf { false }
val LocalIsDualPane = staticCompositionLocalOf { false }
val LocalTopAppBarTitleAlpha = staticCompositionLocalOf<() -> Float> { { 1f } }
val LocalTopAppBarCenterObstructionStart = staticCompositionLocalOf<() -> Dp> { { Dp.Unspecified } }

@Composable
fun rememberAppPageInsets(
    startAlreadyReserved: Boolean,
    overlayStart: () -> Dp
): AppPageInsets {
    val windowInsets = WindowInsets.systemBars.union(WindowInsets.captionBar).union(WindowInsets.displayCutout)
    return remember(windowInsets, startAlreadyReserved, overlayStart) {
        val safeInsets = if (startAlreadyReserved) {
            windowInsets.only(WindowInsetsSides.End + WindowInsetsSides.Vertical)
        } else {
            windowInsets
        }
        AppPageInsets(windowInsets, safeInsets, overlayStart)
    }
}

@Composable
fun Modifier.appPageHorizontalInsets(): Modifier = windowInsetsPadding(
    LocalAppPageInsets.current.contentInsets.only(WindowInsetsSides.Horizontal)
)

@Composable
fun Modifier.appPageTopBarInsets(): Modifier = appPageHorizontalInsets().windowInsetsPadding(
    LocalAppPageInsets.current.safeInsets.only(WindowInsetsSides.Top)
)

@Composable
fun pageContentPadding(
    innerPadding: PaddingValues,
    outerPadding: PaddingValues = PaddingValues(0.dp),
    extraTop: Dp = 0.dp,
    extraBottom: Dp = 0.dp
): PaddingValues {
    val pagePadding = LocalAppPageInsets.current.contentInsets.asPaddingValues()
    return remember(innerPadding, outerPadding, pagePadding, extraTop, extraBottom) {
        object : PaddingValues {
            override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp = maxOf(
                innerPadding.calculateLeftPadding(layoutDirection),
                outerPadding.calculateLeftPadding(layoutDirection),
                pagePadding.calculateLeftPadding(layoutDirection)
            )

            override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp = maxOf(
                innerPadding.calculateRightPadding(layoutDirection),
                outerPadding.calculateRightPadding(layoutDirection),
                pagePadding.calculateRightPadding(layoutDirection)
            )

            override fun calculateTopPadding(): Dp = maxOf(
                innerPadding.calculateTopPadding(),
                outerPadding.calculateTopPadding(),
                pagePadding.calculateTopPadding()
            ) + extraTop

            override fun calculateBottomPadding(): Dp = maxOf(
                innerPadding.calculateBottomPadding(),
                outerPadding.calculateBottomPadding(),
                pagePadding.calculateBottomPadding()
            ) + extraBottom
        }
    }
}

@Composable
fun Modifier.pageScrollModifiers(
    scrollBehavior: ScrollBehavior
): Modifier {
    val state = scrollBehavior.state
    val onOffsetChanged: (Float) -> Unit = remember(state) {
        { state.overscrollOffset = it }
    }
    return this
        .scrollEndHaptic()
        .overScrollVertical(onOffsetChanged = onOffsetChanged)
        .nestedScroll(scrollBehavior.nestedScrollConnection)
        .fillMaxHeight()
}

@Composable
fun AdaptivePageTopBar(
    title: String,
    subtitle: String = "",
    scrollBehavior: ScrollBehavior,
    isContentScrolled: Boolean,
    backdrop: LayerBackdrop?,
    onRefresh: () -> Unit
) {
    val appearance = LocalUiAppearance.current
    val isWideScreen = LocalIsWideScreen.current
    val titleAlpha = LocalTopAppBarTitleAlpha.current
    val centerObstructionStart = LocalTopAppBarCenterObstructionStart.current()
    val blurActive = appearance.glassEffectsEnabled && backdrop != null && isRuntimeShaderSupported()
    val useGlassTopBar = appearance.glassEffectsEnabled && appearance.barStyle == NavigationBarStyle.OS4_GLASS
    val insetModifier = Modifier.appPageTopBarInsets()

    if (useGlassTopBar) {
        GlassTopAppBar(
            title = title,
            isContentScrolled = isContentScrolled,
            contentModifier = insetModifier,
            expandable = !isWideScreen,
            progressiveBlur = blurActive,
            backdrop = backdrop,
            subtitle = subtitle,
            scrollBehavior = scrollBehavior,
            defaultWindowInsetsPadding = false,
            titleAlpha = titleAlpha,
            centerObstructionStart = centerObstructionStart,
            actions = {
                GlassIconButton(onClick = onRefresh) {
                    Icon(
                        imageVector = AppSymbols.Refresh,
                        contentDescription = "刷新",
                        modifier = Modifier.size(24.dp),
                        tint = MiuixTheme.colorScheme.onSurface
                    )
                }
            }
        )
    } else {
        val barColor = if (blurActive) Color.Transparent else MiuixTheme.colorScheme.surface
        val surfaceColor = MiuixTheme.colorScheme.surface
        Box {
            if (blurActive && backdrop != null) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .textureBlur(
                            backdrop = backdrop,
                            shape = RectangleShape,
                            blurRadius = 25f,
                            colors = BlurDefaults.blurColors(
                                blendColors = listOf(BlendColorEntry(color = surfaceColor.copy(alpha = 0.82f)))
                            )
                        )
                )
            }
            TopAppBar(
                title = title,
                subtitle = subtitle,
                modifier = Modifier
                    .background(barColor)
                    .then(insetModifier),
                expandable = !isWideScreen,
                color = Color.Transparent,
                scrollBehavior = scrollBehavior,
                defaultWindowInsetsPadding = false,
                centerObstructionStart = centerObstructionStart,
                actions = {
                    IconButton(onClick = onRefresh) {
                        Icon(
                            imageVector = AppSymbols.Refresh,
                            contentDescription = "刷新",
                            modifier = Modifier.size(22.dp),
                            tint = MiuixTheme.colorScheme.onSurface
                        )
                    }
                }
            )
        }
    }
}

@Composable
fun AdaptiveBottomNavigation(
    items: List<NavigationItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    backdrop: LayerBackdrop?
) {
    val appearance = LocalUiAppearance.current
    val blurActive = appearance.glassEffectsEnabled && backdrop != null && isRuntimeShaderSupported()
    val isDark = isInDarkTheme()
    val floatingShape = remember { RoundedCornerShape(FloatingToolbarDefaults.CornerRadius) }
    val floatingStroke: EdgeStroke = remember(isDark) {
        if (isDark) EdgeStrokes.MiddleDark else EdgeStrokes.MiddleLight
    }

    when (appearance.barStyle) {
        NavigationBarStyle.OS4_GLASS -> {
            val glassItems = remember(items) {
                items.map { GlassNavigationItem(icon = it.icon, label = it.label) }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                GlassNavigationBar(
                    items = glassItems,
                    selectedIndex = selectedIndex,
                    onSelect = onSelect,
                    backdrop = if (blurActive) backdrop else null,
                    modifier = Modifier.widthIn(max = 88.dp * items.size + GlassNavigationBarDefaults.ContentPaddingHorizontal * 2)
                )
            }
        }
        NavigationBarStyle.OS3_FLOATING -> {
            val barColor = if (blurActive) Color.Transparent else MiuixTheme.colorScheme.surfaceContainer
            FloatingNavigationBar(
                modifier = if (blurActive && backdrop != null) {
                    Modifier
                        .textureBlur(
                            backdrop = backdrop,
                            shape = floatingShape,
                            blurRadius = 25f,
                            colors = BlurDefaults.blurColors(
                                blendColors = listOf(BlendColorEntry(color = MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.65f)))
                            )
                        )
                        .edgeStroke(shape = floatingShape, stroke = floatingStroke)
                } else {
                    Modifier
                },
                color = barColor
            ) {
                items.forEachIndexed { index, item ->
                    FloatingNavigationBarItem(
                        selected = selectedIndex == index,
                        onClick = { onSelect(index) },
                        icon = item.icon,
                        label = item.label
                    )
                }
            }
        }
        NavigationBarStyle.CLASSIC -> {
            val barColor = if (blurActive) Color.Transparent else MiuixTheme.colorScheme.surface
            Box(
                modifier = Modifier
                    .then(
                        if (blurActive && backdrop != null) {
                            Modifier.textureBlur(
                                backdrop = backdrop,
                                shape = RectangleShape,
                                blurRadius = 25f,
                                colors = BlurDefaults.blurColors(
                                    blendColors = listOf(BlendColorEntry(color = MiuixTheme.colorScheme.surface.copy(alpha = 0.82f)))
                                )
                            )
                        } else {
                            Modifier
                        }
                    )
                    .background(barColor)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            ) {
                NavigationBar(color = barColor) {
                    items.forEachIndexed { index, item ->
                        NavigationBarItem(
                            selected = selectedIndex == index,
                            onClick = { onSelect(index) },
                            icon = item.icon,
                            label = item.label
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AdaptiveDropdownPreference(
    title: String,
    summary: String? = null,
    items: List<String>,
    selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showValue: Boolean = true
) {
    val appearance = LocalUiAppearance.current
    val overlayBackdrop = LocalOverlayBackdrop.current
    GlassDropdownPreference(
        items = items,
        selectedIndex = selectedIndex,
        onSelectedIndexChange = onSelectedIndexChange,
        title = title,
        summary = summary,
        backdrop = if (appearance.glassEffectsEnabled) overlayBackdrop else null,
        modifier = modifier,
        enabled = enabled,
        showValue = showValue
    )
}

@Composable
fun AdaptiveGlassDialog(
    show: Boolean,
    onDismissRequest: () -> Unit,
    title: String? = null,
    summary: String? = null,
    maxWidth: Dp = 440.dp,
    outsideMargin: DpSize = DpSize(16.dp, 16.dp),
    insideMargin: DpSize = DpSize(24.dp, 24.dp),
    onDismissFinished: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val appearance = LocalUiAppearance.current
    val overlayBackdrop = LocalOverlayBackdrop.current
    GlassDialog(
        show = show,
        onDismissRequest = onDismissRequest,
        backdrop = if (appearance.glassEffectsEnabled) overlayBackdrop else null,
        title = title,
        summary = summary,
        maxWidth = maxWidth,
        outsideMargin = outsideMargin,
        insideMargin = insideMargin,
        onDismissFinished = onDismissFinished,
        content = content
    )
}

@Composable
fun AdaptiveSheetOrDialog(
    show: Boolean,
    onDismissRequest: () -> Unit,
    title: String,
    summary: String? = null,
    maxDialogWidth: Dp = 600.dp,
    startAction: (@Composable () -> Unit)? = null,
    endAction: (@Composable () -> Unit)? = null,
    onDismissFinished: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val isWideScreen = LocalIsWideScreen.current
    val appearance = LocalUiAppearance.current
    val overlayBackdrop = LocalOverlayBackdrop.current
    val backdrop = if (appearance.glassEffectsEnabled) overlayBackdrop else null

    if (isWideScreen) {
        GlassDialog(
            show = show,
            onDismissRequest = onDismissRequest,
            backdrop = backdrop,
            title = title,
            summary = summary,
            maxWidth = maxDialogWidth,
            insideMargin = DpSize(0.dp, 20.dp),
            onDismissFinished = onDismissFinished
        ) {
            content()
        }
    } else {
        GlassBottomSheet(
            show = show,
            onDismissRequest = onDismissRequest,
            backdrop = backdrop,
            title = title,
            startAction = startAction,
            endAction = endAction,
            progressiveBlur = false,
            insideMargin = DpSize(0.dp, 0.dp),
            onDismissFinished = onDismissFinished
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(innerPadding)
            ) {
                if (!summary.isNullOrBlank()) {
                    Text(
                        text = summary,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp)
                            .padding(bottom = 10.dp)
                    )
                }
                content()
                Spacer(modifier = Modifier.navigationBarsPadding().height(12.dp))
            }
        }
    }
}

@Composable
fun AdaptiveTabScaffold(
    title: String,
    subtitle: String = "",
    outerPadding: PaddingValues,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    singleColumnContent: LazyListScope.() -> Unit,
    dualLeftContent: LazyListScope.() -> Unit,
    dualRightContent: LazyListScope.() -> Unit,
    dialogs: @Composable () -> Unit = {}
) {
    val isDualPane = LocalIsDualPane.current
    val topBarScrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberBlurBackdrop()
    val singleListState = rememberLazyListState()
    val leftListState = rememberLazyListState()
    val rightListState = rememberLazyListState()

    val isScrolled by remember(isDualPane, singleListState, leftListState, rightListState) {
        computedStateOf {
            if (isDualPane) {
                leftListState.canScrollBackward || rightListState.canScrollBackward
            } else {
                singleListState.canScrollBackward
            }
        }
    }

    Scaffold(
        topBar = {
            AdaptivePageTopBar(
                title = title,
                subtitle = subtitle,
                scrollBehavior = topBarScrollBehavior,
                isContentScrolled = isScrolled,
                backdrop = backdrop,
                onRefresh = onRefresh
            )
        },
        contentWindowInsets = WindowInsets(0)
    ) { innerPadding ->
        val contentPadding = pageContentPadding(
            innerPadding = innerPadding,
            outerPadding = outerPadding,
            extraTop = 8.dp,
            extraBottom = 18.dp
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)
        ) {
            PullToRefresh(
                isRefreshing = isRefreshing,
                onRefresh = onRefresh,
                contentPadding = contentPadding,
                topAppBarScrollBehavior = topBarScrollBehavior
            ) {
                if (isDualPane) {
                    val layoutDirection = LocalLayoutDirection.current
                    Row(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .weight(0.46f)
                                .fillMaxHeight()
                        ) {
                            LazyColumn(
                                state = leftListState,
                                modifier = Modifier
                                    .pageScrollModifiers(topBarScrollBehavior)
                                    .imePadding(),
                                contentPadding = PaddingValues(
                                    start = contentPadding.calculateStartPadding(layoutDirection),
                                    top = contentPadding.calculateTopPadding(),
                                    bottom = contentPadding.calculateBottomPadding()
                                ),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                overscrollEffect = null,
                                content = dualLeftContent
                            )
                            VerticalScrollBar(
                                adapter = rememberScrollBarAdapter(leftListState),
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .fillMaxHeight(),
                                trackPadding = PaddingValues(
                                    top = contentPadding.calculateTopPadding(),
                                    bottom = contentPadding.calculateBottomPadding()
                                )
                            )
                        }
                        VerticalDivider(
                            thickness = 1.dp,
                            modifier = Modifier
                                .fillMaxHeight()
                                .padding(top = contentPadding.calculateTopPadding())
                        )
                        Box(
                            modifier = Modifier
                                .weight(0.54f)
                                .fillMaxHeight()
                        ) {
                            LazyColumn(
                                state = rightListState,
                                modifier = Modifier
                                    .pageScrollModifiers(topBarScrollBehavior)
                                    .imePadding(),
                                contentPadding = PaddingValues(
                                    top = contentPadding.calculateTopPadding(),
                                    end = contentPadding.calculateEndPadding(layoutDirection),
                                    bottom = contentPadding.calculateBottomPadding()
                                ),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                overscrollEffect = null,
                                content = dualRightContent
                            )
                            VerticalScrollBar(
                                adapter = rememberScrollBarAdapter(rightListState),
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .fillMaxHeight(),
                                trackPadding = PaddingValues(
                                    top = contentPadding.calculateTopPadding(),
                                    bottom = contentPadding.calculateBottomPadding()
                                )
                            )
                        }
                    }
                } else {
                    Box(modifier = Modifier.fillMaxSize()) {
                        LazyColumn(
                            state = singleListState,
                            modifier = Modifier
                                .pageScrollModifiers(topBarScrollBehavior)
                                .imePadding(),
                            contentPadding = contentPadding,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            overscrollEffect = null,
                            content = singleColumnContent
                        )
                        VerticalScrollBar(
                            adapter = rememberScrollBarAdapter(singleListState),
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight(),
                            trackPadding = PaddingValues(
                                top = contentPadding.calculateTopPadding(),
                                bottom = contentPadding.calculateBottomPadding()
                            )
                        )
                    }
                }
            }
        }
        dialogs()
    }
}
