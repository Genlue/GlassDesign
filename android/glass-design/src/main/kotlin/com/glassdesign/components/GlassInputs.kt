package com.glassdesign.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.glassdesign.ffi.GlassCoreBridge
import com.glassdesign.glass.glassCapsuleShape
import com.glassdesign.glass.glassShape
import com.glassdesign.glass.liquidGlassSurface
import com.glassdesign.icons.GlassIcon
import com.glassdesign.theme.GlassTheme
import com.glassdesign.tokens.GlassGeneratedTokens
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun GlassField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    icon: String? = null,
    isError: Boolean = false,
    singleLine: Boolean = true,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val colors = GlassTheme.colors
    val shape = glassShape(GlassGeneratedTokens.Radii.sm)
    val borderColor = if (isError) colors.danger else colors.line

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = GlassGeneratedTokens.Metrics.minTouchTarget)
            .clip(shape)
            .background(colors.surfaceWell, shape)
            .border(0.8.dp, borderColor, shape)
            .padding(horizontal = GlassGeneratedTokens.Spacing.s6, vertical = GlassGeneratedTokens.Spacing.s4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
    ) {
        if (icon != null) {
            GlassIcon(key = icon, size = 16.dp, tint = colors.textTertiary)
        }
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty() && placeholder.isNotEmpty()) {
                Text(
                    text = placeholder,
                    color = colors.textQuaternary,
                    fontSize = GlassGeneratedTokens.Typography.fs13,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = singleLine,
                textStyle = TextStyle(
                    color = colors.textPrimary,
                    fontSize = GlassGeneratedTokens.Typography.fs13,
                ),
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty() && enabled) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .clickable { onValueChange("") },
                contentAlignment = Alignment.Center,
            ) {
                GlassIcon(key = GlassGeneratedTokens.IconKey.X, size = 13.dp, tint = colors.textTertiary)
            }
        }
    }
}

@Composable
fun GlassSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = GlassTheme.strings.raw.searchPlaceholder,
    onSubmit: ((String) -> Unit)? = null,
) {
    GlassField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        placeholder = placeholder,
        icon = GlassGeneratedTokens.IconKey.SEARCH,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit?.invoke(value) }),
    )
}

