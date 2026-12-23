package com.glassdesign.glass

import android.content.Context
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint as AndroidPaint
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.util.LruCache
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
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
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassdesign.icons.GlassIcon
import com.glassdesign.theme.GlassTheme
import com.glassdesign.theme.ResolvedGlassTier
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Dual-pass backdrop abstraction inspired by Aria's LiquidTab architecture, supporting single-layer
 * ([CrystalLayerBackdrop]) and composited foreground+background layers ([CombinedCrystalBackdrop])
 * for lifted crystal pill refraction & dispersion.
 */
interface CrystalBackdrop {
    fun DrawScope.drawSourceAt(dstCoords: LayoutCoordinates, paddingPx: Float)
}

@Stable
class CrystalLayerBackdrop internal constructor(
    val graphicsLayer: GraphicsLayer,
) : CrystalBackdrop {
    internal var layerCoordinates: LayoutCoordinates? by mutableStateOf(null)
    internal var isRecording: Boolean = false

    /** Software bitmap snapshot of backdrop content for Paint+BitmapShader AppleGlass glass.
     * All bookkeeping fields are plain non-State `var`s: never written as Compose snapshot state
     * during draw, so capture can never trigger recomposition/draw self-loops or block idle.
     */
    internal var bitmapSnapshot: android.graphics.Bitmap? = null
    internal var bitmapOriginInRoot: Offset = Offset.Zero
    internal var lastBitmapCaptureNs: Long = 0L
    internal var isCapturingBitmap: Boolean = false

    override fun DrawScope.drawSourceAt(dstCoords: LayoutCoordinates, paddingPx: Float) {
        if (isRecording) return
        val srcCoords = layerCoordinates ?: return
        if (!srcCoords.isAttached || !dstCoords.isAttached) return
        val offset = try {
            srcCoords.localPositionOf(dstCoords, Offset.Zero)
        } catch (_: Exception) {
            Offset.Zero
        }
        translate(-offset.x + paddingPx, -offset.y + paddingPx) {
            drawLayer(graphicsLayer)
        }
    }
}

@Stable
class CombinedCrystalBackdrop(
    private val first: CrystalBackdrop,
    private val second: CrystalBackdrop,
) : CrystalBackdrop {
    override fun DrawScope.drawSourceAt(dstCoords: LayoutCoordinates, paddingPx: Float) {
        with(first) { drawSourceAt(dstCoords, paddingPx) }
        with(second) { drawSourceAt(dstCoords, paddingPx) }
    }
}

@Composable
fun rememberCrystalLayerBackdrop(): CrystalLayerBackdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { CrystalLayerBackdrop(layer) }
}

val LocalCrystalBackdrop = compositionLocalOf<CrystalLayerBackdrop?> { null }
val LocalDeviceTilt = compositionLocalOf<State<DeviceTiltState>?> { null }

/**
 * Records this subtree into [backdrop] while also drawing it normally.
 * When [enabled] is false (e.g., `SolidFallback` tier), skips offscreen layer recording.
 */
fun Modifier.crystalBackdropSource(
    backdrop: CrystalLayerBackdrop,
    enabled: Boolean = true,
    staticKey: Any? = null,
): Modifier =
    if (!enabled) {
        this
    } else if (staticKey != null) {
        composed {
            var lastRecordedSize by remember(backdrop) { mutableStateOf(IntSize.Zero) }
            var lastRecordedKey by remember(backdrop) { mutableStateOf<Any?>(null) }
            this
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        backdrop.layerCoordinates = coords
                    }
                }
                .drawWithContent {
                    val intSize = IntSize(
                        width = size.width.roundToInt().coerceAtLeast(1),
                        height = size.height.roundToInt().coerceAtLeast(1),
                    )
                    if (lastRecordedSize != intSize || lastRecordedKey != staticKey) {
                        val density = this
                        backdrop.isRecording = true
                        try {
                            backdrop.graphicsLayer.record(intSize) {
                                val prevDensity = drawContext.density
                                drawContext.density = density
                                try {
                                    this@drawWithContent.drawContent()
                                } finally {
                                    drawContext.density = prevDensity
                                }
                            }
                            lastRecordedSize = intSize
                            lastRecordedKey = staticKey
                        } finally {
                            backdrop.isRecording = false
                        }
                    }
                    drawLayer(backdrop.graphicsLayer)
                    captureCrystalBitmapSnapshot(backdrop, intSize)
                }
        }
    } else {
        this
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    backdrop.layerCoordinates = coords
                }
            }
            .drawWithContent {
                val intSize = IntSize(
                    width = size.width.roundToInt().coerceAtLeast(1),
                    height = size.height.roundToInt().coerceAtLeast(1),
                )
                val density = this
                backdrop.isRecording = true
                try {
                    backdrop.graphicsLayer.record(intSize) {
                        val prevDensity = drawContext.density
                        drawContext.density = density
                        try {
                            this@drawWithContent.drawContent()
                        } finally {
                            drawContext.density = prevDensity
                        }
                    }
                } finally {
                    backdrop.isRecording = false
                }
                drawLayer(backdrop.graphicsLayer)
                captureCrystalBitmapSnapshot(backdrop, intSize)
            }
    }

/**
 * Synchronously renders the live backdrop subtree into a reusable software Bitmap while on the
 * draw pass (swapping only `drawContext.canvas`, which `ContentDrawScope.drawContent` reads live).
 * Used by AppleGlass Paint+RuntimeShader path (no RenderEffect layer required). Throttled to ~30Hz.
 */
