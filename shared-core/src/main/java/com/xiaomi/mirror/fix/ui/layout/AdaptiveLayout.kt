@file:OptIn(ExperimentalScrollBarApi::class)

package com.xiaomi.mirror.fix.ui.layout

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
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
import com.xiaomi.mirror.fix.ui.components.liquid.IosLiquidGlassNavigationBar
import com.xiaomi.mirror.fix.ui.theme.LocalOverlayBackdrop
import com.xiaomi.mirror.fix.ui.theme.LocalPageContentBackdrop
import com.xiaomi.mirror.fix.ui.theme.LocalPlatformDensity
import com.xiaomi.mirror.fix.ui.theme.LocalUiAppearance
import com.xiaomi.mirror.fix.ui.theme.NavigationBarStyle
import com.xiaomi.mirror.fix.ui.theme.isInDarkTheme
import com.xiaomi.mirror.fix.ui.theme.rememberBlurBackdrop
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
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Immutable
data class WindowMetrics(
    val widthDp: Dp,
    val heightDp: Dp,
    val isWideScreen: Boolean,
    val expandRail: Boolean
)

@Composable
fun rememberWindowMetrics(): WindowMetrics {
    val windowInfo = LocalWindowInfo.current
    val density = LocalPlatformDensity.current ?: LocalDensity.current
    return remember(windowInfo, density) {
        computedStateOf {
            val size = windowInfo.containerSize
            if (size.width <= 0 || size.height <= 0) {
                WindowMetrics(0.dp, 0.dp, isWideScreen = false, expandRail = false)
            } else {
                with(density) {
                    val widthDp = size.width.toDp()
                    val heightDp = size.height.toDp()
                    val ratio = heightDp / widthDp
                    val wide = widthDp >= 840.dp || (widthDp >= 600.dp && ratio < 1.2f)
                    val expand = wide
                    WindowMetrics(
                        widthDp = widthDp,
                        heightDp = heightDp,
                        isWideScreen = wide,
                        expandRail = expand
                    )
                }
            }
        }
    }.value
}

@Composable
fun isInMultiWindowMode(): Boolean {
    LocalConfiguration.current
    return LocalContext.current.findActivity()?.isInMultiWindowMode == true
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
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

/**
 * 大屏下页面内容列的宽度上限。
 *
 * 列表、顶栏底部的搜索条、搜索覆盖层三者共用这一个值。任意一处不跟着居中，
 * 平板上就会看到「搜索框比卡片宽出一截」，因为同一个页面出现了两套宽度规则。
 */
val PageContentMaxWidth = 900.dp

/** 可用宽度超过 [PageContentMaxWidth] 时，左右各需要补的留白；手机上恒为 0。 */
fun pageContentGutter(availableWidth: Dp): Dp {
    // 无界约束（例如自定义布局里按内容量宽度）：算不出居中位置，交给调用方原样铺满。
    if (!availableWidth.value.isFinite()) return 0.dp
    return if (availableWidth > PageContentMaxWidth) (availableWidth - PageContentMaxWidth) / 2f else 0.dp
}

/**
 * 把内容对齐到与页面列表相同的内容列（大屏居中，手机原样）。
 *
 * 顶栏的 `bottomContent` 不在列表的测量范围里，拿不到 `LazyColumn` 的 `contentPadding`，
 * 所以这里按自身可用宽度再算一次同一个留白；两处算法必须都走 [pageContentGutter]。
 */
@Composable
fun PageContentColumn(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val gutter = remember(maxWidth) { pageContentGutter(maxWidth) }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = gutter),
            content = content
        )
    }
}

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
    val scrollEndHapticEnabled = LocalUiAppearance.current.scrollEndHapticEnabled
    val onOffsetChanged: (Float) -> Unit = remember(state) {
        { state.overscrollOffset = it }
    }
    return this
        .then(if (scrollEndHapticEnabled) Modifier.scrollEndHaptic() else Modifier)
        .overScrollVertical(onOffsetChanged = onOffsetChanged)
        .nestedScroll(scrollBehavior.nestedScrollConnection)
        .fillMaxHeight()
}