@Composable
fun GlassTextArea(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    minLines: Int = 3,
) {
    val colors = GlassTheme.colors
    val shape = glassShape(GlassGeneratedTokens.Radii.sm)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 96.dp)
            .clip(shape)
            .background(colors.surfaceWell, shape)
            .border(0.8.dp, colors.line, shape)
            .padding(GlassGeneratedTokens.Spacing.s6),
    ) {
        if (value.isEmpty() && placeholder.isNotEmpty()) {
            Text(
                text = placeholder,
                color = colors.textQuaternary,
                fontSize = GlassGeneratedTokens.Typography.fs13,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            minLines = minLines,
            textStyle = TextStyle(
                color = colors.textPrimary,
                fontSize = GlassGeneratedTokens.Typography.fs13,
            ),
            cursorBrush = SolidColor(colors.accent),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun GlassFormField(
    modifier: Modifier = Modifier,
    label: String? = null,
    hint: String? = null,
    error: String? = null,
    required: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = GlassTheme.colors
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
    ) {
        if (!label.isNullOrBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
            ) {
                Text(
                    text = label,
                    color = colors.textPrimary,
                    fontSize = GlassGeneratedTokens.Typography.fs13,
                    fontWeight = FontWeight.Medium,
                )
                if (required) {
                    Text(
                        text = "*",
                        color = colors.danger,
                        fontSize = GlassGeneratedTokens.Typography.fs13,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        content()
        if (!error.isNullOrBlank()) {
            Text(
                text = error,
                color = colors.danger,
                fontSize = GlassGeneratedTokens.Typography.fs11,
            )
        } else if (!hint.isNullOrBlank()) {
            Text(
                text = hint,
                color = colors.textTertiary,
                fontSize = GlassGeneratedTokens.Typography.fs11,
            )
        }
    }
}

@Composable
fun GlassForm(
    modifier: Modifier = Modifier,
    error: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s6),
    ) {
        content()
        if (!error.isNullOrBlank()) {
            GlassInlineMessage(tone = MessageTone.Danger, title = error)
        }
    }
}

@Composable
fun GlassFormActions(
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    submitLabel: String = GlassTheme.strings.raw.confirm,
    cancelLabel: String? = GlassTheme.strings.raw.cancel,
    onCancel: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3, Alignment.End),
    ) {
        if (cancelLabel != null && onCancel != null) {
            GlassButton(label = cancelLabel, variant = ButtonVariant.Plain, onClick = onCancel)
        }
        GlassButton(label = submitLabel, variant = ButtonVariant.Primary, onClick = onSubmit)
    }
}

@Composable
fun GlassSlider(
    value: Double,
    onValueChange: (Double) -> Unit,
    modifier: Modifier = Modifier,
    min: Double = 0.0,
    max: Double = 100.0,
    step: Double = 1.0,
    label: String? = null,
) {
    val colors = GlassTheme.colors
    val isDark = colors.isDark
    val span = (max - min).coerceAtLeast(1e-6)
    val fraction = ((value - min) / span).toFloat().coerceIn(0f, 1f)
    var isDragging by remember { mutableStateOf(false) }

    val thumbWidth by animateDpAsState(
        targetValue = if (isDragging) 28.dp else 20.dp,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 420f),
        label = "sliderThumbW",
    )
    val thumbHeight by animateDpAsState(
        targetValue = if (isDragging) 22.dp else 16.dp,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 420f),
        label = "sliderThumbH",
    )
    val dragProgress by animateFloatAsState(
        targetValue = if (isDragging) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 400f),
        label = "sliderDragProg",
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = GlassGeneratedTokens.Metrics.minTouchTarget),
        contentAlignment = Alignment.CenterStart,
    ) {
        val density = LocalDensity.current
        val restThumbWidthPx = with(density) { 20.dp.toPx() }
        val trackWidthPx = with(density) { (maxWidth - thumbWidth).coerceAtLeast(1.dp).toPx() }
        val thumbXPx = (fraction * trackWidthPx).roundToInt()
        val currentOnValueChange by rememberUpdatedState(onValueChange)

        fun updateFromPx(xPx: Float) {
            val frac = (xPx / trackWidthPx).coerceIn(0f, 1f)
            val raw = min + frac * span
            currentOnValueChange(GlassCoreBridge.quantize(raw, min, max, step))
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(GlassGeneratedTokens.Metrics.minTouchTarget)
                // Only horizontal drags past touch slop engage the slider so vertical page scrolling
                // and accidental scroll-stopping taps never jump the slider value.
                .pointerInput(min, max, step, trackWidthPx) {
                    detectHorizontalDragGestures(
                        onDragStart = { start ->
                            isDragging = true
                            updateFromPx(start.x - restThumbWidthPx * 0.5f)
                        },
                        onDragEnd = { isDragging = false },
                        onDragCancel = { isDragging = false },
                    ) { change, _ ->
                        change.consume()
                        updateFromPx(change.position.x - restThumbWidthPx * 0.5f)
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(CircleShape)
                    .liquidGlassSurface(
                        shape = CircleShape,
                        tint = if (isDark) Color.White.copy(alpha = 0.13f) else Color(0xFF0F172A).copy(alpha = 0.11f),
                        highlightAlpha = 0.7f,
                        borderWidth = 0.65.dp,
                        innerGlow = false,
                    ),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    colors.accent.copy(alpha = 0.80f),
                                    lerp(colors.accent, Color.White, 0.12f),
                                ),
                            ),
                        ),
                )
            }

            val thumbTint = lerp(
                Color.White.copy(alpha = 0.96f),
                lerp(Color.White, colors.accent, 0.14f).copy(alpha = 0.68f),
                dragProgress,
            )
            Box(
                modifier = Modifier
                    .offset { IntOffset(thumbXPx, 0) }
                    .size(width = thumbWidth, height = thumbHeight)
                    .shadow(
                        elevation = (3f + 5f * dragProgress).dp,
                        shape = CircleShape,
                        clip = false,
                        ambientColor = Color.Black.copy(alpha = 0.20f),
                        spotColor = Color.Black.copy(alpha = 0.26f),
                    )
                    .liquidGlassSurface(
                        shape = CircleShape,
                        tint = thumbTint,
                        highlightAlpha = 1.4f + 0.35f * dragProgress,
                        borderWidth = (0.95f + 0.3f * dragProgress).dp,
                    ),
            )
        }
    }
}

