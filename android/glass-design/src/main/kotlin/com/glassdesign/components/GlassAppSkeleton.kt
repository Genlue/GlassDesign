package com.glassdesign.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.glassdesign.glass.GlassEffectContainer
import com.glassdesign.glass.GlassSurfacePrimitive
import com.glassdesign.glass.LocalInsideGlassSurface
import com.glassdesign.glass.SurfaceKind
import com.glassdesign.glass.glassCapsuleShape
import com.glassdesign.icons.GlassIcon
import com.glassdesign.theme.GlassLocale
import com.glassdesign.theme.GlassTheme
import com.glassdesign.theme.rememberSystemReduceMotion
import com.glassdesign.tokens.GlassGeneratedTokens
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first

// ============================================================================
// 0. SwiftUI 27 Toolbar Priority & Scroll Minimization Helpers (pure logic + Compose)
// ============================================================================

enum class GlassToolbarPriority {
    Low,
    Automatic,
    High,
}

@Immutable
data class GlassToolbarAction(
    val id: String,
    val label: String,
    val onClick: () -> Unit,
    val icon: String? = null,
    val priority: GlassToolbarPriority = GlassToolbarPriority.Automatic,
    val pinned: Boolean = false,
)

internal const val GLASS_TOOLBAR_MORE_WIDTH_DP = 64f
private const val GLASS_TOOLBAR_SPACING_DP = 6f

internal fun estimateGlassToolbarActionWidthDp(action: GlassToolbarAction): Float {
    var textWidth = 0f
    for (ch in action.label) {
        val code = ch.code
        val isWideCjk = code >= 0x2E80 || code in 0x3000..0x9FFF || code in 0xFF01..0xFF60
        textWidth += if (isWideCjk) 14f else 7.5f
    }
    return (textWidth + (if (action.icon != null) 28f else 12f)).coerceAtLeast(44f)
}

/**
 * Pure partition used by [GlassToolbarActions]: pinned/high priority actions are NEVER placed into
 * overflow; only Automatic/Low actions overflow into the trailing More menu, and More width is only
 * reserved when overflow is non-empty.
 */
internal fun partitionGlassToolbarActions(
    actions: List<GlassToolbarAction>,
    availableWidthDp: Float,
): Pair<List<GlassToolbarAction>, List<GlassToolbarAction>> {
    if (actions.isEmpty()) return emptyList<GlassToolbarAction>() to emptyList()
    val pinned = actions.filter { it.pinned }
    val high = actions.filter { !it.pinned && it.priority == GlassToolbarPriority.High }
    val normal = actions.filter { !it.pinned && it.priority == GlassToolbarPriority.Automatic }
    val low = actions.filter { !it.pinned && it.priority == GlassToolbarPriority.Low }
    val mustShow = pinned + high
    val candidates = normal + low
    val orderedAll = mustShow + candidates
    fun slotWidth(a: GlassToolbarAction) = estimateGlassToolbarActionWidthDp(a) + GLASS_TOOLBAR_SPACING_DP

    val fullWidth = orderedAll.sumOf { slotWidth(it).toDouble() }.toFloat()
    if (availableWidthDp.isInfinite() || fullWidth <= availableWidthDp) {
        return orderedAll to emptyList()
    }

    val mustWidth = mustShow.sumOf { slotWidth(it).toDouble() }.toFloat()
    val prefix = FloatArray(candidates.size + 1)
    for (i in candidates.indices) prefix[i + 1] = prefix[i] + slotWidth(candidates[i])

    var bestK = 0
    for (k in candidates.size - 1 downTo 0) {
        val candidateFit = mustWidth + prefix[k] + GLASS_TOOLBAR_MORE_WIDTH_DP + GLASS_TOOLBAR_SPACING_DP
        if (candidateFit <= availableWidthDp) {
            bestK = k
            break
        }
    }
    val inlineIds = (mustShow + candidates.take(bestK)).mapTo(HashSet()) { it.id }
    val orderedVisible = actions.filter { it.id in inlineIds }
    return orderedVisible to candidates.drop(bestK)
}

