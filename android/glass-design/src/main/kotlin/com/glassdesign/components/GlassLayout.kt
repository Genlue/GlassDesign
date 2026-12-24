package com.glassdesign.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassdesign.glass.GlassBackdropStage
import com.glassdesign.glass.LocalAdaptiveGlassContentColor
import com.glassdesign.glass.LocalCrystalBackdrop
import com.glassdesign.glass.rememberAdaptiveGlassContentColor
import com.glassdesign.glass.LocalInsideGlassSurface
import com.glassdesign.glass.NativeBackdropBlur
import com.glassdesign.glass.SurfaceKind
import com.glassdesign.glass.glassCapsuleShape
import com.glassdesign.glass.glassShape
import com.glassdesign.glass.glassSurface
import com.glassdesign.glass.interactiveHighlight
import com.glassdesign.glass.liquidGlassSurface
import com.glassdesign.glass.rememberLiquidPressState
import com.glassdesign.glass.restrainedLiquidGlass
import com.glassdesign.theme.GlassTheme
import com.glassdesign.theme.ResolvedGlassTier
import com.glassdesign.tokens.GlassGeneratedTokens
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun GlassSectionTitle(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text.uppercase(),
        color = GlassTheme.colors.textTertiary,
        fontSize = GlassGeneratedTokens.Typography.fs11,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.7.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(horizontal = GlassGeneratedTokens.Spacing.s2),
    )
}

@Composable
fun GlassHeadline(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
    ) {
        Text(
            text = title,
            color = GlassTheme.colors.textPrimary,
            fontSize = GlassGeneratedTokens.Typography.fs28,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                color = GlassTheme.colors.textSecondary,
                fontSize = GlassGeneratedTokens.Typography.fs13,
                lineHeight = 19.sp,
            )
        }
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    elevated: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(GlassGeneratedTokens.Spacing.s7),
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = GlassTheme.colors
    val shape = glassShape(
        radius = GlassGeneratedTokens.Radii.lg,
        cornerK = GlassTheme.optics.opticsFor(SurfaceKind.Panel).cornerK,
        smoothTrack = GlassTheme.optics.cornerTrackSmooth,
    )
    // Solid card: never claims to be a glass surface to its children, so glass controls inside
    // a normal GlassCard keep full blur/refraction instead of nested-glass degradation.
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (elevated) colors.surfaceElevated else colors.surfaceCard, shape)
            .border(0.5.dp, colors.lineSoft, shape)
            .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s5),
    ) {
        content()
    }
}

@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = GlassGeneratedTokens.Radii.lg,
    backdrop: com.kyant.backdrop.Backdrop? = GlassTheme.backdrop,
    contentPadding: PaddingValues = PaddingValues(GlassGeneratedTokens.Spacing.s7),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .glassSurface(
                surface = SurfaceKind.Panel,
                cornerRadius = cornerRadius,
                backdrop = backdrop,
            )
            .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s4),
    ) {
        androidx.compose.runtime.CompositionLocalProvider(LocalInsideGlassSurface provides true) {
            content()
        }
    }
}

@Composable
fun GlassCapsule(
    modifier: Modifier = Modifier,
    backdrop: com.kyant.backdrop.Backdrop? = GlassTheme.backdrop,
    minHeight: Dp = GlassGeneratedTokens.Metrics.capsuleHeight,
    contentPadding: PaddingValues = PaddingValues(horizontal = 6.dp, vertical = 3.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val pressState = rememberLiquidPressState()
    var capsuleCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val adaptiveFg = rememberAdaptiveGlassContentColor(
        backdrop = LocalCrystalBackdrop.current,
        targetCoords = capsuleCoords,
        fallback = GlassTheme.colors.textPrimary,
    )
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = minHeight)
            .onGloballyPositioned { capsuleCoords = it }
            .interactiveHighlight(state = pressState, shape = glassCapsuleShape())
            .glassSurface(
                surface = SurfaceKind.Capsule,
                backdrop = backdrop,
            )
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
    ) {
        CompositionLocalProvider(
            LocalToolbarCapsuleMode provides true,
            LocalInsideGlassSurface provides true,
            LocalAdaptiveGlassContentColor provides adaptiveFg,
        ) {
            content()
        }
    }
}