@Composable
fun GlassRangeSlider(
    values: Pair<Double, Double>,
    onValuesChange: (Pair<Double, Double>) -> Unit,
    modifier: Modifier = Modifier,
    min: Double = 0.0,
    max: Double = 100.0,
    step: Double = 1.0,
) {
    val colors = GlassTheme.colors
    val isDark = colors.isDark
    val span = (max - min).coerceAtLeast(1e-6)
    val loFrac = ((values.first - min) / span).toFloat().coerceIn(0f, 1f)
    val hiFrac = ((values.second - min) / span).toFloat().coerceIn(0f, 1f)
    var isDragging by remember { mutableStateOf(false) }
    var draggingLow by remember { mutableStateOf(true) }

    val thumbW by animateDpAsState(
        targetValue = if (isDragging) 26.dp else 20.dp,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 420f),
        label = "rangeThumbW",
    )
    val thumbH by animateDpAsState(
        targetValue = if (isDragging) 21.dp else 16.dp,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 420f),
        label = "rangeThumbH",
    )
    val dragProgress by animateFloatAsState(
        targetValue = if (isDragging) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 400f),
        label = "rangeDragProg",
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = GlassGeneratedTokens.Metrics.minTouchTarget),
        contentAlignment = Alignment.CenterStart,
    ) {
        val density = LocalDensity.current
        val restThumbWidthPx = with(density) { 20.dp.toPx() }
        val trackWidthPx = with(density) { (maxWidth - thumbW).coerceAtLeast(1.dp).toPx() }
        val loX = (loFrac * trackWidthPx).roundToInt()
        val hiX = (hiFrac * trackWidthPx).roundToInt()
        val currentValues by rememberUpdatedState(values)
        val currentOnValuesChange by rememberUpdatedState(onValuesChange)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(GlassGeneratedTokens.Metrics.minTouchTarget)
                // Horizontal-only drag avoids stealing vertical scroll gestures from parent containers.
                .pointerInput(min, max, step, trackWidthPx) {
                    detectHorizontalDragGestures(
                        onDragStart = { start ->
                            isDragging = true
                            val x = (start.x - restThumbWidthPx * 0.5f) / trackWidthPx
                            val raw = min + x.coerceIn(0f, 1f) * span
                            val cur = currentValues
                            draggingLow = abs(raw - cur.first) <= abs(raw - cur.second)
                        },
                        onDragEnd = { isDragging = false },
                        onDragCancel = { isDragging = false },
                    ) { change, _ ->
                        change.consume()
                        val x = ((change.position.x - restThumbWidthPx * 0.5f) / trackWidthPx).coerceIn(0f, 1f)
                        val target = min + x * span
                        val cur = currentValues
                        val pair = if (draggingLow) {
                            GlassCoreBridge.normalizeRange(target, cur.second, min, max, step)
                        } else {
                            GlassCoreBridge.normalizeRange(cur.first, target, min, max, step)
                        }
                        currentOnValuesChange(pair.lo to pair.hi)
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(CircleShape)
                    .liquidGlassSurface(
                        shape = CircleShape,
                        tint = if (isDark) Color.White.copy(alpha = 0.13f) else Color(0xFF0F172A).copy(alpha = 0.11f),
                        highlightAlpha = 0.7f,
                        borderWidth = 0.65.dp,
                        innerGlow = false,
                    ),
            ) {
                Box(
                    modifier = Modifier
                        .offset { IntOffset(loX + with(density) { (thumbW * 0.5f).roundToPx() }, 0) }
                        .width(with(density) { ((hiX - loX).coerceAtLeast(0)).toDp() })
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    colors.accent.copy(alpha = 0.80f),
                                    lerp(colors.accent, Color.White, 0.12f),
                                ),
                            ),
                        ),
                )
            }

            val thumbTint = lerp(
                Color.White.copy(alpha = 0.96f),
                lerp(Color.White, colors.accent, 0.14f).copy(alpha = 0.68f),
                dragProgress,
            )
            listOf(loX, hiX).forEach { thumbOffsetX ->
                Box(
                    modifier = Modifier
                        .offset { IntOffset(thumbOffsetX, 0) }
                        .size(width = thumbW, height = thumbH)
                        .shadow(
                            elevation = (3f + 5f * dragProgress).dp,
                            shape = CircleShape,
                            clip = false,
                            ambientColor = Color.Black.copy(alpha = 0.20f),
                            spotColor = Color.Black.copy(alpha = 0.26f),
                        )
                        .liquidGlassSurface(
                            shape = CircleShape,
                            tint = thumbTint,
                            highlightAlpha = 1.4f + 0.35f * dragProgress,
                            borderWidth = (0.95f + 0.3f * dragProgress).dp,
                        ),
                )
            }
        }
    }
}