private fun androidx.compose.ui.graphics.drawscope.ContentDrawScope.captureCrystalBitmapSnapshot(
    backdrop: CrystalLayerBackdrop,
    intSize: IntSize,
) {
    if (intSize.width <= 1 || intSize.height <= 1) return
    // Hard re-entrancy guard using plain non-State flag.
    if (backdrop.isCapturingBitmap) return
    val now = System.nanoTime()
    val existing = backdrop.bitmapSnapshot
    val sizeMismatch = existing == null || existing.width != intSize.width || existing.height != intSize.height
    if (!sizeMismatch && now - backdrop.lastBitmapCaptureNs < 80_000_000L) return

    backdrop.isCapturingBitmap = true
    try {
        val bmp = if (!sizeMismatch && existing != null) {
            existing
        } else {
            android.graphics.Bitmap.createBitmap(
                intSize.width,
                intSize.height,
                android.graphics.Bitmap.Config.ARGB_8888,
            ).also { backdrop.bitmapSnapshot = it }
        }
        val origin = backdrop.layerCoordinates?.positionInRoot() ?: Offset.Zero
        val nativeCanvas = android.graphics.Canvas(bmp)
        nativeCanvas.drawColor(android.graphics.Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
        val composeCanvas = androidx.compose.ui.graphics.Canvas(nativeCanvas)
        val prevCanvas = drawContext.canvas
        val prevSize = drawContext.size
        val prevDensity = drawContext.density
        try {
            drawContext.canvas = composeCanvas
            drawContext.size = Size(intSize.width.toFloat(), intSize.height.toFloat())
            drawContent()
        } finally {
            drawContext.canvas = prevCanvas
            drawContext.size = prevSize
            drawContext.density = prevDensity
        }
        backdrop.bitmapOriginInRoot = origin
        backdrop.lastBitmapCaptureNs = now
    } catch (t: Throwable) {
        // Record plain non-State timestamp to avoid retry storms; never write snapshot state.
        backdrop.lastBitmapCaptureNs = now
        if (now - lastBitmapWarnNs > 2_000_000_000L) {
            lastBitmapWarnNs = now
            android.util.Log.w("CrystalBackdrop", "Bitmap snapshot capture failed: ${t.stackTraceToString()}")
        }
    } finally {
        backdrop.isCapturingBitmap = false
    }
}

private var lastBitmapWarnNs: Long = 0L

/**
 * Records this subtree into [backdrop] without drawing it directly on screen.
 * Skips offscreen recording when [enabled] returns false (e.g., resting state).
 */
fun Modifier.recordCrystalBackdropOnly(
    backdrop: CrystalLayerBackdrop,
    enabled: () -> Boolean = { true },
    onRecordRead: DrawScope.() -> Unit = {},
): Modifier =
    this
        .onGloballyPositioned { coords ->
            if (coords.isAttached) {
                backdrop.layerCoordinates = coords
            }
        }
        .drawWithContent {
            onRecordRead()
            if (!enabled()) return@drawWithContent
            val intSize = IntSize(
                width = size.width.roundToInt().coerceAtLeast(1),
                height = size.height.roundToInt().coerceAtLeast(1),
            )
            val density = this
            backdrop.isRecording = true
            try {
                backdrop.graphicsLayer.record(intSize) {
                    val prevDensity = drawContext.density
                    drawContext.density = density
                    try {
                        this@drawWithContent.drawContent()
                    } finally {
                        drawContext.density = prevDensity
                    }
                }
            } finally {
                backdrop.isRecording = false
            }
        }

/**
 * Continuous LiquidTab / MIUIX squircle path producing smooth optical corner transitions
 * with optional independent per-corner radii.
 *
 * GlassDesign pure-circle invariant: any 1:1 full-radius shape (e.g. collapsed collapsible
 * capsule, circular icon button, circular orb) MUST render as a mathematically pure circle
 * rather than a superellipse. Morphing pills smoothly fade squircle smoothing to 0 as their
 * aspect ratio approaches 1:1 so collapse/expand transitions remain seamless.
 */
fun Path.addBottomBarSquircle(
    width: Float,
    height: Float,
    topLeftRadius: Float,
    topRightRadius: Float,
    bottomRightRadius: Float,
    bottomLeftRadius: Float,
    smoothing: Float = 0.6f,
    offsetX: Float = 0f,
    offsetY: Float = 0f,
) {
    if (width <= 0f || height <= 0f) return
    val maxR = min(width, height) * 0.5f
    val allFullRadius =
        maxR > 0f &&
            topLeftRadius >= maxR - 0.5f &&
            topRightRadius >= maxR - 0.5f &&
            bottomRightRadius >= maxR - 0.5f &&
            bottomLeftRadius >= maxR - 0.5f

    // Unified full-radius capsule curve: single four-arc internally tangent droplet algorithm for
    // both 1:1 circles (exact pure circle from four coincident-center quarter arcs) and capsules.
    if (allFullRadius) {
        addGlassDroplet(width = width, height = height, offsetX = offsetX, offsetY = offsetY)
        return
    }

    // 胶囊收缩为正圆的过渡区间（aspectRatio ∈ [1.0, 1.35]）平滑衰减超椭圆曲率，避免形态跳变
    val rawStrength = smoothing.coerceIn(0f, 1f)
    val strength = if (allFullRadius) {
        val minDim = min(width, height).coerceAtLeast(1f)
        val aspectRatio = max(width, height) / minDim
        val morphFactor = ((aspectRatio - 1f) / 0.35f).coerceIn(0f, 1f)
        rawStrength * morphFactor
    } else {
        rawStrength
    }

    val factor = 1f + 0.2f * strength
    // 标准 90° 圆弧的三次贝塞尔控制点比例为 1 - 4/3 * (sqrt(2) - 1) ≈ 0.447715
    val controlRatio = 0.447715f - 0.181715f * strength

    val tl = (topLeftRadius * factor).coerceIn(0f, maxR)
    val tr = (topRightRadius * factor).coerceIn(0f, maxR)
    val br = (bottomRightRadius * factor).coerceIn(0f, maxR)
    val bl = (bottomLeftRadius * factor).coerceIn(0f, maxR)

    if (tl <= 0f && tr <= 0f && br <= 0f && bl <= 0f) {
        addRect(Rect(offsetX, offsetY, offsetX + width, offsetY + height))
        return
    }

    val tlCtrl = tl * controlRatio
    val trCtrl = tr * controlRatio
    val brCtrl = br * controlRatio
    val blCtrl = bl * controlRatio

    // 长条胶囊：在平滑轨道（strength > 0）时绘制四段圆弧 G1 严格相切的全边流线型微拱（1.8% 短边），
    // 避免局部中段单独鼓起或肩部折角。
    if (allFullRadius && strength > 0.01f) {
        val minDim = min(width, height).coerceAtLeast(1f)
        val aspectRatio = max(width, height) / minDim
        val dropletFactor = ((aspectRatio - 1.15f) / 0.85f).coerceIn(0f, 1f)
        val peak = minDim * 0.018f * dropletFactor
        if (peak > 0.05f) {
            val halfMinor = minDim * 0.5f
            val endR = (halfMinor - peak).coerceAtLeast(1f)
            val midX = offsetX + width * 0.5f
            val midY = offsetY + height * 0.5f
            if (width >= height) {
                val leftCx = offsetX + endR
                val rightCx = offsetX + width - endR
                val halfSpan = (rightCx - leftCx) * 0.5f
                if (halfSpan > 1f) {
                    val rArc = (halfSpan * halfSpan + halfMinor * halfMinor - endR * endR) / (2f * (halfMinor - endR))
                    val alphaDeg = (asin((halfSpan / max(rArc - endR, 0.001f)).coerceIn(0f, 0.999f)) * 180.0 / PI).toFloat()
                    arcTo(Rect(midX - rArc, offsetY, midX + rArc, offsetY + 2f * rArc), -90f - alphaDeg, 2f * alphaDeg, true)
                    arcTo(Rect(rightCx - endR, midY - endR, rightCx + endR, midY + endR), -90f + alphaDeg, 180f - 2f * alphaDeg, false)
                    arcTo(Rect(midX - rArc, offsetY + height - 2f * rArc, midX + rArc, offsetY + height), 90f - alphaDeg, 2f * alphaDeg, false)
                    arcTo(Rect(leftCx - endR, midY - endR, leftCx + endR, midY + endR), 90f + alphaDeg, 180f - 2f * alphaDeg, false)
                    close()
                    return
                }
            } else {
                val topCy = offsetY + endR
                val botCy = offsetY + height - endR
                val halfSpan = (botCy - topCy) * 0.5f
                if (halfSpan > 1f) {
                    val rArc = (halfSpan * halfSpan + halfMinor * halfMinor - endR * endR) / (2f * (halfMinor - endR))
                    val alphaDeg = (asin((halfSpan / max(rArc - endR, 0.001f)).coerceIn(0f, 0.999f)) * 180.0 / PI).toFloat()
                    arcTo(Rect(offsetX + width - 2f * rArc, midY - rArc, offsetX + width, midY + rArc), -alphaDeg, 2f * alphaDeg, true)
                    arcTo(Rect(midX - endR, botCy - endR, midX + endR, botCy + endR), alphaDeg, 180f - 2f * alphaDeg, false)
                    arcTo(Rect(offsetX, midY - rArc, offsetX + 2f * rArc, midY + rArc), 180f - alphaDeg, 2f * alphaDeg, false)
                    arcTo(Rect(midX - endR, topCy - endR, midX + endR, topCy + endR), 180f + alphaDeg, 180f - 2f * alphaDeg, false)
                    close()
                    return
                }
            }
        }
    }

    moveTo(offsetX + tl, offsetY)
    lineTo(offsetX + width - tr, offsetY)
    if (tr > 0f) {
        cubicTo(
            offsetX + width - trCtrl, offsetY,
            offsetX + width, offsetY + trCtrl,
            offsetX + width, offsetY + tr,
        )
    }
    lineTo(offsetX + width, offsetY + height - br)
    if (br > 0f) {
        cubicTo(
            offsetX + width, offsetY + height - brCtrl,
            offsetX + width - brCtrl, offsetY + height,
            offsetX + width - br, offsetY + height,
        )
    }
    lineTo(offsetX + bl, offsetY + height)
    if (bl > 0f) {
        cubicTo(
            offsetX + blCtrl, offsetY + height,
            offsetX, offsetY + height - blCtrl,
            offsetX, offsetY + height - bl,
        )
    }
    lineTo(offsetX, offsetY + tl)
    if (tl > 0f) {
        cubicTo(
            offsetX, offsetY + tlCtrl,
            offsetX + tlCtrl, offsetY,
            offsetX + tl, offsetY,
        )
    }
    close()
}

fun Path.addBottomBarSquircle(
    width: Float,
    height: Float,
    radius: Float,
    smoothing: Float = 0.6f,
    offsetX: Float = 0f,
    offsetY: Float = 0f,
) {
    addBottomBarSquircle(
        width = width,
        height = height,
        topLeftRadius = radius,
        topRightRadius = radius,
        bottomRightRadius = radius,
        bottomLeftRadius = radius,
        smoothing = smoothing,
        offsetX = offsetX,
        offsetY = offsetY,
    )
}

class BottomBarSquircleShape(
    topStart: CornerSize,
    topEnd: CornerSize,
    bottomEnd: CornerSize,
    bottomStart: CornerSize,
    private val smoothing: Float = 0.6f,
) : CornerBasedShape(
    topStart = topStart,
    topEnd = topEnd,
    bottomEnd = bottomEnd,
    bottomStart = bottomStart,
) {
    constructor(corner: CornerSize, smoothing: Float = 0.6f) : this(
        topStart = corner,
        topEnd = corner,
        bottomEnd = corner,
        bottomStart = corner,
        smoothing = smoothing,
    )

    override fun createOutline(
        size: Size,
        topStart: Float,
        topEnd: Float,
        bottomEnd: Float,
        bottomStart: Float,
        layoutDirection: LayoutDirection,
    ): Outline {
        val maxR = min(size.width, size.height) * 0.5f
        val allFullRadius =
            maxR > 0f &&
                topStart >= maxR - 0.5f &&
                topEnd >= maxR - 0.5f &&
                bottomEnd >= maxR - 0.5f &&
                bottomStart >= maxR - 0.5f
        // Full-radius capsule branch delegates to the single droplet four-arc algorithm (including
        // 1:1 exact circles). Partial-radius rounded rectangles keep their squircle corners below.
        if (allFullRadius) {
            return Outline.Generic(
                Path().apply { addGlassDroplet(size.width, size.height) },
            )
        }
        return Outline.Generic(
            Path().apply {
                val isLtr = layoutDirection == LayoutDirection.Ltr
                addBottomBarSquircle(
                    width = size.width,
                    height = size.height,
                    topLeftRadius = if (isLtr) topStart else topEnd,
                    topRightRadius = if (isLtr) topEnd else topStart,
                    bottomRightRadius = if (isLtr) bottomEnd else bottomStart,
                    bottomLeftRadius = if (isLtr) bottomStart else bottomEnd,
                    smoothing = smoothing,
                )
            },
        )
    }

    override fun copy(
        topStart: CornerSize,
        topEnd: CornerSize,
        bottomEnd: CornerSize,
        bottomStart: CornerSize,
    ): CornerBasedShape = BottomBarSquircleShape(topStart, topEnd, bottomEnd, bottomStart, smoothing)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BottomBarSquircleShape) return false
        return topStart == other.topStart &&
            topEnd == other.topEnd &&
            bottomEnd == other.bottomEnd &&
            bottomStart == other.bottomStart &&
            smoothing == other.smoothing
    }

    override fun hashCode(): Int {
        var result = topStart.hashCode()
        result = 31 * result + topEnd.hashCode()
        result = 31 * result + bottomEnd.hashCode()
        result = 31 * result + bottomStart.hashCode()
        result = 31 * result + smoothing.hashCode()
        return result
    }
}

@Immutable
data class DeviceTiltState(
    val gravityX: Float = 0f,
    val gravityY: Float = -1f,
)

private const val GRAVITY_DIR_THRESHOLD_SQ = 0.0025f

@Composable
fun rememberDeviceTilt(enabled: Boolean = true): State<DeviceTiltState> {
    // Reuse the single stage-level sensor listener when available so N glass surfaces
    // do not register N separate SensorEventListeners.
    val shared = LocalDeviceTilt.current
    if (shared != null) return shared
    return rememberStandaloneDeviceTilt(enabled = enabled)
}

@Composable
internal fun rememberStandaloneDeviceTilt(enabled: Boolean = true): State<DeviceTiltState> {
    val context = LocalContext.current
    val state = remember { mutableStateOf(DeviceTiltState()) }

    DisposableEffect(context, enabled) {
        if (!enabled) {
            onDispose { }
        } else {
            val sm = runCatching {
                context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            }.getOrNull()
            val gravitySensor = sm?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            val accelSensor = if (gravitySensor == null) sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) else null
            val activeSensor = gravitySensor ?: accelSensor
            if (sm == null || activeSensor == null) {
                onDispose { }
            } else {
                var fx = 0f
                var fy = -1f
                var initialized = false
                val listener = object : SensorEventListener {
                    override fun onSensorChanged(event: SensorEvent) {
                        val rawX = -event.values[0] / 9.81f
                        val rawY = event.values[1] / 9.81f
                        if (!initialized) {
                            fx = rawX
                            fy = rawY
                            initialized = true
                        } else {
                            fx = fx * 0.88f + rawX * 0.12f
                            fy = fy * 0.88f + rawY * 0.12f
                        }
                        val next = DeviceTiltState(fx.coerceIn(-1.5f, 1.5f), fy.coerceIn(-1.5f, 1.5f))
                        if (abs(next.gravityX - state.value.gravityX) > 0.028f ||
                            abs(next.gravityY - state.value.gravityY) > 0.028f
                        ) {
                            state.value = next
                        }
                    }

                    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
                }
                sm.registerListener(listener, activeSensor, SensorManager.SENSOR_DELAY_UI)
                onDispose {
                    sm.unregisterListener(listener)
                }
            }
        }
    }
    return state
}

internal fun computeGravityLightDirection(
    tilt: DeviceTiltState,
    extraDegrees: Float = 0f,
): Offset {
    val gx = tilt.gravityX
    val gy = tilt.gravityY
    val gMagSq = gx * gx + gy * gy
    val (lx0, ly0) = if (gMagSq > GRAVITY_DIR_THRESHOLD_SQ) {
        val invMag = 1f / sqrt(gMagSq)
        (gx * invMag) to (gy * invMag)
    } else {
        0f to -1f
    }
    val rad = extraDegrees * PI / 180.0
    val c = cos(rad).toFloat()
    val s = sin(rad).toFloat()
    return Offset(
        x = c * lx0 - s * ly0,
        y = s * lx0 + c * ly0,
    )
}