@Composable
fun GlassDivider(
    modifier: Modifier = Modifier,
    vertical: Boolean = false,
) {
    val lineColor = GlassTheme.colors.lineSoft
    if (vertical) {
        Box(
            modifier = modifier
                .width(0.5.dp)
                .fillMaxHeight()
                .background(lineColor),
        )
    } else {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(lineColor),
        )
    }
}

@Composable
fun GlassRow(
    label: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    content: @Composable RowScope.() -> Unit,
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val stacked = maxWidth < 360.dp
        if (stacked) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
            ) {
                RowLabelBlock(label = label, hint = hint)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
                    verticalAlignment = Alignment.CenterVertically,
                    content = content,
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 36.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RowLabelBlock(
                    label = label,
                    hint = hint,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .padding(end = GlassGeneratedTokens.Spacing.s6),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
                    verticalAlignment = Alignment.CenterVertically,
                    content = content,
                )
            }
        }
    }
}

@Composable
private fun RowLabelBlock(
    label: String,
    hint: String?,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            color = GlassTheme.colors.textPrimary,
            fontSize = GlassGeneratedTokens.Typography.fs13,
            fontWeight = FontWeight.Medium,
        )
        if (!hint.isNullOrBlank()) {
            Text(
                text = hint,
                color = GlassTheme.colors.textTertiary,
                fontSize = GlassGeneratedTokens.Typography.fs11,
                lineHeight = 15.sp,
            )
        }
    }
}

private val ProgressiveTopBlurBand = 84.dp
private val ProgressiveTopBlurRadius = 18.dp
private val ProgressiveTopFadeDistance = 48.dp

private const val PROGRESSIVE_TOP_EDGE_AGSL = """
uniform shader content;
uniform float band;
uniform float radius;

half4 main(float2 p) {
    if (p.y >= band) return content.eval(p);
    float t = clamp(1.0 - max(p.y, 0.0) / max(band, 1.0), 0.0, 1.0);
    float r = radius * t * t;
    half4 sum = content.eval(p);
    for (int i = 1; i <= 12; i++) {
        float a = float(i) * 2.39996;
        float d = r * sqrt(float(i) / 12.0);
        sum += content.eval(p + float2(cos(a), sin(a)) * d);
    }
    return sum / 13.0;
}
"""

/**
 * Unbounded progressive top veil (`GlassTopVeil`): combines a feathered real backdrop blur with
 * a rich progressive mist gradient extending generously past the toolbar so floating titles never
 * collide with scrolling text underneath, while fading seamlessly to transparency with no hard line.
 */
