package com.glassdesign.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * B+A 融合液态弹簧参数（与 Web / macOS 严格对齐：mass=1, stiffness=315, ζ=0.85）。
 */
object GlassMorphSpring {
    const val STIFFNESS: Float = 315f
    const val DAMPING_RATIO: Float = 0.85f

    fun spec() = spring<Float>(
        dampingRatio = DAMPING_RATIO,
        stiffness = STIFFNESS,
    )
}

@Stable
class GlassMorphSheetState(
    initialOpen: Boolean,
    private val scope: CoroutineScope,
) {
    val anim = Animatable(if (initialOpen) 1f else 0f)
    var isOpen by mutableStateOf(initialOpen)
        private set
    var isDragging by mutableStateOf(false)
        private set

    val progress: Float get() = anim.value

    fun open(initialVelocity: Float = 0f) {
        isOpen = true
        scope.launch {
            anim.animateTo(1f, animationSpec = GlassMorphSpring.spec(), initialVelocity = initialVelocity)
        }
    }

    fun close(initialVelocity: Float = 0f) {
        isOpen = false
        scope.launch {
            anim.animateTo(0f, animationSpec = GlassMorphSpring.spec(), initialVelocity = initialVelocity)
        }
    }

    fun toggle() {
        if (isOpen) close() else open()
    }

    fun onDragStart() {
        isDragging = true
        scope.launch { anim.stop() }
    }

    fun onDragDelta(deltaPx: Float, containerHeightPx: Float) {
        val travel = (containerHeightPx * 0.72f).coerceAtLeast(320f)
        val raw = anim.value - deltaPx / travel
        val rubber = when {
            raw > 1f -> 1f + ((raw - 1f) * 0.14f).coerceAtMost(0.08f)
            raw < 0f -> (raw * 0.14f).coerceAtLeast(-0.08f)
            else -> raw
        }
        scope.launch { anim.snapTo(rubber) }
    }

    fun onDragEnd(velocityPxPerSec: Float, containerHeightPx: Float) {
        isDragging = false
        val travel = (containerHeightPx * 0.72f).coerceAtLeast(320f)
        val velProgress = (-velocityPxPerSec / travel).coerceIn(-6f, 6f)
        val shouldOpen = when {
            velProgress > 1.15f -> true
            velProgress < -1.15f -> false
            else -> anim.value > 0.42f
        }
        if (shouldOpen) open(velProgress) else close(velProgress)
    }
}

@Composable
fun rememberGlassMorphSheetState(initialOpen: Boolean = false): GlassMorphSheetState {
    val scope = rememberCoroutineScope()
    return remember(scope) { GlassMorphSheetState(initialOpen = initialOpen, scope = scope) }
}

private fun glassMorphSmoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private class GlassMorphContainerShape(
    private val progress: Float,
    private val sourceRect: Rect?,
    private val startCornerPx: Float,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val p = progress.coerceIn(0f, 1f)
        val src = sourceRect ?: Rect(
            left = size.width * 0.05f,
            top = (size.height - 180f).coerceAtLeast(0f),
            right = size.width * 0.95f,
            bottom = (size.height - 32f).coerceAtLeast(0f),
        )
        val left = src.left * (1f - p)
        val top = src.top * (1f - p)
        val right = src.right + (size.width - src.right) * p
        val bottom = src.bottom + (size.height - src.bottom) * p
        val radius = (startCornerPx * (1f - p)).coerceAtLeast(0f)
        return Outline.Rounded(
            RoundRect(
                left = left,
                top = top,
                right = right.coerceAtLeast(left + 1f),
                bottom = bottom.coerceAtLeast(top + 1f),
                cornerRadius = CornerRadius(radius, radius),
            ),
        )
    }
}

/**
 * 液态弹簧胶囊到全屏抽拉容器（GlassMorphSheet）。
 *
 * 自动采集 `anchorContent` 在根坐标系中的精确位置与圆角，通过 B+A 液态弹簧形变展开至全屏；
 * 支持底层壳体景深微缩、锚点胶囊提前淡出与归位缓冲微弹，以及内容区交错淡入。
 */