@Composable
fun GlassToolbarActions(
    actions: List<GlassToolbarAction>,
    modifier: Modifier = Modifier,
    availableWidth: Dp? = null,
    overflowLabel: String? = null,
) {
    val isEn = GlassTheme.locale == GlassLocale.En
    val moreLabel = overflowLabel ?: if (isEn) "More" else "更多"
    BoxWithConstraints(modifier = modifier) {
        val maxW = availableWidth?.value ?: maxWidth.value
        val (visible, overflow) = partitionGlassToolbarActions(actions, maxW)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            visible.forEach { action ->
                GlassButton(
                    label = action.label,
                    icon = action.icon,
                    onClick = action.onClick,
                    variant = if (action.pinned || action.priority == GlassToolbarPriority.High) ButtonVariant.Tonal else ButtonVariant.Default,
                )
            }
            if (overflow.isNotEmpty()) {
                GlassMenuButton(
                    label = moreLabel,
                    icon = "more",
                    items = overflow.map { MenuItemData(id = it.id, label = it.label, icon = it.icon) },
                    onSelect = { selectedId -> overflow.firstOrNull { it.id == selectedId }?.onClick?.invoke() },
                )
            }
        }
    }
}

@Stable
class GlassBarMinimizationState internal constructor(initialMinimized: Boolean = false) {
    var minimized: Boolean by mutableStateOf(initialMinimized)
        internal set
}

internal fun computeGlassBarMinimized(
    currentMinimized: Boolean,
    scrollOffsetPx: Float,
    previousScrollOffsetPx: Float,
    thresholdPx: Float,
    isAtBottom: Boolean = false,
    deltaThresholdPx: Float = 3f,
): Boolean {
    if (scrollOffsetPx <= thresholdPx || isAtBottom) return false
    val delta = scrollOffsetPx - previousScrollOffsetPx
    return when {
        delta > deltaThresholdPx -> true
        delta < -deltaThresholdPx -> false
        else -> currentMinimized
    }
}

@Composable
fun rememberGlassBarMinimization(
    scrollState: ScrollState,
    threshold: Dp = 48.dp,
): GlassBarMinimizationState {
    val density = LocalDensity.current
    val thresholdPx = with(density) { threshold.toPx() }
    val state = remember { GlassBarMinimizationState() }
    LaunchedEffect(scrollState, thresholdPx) {
        var lastOffset = scrollState.value.toFloat()
        snapshotFlow { scrollState.value }.collect { value ->
            state.minimized = computeGlassBarMinimized(
                currentMinimized = state.minimized,
                scrollOffsetPx = value.toFloat(),
                previousScrollOffsetPx = lastOffset,
                thresholdPx = thresholdPx,
                isAtBottom = !scrollState.canScrollForward,
            )
            lastOffset = value.toFloat()
        }
    }
    return state
}

@Composable
fun rememberGlassBarMinimization(
    lazyListState: LazyListState,
    threshold: Dp = 48.dp,
): GlassBarMinimizationState {
    val density = LocalDensity.current
    val thresholdPx = with(density) { threshold.toPx() }
    val state = remember { GlassBarMinimizationState() }
    LaunchedEffect(lazyListState, thresholdPx) {
        var prevIndex = lazyListState.firstVisibleItemIndex
        var prevOffset = lazyListState.firstVisibleItemScrollOffset
        snapshotFlow {
            Triple(
                lazyListState.firstVisibleItemIndex,
                lazyListState.firstVisibleItemScrollOffset,
                !lazyListState.canScrollForward,
            )
        }.collect { (index, offset, atBottom) ->
            val approxPx = index * 1000f + offset.toFloat()
            val prevApproxPx = prevIndex * 1000f + prevOffset.toFloat()
            state.minimized = computeGlassBarMinimized(
                currentMinimized = state.minimized,
                scrollOffsetPx = approxPx,
                previousScrollOffsetPx = prevApproxPx,
                thresholdPx = thresholdPx,
                isAtBottom = atBottom,
            )
            prevIndex = index
            prevOffset = offset
        }
    }
    return state
}

// ============================================================================
// 1. GlassNavigationSplitView (Adaptive SwiftUI 27 NavigationSplitView)
// ============================================================================

