package com.glassdesign.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.glassdesign.glass.GlassEffectContainer
import com.glassdesign.glass.GlassSurfacePrimitive
import com.glassdesign.glass.SurfaceKind
import com.glassdesign.icons.GlassIcon
import com.glassdesign.theme.GlassTheme

// ============================================================================
// 1. GlassNavigationSplitView (Adaptive 2- or 3-column SwiftUI 27 split shell)
// ============================================================================

@Composable
fun GlassNavigationSplitView(
    modifier: Modifier = Modifier,
    sidebarOpen: Boolean = true,
    sidebarWidth: Dp = 240.dp,
    contentWidth: Dp = 300.dp,
    sidebar: (@Composable () -> Unit)? = null,
    content: (@Composable () -> Unit)? = null,
    detail: @Composable () -> Unit,
) {
    val colors = GlassTheme.colors
    Row(modifier = modifier.fillMaxSize()) {
        if (sidebar != null && sidebarOpen) {
            Box(
                modifier = Modifier
                    .width(sidebarWidth.coerceIn(160.dp, 420.dp))
                    .fillMaxHeight(),
            ) {
                sidebar()
            }
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(colors.lineSoft),
            )
        }
        if (content != null) {
            Box(
                modifier = Modifier
                    .width(contentWidth.coerceIn(200.dp, 520.dp))
                    .fillMaxHeight(),
            ) {
                content()
            }
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(colors.lineSoft),
            )
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
        ) {
            detail()
        }
    }
}

// ============================================================================
// 2. GlassNavigationStack (Declarative path-based navigation stack)
// ============================================================================

@Immutable
data class GlassNavEntry(
    val id: String,
    val title: String,
)

@Composable
fun GlassNavigationStack(
    path: List<GlassNavEntry>,
    onPop: () -> Unit,
    modifier: Modifier = Modifier,
    rootTitle: String = "",
    backLabel: String = "Back",
    content: @Composable BoxScope.(current: GlassNavEntry?) -> Unit,
) {
    val colors = GlassTheme.colors
    val current = path.lastOrNull()
    val headerTitle = current?.title ?: rootTitle

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (path.isNotEmpty()) {
                GlassSurfacePrimitive(
                    kind = SurfaceKind.Capsule,
                    shape = CircleShape,
                    interactive = true,
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClickLabel = backLabel,
                        onClick = onPop,
                    ),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        GlassIcon(
                            name = "chevron-left",
                            tint = colors.textPrimary,
                            size = 14.dp,
                        )
                        Text(
                            text = backLabel,
                            color = colors.textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
            if (headerTitle.isNotEmpty()) {
                Text(
                    text = headerTitle,
                    color = colors.textPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            content(current)
        }
    }
}

// ============================================================================
// 3. GlassInspector (Trailing `.inspector(isPresented:)` panel)
// ============================================================================

@Composable
fun GlassInspector(
    isPresented: Boolean,
    modifier: Modifier = Modifier,
    title: String = "",
    width: Dp = 280.dp,
    onClose: (() -> Unit)? = null,
    closeContentDescription: String = "Close Inspector",
    inspectorContent: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val colors = GlassTheme.colors
    Row(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
        ) {
            content()
        }
        AnimatedVisibility(
            visible = isPresented,
            enter = slideInHorizontally { it } + fadeIn(),
            exit = slideOutHorizontally { it } + fadeOut(),
        ) {
            Row(modifier = Modifier.fillMaxHeight()) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(colors.lineSoft),
                )
                Column(
                    modifier = Modifier
                        .width(width.coerceIn(220.dp, 480.dp))
                        .fillMaxHeight()
                        .background(colors.surfaceElevated)
                        .padding(16.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = title,
                            color = colors.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (onClose != null) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(colors.surfaceControl)
                                    .semantics {
                                        role = Role.Button
                                        contentDescription = closeContentDescription
                                    }
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = onClose,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                GlassIcon(name = "x", tint = colors.textSecondary, size = 14.dp)
                            }
                        }
                    }
                    inspectorContent()
                }
            }
        }
    }
}

// ============================================================================
// 4. GlassTabBar (Floating Liquid Glass capsule + optional detached circle action)
// ============================================================================

@Immutable
data class GlassTabBarItem(
    val id: String,
    val label: String,
    val iconName: String? = null,
)