@Composable
fun GlassStepper(
    value: Double,
    onValueChange: (Double) -> Unit,
    modifier: Modifier = Modifier,
    min: Double = 0.0,
    max: Double = 100.0,
    step: Double = 1.0,
) {
    val colors = GlassTheme.colors
    val shape = glassCapsuleShape()
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = GlassGeneratedTokens.Metrics.minTouchTarget)
            .clip(shape)
            .background(colors.surfaceControl, shape)
            .border(0.5.dp, colors.line, shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassIconButton(
            icon = GlassGeneratedTokens.IconKey.MINUS,
            label = "Decrease",
            variant = IconButtonVariant.Plain,
            disabled = value <= min,
            onClick = { onValueChange(GlassCoreBridge.quantize(value - step, min, max, step)) },
        )
        Text(
            text = if (step >= 1.0) value.roundToInt().toString() else "%.2f".format(value),
            color = colors.textPrimary,
            fontSize = GlassGeneratedTokens.Typography.fs13,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = GlassGeneratedTokens.Spacing.s4),
        )
        GlassIconButton(
            icon = GlassGeneratedTokens.IconKey.PLUS,
            label = "Increase",
            variant = IconButtonVariant.Plain,
            disabled = value >= max,
            onClick = { onValueChange(GlassCoreBridge.quantize(value + step, min, max, step)) },
        )
    }
}