@Composable
fun GlassNavigationSplitView(
    modifier: Modifier = Modifier,
    sidebarOpen: Boolean? = null,
    sidebarWidth: Dp = 240.dp,
    contentWidth: Dp = 300.dp,
    sidebar: (@Composable () -> Unit)? = null,
    content: (@Composable () -> Unit)? = null,
    detail: @Composable () -> Unit,
    onSidebarOpenChange: ((Boolean) -> Unit)? = null,
) {
    val colors = GlassTheme.colors
    val isEn = GlassTheme.locale == GlassLocale.En
    var internalOpen by remember { mutableStateOf(sidebarOpen ?: false) }
    var internalWideOpen by remember { mutableStateOf(sidebarOpen ?: true) }

    LaunchedEffect(sidebarOpen) {
        if (sidebarOpen != null) internalOpen = sidebarOpen
    }

    fun setOpen(v: Boolean) {
        internalOpen = v
        onSidebarOpenChange?.invoke(v)
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide3Col = maxWidth >= 1080.dp
        val isMedium2Col = maxWidth >= 720.dp && maxWidth < 1080.dp

        LaunchedEffect(isWide3Col) {
            if (isWide3Col) internalWideOpen = true
        }

        val drawerContent: @Composable () -> Unit = {
            Column(
                modifier = Modifier
                    .width(sidebarWidth.coerceIn(200.dp, 320.dp))
                    .fillMaxHeight()
                    .background(colors.surfaceElevated)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (isEn) "Navigation" else "导航与内容",
                        color = colors.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    GlassIconButton(
                        icon = "x",
                        label = if (isEn) "Close" else "关闭",
                        variant = IconButtonVariant.Plain,
                        onClick = { setOpen(false) },
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    if (sidebar != null) {
                        if (content != null) {
                            Text(
                                text = if (isEn) "Sidebar" else "侧边栏",
                                color = colors.textTertiary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(vertical = 6.dp),
                            )
                        }
                        CompositionLocalProvider(LocalInsideGlassSurface provides false) {
                            sidebar()
                        }
                    }
                    if (content != null) {
                        if (sidebar != null) {
                            Spacer(Modifier.height(8.dp))
                            Box(modifier = Modifier.fillMaxWidth().height(0.5.dp).background(colors.lineSoft))
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = if (isEn) "Sections" else "内容分组",
                                color = colors.textTertiary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(vertical = 6.dp),
                            )
                        }
                        CompositionLocalProvider(LocalInsideGlassSurface provides false) {
                            content()
                        }
                    }
                }
            }
        }

        when {
            isWide3Col -> {
                val open = sidebarOpen ?: internalWideOpen
                Row(modifier = Modifier.fillMaxSize()) {
                    if (sidebar != null && open) {
                        Box(modifier = Modifier.width(sidebarWidth.coerceIn(160.dp, 420.dp)).fillMaxHeight()) {
                            CompositionLocalProvider(LocalInsideGlassSurface provides false) { sidebar() }
                        }
                        Box(modifier = Modifier.width(0.5.dp).fillMaxHeight().background(colors.lineSoft.copy(alpha = 0.6f)))
                    }
                    if (content != null) {
                        Box(modifier = Modifier.width(contentWidth.coerceIn(200.dp, 520.dp)).fillMaxHeight()) {
                            content()
                        }
                        Box(modifier = Modifier.width(0.5.dp).fillMaxHeight().background(colors.lineSoft.copy(alpha = 0.6f)))
                    }
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) { detail() }
                }
            }
            isMedium2Col -> {
                Row(modifier = Modifier.fillMaxSize()) {
                    if (content != null) {
                        Box(modifier = Modifier.width(contentWidth.coerceIn(200.dp, 460.dp)).fillMaxHeight()) {
                            content()
                        }
                        Box(modifier = Modifier.width(0.5.dp).fillMaxHeight().background(colors.lineSoft.copy(alpha = 0.6f)))
                    }
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) { detail() }
                }
                if (sidebar != null && !internalOpen) {
                    GlassSurfacePrimitive(
                        kind = SurfaceKind.Capsule,
                        shape = CircleShape,
                        interactive = true,
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(12.dp)
                            .size(48.dp)
                            .minimumInteractiveComponentSize()
                            .semantics { contentDescription = if (isEn) "Open sidebar" else "打开侧边栏" }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                                onClick = { setOpen(true) },
                            ),
                    ) {
                        GlassIcon(key = "panel-left", tint = colors.textPrimary, size = 18.dp)
                    }
                }
                if (sidebar != null && internalOpen) {
                    BackHandler(onBack = { setOpen(false) })
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.20f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { setOpen(false) },
                            ),
                    ) {
                        Box(modifier = Modifier.width(sidebarWidth.coerceIn(200.dp, 320.dp)).fillMaxHeight()) {
                            drawerContent()
                        }
                    }
                }
            }
            else -> {
                // Compact phone width: detail fills screen; drawer exposes BOTH sidebar and content slots.
                BackHandler(enabled = internalOpen) { setOpen(false) }
                Box(modifier = Modifier.fillMaxSize()) {
                    detail()
                    if ((sidebar != null || content != null) && !internalOpen) {
                        GlassSurfacePrimitive(
                            kind = SurfaceKind.Capsule,
                            shape = CircleShape,
                            interactive = true,
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(12.dp)
                                .size(48.dp)
                                .minimumInteractiveComponentSize()
                                .semantics { contentDescription = if (isEn) "Open navigation" else "打开导航" }
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button,
                                    onClick = { setOpen(true) },
                                ),
                        ) {
                            GlassIcon(key = "panel-left", tint = colors.textPrimary, size = 18.dp)
                        }
                    }
                    if ((sidebar != null || content != null) && internalOpen) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.28f))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { setOpen(false) },
                                ),
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(sidebarWidth.coerceIn(200.dp, 320.dp))
                                    .fillMaxHeight()
                                    .align(Alignment.CenterStart),
                            ) {
                                drawerContent()
                            }
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// 2. GlassNavigationStack (Declarative path-based navigation stack)
// ============================================================================

