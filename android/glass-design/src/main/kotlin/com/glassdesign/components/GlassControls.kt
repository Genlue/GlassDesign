package com.glassdesign.components

import android.graphics.Paint as AndroidPaint
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.glassdesign.ffi.GlassCoreBridge
import com.glassdesign.glass.CombinedCrystalBackdrop
import com.glassdesign.glass.CrystalLensEffectCache
import com.glassdesign.glass.CrystalShaderPool
import com.glassdesign.glass.LocalCrystalBackdrop
import com.glassdesign.glass.SurfaceKind
import com.glassdesign.glass.computeVerticalHighlightDirection
import com.glassdesign.glass.drawCrystalLensPill
import com.glassdesign.glass.glassCapsuleShape
import com.glassdesign.glass.glassShape
import com.glassdesign.glass.interactiveHighlight
import com.glassdesign.glass.liquidGlass
import com.glassdesign.glass.liquidGlassSurface
import com.glassdesign.glass.recordCrystalBackdropOnly
import com.glassdesign.glass.rememberCrystalLayerBackdrop
import com.glassdesign.glass.rememberDeviceTilt
import com.glassdesign.glass.rememberLiquidPressState
import com.glassdesign.icons.GlassIcon
import com.glassdesign.theme.GlassTheme
import com.glassdesign.theme.ResolvedGlassTier
import com.glassdesign.tokens.GlassGeneratedTokens
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

enum class ButtonVariant {
    Default,
    Primary,
    Tonal,
    Danger,
    Plain,
}