@Composable
fun GlassNumberField(
    value: Double,
    onValueChange: (Double) -> Unit,
    modifier: Modifier = Modifier,
    min: Double = 0.0,
    max: Double = 999.0,
    step: Double = 1.0,
    label: String? = null,
) {
    var draft by remember(value) {
        mutableStateOf(if (step >= 1.0) value.roundToInt().toString() else value.toString())
    }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
    ) {
        GlassField(
            value = draft,
            onValueChange = { raw ->
                draft = raw
                raw.toDoubleOrNull()?.let { parsed ->
                    onValueChange(GlassCoreBridge.quantize(parsed, min, max, step))
                }
            },
            placeholder = label.orEmpty(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Done,
            ),
            modifier = Modifier.weight(1f),
        )
        GlassStepper(
            value = value,
            onValueChange = onValueChange,
            min = min,
            max = max,
            step = step,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GlassTokenField(
    tokens: List<String>,
    onTokensChange: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    maxTokens: Int = 8,
) {
    val colors = GlassTheme.colors
    var draft by remember { mutableStateOf("") }
    val shape = glassShape(GlassGeneratedTokens.Radii.sm)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceWell, shape)
            .border(0.8.dp, colors.line, shape)
            .padding(GlassGeneratedTokens.Spacing.s4),
        verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
    ) {
        if (tokens.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
                verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
            ) {
                tokens.forEach { token ->
                    GlassChip(
                        label = token,
                        removable = true,
                        onRemove = { onTokensChange(tokens.filterNot { it == token }) },
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
        ) {
            Box(modifier = Modifier.weight(1f).defaultMinSize(minHeight = 36.dp), contentAlignment = Alignment.CenterStart) {
                if (draft.isEmpty() && placeholder.isNotEmpty()) {
                    Text(
                        text = placeholder,
                        color = colors.textQuaternary,
                        fontSize = GlassGeneratedTokens.Typography.fs13,
                    )
                }
                BasicTextField(
                    value = draft,
                    onValueChange = { next ->
                        if (next.any { it == ',' || it == '，' || it == '\n' }) {
                            val merged = GlassCoreBridge.mergeTokens(tokens, next, maxTokens)
                            onTokensChange(merged)
                            draft = ""
                        } else {
                            draft = next
                        }
                    },
                    singleLine = true,
                    textStyle = TextStyle(color = colors.textPrimary, fontSize = GlassGeneratedTokens.Typography.fs13),
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        if (draft.isNotBlank()) {
                            onTokensChange(GlassCoreBridge.mergeTokens(tokens, draft, maxTokens))
                            draft = ""
                        }
                    }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (draft.isNotBlank()) {
                GlassButton(
                    label = "+",
                    variant = ButtonVariant.Tonal,
                    onClick = {
                        onTokensChange(GlassCoreBridge.mergeTokens(tokens, draft, maxTokens))
                        draft = ""
                    },
                )
            }
        }
    }
}

data class ComboboxOption(
    val value: String,
    val label: String,
    val hint: String? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassCombobox(
    options: List<ComboboxOption>,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = GlassTheme.strings.raw.selectPlaceholder,
    allowCustom: Boolean = false,
) {
    val colors = GlassTheme.colors
    var open by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val selectedLabel = options.firstOrNull { it.value == value }?.label ?: value.ifBlank { placeholder }
    val shape = glassShape(GlassGeneratedTokens.Radii.sm)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = GlassGeneratedTokens.Metrics.minTouchTarget)
            .clip(shape)
            .background(colors.surfaceControl, shape)
            .border(0.5.dp, colors.line, shape)
            .clickable { open = true }
            .padding(horizontal = GlassGeneratedTokens.Spacing.s6),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = selectedLabel,
            color = if (value.isBlank()) colors.textTertiary else colors.textPrimary,
            fontSize = GlassGeneratedTokens.Typography.fs13,
        )
        GlassIcon(key = GlassGeneratedTokens.IconKey.CHEVRON_DOWN, size = 16.dp, tint = colors.textSecondary)
    }

    if (open) {
        val filtered = remember(options, query) {
            val q = query.trim().lowercase()
            if (q.isEmpty()) options else options.filter {
                it.label.lowercase().contains(q) || it.value.lowercase().contains(q) ||
                    (it.hint?.lowercase()?.contains(q) == true)
            }
        }
        ModalBottomSheet(
            onDismissRequest = { open = false },
            containerColor = colors.surfaceElevated,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = GlassGeneratedTokens.Spacing.s7, vertical = GlassGeneratedTokens.Spacing.s4),
                verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s4),
            ) {
                GlassSearchField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = placeholder,
                )
                if (filtered.isEmpty() && allowCustom && query.isNotBlank()) {
                    GlassButton(
                        label = "${GlassTheme.strings.raw.confirm}: ${query.trim()}",
                        variant = ButtonVariant.Primary,
                        onClick = {
                            onValueChange(query.trim())
                            query = ""
                            open = false
                        },
                    )
                } else if (filtered.isEmpty()) {
                    Text(
                        text = GlassTheme.strings.raw.noResults,
                        color = colors.textTertiary,
                        fontSize = GlassGeneratedTokens.Typography.fs13,
                        modifier = Modifier.padding(vertical = GlassGeneratedTokens.Spacing.s6),
                    )
                } else {
                    filtered.forEach { opt ->
                        val active = opt.value == value
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = GlassGeneratedTokens.Metrics.minTouchTarget)
                                .clip(glassShape(GlassGeneratedTokens.Radii.sm))
                                .background(if (active) colors.accentSoft else colors.surfaceWell)
                                .clickable {
                                    onValueChange(opt.value)
                                    query = ""
                                    open = false
                                }
                                .padding(horizontal = GlassGeneratedTokens.Spacing.s6),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = opt.label,
                                color = if (active) colors.accent else colors.textPrimary,
                                fontSize = GlassGeneratedTokens.Typography.fs15,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            )
                            if (opt.hint != null) {
                                Text(
                                    text = opt.hint,
                                    color = colors.textTertiary,
                                    fontSize = GlassGeneratedTokens.Typography.fs12,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(GlassGeneratedTokens.Spacing.s6))
            }
        }
    }
}