@Immutable
data class GlassNavEntry(
    val id: String,
    val title: String,
)

@OptIn(ExperimentalAnimationApi::class)
@Composable
fun GlassNavigationStack(
    path: List<GlassNavEntry>,
    onPop: () -> Unit,
    modifier: Modifier = Modifier,
    rootTitle: String = "",
    backLabel: String? = null,
    content: @Composable BoxScope.(current: GlassNavEntry?) -> Unit,
) {
    val colors = GlassTheme.colors
    val isEn = GlassTheme.locale == GlassLocale.En
    val resolvedBackLabel = backLabel ?: if (isEn) "Back" else "返回"
    val current = path.lastOrNull()
    val headerTitle = current?.title ?: rootTitle
    val reduceMotion = rememberSystemReduceMotion()

    BackHandler(enabled = path.isNotEmpty()) {
        onPop()
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (path.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .minimumInteractiveComponentSize()
                        .semantics { contentDescription = resolvedBackLabel }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClickLabel = resolvedBackLabel,
                            onClick = onPop,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    GlassSurfacePrimitive(
                        kind = SurfaceKind.Capsule,
                        shape = CircleShape,
                        interactive = true,
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            modifier = Modifier.heightIn(min = 40.dp).padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            GlassIcon(key = "chevron-left", tint = colors.textPrimary, size = 14.dp)
                            Text(
                                text = resolvedBackLabel,
                                color = colors.textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
            if (headerTitle.isNotEmpty()) {
                Text(
                    text = headerTitle,
                    color = colors.textPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        AnimatedContent(
            targetState = current,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            transitionSpec = {
                if (reduceMotion) {
                    fadeIn() togetherWith fadeOut()
                } else {
                    (slideInHorizontally { it / 5 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 5 } + fadeOut())
                }
            },
            label = "glassNavStackContent",
        ) { entry ->
            Box(modifier = Modifier.fillMaxSize()) {
                content(entry)
            }
        }
    }
}

// ============================================================================
// 3. GlassInspector (Trailing `.inspector(isPresented:)` panel)
// ============================================================================

@Composable
fun GlassInspector(
    isPresented: Boolean,
    modifier: Modifier = Modifier,
    title: String = "",
    width: Dp = 280.dp,
    onClose: (() -> Unit)? = null,
    closeContentDescription: String = "Close Inspector",
    inspectorContent: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val colors = GlassTheme.colors
    Row(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
            content()
        }
        AnimatedVisibility(
            visible = isPresented,
            enter = slideInHorizontally { it } + fadeIn(),
            exit = slideOutHorizontally { it } + fadeOut(),
        ) {
            Row(modifier = Modifier.fillMaxHeight()) {
                Box(modifier = Modifier.width(0.5.dp).fillMaxHeight().background(colors.lineSoft.copy(alpha = 0.7f)))
                Column(
                    modifier = Modifier
                        .width(width.coerceIn(220.dp, 480.dp))
                        .fillMaxHeight()
                        .background(colors.surfaceElevated)
                        .padding(16.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = title,
                            color = colors.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (onClose != null) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .minimumInteractiveComponentSize()
                                    .semantics {
                                        role = Role.Button
                                        contentDescription = closeContentDescription
                                    }
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = onClose,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier.size(32.dp).clip(CircleShape).background(colors.surfaceControl),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    GlassIcon(key = "x", tint = colors.textSecondary, size = 14.dp)
                                }
                            }
                        }
                    }
                    inspectorContent()
                }
            }
        }
    }
}

// ============================================================================
// 4. GlassTabBar (Floating Liquid Glass capsule + optional detached circle action)
// ============================================================================

@Immutable
data class GlassTabBarItem(
    val id: String,
    val label: String,
    val iconName: String? = null,
)

@Composable
fun GlassTabBar(
    items: List<GlassTabBarItem>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    minimized: Boolean = false,
    prominentIconName: String? = null,
    prominentContentDescription: String = "Action",
    onProminentClick: (() -> Unit)? = null,
    minimizationState: GlassBarMinimizationState? = null,
) {
    val colors = GlassTheme.colors
    val effectiveMinimized = minimized || (minimizationState?.minimized == true)
    val barScale by animateFloatAsState(
        targetValue = if (effectiveMinimized) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "glassTabBarScale",
    )

    GlassEffectContainer(modifier = modifier, spacing = 8.dp) {
        GlassSurfacePrimitive(
            kind = SurfaceKind.Capsule,
            shape = glassCapsuleShape(),
            modifier = Modifier.graphicsLayerCompat(barScale),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier.padding(4.dp).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEach { item ->
                    val isSelected = item.id == selectedId
                    val itemInteraction = remember { MutableInteractionSource() }
                    val pressed by itemInteraction.collectIsPressedAsState()
                    Row(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .minimumInteractiveComponentSize()
                            .semantics {
                                contentDescription = item.label
                                role = Role.Tab
                            }
                            .clip(glassCapsuleShape())
                            .background(
                                when {
                                    isSelected -> colors.surfaceSelection
                                    pressed -> colors.surfaceControlHover
                                    else -> Color.Transparent
                                },
                            )
                            .selectable(
                                selected = isSelected,
                                interactionSource = itemInteraction,
                                indication = null,
                                role = Role.Tab,
                                onClick = { onSelect(item.id) },
                            )
                            .padding(horizontal = if (effectiveMinimized) 12.dp else 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (item.iconName != null) {
                            GlassIcon(
                                key = item.iconName,
                                tint = if (isSelected) colors.accent else colors.textSecondary,
                                size = 16.dp,
                            )
                        }
                        if (!effectiveMinimized) {
                            Text(
                                text = item.label,
                                color = if (isSelected) colors.accent else colors.textSecondary,
                                fontSize = 13.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        if (prominentIconName != null && onProminentClick != null) {
            Box(
                modifier = Modifier
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .minimumInteractiveComponentSize()
                    .semantics {
                        role = Role.Button
                        contentDescription = prominentContentDescription
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onProminentClick,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                GlassSurfacePrimitive(
                    kind = SurfaceKind.Capsule,
                    shape = CircleShape,
                    interactive = true,
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(44.dp),
                ) {
                    GlassIcon(key = prominentIconName, tint = colors.textPrimary, size = 18.dp)
                }
            }
        }
    }
}

private fun Modifier.graphicsLayerCompat(scale: Float): Modifier =
    if (kotlin.math.abs(scale - 1f) < 0.001f) this else this.then(
        Modifier.graphicsLayer { scaleX = scale; scaleY = scale },
    )

// ============================================================================
// 5. GlassCommandPalette (Spotlight command palette modal)
// ============================================================================

@Immutable
data class GlassCommandAction(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val shortcut: String? = null,
    val iconName: String? = null,
)

@Composable
fun GlassCommandPalette(
    open: Boolean,
    actions: List<GlassCommandAction>,
    onExecute: (String) -> Unit,
    onDismiss: () -> Unit,
    placeholder: String? = null,
    emptyMessage: String? = null,
) {
    val isEn = GlassTheme.locale == GlassLocale.En
    val resolvedPlaceholder = placeholder ?: if (isEn) "Search commands or jump to…" else "搜索命令或跳转至…"
    val resolvedEmpty = emptyMessage ?: if (isEn) "No matching commands" else "没有匹配的命令"
    var query by remember { mutableStateOf("") }
    var activeId by remember { mutableStateOf<String?>(null) }
    val focusRequester = remember { FocusRequester() }
    var didFocus by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val reduceMotion = rememberSystemReduceMotion()

    LaunchedEffect(open) {
        if (!open) {
            query = ""
            activeId = null
            didFocus = false
        }
    }

    if (!open) return

    val colors = GlassTheme.colors
    val filtered = remember(query, actions) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) actions
        else actions.filter {
            it.title.lowercase().contains(q) ||
                (it.subtitle?.lowercase()?.contains(q) == true) ||
                it.id.lowercase().contains(q)
        }
    }

    LaunchedEffect(filtered) {
        if (filtered.isEmpty()) {
            activeId = null
        } else if (filtered.none { it.id == activeId }) {
            activeId = filtered.first().id
        }
    }

    LaunchedEffect(activeId, filtered.size) {
        val idx = filtered.indexOfFirst { it.id == activeId }
        if (idx >= 0) {
            if (reduceMotion) {
                listState.scrollToItem(idx)
            } else {
                listState.animateScrollToItem(idx)
            }
        }
    }

    fun executeAction(id: String) {
        onExecute(id)
        onDismiss()
    }

    fun moveSelection(delta: Int) {
        if (filtered.isEmpty()) return
        val idx = filtered.indexOfFirst { it.id == activeId }.let { if (it < 0) 0 else it }
        val next = (idx + delta).coerceIn(0, filtered.lastIndex)
        activeId = filtered[next].id
    }

    fun handleKeyEvent(event: androidx.compose.ui.input.key.KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        return when (event.key) {
            Key.DirectionDown -> { moveSelection(1); true }
            Key.DirectionUp -> { moveSelection(-1); true }
            Key.Enter, Key.NumPadEnter -> {
                val id = activeId ?: filtered.firstOrNull()?.id
                if (id != null) executeAction(id)
                true
            }
            Key.Escape -> { onDismiss(); true }
            else -> false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
        ),
    ) {
        LaunchedEffect(Unit) {
            if (!didFocus) {
                runCatching { focusRequester.requestFocus() }.onSuccess { didFocus = true }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onPreviewKeyEvent(::handleKeyEvent)
                .background(Color.Black.copy(alpha = 0.28f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.TopCenter,
        ) {
            GlassSurfacePrimitive(
                kind = SurfaceKind.Sheet,
                shape = RoundedCornerShape(GlassGeneratedTokens.Radii.lg),
                modifier = Modifier
                    .padding(top = 84.dp, start = 16.dp, end = 16.dp)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                    ) {
                        if (query.isEmpty()) {
                            Text(text = resolvedPlaceholder, color = colors.textTertiary, fontSize = 15.sp)
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(color = colors.textPrimary, fontSize = 15.sp),
                            cursorBrush = SolidColor(colors.accent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester)
                                .onGloballyPositioned {
                                    if (!didFocus) {
                                        runCatching { focusRequester.requestFocus() }.onSuccess { didFocus = true }
                                    }
                                },
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(0.5.dp)
                            .background(colors.lineSoft),
                    )
                    if (filtered.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(text = resolvedEmpty, color = colors.textTertiary, fontSize = 13.sp)
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                                .padding(6.dp),
                        ) {
                            itemsIndexed(filtered, key = { _, item -> item.id }) { _, item ->
                                val isActive = item.id == activeId
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(GlassGeneratedTokens.Radii.sm))
                                        .background(if (isActive) colors.surfaceSelection else Color.Transparent)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = { executeAction(item.id) },
                                        )
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        if (item.iconName != null) {
                                            GlassIcon(
                                                key = item.iconName,
                                                tint = if (isActive) colors.accent else colors.textSecondary,
                                                size = 15.dp,
                                            )
                                        }
                                        Column {
                                            Text(
                                                text = item.title,
                                                color = colors.textPrimary,
                                                fontSize = 14.sp,
                                                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (!item.subtitle.isNullOrEmpty()) {
                                                Text(
                                                    text = item.subtitle,
                                                    color = colors.textTertiary,
                                                    fontSize = 12.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                    if (!item.shortcut.isNullOrEmpty()) {
                                        Spacer(Modifier.width(8.dp))
                                        Text(text = item.shortcut, color = colors.textTertiary, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// 6. GlassFormValidator (Snapshot-backed Compose form validation helper)
// ============================================================================

class GlassFormValidator {
    private val errors = mutableStateMapOf<String, String>()

    fun validateRequired(field: String, value: String, message: String) {
        if (value.isBlank()) errors[field] = message else errors.remove(field)
    }

    fun validateRule(field: String, condition: Boolean, message: String) {
        if (!condition) errors[field] = message else errors.remove(field)
    }

    fun errorFor(field: String): String? = errors[field]

    val isValid: Boolean get() = errors.isEmpty()

    fun clear() = errors.clear()
}
