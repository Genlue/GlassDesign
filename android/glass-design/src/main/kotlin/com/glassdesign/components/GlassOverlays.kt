package com.glassdesign.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import com.glassdesign.ffi.FfiOverlayKind
import com.glassdesign.ffi.FfiOverlayStack
import com.glassdesign.ffi.GlassCoreBridge
import com.glassdesign.glass.SurfaceKind
import com.glassdesign.glass.glassAsymmetricShape
import com.glassdesign.glass.glassShape
import com.glassdesign.glass.LocalInsideGlassSurface
import com.glassdesign.glass.glassSurface
import com.glassdesign.icons.GlassIcon
import com.glassdesign.theme.GlassTheme
import com.glassdesign.tokens.GlassGeneratedTokens

val LocalOverlayStack = compositionLocalOf<FfiOverlayStack?> { null }

@Composable
fun GlassOverlayHost(
    content: @Composable BoxScope.() -> Unit,
) {
    val stack = remember { GlassCoreBridge.createOverlayStack() }
    DisposableEffect(stack) {
        onDispose { stack?.close() }
    }
    CompositionLocalProvider(LocalOverlayStack provides stack) {
        Box(modifier = Modifier.fillMaxSize(), content = content)
    }
}

@Composable
private fun rememberOverlayRegistration(open: Boolean, kind: FfiOverlayKind): Float {
    val stack = LocalOverlayStack.current
    var z by remember { mutableStateOf(1000f) }
    DisposableEffect(open, stack, kind) {
        var id: UInt? = null
        if (open && stack != null) {
            val res = stack.push(kind, null)
            id = res.id
            z = stack.zIndex(res.id).toFloat()
        }
        onDispose {
            id?.let { stack?.remove(it) }
        }
    }
    return z
}

@Composable
fun GlassDialog(
    open: Boolean,
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    dismissible: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val colors = GlassTheme.colors
    rememberOverlayRegistration(open, FfiOverlayKind.DIALOG)
    if (!open) return

    Dialog(
        onDismissRequest = { if (dismissible) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = dismissible,
            dismissOnClickOutside = dismissible,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Column(
            modifier = modifier
                .padding(GlassGeneratedTokens.Spacing.s8)
                .widthIn(min = 280.dp, max = 420.dp)
                .glassSurface(surface = SurfaceKind.Sheet, cornerRadius = GlassGeneratedTokens.Radii.xl, backdrop = null)
                .padding(GlassGeneratedTokens.Spacing.s8),
            verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s4),
        ) {
            Text(
                text = title,
                color = colors.textGlass1,
                fontSize = GlassGeneratedTokens.Typography.fs22,
                fontWeight = FontWeight.Bold,
            )
            if (!description.isNullOrBlank()) {
                Text(
                    text = description,
                    color = colors.textGlass3,
                    fontSize = GlassGeneratedTokens.Typography.fs13,
                )
            }
            CompositionLocalProvider(LocalInsideGlassSurface provides true) {
                content()
            }
            CompositionLocalProvider(LocalInsideGlassSurface provides true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3, Alignment.End),
                    content = actions,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassSheet(
    open: Boolean,
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    footer: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = GlassTheme.colors
    val widthClass = rememberGlassWidthSizeClass()
    rememberOverlayRegistration(open, FfiOverlayKind.SHEET)
    if (!open) return

    if (widthClass == WindowWidthSizeClass.Compact) {
        val sheetShape = glassAsymmetricShape(
            topStart = GlassGeneratedTokens.Radii.xl,
            topEnd = GlassGeneratedTokens.Radii.xl,
            bottomEnd = 0.dp,
            bottomStart = 0.dp,
        )
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            shape = sheetShape,
            containerColor = colors.surfaceElevated.copy(alpha = if (colors.isDark) 0.90f else 0.92f),
            scrimColor = colors.scrim,
        ) {
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(horizontal = GlassGeneratedTokens.Spacing.s7, vertical = GlassGeneratedTokens.Spacing.s4),
                verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s4),
            ) {
                Text(
                    text = title,
                    color = colors.textPrimary,
                    fontSize = GlassGeneratedTokens.Typography.fs22,
                    fontWeight = FontWeight.Bold,
                )
                if (!description.isNullOrBlank()) {
                    Text(text = description, color = colors.textSecondary, fontSize = GlassGeneratedTokens.Typography.fs13)
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
                    content = content,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = GlassGeneratedTokens.Spacing.s6),
                    horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3, Alignment.End),
                    content = footer,
                )
            }
        }
    } else {
        GlassDialog(
            open = open,
            title = title,
            description = description,
            onDismiss = onDismiss,
            actions = footer,
            content = content,
        )
    }
}