@Composable
fun GlassTopVeil(
    modifier: Modifier = Modifier,
    height: Dp = GlassTheme.optics.topVeilHeight,
    scrollProgress: () -> Float = { 1f },
) {
    if (height <= 0.dp) return
    val colors = GlassTheme.colors
    val resolvedTier = GlassTheme.resolvedTier
    val stageBackdrop = GlassTheme.backdrop
    val crystalBackdrop = LocalCrystalBackdrop.current
    val base = colors.wallpaperStops.firstOrNull() ?: colors.surfaceWindow
    val topAlpha = if (colors.isDark) 0.94f else 0.96f
    val upperMidAlpha = if (colors.isDark) 0.86f else 0.90f
    val lowerMidAlpha = if (colors.isDark) 0.58f else 0.64f
    val tailAlpha = if (colors.isDark) 0.20f else 0.24f
    val totalHeight = height + 40.dp
    val useStageBlur = stageBackdrop != null && resolvedTier != ResolvedGlassTier.SolidFallback
    val useCrystalBlur = !useStageBlur && crystalBackdrop != null &&
        resolvedTier != ResolvedGlassTier.SolidFallback &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(totalHeight),
    ) {
        if (useStageBlur) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        val progress = scrollProgress().coerceIn(0f, 1f)
                        if (progress <= 0.005f || size.height <= 1f) return@drawWithContent
                        drawContent()
                        drawRect(
                            brush = Brush.verticalGradient(
                                0.0f to Color.Black.copy(alpha = progress),
                                0.56f to Color.Black.copy(alpha = 0.90f * progress),
                                0.80f to Color.Black.copy(alpha = 0.36f * progress),
                                1.0f to Color.Transparent,
                                startY = 0f,
                                endY = size.height,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    }
                    .drawBackdrop(
                        backdrop = stageBackdrop,
                        shape = { RectangleShape },
                        effects = {
                            val p = scrollProgress().coerceIn(0f, 1f)
                            if (p > 0.01f) {
                                blur(16.dp.toPx() * p)
                            }
                        },
                    ),
            )
        } else if (useCrystalBlur && crystalBackdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val blurLayer = rememberGraphicsLayer()
            var selfCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { coords ->
                        if (coords.isAttached) selfCoords = coords
                    }
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        val progress = scrollProgress().coerceIn(0f, 1f)
                        val dstCoords = selfCoords
                        if (progress <= 0.005f || dstCoords == null || !dstCoords.isAttached || size.width <= 1f || size.height <= 1f) {
                            return@drawWithContent
                        }
                        val blurPx = 16.dp.toPx() * progress
                        val padPx = NativeBackdropBlur.padding(blurPx, 0f)
                        val paddedSize = IntSize(
                            width = (size.width + padPx * 2f).roundToInt().coerceAtLeast(1),
                            height = (size.height + padPx * 2f).roundToInt().coerceAtLeast(1),
                        )
                        val drawDensity = this
                        blurLayer.record(paddedSize) {
                            val prevDensity = drawContext.density
                            drawContext.density = drawDensity
                            try {
                                drawRect(base)
                                with(crystalBackdrop) {
                                    drawSourceAt(dstCoords, padPx)
                                }
                            } finally {
                                drawContext.density = prevDensity
                            }
                        }
                        blurLayer.renderEffect = NativeBackdropBlur.effect(blurPx, 1.12f).asComposeRenderEffect()
                        translate(-padPx, -padPx) {
                            drawLayer(blurLayer)
                        }
                        drawRect(
                            brush = Brush.verticalGradient(
                                0.0f to Color.Black.copy(alpha = progress),
                                0.56f to Color.Black.copy(alpha = 0.90f * progress),
                                0.80f to Color.Black.copy(alpha = 0.36f * progress),
                                1.0f to Color.Transparent,
                                startY = 0f,
                                endY = size.height,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    },
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val progress = scrollProgress().coerceIn(0f, 1f)
                    if (progress <= 0.005f || size.height <= 1f) return@drawBehind
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.0f to base.copy(alpha = topAlpha * progress),
                            0.44f to base.copy(alpha = upperMidAlpha * progress),
                            0.68f to base.copy(alpha = lowerMidAlpha * progress),
                            0.86f to base.copy(alpha = tailAlpha * progress),
                            1.0f to Color.Transparent,
                            startY = 0f,
                            endY = size.height,
                        ),
                    )
                },
        )
    }
}

/**
 * Floating Liquid Glass capsule (`SurfaceKind.Capsule` / CSS `.c-capsule`):
 * houses leading circular buttons or grouped topbar controls by sampling the live page backdrop
 * directly in a single pass with balanced blur, restrained edge lens refraction, and clean
 * foreground contrast.
 */