/**
 * Returns a top-anchored vertical highlight unit vector `(tx, -ty)` with subtle horizontal sway
 * from device tilt so specular highlights always sit cleanly on the top and bottom edges
 * rather than slanting diagonally.
 */
internal fun computeVerticalHighlightDirection(tilt: DeviceTiltState): Offset {
    val swayX = (tilt.gravityX * 0.18f).coerceIn(-0.22f, 0.22f)
    val baseY = -1f
    val invLen = 1f / sqrt(swayX * swayX + baseY * baseY)
    return Offset(swayX * invLen, baseY * invLen)
}

@RequiresApi(Build.VERSION_CODES.S)
internal object NativeBackdropBlur {
    private data class Key(val radiusTenths: Int, val satHundredths: Int)
    private val effects = LruCache<Key, RenderEffect>(24)

    @Synchronized
    fun effect(radiusPx: Float, saturation: Float = 1.5f): RenderEffect {
        val safeRadius = if (radiusPx.isFinite()) radiusPx.coerceAtLeast(0f) else 0f
        val safeSat = if (saturation.isFinite()) saturation.coerceIn(0f, 3f) else 1.5f
        val key = Key((safeRadius * 10f).roundToInt(), (safeSat * 100f).roundToInt())
        effects.get(key)?.let { return it }

        val color = RenderEffect.createColorFilterEffect(
            ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(safeSat) }),
        )
        val result = if (safeRadius > 0.25f) {
            RenderEffect.createBlurEffect(
                safeRadius,
                safeRadius,
                color,
                Shader.TileMode.CLAMP,
            )
        } else {
            color
        }
        effects.put(key, result)
        return result
    }

    fun padding(radiusPx: Float, minimumPx: Float): Float {
        val safeRadius = radiusPx.coerceAtLeast(0f)
        val blurPad = if (safeRadius <= 8f) ceil(safeRadius * 1.5f) else ceil(safeRadius * 1.6f)
        return max(minimumPx, blurPad)
    }
}

private const val ROUNDED_RECT_SDF_AGSL = """
float radiusAt(float2 centeredCoord, float4 radii) {
    if (centeredCoord.x >= 0.0) {
        if (centeredCoord.y <= 0.0) return radii.y;
        else return radii.z;
    } else {
        if (centeredCoord.y <= 0.0) return radii.x;
        else return radii.w;
    }
}

float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    float outside = length(max(cornerCoord, 0.0)) - radius;
    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
    return outside + inside;
}

float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
        float2 m = max(cornerCoord, 0.0);
        float len = length(m);
        return len > 0.0001 ? sign(coord) * (m / len) : float2(0.0);
    } else {
        float gradX = step(cornerCoord.y, cornerCoord.x);
        return sign(coord) * float2(gradX, 1.0 - gradX);
    }
}

float circleMap(float x) {
    return 1.0 - sqrt(max(0.0, 1.0 - x * x));
}
"""

private const val LENS_AGSL = """
uniform shader content;
uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float depthEffect;

$ROUNDED_RECT_SDF_AGSL

half4 main(float2 coord) {
    float2 halfSize = max(size * 0.5, float2(1.0));
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = min(radiusAt(centeredCoord, cornerRadii), min(halfSize.x, halfSize.y));
    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    if (-sd >= refractionHeight) return content.eval(coord);
    sd = min(sd, 0.0);
    float d = circleMap(clamp(1.0 - (-sd / max(refractionHeight, 1.0)), 0.0, 1.0)) * refractionAmount;
    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 safeCentered = length(centeredCoord) > 0.001 ? normalize(centeredCoord) : float2(0.0);
    float2 gradDir = gradSdRoundedRect(centeredCoord, halfSize, gradRadius) + depthEffect * safeCentered;
    float gradLen = length(gradDir);
    float2 grad = gradLen > 0.001 ? (gradDir / gradLen) : float2(0.0);
    return content.eval(coord + d * grad);
}
"""

private const val DISPERSION_LENS_AGSL = """
uniform shader content;
uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float depthEffect;
uniform float chromaticAberration;

$ROUNDED_RECT_SDF_AGSL

half4 main(float2 coord) {
    float2 halfSize = max(size * 0.5, float2(1.0));
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = min(radiusAt(centeredCoord, cornerRadii), min(halfSize.x, halfSize.y));
    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    if (-sd >= refractionHeight) return content.eval(coord);
    sd = min(sd, 0.0);
    float d = circleMap(clamp(1.0 - (-sd / max(refractionHeight, 1.0)), 0.0, 1.0)) * refractionAmount;
    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 safeCentered = length(centeredCoord) > 0.001 ? normalize(centeredCoord) : float2(0.0);
    float2 gradDir = gradSdRoundedRect(centeredCoord, halfSize, gradRadius) + depthEffect * safeCentered;
    float gradLen = length(gradDir);
    float2 grad = gradLen > 0.001 ? (gradDir / gradLen) : float2(0.0);
    float2 refractedCoord = coord + d * grad;
    float dispersionIntensity = chromaticAberration * ((centeredCoord.x * centeredCoord.y) / max(halfSize.x * halfSize.y, 1.0));
    if (abs(dispersionIntensity) < 0.004) {
        return content.eval(refractedCoord);
    }
    float2 dispersedCoord = d * grad * dispersionIntensity;

    // 3-tap prismatic RGB dispersion (57% fewer texture fetches than 7-tap while preserving crisp rim fringing)
    half4 red = content.eval(refractedCoord + dispersedCoord);
    half4 green = content.eval(refractedCoord);
    half4 blue = content.eval(refractedCoord - dispersedCoord);
    return half4(
        red.r * 0.72 + green.r * 0.28,
        green.g * 0.76 + (red.g + blue.g) * 0.12,
        blue.b * 0.72 + green.b * 0.28,
        (red.a + green.a + blue.a) * 0.3333
    );
}
"""

internal const val BLOOM_STROKE_DUAL_AGSL = """
uniform float2 center;
uniform float2 halfSize;
uniform float cornerRadius;
uniform float highlightAlpha;
layout(color) uniform half4 strokeColor;
uniform float strokeAlphaMul;
uniform float3 lightDir1;
layout(color) uniform half4 lightColor1;
uniform float lightIntensity1;
uniform float3 lightDir2;
layout(color) uniform half4 lightColor2;
uniform float lightIntensity2;

$ROUNDED_RECT_SDF_AGSL

half4 main(float2 fragCoord) {
    float2 delta = fragCoord - center;
    float r = min(cornerRadius, min(halfSize.x, halfSize.y));
    float2 n = gradSdRoundedRect(delta, halfSize, r);
    float nLen = length(n);
    n = nLen > 0.001 ? (n / nLen) : float2(0.0, -1.0);
    float l1 = max(0.0, dot(n, normalize(lightDir1.xy)));
    float l2 = max(0.0, dot(n, normalize(lightDir2.xy)));
    float xNorm = clamp(abs(delta.x) / max(halfSize.x, 1.0), 0.0, 1.0);
    float spanFalloff = 0.84 + 0.16 * (1.0 - xNorm * xNorm);
    float topSpec = pow(l1, 1.55) * spanFalloff * lightIntensity1;
    float botSpec = pow(l2, 1.55) * spanFalloff * lightIntensity2;
    half3 rgb = strokeColor.rgb * half(strokeAlphaMul)
        + half(topSpec) * lightColor1.rgb
        + half(botSpec) * lightColor2.rgb;
    float alpha = clamp(strokeAlphaMul + topSpec + botSpec, 0.0, 1.0) * highlightAlpha;
    return half4(rgb * half(highlightAlpha), half(alpha));
}
"""

/**
 * Process-wide compiled AGSL shader pool so page switches and scrolling never trigger
 * synchronous `RuntimeShader` compilation on the UI thread.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal object CrystalShaderPool {
    private val lensShader: RuntimeShader? by lazy {
        runCatching { RuntimeShader(LENS_AGSL) }.getOrNull()
    }
    private val dispersionLensShader: RuntimeShader? by lazy {
        runCatching { RuntimeShader(DISPERSION_LENS_AGSL) }.getOrNull()
    }
    private val bloomStroke: RuntimeShader? by lazy {
        runCatching { RuntimeShader(BLOOM_STROKE_DUAL_AGSL) }.getOrNull()
    }

    fun lens(useDispersion: Boolean): RuntimeShader? =
        if (useDispersion) dispersionLensShader else lensShader

    fun bloomStrokeShader(): RuntimeShader? = bloomStroke
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class CrystalLensEffectCache(
    private val useDispersion: Boolean,
) {
    private val shader: RuntimeShader? = CrystalShaderPool.lens(useDispersion)
    private var lastW = -1f
    private var lastH = -1f
    private var lastPad = -1f
    private var lastBlur = -1f
    private var lastCorner = -1f
    private var lastRefractionH = -1f
    private var lastRefractionAmt = -1f
    private var lastDepth = -1f
    private var lastDispersion = -1f
    private var lastSat = -1f
    private var cached: androidx.compose.ui.graphics.RenderEffect? = null

    fun obtain(
        width: Float,
        height: Float,
        paddingPx: Float,
        blurPx: Float,
        cornerPx: Float,
        refractionHeightPx: Float,
        refractionAmountPx: Float,
        depthEffect: Float,
        chromaticAberration: Float,
        saturation: Float,
    ): androidx.compose.ui.graphics.RenderEffect {
        val current = cached
        if (current != null &&
            lastW == width &&
            lastH == height &&
            lastPad == paddingPx &&
            lastBlur == blurPx &&
            lastCorner == cornerPx &&
            lastRefractionH == refractionHeightPx &&
            lastRefractionAmt == refractionAmountPx &&
            lastDepth == depthEffect &&
            lastDispersion == chromaticAberration &&
            lastSat == saturation
        ) {
            return current
        }

        lastW = width
        lastH = height
        lastPad = paddingPx
        lastBlur = blurPx
        lastCorner = cornerPx
        lastRefractionH = refractionHeightPx
        lastRefractionAmt = refractionAmountPx
        lastDepth = depthEffect
        lastDispersion = chromaticAberration
        lastSat = saturation

        val baseEffect = NativeBackdropBlur.effect(blurPx, saturation)
        val activeShader = shader
        if (activeShader == null || refractionHeightPx <= 0.5f || abs(refractionAmountPx) <= 0.5f) {
            return baseEffect.asComposeRenderEffect().also { cached = it }
        }

        val clampedRadius = min(cornerPx, min(width, height) * 0.5f)
        activeShader.setFloatUniform("size", width, height)
        activeShader.setFloatUniform("offset", -paddingPx, -paddingPx)
        activeShader.setFloatUniform("cornerRadii", clampedRadius, clampedRadius, clampedRadius, clampedRadius)
        activeShader.setFloatUniform("refractionHeight", refractionHeightPx)
        activeShader.setFloatUniform("refractionAmount", -abs(refractionAmountPx))
        activeShader.setFloatUniform("depthEffect", depthEffect)
        if (useDispersion) {
            activeShader.setFloatUniform("chromaticAberration", chromaticAberration)
        }

        val lensEffect = RenderEffect.createRuntimeShaderEffect(activeShader, "content")
        val chained = RenderEffect.createChainEffect(lensEffect, baseEffect)
        return chained.asComposeRenderEffect().also { cached = it }
    }
}

@RequiresApi(Build.VERSION_CODES.S)
internal class CrystalBlurEffectCache {
    private var lastBlur = -1f
    private var lastSat = -1f
    private var cached: androidx.compose.ui.graphics.RenderEffect? = null

    fun obtain(blurPx: Float, saturation: Float): androidx.compose.ui.graphics.RenderEffect {
        val current = cached
        if (current != null && lastBlur == blurPx && lastSat == saturation) {
            return current
        }
        lastBlur = blurPx
        lastSat = saturation
        return NativeBackdropBlur.effect(blurPx, saturation)
            .asComposeRenderEffect()
            .also { cached = it }
    }
}

internal fun resolveCrystalShapeCornerPx(shape: Shape, size: Size, density: Density): Float = when (shape) {
    CircleShape -> min(size.width, size.height) * 0.5f
    RectangleShape -> 0f
    is CornerBasedShape -> shape.topStart.toPx(size, density)
    else -> with(density) { 24.dp.toPx() }
}

internal fun buildCrystalOutlinePath(outline: Outline): Path = Path().apply {
    when (outline) {
        is Outline.Rectangle -> addRect(outline.rect)
        is Outline.Rounded -> addRoundRect(outline.roundRect)
        is Outline.Generic -> addPath(outline.path)
    }
}

/**
 * Caches [Outline], Compose [Path], and [android.graphics.Path] per `(size, layoutDirection, shape)`
 * to avoid per-frame Path allocations during scroll and animation.
 */
