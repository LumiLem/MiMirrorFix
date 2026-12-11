@file:OptIn(ExperimentalScrollBarApi::class)

package com.xiaomi.mirror.fix.ui.update

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaomi.mirror.fix.bridge.BridgeProtocol
import com.xiaomi.mirror.fix.shared.R
import com.xiaomi.mirror.fix.ui.components.effect.BgEffectBackground
import com.xiaomi.mirror.fix.ui.layout.AdaptiveBackNavigationIcon
import com.xiaomi.mirror.fix.ui.layout.AdaptiveDropdownPreference
import com.xiaomi.mirror.fix.ui.layout.LocalAppPageInsets
import com.xiaomi.mirror.fix.ui.layout.LocalTopAppBarCenterObstructionStart
import com.xiaomi.mirror.fix.ui.layout.appPageTopBarInsets
import com.xiaomi.mirror.fix.ui.layout.pageContentGutter
import com.xiaomi.mirror.fix.ui.layout.pageContentPadding
import com.xiaomi.mirror.fix.ui.layout.pageScrollModifiers
import com.xiaomi.mirror.fix.ui.layout.rememberAppPageInsets
import com.xiaomi.mirror.fix.ui.theme.LocalAppDarkMode
import com.xiaomi.mirror.fix.ui.theme.LocalUiAppearance
import com.xiaomi.mirror.fix.ui.theme.NavigationBarStyle
import com.xiaomi.mirror.fix.ui.theme.rememberBlurBackdrop
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.basic.VerticalScrollBar
import top.yukonga.miuix.kmp.basic.rememberScrollBarAdapter
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurBlendMode
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassCardDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.interfaces.ExperimentalScrollBarApi
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun AboutScreen(
    modulePackageName: String,
    moduleVersionLabel: String,
    frameworkSummary: String,
    updateChannel: UpdateChannel,
    autoCheckUpdate: Boolean,
    isCheckingUpdate: Boolean,
    updateStatusSummary: String,
    onChangeUpdateChannel: (UpdateChannel) -> Unit,
    onToggleAutoCheckUpdate: (Boolean) -> Unit,
    onCheckUpdate: () -> Unit,
    onOpenReleasesPage: () -> Unit,
    onBack: () -> Unit
) {
    val archLabel = if (modulePackageName == BridgeProtocol.PKG_LIBXPOSED) {
        "现代 Xposed (API 102)"
    } else {
        "传统 Xposed (API 82)"
    }

    val subpageInsets = rememberAppPageInsets(
        startAlreadyReserved = false,
        overlayStart = { 0.dp }
    )
    val scrollBehavior = MiuixScrollBehavior()
    val lazyListState = rememberLazyListState()
    val appearance = LocalUiAppearance.current
    val isDark = LocalAppDarkMode.current
    val shaderSupported = remember { isRuntimeShaderSupported() }
    val topBackdrop = rememberBlurBackdrop()
    val logoBackdrop = if (shaderSupported) rememberLayerBackdrop() else null

    val scrollProgressState = remember(lazyListState) {
        computedStateOf {
            when {
                lazyListState.firstVisibleItemIndex > 0 -> 1f
                else -> {
                    val spacer = lazyListState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "logoSpacer" }
                    if (spacer != null && spacer.size > 0) {
                        (lazyListState.firstVisibleItemScrollOffset.toFloat() / spacer.size).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                }
            }
        }
    }
    val heroCollapsed by remember { computedStateOf { scrollProgressState.value >= 1f } }
    val showTitle by remember { computedStateOf { scrollProgressState.value >= 0.45f } }
    val titleAlpha by animateFloatAsState(
        targetValue = if (showTitle) 1f else 0f,
        animationSpec = tween(durationMillis = 200),
        label = "aboutTopBarTitleAlpha"
    )

    CompositionLocalProvider(
        LocalAppPageInsets provides subpageInsets,
        LocalTopAppBarCenterObstructionStart provides { Dp.Unspecified }
    ) {
        Scaffold(
            topBar = {
                AboutTopBar(
                    title = "关于",
                    scrollBehavior = scrollBehavior,
                    isContentScrolled = lazyListState.canScrollBackward,
                    heroCollapsed = heroCollapsed,
                    titleAlpha = titleAlpha,
                    topBackdrop = topBackdrop,
                    onBack = onBack
                )
            },
            popupHost = {},
            contentWindowInsets = WindowInsets(0)
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (topBackdrop != null) Modifier.layerBackdrop(topBackdrop) else Modifier)
            ) {
                AboutBody(
                    innerPadding = innerPadding,
                    scrollBehavior = scrollBehavior,
                    lazyListState = lazyListState,
                    logoBackdrop = logoBackdrop,
                    shaderSupported = shaderSupported,
                    useGlassCards = shaderSupported && appearance.glassEffectsEnabled,
                    isDark = isDark,
                    scrollProgress = { scrollProgressState.value },
                    modulePackageName = modulePackageName,
                    moduleVersionLabel = moduleVersionLabel,
                    archLabel = archLabel,
                    frameworkSummary = frameworkSummary,
                    updateChannel = updateChannel,
                    autoCheckUpdate = autoCheckUpdate,
                    isCheckingUpdate = isCheckingUpdate,
                    updateStatusSummary = updateStatusSummary,
                    onChangeUpdateChannel = onChangeUpdateChannel,
                    onToggleAutoCheckUpdate = onToggleAutoCheckUpdate,
                    onCheckUpdate = onCheckUpdate,
                    onOpenReleasesPage = onOpenReleasesPage
                )
            }
        }
    }
}