@Composable
fun GlassFloatingCapsule(
    modifier: Modifier = Modifier,
    circle: Boolean = false,
    height: Dp = 40.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = if (circle) 0.dp else 5.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val colors = GlassTheme.colors
    val isDark = colors.isDark
    val backdrop = GlassTheme.backdrop
    val resolvedTier = GlassTheme.resolvedTier
    val intensity = GlassTheme.optics.glassIntensity.coerceIn(0.2f, 1.4f)
    val pressState = rememberLiquidPressState()
    // Unified droplet capsule curve: `circle` keeps sizing semantics (square bounds -> exact circle
    // from the same droplet algorithm) and never forks into CircleShape vs superellipse shapes.
    val shape: Shape = glassCapsuleShape()
    val tint = if (backdrop != null && resolvedTier != ResolvedGlassTier.SolidFallback) {
        colors.glassRgb.copy(alpha = if (isDark) 0.44f else 0.52f)
    } else {
        colors.surfaceControlSolid.copy(alpha = 0.92f)
    }
    val glassMod = if (backdrop != null && resolvedTier != ResolvedGlassTier.SolidFallback) {
        Modifier.glassSurface(
            surface = com.glassdesign.glass.SurfaceKind.Capsule,
            shape = shape,
            backdrop = backdrop,
            cornerRadius = height * 0.5f,
            elevationShadow = true,
        )
    } else {
        Modifier.liquidGlassSurface(
            shape = shape,
            tint = tint,
            highlightAlpha = if (isDark) 0.78f else 0.65f,
        )
    }

    Row(
        modifier = modifier
            .then(if (circle) Modifier.size(height) else Modifier.height(height))
            .then(glassMod)
            .interactiveHighlight(
                state = pressState,
                shape = shape,
                enableJelly = !circle,
            )
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (circle) Arrangement.Center else Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
    ) {
        CompositionLocalProvider(LocalToolbarCapsuleMode provides true) {
            content()
        }
    }
}

/**
 * Floating capsule liquid glass top toolbar (matching GlassDesign `.c-topbar` + `.c-capsule` +
 * `.c-topveil`): no solid rectangular header slab or hard divider line — leading controls sit inside
 * a floating circular crystal capsule, title floats on the progressive top veil, and trailing
 * actions share a floating liquid glass capsule pill.
 */
@Composable
fun GlassToolbar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    applyStatusBarInsets: Boolean = true,
    wrapActionsInCapsule: Boolean = true,
    centerTitle: Boolean = true,
    navigationAction: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = GlassTheme.colors
    val density = LocalDensity.current
    var leadingWidthPx by remember { mutableIntStateOf(0) }
    var trailingWidthPx by remember { mutableIntStateOf(0) }
    val leadingDp = with(density) { leadingWidthPx.toDp() }
    val trailingDp = with(density) { trailingWidthPx.toDp() }
    val symmetricClearance = maxOf(leadingDp, trailingDp).let { if (it > 0.dp) it + 10.dp else 0.dp }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (applyStatusBarInsets) Modifier.statusBarsPadding() else Modifier)
            .height(GlassGeneratedTokens.Metrics.toolbarHeight + 8.dp)
            .padding(horizontal = GlassGeneratedTokens.Spacing.s6),
    ) {
        if (navigationAction != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .onSizeChanged { leadingWidthPx = it.width },
            ) {
                GlassFloatingCapsule(circle = true) {
                    navigationAction()
                }
            }
        }
        Column(
            modifier = Modifier
                .align(if (centerTitle) Alignment.Center else Alignment.CenterStart)
                .padding(
                    start = if (centerTitle) symmetricClearance else if (leadingDp > 0.dp) leadingDp + 12.dp else 0.dp,
                    end = if (centerTitle) symmetricClearance else if (trailingDp > 0.dp) trailingDp + 12.dp else 0.dp,
                ),
            horizontalAlignment = if (centerTitle) Alignment.CenterHorizontally else Alignment.Start,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = title,
                color = colors.textGlass1,
                fontSize = GlassGeneratedTokens.Typography.fs17,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
                textAlign = if (centerTitle) TextAlign.Center else TextAlign.Start,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = colors.textGlass3,
                    fontSize = GlassGeneratedTokens.Typography.fs11,
                    textAlign = if (centerTitle) TextAlign.Center else TextAlign.Start,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .onSizeChanged { trailingWidthPx = it.width },
        ) {
            if (wrapActionsInCapsule) {
                GlassFloatingCapsule(circle = false, content = actions)
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions,
                )
            }
        }
    }
}

enum class ColumnTone {
    Plain,
    Subtle,
}

@Immutable
data class GlassColumnSpec(
    val width: Dp? = null,
    val tone: ColumnTone = ColumnTone.Plain,
    val content: @Composable ColumnScope.() -> Unit,
)