internal class CachedCrystalOutline {
    private var lastSize: Size = Size.Unspecified
    private var lastDirection: LayoutDirection? = null
    private var lastShape: Shape? = null
    lateinit var outline: Outline
        private set
    lateinit var path: Path
        private set
    lateinit var androidPath: android.graphics.Path
        private set

    fun ensure(shape: Shape, size: Size, layoutDirection: LayoutDirection, density: Density) {
        if (lastSize == size && lastDirection == layoutDirection && lastShape == shape) return
        lastSize = size
        lastDirection = layoutDirection
        lastShape = shape
        outline = shape.createOutline(size, layoutDirection, density)
        path = buildCrystalOutlinePath(outline)
        androidPath = path.asAndroidPath()
    }
}

/**
 * Restrained crystal Liquid Glass modifier with AGSL refraction, vertical top/bottom
 * specular rim highlights, delicate side hairlines, and inner bevel depth, while honoring
 * GlassDesign's [ResolvedGlassTier] degradation and semantic [GlassColors].
 */
fun Modifier.liquidGlass(
    backdrop: CrystalBackdrop? = null,
    shape: Shape = RoundedCornerShape(22.dp),
    blurRadius: Dp = 6.dp,
    refractionHeight: Dp = 12.dp,
    refractionAmount: Dp = 16.dp,
    tint: Color = Color.Unspecified,
    vibrancySaturation: Float = 1.25f,
    highlightAlpha: Float = 0.72f,
    drawShadow: Boolean = true,
    depthEffect: Float = 0.12f,
    chromaticAberration: Float = 0f,
    innerGlowAlpha: Float = 0.45f,
    livePositionTracking: Boolean = true,
): Modifier = composed {
    val activeBackdrop = backdrop ?: LocalCrystalBackdrop.current
    val colors = GlassTheme.colors
    val isDark = colors.isDark
    val resolvedTier = GlassTheme.resolvedTier
    val density = LocalDensity.current
    // Keep as State<DeviceTiltState> and read only inside drawWithContent to avoid recomposition.
    val tiltState = rememberDeviceTilt(enabled = resolvedTier != ResolvedGlassTier.SolidFallback)

    val blurPx = with(density) { blurRadius.toPx() }
    val refractionHPx = with(density) { refractionHeight.toPx() }
    val refractionAmtPx = with(density) { abs(refractionAmount.toPx()) }

    val glassLayer = if (activeBackdrop != null && resolvedTier != ResolvedGlassTier.SolidFallback) {
        rememberGraphicsLayer()
    } else {
        null
    }
    var selfCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    // Value-typed root position state so moving/scrolling glass surfaces (e.g., LazyRow chips,
    // horizontalScroll capsules, sliding GlassDrawer) invalidate drawWithContent and resample
    // the backdrop at their updated coordinates. Stationary surfaces incur zero extra invalidations
    // because Compose MutableState ignores equal Offset writes.
    var positionInRoot by remember { mutableStateOf(Offset.Zero) }
    val edgeFillColor = colors.wallpaperStops.firstOrNull() ?: colors.surfaceWindow
    val outlineCache = remember { CachedCrystalOutline() }

    val useDispersion = chromaticAberration > 0f
    val effectCache33 = remember(useDispersion, resolvedTier) {
        if (resolvedTier == ResolvedGlassTier.FullRefraction && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            CrystalLensEffectCache(useDispersion = useDispersion)
        } else {
            null
        }
    }
    val effectCache31 = remember(resolvedTier) {
        if (resolvedTier != ResolvedGlassTier.SolidFallback && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            CrystalBlurEffectCache()
        } else {
            null
        }
    }
    val rimBloomShader = remember(resolvedTier) {
        if (resolvedTier == ResolvedGlassTier.FullRefraction && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            CrystalShaderPool.bloomStrokeShader()
        } else {
            null
        }
    }
    val rimBloomPaint = remember {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            style = AndroidPaint.Style.STROKE
        }
    }

    val surfaceTint = when {
        tint != Color.Unspecified -> tint
        resolvedTier != ResolvedGlassTier.SolidFallback && activeBackdrop != null ->
            colors.glassRgb.copy(alpha = if (isDark) 0.18f else 0.20f)
        else -> colors.surfaceControlSolid.copy(alpha = 0.94f)
    }

    val shadowModifier = if (drawShadow) {
        val shadowTint = if (isDark) Color.Black else Color(0xFF1E293B)
        Modifier.shadow(
            elevation = 10.dp,
            shape = shape,
            clip = false,
            ambientColor = shadowTint.copy(alpha = if (isDark) 0.28f else 0.14f),
            spotColor = shadowTint.copy(alpha = if (isDark) 0.36f else 0.20f),
        )
    } else {
        Modifier
    }

    this
        .then(shadowModifier)
        .onGloballyPositioned { coords ->
            if (coords.isAttached) {
                selfCoords = coords
                if (livePositionTracking) {
                    positionInRoot = coords.positionInRoot()
                }
            }
        }
        .drawWithContent {
            if (livePositionTracking) {
                @Suppress("UNUSED_EXPRESSION")
                positionInRoot
            }
            if (size.width <= 1f || size.height <= 1f) {
                drawContent()
                return@drawWithContent
            }

            outlineCache.ensure(shape, size, layoutDirection, this)
            val outline = outlineCache.outline
            val outlinePath = outlineCache.path
            val cornerPx = when (outline) {
                is Outline.Rounded -> outline.roundRect.topLeftCornerRadius.x
                else -> resolveCrystalShapeCornerPx(shape, size, this)
            }

            if (activeBackdrop != null && glassLayer != null) {
                val dstCoords = selfCoords
                if (dstCoords != null && dstCoords.isAttached) {
                    val samplePadPx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        NativeBackdropBlur.padding(
                            blurPx,
                            refractionAmtPx * (1f + chromaticAberration.coerceAtLeast(0f)),
                        )
                    } else {
                        0f
                    }
                    val paddedIntSize = IntSize(
                        width = (size.width + samplePadPx * 2f).roundToInt().coerceAtLeast(1),
                        height = (size.height + samplePadPx * 2f).roundToInt().coerceAtLeast(1),
                    )

                    val drawDensity = this
                    glassLayer.record(paddedIntSize) {
                        val prevDensity = drawContext.density
                        drawContext.density = drawDensity
                        try {
                            // Pre-fill padded sample canvas with theme backdrop color so capsules
                            // scrolling past screen/backdrop edges never refract transparent void.
                            drawRect(edgeFillColor)
                            with(activeBackdrop) {
                                drawSourceAt(dstCoords, samplePadPx)
                            }
                        } finally {
                            drawContext.density = prevDensity
                        }
                    }

                    glassLayer.renderEffect = when {
                        resolvedTier == ResolvedGlassTier.FullRefraction &&
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            effectCache33 != null -> {
                            effectCache33.obtain(
                                width = size.width,
                                height = size.height,
                                paddingPx = samplePadPx,
                                blurPx = blurPx,
                                cornerPx = cornerPx,
                                refractionHeightPx = refractionHPx,
                                refractionAmountPx = refractionAmtPx,
                                depthEffect = depthEffect,
                                chromaticAberration = chromaticAberration,
                                saturation = vibrancySaturation,
                            )
                        }
                        resolvedTier != ResolvedGlassTier.SolidFallback &&
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                            effectCache31 != null -> {
                            effectCache31.obtain(
                                blurPx = blurPx,
                                saturation = vibrancySaturation,
                            )
                        }
                        else -> null
                    }

                    clipPath(outlinePath) {
                        translate(-samplePadPx, -samplePadPx) {
                            drawLayer(glassLayer)
                        }
                    }
                }
            }

            clipPath(outlinePath) {
                drawRect(surfaceTint)
                if (innerGlowAlpha > 0.005f) {
                    val glow = innerGlowAlpha.coerceIn(0f, 1.5f)
                    drawRect(
                        Brush.verticalGradient(
                            0.0f to Color.White.copy(alpha = (if (isDark) 0.07f else 0.10f) * glow),
                            0.36f to Color.Transparent,
                            0.74f to Color.Transparent,
                            1.0f to Color.White.copy(alpha = (if (isDark) 0.035f else 0.04f) * glow),
                            startY = 0f,
                            endY = size.height,
                        ),
                    )
                    drawOutline(
                        outline = outline,
                        brush = Brush.verticalGradient(
                            0.0f to Color.White.copy(alpha = (if (isDark) 0.14f else 0.16f) * glow),
                            0.28f to Color.Transparent,
                            0.74f to Color.Transparent,
                            1.0f to Color.White.copy(alpha = (if (isDark) 0.08f else 0.07f) * glow),
                            startY = 0f,
                            endY = size.height,
                        ),
                        style = Stroke(width = (if (isDark) 1.dp else 0.75.dp).toPx()),
                    )
                }
            }

            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            val strokePx = (if (isDark) 1.0.dp else 0.8.dp).toPx()
            val topDir = computeVerticalHighlightDirection(tiltState.value)
            val bottomDir = Offset(-topDir.x, -topDir.y)
            if (resolvedTier == ResolvedGlassTier.FullRefraction &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                rimBloomShader != null &&
                highlightAlpha > 0.01f
            ) {
                val rimAlpha = ((if (isDark) 0.54f else 0.38f) * highlightAlpha).coerceIn(0f, 1f)
                rimBloomShader.setFloatUniform("center", center.x, center.y)
                rimBloomShader.setFloatUniform("halfSize", size.width * 0.5f, size.height * 0.5f)
                rimBloomShader.setFloatUniform("cornerRadius", cornerPx)
                rimBloomShader.setFloatUniform("highlightAlpha", rimAlpha)
                rimBloomShader.setColorUniform("strokeColor", android.graphics.Color.WHITE)
                rimBloomShader.setFloatUniform("strokeAlphaMul", if (isDark) 0.08f else 0.06f)
                rimBloomShader.setFloatUniform("lightDir1", topDir.x, topDir.y, -0.05f)
                rimBloomShader.setColorUniform("lightColor1", android.graphics.Color.WHITE)
                rimBloomShader.setFloatUniform("lightIntensity1", if (isDark) 0.80f else 0.62f)
                rimBloomShader.setFloatUniform("lightDir2", bottomDir.x, bottomDir.y, -0.05f)
                rimBloomShader.setColorUniform("lightColor2", android.graphics.Color.WHITE)
                rimBloomShader.setFloatUniform("lightIntensity2", if (isDark) 0.48f else 0.28f)
                rimBloomPaint.strokeWidth = strokePx
                rimBloomPaint.shader = rimBloomShader
                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.drawPath(outlineCache.androidPath, rimBloomPaint)
                }
            } else if (highlightAlpha > 0.01f) {
                val rimBrush = Brush.verticalGradient(
                    0.0f to Color.White.copy(alpha = (if (isDark) 0.52f else 0.40f) * highlightAlpha),
                    0.26f to Color.White.copy(alpha = (if (isDark) 0.06f else 0.04f) * highlightAlpha),
                    0.74f to Color.White.copy(alpha = (if (isDark) 0.05f else 0.03f) * highlightAlpha),
                    1.0f to Color.White.copy(alpha = (if (isDark) 0.32f else 0.16f) * highlightAlpha),
                    startY = 0f,
                    endY = size.height,
                )
                drawOutline(
                    outline = outline,
                    brush = rimBrush,
                    style = Stroke(width = strokePx),
                )
            }
            // Delicate outer hairline: subtle neutral contour in light mode for crisp separation
            if (!isDark) {
                drawOutline(
                    outline = outline,
                    color = Color.Black.copy(alpha = 0.06f),
                    style = Stroke(width = 0.5.dp.toPx()),
                )
            } else {
                drawOutline(
                    outline = outline,
                    brush = Brush.horizontalGradient(
                        0.0f to Color.Black.copy(alpha = 0.085f),
                        0.22f to Color.Transparent,
                        0.78f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = 0.085f),
                        startX = 0f,
                        endX = size.width,
                    ),
                    style = Stroke(width = 0.35.dp.toPx()),
                )
            }

            drawContent()
        }
}