@Composable
fun GlassTabBar(
    items: List<GlassTabBarItem>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    minimized: Boolean = false,
    prominentIconName: String? = null,
    prominentContentDescription: String = "Action",
    onProminentClick: (() -> Unit)? = null,
) {
    val colors = GlassTheme.colors
    GlassEffectContainer(modifier = modifier, spacing = 8.dp) {
        GlassSurfacePrimitive(
            kind = SurfaceKind.Capsule,
            shape = CircleShape,
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier
                    .padding(4.dp)
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEach { item ->
                    val isSelected = item.id == selectedId
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (isSelected) colors.surfaceSelection else Color.Transparent,
                            )
                            .selectable(
                                selected = isSelected,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab,
                                onClick = { onSelect(item.id) },
                            )
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (item.iconName != null) {
                            GlassIcon(
                                name = item.iconName,
                                tint = if (isSelected) colors.accent else colors.textSecondary,
                                size = 16.dp,
                            )
                        }
                        if (!minimized) {
                            Text(
                                text = item.label,
                                color = if (isSelected) colors.accent else colors.textSecondary,
                                fontSize = 13.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        if (prominentIconName != null && onProminentClick != null) {
            // Preserve 48x48 dp Android accessible touch target around the 44 dp glass circle.
            Box(
                modifier = Modifier
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .semantics {
                        role = Role.Button
                        contentDescription = prominentContentDescription
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onProminentClick,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                GlassSurfacePrimitive(
                    kind = SurfaceKind.Capsule,
                    shape = CircleShape,
                    interactive = true,
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(44.dp),
                ) {
                    GlassIcon(name = prominentIconName, tint = colors.textPrimary, size = 18.dp)
                }
            }
        }
    }
}

// ============================================================================
// 5. GlassCommandPalette (Spotlight command palette modal)
// ============================================================================

@Immutable
data class GlassCommandAction(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val shortcut: String? = null,
    val iconName: String? = null,
)

@Composable
fun GlassCommandPalette(
    open: Boolean,
    actions: List<GlassCommandAction>,
    onExecute: (String) -> Unit,
    onDismiss: () -> Unit,
    placeholder: String = "Search commands or jump to…",
    emptyMessage: String = "No matching commands",
) {
    var query by remember { mutableStateOf("") }

    // Keep reset above early return so closing clears query reliably.
    LaunchedEffect(open) {
        if (!open) query = ""
    }

    if (!open) return

    val colors = GlassTheme.colors
    val filtered = remember(query, actions) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) actions
        else actions.filter {
            it.title.lowercase().contains(q) || (it.subtitle?.lowercase()?.contains(q) == true)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.28f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.TopCenter,
        ) {
            GlassSurfacePrimitive(
                kind = SurfaceKind.Sheet,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .padding(top = 84.dp, start = 16.dp, end = 16.dp)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                    ) {
                        if (query.isEmpty()) {
                            Text(
                                text = placeholder,
                                color = colors.textTertiary,
                                fontSize = 15.sp,
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(color = colors.textPrimary, fontSize = 15.sp),
                            cursorBrush = SolidColor(colors.accent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(colors.lineSoft),
                    )
                    if (filtered.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = emptyMessage,
                                color = colors.textTertiary,
                                fontSize = 13.sp,
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                                .padding(6.dp),
                        ) {
                            itemsIndexed(filtered, key = { _, item -> item.id }) { _, item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = {
                                                onExecute(item.id)
                                                onDismiss()
                                            },
                                        )
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        if (item.iconName != null) {
                                            GlassIcon(
                                                name = item.iconName,
                                                tint = colors.textSecondary,
                                                size = 15.dp,
                                            )
                                        }
                                        Column {
                                            Text(
                                                text = item.title,
                                                color = colors.textPrimary,
                                                fontSize = 14.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (!item.subtitle.isNullOrEmpty()) {
                                                Text(
                                                    text = item.subtitle,
                                                    color = colors.textTertiary,
                                                    fontSize = 12.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                    if (!item.shortcut.isNullOrEmpty()) {
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = item.shortcut,
                                            color = colors.textTertiary,
                                            fontSize = 12.sp,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// 6. GlassFormValidator (Snapshot-backed Compose form validation helper)
// ============================================================================

class GlassFormValidator {
    private val errors = mutableStateMapOf<String, String>()

    fun validateRequired(field: String, value: String, message: String) {
        if (value.isBlank()) errors[field] = message else errors.remove(field)
    }

    fun validateRule(field: String, condition: Boolean, message: String) {
        if (!condition) errors[field] = message else errors.remove(field)
    }

    fun errorFor(field: String): String? = errors[field]

    val isValid: Boolean get() = errors.isEmpty()

    fun clear() = errors.clear()
}