enum class DrawerSide {
    Left,
    Right,
}

@Composable
fun GlassDrawer(
    open: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    side: DrawerSide = DrawerSide.Right,
    width: Dp = 320.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = GlassTheme.colors
    val z = rememberOverlayRegistration(open, FfiOverlayKind.DRAWER)
    BackHandler(enabled = open, onBack = onDismiss)

    // Animate placement via layout IntOffset (instead of cached AnimatedVisibility layers)
    // so the drawer's liquidGlass re-samples live backdrop coordinates on every slide frame.
    val progress by animateFloatAsState(
        targetValue = if (open) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
        label = "glassDrawerProgress",
    )
    if (!open && progress <= 0.004f) return

    val drawerShape = if (side == DrawerSide.Left) {
        glassAsymmetricShape(
            topStart = 0.dp,
            topEnd = GlassGeneratedTokens.Radii.xl,
            bottomEnd = GlassGeneratedTokens.Radii.xl,
            bottomStart = 0.dp,
        )
    } else {
        glassAsymmetricShape(
            topStart = GlassGeneratedTokens.Radii.xl,
            topEnd = 0.dp,
            bottomEnd = 0.dp,
            bottomStart = GlassGeneratedTokens.Radii.xl,
        )
    }

    Box(modifier = Modifier.fillMaxSize().zIndex(z)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.scrim.copy(alpha = colors.scrim.alpha * progress))
                .then(
                    if (open) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismiss,
                        )
                    } else {
                        Modifier
                    },
                ),
        )
        Column(
            modifier = modifier
                .align(if (side == DrawerSide.Right) Alignment.CenterEnd else Alignment.CenterStart)
                .width(width)
                .fillMaxHeight()
                .offset {
                    val wPx = width.toPx()
                    val dx = if (side == DrawerSide.Right) {
                        ((1f - progress) * wPx).roundToInt()
                    } else {
                        (-(1f - progress) * wPx).roundToInt()
                    }
                    IntOffset(dx, 0)
                }
                .glassSurface(
                    surface = SurfaceKind.Sheet,
                    shape = drawerShape,
                    cornerRadius = GlassGeneratedTokens.Radii.xl,
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(GlassGeneratedTokens.Spacing.s7)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s4),
        ) {
            CompositionLocalProvider(LocalInsideGlassSurface provides true) {
                content()
            }
        }
    }
}

data class MenuItemData(
    val id: String,
    val label: String,
    val icon: String? = null,
    val shortcut: String? = null,
    val checked: Boolean = false,
    val danger: Boolean = false,
    val disabled: Boolean = false,
    val separatorBefore: Boolean = false,
    val children: List<MenuItemData> = emptyList(),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassMenu(
    open: Boolean,
    items: List<MenuItemData>,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = GlassTheme.strings.raw.menuLabel,
) {
    val colors = GlassTheme.colors
    val widthClass = rememberGlassWidthSizeClass()
    var activeSubmenu by remember(open) { mutableStateOf<MenuItemData?>(null) }
    rememberOverlayRegistration(open, FfiOverlayKind.MENU)
    if (!open) return

    val displayed = activeSubmenu?.children ?: items

    if (widthClass == WindowWidthSizeClass.Compact) {
        val menuSheetShape = glassAsymmetricShape(
            topStart = GlassGeneratedTokens.Radii.xl,
            topEnd = GlassGeneratedTokens.Radii.xl,
            bottomEnd = 0.dp,
            bottomStart = 0.dp,
        )
        ModalBottomSheet(
            onDismissRequest = {
                activeSubmenu = null
                onDismiss()
            },
            shape = menuSheetShape,
            containerColor = colors.surfaceElevated.copy(alpha = if (colors.isDark) 0.90f else 0.92f),
            scrimColor = colors.scrim,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = GlassGeneratedTokens.Spacing.s6, vertical = GlassGeneratedTokens.Spacing.s4),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = GlassGeneratedTokens.Spacing.s3),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
                ) {
                    if (activeSubmenu != null) {
                        GlassIconButton(
                            icon = GlassGeneratedTokens.IconKey.ARROW_LEFT,
                            label = "Back",
                            onClick = { activeSubmenu = null },
                        )
                    }
                    Text(
                        text = activeSubmenu?.label ?: title,
                        color = colors.textPrimary,
                        fontSize = GlassGeneratedTokens.Typography.fs17,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                displayed.forEach { item ->
                    if (item.separatorBefore) {
                        GlassDivider(modifier = Modifier.padding(vertical = 4.dp))
                    }
                    MenuRowItem(
                        item = item,
                        onClick = {
                            if (item.children.isNotEmpty()) {
                                activeSubmenu = item
                            } else {
                                onSelect(item.id)
                                activeSubmenu = null
                                onDismiss()
                            }
                        },
                    )
                }
                Spacer(Modifier.height(GlassGeneratedTokens.Spacing.s6))
            }
        }
    } else {
        DropdownMenu(
            expanded = open,
            onDismissRequest = {
                activeSubmenu = null
                onDismiss()
            },
            modifier = modifier
                .widthIn(min = 210.dp, max = 280.dp)
                .glassSurface(surface = SurfaceKind.Menu, backdrop = null)
                .padding(4.dp),
        ) {
            CompositionLocalProvider(LocalInsideGlassSurface provides true) {
            if (activeSubmenu != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 40.dp)
                        .clickable { activeSubmenu = null }
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GlassIcon(key = GlassGeneratedTokens.IconKey.ARROW_LEFT, size = 14.dp, tint = colors.textSecondary)
                    Text(activeSubmenu!!.label, color = colors.textSecondary, fontSize = GlassGeneratedTokens.Typography.fs12, fontWeight = FontWeight.SemiBold)
                }
                GlassDivider()
            }
            displayed.forEach { item ->
                if (item.separatorBefore) {
                    GlassDivider(modifier = Modifier.padding(vertical = 3.dp))
                }
                MenuRowItem(
                    item = item,
                    onClick = {
                        if (item.children.isNotEmpty()) {
                            activeSubmenu = item
                        } else {
                            onSelect(item.id)
                            activeSubmenu = null
                            onDismiss()
                        }
                    },
                )
            }
            }
        }
    }
}