/**
 * Lightweight zero-offscreen-blur frosted surface with vertical top/bottom specular highlights
 * and delicate side hairlines for controls, buttons, chips, switches, and slider thumbs.
 */
fun Modifier.liquidGlassSurface(
    shape: Shape = RoundedCornerShape(18.dp),
    tint: Color = Color.Unspecified,
    highlightAlpha: Float = 1f,
    borderWidth: Dp = 0.8.dp,
    innerGlow: Boolean = true,
): Modifier = composed {
    val colors = GlassTheme.colors
    val isDark = colors.isDark
    val fill = when {
        tint != Color.Unspecified -> tint
        else -> colors.surfaceControl
    }
    val outlineCache = remember { CachedCrystalOutline() }
    val topSpecular = if (isDark) Color.White.copy(alpha = 0.22f * highlightAlpha) else Color.White.copy(alpha = (0.40f * highlightAlpha).coerceAtMost(0.52f))
    val midSpecular = if (isDark) Color.White.copy(alpha = 0.04f * highlightAlpha) else Color.White.copy(alpha = (0.05f * highlightAlpha).coerceAtMost(0.08f))
    val bottomSpecular = if (isDark) Color.White.copy(alpha = 0.13f * highlightAlpha) else Color.White.copy(alpha = (0.16f * highlightAlpha).coerceAtMost(0.24f))

    this.drawWithContent {
        if (size.width > 1f && size.height > 1f) {
            outlineCache.ensure(shape, size, layoutDirection, this)
            val outline = outlineCache.outline
            val path = outlineCache.path
            clipPath(path) {
                drawRect(fill)
                if (innerGlow) {
                    drawRect(
                        Brush.verticalGradient(
                            0.0f to (if (isDark) Color.White.copy(alpha = 0.06f * highlightAlpha) else Color.White.copy(alpha = (0.10f * highlightAlpha).coerceAtMost(0.14f))),
                            0.45f to Color.Transparent,
                            0.75f to Color.Transparent,
                            1.0f to (if (isDark) Color.White.copy(alpha = 0.025f * highlightAlpha) else Color.White.copy(alpha = (0.03f * highlightAlpha).coerceAtMost(0.05f))),
                            startY = 0f,
                            endY = size.height,
                        ),
                    )
                    drawOutline(
                        outline = outline,
                        brush = Brush.verticalGradient(
                            0.0f to Color.White.copy(alpha = (if (isDark) 0.10f else 0.14f) * highlightAlpha),
                            0.30f to Color.Transparent,
                            0.74f to Color.Transparent,
                            1.0f to Color.White.copy(alpha = (if (isDark) 0.06f else 0.06f) * highlightAlpha),
                            startY = 0f,
                            endY = size.height,
                        ),
                        style = Stroke(width = (if (isDark) 1.dp else 0.7.dp).toPx()),
                    )
                }
            }
            drawOutline(
                outline = outline,
                brush = Brush.verticalGradient(
                    0.0f to topSpecular,
                    0.28f to midSpecular,
                    0.72f to midSpecular,
                    1.0f to bottomSpecular,
                    startY = 0f,
                    endY = size.height,
                ),
                style = Stroke(width = (if (isDark) borderWidth else borderWidth.coerceAtMost(0.75.dp)).toPx()),
            )
            if (!isDark) {
                drawOutline(
                    outline = outline,
                    color = Color.Black.copy(alpha = 0.06f),
                    style = Stroke(width = 0.5.dp.toPx()),
                )
            } else {
                drawOutline(
                    outline = outline,
                    brush = Brush.horizontalGradient(
                        0.0f to Color.Black.copy(alpha = 0.07f),
                        0.24f to Color.Transparent,
                        0.76f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = 0.07f),
                        startX = 0f,
                        endX = size.width,
                    ),
                    style = Stroke(width = 0.35.dp.toPx()),
                )
            }
        }
        drawContent()
    }
}

@Stable
class LiquidPressState internal constructor(
    private val scope: CoroutineScope,
) {
    val scale = Animatable(1f)
    val scaleX = Animatable(1f)
    val scaleY = Animatable(1f)
    val pressProgress = Animatable(0f)

    var pressed by mutableStateOf(false)
        internal set
    var pressOffset by mutableStateOf(Offset.Unspecified)
        internal set
    var containerSize by mutableStateOf(IntSize.Zero)
        internal set

    private var lastPointerPos: Offset = Offset.Unspecified

    fun onPressAt(offset: Offset, size: IntSize) {
        pressed = true
        pressOffset = offset
        lastPointerPos = offset
        if (size.width > 0 && size.height > 0) containerSize = size
        scope.launch {
            pressProgress.animateTo(1f, spring(dampingRatio = 0.65f, stiffness = 420f))
        }
        scope.launch {
            scale.animateTo(0.968f, spring(dampingRatio = 0.70f, stiffness = Spring.StiffnessMedium))
        }
        val w = size.width.toFloat().coerceAtLeast(1f)
        val h = size.height.toFloat().coerceAtLeast(1f)
        val nx = ((offset.x / w) - 0.5f).coerceIn(-0.5f, 0.5f)
        val ny = ((offset.y / h) - 0.5f).coerceIn(-0.5f, 0.5f)
        val targetSX = (0.972f - abs(nx) * 0.018f + abs(ny) * 0.014f).coerceIn(0.94f, 1.03f)
        val targetSY = (0.972f - abs(ny) * 0.018f + abs(nx) * 0.014f).coerceIn(0.94f, 1.03f)
        scope.launch { scaleX.animateTo(targetSX, spring(dampingRatio = 0.64f, stiffness = Spring.StiffnessMedium)) }
        scope.launch { scaleY.animateTo(targetSY, spring(dampingRatio = 0.64f, stiffness = Spring.StiffnessMedium)) }
    }

    fun onMoveAt(offset: Offset, size: IntSize) {
        val prev = lastPointerPos
        pressOffset = offset
        lastPointerPos = offset
        if (size.width > 0 && size.height > 0) containerSize = size
        if (prev != Offset.Unspecified) {
            val delta = offset - prev
            val w = size.width.toFloat().coerceAtLeast(1f)
            val h = size.height.toFloat().coerceAtLeast(1f)
            val vx = (delta.x / w).coerceIn(-0.28f, 0.28f)
            val vy = (delta.y / h).coerceIn(-0.28f, 0.28f)
            if (abs(vx) > 0.002f || abs(vy) > 0.002f) {
                val targetSX = (0.974f + abs(vx) * 0.24f - abs(vy) * 0.10f).coerceIn(0.93f, 1.05f)
                val targetSY = (0.974f + abs(vy) * 0.24f - abs(vx) * 0.10f).coerceIn(0.93f, 1.05f)
                scope.launch { scaleX.animateTo(targetSX, spring(dampingRatio = 0.62f, stiffness = 520f)) }
                scope.launch { scaleY.animateTo(targetSY, spring(dampingRatio = 0.62f, stiffness = 520f)) }
            }
        }
    }

    fun onRelease() {
        pressed = false
        lastPointerPos = Offset.Unspecified
        scope.launch { pressProgress.animateTo(0f, spring(dampingRatio = 0.62f, stiffness = 360f)) }
        scope.launch { scale.animateTo(1f, spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessMediumLow)) }
        scope.launch { scaleX.animateTo(1f, spring(dampingRatio = 0.56f, stiffness = 360f)) }
        scope.launch { scaleY.animateTo(1f, spring(dampingRatio = 0.56f, stiffness = 360f)) }
    }
}

@Composable
fun rememberLiquidPressState(): LiquidPressState {
    val scope = rememberCoroutineScope()
    return remember(scope) { LiquidPressState(scope) }
}

fun Modifier.interactiveHighlight(
    state: LiquidPressState,
    shape: Shape = CircleShape,
    highlightColor: Color = Color.Unspecified,
    enabled: Boolean = true,
    enableJelly: Boolean = true,
): Modifier = composed {
    val isDark = GlassTheme.colors.isDark
    val resolvedGlow = when {
        highlightColor != Color.Unspecified -> highlightColor
        else -> Color.White
    }

    this
        .onSizeChanged { state.containerSize = it }
        .graphicsLayer {
            if (enableJelly) {
                scaleX = state.scaleX.value
                scaleY = state.scaleY.value
            } else {
                val s = state.scale.value
                scaleX = s
                scaleY = s
            }
        }
        .drawWithContent {
            drawContent()
            val p = state.pressProgress.value
            if (p > 0.005f && size.width > 1f && size.height > 1f) {
                val outline = shape.createOutline(size, layoutDirection, this)
                val path = buildCrystalOutlinePath(outline)
                val center = if (state.pressOffset != Offset.Unspecified) {
                    state.pressOffset
                } else {
                    Offset(size.width * 0.5f, size.height * 0.5f)
                }
                val radius = max(size.width, size.height) * 0.78f
                clipPath(path) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                resolvedGlow.copy(alpha = (if (isDark) 0.08f else 0.11f) * p),
                                resolvedGlow.copy(alpha = (if (isDark) 0.03f else 0.04f) * p),
                                Color.Transparent,
                            ),
                            center = center,
                            radius = radius.coerceAtLeast(1f),
                        ),
                    )
                }
            }
        }
        .then(
            if (enabled) {
                Modifier.pointerInput(state) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        state.onPressAt(down.position, size)
                        try {
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                val scrolledByParent = event.changes.any {
                                    it.isConsumed && it.position != it.previousPosition
                                }
                                if (scrolledByParent) break
                                val active = event.changes.firstOrNull { it.pressed }
                                if (active != null) {
                                    state.onMoveAt(active.position, size)
                                }
                            } while (event.changes.any { it.pressed })
                        } finally {
                            state.onRelease()
                        }
                    }
                }
            } else {
                Modifier
            },
        )
}