@Composable
fun GlassButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: String? = null,
    variant: ButtonVariant = ButtonVariant.Default,
    disabled: Boolean = false,
) {
    val colors = GlassTheme.colors
    val pressState = rememberLiquidPressState()

    val bg = when (variant) {
        ButtonVariant.Primary -> colors.accent
        ButtonVariant.Tonal -> colors.accentSoft
        ButtonVariant.Danger -> colors.danger
        ButtonVariant.Plain -> Color.Transparent
        ButtonVariant.Default -> colors.surfaceControl
    }
    val fg = when (variant) {
        ButtonVariant.Primary, ButtonVariant.Danger -> colors.textOnAccent
        ButtonVariant.Tonal -> colors.accent
        ButtonVariant.Plain, ButtonVariant.Default -> colors.textPrimary
    }
    val shape = glassCapsuleShape()

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = GlassGeneratedTokens.Metrics.minTouchTarget)
            .alpha(if (disabled) 0.45f else 1f)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = !disabled,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .defaultMinSize(minHeight = 38.dp)
                .interactiveHighlight(
                    state = pressState,
                    shape = shape,
                    highlightColor = if (variant == ButtonVariant.Primary || variant == ButtonVariant.Danger) Color.White else Color.Unspecified,
                    enabled = !disabled,
                )
                .clip(shape)
                .then(
                    if (variant == ButtonVariant.Plain) {
                        Modifier
                    } else {
                        Modifier.liquidGlassSurface(
                            shape = shape,
                            tint = bg,
                            highlightAlpha = if (variant == ButtonVariant.Primary || variant == ButtonVariant.Danger) 1.20f else 0.95f,
                        )
                    },
                )
                .padding(horizontal = GlassGeneratedTokens.Spacing.s7, vertical = GlassGeneratedTokens.Spacing.s3),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
        ) {
            if (icon != null) {
                GlassIcon(key = icon, size = 16.dp, tint = fg)
            }
            Text(
                text = label,
                color = fg,
                fontSize = GlassGeneratedTokens.Typography.fs13,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

enum class IconButtonVariant {
    Default,
    Tonal,
    On,
    Plain,
}

internal val LocalToolbarCapsuleMode = compositionLocalOf { false }

@Composable
fun GlassIconButton(
    icon: String,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: IconButtonVariant = IconButtonVariant.Default,
    size: Dp = 36.dp,
    disabled: Boolean = false,
) {
    val colors = GlassTheme.colors
    val inCapsule = LocalToolbarCapsuleMode.current
    val pressState = rememberLiquidPressState()
    val effectiveVisualSize = if (inCapsule && size == 36.dp) 32.dp else size
    val touchTarget = if (inCapsule) 34.dp else GlassGeneratedTokens.Metrics.minTouchTarget
    val iconGlyphSize = if (inCapsule) 16.dp else 17.dp
    val bg = when (variant) {
        IconButtonVariant.On -> colors.accent
        IconButtonVariant.Tonal -> colors.accentSoft
        IconButtonVariant.Plain -> Color.Transparent
        IconButtonVariant.Default -> colors.surfaceControl
    }
    val fg = when (variant) {
        IconButtonVariant.On -> colors.textOnAccent
        IconButtonVariant.Tonal -> colors.accent
        IconButtonVariant.Plain, IconButtonVariant.Default -> colors.textPrimary
    }
    val shape = CircleShape

    Box(
        modifier = modifier
            .sizeIn(
                minWidth = touchTarget,
                minHeight = touchTarget,
            )
            .alpha(if (disabled) 0.45f else 1f)
            .semantics { contentDescription = label }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = !disabled,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(effectiveVisualSize)
                .interactiveHighlight(
                    state = pressState,
                    shape = shape,
                    highlightColor = if (variant == IconButtonVariant.On || variant == IconButtonVariant.Tonal) colors.accent else Color.Unspecified,
                    enabled = !disabled,
                )
                .clip(shape)
                .then(
                    if (variant == IconButtonVariant.Plain) {
                        Modifier
                    } else {
                        Modifier.liquidGlassSurface(
                            shape = shape,
                            tint = bg,
                            highlightAlpha = if (variant == IconButtonVariant.On) 1.22f else 0.95f,
                        )
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            GlassIcon(key = icon, size = iconGlyphSize, tint = fg)
        }
    }
}

@Composable
fun GlassSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    disabled: Boolean = false,
) {
    val colors = GlassTheme.colors
    val isDark = colors.isDark
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val currentChecked by rememberUpdatedState(checked)
    val currentOnChange by rememberUpdatedState(onCheckedChange)

    val trackWidth = 52.dp
    val trackHeight = 30.dp
    val thumbSize = 24.dp
    val trackPadding = 3.dp
    val travelPx = with(density) { (trackWidth - thumbSize - trackPadding * 2).toPx().coerceAtLeast(1f) }

    var isPressed by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(if (checked) 1f else 0f) }

    LaunchedEffect(checked) {
        if (!isDragging) dragFraction = if (checked) 1f else 0f
    }

    val animatedFraction by animateFloatAsState(
        targetValue = if (isDragging) dragFraction else if (checked) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.66f, stiffness = 420f),
        label = "switchFraction",
    )
    val lensProgress by animateFloatAsState(
        targetValue = if (!disabled && (isPressed || isDragging)) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.58f, stiffness = 420f),
        label = "switchLens",
    )

    val offTrackColor = if (isDark) Color.White.copy(alpha = 0.16f) else Color(0xFF0F172A).copy(alpha = 0.14f)
    val onTrackColor = colors.accent.copy(alpha = if (!disabled) 0.90f else 0.40f)
    val trackColor = lerp(offTrackColor, onTrackColor, animatedFraction)

    val thumbScaleX = 1f + 0.24f * lensProgress
    val thumbScaleY = 1f + 0.12f * lensProgress
    val thumbTint = lerp(
        Color.White.copy(alpha = if (!disabled) 0.96f else 0.65f),
        Color.White.copy(alpha = if (!disabled) 0.62f else 0.45f),
        lensProgress,
    )

    Row(
        modifier = modifier
            .defaultMinSize(
                minWidth = GlassGeneratedTokens.Metrics.minTouchTarget,
                minHeight = GlassGeneratedTokens.Metrics.minTouchTarget,
            )
            .alpha(if (disabled) 0.45f else 1f)
            .pointerInput(!disabled, travelPx) {
                if (disabled) return@pointerInput
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startChecked = currentChecked
                    val startFraction = if (startChecked) 1f else 0f
                    var totalDx = 0f
                    var dragged = false
                    isPressed = true
                    dragFraction = startFraction
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break
                            if (!change.pressed) break
                            val dx = change.position.x - change.previousPosition.x
                            totalDx += dx
                            if (!dragged && abs(totalDx) > touchSlop) {
                                dragged = true
                                isDragging = true
                            }
                            if (dragged) {
                                change.consume()
                                dragFraction = (startFraction + totalDx / travelPx).coerceIn(0f, 1f)
                            }
                        }
                        if (dragged) {
                            val next = dragFraction >= 0.5f
                            if (next != startChecked) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                currentOnChange(next)
                            }
                        } else {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            currentOnChange(!startChecked)
                        }
                    } finally {
                        isPressed = false
                        isDragging = false
                    }
                }
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s4),
    ) {
        Box(
            modifier = Modifier
                .size(width = trackWidth, height = trackHeight)
                .clip(CircleShape)
                .liquidGlassSurface(
                    shape = CircleShape,
                    tint = trackColor,
                    highlightAlpha = 0.85f + 0.35f * animatedFraction,
                ),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .padding(horizontal = trackPadding)
                    .offset { IntOffset((animatedFraction * travelPx).roundToInt(), 0) }
                    .size(thumbSize)
                    .graphicsLayer {
                        scaleX = thumbScaleX
                        scaleY = thumbScaleY
                    }
                    .shadow(
                        elevation = (2f + 4f * lensProgress).dp,
                        shape = CircleShape,
                        clip = false,
                        ambientColor = Color.Black.copy(alpha = 0.18f),
                        spotColor = Color.Black.copy(alpha = 0.24f),
                    )
                    .liquidGlassSurface(
                        shape = CircleShape,
                        tint = thumbTint,
                        highlightAlpha = 1.35f + 0.45f * lensProgress,
                        borderWidth = (0.8f + 0.35f * lensProgress).dp,
                    ),
            )
        }
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                color = colors.textPrimary,
                fontSize = GlassGeneratedTokens.Typography.fs13,
            )
        }
    }
}