@Composable
private fun MenuRowItem(
    item: MenuItemData,
    onClick: () -> Unit,
) {
    val colors = GlassTheme.colors
    val fg = when {
        item.danger -> colors.danger
        else -> colors.textPrimary
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = GlassGeneratedTokens.Metrics.minTouchTarget)
            .clip(glassShape(GlassGeneratedTokens.Radii.sm))
            .alpha(if (item.disabled) 0.4f else 1f)
            .clickable(enabled = !item.disabled, onClick = onClick)
            .padding(horizontal = GlassGeneratedTokens.Spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
    ) {
        when {
            item.checked -> GlassIcon(key = GlassGeneratedTokens.IconKey.CHECK, size = 15.dp, tint = colors.accent)
            item.icon != null -> GlassIcon(key = item.icon, size = 15.dp, tint = fg)
            else -> Spacer(Modifier.width(15.dp))
        }
        Text(
            text = item.label,
            color = fg,
            fontSize = GlassGeneratedTokens.Typography.fs13,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        if (item.children.isNotEmpty()) {
            GlassIcon(key = GlassGeneratedTokens.IconKey.CHEVRON_RIGHT, size = 14.dp, tint = colors.textTertiary)
        } else if (!item.shortcut.isNullOrBlank()) {
            Text(
                text = item.shortcut,
                color = colors.textTertiary,
                fontSize = GlassGeneratedTokens.Typography.fs11,
            )
        }
    }
}

@Composable
fun GlassMenuButton(
    label: String,
    items: List<MenuItemData>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    icon: String? = null,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        if (label.isEmpty() && icon != null) {
            GlassIconButton(
                icon = icon,
                label = GlassTheme.strings.raw.menuLabel,
                onClick = { open = true },
            )
        } else {
            GlassButton(
                label = label,
                icon = icon,
                onClick = { open = true },
            )
        }
        GlassMenu(
            open = open,
            items = items,
            onSelect = onSelect,
            onDismiss = { open = false },
            title = label.ifBlank { GlassTheme.strings.raw.menuLabel },
        )
    }
}

