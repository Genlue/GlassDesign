package com.glassdesign.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassdesign.ffi.FfiDocumentTab
import com.glassdesign.ffi.FfiToolbarField
import com.glassdesign.ffi.GlassCoreBridge
import com.glassdesign.glass.GlassCrystalTabItem
import com.glassdesign.glass.GlassLiquidBottomTabs
import com.glassdesign.glass.GlassLiquidVerticalDock
import com.glassdesign.glass.LocalCrystalBackdrop
import com.glassdesign.glass.SurfaceKind
import com.glassdesign.glass.glassCapsuleShape
import com.glassdesign.glass.glassShape
import com.glassdesign.glass.LocalInsideGlassSurface
import com.glassdesign.glass.glassSurface
import com.glassdesign.glass.interactiveHighlight
import com.glassdesign.glass.liquidGlassSurface
import com.glassdesign.glass.rememberLiquidPressState
import com.glassdesign.icons.GlassIcon
import com.glassdesign.theme.GlassTheme
import com.glassdesign.tokens.GlassGeneratedTokens

@Composable
fun GlassNavColumn(
    modifier: Modifier = Modifier,
    applySystemBarsPadding: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = GlassTheme.colors
    val railShape = glassShape(GlassGeneratedTokens.Radii.lg)
    Column(
        modifier = modifier
            .width(GlassGeneratedTokens.Metrics.navWidth)
            .fillMaxHeight()
            .glassSurface(
                surface = SurfaceKind.Panel,
                shape = railShape,
                cornerRadius = GlassGeneratedTokens.Radii.lg,
            )
            .then(if (applySystemBarsPadding) Modifier.statusBarsPadding().navigationBarsPadding() else Modifier)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = GlassGeneratedTokens.Spacing.s5, vertical = GlassGeneratedTokens.Spacing.s5),
        verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
        content = content,
    )
}

@Composable
fun GlassNavSection(
    label: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = label,
        color = GlassTheme.colors.textTertiary,
        fontSize = GlassGeneratedTokens.Typography.fs11,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier.padding(
            start = GlassGeneratedTokens.Spacing.s4,
            top = GlassGeneratedTokens.Spacing.s4,
            bottom = GlassGeneratedTokens.Spacing.s2,
        ),
    )
}

@Composable
fun GlassNavItem(
    icon: String,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
) {
    val colors = GlassTheme.colors
    val bg by animateColorAsState(
        targetValue = if (selected) colors.accent.copy(alpha = 0.92f) else Color.Transparent,
        animationSpec = tween(GlassGeneratedTokens.Motion.DUR_1_MS),
        label = "navItemBg",
    )
    val shape = glassShape(GlassGeneratedTokens.Radii.sm)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = GlassGeneratedTokens.Metrics.minTouchTarget)
            .clip(shape)
            .background(bg, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = GlassGeneratedTokens.Spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s4),
    ) {
        GlassIcon(
            key = icon,
            size = 17.dp,
            tint = if (selected) colors.textOnAccent else colors.textSecondary,
        )
        Text(
            text = label,
            color = if (selected) colors.textOnAccent else colors.textSecondary,
            fontSize = GlassGeneratedTokens.Typography.fs13,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        if (!badge.isNullOrBlank()) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .clip(glassCapsuleShape())
                        .background(Color.White.copy(alpha = 0.24f), glassCapsuleShape())
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = badge,
                        color = colors.textOnAccent,
                        fontSize = GlassGeneratedTokens.Typography.fs11,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            } else {
                GlassBadge(label = badge, variant = BadgeVariant.Default)
            }
        }
    }
}

@Composable
fun GlassNavInfo(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    icon: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val colors = GlassTheme.colors
    val shape = glassShape(GlassGeneratedTokens.Radii.md)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .clip(shape)
            .background(colors.surfaceNavCard, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = GlassGeneratedTokens.Spacing.s5, vertical = GlassGeneratedTokens.Spacing.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s4),
    ) {
        if (icon != null) {
            GlassIcon(key = icon, size = 18.dp, tint = colors.accent)
        } else {
            GlassAvatar(name = title, size = AvatarSize.Sm)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = colors.textPrimary, fontSize = GlassGeneratedTokens.Typography.fs13, fontWeight = FontWeight.SemiBold)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, color = colors.textTertiary, fontSize = GlassGeneratedTokens.Typography.fs11)
            }
        }
    }
}