@Composable
fun GlassMorphSheet(
    state: GlassMorphSheetState,
    modifier: Modifier = Modifier,
    anchorAlignment: Alignment = Alignment.BottomCenter,
    enableAnchorDrag: Boolean = true,
    enableSheetDrag: Boolean = true,
    baseContent: @Composable BoxScope.() -> Unit,
    anchorContent: @Composable BoxScope.() -> Unit,
    sheetContent: @Composable BoxScope.(revealAlpha: Float, revealProgress: Float) -> Unit,
) {
    val density = LocalDensity.current
    var rootHeightPx by remember { mutableStateOf(1920f) }
    var anchorRect by remember { mutableStateOf<Rect?>(null) }

    BackHandler(enabled = state.isOpen) {
        state.close()
    }

    LaunchedEffect(state.isOpen) {
        if (!state.isDragging) {
            val target = if (state.isOpen) 1f else 0f
            if (kotlin.math.abs(state.progress - target) > 0.001f) {
                state.anim.animateTo(target, animationSpec = GlassMorphSpring.spec())
            }
        }
    }

    val p = state.progress
    val pc = p.coerceIn(0f, 1f)
    val anchorAlpha = 1f - glassMorphSmoothstep(0f, 0.22f, pc)
    val cushion = (-p).coerceIn(0f, 0.08f)
    val shellAlpha = glassMorphSmoothstep(0f, 0.14f, pc)
    val revealT = glassMorphSmoothstep(0.18f, 0.74f, pc)
    val overshootScale = 1f + (p - 1f).coerceAtLeast(0f) * 0.14f

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                rootHeightPx = coords.size.height.toFloat().coerceAtLeast(320f)
            },
    ) {
        // Layer 1: 底层页面（景深微缩 + 圆角 + 暗幕）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val scale = 1f - 0.065f * pc
                    scaleX = scale
                    scaleY = scale
                    shape = RoundedCornerShape(22.dp * pc)
                    clip = pc > 0.001f
                },
        ) {
            baseContent()
            if (pc > 0.001f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.42f * pc)),
                )
            }
        }

        // Layer 2: 浮动锚点胶囊（采集精确矩形 + 提前淡出 + 归位缓冲微弹 + 上拉手势）
        if (anchorAlpha > 0.005f) {
            Box(
                modifier = Modifier
                    .align(anchorAlignment)
                    .onGloballyPositioned { coords ->
                        anchorRect = coords.boundsInRoot()
                    }
                    .graphicsLayer {
                        alpha = anchorAlpha
                        scaleX = 1f + cushion * 0.45f
                        scaleY = 1f + cushion * 0.90f
                        translationY = -with(density) { 10.dp.toPx() } * pc
                    }
                    .then(
                        if (enableAnchorDrag && !state.isOpen) {
                            Modifier.pointerInput(rootHeightPx) {
                                val tracker = VelocityTracker()
                                detectVerticalDragGestures(
                                    onDragStart = {
                                        tracker.resetTracking()
                                        state.onDragStart()
                                    },
                                    onVerticalDrag = { change, dragAmount ->
                                        change.consume()
                                        tracker.addPosition(change.uptimeMillis, change.position)
                                        state.onDragDelta(dragAmount, rootHeightPx)
                                    },
                                    onDragEnd = {
                                        val velY = tracker.calculateVelocity().y
                                        state.onDragEnd(velY, rootHeightPx)
                                    },
                                    onDragCancel = {
                                        state.onDragEnd(0f, rootHeightPx)
                                    },
                                )
                            }
                        } else {
                            Modifier
                        },
                    ),
                content = anchorContent,
            )
        }

        // Layer 3: 形变展开的全屏层
        if (state.isOpen || state.isDragging || pc > 0.002f) {
            val startCornerPx = anchorRect?.let { (it.height * 0.5f).coerceIn(24f, 96f) }
                ?: with(density) { 28.dp.toPx() }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = shellAlpha
                        scaleX = overshootScale
                        scaleY = overshootScale
                    }
                    .clip(GlassMorphContainerShape(pc, anchorRect, startCornerPx))
                    .then(
                        if (enableSheetDrag && state.isOpen) {
                            Modifier.pointerInput(rootHeightPx) {
                                val tracker = VelocityTracker()
                                detectVerticalDragGestures(
                                    onDragStart = {
                                        tracker.resetTracking()
                                        state.onDragStart()
                                    },
                                    onVerticalDrag = { change, dragAmount ->
                                        change.consume()
                                        tracker.addPosition(change.uptimeMillis, change.position)
                                        state.onDragDelta(dragAmount, rootHeightPx)
                                    },
                                    onDragEnd = {
                                        val velY = tracker.calculateVelocity().y
                                        state.onDragEnd(velY, rootHeightPx)
                                    },
                                    onDragCancel = {
                                        state.onDragEnd(0f, rootHeightPx)
                                    },
                                )
                            }
                        } else {
                            Modifier
                        },
                    ),
            ) {
                sheetContent(revealT, revealT)
            }
        }
    }
}