enum class PopoverPlacement {
    BottomStart,
    BottomEnd,
    TopStart,
    TopEnd,
    RightStart,
    LeftStart,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassPopover(
    open: Boolean,
    onDismiss: () -> Unit,
    trigger: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    title: String = GlassTheme.strings.raw.popoverLabel,
    placement: PopoverPlacement = PopoverPlacement.BottomStart,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = GlassTheme.colors
    val widthClass = rememberGlassWidthSizeClass()
    rememberOverlayRegistration(open, FfiOverlayKind.POPOVER)

    Box(modifier = modifier) {
        trigger()
        if (open) {
            if (widthClass == WindowWidthSizeClass.Compact) {
                val popSheetShape = glassAsymmetricShape(
                    topStart = GlassGeneratedTokens.Radii.xl,
                    topEnd = GlassGeneratedTokens.Radii.xl,
                    bottomEnd = 0.dp,
                    bottomStart = 0.dp,
                )
                ModalBottomSheet(
                    onDismissRequest = onDismiss,
                    shape = popSheetShape,
                    containerColor = colors.surfaceElevated.copy(alpha = if (colors.isDark) 0.90f else 0.92f),
                    scrimColor = colors.scrim,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = GlassGeneratedTokens.Spacing.s7, vertical = GlassGeneratedTokens.Spacing.s4),
                        verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s4),
                    ) {
                        Text(title, color = colors.textPrimary, fontSize = GlassGeneratedTokens.Typography.fs17, fontWeight = FontWeight.SemiBold)
                        content()
                        Spacer(Modifier.height(GlassGeneratedTokens.Spacing.s6))
                    }
                }
            } else {
                DropdownMenu(
                    expanded = open,
                    onDismissRequest = onDismiss,
                    modifier = Modifier
                        .widthIn(min = 220.dp, max = 300.dp)
                        .glassSurface(surface = SurfaceKind.Panel, backdrop = null)
                        .padding(GlassGeneratedTokens.Spacing.s5),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3)) {
                        CompositionLocalProvider(LocalInsideGlassSurface provides true) {
                            content()
                        }
                    }
                }
            }
        }
    }
}

enum class ExpandOrigin {
    TopStart,
    TopEnd,
    BottomStart,
    BottomEnd,
    Center,
}

/**
 * Touch-friendly in-place expanding card (`GlassExpandCard`):
 * triggers via tap or long-press (no hover-only interaction required on Android) and expands smoothly
 * with a liquid glass [SurfaceKind.Panel] or [SurfaceKind.Sheet].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GlassExpandCard(
    title: String,
    trigger: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    expanded: Boolean? = null,
    onExpandedChange: ((Boolean) -> Unit)? = null,
    origin: ExpandOrigin = ExpandOrigin.TopStart,
    footer: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = GlassTheme.colors
    var internalOpen by remember { mutableStateOf(false) }
    val isOpen = expanded ?: internalOpen
    fun setOpen(next: Boolean) {
        if (onExpandedChange != null) onExpandedChange(next) else internalOpen = next
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3)) {
        Box(
            modifier = Modifier.combinedClickable(
                onClick = { setOpen(!isOpen) },
                onLongClick = { setOpen(true) },
            ),
        ) {
            trigger()
        }

        AnimatedVisibility(
            visible = isOpen,
            enter = fadeIn() + scaleIn(initialScale = 0.94f),
            exit = fadeOut() + scaleOut(targetScale = 0.94f),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .glassSurface(surface = SurfaceKind.Panel, cornerRadius = GlassGeneratedTokens.Radii.lg)
                    .padding(GlassGeneratedTokens.Spacing.s6),
                verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s4),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = title,
                        color = colors.textGlass1,
                        fontSize = GlassGeneratedTokens.Typography.fs15,
                        fontWeight = FontWeight.SemiBold,
                    )
                    GlassIconButton(
                        icon = GlassGeneratedTokens.IconKey.X,
                        label = GlassTheme.strings.raw.close,
                        variant = IconButtonVariant.Plain,
                        onClick = { setOpen(false) },
                    )
                }
                CompositionLocalProvider(LocalInsideGlassSurface provides true) {
                    content()
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3, Alignment.End),
                    content = footer,
                )
            }
        }
    }
}

enum class TooltipPlacement {
    Top,
    Bottom,
    Left,
    Right,
}

/**
 * Touch-accessible tooltip (`GlassTooltip`): displays on tap or long-press, auto-dismissing when
 * dismissed or tapped outside.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GlassTooltip(
    label: String,
    modifier: Modifier = Modifier,
    placement: TooltipPlacement = TooltipPlacement.Top,
    content: @Composable () -> Unit,
) {
    val colors = GlassTheme.colors
    var visible by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        Box(
            modifier = Modifier.combinedClickable(
                onClick = { visible = !visible },
                onLongClick = { visible = true },
            ),
        ) {
            content()
        }
        if (visible) {
            DropdownMenu(
                expanded = visible,
                onDismissRequest = { visible = false },
                modifier = Modifier
                    .glassSurface(surface = SurfaceKind.Capsule, backdrop = null)
                    .padding(horizontal = GlassGeneratedTokens.Spacing.s5, vertical = GlassGeneratedTokens.Spacing.s2),
            ) {
                Text(
                    text = label,
                    color = colors.textGlass1,
                    fontSize = GlassGeneratedTokens.Typography.fs12,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}