@Composable
fun GlassNavCard(
    title: String,
    description: String,
    icon: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val colors = GlassTheme.colors
    val shape = glassShape(GlassGeneratedTokens.Radii.lg)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceCard, shape)
            .border(0.5.dp, colors.lineSoft, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(GlassGeneratedTokens.Spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s4),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(glassShape(10.dp))
                .background(colors.accent.copy(alpha = 0.92f)),
            contentAlignment = Alignment.Center,
        ) {
            GlassIcon(key = icon, size = 18.dp, tint = colors.textOnAccent)
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = colors.textPrimary, fontSize = GlassGeneratedTokens.Typography.fs15, fontWeight = FontWeight.SemiBold)
            Text(description, color = colors.textSecondary, fontSize = GlassGeneratedTokens.Typography.fs12)
        }
    }
}

data class DockItem(
    val id: String,
    val label: String,
    val icon: String,
    val badge: String? = null,
)

enum class DockOrientation {
    Bottom,
    Left,
    Right,
}

/**
 * Floating Liquid Glass navigation pill (`SurfaceKind.Dock`), adapting smoothly between a
 * bottom floating pill on Android phones (with `navigationBarsPadding()`) and a vertical edge dock
 * on tablets.
 */
@Composable
fun GlassNavDock(
    items: List<DockItem>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    orientation: DockOrientation = DockOrientation.Bottom,
    sepAfterId: String? = null,
    applyNavBarInsets: Boolean = true,
) {
    val isHorizontal = orientation == DockOrientation.Bottom
    if (items.size in 1..6) {
        val crystalTabs = remember(items) {
            items.map {
                GlassCrystalTabItem(
                    id = it.id,
                    label = it.label,
                    iconKey = it.icon,
                    badge = it.badge,
                )
            }
        }
        val selectedIndex = items.indexOfFirst { it.id == selectedId }
        if (isHorizontal) {
            GlassLiquidBottomTabs(
                tabs = crystalTabs,
                selectedIndex = selectedIndex,
                onSelect = { idx ->
                    items.getOrNull(idx)?.let { onSelect(it.id) }
                },
                modifier = modifier,
                backdrop = LocalCrystalBackdrop.current,
                applyNavBarInsets = applyNavBarInsets,
            )
        } else {
            GlassLiquidVerticalDock(
                tabs = crystalTabs,
                selectedIndex = selectedIndex,
                onSelect = { idx ->
                    items.getOrNull(idx)?.let { onSelect(it.id) }
                },
                modifier = modifier,
                backdrop = LocalCrystalBackdrop.current,
            )
        }
        return
    }

    val colors = GlassTheme.colors
    val containerModifier = modifier
        .then(if (isHorizontal && applyNavBarInsets) Modifier.navigationBarsPadding() else Modifier)
        .padding(GlassGeneratedTokens.Spacing.s5)
        .glassSurface(surface = SurfaceKind.Dock)
        .padding(6.dp)

    if (isHorizontal) {
        Row(
            modifier = containerModifier.horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            CompositionLocalProvider(LocalInsideGlassSurface provides true) {
            items.forEach { item ->
                DockItemButton(item = item, selected = item.id == selectedId, onClick = { onSelect(item.id) })
                if (sepAfterId != null && item.id == sepAfterId) {
                    Box(modifier = Modifier.width(0.5.dp).height(24.dp).background(colors.line))
                }
            }
            }
        }
    } else {
        Column(
            modifier = containerModifier.verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            CompositionLocalProvider(LocalInsideGlassSurface provides true) {
            items.forEach { item ->
                DockItemButton(item = item, selected = item.id == selectedId, onClick = { onSelect(item.id) })
                if (sepAfterId != null && item.id == sepAfterId) {
                    Box(modifier = Modifier.height(0.5.dp).width(24.dp).background(colors.line))
                }
            }
            }
        }
    }
}

