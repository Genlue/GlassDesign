package com.glassdesign.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs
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
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.glassdesign.ffi.FfiDate
import com.glassdesign.ffi.GlassCoreBridge
import com.glassdesign.glass.SurfaceKind
import com.glassdesign.glass.glassCapsuleShape
import com.glassdesign.glass.glassShape
import com.glassdesign.glass.LocalInsideGlassSurface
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
                    CompositionLocalProvider(LocalInsideGlassSurface provides true) {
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
            .background(if (selected) colors.accent.copy(alpha = 0.92f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = GlassGeneratedTokens.Spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = option.label,
            color = if (selected) colors.textOnAccent else colors.textPrimary,
            fontSize = GlassGeneratedTokens.Typography.fs15,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
        if (selected) {
            GlassIcon(key = GlassGeneratedTokens.IconKey.CHECK, size = 16.dp, tint = colors.textOnAccent)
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassTimePicker(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    hour12: Boolean = false,
    showSeconds: Boolean = false,
    stepSeconds: Int = 1,
    wheel: Boolean = false,
) {
    val colors = GlassTheme.colors
    val strings = GlassTheme.strings
    val overlayHost = LocalGlassOverlayHost.current
    val overlayKey = remember { Any() }
    var open by remember { mutableStateOf(false) }
    // Active segment for compact macOS/iOS stepper field: 0=hour, 1=minute, 2=second, 3=AM/PM.
    var activeSeg by remember { mutableIntStateOf(0) }
    val totalSecs = remember(value) { GlassCoreBridge.parseTime(value) ?: 9 * 3600 + 30 * 60 }
    val hours = totalSecs / 3600
    val mins = (totalSecs / 60) % 60
    val secs = totalSecs % 60
    val isPm = hours >= 12
    val displayH = if (hour12) ((hours % 12).let { if (it == 0) 12 else it }) else hours
    val formatted = buildString {
        append("%02d:%02d".format(displayH, mins))
        if (showSeconds) append(":%02d".format(secs))
        if (hour12) append(" ${if (isPm) strings.raw.pm else strings.raw.am}")
    }

    fun emit(h: Int, m: Int, s: Int) {
        val next = ((h.mod(24)) * 3600) + ((m.mod(60)) * 60) + (s.mod(60))
        val snapped = if (showSeconds && stepSeconds > 1) {
            GlassCoreBridge.snapTime(next, stepSeconds)
        } else {
            next
        }
        onValueChange(GlassCoreBridge.formatTime(snapped, showSeconds))
    }

    fun bumpActive(delta: Int) {
        when (activeSeg) {
            0 -> emit(hours + delta, mins, secs)
            1 -> emit(hours, mins + delta, secs)
            2 -> if (showSeconds) emit(hours, mins, secs + delta * stepSeconds.coerceIn(1, 60)) else emit(hours + delta, mins, secs)
            3 -> if (hour12) emit(hours + 12, mins, secs) else emit(hours + delta, mins, secs)
            else -> emit(hours + delta, mins, secs)
        }
    }

    val hourValues = remember(hour12) { if (hour12) (1..12).toList() else (0..23).toList() }
    val hourIdx = if (hour12) ((hours % 12).let { if (it == 0) 11 else it - 1 }) else hours
    val minValues = remember { (0..59).toList() }
    val secStep = stepSeconds.coerceIn(1, 60)
    val secValues = remember(secStep) { (0 until 60 step secStep).toList() }
    val secIdx = secValues.indexOfFirst { it >= secs }.coerceAtLeast(0)

    @Composable
    fun WheelPickerBody(inGlassSheet: Boolean) {
        val accentFill = colors.accent.copy(alpha = 0.92f)
        val bandFill = if (colors.isDark) Color.White.copy(alpha = 0.11f) else Color.Black.copy(alpha = 0.075f)
        val bandRim = if (colors.isDark) Color.White.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.55f)
        val bandShape = glassCapsuleShape()
        val drumWidth = if (showSeconds) 68.dp else 80.dp

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = GlassGeneratedTokens.Spacing.s6, vertical = GlassGeneratedTokens.Spacing.s5),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s4),
        ) {
            if (inGlassSheet) {
                Box(
                    modifier = Modifier
                        .size(width = 36.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(if (colors.isDark) Color.White.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.18f)),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (strings.raw.hour.contains("时")) "选择时间" else "Select Time",
                    color = colors.textPrimary,
                    fontSize = GlassGeneratedTokens.Typography.fs15,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = formatted,
                    color = colors.accent,
                    fontSize = GlassGeneratedTokens.Typography.fs15,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                // Continuous neutral translucent glass selection lens across all drum columns.
                Box(
                    modifier = Modifier
                        .fillMaxWidth(if (showSeconds) 0.94f else 0.78f)
                        .padding(top = 24.dp)
                        .height(40.dp)
                        .clip(bandShape)
                        .background(bandFill, bandShape)
                        .border(0.5.dp, bandRim, bandShape),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (showSeconds) 6.dp else 10.dp),
                ) {
                    WheelDrumColumn(
                        title = strings.raw.hour,
                        values = hourValues,
                        selectedIndex = hourIdx,
                        columnWidth = drumWidth,
                        onSelectIndex = { idx ->
                            val chosen = hourValues[idx]
                            val nextH24 = if (hour12) (chosen % 12) + (if (isPm) 12 else 0) else chosen
                            emit(nextH24, mins, secs)
                        },
                    )
                    Text(
                        text = ":",
                        color = colors.textPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 24.dp),
                    )
                    WheelDrumColumn(
                        title = strings.raw.minute,
                        values = minValues,
                        selectedIndex = mins,
                        columnWidth = drumWidth,
                        onSelectIndex = { idx -> emit(hours, minValues[idx], secs) },
                    )
                    if (showSeconds) {
                        Text(
                            text = ":",
                            color = colors.textPrimary,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 24.dp),
                        )
                        WheelDrumColumn(
                            title = strings.raw.second,
                            values = secValues,
                            selectedIndex = secIdx,
                            columnWidth = drumWidth,
                            onSelectIndex = { idx -> emit(hours, mins, secValues[idx]) },
                        )
                    }
                }
            }

            if (hour12) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (colors.isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f), CircleShape)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf(false to strings.raw.am, true to strings.raw.pm).forEach { (pmChoice, label) ->
                        val active = isPm == pmChoice
                        Box(
                            modifier = Modifier
                                .height(32.dp)
                                .defaultMinSize(minWidth = 64.dp)
                                .clip(CircleShape)
                                .background(if (active) accentFill else Color.Transparent, CircleShape)
                                .clickable {
                                    if (pmChoice && !isPm) emit(hours + 12, mins, secs)
                                    if (!pmChoice && isPm) emit(hours - 12, mins, secs)
                                }
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                color = if (active) colors.textOnAccent else colors.textPrimary,
                                fontSize = GlassGeneratedTokens.Typography.fs13,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(CircleShape)
                        .clickable {
                            val cal = java.util.Calendar.getInstance()
                            emit(
                                cal.get(java.util.Calendar.HOUR_OF_DAY),
                                cal.get(java.util.Calendar.MINUTE),
                                if (showSeconds) cal.get(java.util.Calendar.SECOND) else 0,
                            )
                        }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (strings.raw.hour.contains("时")) "此刻" else "Now",
                        color = colors.accent,
                        fontSize = GlassGeneratedTokens.Typography.fs13,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(CircleShape)
                        .background(accentFill, CircleShape)
                        .clickable { open = false }
                        .padding(horizontal = 22.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (strings.raw.hour.contains("时")) "完成" else "Done",
                        color = colors.textOnAccent,
                        fontSize = GlassGeneratedTokens.Typography.fs13,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }

    // Mount real GPU-refracted AppleGlass-17 sheet inside GlassFrameworkApp overlay host when available.
    if (overlayHost != null) {
        DisposableEffect(overlayHost, overlayKey) {
            onDispose { overlayHost.remove(overlayKey) }
        }
        LaunchedEffect(open, value, hour12, showSeconds, stepSeconds, colors.isDark, strings) {
            if (open) {
                overlayHost.put(overlayKey) {
                    val sheetShape = glassShape(28.dp)
                    Box(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = if (colors.isDark) 0.42f else 0.22f))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) { open = false },
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(horizontal = 14.dp, vertical = 14.dp)
                                .fillMaxWidth()
                                .glassSurface(surface = SurfaceKind.Sheet, shape = sheetShape)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {},
                        ) {
                            WheelPickerBody(inGlassSheet = true)
                        }
                    }
                }
            } else {
                overlayHost.remove(overlayKey)
            }
        }
    } else if (open) {
        ModalBottomSheet(
            onDismissRequest = { open = false },
            containerColor = colors.surfaceElevated.copy(alpha = if (colors.isDark) 0.88f else 0.90f),
        ) {
            WheelPickerBody(inGlassSheet = false)
            Spacer(Modifier.height(GlassGeneratedTokens.Spacing.s5))
        }
    }

    if (!wheel) {
        // Default mode: concentric pill compact segmented stepper [ 🕒  09 : 30  ▲▼ ]
        // Tap clock button (or tap an already-selected digit) to open the AppleGlass-17 dual-wheel sheet.
        val pill = CircleShape
        Row(
            modifier = modifier
                .height(34.dp)
                .clip(pill)
                .background(colors.surfaceControl, pill)
                .border(0.5.dp, colors.lineSoft, pill)
                .padding(3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(pill)
                    .background(if (open) colors.accent.copy(alpha = 0.92f) else Color.Transparent, pill)
                    .semantics { contentDescription = if (strings.raw.hour.contains("时")) "打开滚轮时间选择器" else "Open wheel time picker" }
                    .testTag("time_picker_wheel_btn")
                    .clickable { open = true },
                contentAlignment = Alignment.Center,
            ) {
                GlassIcon(
                    key = GlassGeneratedTokens.IconKey.CLOCK,
                    size = 14.dp,
                    tint = if (open) colors.textOnAccent else colors.textSecondary,
                )
            }

            @Composable
            fun Seg(text: String, idx: Int, minW: androidx.compose.ui.unit.Dp = 28.dp) {
                val selected = activeSeg == idx
                Box(
                    modifier = Modifier
                        .size(width = minW, height = 28.dp)
                        .clip(pill)
                        .background(if (selected) colors.accent.copy(alpha = 0.92f) else Color.Transparent, pill)
                        .clickable {
                            if (idx == 3 && hour12) {
                                activeSeg = 3
                                emit(hours + 12, mins, secs)
                            } else if (selected) {
                                open = true
                            } else {
                                activeSeg = idx
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = text,
                        color = if (selected) colors.textOnAccent else colors.textPrimary,
                        fontSize = GlassGeneratedTokens.Typography.fs13,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }

            Seg(text = "%02d".format(displayH), idx = 0)
            Text(text = ":", color = colors.textTertiary, fontSize = GlassGeneratedTokens.Typography.fs13)
            Seg(text = "%02d".format(mins), idx = 1)
            if (showSeconds) {
                Text(text = ":", color = colors.textTertiary, fontSize = GlassGeneratedTokens.Typography.fs13)
                Seg(text = "%02d".format(secs), idx = 2)
            }
            if (hour12) {
                Seg(text = if (isPm) strings.raw.pm else strings.raw.am, idx = 3, minW = 38.dp)
            }

            Spacer(Modifier.width(2.dp))
            Column(
                modifier = Modifier
                    .size(width = 22.dp, height = 28.dp)
                    .clip(pill)
                    .background(colors.surfaceControlActive.copy(alpha = 0.55f), pill)
                    .border(0.5.dp, colors.lineSoft, pill),
                verticalArrangement = Arrangement.SpaceEvenly,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clickable { bumpActive(1) },
                    contentAlignment = Alignment.Center,
                ) {
                    GlassIcon(key = GlassGeneratedTokens.IconKey.CHEVRON_UP, size = 10.dp, tint = colors.textSecondary)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clickable { bumpActive(-1) },
                    contentAlignment = Alignment.Center,
                ) {
                    GlassIcon(key = GlassGeneratedTokens.IconKey.CHEVRON_DOWN, size = 10.dp, tint = colors.textSecondary)
                }
            }
        }
        return
    }

    val shape = CircleShape
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = GlassGeneratedTokens.Metrics.minTouchTarget)
            .clip(shape)
            .background(colors.surfaceControl, shape)
            .border(0.5.dp, colors.lineSoft, shape)
            .clickable { open = true }
            .padding(horizontal = GlassGeneratedTokens.Spacing.s6),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
    ) {
        GlassIcon(key = GlassGeneratedTokens.IconKey.CLOCK, size = 16.dp, tint = colors.accent)
        Text(
            text = formatted,
            color = colors.textPrimary,
            fontSize = GlassGeneratedTokens.Typography.fs13,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun WheelDrumColumn(
    title: String,
    values: List<Int>,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    columnWidth: androidx.compose.ui.unit.Dp = 80.dp,
) {
    val colors = GlassTheme.colors
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val count = values.size.coerceAtLeast(1)
    val rowHeight = 40.dp
    val visibleRows = 5
    val totalHeight = rowHeight * visibleRows
    val repeatCount = 120
    val totalVirtual = count * repeatCount
    val midCycleBase = (repeatCount / 2) * count
    val initialVirtual = midCycleBase + selectedIndex.coerceIn(0, count - 1)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialVirtual - 2)
    val snapBehavior = rememberSnapFlingBehavior(lazyListState = listState)

    // Keep track of whether our own scroll emitted the current selectedIndex so we don't fight flings.
    var lastEmittedIdx by remember { mutableIntStateOf(selectedIndex.coerceIn(0, count - 1)) }

    LaunchedEffect(selectedIndex, count) {
        val target = selectedIndex.coerceIn(0, count - 1)
        if (target != lastEmittedIdx && !listState.isScrollInProgress) {
            lastEmittedIdx = target
            val curCenter = listState.firstVisibleItemIndex + 2
            val curBase = (curCenter / count) * count
            val targetVirtual = (curBase + target).coerceIn(2, totalVirtual - 3)
            listState.scrollToItem(targetVirtual - 2)
        }
    }

    LaunchedEffect(listState, count) {
        snapshotFlow {
            val info = listState.layoutInfo
            val viewportCenter = (info.viewportStartOffset + info.viewportEndOffset) / 2f
            val closest = info.visibleItemsInfo.minByOrNull { item ->
                abs((item.offset + item.size / 2f) - viewportCenter)
            }
            closest?.index?.mod(count) ?: selectedIndex
        }
            .distinctUntilChanged()
            .collect { centeredMod ->
                if (centeredMod != lastEmittedIdx) {
                    lastEmittedIdx = centeredMod
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelectIndex(centeredMod)
                }
            }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s1),
    ) {
        Text(
            text = title,
            color = colors.textSecondary,
            fontSize = GlassGeneratedTokens.Typography.fs12,
            fontWeight = FontWeight.Medium,
        )
        Box(
            modifier = Modifier
                .width(columnWidth)
                .height(totalHeight)
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.22f to Color.Black,
                            0.78f to Color.Black,
                            1f to Color.Transparent,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                },
        ) {
            LazyColumn(
                state = listState,
                flingBehavior = snapBehavior,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 0.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                items(totalVirtual, key = { it }) { virtualIdx ->
                    val valMod = virtualIdx.mod(count)
                    val v = values[valMod]
                    val distFactor by remember {
                        derivedStateOf {
                            val info = listState.layoutInfo
                            val viewportCenter = (info.viewportStartOffset + info.viewportEndOffset) / 2f
                            val item = info.visibleItemsInfo.firstOrNull { it.index == virtualIdx }
                            if (item == null) {
                                2f
                            } else {
                                abs((item.offset + item.size / 2f) - viewportCenter) / item.size.coerceAtLeast(1)
                            }
                        }
                    }
                    val alpha = (1f - distFactor * 0.36f).coerceIn(0.22f, 1f)
                    val scale = (1f - distFactor * 0.10f).coerceIn(0.78f, 1f)
                    val isCenter = distFactor < 0.45f

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(rowHeight)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                scope.launch {
                                    listState.animateScrollToItem((virtualIdx - 2).coerceIn(0, totalVirtual - 1))
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "%02d".format(v),
                            color = colors.textPrimary,
                            fontSize = if (isCenter) 22.sp else 19.sp,
                            fontWeight = if (isCenter) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.graphicsLayer {
                                this.alpha = alpha
                                scaleX = scale
                                scaleY = scale
                            },
                        )
                    }
                }
            }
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
    transparency: Float? = null,
    onTransparencyChange: ((Float) -> Unit)? = null,
) {
    val strings = GlassTheme.strings
    val options = remember(strings) {
        listOf(
            GlassSegmentedOption("auto", strings.raw.glassEffectsAuto),
            GlassSegmentedOption("blur", strings.raw.glassEffectsBlur),
            GlassSegmentedOption("solid", strings.raw.glassEffectsSolid),
        )
    }
    val tierSegmented: @Composable () -> Unit = {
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
        )
    }
    if (transparency == null) {
        Box(modifier = modifier) { tierSegmented() }
        return
    }
    val colors = GlassTheme.colors
    val value = if (transparency.isFinite()) transparency.coerceIn(0f, 1f) else 0.55f
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
    ) {
        tierSegmented()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("glass-transparency-slider")
                .semantics {
                    contentDescription = "通透度"
                },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "通透度",
                    color = colors.textPrimary,
                    fontSize = GlassGeneratedTokens.Typography.fs15,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = "${(value * 100f).roundToInt()}%",
                    color = colors.textSecondary,
                    fontSize = GlassGeneratedTokens.Typography.fs12,
                )
            }
            GlassSlider(
                value = value.toDouble(),
                onValueChange = { next -> onTransparencyChange?.invoke(next.toFloat().coerceIn(0f, 1f)) },
                min = 0.0,
                max = 1.0,
                step = 0.01,
                label = "通透度",
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(text = "完全着色", color = colors.textTertiary, fontSize = GlassGeneratedTokens.Typography.fs12)
                Text(text = "超通透", color = colors.textTertiary, fontSize = GlassGeneratedTokens.Typography.fs12)
            }
        }
    }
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
