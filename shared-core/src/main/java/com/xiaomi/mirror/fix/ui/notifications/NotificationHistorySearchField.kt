package com.xiaomi.mirror.fix.ui.notifications

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.xiaomi.mirror.fix.ui.layout.LocalAppPageInsets
import com.xiaomi.mirror.fix.ui.layout.pageContentGutter
import com.xiaomi.mirror.fix.ui.theme.LocalUiAppearance
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.SearchBarDefaults
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs

/** 覆盖层搜索框相对状态栏的留白，与 miuix example / YumeBox 的 SearchPager 一致。 */
private val SearchBarTopGap = 12.dp

/** 收起态胶囊与覆盖层胶囊共用的左右留白；两处必须一致，否则上移动画会横向跳动。 */
private val SearchBarHorizontalPadding = 12.dp

/**
 * 顶栏里常驻的「假搜索框」。
 *
 * 它本身不可输入，只做两件事（与 YumeBox `SearchPagerState.CollapsedBar` 等价）：
 * 1. 用 [onGloballyPositioned] 上报自己在窗口中的 Y，覆盖层据此把真输入框从同一位置向上移动；
 * 2. 接住点击，请求展开覆盖层。
 *
 * 之所以不能让这个输入框自己展开：它挂在 miuix `TopAppBar` 的 `bottomContent` 上，
 * 顶栏只会让它在原地展宽/出现「取消」，无法把它平移到窗口顶部。真正可输入的实例必须在覆盖层里。
 *
 * @param expanded 覆盖层是否展开，展开时本框淡出，避免和上移中的覆盖层搜索框重叠
 * @param onExpand 点击后请求展开覆盖层
 * @param onTopPositioned 上报本框在窗口坐标系中的顶部位置
 */