@Composable
fun GlassCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    disabled: Boolean = false,
) {
    val colors = GlassTheme.colors
    val boxColor by animateColorAsState(
        targetValue = if (checked) colors.accent else colors.surfaceControl,
        animationSpec = tween(GlassGeneratedTokens.Motion.DUR_1_MS),
        label = "checkboxFill",
    )
    val shape = glassShape(6.dp)

    Row(
        modifier = modifier
            .defaultMinSize(
                minWidth = GlassGeneratedTokens.Metrics.minTouchTarget,
                minHeight = GlassGeneratedTokens.Metrics.minTouchTarget,
            )
            .alpha(if (disabled) 0.45f else 1f)
            .clickable(
                enabled = !disabled,
                role = Role.Checkbox,
                onClick = { onCheckedChange(!checked) },
            )
            .padding(horizontal = GlassGeneratedTokens.Spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s4),
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(shape)
                .background(boxColor, shape)
                .border(1.dp, if (checked) colors.accent else colors.lineStrong, shape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Canvas(modifier = Modifier.size(14.dp)) {
                    drawLine(
                        color = colors.textOnAccent,
                        start = Offset(size.width * 0.2f, size.height * 0.52f),
                        end = Offset(size.width * 0.44f, size.height * 0.76f),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = colors.textOnAccent,
                        start = Offset(size.width * 0.44f, size.height * 0.76f),
                        end = Offset(size.width * 0.82f, size.height * 0.26f),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                color = colors.textPrimary,
                fontSize = GlassGeneratedTokens.Typography.fs13,
            )
        }
    }
}

data class GlassRadioOption(
    val value: String,
    val label: String,
    val disabled: Boolean = false,
)

@Composable
fun GlassRadioGroup(
    options: List<GlassRadioOption>,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    horizontal: Boolean = false,
) {
    val colors = GlassTheme.colors
    val content: @Composable () -> Unit = {
        options.forEach { opt ->
            val selected = opt.value == value
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = GlassGeneratedTokens.Metrics.minTouchTarget)
                    .alpha(if (opt.disabled) 0.45f else 1f)
                    .clickable(
                        enabled = !opt.disabled,
                        role = Role.RadioButton,
                        onClick = { onValueChange(opt.value) },
                    )
                    .padding(horizontal = GlassGeneratedTokens.Spacing.s3),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
            ) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(if (selected) colors.accent else colors.surfaceControl, CircleShape)
                        .border(1.dp, if (selected) colors.accent else colors.lineStrong, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(colors.textOnAccent, CircleShape),
                        )
                    }
                }
                Text(
                    text = opt.label,
                    color = colors.textPrimary,
                    fontSize = GlassGeneratedTokens.Typography.fs13,
                )
            }
        }
    }

    if (horizontal) {
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
            verticalAlignment = Alignment.CenterVertically,
        ) { content() }
    } else {
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3)) { content() }
    }
}

