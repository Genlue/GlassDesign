package com.glassdesign.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glassdesign.glass.BottomBarSquircleShape
import com.glassdesign.glass.LocalCrystalBackdrop
import com.glassdesign.glass.SurfaceKind
import com.glassdesign.glass.glassCapsuleShape
import com.glassdesign.glass.glassShape
import com.glassdesign.glass.liquidGlass
import com.glassdesign.glass.liquidGlassSurface
import com.glassdesign.icons.GlassIcon
import com.glassdesign.theme.GlassTheme
import com.glassdesign.tokens.GlassGeneratedTokens
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicLong

enum class MessageTone {
    Info,
    Success,
    Warning,
    Danger,
}

data class ToastItem(
    val id: Long,
    val message: String,
    val tone: MessageTone = MessageTone.Info,
)

@Stable
class GlassToastState {
    private val nextId = AtomicLong(1L)
    val items = mutableStateListOf<ToastItem>()

    fun show(message: String, tone: MessageTone = MessageTone.Info) {
        val id = nextId.getAndIncrement()
        items.add(ToastItem(id = id, message = message, tone = tone))
    }

    fun dismiss(id: Long) {
        items.removeAll { it.id == id }
    }
}

@Composable
fun rememberGlassToastState(): GlassToastState = remember { GlassToastState() }

val LocalGlassToast = compositionLocalOf<GlassToastState?> { null }

@Composable
fun GlassToastHost(
    state: GlassToastState,
    modifier: Modifier = Modifier,
) {
    val colors = GlassTheme.colors
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val current = state.items.lastOrNull()

    LaunchedEffect(current?.id) {
        if (current != null) {
            delay(GlassGeneratedTokens.Motion.TOAST_STAY_MS)
            state.dismiss(current.id)
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = navBottom + 92.dp, start = GlassGeneratedTokens.Spacing.s7, end = GlassGeneratedTokens.Spacing.s7),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(
            visible = current != null,
            enter = fadeIn(tween(GlassGeneratedTokens.Motion.DUR_2_MS)) +
                slideInVertically(tween(GlassGeneratedTokens.Motion.DUR_2_MS)) { it / 2 },
            exit = fadeOut(tween(GlassGeneratedTokens.Motion.TOAST_EXIT_MS.toInt())) +
                slideOutVertically(tween(GlassGeneratedTokens.Motion.TOAST_EXIT_MS.toInt())) { it / 2 },
        ) {
            current?.let { item ->
                val (icon, tint) = when (item.tone) {
                    MessageTone.Info -> GlassGeneratedTokens.IconKey.INFO to colors.accent
                    MessageTone.Success -> GlassGeneratedTokens.IconKey.CIRCLE_CHECK to colors.success
                    MessageTone.Warning -> GlassGeneratedTokens.IconKey.TRIANGLE_ALERT to colors.warning
                    MessageTone.Danger -> GlassGeneratedTokens.IconKey.X_CIRCLE to colors.danger
                }
                val colors = GlassTheme.colors
                val crystalBackdrop = LocalCrystalBackdrop.current
                val toastShape = remember { BottomBarSquircleShape(CornerSize(50), smoothing = 0.6f) }
                val toastOptics = GlassTheme.optics.opticsFor(SurfaceKind.Toast)
                val toastTint = if (crystalBackdrop != null) {
                    colors.glassRgb.copy(alpha = if (colors.isDark) 0.56f else 0.68f)
                } else {
                    colors.surfaceControlSolid.copy(alpha = 0.94f)
                }
                val toastMod = if (crystalBackdrop != null) {
                    Modifier.liquidGlass(
                        backdrop = crystalBackdrop,
                        shape = toastShape,
                        blurRadius = 18.dp,
                        refractionHeight = maxOf(8f, toastOptics.band.toFloat() * 0.65f).dp,
                        refractionAmount = maxOf(8f, toastOptics.amount.toFloat() * 0.8f).dp,
                        tint = toastTint,
                        vibrancySaturation = 1.60f,
                        highlightAlpha = if (colors.isDark) 0.90f else 1f,
                        drawShadow = false,
                        depthEffect = 0.16f,
                        chromaticAberration = toastOptics.dispersion.toFloat().coerceIn(0f, 0.35f),
                        innerGlowAlpha = 1f,
                    )
                } else {
                    Modifier.liquidGlassSurface(
                        shape = toastShape,
                        tint = toastTint,
                        highlightAlpha = if (colors.isDark) 0.88f else 0.96f,
                    )
                }
                Row(
                    modifier = Modifier
                        .shadow(
                            elevation = 10.dp,
                            shape = toastShape,
                            clip = false,
                            ambientColor = Color.Black.copy(alpha = if (colors.isDark) 0.24f else 0.12f),
                            spotColor = Color.Black.copy(alpha = if (colors.isDark) 0.30f else 0.16f),
                        )
                        .then(toastMod)
                        .padding(horizontal = GlassGeneratedTokens.Spacing.s7, vertical = GlassGeneratedTokens.Spacing.s4),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
                ) {
                    GlassIcon(key = icon, size = 16.dp, tint = tint)
                    Text(
                        text = item.message,
                        color = colors.textGlass1,
                        fontSize = GlassGeneratedTokens.Typography.fs13,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
fun GlassInlineMessage(
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    tone: MessageTone = MessageTone.Info,
    dismissible: Boolean = false,
    onDismiss: (() -> Unit)? = null,
) {
    val colors = GlassTheme.colors
    val (bg, accent, icon) = when (tone) {
        MessageTone.Info -> Triple(colors.accentSoft, colors.accent, GlassGeneratedTokens.IconKey.INFO)
        MessageTone.Success -> Triple(colors.success.copy(alpha = 0.14f), colors.success, GlassGeneratedTokens.IconKey.CIRCLE_CHECK)
        MessageTone.Warning -> Triple(colors.warning.copy(alpha = 0.16f), colors.warning, GlassGeneratedTokens.IconKey.TRIANGLE_ALERT)
        MessageTone.Danger -> Triple(colors.dangerSoft, colors.danger, GlassGeneratedTokens.IconKey.X_CIRCLE)
    }
    val shape = glassShape(GlassGeneratedTokens.Radii.md)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg, shape)
            .border(0.5.dp, accent.copy(alpha = 0.35f), shape)
            .padding(GlassGeneratedTokens.Spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s4),
    ) {
        GlassIcon(key = icon, size = 18.dp, tint = accent)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                color = colors.textPrimary,
                fontSize = GlassGeneratedTokens.Typography.fs13,
                fontWeight = FontWeight.SemiBold,
            )
            if (!description.isNullOrBlank()) {
                Text(
                    text = description,
                    color = colors.textSecondary,
                    fontSize = GlassGeneratedTokens.Typography.fs12,
                )
            }
        }
        if (dismissible && onDismiss != null) {
            GlassIconButton(
                icon = GlassGeneratedTokens.IconKey.X,
                label = GlassTheme.strings.raw.close,
                variant = IconButtonVariant.Plain,
                onClick = onDismiss,
            )
        }
    }
}

@Composable
fun GlassProgress(
    value: Float,
    modifier: Modifier = Modifier,
    label: String? = null,
) {
    val colors = GlassTheme.colors
    val clamped = (value / 100f).coerceIn(0f, 1f)
    val shape = glassCapsuleShape()
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
    ) {
        if (!label.isNullOrBlank()) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(label, color = colors.textSecondary, fontSize = GlassGeneratedTokens.Typography.fs12)
                Text("${value.toInt()}%", color = colors.textTertiary, fontSize = GlassGeneratedTokens.Typography.fs12)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(shape)
                .background(colors.surfaceControlActive, shape),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(clamped)
                    .height(6.dp)
                    .clip(shape)
                    .background(colors.accent, shape),
            )
        }
    }
}

