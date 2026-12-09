package com.glassdesign.components

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassdesign.glass.BottomBarSquircleShape
import com.glassdesign.glass.CrystalBlurEffectCache
import com.glassdesign.glass.GlassBackdropStage
import com.glassdesign.glass.LocalCrystalBackdrop
import com.glassdesign.glass.NativeBackdropBlur
import com.glassdesign.glass.SurfaceKind
import com.glassdesign.glass.crystalBackdropSource
import com.glassdesign.glass.rememberCrystalLayerBackdrop
import com.glassdesign.glass.glassCapsuleShape
import com.glassdesign.glass.glassShape
import com.glassdesign.glass.glassSurface
import com.glassdesign.glass.interactiveHighlight
import com.glassdesign.glass.liquidGlass
import com.glassdesign.glass.liquidGlassSurface
import com.glassdesign.glass.rememberLiquidPressState
import com.glassdesign.theme.GlassTheme
import com.glassdesign.theme.ResolvedGlassTier
import com.glassdesign.tokens.GlassGeneratedTokens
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
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (elevated) colors.surfaceElevated else colors.surfaceCard, shape)
            .border(0.5.dp, colors.lineSoft, shape)
            .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s5),
        content = content,
    )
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
        content = content,
    )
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
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = minHeight)
            .interactiveHighlight(state = pressState, shape = glassCapsuleShape())
            .glassSurface(
                surface = SurfaceKind.Capsule,
                backdrop = backdrop,
            )
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
    ) {
        CompositionLocalProvider(LocalToolbarCapsuleMode provides true) {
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

/**
 * Uniform frosted top bar (`GlassTopVeil` / CSS `.c-topveil`): true padded Gaussian blur
 * (`20.dp` radius with proper sample-edge padding so typography blurs smoothly without sharp
 * core + halo artifacts), neutral tint slightly grayer than background in light mode (`#F8F9FB`)
 * and slightly lighter than background in dark mode (`#222226`), and a 0.5dp bottom hairline.
 */
@Composable
fun GlassTopVeil(
    modifier: Modifier = Modifier,
    height: Dp = GlassTheme.optics.topVeilHeight,
) {
    if (height <= 0.dp) return
    val colors = GlassTheme.colors
    val tier = GlassTheme.resolvedTier
    val crystalBackdrop = LocalCrystalBackdrop.current
    val base = if (colors.isDark) Color(0xFF222226) else Color(0xFFF8F9FB)
    val canBlur = crystalBackdrop != null &&
        tier != ResolvedGlassTier.SolidFallback &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val tintAlpha = if (canBlur) {
        if (colors.isDark) 0.64f else 0.62f
    } else {
        0.94f
    }
    val veilLayer = if (canBlur) rememberGraphicsLayer() else null
    val blurCache = remember(canBlur) {
        if (canBlur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            CrystalBlurEffectCache()
        } else {
            null
        }
    }
    var selfCoords by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf<LayoutCoordinates?>(null)
    }
    val density = LocalDensity.current
    // Half-resolution Gaussian blur (8dp at 0.5x = 16dp visual equivalence at 1/4 pixel fillrate)
    val blurScale = 0.5f
    val fullBlurPx = with(density) { 16.dp.toPx() }
    val scaledBlurPx = fullBlurPx * blurScale
    val hairlineColor = colors.lineSoft

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .onGloballyPositioned { coords ->
                if (coords.isAttached) selfCoords = coords
            }
            .drawWithContent {
                if (size.width <= 1f || size.height <= 1f) return@drawWithContent
                if (canBlur && veilLayer != null && blurCache != null) {
                    val dstCoords = selfCoords
                    if (dstCoords != null && dstCoords.isAttached) {
                        val samplePadPx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            NativeBackdropBlur.padding(fullBlurPx, 0f)
                        } else {
                            0f
                        }
                        val downW = ((size.width + samplePadPx * 2f) * blurScale).roundToInt().coerceAtLeast(1)
                        val downH = ((size.height + samplePadPx * 2f) * blurScale).roundToInt().coerceAtLeast(1)
                        val drawDensity = this
                        val backdropRef = crystalBackdrop
                        val edgeFillColor = colors.wallpaperStops.firstOrNull() ?: colors.surfaceWindow
                        veilLayer.record(IntSize(downW, downH)) {
                            val prev = drawContext.density
                            drawContext.density = drawDensity
                            try {
                                drawRect(edgeFillColor)
                                drawContext.transform.scale(blurScale, blurScale, Offset.Zero)
                                with(backdropRef) {
                                    drawSourceAt(dstCoords, samplePadPx)
                                }
                            } finally {
                                drawContext.density = prev
                            }
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            veilLayer.renderEffect = blurCache.obtain(
                                blurPx = scaledBlurPx,
                                saturation = 1.22f,
                            )
                        }
                        clipRect {
                            translate(-samplePadPx, -samplePadPx) {
                                drawContext.transform.scale(1f / blurScale, 1f / blurScale, Offset.Zero)
                                drawLayer(veilLayer)
                            }
                        }
                    }
                }
                drawRect(color = base.copy(alpha = tintAlpha))
                val lineH = 0.5.dp.toPx()
                drawLine(
                    color = hairlineColor,
                    start = Offset(0f, size.height - lineH * 0.5f),
                    end = Offset(size.width, size.height - lineH * 0.5f),
                    strokeWidth = lineH,
                )
            },
    )
}

