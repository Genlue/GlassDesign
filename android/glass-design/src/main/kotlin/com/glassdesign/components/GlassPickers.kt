package com.glassdesign.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.glassdesign.ffi.FfiDate
import com.glassdesign.ffi.GlassCoreBridge
import com.glassdesign.glass.SurfaceKind
import com.glassdesign.glass.glassCapsuleShape
import com.glassdesign.glass.glassShape
import com.glassdesign.glass.glassSurface
import com.glassdesign.icons.GlassIcon
import com.glassdesign.theme.GlassAccentPreset
import com.glassdesign.theme.GlassEffectsTier
import com.glassdesign.theme.GlassTheme
import com.glassdesign.theme.ThemeMode
import com.glassdesign.theme.glassAccentPresets
import com.glassdesign.tokens.GlassGeneratedTokens
import kotlin.math.roundToInt

data class SelectOption(
    val value: String,
    val label: String,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassSelect(
    options: List<SelectOption>,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = GlassTheme.strings.raw.selectPlaceholder,
) {
    val colors = GlassTheme.colors
    val widthClass = rememberGlassWidthSizeClass()
    var open by remember { mutableStateOf(false) }
    val selectedLabel = options.firstOrNull { it.value == value }?.label ?: placeholder
    val shape = glassShape(GlassGeneratedTokens.Radii.sm)

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .defaultMinSize(minWidth = 140.dp, minHeight = GlassGeneratedTokens.Metrics.minTouchTarget)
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
                color = colors.textPrimary,
                fontSize = GlassGeneratedTokens.Typography.fs13,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.width(GlassGeneratedTokens.Spacing.s4))
            GlassIcon(key = GlassGeneratedTokens.IconKey.CHEVRON_DOWN, size = 15.dp, tint = colors.textSecondary)
        }

        if (open) {
            if (widthClass == WindowWidthSizeClass.Compact) {
                ModalBottomSheet(
                    onDismissRequest = { open = false },
                    containerColor = colors.surfaceElevated,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = GlassGeneratedTokens.Spacing.s7, vertical = GlassGeneratedTokens.Spacing.s4),
                        verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
                    ) {
                        options.forEach { opt ->
                            SelectOptionRow(
                                option = opt,
                                selected = opt.value == value,
                                onClick = {
                                    onValueChange(opt.value)
                                    open = false
                                },
                            )
                        }
                        Spacer(Modifier.height(GlassGeneratedTokens.Spacing.s6))
                    }
                }
            } else {
                DropdownMenu(
                    expanded = open,
                    onDismissRequest = { open = false },
                    modifier = Modifier
                        .glassSurface(surface = SurfaceKind.Menu, backdrop = null)
                        .padding(GlassGeneratedTokens.Spacing.s2),
                ) {
                    options.forEach { opt ->
                        SelectOptionRow(
                            option = opt,
                            selected = opt.value == value,
                            onClick = {
                                onValueChange(opt.value)
                                open = false
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectOptionRow(
    option: SelectOption,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = GlassTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = GlassGeneratedTokens.Metrics.minTouchTarget, minWidth = 180.dp)
            .clip(glassShape(GlassGeneratedTokens.Radii.sm))
            .background(if (selected) colors.accentSoft else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = GlassGeneratedTokens.Spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = option.label,
            color = if (selected) colors.accent else colors.textPrimary,
            fontSize = GlassGeneratedTokens.Typography.fs15,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
        if (selected) {
            GlassIcon(key = GlassGeneratedTokens.IconKey.CHECK, size = 16.dp, tint = colors.accent)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassDatePicker(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    minDate: String? = null,
    maxDate: String? = null,
) {
    val colors = GlassTheme.colors
    val strings = GlassTheme.strings
    var open by remember { mutableStateOf(false) }
    val parsed = remember(value) { GlassCoreBridge.parseDate(value) ?: FfiDate(2026, 11u, 20u) }
    var viewYear by remember(parsed) { mutableIntStateOf(parsed.year) }
    var viewMonth by remember(parsed) { mutableIntStateOf(parsed.month.toInt()) }

    val shape = glassShape(GlassGeneratedTokens.Radii.sm)
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = GlassGeneratedTokens.Metrics.minTouchTarget)
            .clip(shape)
            .background(colors.surfaceControl, shape)
            .border(0.5.dp, colors.line, shape)
            .clickable { open = true }
            .padding(horizontal = GlassGeneratedTokens.Spacing.s6),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
    ) {
        GlassIcon(key = GlassGeneratedTokens.IconKey.CALENDAR_RANGE, size = 16.dp, tint = colors.accent)
        Text(
            text = value.ifBlank { strings.raw.pickDate },
            color = if (value.isBlank()) colors.textTertiary else colors.textPrimary,
            fontSize = GlassGeneratedTokens.Typography.fs13,
            fontWeight = FontWeight.Medium,
        )
    }

    if (open) {
        ModalBottomSheet(
            onDismissRequest = { open = false },
            containerColor = colors.surfaceElevated,
        ) {
            CalendarSheetContent(
                year = viewYear,
                month = viewMonth,
                selectedKeys = setOf(value),
                minDate = minDate,
                maxDate = maxDate,
                onPrevMonth = {
                    val prev = GlassCoreBridge.addMonths(FfiDate(viewYear, viewMonth.toUInt(), 1u), -1)
                    viewYear = prev.year
                    viewMonth = prev.month.toInt()
                },
                onNextMonth = {
                    val next = GlassCoreBridge.addMonths(FfiDate(viewYear, viewMonth.toUInt(), 1u), 1)
                    viewYear = next.year
                    viewMonth = next.month.toInt()
                },
                onPickDay = { key ->
                    onValueChange(key)
                    open = false
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassDateRangePicker(
    range: Pair<String, String>,
    onRangeChange: (Pair<String, String>) -> Unit,
    modifier: Modifier = Modifier,
    minDate: String? = null,
    maxDate: String? = null,
) {
    val colors = GlassTheme.colors
    val strings = GlassTheme.strings
    var open by remember { mutableStateOf(false) }
    var pendingStart by remember { mutableStateOf<FfiDate?>(null) }
    val initial = remember(range.first) { GlassCoreBridge.parseDate(range.first) ?: FfiDate(2026, 11u, 14u) }
    var viewYear by remember(initial) { mutableIntStateOf(initial.year) }
    var viewMonth by remember(initial) { mutableIntStateOf(initial.month.toInt()) }

    val shape = glassShape(GlassGeneratedTokens.Radii.sm)
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = GlassGeneratedTokens.Metrics.minTouchTarget)
            .clip(shape)
            .background(colors.surfaceControl, shape)
            .border(0.5.dp, colors.line, shape)
            .clickable { open = true }
            .padding(horizontal = GlassGeneratedTokens.Spacing.s6),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
    ) {
        GlassIcon(key = GlassGeneratedTokens.IconKey.CALENDAR_RANGE, size = 16.dp, tint = colors.accent)
        Text(
            text = "${range.first} → ${range.second}",
            color = colors.textPrimary,
            fontSize = GlassGeneratedTokens.Typography.fs13,
            fontWeight = FontWeight.Medium,
        )
    }

    if (open) {
        ModalBottomSheet(
            onDismissRequest = {
                pendingStart = null
                open = false
            },
            containerColor = colors.surfaceElevated,
        ) {
            CalendarSheetContent(
                year = viewYear,
                month = viewMonth,
                selectedKeys = setOf(range.first, range.second, pendingStart?.let { GlassCoreBridge.formatDate(it) }.orEmpty()),
                rangeStartKey = range.first,
                rangeEndKey = range.second,
                minDate = minDate,
                maxDate = maxDate,
                onPrevMonth = {
                    val prev = GlassCoreBridge.addMonths(FfiDate(viewYear, viewMonth.toUInt(), 1u), -1)
                    viewYear = prev.year
                    viewMonth = prev.month.toInt()
                },
                onNextMonth = {
                    val next = GlassCoreBridge.addMonths(FfiDate(viewYear, viewMonth.toUInt(), 1u), 1)
                    viewYear = next.year
                    viewMonth = next.month.toInt()
                },
                onPickDay = { key ->
                    val clicked = GlassCoreBridge.parseDate(key) ?: return@CalendarSheetContent
                    val first = pendingStart
                    if (first == null) {
                        pendingStart = clicked
                    } else {
                        val ordered = GlassCoreBridge.orderDates(first, clicked)
                        onRangeChange(
                            GlassCoreBridge.formatDate(ordered.start) to
                                GlassCoreBridge.formatDate(ordered.end),
                        )
                        pendingStart = null
                        open = false
                    }
                },
            )
        }
    }
}

@Composable
private fun CalendarSheetContent(
    year: Int,
    month: Int,
    selectedKeys: Set<String>,
    rangeStartKey: String? = null,
    rangeEndKey: String? = null,
    minDate: String?,
    maxDate: String?,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onPickDay: (String) -> Unit,
) {
    val colors = GlassTheme.colors
    val strings = GlassTheme.strings
    val grid = remember(year, month) { GlassCoreBridge.calendarGrid(year, month) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = GlassGeneratedTokens.Spacing.s7, vertical = GlassGeneratedTokens.Spacing.s4),
        verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s4),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            GlassIconButton(
                icon = GlassGeneratedTokens.IconKey.CHEVRON_LEFT,
                label = strings.raw.prevMonth,
                onClick = onPrevMonth,
            )
            Text(
                text = strings.fill(strings.raw.monthYearFmt, "y" to year.toString(), "m" to month.toString()),
                color = colors.textPrimary,
                fontSize = GlassGeneratedTokens.Typography.fs17,
                fontWeight = FontWeight.SemiBold,
            )
            GlassIconButton(
                icon = GlassGeneratedTokens.IconKey.CHEVRON_RIGHT,
                label = strings.raw.nextMonth,
                onClick = onNextMonth,
            )
        }

        Row(modifier = Modifier.fillMaxWidth()) {
            strings.raw.weekdays.forEach { wd ->
                Text(
                    text = wd,
                    color = colors.textTertiary,
                    fontSize = GlassGeneratedTokens.Typography.fs11,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        for (row in 0 until 6) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for (col in 0 until 7) {
                    val cell = grid[row * 7 + col]
                    val inBounds = (minDate == null || cell.key >= minDate) &&
                        (maxDate == null || cell.key <= maxDate)
                    val isSelected = cell.key in selectedKeys
                    val inRange = rangeStartKey != null && rangeEndKey != null &&
                        cell.key >= rangeStartKey && cell.key <= rangeEndKey

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 44.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isSelected -> colors.accent
                                    inRange -> colors.accentSoft
                                    else -> Color.Transparent
                                },
                                CircleShape,
                            )
                            .clickable(enabled = inBounds) { onPickDay(cell.key) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = cell.day.toString(),
                            color = when {
                                isSelected -> colors.textOnAccent
                                !inBounds -> colors.textQuaternary
                                !cell.inMonth -> colors.textTertiary
                                else -> colors.textPrimary
                            },
                            fontSize = GlassGeneratedTokens.Typography.fs13,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(GlassGeneratedTokens.Spacing.s6))
    }
}

@Composable
fun GlassTimePicker(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    hour12: Boolean = false,
    showSeconds: Boolean = false,
    stepSeconds: Int = 1,
) {
    val colors = GlassTheme.colors
    val strings = GlassTheme.strings
    val totalSecs = remember(value) { GlassCoreBridge.parseTime(value) ?: 9 * 3600 + 30 * 60 }
    val hours = totalSecs / 3600
    val mins = (totalSecs / 60) % 60
    val secs = totalSecs % 60

    fun emit(h: Int, m: Int, s: Int) {
        val next = ((h.mod(24)) * 3600) + ((m.mod(60)) * 60) + (s.mod(60))
        val snapped = if (showSeconds && stepSeconds > 1) {
            GlassCoreBridge.snapTime(next, stepSeconds)
        } else {
            next
        }
        onValueChange(GlassCoreBridge.formatTime(snapped, showSeconds))
    }

    Row(
        modifier = modifier
            .clip(glassShape(GlassGeneratedTokens.Radii.sm))
            .background(colors.surfaceControl)
            .border(0.5.dp, colors.line, glassShape(GlassGeneratedTokens.Radii.sm))
            .padding(horizontal = GlassGeneratedTokens.Spacing.s3, vertical = GlassGeneratedTokens.Spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
    ) {
        GlassIcon(key = GlassGeneratedTokens.IconKey.CLOCK, size = 15.dp, tint = colors.accent)
        val displayH = if (hour12) ((hours % 12).let { if (it == 0) 12 else it }) else hours
        TimeSegmentSpinner(
            valueText = "%02d".format(displayH),
            onInc = { emit(hours + 1, mins, secs) },
            onDec = { emit(hours - 1, mins, secs) },
        )
        Text(":", color = colors.textTertiary, fontWeight = FontWeight.Bold)
        TimeSegmentSpinner(
            valueText = "%02d".format(mins),
            onInc = { emit(hours, mins + 1, secs) },
            onDec = { emit(hours, mins - 1, secs) },
        )
        if (showSeconds) {
            Text(":", color = colors.textTertiary, fontWeight = FontWeight.Bold)
            TimeSegmentSpinner(
                valueText = "%02d".format(secs),
                onInc = { emit(hours, mins, secs + stepSeconds.coerceAtLeast(1)) },
                onDec = { emit(hours, mins, secs - stepSeconds.coerceAtLeast(1)) },
            )
        }
        if (hour12) {
            val isPm = hours >= 12
            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = 36.dp)
                    .clip(glassCapsuleShape())
                    .background(colors.accentSoft)
                    .clickable { emit((hours + 12) % 24, mins, secs) }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (isPm) strings.raw.pm else strings.raw.am,
                    color = colors.accent,
                    fontSize = GlassGeneratedTokens.Typography.fs11,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun TimeSegmentSpinner(
    valueText: String,
    onInc: () -> Unit,
    onDec: () -> Unit,
) {
    val colors = GlassTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .clickable(onClick = onDec),
            contentAlignment = Alignment.Center,
        ) {
            GlassIcon(key = GlassGeneratedTokens.IconKey.CHEVRON_DOWN, size = 12.dp, tint = colors.textSecondary)
        }
        Text(
            text = valueText,
            color = colors.textPrimary,
            fontSize = GlassGeneratedTokens.Typography.fs13,
            fontWeight = FontWeight.SemiBold,
        )
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .clickable(onClick = onInc),
            contentAlignment = Alignment.Center,
        ) {
            GlassIcon(key = GlassGeneratedTokens.IconKey.CHEVRON_UP, size = 12.dp, tint = colors.textSecondary)
        }
    }
}

@Composable
fun GlassTimeRangePicker(
    start: String,
    end: String,
    onRangeChange: (Pair<String, String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = GlassTheme.strings
    val overnight = remember(start, end) { GlassCoreBridge.crossesMidnight(start, end) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassTimePicker(value = start, onValueChange = { onRangeChange(it to end) })
            Text("→", color = GlassTheme.colors.textTertiary)
            GlassTimePicker(value = end, onValueChange = { onRangeChange(start to it) })
        }
        if (overnight) {
            GlassBadge(label = strings.raw.crossesMidnight, variant = BadgeVariant.Accent)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GlassSwatches(
    selectedHex: String,
    onSelectHex: (String) -> Unit,
    modifier: Modifier = Modifier,
    presets: List<GlassAccentPreset> = remember { glassAccentPresets() },
) {
    val colors = GlassTheme.colors
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
        verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
    ) {
        presets.forEach { preset ->
            val selected = preset.hex.equals(selectedHex, ignoreCase = true)
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable { onSelectHex(preset.hex) },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(if (selected) 34.dp else 30.dp)
                        .clip(CircleShape)
                        .background(preset.color, CircleShape)
                        .border(
                            width = if (selected) 2.5.dp else 1.dp,
                            color = if (selected) colors.textPrimary else colors.lineStrong,
                            shape = CircleShape,
                        ),
                ) {
                    if (selected) {
                        Box(modifier = Modifier.align(Alignment.Center)) {
                            GlassIcon(
                                key = GlassGeneratedTokens.IconKey.CHECK,
                                size = 14.dp,
                                tint = Color.White,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GlassColorPicker(
    hex: String,
    onHexChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    presets: List<GlassAccentPreset> = remember { glassAccentPresets() },
) {
    val colors = GlassTheme.colors
    val colorState = remember(hex) {
        GlassCoreBridge.colorResultFromHex(hex) ?: GlassCoreBridge.colorResultFromHsv(211.0, 0.96, 1.0, 1.0)
    }
    val hueColor = remember(colorState.h) {
        val pure = GlassCoreBridge.colorResultFromHsv(colorState.h, 1.0, 1.0, 1.0)
        Color(pure.rgba.r.toInt(), pure.rgba.g.toInt(), pure.rgba.b.toInt())
    }
    val padShape = glassShape(GlassGeneratedTokens.Radii.md)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s4),
    ) {
        // 2D Saturation × Value pad
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
                .clip(padShape)
                .border(0.5.dp, colors.line, padShape)
                .pointerInput(colorState.h, colorState.a) {
                    detectTapGestures { pos ->
                        val s = (pos.x / size.width).coerceIn(0f, 1f).toDouble()
                        val v = (1f - pos.y / size.height).coerceIn(0f, 1f).toDouble()
                        onHexChange(GlassCoreBridge.colorResultFromHsv(colorState.h, s, v, colorState.a).hexRgb)
                    }
                }
                .pointerInput(colorState.h, colorState.a) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val s = (change.position.x / size.width).coerceIn(0f, 1f).toDouble()
                        val v = (1f - change.position.y / size.height).coerceIn(0f, 1f).toDouble()
                        onHexChange(GlassCoreBridge.colorResultFromHsv(colorState.h, s, v, colorState.a).hexRgb)
                    }
                },
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(
                    brush = Brush.horizontalGradient(listOf(Color.White, hueColor)),
                )
                drawRect(
                    brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black)),
                )
                val cx = (colorState.s * size.width).toFloat()
                val cy = ((1.0 - colorState.v) * size.height).toFloat()
                drawCircle(color = Color.White, radius = 8.dp.toPx(), center = Offset(cx, cy), style = Stroke(2.5.dp.toPx()))
                drawCircle(color = Color.Black.copy(alpha = 0.45f), radius = 9.5.dp.toPx(), center = Offset(cx, cy), style = Stroke(1.dp.toPx()))
            }
        }

        // Hue rainbow slider
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .clip(glassCapsuleShape())
                .border(0.5.dp, colors.line, glassCapsuleShape())
                .pointerInput(colorState.s, colorState.v, colorState.a) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val h = ((change.position.x / size.width).coerceIn(0f, 1f) * 360f).toDouble()
                        onHexChange(GlassCoreBridge.colorResultFromHsv(h, colorState.s, colorState.v, colorState.a).hexRgb)
                    }
                }
                .pointerInput(colorState.s, colorState.v, colorState.a) {
                    detectTapGestures { pos ->
                        val h = ((pos.x / size.width).coerceIn(0f, 1f) * 360f).toDouble()
                        onHexChange(GlassCoreBridge.colorResultFromHsv(h, colorState.s, colorState.v, colorState.a).hexRgb)
                    }
                },
        ) {
            val hueStops = remember {
                listOf(
                    Color(0xFFFF0000),
                    Color(0xFFFFFF00),
                    Color(0xFF00FF00),
                    Color(0xFF00FFFF),
                    Color(0xFF0000FF),
                    Color(0xFFFF00FF),
                    Color(0xFFFF0000),
                )
            }
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(brush = Brush.horizontalGradient(hueStops))
                val hx = ((colorState.h / 360.0) * size.width).toFloat()
                drawCircle(color = Color.White, radius = 9.dp.toPx(), center = Offset(hx, size.height / 2f), style = Stroke(2.5.dp.toPx()))
            }
        }

        GlassSwatches(selectedHex = hex, onSelectHex = onHexChange, presets = presets)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassColorWell(
    hex: String,
    onHexChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    showHex: Boolean = true,
) {
    val colors = GlassTheme.colors
    var open by remember { mutableStateOf(false) }
    val resolvedColor = remember(hex) {
        GlassCoreBridge.parseHexColor(hex)?.let {
            Color(it.r.toInt(), it.g.toInt(), it.b.toInt(), (it.a * 255).roundToInt())
        } ?: colors.accent
    }
    val shape = glassCapsuleShape()

    Row(
        modifier = modifier
            .defaultMinSize(minHeight = GlassGeneratedTokens.Metrics.minTouchTarget)
            .clip(shape)
            .background(colors.surfaceControl, shape)
            .border(0.5.dp, colors.line, shape)
            .clickable { open = true }
            .padding(horizontal = GlassGeneratedTokens.Spacing.s5, vertical = GlassGeneratedTokens.Spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(resolvedColor, CircleShape)
                .border(1.dp, colors.lineStrong, CircleShape),
        )
        if (!label.isNullOrBlank()) {
            Text(text = label, color = colors.textPrimary, fontSize = GlassGeneratedTokens.Typography.fs13, fontWeight = FontWeight.Medium)
        }
        if (showHex) {
            Text(text = hex.lowercase(), color = colors.textSecondary, fontSize = GlassGeneratedTokens.Typography.fs12)
        }
    }

    if (open) {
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
                GlassColorPicker(hex = hex, onHexChange = onHexChange)
                Spacer(Modifier.height(GlassGeneratedTokens.Spacing.s6))
            }
        }
    }
}

data class PickedFileItem(
    val name: String,
    val mime: String,
    val sizeBytes: Long,
) {
    fun sizeText(): String = GlassCoreBridge.formatBytes(sizeBytes.toDouble())
}

@Composable
fun GlassFilePicker(
    files: List<PickedFileItem>,
    onFilesChange: (List<PickedFileItem>) -> Unit,
    modifier: Modifier = Modifier,
    label: String = GlassTheme.strings.raw.browse,
    accept: String = "*/*",
    multiple: Boolean = false,
    maxFiles: Int = 4,
    maxSizeBytes: Long = 5L * 1024L * 1024L,
) {
    val context = LocalContext.current
    val colors = GlassTheme.colors
    val strings = GlassTheme.strings
    val acceptTokens = remember(accept) { GlassCoreBridge.splitTokens(accept) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun validateAndSet(incoming: List<PickedFileItem>) {
        val accepted = mutableListOf<PickedFileItem>()
        for (item in incoming) {
            if (!GlassCoreBridge.matchesAccept(item.name, item.mime, acceptTokens)) {
                errorMsg = strings.fill(strings.raw.fileUnsupportedFmt, "name" to item.name)
                continue
            }
            if (item.sizeBytes > maxSizeBytes) {
                errorMsg = strings.fill(
                    strings.raw.fileTooLargeFmt,
                    "name" to item.name,
                    "size" to GlassCoreBridge.formatBytes(maxSizeBytes.toDouble()),
                )
                continue
            }
            if (accepted.size >= maxFiles) {
                errorMsg = strings.fill(
                    strings.raw.fileLimitFmt,
                    "name" to item.name,
                    "limit" to maxFiles.toString(),
                )
                break
            }
            accepted.add(item)
        }
        onFilesChange(accepted)
    }

    val multiLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val picked = uris.map { uri ->
            val name = uri.lastPathSegment?.substringAfterLast('/') ?: "document"
            val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
            PickedFileItem(name = name, mime = mime, sizeBytes = 1024L * 64L)
        }
        if (picked.isNotEmpty()) validateAndSet(picked)
    }

    val singleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val name = uri.lastPathSegment?.substringAfterLast('/') ?: "document"
            val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
            validateAndSet(listOf(PickedFileItem(name = name, mime = mime, sizeBytes = 1024L * 64L)))
        }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3)) {
        Row(horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3)) {
            GlassButton(
                label = label,
                icon = GlassGeneratedTokens.IconKey.UPLOAD,
                variant = ButtonVariant.Tonal,
                onClick = {
                    val mimeFilter = arrayOf(acceptTokens.firstOrNull { it.contains('/') } ?: "*/*")
                    if (multiple) multiLauncher.launch(mimeFilter) else singleLauncher.launch(mimeFilter)
                },
            )
            if (files.isNotEmpty()) {
                GlassButton(
                    label = strings.raw.clear,
                    variant = ButtonVariant.Plain,
                    onClick = {
                        errorMsg = null
                        onFilesChange(emptyList())
                    },
                )
            }
        }
        if (!errorMsg.isNullOrBlank()) {
            Text(text = errorMsg!!, color = colors.danger, fontSize = GlassGeneratedTokens.Typography.fs11)
        }
        files.forEach { file ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(glassShape(GlassGeneratedTokens.Radii.sm))
                    .background(colors.surfaceWell)
                    .padding(horizontal = GlassGeneratedTokens.Spacing.s5, vertical = GlassGeneratedTokens.Spacing.s3),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(file.name, color = colors.textPrimary, fontSize = GlassGeneratedTokens.Typography.fs13)
                    Text(file.sizeText(), color = colors.textTertiary, fontSize = GlassGeneratedTokens.Typography.fs11)
                }
                GlassIconButton(
                    icon = GlassGeneratedTokens.IconKey.X,
                    label = strings.fill(strings.raw.removeFmt, "name" to file.name),
                    variant = IconButtonVariant.Plain,
                    onClick = { onFilesChange(files.filterNot { it == file }) },
                )
            }
        }
    }
}

