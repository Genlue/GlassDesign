package com.glassdesign.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.DpOffset
import com.glassdesign.glass.CrystalBackdrop
import com.glassdesign.glass.LocalCrystalBackdrop
import com.glassdesign.glass.SurfaceKind
import com.glassdesign.glass.glassCapsuleShape
import com.glassdesign.glass.interactiveHighlight
import com.glassdesign.glass.liquidGlassSurface
import com.glassdesign.glass.rememberLiquidPressState
import com.glassdesign.glass.restrainedLiquidGlass
import com.glassdesign.icons.GlassIcon
import com.glassdesign.theme.GlassTheme
import com.glassdesign.theme.ResolvedGlassTier
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import com.glassdesign.tokens.GlassGeneratedTokens
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.PI
import kotlin.math.sin

/**
 * State controller for [GlassCollapsibleCapsule] and [GlassCollapsibleSearchBar].
 *
 * Automatically collapses the capsule into a compact floating circle when the user scrolls down
 * through content, and smoothly expands it back into a full pill bar when scrolling up, reaching
 * the top, or tapping the collapsed circle.
 */
@Stable
class GlassCollapsibleCapsuleState(
    initialExpanded: Boolean = true,
    private val collapseThresholdPx: Float = 72f,
    private val expandThresholdPx: Float = 44f,
) {
    var expanded: Boolean by mutableStateOf(initialExpanded)
        private set

    internal var lockExpanded: Boolean by mutableStateOf(false)
    private var accumulatedDeltaPx: Float = 0f

    fun expand() {
        accumulatedDeltaPx = 0f
        expanded = true
    }

    fun collapse() {
        if (lockExpanded) return
        accumulatedDeltaPx = 0f
        expanded = false
    }

    fun toggle() {
        if (expanded) collapse() else expand()
    }

    /**
     * Feeds a signed vertical scroll delta (`> 0` when scrolling down into lower content,
     * `< 0` when scrolling back up toward the top).
     */
    fun onScrollDelta(deltaDownPx: Float, atTop: Boolean = false) {
        if (atTop) {
            accumulatedDeltaPx = 0f
            if (!expanded) expanded = true
            return
        }
        if (lockExpanded) {
            if (!expanded) expanded = true
            return
        }
        if (deltaDownPx > 0f) {
            // Scrolling down: accumulate positive delta toward collapse
            if (accumulatedDeltaPx < 0f) accumulatedDeltaPx = 0f
            accumulatedDeltaPx += deltaDownPx
            if (expanded && accumulatedDeltaPx >= collapseThresholdPx) {
                expanded = false
                accumulatedDeltaPx = 0f
            }
        } else if (deltaDownPx < 0f) {
            // Scrolling up: accumulate negative delta toward expand
            if (accumulatedDeltaPx > 0f) accumulatedDeltaPx = 0f
            accumulatedDeltaPx += deltaDownPx
            if (!expanded && -accumulatedDeltaPx >= expandThresholdPx) {
                expanded = true
                accumulatedDeltaPx = 0f
            }
        }
    }

    /**
     * Attach to any scrollable container via `Modifier.nestedScroll(state.nestedScrollConnection)`
     * (works with `LazyColumn`, `LazyVerticalGrid`, `NestedScrollView`, etc.).
     */
    val nestedScrollConnection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            // In Compose NestedScroll, available.y < 0 means user is dragging finger up (scrolling down).
            if (available.y != 0f) {
                onScrollDelta(deltaDownPx = -available.y)
            }
            return Offset.Zero
        }
    }
}

@Composable
fun rememberGlassCollapsibleCapsuleState(
    initialExpanded: Boolean = true,
    collapseThreshold: Dp = 28.dp,
    expandThreshold: Dp = 18.dp,
): GlassCollapsibleCapsuleState {
    val density = LocalDensity.current
    val collapsePx = with(density) { collapseThreshold.toPx() }
    val expandPx = with(density) { expandThreshold.toPx() }
    return remember(collapsePx, expandPx) {
        GlassCollapsibleCapsuleState(
            initialExpanded = initialExpanded,
            collapseThresholdPx = collapsePx,
            expandThresholdPx = expandPx,
        )
    }
}

/**
 * Connects a [GlassCollapsibleCapsuleState] to a Compose [ScrollState] (used with `verticalScroll`).
 */
@Composable
fun BindCollapsibleCapsuleToScroll(
    state: GlassCollapsibleCapsuleState,
    scrollState: ScrollState,
) {
    LaunchedEffect(state, scrollState) {
        var lastOffset = scrollState.value
        snapshotFlow { scrollState.value }
            .distinctUntilChanged()
            .collect { current ->
                val delta = (current - lastOffset).toFloat()
                lastOffset = current
                state.onScrollDelta(deltaDownPx = delta, atTop = current <= 8)
            }
    }
}