enum class RingSize(val dp: Dp, val stroke: Dp) {
    Sm(28.dp, 3.dp),
    Md(40.dp, 3.5.dp),
    Lg(56.dp, 4.5.dp),
}

@Composable
fun GlassProgressRing(
    value: Float,
    modifier: Modifier = Modifier,
    size: RingSize = RingSize.Md,
    label: String? = null,
) {
    val colors = GlassTheme.colors
    val sweep = (value / 100f).coerceIn(0f, 1f) * 360f
    Box(modifier = modifier.size(size.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(size.dp)) {
            val strokePx = size.stroke.toPx()
            drawArc(
                color = colors.surfaceControlActive,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
            drawArc(
                color = colors.accent,
                startAngle = -90f,
                sweepAngle = sweep,
                useCenter = false,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
        }
        if (size != RingSize.Sm) {
            Text(
                text = "${value.toInt()}%",
                color = colors.textPrimary,
                fontSize = GlassGeneratedTokens.Typography.fs11,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
fun GlassSpinner(
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
) {
    val colors = GlassTheme.colors
    val transition = rememberInfiniteTransition(label = "spinner")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "spinnerAngle",
    )
    Canvas(modifier = modifier.size(size)) {
        drawArc(
            color = colors.accent,
            startAngle = angle,
            sweepAngle = 250f,
            useCenter = false,
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

@Composable
fun GlassSkeleton(
    modifier: Modifier = Modifier,
    width: Dp = 180.dp,
    height: Dp = 12.dp,
    lines: Int = 1,
) {
    val colors = GlassTheme.colors
    val transition = rememberInfiniteTransition(label = "skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "skeletonAlpha",
    )
    val shape = glassCapsuleShape()
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
    ) {
        repeat(lines.coerceAtLeast(1)) { idx ->
            val factor = if (lines > 1 && idx == lines - 1) 0.68f else 1f
            Box(
                modifier = Modifier
                    .width(width * factor)
                    .height(height)
                    .clip(shape)
                    .background(colors.surfaceControlActive.copy(alpha = alpha), shape),
            )
        }
    }
}

@Composable
fun GlassEmpty(
    title: String = GlassTheme.strings.raw.emptyDefault,
    modifier: Modifier = Modifier,
    description: String? = null,
    icon: String = GlassGeneratedTokens.IconKey.LAYERS,
) {
    val colors = GlassTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = GlassGeneratedTokens.Spacing.s8),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
    ) {
        GlassIcon(key = icon, size = 28.dp, tint = colors.textTertiary)
        Text(
            text = title,
            color = colors.textPrimary,
            fontSize = GlassGeneratedTokens.Typography.fs15,
            fontWeight = FontWeight.SemiBold,
        )
        if (!description.isNullOrBlank()) {
            Text(
                text = description,
                color = colors.textTertiary,
                fontSize = GlassGeneratedTokens.Typography.fs12,
            )
        }
    }
}