@Composable
fun AdaptivePageTopBar(
    title: String,
    scrollBehavior: ScrollBehavior,
    isContentScrolled: Boolean,
    backdrop: LayerBackdrop?,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    expandableOverride: Boolean? = null,
    bottomContent: @Composable () -> Unit = {}
) {
    val appearance = LocalUiAppearance.current
    val isWideScreen = LocalIsWideScreen.current
    val titleAlpha = LocalTopAppBarTitleAlpha.current
    val centerObstructionStart = LocalTopAppBarCenterObstructionStart.current()
    val blurActive = appearance.glassEffectsEnabled && backdrop != null && isRuntimeShaderSupported()
    val useGlassTopBar = appearance.glassEffectsEnabled && appearance.barStyle == NavigationBarStyle.OS4_GLASS
    val insetModifier = Modifier.appPageTopBarInsets()
    val expandable = expandableOverride ?: !isWideScreen

    if (useGlassTopBar) {
        GlassTopAppBar(
            title = title,
            isContentScrolled = isContentScrolled,
            contentModifier = insetModifier,
            navigationIcon = navigationIcon,
            actions = { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { actions() } },
            expandable = expandable,
            progressiveBlur = blurActive,
            backdrop = backdrop,
            scrollBehavior = scrollBehavior,
            defaultWindowInsetsPadding = false,
            titleAlpha = titleAlpha,
            centerObstructionStart = centerObstructionStart,
            // 搜索/筛选条跟随列表的内容列，宽屏下才会和卡片左右对齐。
            bottomContent = { PageContentColumn { bottomContent() } }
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
                modifier = Modifier
                    .background(barColor)
                    .then(insetModifier),
                navigationIcon = navigationIcon,
                actions = { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { actions() } },
                expandable = expandable,
                color = Color.Transparent,
                scrollBehavior = scrollBehavior,
                defaultWindowInsetsPadding = false,
                centerObstructionStart = centerObstructionStart,
                // 搜索/筛选条跟随列表的内容列，宽屏下才会和卡片左右对齐。
                bottomContent = { PageContentColumn { bottomContent() } }
            )
        }
    }
}