/**
 * Shared crystal indicator pill renderer with dual-layer magnified backdrop sampling,
 * 7-band chromatic dispersion, and gravity-rotated dual-peak bloom stroke.
 */
internal fun DrawScope.drawCrystalLensPill(
    dx: Float,
    dy: Float,
    drawW: Float,
    drawH: Float,
    curPress: Float,
    isDark: Boolean,
    fullRefraction: Boolean,
    pillLightDir: Offset,
    pillCoords: LayoutCoordinates?,
    combinedBackdrop: CrystalBackdrop?,
    pillGlassLayer: GraphicsLayer,
    pillLensCache33: CrystalLensEffectCache?,
    pillBloomShader: RuntimeShader?,
    pillBloomPaint: AndroidPaint,
    refractionHMax: Float,
    refractionAmtMax: Float,
    chromaticAberration: Float,
    restPillColor: Color,
    smoothing: Float = 0.6f,
) {
    val cornerR = min(drawW, drawH) * 0.5f
    val pillCenter = Offset(dx + drawW * 0.5f, dy + drawH * 0.5f)
    val strokePx = 1.dp.toPx()

    val pillPath = Path().apply {
        addBottomBarSquircle(
            width = drawW,
            height = drawH,
            radius = cornerR,
            smoothing = smoothing,
            offsetX = dx,
            offsetY = dy,
        )
    }

    if (curPress > 0.01f &&
        combinedBackdrop != null &&
        pillCoords != null &&
        pillCoords.isAttached &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    ) {
        val rH = refractionHMax * curPress
        val rAmt = refractionAmtMax * curPress
        val pad = if (fullRefraction && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            rAmt * (1f + chromaticAberration.coerceAtLeast(0f))
        } else {
            0f
        }
        val paddedIntSize = IntSize(
            width = (drawW + pad * 2f).roundToInt().coerceAtLeast(1),
            height = (drawH + pad * 2f).roundToInt().coerceAtLeast(1),
        )
        val drawDensity = this
        pillGlassLayer.record(paddedIntSize) {
            val prevDensity = drawContext.density
            drawContext.density = drawDensity
            try {
                translate(-dx, -dy) {
                    with(combinedBackdrop) {
                        drawSourceAt(pillCoords, pad)
                    }
                }
            } finally {
                drawContext.density = prevDensity
            }
        }
        pillGlassLayer.renderEffect = if (fullRefraction &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            pillLensCache33 != null
        ) {
            pillLensCache33.obtain(
                width = drawW,
                height = drawH,
                paddingPx = pad,
                blurPx = 0f,
                cornerPx = cornerR,
                refractionHeightPx = rH,
                refractionAmountPx = rAmt,
                depthEffect = 1f,
                chromaticAberration = chromaticAberration,
                saturation = 1.18f,
            )
        } else {
            null
        }
        clipPath(pillPath) {
            translate(dx - pad, dy - pad) {
                drawLayer(pillGlassLayer)
            }
        }
    }

    clipPath(pillPath) {
        drawRect(restPillColor.copy(alpha = restPillColor.alpha * (1f - curPress)))
        if (curPress > 0.005f) {
            drawRect(Color.Black.copy(alpha = 0.03f * curPress))
            drawRect(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = (if (isDark) 0.16f else 0.34f) * curPress),
                        Color.Transparent,
                    ),
                    startY = dy,
                    endY = dy + drawH * 0.55f,
                ),
            )
        }
    }

    if (curPress > 0.01f) {
        val rimAlpha = curPress * (if (isDark) 0.58f else 0.42f)
        val bottomDir = Offset(-pillLightDir.x, -pillLightDir.y)
        if (fullRefraction && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && pillBloomShader != null) {
            pillBloomShader.setFloatUniform("center", pillCenter.x, pillCenter.y)
            pillBloomShader.setFloatUniform("halfSize", drawW * 0.5f, drawH * 0.5f)
            pillBloomShader.setFloatUniform("cornerRadius", cornerR)
            pillBloomShader.setFloatUniform("highlightAlpha", rimAlpha)
            pillBloomShader.setColorUniform("strokeColor", android.graphics.Color.WHITE)
            pillBloomShader.setFloatUniform("strokeAlphaMul", if (isDark) 0.10f else 0.05f)
            pillBloomShader.setFloatUniform("lightDir1", pillLightDir.x, pillLightDir.y, -0.05f)
            pillBloomShader.setColorUniform("lightColor1", android.graphics.Color.WHITE)
            pillBloomShader.setFloatUniform("lightIntensity1", if (isDark) 0.95f else 0.60f)
            pillBloomShader.setFloatUniform("lightDir2", bottomDir.x, bottomDir.y, -0.05f)
            pillBloomShader.setColorUniform("lightColor2", android.graphics.Color.WHITE)
            pillBloomShader.setFloatUniform("lightIntensity2", if (isDark) 0.58f else 0.28f)
            pillBloomPaint.strokeWidth = strokePx
            pillBloomPaint.shader = pillBloomShader
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawPath(pillPath.asAndroidPath(), pillBloomPaint)
            }
        } else {
            drawPath(
                path = pillPath,
                brush = Brush.verticalGradient(
                    0.0f to Color.White.copy(alpha = 0.82f * rimAlpha),
                    0.28f to Color.White.copy(alpha = 0.10f * rimAlpha),
                    0.72f to Color.White.copy(alpha = 0.08f * rimAlpha),
                    1.0f to Color.White.copy(alpha = 0.52f * rimAlpha),
                    startY = dy,
                    endY = dy + drawH,
                ),
                style = Stroke(width = strokePx),
            )
        }
    } else {
        drawPath(
            path = pillPath,
            brush = Brush.verticalGradient(
                0.0f to Color.White.copy(alpha = if (isDark) 0.14f else 0.28f),
                0.35f to Color.Transparent,
                0.70f to Color.Transparent,
                1.0f to Color.White.copy(alpha = if (isDark) 0.08f else 0.12f),
                startY = dy,
                endY = dy + drawH,
            ),
            style = Stroke(width = 0.65.dp.toPx()),
        )
    }
}

@Immutable
data class GlassCrystalTabItem(
    val id: String,
    val label: String,
    val iconKey: String,
    val badge: String? = null,
)

/**
 * Floating Liquid Glass bottom navigation capsule:
 * - Restrained single-pass backdrop glass (`blur = 8dp`, subtle edge lens refraction, legible neutral tint)
 * - Clean resting pill indicator with zero extra GPU overhead at rest
 * - On press/drag: damped panel follow (`EaseOut`), magnified offscreen active tab layer, and
 *   lifted refractive indicator pill with subtle jelly stretch.
 */