/**
 * Adaptive multi-pane full-height vertical columns (`GlassColumns`):
 * on tablets/wide displays renders adjacent independently scrollable panes separated by 0.5dp hairlines;
 * on compact screens stacks cleanly or displays the active pane.
 */
@Composable
fun GlassColumns(
    columns: List<GlassColumnSpec>,
    modifier: Modifier = Modifier,
    compactActiveIndex: Int = columns.lastIndex.coerceAtLeast(0),
) {
    val colors = GlassTheme.colors
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val isWide = maxWidth >= 560.dp
        val boundedHeight = constraints.hasBoundedHeight
        if (isWide) {
            Row(
                modifier = if (boundedHeight) {
                    Modifier.fillMaxSize()
                } else {
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min)
                },
            ) {
                columns.forEachIndexed { idx, col ->
                    val bg = if (col.tone == ColumnTone.Subtle) colors.surfaceSunken else colors.surfaceContent
                    val colModifier = if (col.width != null) {
                        Modifier.width(col.width)
                    } else {
                        Modifier.weight(1f)
                    }
                    Column(
                        modifier = colModifier
                            .then(
                                if (boundedHeight) {
                                    Modifier.fillMaxHeight().verticalScroll(rememberScrollState())
                                } else {
                                    Modifier.fillMaxHeight()
                                },
                            )
                            .background(bg)
                            .padding(GlassGeneratedTokens.Spacing.s6),
                        verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s5),
                        content = col.content,
                    )
                    if (idx < columns.lastIndex) {
                        GlassDivider(vertical = true)
                    }
                }
            }
        } else {
            val active = columns.getOrNull(compactActiveIndex) ?: columns.firstOrNull()
            if (active != null) {
                val bg = if (active.tone == ColumnTone.Subtle) colors.surfaceSunken else colors.surfaceContent
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (boundedHeight) {
                                Modifier.fillMaxHeight().verticalScroll(rememberScrollState())
                            } else {
                                Modifier
                            },
                        )
                        .background(bg)
                        .padding(GlassGeneratedTokens.Spacing.s6),
                    verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s5),
                    content = active.content,
                )
            }
        }
    }
}

enum class SplitOrientation {
    Horizontal,
    Vertical,
}

@Composable
fun GlassSplitView(
    first: @Composable BoxScope.() -> Unit,
    second: @Composable BoxScope.() -> Unit,
    modifier: Modifier = Modifier,
    orientation: SplitOrientation = SplitOrientation.Horizontal,
    initialRatio: Float = 0.35f,
    minRatio: Float = 0.2f,
    maxRatio: Float = 0.75f,
    collapsible: Boolean = false,
) {
    var ratio by remember(initialRatio) { mutableFloatStateOf(initialRatio.coerceIn(minRatio, maxRatio)) }
    var containerPx by remember { mutableFloatStateOf(1f) }
    val colors = GlassTheme.colors
    val shape = glassShape(GlassGeneratedTokens.Radii.lg)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceCard, shape)
            .border(0.5.dp, colors.lineSoft, shape)
            .onSizeChanged {
                containerPx = (if (orientation == SplitOrientation.Horizontal) it.width else it.height)
                    .coerceAtLeast(1)
                    .toFloat()
            },
    ) {
        if (orientation == SplitOrientation.Horizontal) {
            Row(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.weight(ratio).fillMaxHeight(), content = first)
                SplitHandle(
                    vertical = true,
                    onDragDelta = { delta ->
                        ratio = (ratio + delta / containerPx).coerceIn(minRatio, maxRatio)
                    },
                    onReset = {
                        ratio = if (collapsible && ratio > minRatio + 0.02f) {
                            minRatio
                        } else {
                            initialRatio.coerceIn(minRatio, maxRatio)
                        }
                    },
                )
                Box(modifier = Modifier.weight(1f - ratio).fillMaxHeight(), content = second)
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.weight(ratio).fillMaxWidth(), content = first)
                SplitHandle(
                    vertical = false,
                    onDragDelta = { delta ->
                        ratio = (ratio + delta / containerPx).coerceIn(minRatio, maxRatio)
                    },
                    onReset = {
                        ratio = if (collapsible && ratio > minRatio + 0.02f) {
                            minRatio
                        } else {
                            initialRatio.coerceIn(minRatio, maxRatio)
                        }
                    },
                )
                Box(modifier = Modifier.weight(1f - ratio).fillMaxWidth(), content = second)
            }
        }
    }
}