@Composable
fun AdaptiveTopBarIconButton(
    onClick: () -> Unit,
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = MiuixTheme.colorScheme.onSurface
) {
    val appearance = LocalUiAppearance.current
    val useGlassTopBar = appearance.glassEffectsEnabled && appearance.barStyle == NavigationBarStyle.OS4_GLASS
    if (useGlassTopBar) {
        GlassIconButton(onClick = onClick, modifier = modifier) {
            Icon(
                imageVector = imageVector,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(28.dp)
            )
        }
    } else {
        IconButton(onClick = onClick, modifier = modifier) {
            Icon(
                imageVector = imageVector,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
fun AdaptiveBackNavigationIcon(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appearance = LocalUiAppearance.current
    val useGlassTopBar = appearance.glassEffectsEnabled && appearance.barStyle == NavigationBarStyle.OS4_GLASS
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val iconModifier = Modifier
        .size(if (useGlassTopBar) 28.dp else 24.dp)
        .graphicsLayer { if (isRtl) scaleX = -1f }
    val image = if (useGlassTopBar) AppSymbols.ChevronBackward else AppSymbols.Back

    if (useGlassTopBar) {
        GlassIconButton(onClick = onClick, modifier = modifier) {
            Icon(
                imageVector = image,
                contentDescription = "返回",
                tint = MiuixTheme.colorScheme.onSurface,
                modifier = iconModifier
            )
        }
    } else {
        IconButton(onClick = onClick, modifier = modifier) {
            Icon(
                imageVector = image,
                contentDescription = "返回",
                tint = MiuixTheme.colorScheme.onSurface,
                modifier = iconModifier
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
        NavigationBarStyle.ORIGINAL -> {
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
        NavigationBarStyle.IOS_LIKE -> {
            IosLiquidGlassNavigationBar(
                items = items,
                selectedIndex = selectedIndex,
                onItemClick = onSelect,
                backdrop = if (appearance.glassEffectsEnabled) backdrop else null,
                isBlurActive = blurActive,
                isDark = isDark,
                showLabels = true
            )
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

private val CHINESE_REFRESH_TEXTS = listOf("下拉刷新", "释放刷新", "正在刷新…", "刷新完成")

@Composable
fun AdaptiveTabScaffold(
    title: String,
    outerPadding: PaddingValues,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    expandableOverride: Boolean? = null,
    bottomContent: @Composable () -> Unit = {},
    pageBackdrop: LayerBackdrop? = rememberBlurBackdrop(),
    dialogs: @Composable () -> Unit = {},
    scrollToTopKey: Any? = null,
    isRefreshing: Boolean = false,
    onPullToRefresh: (() -> Unit)? = null,
    content: LazyListScope.() -> Unit
) {
    val topBarScrollBehavior = MiuixScrollBehavior()
    val backdrop = pageBackdrop
    val listState = rememberLazyListState()

    // 搜索/筛选条件变化后回到顶部：LazyColumn 会按旧首项键把新结果锚定到中段，
    // 用户取消搜索后常停在一个看不出所以然的位置（同 KernelSU 的 ScrollToTopOnChange）。
    LaunchedEffect(scrollToTopKey) {
        if (scrollToTopKey != null) listState.scrollToItem(0)
    }

    val isScrolled by remember(listState) {
        computedStateOf { listState.canScrollBackward }
    }

    Scaffold(
        topBar = {
            AdaptivePageTopBar(
                title = title,
                scrollBehavior = topBarScrollBehavior,
                isContentScrolled = isScrolled,
                backdrop = backdrop,
                navigationIcon = navigationIcon,
                actions = actions,
                expandableOverride = expandableOverride,
                bottomContent = bottomContent
            )
        },
        popupHost = {},
        contentWindowInsets = WindowInsets(0)
    ) { innerPadding ->
        val contentPadding = pageContentPadding(
            innerPadding = innerPadding,
            outerPadding = outerPadding,
            extraTop = 8.dp,
            extraBottom = 18.dp
        )
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)
        ) {
            val layoutDirection = LocalLayoutDirection.current
            // 与顶栏底部内容共用同一个留白（见 PageContentColumn），保证一条内容列。
            val contentGutter = remember(contentPadding, maxWidth, layoutDirection) {
                val baseStart = contentPadding.calculateStartPadding(layoutDirection)
                val baseEnd = contentPadding.calculateEndPadding(layoutDirection)
                pageContentGutter((maxWidth - baseStart - baseEnd).coerceAtLeast(0.dp))
            }
            val listContentPadding = remember(contentPadding, contentGutter) {
                object : PaddingValues {
                    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp =
                        contentPadding.calculateLeftPadding(layoutDirection) + contentGutter

                    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp =
                        contentPadding.calculateRightPadding(layoutDirection) + contentGutter

                    override fun calculateTopPadding(): Dp = contentPadding.calculateTopPadding()

                    override fun calculateBottomPadding(): Dp = contentPadding.calculateBottomPadding()
                }
            }
            val listBody: @Composable () -> Unit = {
                Box(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .pageScrollModifiers(topBarScrollBehavior)
                            .imePadding(),
                        contentPadding = listContentPadding,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        overscrollEffect = null,
                        content = content
                    )
                    VerticalScrollBar(
                        adapter = rememberScrollBarAdapter(listState),
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            // 贴到内容列的右边缘：否则大屏上滚动条会孤零零飘在屏幕最右侧，离卡片一截空白。
                            .padding(end = contentGutter),
                        trackPadding = PaddingValues(
                            top = contentPadding.calculateTopPadding(),
                            bottom = contentPadding.calculateBottomPadding()
                        )
                    )
                }
            }
            if (onPullToRefresh != null) {
                PullToRefresh(
                    isRefreshing = isRefreshing,
                    onRefresh = onPullToRefresh,
                    contentPadding = listContentPadding,
                    topAppBarScrollBehavior = topBarScrollBehavior,
                    refreshTexts = CHINESE_REFRESH_TEXTS,
                    modifier = Modifier.fillMaxSize(),
                    content = listBody
                )
            } else {
                listBody()
            }
        }
        dialogs()
    }
}

@Composable
fun AdaptiveSubpageScaffold(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    dialogs: @Composable () -> Unit = {},
    bottomContent: @Composable () -> Unit = {},
    overlayContent: @Composable BoxScope.() -> Unit = {},
    scrollToTopKey: Any? = null,
    isRefreshing: Boolean = false,
    onPullToRefresh: (() -> Unit)? = null,
    content: LazyListScope.() -> Unit
) {
    val subpageInsets = rememberAppPageInsets(
        startAlreadyReserved = false,
        overlayStart = { 0.dp }
    )
    // 提到子页层创建：页内弹层（overlayContent）与列表是兄弟节点，
    // 因此弹窗可以安全地采样这个图层（见 LocalPageContentBackdrop）。
    val pageBackdrop = rememberBlurBackdrop()
    CompositionLocalProvider(
        LocalAppPageInsets provides subpageInsets,
        LocalTopAppBarCenterObstructionStart provides { Dp.Unspecified },
        LocalPageContentBackdrop provides pageBackdrop
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MiuixTheme.colorScheme.surface)
        ) {
            AdaptiveTabScaffold(
                title = title,
                outerPadding = subpageInsets.safeInsets.asPaddingValues(),
                navigationIcon = {
                    AdaptiveBackNavigationIcon(onClick = onBack)
                },
                actions = actions,
                dialogs = dialogs,
                bottomContent = bottomContent,
                pageBackdrop = pageBackdrop,
                scrollToTopKey = scrollToTopKey,
                isRefreshing = isRefreshing,
                onPullToRefresh = onPullToRefresh
            ) {
                content()
                item(key = "subpage_bottom_spacer") {
                    Spacer(
                        modifier = Modifier
                            .height(12.dp)
                            .navigationBarsPadding()
                    )
                }
            }
            overlayContent()
        }
    }
}