@Composable
private fun DockItemButton(
    item: DockItem,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = GlassTheme.colors
    val bg by animateColorAsState(
        targetValue = if (selected) colors.accent.copy(alpha = 0.92f) else Color.Transparent,
        animationSpec = tween(GlassGeneratedTokens.Motion.DUR_1_MS),
        label = "dockBtnBg",
    )
    Box(
        modifier = Modifier
            .size(GlassGeneratedTokens.Metrics.minTouchTarget)
            .clip(CircleShape)
            .background(bg, CircleShape)
            .then(
                if (selected) Modifier.border(0.5.dp, Color.White.copy(alpha = 0.24f), CircleShape) else Modifier,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        GlassIcon(
            key = item.icon,
            contentDescription = item.label,
            size = 18.dp,
            tint = if (selected) colors.textOnAccent else colors.textGlass1,
        )
        if (!item.badge.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-4).dp, y = 4.dp)
                    .defaultMinSize(minWidth = 15.dp, minHeight = 15.dp)
                    .clip(CircleShape)
                    .background(colors.danger, CircleShape)
                    .padding(horizontal = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = item.badge,
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

data class TabItemData(
    val id: String,
    val label: String,
    val icon: String? = null,
)

@Composable
fun GlassTabs(
    tabs: List<TabItemData>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    closable: Boolean = false,
    onClose: ((String) -> Unit)? = null,
) {
    val colors = GlassTheme.colors
    val shape = glassCapsuleShape()
    val pillShape = glassCapsuleShape()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .clip(shape)
            .liquidGlassSurface(shape = shape, tint = colors.surfaceWell)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEach { tab ->
            val selected = tab.id == selectedId
            val pressState = rememberLiquidPressState()
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 40.dp)
                    .interactiveHighlight(state = pressState, shape = pillShape, enableJelly = false)
                    .clip(pillShape)
                    .then(
                        if (selected) {
                            Modifier.liquidGlassSurface(
                                shape = pillShape,
                                tint = colors.surfaceControlSolid.copy(alpha = 0.92f),
                                highlightAlpha = 1.15f,
                            )
                        } else {
                            Modifier
                        },
                    )
                    .clickable { onSelect(tab.id) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (tab.icon != null) {
                    GlassIcon(
                        key = tab.icon,
                        size = 14.dp,
                        tint = if (selected) colors.accent else colors.textSecondary,
                    )
                }
                Text(
                    text = tab.label,
                    color = if (selected) colors.textPrimary else colors.textSecondary,
                    fontSize = GlassGeneratedTokens.Typography.fs13,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                )
                if (closable && onClose != null) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .clickable { onClose(tab.id) },
                        contentAlignment = Alignment.Center,
                    ) {
                        GlassIcon(key = GlassGeneratedTokens.IconKey.X, size = 11.dp, tint = colors.textTertiary)
                    }
                }
            }
        }
    }
}

data class DocumentTabData(
    val id: String,
    val label: String,
    val dirty: Boolean = false,
    val pinned: Boolean = false,
    val closable: Boolean = true,
) {
    fun toFfi(): FfiDocumentTab = FfiDocumentTab(id, label, dirty, pinned, closable)
}

@Composable
fun GlassDocumentTabs(
    tabs: List<DocumentTabData>,
    activeId: String,
    onSelect: (String) -> Unit,
    onClose: (String) -> Unit,
    modifier: Modifier = Modifier,
    onNewTab: (() -> Unit)? = null,
) {
    val colors = GlassTheme.colors
    val normalized = remember(tabs) {
        GlassCoreBridge.normalizeTabs(tabs.map { it.toFfi() }).map {
            DocumentTabData(it.id, it.label, it.dirty, it.pinned, it.closable)
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(glassShape(GlassGeneratedTokens.Radii.md))
            .background(colors.surfaceSunken)
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            normalized.forEach { tab ->
                val active = tab.id == activeId
                val shape = glassShape(GlassGeneratedTokens.Radii.sm)
                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 40.dp)
                        .clip(shape)
                        .background(if (active) colors.surfaceElevated else Color.Transparent, shape)
                        .then(if (active) Modifier.border(0.5.dp, colors.lineSoft, shape) else Modifier)
                        .clickable { onSelect(tab.id) }
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (tab.pinned) {
                        GlassIcon(key = GlassGeneratedTokens.IconKey.PIN, size = 12.dp, tint = colors.accent)
                    }
                    if (tab.dirty) {
                        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(colors.accent))
                    }
                    Text(
                        text = tab.label,
                        color = if (active) colors.textPrimary else colors.textSecondary,
                        fontSize = GlassGeneratedTokens.Typography.fs12,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                    )
                    if (tab.closable && !tab.pinned) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .clickable { onClose(tab.id) },
                            contentAlignment = Alignment.Center,
                        ) {
                            GlassIcon(key = GlassGeneratedTokens.IconKey.X, size = 11.dp, tint = colors.textTertiary)
                        }
                    }
                }
            }
        }
        if (onNewTab != null) {
            GlassIconButton(
                icon = GlassGeneratedTokens.IconKey.PLUS,
                label = "New tab",
                variant = IconButtonVariant.Plain,
                onClick = onNewTab,
            )
        }
    }
}

@Composable
fun GlassNavSearch(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = GlassTheme.strings.raw.searchPlaceholder,
    onSubmit: ((String) -> Unit)? = null,
) {
    GlassSearchField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        placeholder = placeholder,
        onSubmit = onSubmit,
    )
}

data class WaveItemData(
    val id: String,
    val label: String,
)