@Composable
fun GlassLiquidBottomTabs(
    tabs: List<GlassCrystalTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: CrystalBackdrop? = LocalCrystalBackdrop.current,
    applyNavBarInsets: Boolean = true,
) {
    if (tabs.isEmpty()) return
    val count = tabs.size
    val colors = GlassTheme.colors
    val isDark = colors.isDark
    val stageBackdrop = GlassTheme.backdrop
    val resolvedTier = GlassTheme.resolvedTier
    val fullRefraction = resolvedTier == ResolvedGlassTier.FullRefraction
    val glassIntensity = GlassTheme.optics.glassIntensity.coerceIn(0.2f, 1.4f)
    val accent = colors.accent
    val unselectedColor = colors.textPrimary.copy(alpha = if (isDark) 0.72f else 0.68f)
    val haptics = LocalHapticFeedback.current
    val currentOnSelect by rememberUpdatedState(onSelect)
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val barHeightDp = 58.dp
    val indicatorHeightDp = 50.dp
    val barShape = glassCapsuleShape()
    val useLiveBackdrop = stageBackdrop != null && resolvedTier != ResolvedGlassTier.SolidFallback
    val configuredTint = if (useLiveBackdrop) {
        colors.glassRgb.copy(alpha = if (isDark) 0.42f else 0.48f)
    } else {
        colors.surfaceControlSolid.copy(alpha = 0.92f)
    }
    val restPillColor = if (isDark) Color.White.copy(alpha = 0.13f) else Color.Black.copy(alpha = 0.08f)

    val tabsBackdrop = rememberLayerBackdrop()
    val barHighlightState = rememberLiquidPressState()

    var slotWidthPx by remember { mutableFloatStateOf(0f) }
    val hasValidSelection = selectedIndex in tabs.indices
    val clampedInitial = selectedIndex.coerceIn(0, count - 1)
    var dragIndex by remember { mutableFloatStateOf(clampedInitial.toFloat()) }
    var dragging by remember { mutableStateOf(false) }
    var pressedIndex by remember { mutableStateOf<Int?>(null) }
    val dragVelocity = remember { Animatable(0f) }

    LaunchedEffect(selectedIndex) {
        if (!dragging && selectedIndex in tabs.indices) dragIndex = selectedIndex.toFloat()
    }

    val pressProgress by animateFloatAsState(
        targetValue = if (dragging || pressedIndex != null) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 380f),
        label = "liquidTabPress",
    )
    val settledIndex by animateFloatAsState(
        targetValue = if (dragging) dragIndex else (pressedIndex ?: clampedInitial).toFloat(),
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 460f),
        label = "liquidTabSelection",
    )

    val panelFollowPx = if (dragging && count > 1) {
        val norm = ((dragIndex / (count - 1).toFloat()) * 2f - 1f).coerceIn(-1f, 1f)
        val damped = EaseOut.transform(abs(norm)) * if (norm < 0f) -1f else 1f
        with(density) { 4.dp.toPx() } * damped * pressProgress
    } else {
        0f
    }

    val shellGlassMod = if (backdrop != null && resolvedTier != ResolvedGlassTier.SolidFallback) {
        Modifier.liquidGlass(
            backdrop = backdrop,
            shape = barShape,
            blurRadius = 8.dp,
            refractionHeight = 16.dp,
            refractionAmount = 20.dp,
            tint = configuredTint,
            vibrancySaturation = GlassTheme.optics.tierFor(SurfaceKind.Capsule).saturate.toFloat().coerceIn(0.8f, 2.6f),
            drawShadow = true,
            highlightAlpha = if (isDark) 0.78f else 0.65f,
        )
    } else if (useLiveBackdrop) {
        Modifier.restrainedLiquidGlass(
            backdrop = stageBackdrop,
            shape = { barShape },
            tint = configuredTint,
            blurRadius = 8.dp,
            refractionHeight = 16.dp,
            refractionAmount = 20.dp,
            intensity = glassIntensity,
            fullRefraction = fullRefraction,
            isDark = isDark,
            shadow = Shadow(
                radius = 16.dp,
                offset = DpOffset(0.dp, 4.dp),
                color = Color.Black.copy(alpha = if (isDark) 0.28f else 0.12f),
                alpha = 0.65f,
            ),
        )
    } else {
        Modifier.liquidGlassSurface(
            shape = barShape,
            tint = configuredTint,
            highlightAlpha = if (isDark) 0.78f else 0.65f,
        )
    }

    Box(
        modifier = modifier
            .then(if (applyNavBarInsets) Modifier.navigationBarsPadding() else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .widthIn(max = 380.dp)
            .fillMaxWidth()
            .height(barHeightDp)
            .graphicsLayer {
                translationX = panelFollowPx
                val grow = if (size.width > 1f) (8.dp.toPx() / size.width) * pressProgress else 0f
                scaleX = 1f + grow
                scaleY = 1f + grow
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val showPill = slotWidthPx > 0f && (hasValidSelection || dragging || pressedIndex != null)
        val lensActive = useLiveBackdrop && fullRefraction && pressProgress > 0.01f && showPill

        // Layer 0: Frosted liquid glass capsule shell
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned {
                    val innerPx = (it.size.width - with(density) { 8.dp.roundToPx() }).coerceAtLeast(1)
                    slotWidthPx = innerPx / count.toFloat()
                }
                .then(shellGlassMod)
                .interactiveHighlight(
                    state = barHighlightState,
                    shape = barShape,
                    enableJelly = false,
                ),
        )

        // Layer 1: Resting selection pill underneath icons (fades out cleanly as lens lifts)
        if (showPill && (!useLiveBackdrop || !fullRefraction || pressProgress < 0.99f)) {
            val slotWidthDp = with(density) { slotWidthPx.toDp() }
            val restAlpha = if (useLiveBackdrop && fullRefraction) (1f - pressProgress).coerceIn(0f, 1f) else 1f
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    modifier = Modifier
                        .width(slotWidthDp)
                        .fillMaxHeight()
                        .graphicsLayer {
                            val jelly = abs(dragVelocity.value)
                            translationX = settledIndex * slotWidthPx
                            scaleX = 1f + 0.16f * pressProgress + jelly * 0.20f
                            scaleY = (1f + 0.24f * pressProgress - jelly * 0.10f).coerceAtLeast(0.88f)
                        }
                        .drawWithContent {
                            if (restAlpha <= 0.005f) return@drawWithContent
                            val outline = barShape.createOutline(size, layoutDirection, this)
                            val path = buildCrystalOutlinePath(outline)
                            clipPath(path) {
                                drawRect(restPillColor.copy(alpha = restPillColor.alpha * restAlpha))
                            }
                            drawOutline(
                                outline = outline,
                                brush = Brush.verticalGradient(
                                    0.0f to Color.White.copy(alpha = (if (isDark) 0.14f else 0.30f) * restAlpha),
                                    0.4f to Color.Transparent,
                                    1.0f to Color.White.copy(alpha = (if (isDark) 0.07f else 0.12f) * restAlpha),
                                ),
                                style = Stroke(width = 0.6.dp.toPx()),
                            )
                        },
                )
            }
        }

        // Layer 2: Interactive tab icons & labels. When the lifted lens is active, punch out the
        // exact pill silhouette via DstOut so pre-refraction icons never ghost behind the lens.
        Row(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(count, slotWidthPx) {
                    if (slotWidthPx <= 0f) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            dragging = true
                            val padPx = with(density) { 4.dp.toPx() }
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
                            }
                            currentOnSelect(target)
                        },
                    ) { change, dragAmount ->
                        change.consume()
                        dragIndex = (dragIndex + dragAmount / slotWidthPx).coerceIn(0f, (count - 1).toFloat())
                        val normVel = (dragAmount / slotWidthPx).coerceIn(-0.45f, 0.45f)
                        scope.launch { dragVelocity.snapTo(normVel) }
                    }
                }
                .padding(4.dp)
                .graphicsLayer {
                    if (lensActive) {
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                }
                .drawWithContent {
                    drawContent()
                    if (lensActive && slotWidthPx > 0f && size.height > 1f) {
                        val jelly = abs(dragVelocity.value)
                        val pillScaleX = 1f + 0.16f * pressProgress + jelly * 0.20f
                        val pillScaleY = (1f + 0.24f * pressProgress - jelly * 0.10f).coerceAtLeast(0.88f)
                        val scaledW = slotWidthPx * pillScaleX
                        val scaledH = size.height * pillScaleY
                        val cx = settledIndex * slotWidthPx + slotWidthPx * 0.5f
                        val cy = size.height * 0.5f
                        val cutoutOutline = barShape.createOutline(Size(scaledW, scaledH), layoutDirection, this)
                        withTransform({
                            translate(left = cx - scaledW * 0.5f, top = cy - scaledH * 0.5f)
                        }) {
                            drawOutline(
                                outline = cutoutOutline,
                                color = Color.Black,
                                blendMode = BlendMode.DstOut,
                            )
                        }
                    }
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LiquidTabRowContent(
                tabs = tabs,
                selectedIndex = selectedIndex,
                activeFrac = settledIndex,
                selectedColor = accent,
                unselectedColor = unselectedColor,
                onSelected = { idx ->
                    if (selectedIndex != idx) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    currentOnSelect(idx)
                },
                onPressedChange = { idx, pressed ->
                    if (pressed) pressedIndex = idx
                    else if (pressedIndex == idx) pressedIndex = null
                },
                interactive = true,
                tabScale = 1f,
            )
        }

        // Layer 3: Offscreen magnified active-state layer sampled only by the lifted pill lens
        if (useLiveBackdrop && fullRefraction) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(indicatorHeightDp)
                    .alpha(0f)
                    .layerBackdrop(tabsBackdrop)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LiquidTabRowContent(
                    tabs = tabs,
                    selectedIndex = -1,
                    activeFrac = settledIndex,
                    selectedColor = accent,
                    unselectedColor = accent,
                    onSelected = {},
                    onPressedChange = { _, _ -> },
                    interactive = false,
                    tabScale = 1f + 0.16f * pressProgress,
                )
            }
        }

        // Layer 4: Lifted refractive lens pill (only drawn while pressed/dragging, directly inside the cutout)
        if (lensActive) {
            val slotWidthDp = with(density) { slotWidthPx.toDp() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    modifier = Modifier
                        .width(slotWidthDp)
                        .fillMaxHeight()
                        .graphicsLayer {
                            val jelly = abs(dragVelocity.value)
                            translationX = settledIndex * slotWidthPx
                            scaleX = 1f + 0.16f * pressProgress + jelly * 0.20f
                            scaleY = (1f + 0.24f * pressProgress - jelly * 0.10f).coerceAtLeast(0.88f)
                        }
                        .drawBackdrop(
                            backdrop = tabsBackdrop,
                            shape = { barShape },
                            effects = {
                                val p = pressProgress
                                lens(
                                    refractionHeight = 10.dp.toPx() * p * glassIntensity,
                                    refractionAmount = 14.dp.toPx() * p * glassIntensity,
                                    depthEffect = false,
                                    chromaticAberration = true,
                                )
                            },
                            highlight = { if (isDark) Highlight.Default else null },
                            onDrawSurface = {
                                val p = pressProgress
                                val outline = barShape.createOutline(size, layoutDirection, this)
                                drawRect(
                                    Brush.verticalGradient(
                                        0.0f to Color.White.copy(alpha = (if (isDark) 0.12f else 0.16f) * p),
                                        0.6f to Color.Transparent,
                                    ),
                                )
                                if (!isDark) {
                                    drawOutline(
                                        outline = outline,
                                        color = Color.Black.copy(alpha = 0.06f * p),
                                        style = Stroke(width = 0.5.dp.toPx()),
                                    )
                                }
                            },
                        ),
                )
            }
        }
    }
}