/**
 * Floating Liquid Glass crystal capsule (`SurfaceKind.Capsule` / CSS `.c-capsule`):
 * houses leading circular buttons or grouped topbar controls with real AGSL refraction,
 * specular bevel, subtle chromatic rim highlights, and clean touch feedback.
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
    val crystalBackdrop = LocalCrystalBackdrop.current
    val optics = GlassTheme.optics.opticsFor(SurfaceKind.Capsule)
    val pressState = rememberLiquidPressState()
    val shape: Shape = if (circle) {
        CircleShape
    } else {
        remember { BottomBarSquircleShape(CornerSize(50), smoothing = 0.6f) }
    }
    val tint = if (crystalBackdrop != null) {
        // 统一从 GlassTheme.colors.glassRgb 语义令牌派生涂层，不再硬编码字面色值
        colors.glassRgb.copy(alpha = if (isDark) 0.34f else 0.40f)
    } else {
        colors.surfaceControlSolid.copy(alpha = 0.90f)
    }
    val glassMod = if (crystalBackdrop != null) {
        Modifier.liquidGlass(
            backdrop = crystalBackdrop,
            shape = shape,
            blurRadius = 4.dp,
            refractionHeight = maxOf(12f, optics.band.toFloat()).dp,
            refractionAmount = maxOf(12f, optics.amount.toFloat()).dp,
            tint = tint,
            vibrancySaturation = 1.35f,
            highlightAlpha = if (isDark) 0.92f else 1.0f,
            drawShadow = false,
            depthEffect = 0.24f,
            chromaticAberration = optics.dispersion.toFloat().coerceIn(0.18f, 0.34f),
            innerGlowAlpha = 0.90f,
        )
    } else {
        Modifier.liquidGlassSurface(
            shape = shape,
            tint = tint,
            highlightAlpha = if (isDark) 0.88f else 0.98f,
        )
    }

    Row(
        modifier = modifier
            .then(if (circle) Modifier.size(height) else Modifier.height(height))
            .shadow(
                elevation = 8.dp,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = if (isDark) 0.20f else 0.12f),
                spotColor = Color.Black.copy(alpha = if (isDark) 0.26f else 0.16f),
            )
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
    navigationAction: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = GlassTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (applyStatusBarInsets) Modifier.statusBarsPadding() else Modifier)
            .height(GlassGeneratedTokens.Metrics.toolbarHeight + 8.dp)
            .padding(horizontal = GlassGeneratedTokens.Spacing.s6),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s5),
    ) {
        if (navigationAction != null) {
            GlassFloatingCapsule(circle = true) {
                navigationAction()
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = title,
                color = colors.textGlass1,
                fontSize = GlassGeneratedTokens.Typography.fs17,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = colors.textGlass3,
                    fontSize = GlassGeneratedTokens.Typography.fs11,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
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
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    content(contentPadding)
                }
            }
        },
        overlayContent = {
            val topVeilBackdrop = rememberCrystalLayerBackdrop()
            val recordTopVeil = GlassTheme.resolvedTier != ResolvedGlassTier.SolidFallback &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = detailStartOffset),
            ) {
                GlassTopVeil(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .crystalBackdropSource(topVeilBackdrop, enabled = recordTopVeil),
                    height = statusTop + GlassGeneratedTokens.Metrics.toolbarHeight + 8.dp,
                )
                CompositionLocalProvider(
                    LocalCrystalBackdrop provides if (recordTopVeil) topVeilBackdrop else LocalCrystalBackdrop.current,
                ) {
                    Box(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
                        toolbar()
                    }
                }
                if (!usePersistentSidebar) {
                    bottomDock()
                }
                overlayHost()
            }
        },
    )
}