@Composable
private fun AboutTopBar(
    title: String,
    scrollBehavior: top.yukonga.miuix.kmp.basic.ScrollBehavior,
    isContentScrolled: Boolean,
    heroCollapsed: Boolean,
    titleAlpha: Float,
    topBackdrop: LayerBackdrop?,
    onBack: () -> Unit
) {
    val appearance = LocalUiAppearance.current
    val useGlassTopBar = appearance.glassEffectsEnabled && appearance.barStyle == NavigationBarStyle.OS4_GLASS
    val barBlurActive = appearance.glassEffectsEnabled && topBackdrop != null && heroCollapsed
    val insetModifier = Modifier.appPageTopBarInsets()

    if (useGlassTopBar) {
        GlassTopAppBar(
            title = title,
            isContentScrolled = isContentScrolled,
            contentModifier = insetModifier,
            navigationIcon = { AdaptiveBackNavigationIcon(onClick = onBack) },
            expandable = false,
            progressiveBlur = barBlurActive,
            backdrop = if (barBlurActive) topBackdrop else null,
            backgroundAlpha = { if (heroCollapsed) 1f else 0f },
            titleAlpha = { titleAlpha },
            scrollBehavior = scrollBehavior,
            defaultWindowInsetsPadding = false
        )
    } else {
        val surfaceColor = MiuixTheme.colorScheme.surface
        val barColor = if (!heroCollapsed || barBlurActive) Color.Transparent else surfaceColor
        Box {
            if (barBlurActive && topBackdrop != null) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .textureBlur(
                            backdrop = topBackdrop,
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
                navigationIcon = { AdaptiveBackNavigationIcon(onClick = onBack) },
                expandable = false,
                color = Color.Transparent,
                titleColor = MiuixTheme.colorScheme.onSurface.copy(alpha = titleAlpha),
                scrollBehavior = scrollBehavior,
                defaultWindowInsetsPadding = false
            )
        }
    }
}