/**
 * Connects a [GlassCollapsibleCapsuleState] to a [LazyListState].
 */
@Composable
fun BindCollapsibleCapsuleToLazyList(
    state: GlassCollapsibleCapsuleState,
    listState: LazyListState,
) {
    LaunchedEffect(state, listState) {
        var lastIndex = listState.firstVisibleItemIndex
        var lastScrollOffset = listState.firstVisibleItemScrollOffset
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .distinctUntilChanged()
            .collect { (index, offset) ->
                val atTop = index == 0 && offset <= 8
                val delta = when {
                    index == lastIndex -> (offset - lastScrollOffset).toFloat()
                    index > lastIndex -> 96f
                    else -> -96f
                }
                lastIndex = index
                lastScrollOffset = offset
                state.onScrollDelta(deltaDownPx = delta, atTop = atTop)
            }
    }
}

/**
 * Generic scroll-driven morphing Liquid Glass collapsible capsule (not limited to search):
 * - Expanded: floating capsule pill hosting a leading icon, arbitrary main content (e.g. search
 *   input, quick actions, mini player controls, filter bar), and optional trailing controls.
 * - Collapsed: smoothly contracts with spring physics into a strictly **pure circle** (never a
 *   superellipse) showing only the primary icon; tapping immediately expands it back into a pill.
 */
@Composable
fun GlassCollapsibleCapsule(
    state: GlassCollapsibleCapsuleState,
    modifier: Modifier = Modifier,
    collapsedSize: Dp = 48.dp,
    expandedHeight: Dp = 48.dp,
    expandedMaxWidth: Dp = 380.dp,
    collapsedAlignment: Alignment = Alignment.CenterEnd,
    backdrop: CrystalBackdrop? = LocalCrystalBackdrop.current,
    onCollapsedClick: (() -> Unit)? = null,
    icon: @Composable () -> Unit,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    expandedContent: @Composable RowScope.() -> Unit,
) {
    val colors = GlassTheme.colors
    val isDark = colors.isDark
    val stageBackdrop = GlassTheme.backdrop
    val resolvedTier = GlassTheme.resolvedTier
    val intensity = GlassTheme.optics.glassIntensity.coerceIn(0.2f, 1.4f)
    val haptics = LocalHapticFeedback.current
    val pressState = rememberLiquidPressState()
    val shape = glassCapsuleShape()
    val useLiveGlass = stageBackdrop != null && resolvedTier != ResolvedGlassTier.SolidFallback

    val tint = if (useLiveGlass) {
        colors.glassRgb.copy(alpha = if (isDark) 0.44f else 0.52f)
    } else {
        colors.surfaceControlSolid.copy(alpha = 0.92f)
    }

    // 液滴弹性伸缩弹簧：轻微过冲 + 表面张力拉伸回弹
    val morphSpring = remember {
        spring<Dp>(dampingRatio = 0.66f, stiffness = 340f)
    }
    val alphaSpring = remember {
        spring<Float>(dampingRatio = 0.78f, stiffness = 400f)
    }

    val morphProgress by animateFloatAsState(
        targetValue = if (state.expanded) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.66f, stiffness = 340f),
        label = "collapsibleCapsuleMorphProgress",
    )
    val contentAlpha by animateFloatAsState(
        targetValue = if (state.expanded) 1f else 0f,
        animationSpec = alphaSpring,
        label = "collapsibleCapsuleContentAlpha",
    )
    // 展开/收缩中段产生微妙的液滴表面张力拉伸（横向微拉、纵向微收），起止精确回归 1.0
    val liquidPulse = sin(morphProgress.coerceIn(0f, 1f) * PI).toFloat()

    val glassMod = if (useLiveGlass) {
        Modifier.restrainedLiquidGlass(
            backdrop = stageBackdrop,
            shape = { shape },
            tint = tint,
            blurRadius = 6.dp,
            refractionHeight = 12.dp,
            refractionAmount = 18.dp,
            intensity = intensity,
            fullRefraction = resolvedTier == ResolvedGlassTier.FullRefraction,
            isDark = isDark,
            shadow = Shadow(
                radius = 14.dp,
                offset = DpOffset(0.dp, 3.dp),
                color = Color.Black.copy(alpha = if (isDark) 0.28f else 0.12f),
                alpha = 0.6f,
            ),
        )
    } else {
        Modifier.liquidGlassSurface(
            shape = shape,
            tint = tint,
            highlightAlpha = if (isDark) 0.78f else 0.65f,
        )
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = collapsedAlignment,
    ) {
        val targetExpandedWidth = maxWidth.coerceAtMost(expandedMaxWidth).coerceAtLeast(collapsedSize)
        val animatedWidth by animateDpAsState(
            targetValue = if (state.expanded) targetExpandedWidth else collapsedSize,
            animationSpec = morphSpring,
            label = "collapsibleCapsuleWidth",
        )
        val animatedHeight by animateDpAsState(
            targetValue = if (state.expanded) expandedHeight else collapsedSize,
            animationSpec = morphSpring,
            label = "collapsibleCapsuleHeight",
        )

        val collapsedClickMod = if (!state.expanded) {
            Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    state.expand()
                    onCollapsedClick?.invoke()
                },
            )
        } else {
            Modifier
        }

        Box(
            modifier = Modifier
                .width(animatedWidth)
                .height(animatedHeight)
                .graphicsLayer {
                    scaleX = 1f + liquidPulse * 0.032f
                    scaleY = 1f - liquidPulse * 0.024f
                }
                .then(
                    if (!useLiveGlass) {
                        Modifier.shadow(
                            elevation = 8.dp,
                            shape = shape,
                            clip = false,
                            ambientColor = Color.Black.copy(alpha = if (isDark) 0.22f else 0.14f),
                            spotColor = Color.Black.copy(alpha = if (isDark) 0.28f else 0.18f),
                        )
                    } else {
                        Modifier
                    },
                )
                .then(glassMod)
                .interactiveHighlight(
                    state = pressState,
                    shape = shape,
                    enableJelly = true,
                )
                .clip(shape)
                .then(collapsedClickMod),
            contentAlignment = Alignment.CenterStart,
        ) {
            CompositionLocalProvider(LocalToolbarCapsuleMode provides true) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .padding(horizontal = if (state.expanded) 14.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (state.expanded) {
                    Arrangement.spacedBy(10.dp)
                } else {
                    Arrangement.Center
                },
            ) {
                Box(
                    modifier = Modifier.size(if (state.expanded) 22.dp else collapsedSize),
                    contentAlignment = Alignment.Center,
                ) {
                    icon()
                }

                if (contentAlpha > 0.04f) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .graphicsLayer {
                                alpha = contentAlpha
                                translationX = (1f - contentAlpha) * 10f
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        expandedContent()
                        if (trailing != null) {
                            trailing()
                        }
                    }
                }
            }
            }
        }
    }
}