data class GlassSegmentedOption(
    val value: String,
    val label: String,
    val icon: String? = null,
)

@Composable
fun GlassSegmented(
    options: List<GlassSegmentedOption>,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    if (options.isEmpty()) return
    val count = options.size
    val selectedIndex = options.indexOfFirst { it.value == value }.coerceAtLeast(0)
    val colors = GlassTheme.colors
    val isDark = colors.isDark
    val resolvedTier = GlassTheme.resolvedTier
    val fullRefraction = resolvedTier == ResolvedGlassTier.FullRefraction
    val haptics = LocalHapticFeedback.current
    val currentOnSelect by rememberUpdatedState(onValueChange)
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val backdrop = LocalCrystalBackdrop.current

    val heightDp = if (compact) 34.dp else 40.dp
    val outerShape = glassCapsuleShape()
    val pillSmoothing = if (GlassTheme.optics.cornerTrackSmooth) 0.6f else 0f
    val segDispersion = GlassTheme.optics.opticsFor(SurfaceKind.Capsule).dispersion.toFloat().coerceIn(0f, 1f)
    val outerFill = colors.glassRgb.copy(alpha = if (isDark) 0.18f else 0.22f)
    val selectedTextColor = colors.textPrimary
    val unselectedTextColor = colors.textSecondary.copy(alpha = 0.84f)

    val segmentsBackdrop = rememberCrystalLayerBackdrop()
    val combinedBackdrop = remember(backdrop, segmentsBackdrop) {
        if (backdrop != null) CombinedCrystalBackdrop(backdrop, segmentsBackdrop) else segmentsBackdrop
    }
    val highlightState = rememberLiquidPressState()

    var slotWidthPx by remember { mutableFloatStateOf(0f) }
    var dragIndex by remember { mutableFloatStateOf(selectedIndex.toFloat()) }
    var dragging by remember { mutableStateOf(false) }
    var pressedIndex by remember { mutableStateOf<Int?>(null) }
    val dragVelocity = remember { Animatable(0f) }

    LaunchedEffect(selectedIndex) {
        if (!dragging) dragIndex = selectedIndex.toFloat()
    }

    val pressProgress by animateFloatAsState(
        targetValue = if (dragging || pressedIndex != null) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.66f, stiffness = 420f),
        label = "segmentPress",
    )
    val settledIndex by animateFloatAsState(
        targetValue = if (dragging) dragIndex else (pressedIndex ?: selectedIndex).toFloat(),
        animationSpec = spring(dampingRatio = 0.64f, stiffness = 480f),
        label = "segmentSelection",
    )

    val tiltState = rememberDeviceTilt(enabled = resolvedTier != ResolvedGlassTier.SolidFallback)
    val pillGlassLayer = rememberGraphicsLayer()
    var pillCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val pillLensCache33 = remember(resolvedTier, segDispersion > 0.005f) {
        if (fullRefraction && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            CrystalLensEffectCache(useDispersion = segDispersion > 0.005f)
        } else {
            null
        }
    }
    val pillBloomShader = remember(resolvedTier) {
        if (fullRefraction && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            CrystalShaderPool.bloomStrokeShader()
        } else {
            null
        }
    }
    val pillBloomPaint = remember {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            style = AndroidPaint.Style.STROKE
        }
    }

    val barModifier = if (backdrop != null && resolvedTier != ResolvedGlassTier.SolidFallback && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Modifier.liquidGlass(
            backdrop = backdrop,
            shape = outerShape,
            blurRadius = 2.dp,
            refractionHeight = 16.dp,
            refractionAmount = 16.dp,
            tint = outerFill,
            vibrancySaturation = 1.70f,
            highlightAlpha = if (isDark) 0.96f else 1.02f,
            drawShadow = false,
            depthEffect = 0.28f,
            chromaticAberration = segDispersion,
        )
    } else {
        Modifier.liquidGlassSurface(
            shape = outerShape,
            tint = outerFill,
            highlightAlpha = if (isDark) 0.85f else 1f,
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(heightDp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned {
                    val innerPx = (it.size.width - with(density) { 6.dp.roundToPx() }).coerceAtLeast(1)
                    slotWidthPx = innerPx / count.toFloat()
                }
                .then(barModifier)
                .interactiveHighlight(
                    state = highlightState,
                    shape = outerShape,
                    enableJelly = false,
                )
                .pointerInput(count, slotWidthPx, options) {
                    if (slotWidthPx <= 0f) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            dragging = true
                            val padPx = with(density) { 3.dp.toPx() }
                            dragIndex = ((offset.x - padPx) / slotWidthPx).coerceIn(0f, (count - 1).toFloat())
                        },
                        onDragCancel = {
                            dragging = false
                            dragIndex = selectedIndex.toFloat()
                            scope.launch {
                                dragVelocity.animateTo(0f, spring(dampingRatio = 0.62f, stiffness = 420f))
                            }
                        },
                        onDragEnd = {
                            val target = dragIndex.roundToInt().coerceIn(0, count - 1)
                            dragging = false
                            dragIndex = target.toFloat()
                            scope.launch {
                                dragVelocity.animateTo(0f, spring(dampingRatio = 0.62f, stiffness = 420f))
                            }
                            if (target != selectedIndex) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                currentOnSelect(options[target].value)
                            }
                        },
                    ) { change, dragAmount ->
                        change.consume()
                        dragIndex = (dragIndex + dragAmount / slotWidthPx).coerceIn(0f, (count - 1).toFloat())
                        val normVel = (dragAmount / slotWidthPx).coerceIn(-0.45f, 0.45f)
                        scope.launch { dragVelocity.snapTo(normVel) }
                    }
                },
        )

        // Magnified segment label/icon layer sampled into crystal pill (only recorded while pressed/dragging)
        Row(
            modifier = Modifier
                .fillMaxSize()
                .recordCrystalBackdropOnly(
                    backdrop = segmentsBackdrop,
                    enabled = { pressProgress > 0.005f },
                ) {
                    @Suppress("UNUSED_EXPRESSION")
                    pressProgress
                    @Suppress("UNUSED_EXPRESSION")
                    settledIndex
                    @Suppress("UNUSED_EXPRESSION")
                    selectedIndex
                    @Suppress("UNUSED_EXPRESSION")
                    options
                }
                .padding(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEach { opt ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .graphicsLayer {
                            val s = 1f + 0.12f * pressProgress
                            scaleX = s
                            scaleY = s
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (opt.icon != null) {
                            GlassIcon(key = opt.icon, size = 13.dp, tint = selectedTextColor)
                        }
                        if (opt.label.isNotEmpty()) {
                            Text(
                                text = opt.label,
                                fontSize = GlassGeneratedTokens.Typography.fs12,
                                fontWeight = FontWeight.SemiBold,
                                color = selectedTextColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        if (slotWidthPx > 0f) {
            val refractionHMax = with(density) { 8.dp.toPx() }
            val refractionAmtMax = with(density) { 12.dp.toPx() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(3.dp)
                    .onGloballyPositioned { coords ->
                        if (coords.isAttached) pillCoords = coords
                    }
                    .drawWithContent {
                        if (size.width <= 1f || size.height <= 1f || slotWidthPx <= 1f) return@drawWithContent
                        val curIndex = settledIndex
                        val curPress = pressProgress
                        val jellyStretch = abs(dragVelocity.value)
                        val pillLightDir = computeVerticalHighlightDirection(tiltState.value)

                        val pillBaseW = slotWidthPx
                        val pillBaseH = size.height
                        val scaleX = 1f + 0.10f * curPress + jellyStretch * 0.18f
                        val scaleY = (1f + 0.14f * curPress - jellyStretch * 0.08f).coerceAtLeast(0.88f)
                        val drawW = pillBaseW * scaleX
                        val drawH = pillBaseH * scaleY
                        val pillX = curIndex * slotWidthPx
                        val dx = pillX + (pillBaseW - drawW) * 0.5f
                        val dy = (pillBaseH - drawH) * 0.5f

                        drawCrystalLensPill(
                            dx = dx,
                            dy = dy,
                            drawW = drawW,
                            drawH = drawH,
                            curPress = curPress,
                            isDark = isDark,
                            fullRefraction = fullRefraction,
                            pillLightDir = pillLightDir,
                            pillCoords = pillCoords,
                            combinedBackdrop = combinedBackdrop,
                            pillGlassLayer = pillGlassLayer,
                            pillLensCache33 = pillLensCache33,
                            pillBloomShader = pillBloomShader,
                            pillBloomPaint = pillBloomPaint,
                            refractionHMax = refractionHMax,
                            refractionAmtMax = refractionAmtMax,
                            chromaticAberration = segDispersion,
                            restPillColor = if (isDark) Color.White.copy(alpha = 0.17f) else Color.White.copy(alpha = 0.90f),
                            smoothing = pillSmoothing,
                        )
                    },
            )
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEachIndexed { idx, opt ->
                val isSelected = idx == selectedIndex
                val interactionSource = remember(idx, opt.value) { MutableInteractionSource() }
                val pressed by interactionSource.collectIsPressedAsState()
                LaunchedEffect(pressed) {
                    if (pressed) pressedIndex = idx
                    else if (pressedIndex == idx) pressedIndex = null
                }
                val proximity = (1f - abs(settledIndex - idx)).coerceIn(0f, 1f)
                val labelColor by animateColorAsState(
                    targetValue = if (isSelected || proximity > 0.55f) selectedTextColor else unselectedTextColor,
                    label = "segColor_$idx",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab,
                            onClick = {
                                if (!isSelected) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    currentOnSelect(opt.value)
                                }
                            },
                        )
                        .padding(horizontal = if (compact) 6.dp else 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (opt.icon != null) {
                            GlassIcon(key = opt.icon, size = 13.dp, tint = labelColor)
                        }
                        if (opt.label.isNotEmpty()) {
                            Text(
                                text = opt.label,
                                fontSize = GlassGeneratedTokens.Typography.fs12,
                                fontWeight = if (isSelected || proximity > 0.55f) FontWeight.SemiBold else FontWeight.Medium,
                                color = labelColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

enum class BadgeVariant {
    Default,
    Accent,
    Danger,
}

@Composable
fun GlassBadge(
    label: String,
    modifier: Modifier = Modifier,
    variant: BadgeVariant = BadgeVariant.Default,
) {
    val colors = GlassTheme.colors
    val (bg, fg) = when (variant) {
        BadgeVariant.Accent -> colors.accentSoft to colors.accent
        BadgeVariant.Danger -> colors.dangerSoft to colors.danger
        BadgeVariant.Default -> colors.surfaceWell to colors.textSecondary
    }
    val shape = glassCapsuleShape()
    Box(
        modifier = modifier
            .clip(shape)
            .background(bg, shape)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = GlassGeneratedTokens.Typography.fs11,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GlassChip(
    label: String,
    modifier: Modifier = Modifier,
    icon: String? = null,
    selected: Boolean = false,
    removable: Boolean = false,
    onClick: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
) {
    val colors = GlassTheme.colors
    val shape = glassCapsuleShape()
    val pressState = rememberLiquidPressState()
    val bg by animateColorAsState(
        targetValue = if (selected) colors.accentSoft else colors.surfaceControl,
        animationSpec = tween(GlassGeneratedTokens.Motion.DUR_1_MS),
        label = "chipFill",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) colors.accent else colors.textPrimary,
        animationSpec = tween(GlassGeneratedTokens.Motion.DUR_1_MS),
        label = "chipFg",
    )

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = if (onClick != null || removable) 40.dp else 30.dp)
            .then(
                if (onClick != null) {
                    Modifier
                        .interactiveHighlight(
                            state = pressState,
                            shape = shape,
                            highlightColor = if (selected) colors.accent else Color.Unspecified,
                        )
                        .clickable(role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .clip(shape)
                .liquidGlassSurface(
                    shape = shape,
                    tint = bg,
                    highlightAlpha = if (selected) 1.24f else 0.92f,
                )
                .padding(start = 11.dp, end = if (removable) 6.dp else 11.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
        ) {
            if (icon != null) {
                GlassIcon(key = icon, size = 14.dp, tint = fg)
            }
            Text(
                text = label,
                color = fg,
                fontSize = GlassGeneratedTokens.Typography.fs12,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
            )
            if (removable && onRemove != null) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onRemove),
                    contentAlignment = Alignment.Center,
                ) {
                    GlassIcon(key = GlassGeneratedTokens.IconKey.X, size = 12.dp, tint = fg)
                }
            }
        }
    }
}

enum class AvatarSize(val dp: Dp) {
    Sm(28.dp),
    Md(36.dp),
    Lg(48.dp),
}

enum class AvatarStatus {
    None,
    Online,
    Busy,
    Away,
    Offline,
}

@Composable
fun GlassAvatar(
    name: String,
    modifier: Modifier = Modifier,
    size: AvatarSize = AvatarSize.Md,
    status: AvatarStatus = AvatarStatus.None,
    square: Boolean = false,
) {
    val colors = GlassTheme.colors
    val initials = remember(name) { GlassCoreBridge.initials(name) }
    val shape = if (square) glassShape(12.dp) else CircleShape
    Box(modifier = modifier.size(size.dp)) {
        Box(
            modifier = Modifier
                .size(size.dp)
                .clip(shape)
                .background(colors.accentSoft, shape)
                .border(0.5.dp, colors.accentRing, shape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = initials,
                color = colors.accent,
                fontSize = when (size) {
                    AvatarSize.Sm -> GlassGeneratedTokens.Typography.fs11
                    AvatarSize.Md -> GlassGeneratedTokens.Typography.fs13
                    AvatarSize.Lg -> GlassGeneratedTokens.Typography.fs17
                },
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (status != AvatarStatus.None) {
            val dotColor = when (status) {
                AvatarStatus.Online -> colors.success
                AvatarStatus.Busy -> colors.danger
                AvatarStatus.Away -> colors.warning
                AvatarStatus.Offline -> colors.textTertiary
                AvatarStatus.None -> Color.Transparent
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(size.dp * 0.3f)
                    .clip(CircleShape)
                    .background(colors.surfaceContent, CircleShape)
                    .padding(1.5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(size.dp * 0.3f)
                        .clip(CircleShape)
                        .background(dotColor, CircleShape),
                )
            }
        }
    }
}

@Composable
fun GlassDisclosure(
    title: String,
    open: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = GlassTheme.colors
    val rotation by animateFloatAsState(
        targetValue = if (open) 90f else 0f,
        animationSpec = tween(GlassGeneratedTokens.Motion.DUR_2_MS),
        label = "disclosureRotation",
    )
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = GlassGeneratedTokens.Metrics.minTouchTarget)
                .clickable(role = Role.Button) { onToggle(!open) }
                .padding(vertical = GlassGeneratedTokens.Spacing.s2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
        ) {
            GlassIcon(
                key = GlassGeneratedTokens.IconKey.CHEVRON_RIGHT,
                size = 15.dp,
                tint = colors.textSecondary,
                modifier = Modifier.rotate(rotation),
            )
            Text(
                text = title,
                color = colors.textPrimary,
                fontSize = GlassGeneratedTokens.Typography.fs15,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            if (!hint.isNullOrBlank()) {
                Text(
                    text = hint,
                    color = colors.textTertiary,
                    fontSize = GlassGeneratedTokens.Typography.fs12,
                )
            }
        }
        AnimatedVisibility(visible = open) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = GlassGeneratedTokens.Spacing.s7, top = GlassGeneratedTokens.Spacing.s3),
                verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
                content = content,
            )
        }
    }
}