@Composable
private fun AboutBody(
    innerPadding: PaddingValues,
    scrollBehavior: top.yukonga.miuix.kmp.basic.ScrollBehavior,
    lazyListState: androidx.compose.foundation.lazy.LazyListState,
    logoBackdrop: LayerBackdrop?,
    shaderSupported: Boolean,
    useGlassCards: Boolean,
    isDark: Boolean,
    scrollProgress: () -> Float,
    modulePackageName: String,
    moduleVersionLabel: String,
    archLabel: String,
    frameworkSummary: String,
    updateChannel: UpdateChannel,
    autoCheckUpdate: Boolean,
    isCheckingUpdate: Boolean,
    updateStatusSummary: String,
    onChangeUpdateChannel: (UpdateChannel) -> Unit,
    onToggleAutoCheckUpdate: (Boolean) -> Unit,
    onCheckUpdate: () -> Unit,
    onOpenReleasesPage: () -> Unit
) {
    val density = LocalDensity.current
    val scrollPadding = pageContentPadding(innerPadding = innerPadding)
    val logoBlend = remember(isDark) { aboutLogoBlendColors(isDark) }
    val heroTopOffset = 64.dp
    val heroBottomGap = 48.dp
    var heroContentHeightDp by remember { mutableStateOf(200.dp) }

    val logoEffectModifier = if (logoBackdrop != null) {
        Modifier.textureBlur(
            backdrop = logoBackdrop,
            shape = RoundedCornerShape(0.dp),
            blurRadius = 150f,
            colors = BlurColors(blendColors = logoBlend),
            contentBlendMode = BlendMode.DstIn,
            enabled = true
        )
    } else {
        Modifier.purpleCrystalMask(isDark)
    }
    val titleEffectModifier = if (logoBackdrop != null) {
        Modifier.textureBlur(
            backdrop = logoBackdrop,
            shape = RoundedCornerShape(16.dp),
            blurRadius = 150f,
            colors = BlurColors(blendColors = logoBlend),
            contentBlendMode = BlendMode.DstIn,
            enabled = true
        )
    } else {
        Modifier.purpleCrystalMask(isDark)
    }

    BgEffectBackground(
        dynamicBackground = shaderSupported,
        modifier = Modifier.fillMaxSize(),
        bgModifier = if (logoBackdrop != null) Modifier.layerBackdrop(logoBackdrop) else Modifier,
        isFullSize = true,
        effectBackground = true,
        alpha = { 1f - scrollProgress() }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    top = scrollPadding.calculateTopPadding() + heroTopOffset,
                    start = scrollPadding.calculateStartPadding(LocalLayoutDirection.current),
                    end = scrollPadding.calculateEndPadding(LocalLayoutDirection.current)
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { size ->
                        heroContentHeightDp = with(density) { size.height.toDp() }
                    },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(100.dp)
                        .clipToBounds()
                        .graphicsLayer {
                            val p = ((scrollProgress() - 0.35f) / 0.15f).coerceIn(0f, 1f)
                            alpha = 1f - p
                            val scale = 1f - p * 0.05f
                            scaleX = scale
                            scaleY = scale
                        }
                ) {
                    Image(
                        modifier = Modifier
                            .requiredSize(176.dp)
                            .then(logoEffectModifier),
                        painter = painterResource(R.drawable.ic_launcher_foreground),
                        colorFilter = ColorFilter.tint(MiuixTheme.colorScheme.onBackground),
                        contentDescription = "MiMirrorFix"
                    )
                }
                Text(
                    modifier = Modifier
                        .padding(top = 12.dp, bottom = 5.dp)
                        .graphicsLayer {
                            val p = ((scrollProgress() - 0.20f) / 0.15f).coerceIn(0f, 1f)
                            alpha = 1f - p
                            val scale = 1f - p * 0.05f
                            scaleX = scale
                            scaleY = scale
                        }
                        .then(titleEffectModifier),
                    text = "MiMirrorFix",
                    color = MiuixTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.Bold,
                    fontSize = 35.sp,
                    textAlign = TextAlign.Center
                )
                Text(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .graphicsLayer {
                            val p = ((scrollProgress() - 0.05f) / 0.15f).coerceIn(0f, 1f)
                            alpha = 1f - p
                            val scale = 1f - p * 0.05f
                            scaleX = scale
                            scaleY = scale
                        },
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    text = "小米跨设备通知增强 · $moduleVersionLabel\n$archLabel · 作者: 柠小芒",
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    textAlign = TextAlign.Center
                )
            }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val listContentPadding = remember(scrollPadding, maxWidth) {
                object : PaddingValues {
                    private fun extraHorizontal(layoutDirection: LayoutDirection): Dp {
                        val baseStart = scrollPadding.calculateStartPadding(layoutDirection)
                        val baseEnd = scrollPadding.calculateEndPadding(layoutDirection)
                        val availableWidth = (maxWidth - baseStart - baseEnd).coerceAtLeast(0.dp)
                        return pageContentGutter(availableWidth)
                    }

                    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp =
                        scrollPadding.calculateLeftPadding(layoutDirection) + extraHorizontal(layoutDirection)

                    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp =
                        scrollPadding.calculateRightPadding(layoutDirection) + extraHorizontal(layoutDirection)

                    override fun calculateTopPadding(): Dp = scrollPadding.calculateTopPadding()

                    override fun calculateBottomPadding(): Dp = 0.dp
                }
            }
            val spacerHeight = heroTopOffset + heroContentHeightDp + heroBottomGap
            val cardColor = if (useGlassCards) GlassCardDefaults.color() else MiuixTheme.colorScheme.surfaceContainer

            LazyColumn(
                state = lazyListState,
                modifier = Modifier.pageScrollModifiers(scrollBehavior),
                contentPadding = listContentPadding,
                overscrollEffect = null
            ) {
                item(key = "logoSpacer") {
                    Spacer(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(spacerHeight)
                    )
                }
                item(key = "about") {
                    Box {
                        Spacer(Modifier.fillParentMaxHeight())
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 16.dp)
                                .navigationBarsPadding()
                        ) {
                            SmallTitle(text = "版本更新")
                            GlassCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp),
                                colors = GlassCardDefaults.colors(color = cardColor)
                            ) {
                                ArrowPreference(
                                    title = "检查更新",
                                    summary = if (isCheckingUpdate) "正在检查更新..." else updateStatusSummary,
                                    enabled = !isCheckingUpdate,
                                    onClick = onCheckUpdate
                                )
                                AdaptiveDropdownPreference(
                                    title = "更新通道",
                                    summary = updateChannel.summary,
                                    items = remember { UpdateChannel.entries.map { it.label } },
                                    selectedIndex = UpdateChannel.entries.indexOf(updateChannel).coerceAtLeast(0),
                                    onSelectedIndexChange = { idx ->
                                        UpdateChannel.entries.getOrNull(idx)?.let(onChangeUpdateChannel)
                                    }
                                )
                                SwitchPreference(
                                    title = "打开时自动检查更新",
                                    summary = "仅打开应用时检查一次，不会在后台联网",
                                    checked = autoCheckUpdate,
                                    onCheckedChange = onToggleAutoCheckUpdate
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            SmallTitle(text = "模块信息")
                            GlassCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp),
                                colors = GlassCardDefaults.colors(color = cardColor)
                            ) {
                                if (frameworkSummary.isNotBlank()) {
                                    BasicComponent(
                                        title = "运行框架",
                                        summary = frameworkSummary
                                    )
                                }
                                BasicComponent(
                                    title = "应用包名",
                                    summary = modulePackageName
                                )
                                ArrowPreference(
                                    title = "项目发布页",
                                    summary = "前往 GitHub 查看源码与历史版本",
                                    onClick = onOpenReleasesPage
                                )
                            }
                        }
                    }
                }
            }

            VerticalScrollBar(
                adapter = rememberScrollBarAdapter(lazyListState),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight(),
                trackPadding = scrollPadding
            )
        }
    }
}