/**
 * Ready-to-use scroll-adaptive Liquid Glass search capsule:
 * expands into a full floating search pill when scrolling up or at the top, and morphs into a
 * compact floating circular search orb when scrolling down through content.
 */
@Composable
fun GlassCollapsibleSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    state: GlassCollapsibleCapsuleState = rememberGlassCollapsibleCapsuleState(),
    placeholder: String = GlassTheme.strings.raw.searchPlaceholder,
    collapsedSize: Dp = 48.dp,
    expandedHeight: Dp = 48.dp,
    expandedMaxWidth: Dp = 380.dp,
    collapsedAlignment: Alignment = Alignment.CenterEnd,
    backdrop: CrystalBackdrop? = LocalCrystalBackdrop.current,
    onSearch: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = GlassTheme.colors
    val focusRequester = remember { FocusRequester() }
    var isFocused by remember { mutableStateOf(false) }

    // Keep expanded while user is actively typing or has an active search query
    LaunchedEffect(isFocused, query) {
        state.lockExpanded = isFocused || query.isNotEmpty()
    }

    GlassCollapsibleCapsule(
        state = state,
        modifier = modifier,
        collapsedSize = collapsedSize,
        expandedHeight = expandedHeight,
        expandedMaxWidth = expandedMaxWidth,
        collapsedAlignment = collapsedAlignment,
        backdrop = backdrop,
        icon = {
            GlassIcon(
                key = GlassGeneratedTokens.IconKey.SEARCH,
                contentDescription = placeholder,
                size = 18.dp,
                tint = if (state.expanded) colors.textGlass2 else colors.textGlass1,
            )
        },
        trailing = {
            AnimatedVisibility(
                visible = query.isNotEmpty(),
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = { onQueryChange("") },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    GlassIcon(
                        key = GlassGeneratedTokens.IconKey.X_CIRCLE,
                        contentDescription = GlassTheme.strings.raw.clear,
                        size = 16.dp,
                        tint = colors.textGlass3,
                    )
                }
            }
            if (trailing != null) {
                trailing()
            }
        },
        expandedContent = {
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = colors.textGlass3,
                        fontSize = GlassGeneratedTokens.Typography.fs13,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = colors.textGlass1,
                        fontSize = GlassGeneratedTokens.Typography.fs13,
                    ),
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .onFocusChanged { isFocused = it.isFocused },
                )
            }
        },
    )
}