@Composable
fun GlassSectionWave(
    items: List<WaveItemData>,
    activeIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GlassTheme.colors
    val weights = remember(items.size, activeIndex) {
        GlassCoreBridge.waveWeights(items.size, activeIndex, 160.0)
    }
    Column(
        modifier = modifier.padding(end = GlassGeneratedTokens.Spacing.s4),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items.forEachIndexed { idx, item ->
            val metrics = weights.getOrNull(idx)
            val active = idx == activeIndex
            val barWidth = (metrics?.width ?: 10.0).toFloat().dp
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 36.dp, minHeight = 16.dp)
                    .clickable { onSelect(idx) },
                contentAlignment = Alignment.CenterEnd,
            ) {
                Box(
                    modifier = Modifier
                        .width(barWidth)
                        .height(3.dp)
                        .clip(glassCapsuleShape())
                        .background(if (active) colors.accent else colors.textTertiary.copy(alpha = 0.45f)),
                )
            }
        }
    }
}

data class ToolbarActionItem(
    val id: String,
    val label: String,
    val icon: String,
)

@Composable
fun GlassToolbarOverflow(
    actions: List<ToolbarActionItem>,
    priority: List<String>,
    onAction: (String) -> Unit,
    modifier: Modifier = Modifier,
    maxVisibleWidth: androidx.compose.ui.unit.Dp? = null,
) {
    BoxWithConstraints(
        modifier = modifier
            .then(if (maxVisibleWidth != null) Modifier.width(maxVisibleWidth) else Modifier.fillMaxWidth())
            .clip(glassCapsuleShape())
            .background(GlassTheme.colors.surfaceControl)
            .border(0.5.dp, GlassTheme.colors.line, glassCapsuleShape())
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        val availableSlots = ((maxWidth.value - 56f) / 48f).toInt().coerceIn(1, actions.size)
        val removalOrder = remember(actions, priority) {
            GlassCoreBridge.toolbarOverflowOrder(actions.map { it.id }, priority)
        }
        val removeCount = (actions.size - availableSlots).coerceAtLeast(0)
        val hiddenIds = removalOrder.take(removeCount).toSet()
        val visible = actions.filter { it.id !in hiddenIds }
        val hidden = actions.filter { it.id in hiddenIds }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            visible.forEach { act ->
                GlassIconButton(
                    icon = act.icon,
                    label = act.label,
                    variant = IconButtonVariant.Plain,
                    onClick = { onAction(act.id) },
                )
            }
            Spacer(Modifier.weight(1f))
            if (hidden.isNotEmpty()) {
                GlassMenuButton(
                    label = "",
                    icon = GlassGeneratedTokens.IconKey.MORE,
                    items = hidden.map { MenuItemData(id = it.id, label = it.label, icon = it.icon) },
                    onSelect = onAction,
                )
            }
        }
    }
}

data class ToolbarFieldItem(
    val id: String,
    val label: String,
    val visible: Boolean = true,
    val locked: Boolean = false,
) {
    fun toFfi(): FfiToolbarField = FfiToolbarField(id, label, visible, locked)
}

@Composable
fun GlassToolbarCustomization(
    fields: List<ToolbarFieldItem>,
    onFieldsChange: (List<ToolbarFieldItem>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GlassTheme.colors
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
    ) {
        fields.forEachIndexed { idx, field ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(glassShape(GlassGeneratedTokens.Radii.sm))
                    .background(colors.surfaceWell)
                    .padding(horizontal = GlassGeneratedTokens.Spacing.s4),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
            ) {
                GlassIcon(
                    key = if (field.locked) GlassGeneratedTokens.IconKey.LOCK else GlassGeneratedTokens.IconKey.GRIP,
                    size = 15.dp,
                    tint = colors.textTertiary,
                )
                Text(
                    text = field.label,
                    color = colors.textPrimary,
                    fontSize = GlassGeneratedTokens.Typography.fs13,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                GlassIconButton(
                    icon = GlassGeneratedTokens.IconKey.CHEVRON_UP,
                    label = "Move up",
                    variant = IconButtonVariant.Plain,
                    disabled = idx == 0,
                    onClick = {
                        if (idx > 0) {
                            val next = fields.toMutableList()
                            val moved = next.removeAt(idx)
                            next.add(idx - 1, moved)
                            onFieldsChange(next)
                        }
                    },
                )
                GlassIconButton(
                    icon = GlassGeneratedTokens.IconKey.CHEVRON_DOWN,
                    label = "Move down",
                    variant = IconButtonVariant.Plain,
                    disabled = idx == fields.lastIndex,
                    onClick = {
                        if (idx < fields.lastIndex) {
                            val next = fields.toMutableList()
                            val moved = next.removeAt(idx)
                            next.add(idx + 1, moved)
                            onFieldsChange(next)
                        }
                    },
                )
                GlassSwitch(
                    checked = field.visible,
                    disabled = field.locked,
                    onCheckedChange = { vis ->
                        onFieldsChange(fields.map { if (it.id == field.id) it.copy(visible = vis) else it })
                    },
                )
            }
        }
    }
}