private fun aboutLogoBlendColors(isDark: Boolean): List<BlendColorEntry> =
    if (isDark) {
        listOf(
            BlendColorEntry(Color(0xE6A1A1A1.toInt()), BlurBlendMode.ColorDodge),
            BlendColorEntry(Color(0x4DE6E6E6), BlurBlendMode.LinearLight),
            BlendColorEntry(Color(0xFF1AF500.toInt()), BlurBlendMode.Lab)
        )
    } else {
        listOf(
            BlendColorEntry(Color(0xCC4A4A4A.toInt()), BlurBlendMode.ColorBurn),
            BlendColorEntry(Color(0xFF4F4F4F.toInt()), BlurBlendMode.LinearLight),
            BlendColorEntry(Color(0xFF1AF200.toInt()), BlurBlendMode.Lab)
        )
    }

private fun Modifier.purpleCrystalMask(isDark: Boolean): Modifier =
    graphicsLayer {
        compositingStrategy = CompositingStrategy.Offscreen
    }.drawWithCache {
        val brush = Brush.linearGradient(
            colors = if (isDark) {
                listOf(Color(0xFFE3DCFF), Color(0xFFB5C4FF), Color(0xFFD6B8FF))
            } else {
                listOf(Color(0xFF6B5CE7), Color(0xFF5D78FF), Color(0xFF915CF0))
            }
        )
        onDrawWithContent {
            drawContent()
            drawRect(brush = brush, blendMode = BlendMode.SrcIn)
        }
    }