@Composable
private fun SplitHandle(
    vertical: Boolean,
    onDragDelta: (Float) -> Unit,
    onReset: () -> Unit,
) {
    val colors = GlassTheme.colors
    Box(
        modifier = Modifier
            .then(
                if (vertical) {
                    Modifier.width(18.dp).fillMaxHeight()
                } else {
                    Modifier.height(18.dp).fillMaxWidth()
                },
            )
            .pointerInput(vertical) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDragDelta(if (vertical) dragAmount.x else dragAmount.y)
                }
            }
            .clickable(onClick = onReset),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .then(if (vertical) Modifier.width(1.dp).fillMaxHeight() else Modifier.height(1.dp).fillMaxWidth())
                .background(colors.line),
        )
        Box(
            modifier = Modifier
                .size(
                    width = if (vertical) 4.dp else 28.dp,
                    height = if (vertical) 28.dp else 4.dp,
                )
                .clip(glassCapsuleShape())
                .background(colors.textTertiary.copy(alpha = 0.55f)),
        )
    }
}

@Composable
fun GlassStickyBar(
    stuck: Boolean = false,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable RowScope.() -> Unit,
) {
    val colors = GlassTheme.colors
    val shape = if (stuck) glassCapsuleShape() else glassShape(GlassGeneratedTokens.Radii.md)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (stuck) {
                    Modifier.glassSurface(surface = SurfaceKind.Capsule)
                } else {
                    Modifier
                        .clip(shape)
                        .background(colors.surfaceCard, shape)
                        .border(0.5.dp, colors.lineSoft, shape)
                },
            )
            .padding(horizontal = GlassGeneratedTokens.Spacing.s5, vertical = GlassGeneratedTokens.Spacing.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s4),
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
            content = content,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
            content = actions,
        )
    }
}

/**
 * Computes responsive [WindowWidthSizeClass] using available layout width so it works cleanly
 * across Activities, Foldables, and Compose Previews.
 */
@Composable
fun rememberGlassWidthSizeClass(): WindowWidthSizeClass {
    val metrics = androidx.compose.ui.platform.LocalConfiguration.current
    val widthDp = metrics.screenWidthDp
    return when {
        widthDp >= 840 -> WindowWidthSizeClass.Expanded
        widthDp >= 600 -> WindowWidthSizeClass.Medium
        else -> WindowWidthSizeClass.Compact
    }
}

enum class GlassTabletNavStyle {
    /** Floating vertical Liquid Glass dock pinned to the left edge (Windows-style). */
    FloatingLeft,
    /** Floating horizontal Liquid Glass dock pinned to the bottom-left corner. */
    FloatingBottomLeft,
    /** Classic persistent collapsible sidebar rail. */
    Sidebar,
}

/**
 * Adaptive edge-to-edge GlassDesign application shell:
 * - Compact screens (phones): floating top glass [toolbar], edge-to-edge scrolling [content],
 *   and floating bottom glass [GlassNavDock] (via [bottomDock]).
 * - Medium / Expanded screens (tablets & foldables): supports floating Windows-style Liquid Glass
 *   dock on the left ([GlassTabletNavStyle.FloatingLeft]) or bottom-left
 *   ([GlassTabletNavStyle.FloatingBottomLeft]), or classic collapsible [navigationRail]
 *   ([GlassTabletNavStyle.Sidebar]).
 */