@Composable
internal fun HistorySearchCollapsedBar(
    label: String,
    expanded: Boolean,
    onExpand: () -> Unit,
    onTopPositioned: (Dp) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val interaction = remember { MutableInteractionSource() }
    // 名字不能叫 alpha：graphicsLayer 的 lambda 里 alpha 会先解析到 GraphicsLayerScope.alpha，
    // 写成 `alpha = alpha` 会静默变成自赋值，收起态就不会淡出。
    val barAlpha by animateFloatAsState(
        targetValue = if (expanded) 0f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "historySearchCollapsedAlpha"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { this.alpha = barAlpha }
            .onGloballyPositioned { coordinates ->
                if (!coordinates.isAttached) return@onGloballyPositioned
                onTopPositioned(with(density) { coordinates.positionInWindow().y.toDp() })
            }
            .clickable(
                enabled = !expanded,
                interactionSource = interaction,
                indication = null,
                onClick = onExpand
            )
    ) {
        InputField(
            query = "",
            onQueryChange = {},
            onSearch = {},
            expanded = false,
            onExpandedChange = {},
            enabled = false,
            label = label,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * 覆盖式搜索页，对齐 miuix example / KernelSU / YumeBox 的 SearchPager 范式。
 *
 * 三件事同时发生，缺一件就没有「搜索框上移进入空白页」的观感：
 * 1. 顶距从收起态搜索框的实际 Y 动画到状态栏下方 → 搜索框上移；
 * 2. 一层 `surface` 从 0 淡入到 1，盖住原页面与顶栏 → 空白页；
 * 3. 结果层只在有关键词且有命中时显示 → 有结果才出现内容。
 *
 * 必须放在页面的全窗口兄弟节点里（`AdaptiveSubpageScaffold` 的 `overlayContent`），
 * 不能放进 `Scaffold` 的 content —— 否则顶栏在覆盖层之上，空白页盖不住标题与按钮。
 *
 * @param expanded 是否展开
 * @param onExpandedChange 展开状态变化；由调用方持有，取消按钮与返回键都走这里
 * @param query 搜索词，与列表过滤共用同一份状态
 * @param onQueryChange 搜索词变化；每次变化结果列表回到顶部
 * @param collapsedBarTop 收起态搜索框在窗口中的 Y，作为上移动画的起点
 * @param resultCount 当前命中条数；为 0 时显示空结果提示
 * @param results 结果列表内容，由调用方复用页面同一套分日分组渲染
 */
@Composable
internal fun HistorySearchOverlay(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    collapsedBarTop: Dp,
    resultCount: Int,
    hasActiveFilter: Boolean = false,
    onClearFilter: () -> Unit = {},
    results: LazyListScope.() -> Unit
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val predictiveBack = LocalUiAppearance.current.predictiveBackEnabled
    val systemBarTop = WindowInsets.systemBars.asPaddingValues().calculateTopPadding()

    // 用 Animatable 而不是 animateDpAsState：收起时顶栏会随列表滚动改变高度，
    // 此时必须 snapTo，否则覆盖层会跟着做无意义的位移动画。
    val topPadding = remember { Animatable(collapsedBarTop.coerceAtLeast(0.dp), Dp.VectorConverter) }
    LaunchedEffect(expanded, collapsedBarTop) {
        if (expanded) {
            topPadding.animateTo(
                targetValue = systemBarTop + SearchBarTopGap,
                animationSpec = tween(durationMillis = 300, easing = LinearOutSlowInEasing)
            )
        } else {
            topPadding.snapTo(collapsedBarTop.coerceAtLeast(0.dp))
        }
    }

    val surfaceAlpha by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "historySearchSurfaceAlpha"
    )
    // 颜色必须在组合期取好：MiuixTheme.colorScheme 是 @Composable getter，不能在 drawBehind 里读。
    val surfaceColor = MiuixTheme.colorScheme.surface

    val dismiss = {
        keyboard?.hide()
        onQueryChange("")
        onExpandedChange(false)
    }

    // 与应用其它页面一致：预测性返回开启时走 navigationevent，关闭时退回传统 BackHandler。
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = expanded && predictiveBack,
        onBackCompleted = dismiss
    )
    BackHandler(enabled = expanded && !predictiveBack) { dismiss() }

    // 淡出期间仍要保留搜索框与结果，否则收起动画会直接跳变。
    val showContent = expanded || surfaceAlpha > 0.01f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(5f)
            .drawBehind { drawRect(surfaceColor.copy(alpha = surfaceAlpha)) }
            // 空白区域也要吃掉点击，否则会穿透到下面的记录卡片上（点开详情）。
            .then(
                if (expanded) {
                    Modifier.pointerInput(Unit) { detectTapGestures { } }
                } else {
                    Modifier
                }
            )
            // 展开时侧滑应先收起搜索层，而不是直接退出整个收发历史页。
            .consumeHorizontalDrags(expanded)
            .windowInsetsPadding(
                WindowInsets.navigationBars.union(WindowInsets.ime).only(WindowInsetsSides.Bottom)
            )
    ) {
        if (!showContent) return@Box

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                // 横屏挖孔/圆角屏：输入框与结果避开左右安全区，背景色仍铺满整屏。
                .windowInsetsPadding(
                    LocalAppPageInsets.current.safeInsets.only(WindowInsetsSides.Horizontal)
                )
        ) {
            val gutter = remember(maxWidth) { pageContentGutter(maxWidth) }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    // 与页面列表、顶栏搜索条共用同一条内容列（见 PageContentColumn）。
                    .padding(horizontal = gutter)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = topPadding.value)
                        .padding(horizontal = SearchBarHorizontalPadding)
                        .padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    InputField(
                        query = query,
                        onQueryChange = onQueryChange,
                        onSearch = { keyboard?.hide() },
                        // expanded = true 让 miuix 自行请求焦点并弹出键盘；收起时才置 false，
                        // 由库清掉焦点与残留关键词。
                        expanded = expanded,
                        onExpandedChange = { if (!it) dismiss() },
                        modifier = Modifier.weight(1f)
                    )
                    // 取消按钮从 0 宽度展开，让输入框是「逐渐变窄」而不是一上来就缩掉 52dp；
                    // 展开起点因此和收起态胶囊等宽，上移动画的第一帧不会横向跳动。
                    AnimatedVisibility(
                        visible = expanded,
                        enter = expandHorizontally() + fadeIn(),
                        exit = shrinkHorizontally() + fadeOut()
                    ) {
                        Box(
                            modifier = Modifier
                                .sizeIn(minWidth = 48.dp, minHeight = SearchBarDefaults.InputFieldMinHeight)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = dismiss
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "取消",
                                color = MiuixTheme.colorScheme.primary,
                                fontSize = 16.sp
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    when {
                        // 关键词为空：空白页，不显示任何内容（与 KernelSU 的 DEFAULT 结果一致）。
                        query.isBlank() -> Unit

                        resultCount == 0 -> SearchEmptyResult(
                            query = query,
                            hasActiveFilter = hasActiveFilter,
                            onClearFilter = onClearFilter
                        )

                        else -> {
                            val listState = rememberLazyListState()
                            // 每次改关键词都从第一条命中开始看；否则列表会停在上一轮结果的偏移处。
                            LaunchedEffect(query) { listState.scrollToItem(0) }
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = SearchBarHorizontalPadding,
                                    end = SearchBarHorizontalPadding,
                                    top = 6.dp,
                                    bottom = 18.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                overscrollEffect = null
                            ) {
                                item(key = "history_search_count") {
                                    SmallTitle(text = "找到 $resultCount 条记录")
                                }
                                results()
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 展开时吞掉横向拖动，让侧滑先收起搜索层，而不是退出整个页面。
 *
 * 覆盖层只是页面内的兄弟节点，路由层的侧滑返回手势挂在它的祖先上；
 * 祖先在 Main pass 里晚于子节点收到事件，因此在这里消费横向位移就能取消祖先已经开始的拖动。
 * 只吞「横向位移超过阈值且大于纵向」的手势：纵向留给结果列表滚动，
 * 输入框内的取值/选词会先被子节点消费，这里一旦看到 isConsumed 就立刻放手。
 */
private fun Modifier.consumeHorizontalDrags(enabled: Boolean): Modifier =
    if (!enabled) {
        this
    } else {
        pointerInput(Unit) {
            val touchSlop = viewConfiguration.touchSlop
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                var horizontal = 0f
                var vertical = 0f
                var consuming = false
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (change.isConsumed) break
                    if (!consuming) {
                        horizontal += change.positionChange().x
                        vertical += change.positionChange().y
                        consuming = abs(horizontal) > touchSlop && abs(horizontal) > abs(vertical)
                    }
                    if (consuming) change.consume()
                    if (!change.pressed) break
                }
            }
        }
    }

/** 有关键词但一条都没命中时的提示；若外面叠加了筛选条件，允许直接在此处一键清除筛选。 */
@Composable
private fun SearchEmptyResult(
    query: String,
    hasActiveFilter: Boolean,
    onClearFilter: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SearchBarHorizontalPadding, vertical = 6.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "没有匹配「$query」的记录",
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (hasActiveFilter) {
                    "当前同时启用了条件筛选，可清除筛选或更换关键词。"
                } else {
                    "换个关键词试试，或取消后调整筛选条件。"
                },
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            if (hasActiveFilter) {
                TextButton(
                    text = "清除筛选条件",
                    onClick = onClearFilter,
                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}