@Composable
private fun RowScope.LiquidTabRowContent(
    tabs: List<GlassCrystalTabItem>,
    selectedIndex: Int,
    activeFrac: Float,
    selectedColor: Color,
    unselectedColor: Color,
    onSelected: (Int) -> Unit,
    onPressedChange: (Int, Boolean) -> Unit,
    interactive: Boolean,
    tabScale: Float,
) {
    val colors = GlassTheme.colors
    tabs.forEachIndexed { idx, item ->
        val isSelected = selectedIndex == idx
        val interactionSource = remember(item.id) { MutableInteractionSource() }
        val pressed by interactionSource.collectIsPressedAsState()
        LaunchedEffect(interactive, pressed) {
            if (interactive) onPressedChange(idx, pressed)
        }
        val proximity = if (selectedIndex >= 0) (1f - abs(activeFrac - idx)).coerceIn(0f, 1f) else 1f
        val tint by animateColorAsState(
            targetValue = if (selectedIndex < 0 || isSelected || proximity > 0.55f) selectedColor else unselectedColor,
            label = "tabTint_$idx",
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .graphicsLayer {
                    scaleX = tabScale
                    scaleY = tabScale
                }
                .then(
                    if (interactive) {
                        Modifier.clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab,
                            onClick = { onSelected(idx) },
                        )
                    } else {
                        Modifier
                    },
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
        ) {
            Box(contentAlignment = Alignment.TopEnd) {
                GlassIcon(
                    key = item.iconKey,
                    contentDescription = if (interactive) item.label else null,
                    size = 20.dp,
                    tint = tint,
                )
                if (!item.badge.isNullOrBlank() && interactive) {
                    Box(
                        modifier = Modifier
                            .offset(x = 5.dp, y = (-2).dp)
                            .size(7.dp)
                            .background(colors.danger, CircleShape),
                    )
                }
            }
            Text(
                text = item.label,
                fontSize = 10.sp,
                fontWeight = if (isSelected || selectedIndex < 0) FontWeight.SemiBold else FontWeight.Medium,
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Vertical floating Liquid Glass navigation pill (`DockOrientation.Left` / `Right`),
 * sharing the same restrained single-pass glass material, damped panel follow, and
 * lifted refractive indicator pill as [GlassLiquidBottomTabs].
 */
@Composable
fun GlassLiquidVerticalDock(
    tabs: List<GlassCrystalTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: CrystalBackdrop? = LocalCrystalBackdrop.current,
) {
    if (tabs.isEmpty()) return
    val count = tabs.size
    val colors = GlassTheme.colors
    val isDark = colors.isDark
    val stageBackdrop = GlassTheme.backdrop
    val resolvedTier = GlassTheme.resolvedTier
    val fullRefraction = resolvedTier == ResolvedGlassTier.FullRefraction
    val glassIntensity = GlassTheme.optics.glassIntensity.coerceIn(0.2f, 1.4f)
    val accent = colors.accent
    val unselectedColor = colors.textPrimary.copy(alpha = if (isDark) 0.72f else 0.68f)
    val haptics = LocalHapticFeedback.current
    val currentOnSelect by rememberUpdatedState(onSelect)
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val dockWidthDp = 62.dp
    val slotHeightDp = 54.dp
    val barHeightDp = slotHeightDp * count + 8.dp
    val barShape = glassCapsuleShape()
    val useLiveBackdrop = stageBackdrop != null && resolvedTier != ResolvedGlassTier.SolidFallback
    val configuredTint = if (useLiveBackdrop) {
        colors.glassRgb.copy(alpha = if (isDark) 0.42f else 0.48f)
    } else {
        colors.surfaceControlSolid.copy(alpha = 0.92f)
    }
    val restPillColor = if (isDark) Color.White.copy(alpha = 0.13f) else Color.Black.copy(alpha = 0.08f)

    val tabsBackdrop = rememberLayerBackdrop()
    val barHighlightState = rememberLiquidPressState()

    val slotHeightPx = with(density) { slotHeightDp.toPx() }
    val hasValidSelection = selectedIndex in tabs.indices
    val clampedInitial = selectedIndex.coerceIn(0, count - 1)
    var dragIndex by remember { mutableFloatStateOf(clampedInitial.toFloat()) }
    var dragging by remember { mutableStateOf(false) }
    var pressedIndex by remember { mutableStateOf<Int?>(null) }
    val dragVelocity = remember { Animatable(0f) }

    LaunchedEffect(selectedIndex) {
        if (!dragging && selectedIndex in tabs.indices) dragIndex = selectedIndex.toFloat()
    }

    val pressProgress by animateFloatAsState(
        targetValue = if (dragging || pressedIndex != null) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 380f),
        label = "verticalDockPress",
    )
    val settledIndex by animateFloatAsState(
        targetValue = if (dragging) dragIndex else (pressedIndex ?: clampedInitial).toFloat(),
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 460f),
        label = "verticalDockSelection",
    )

    val panelFollowPx = if (dragging && count > 1) {
        val norm = ((dragIndex / (count - 1).toFloat()) * 2f - 1f).coerceIn(-1f, 1f)
        val damped = EaseOut.transform(abs(norm)) * if (norm < 0f) -1f else 1f
        with(density) { 4.dp.toPx() } * damped * pressProgress
    } else {
        0f
    }

    val shellGlassMod = if (backdrop != null && resolvedTier != ResolvedGlassTier.SolidFallback) {
        Modifier.liquidGlass(
            backdrop = backdrop,
            shape = barShape,
            blurRadius = 8.dp,
            refractionHeight = 16.dp,
            refractionAmount = 20.dp,
            tint = configuredTint,
            vibrancySaturation = GlassTheme.optics.tierFor(SurfaceKind.Capsule).saturate.toFloat().coerceIn(0.8f, 2.6f),
            drawShadow = true,
            highlightAlpha = if (isDark) 0.78f else 0.65f,
        )
    } else if (useLiveBackdrop) {
        Modifier.restrainedLiquidGlass(
            backdrop = stageBackdrop,
            shape = { barShape },
            tint = configuredTint,
            blurRadius = 8.dp,
            refractionHeight = 16.dp,
            refractionAmount = 20.dp,
            intensity = glassIntensity,
            fullRefraction = fullRefraction,
            isDark = isDark,
            shadow = Shadow(
                radius = 16.dp,
                offset = DpOffset(0.dp, 4.dp),
                color = Color.Black.copy(alpha = if (isDark) 0.28f else 0.12f),
                alpha = 0.65f,
            ),
        )
    } else {
        Modifier.liquidGlassSurface(
            shape = barShape,
            tint = configuredTint,
            highlightAlpha = if (isDark) 0.78f else 0.65f,
        )
    }

    Box(
        modifier = modifier
            .padding(horizontal = 14.dp, vertical = 14.dp)
            .width(dockWidthDp)
            .height(barHeightDp)
            .graphicsLayer {
                translationY = panelFollowPx
                val grow = if (size.height > 1f) (8.dp.toPx() / size.height) * pressProgress else 0f
                scaleX = 1f + grow
                scaleY = 1f + grow
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        val showPill = slotHeightPx > 0f && (hasValidSelection || dragging || pressedIndex != null)
        val lensActive = useLiveBackdrop && fullRefraction && pressProgress > 0.01f && showPill

        // Layer 0: Frosted liquid glass capsule shell
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(shellGlassMod)
                .interactiveHighlight(
                    state = barHighlightState,
                    shape = barShape,
                    enableJelly = false,
                ),
        )

        // Layer 1: Resting selection pill underneath icons
        if (showPill && (!useLiveBackdrop || !fullRefraction || pressProgress < 0.99f)) {
            val restAlpha = if (useLiveBackdrop && fullRefraction) (1f - pressProgress).coerceIn(0f, 1f) else 1f
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(slotHeightDp)
                        .graphicsLayer {
                            val jelly = abs(dragVelocity.value)
                            translationY = settledIndex * slotHeightPx
                            scaleX = (1f + 0.18f * pressProgress - jelly * 0.10f).coerceAtLeast(0.88f)
                            scaleY = 1f + 0.16f * pressProgress + jelly * 0.20f
                        }
                        .drawWithContent {
                            if (restAlpha <= 0.005f) return@drawWithContent
                            val outline = barShape.createOutline(size, layoutDirection, this)
                            val path = buildCrystalOutlinePath(outline)
                            clipPath(path) {
                                drawRect(restPillColor.copy(alpha = restPillColor.alpha * restAlpha))
                            }
                            drawOutline(
                                outline = outline,
                                brush = Brush.verticalGradient(
                                    0.0f to Color.White.copy(alpha = (if (isDark) 0.14f else 0.30f) * restAlpha),
                                    0.4f to Color.Transparent,
                                    1.0f to Color.White.copy(alpha = (if (isDark) 0.07f else 0.12f) * restAlpha),
                                ),
                                style = Stroke(width = 0.6.dp.toPx()),
                            )
                        },
                )
            }
        }

        // Layer 2: Interactive vertical dock icons with DstOut lens cutout when pressed/dragging
        Column(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(count, slotHeightPx) {
                    if (slotHeightPx <= 0f) return@pointerInput
                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            dragging = true
                            val padPx = with(density) { 4.dp.toPx() }
                            dragIndex = ((offset.y - padPx) / slotHeightPx).coerceIn(0f, (count - 1).toFloat())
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
                            }
                            currentOnSelect(target)
                        },
                    ) { change, dragAmount ->
                        change.consume()
                        dragIndex = (dragIndex + dragAmount / slotHeightPx).coerceIn(0f, (count - 1).toFloat())
                        val normVel = (dragAmount / slotHeightPx).coerceIn(-0.45f, 0.45f)
                        scope.launch { dragVelocity.snapTo(normVel) }
                    }
                }
                .padding(4.dp)
                .graphicsLayer {
                    if (lensActive) {
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                }
                .drawWithContent {
                    drawContent()
                    if (lensActive && slotHeightPx > 0f && size.width > 1f) {
                        val jelly = abs(dragVelocity.value)
                        val pillScaleX = (1f + 0.18f * pressProgress - jelly * 0.10f).coerceAtLeast(0.88f)
                        val pillScaleY = 1f + 0.16f * pressProgress + jelly * 0.20f
                        val scaledW = size.width * pillScaleX
                        val scaledH = slotHeightPx * pillScaleY
                        val cx = size.width * 0.5f
                        val cy = settledIndex * slotHeightPx + slotHeightPx * 0.5f
                        val cutoutOutline = barShape.createOutline(Size(scaledW, scaledH), layoutDirection, this)
                        withTransform({
                            translate(left = cx - scaledW * 0.5f, top = cy - scaledH * 0.5f)
                        }) {
                            drawOutline(
                                outline = cutoutOutline,
                                color = Color.Black,
                                blendMode = BlendMode.DstOut,
                            )
                        }
                    }
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            tabs.forEachIndexed { idx, item ->
                val isSelected = selectedIndex == idx
                val interactionSource = remember(item.id) { MutableInteractionSource() }
                val pressed by interactionSource.collectIsPressedAsState()
                LaunchedEffect(pressed) {
                    if (pressed) pressedIndex = idx
                    else if (pressedIndex == idx) pressedIndex = null
                }
                val proximity = (1f - abs(settledIndex - idx)).coerceIn(0f, 1f)
                val tint by animateColorAsState(
                    targetValue = if (isSelected || proximity > 0.55f) accent else unselectedColor,
                    label = "vDockTint_$idx",
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(slotHeightDp)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab,
                            onClick = {
                                if (selectedIndex != idx) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                currentOnSelect(idx)
                            },
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                ) {
                    Box(contentAlignment = Alignment.TopEnd) {
                        GlassIcon(
                            key = item.iconKey,
                            contentDescription = item.label,
                            size = 20.dp,
                            tint = tint,
                        )
                        if (!item.badge.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .offset(x = 5.dp, y = (-2).dp)
                                    .size(7.dp)
                                    .background(colors.danger, CircleShape),
                            )
                        }
                    }
                    Text(
                        text = item.label,
                        fontSize = 9.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = tint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Layer 3: Offscreen magnified active-state column sampled by the lifted pill lens
        if (useLiveBackdrop && fullRefraction) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(0f)
                    .layerBackdrop(tabsBackdrop)
                    .padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                tabs.forEach { item ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(slotHeightDp)
                            .graphicsLayer {
                                val s = 1f + 0.16f * pressProgress
                                scaleX = s
                                scaleY = s
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                    ) {
                        GlassIcon(key = item.iconKey, contentDescription = null, size = 20.dp, tint = accent)
                        Text(
                            text = item.label,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // Layer 4: Lifted refractive lens pill (only drawn while pressed/dragging)
        if (lensActive) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(slotHeightDp)
                        .graphicsLayer {
                            val jelly = abs(dragVelocity.value)
                            translationY = settledIndex * slotHeightPx
                            scaleX = (1f + 0.18f * pressProgress - jelly * 0.10f).coerceAtLeast(0.88f)
                            scaleY = 1f + 0.16f * pressProgress + jelly * 0.20f
                        }
                        .drawBackdrop(
                            backdrop = tabsBackdrop,
                            shape = { barShape },
                            effects = {
                                val p = pressProgress
                                lens(
                                    refractionHeight = 10.dp.toPx() * p * glassIntensity,
                                    refractionAmount = 14.dp.toPx() * p * glassIntensity,
                                    depthEffect = false,
                                    chromaticAberration = true,
                                )
                            },
                            highlight = { if (isDark) Highlight.Default else null },
                            onDrawSurface = {
                                val p = pressProgress
                                val outline = barShape.createOutline(size, layoutDirection, this)
                                drawRect(
                                    Brush.verticalGradient(
                                        0.0f to Color.White.copy(alpha = (if (isDark) 0.12f else 0.16f) * p),
                                        0.6f to Color.Transparent,
                                    ),
                                )
                                if (!isDark) {
                                    drawOutline(
                                        outline = outline,
                                        color = Color.Black.copy(alpha = 0.06f * p),
                                        style = Stroke(width = 0.5.dp.toPx()),
                                    )
                                }
                            },
                        ),
                )
            }
        }
    }
}