@Composable
fun GlassAppShell(
    modifier: Modifier = Modifier,
    widthSizeClass: WindowWidthSizeClass = rememberGlassWidthSizeClass(),
    showSideNav: Boolean = widthSizeClass != WindowWidthSizeClass.Compact,
    tabletNavStyle: GlassTabletNavStyle = GlassTabletNavStyle.FloatingLeft,
    sideNavExpanded: Boolean = true,
    sideNavWidth: Dp = GlassGeneratedTokens.Metrics.navWidth,
    toolbar: @Composable () -> Unit,
    navigationRail: @Composable () -> Unit = {},
    bottomDock: @Composable BoxScope.() -> Unit = {},
    overlayHost: @Composable BoxScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val usePersistentSidebar = showSideNav && tabletNavStyle == GlassTabletNavStyle.Sidebar
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val topInsetPadding = statusTop + GlassGeneratedTokens.Metrics.toolbarHeight + 16.dp
    val bottomInsetPadding = when {
        !showSideNav -> navBottom + 136.dp
        tabletNavStyle == GlassTabletNavStyle.FloatingBottomLeft -> navBottom + 96.dp
        else -> navBottom + 24.dp
    }
    val startInsetPadding = if (showSideNav && tabletNavStyle == GlassTabletNavStyle.FloatingLeft) {
        GlassGeneratedTokens.Spacing.s7 + 72.dp
    } else {
        GlassGeneratedTokens.Spacing.s7
    }
    val contentPadding = PaddingValues(
        top = topInsetPadding,
        bottom = bottomInsetPadding,
        start = startInsetPadding,
        end = GlassGeneratedTokens.Spacing.s7,
    )
    val detailStartOffset by animateDpAsState(
        targetValue = if (usePersistentSidebar && sideNavExpanded) sideNavWidth else 0.dp,
        animationSpec = tween(GlassGeneratedTokens.Motion.DUR_2_MS),
        label = "detailStartOffset",
    )

    var topScrolledPx by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val fadeDistancePx = with(density) { ProgressiveTopFadeDistance.toPx() }
    val topEdgeScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                topScrolledPx = if (available.y > 0.5f) {
                    0f
                } else {
                    (topScrolledPx - consumed.y).coerceAtLeast(0f)
                }
                return Offset.Zero
            }
        }
    }
    val topBlurEnabled = GlassTheme.resolvedTier == ResolvedGlassTier.FullRefraction &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val topBlurShader = remember(topBlurEnabled) {
        if (topBlurEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(PROGRESSIVE_TOP_EDGE_AGSL) }.getOrNull()
        } else {
            null
        }
    }
    val topVeilHeight = statusTop + GlassGeneratedTokens.Metrics.toolbarHeight + 8.dp

    GlassBackdropStage(
        modifier = modifier,
        backgroundContent = {
            Row(modifier = Modifier.fillMaxSize()) {
                if (usePersistentSidebar) {
                    AnimatedVisibility(
                        visible = sideNavExpanded,
                        enter = expandHorizontally(tween(GlassGeneratedTokens.Motion.DUR_2_MS)) + fadeIn(),
                        exit = shrinkHorizontally(tween(GlassGeneratedTokens.Motion.DUR_2_MS)) + fadeOut(),
                    ) {
                        Row(modifier = Modifier.fillMaxHeight()) {
                            navigationRail()
                            GlassDivider(vertical = true)
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .nestedScroll(topEdgeScrollConnection)
                        .graphicsLayer {
                            if (topBlurShader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                val bandPx = min(topScrolledPx, (statusTop + ProgressiveTopBlurBand).toPx())
                                renderEffect = if (bandPx < 1f) {
                                    null
                                } else {
                                    val progress = (topScrolledPx / fadeDistancePx).coerceIn(0f, 1f)
                                    topBlurShader.setFloatUniform("band", bandPx)
                                    topBlurShader.setFloatUniform("radius", ProgressiveTopBlurRadius.toPx() * progress)
                                    RenderEffect.createRuntimeShaderEffect(topBlurShader, "content").asComposeRenderEffect()
                                }
                            }
                        },
                ) {
                    content(contentPadding)
                }
            }
        },
        overlayContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = detailStartOffset),
            ) {
                GlassTopVeil(
                    modifier = Modifier.align(Alignment.TopCenter),
                    height = topVeilHeight,
                    scrollProgress = { (topScrolledPx / fadeDistancePx).coerceIn(0f, 1f) },
                )
                Box(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
                    toolbar()
                }
                if (!usePersistentSidebar) {
                    bottomDock()
                }
                overlayHost()
            }
        },
    )
}