@Composable
fun GlassDropZone(
    label: String,
    hint: String,
    onAddSampleOrPick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GlassTheme.colors
    val shape = glassShape(GlassGeneratedTokens.Radii.lg)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 112.dp)
            .clip(shape)
            .background(colors.surfaceWell, shape)
            .border(1.dp, colors.lineStrong, shape)
            .clickable(onClick = onAddSampleOrPick)
            .padding(GlassGeneratedTokens.Spacing.s7),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2, Alignment.CenterVertically),
    ) {
        GlassIcon(key = GlassGeneratedTokens.IconKey.ARROW_UP_FROM_LINE, size = 22.dp, tint = colors.accent)
        Text(text = label, color = colors.textPrimary, fontSize = GlassGeneratedTokens.Typography.fs15, fontWeight = FontWeight.Medium)
        Text(text = hint, color = colors.textTertiary, fontSize = GlassGeneratedTokens.Typography.fs12)
    }
}

@Composable
fun GlassEffectsSetting(
    effectsTier: GlassEffectsTier,
    onEffectsTierChange: (GlassEffectsTier) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = GlassTheme.strings
    val options = remember(strings) {
        listOf(
            GlassSegmentedOption("auto", strings.raw.glassEffectsAuto),
            GlassSegmentedOption("blur", strings.raw.glassEffectsBlur),
            GlassSegmentedOption("solid", strings.raw.glassEffectsSolid),
        )
    }
    GlassSegmented(
        options = options,
        value = when (effectsTier) {
            GlassEffectsTier.Auto -> "auto"
            GlassEffectsTier.Blur -> "blur"
            GlassEffectsTier.Solid -> "solid"
        },
        onValueChange = { raw ->
            onEffectsTierChange(
                when (raw) {
                    "blur" -> GlassEffectsTier.Blur
                    "solid" -> GlassEffectsTier.Solid
                    else -> GlassEffectsTier.Auto
                },
            )
        },
        modifier = modifier,
    )
}

@Composable
fun GlassThemeToggle(
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = GlassTheme.strings
    val (icon, label) = when (themeMode) {
        ThemeMode.Light -> GlassGeneratedTokens.IconKey.SUN to strings.raw.themeLight
        ThemeMode.Dark -> GlassGeneratedTokens.IconKey.MOON to strings.raw.themeDark
        ThemeMode.System -> GlassGeneratedTokens.IconKey.MONITOR to strings.raw.themeSystem
    }
    GlassIconButton(
        icon = icon,
        label = label,
        onClick = { onThemeModeChange(themeMode.next()) },
        modifier = modifier,
    )
}
