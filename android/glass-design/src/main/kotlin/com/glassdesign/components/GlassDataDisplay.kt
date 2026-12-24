package com.glassdesign.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glassdesign.ffi.FfiDataRow
import com.glassdesign.ffi.FfiSelectionMode
import com.glassdesign.ffi.FfiSortDir
import com.glassdesign.ffi.FfiSortSpec
import com.glassdesign.ffi.FfiTreeInputNode
import com.glassdesign.ffi.FfiTreeRowKind
import com.glassdesign.ffi.GlassCoreBridge
import com.glassdesign.glass.glassCapsuleShape
import com.glassdesign.glass.glassShape
import com.glassdesign.icons.GlassIcon
import com.glassdesign.theme.GlassTheme
import com.glassdesign.tokens.GlassGeneratedTokens

data class BreadcrumbItem(
    val label: String,
    val icon: String? = null,
    val onClick: (() -> Unit)? = null,
)

@Composable
fun GlassBreadcrumb(
    items: List<BreadcrumbItem>,
    modifier: Modifier = Modifier,
) {
    val colors = GlassTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
    ) {
        items.forEachIndexed { idx, item ->
            val isLast = idx == items.lastIndex
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 36.dp)
                    .clip(glassCapsuleShape())
                    .then(
                        if (!isLast && item.onClick != null) {
                            Modifier.clickable(onClick = item.onClick)
                        } else {
                            Modifier
                        },
                    )
                    .padding(horizontal = GlassGeneratedTokens.Spacing.s2),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
            ) {
                if (item.icon != null) {
                    GlassIcon(
                        key = item.icon,
                        size = 14.dp,
                        tint = if (isLast) colors.textPrimary else colors.textTertiary,
                    )
                }
                Text(
                    text = item.label,
                    color = if (isLast) colors.textPrimary else colors.textSecondary,
                    fontSize = GlassGeneratedTokens.Typography.fs12,
                    fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Medium,
                )
            }
            if (!isLast) {
                GlassIcon(
                    key = GlassGeneratedTokens.IconKey.CHEVRON_RIGHT,
                    size = 12.dp,
                    tint = colors.textQuaternary,
                )
            }
        }
    }
}

data class GlassListItem(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val meta: String? = null,
    val icon: String? = null,
    val chevron: Boolean = false,
)

enum class ListSelectionMode {
    None,
    Single,
    Multiple;

    fun toFfi(): FfiSelectionMode = when (this) {
        None -> FfiSelectionMode.NONE
        Single -> FfiSelectionMode.SINGLE
        Multiple -> FfiSelectionMode.MULTIPLE
    }
}

@Composable
fun GlassList(
    items: List<GlassListItem>,
    selectedIds: List<String>,
    onSelectionChange: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
    selectionMode: ListSelectionMode = ListSelectionMode.Single,
    onActivate: ((String) -> Unit)? = null,
) {
    val colors = GlassTheme.colors
    val order = remember(items) { items.map { it.id } }
    var anchor by remember { mutableStateOf<String?>(selectedIds.firstOrNull()) }

    Column(modifier = modifier.fillMaxWidth()) {
        items.forEachIndexed { idx, item ->
            val selected = item.id in selectedIds
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .background(if (selected) colors.accent.copy(alpha = 0.92f) else Color.Transparent)
                    .clickable {
                        if (selectionMode != ListSelectionMode.None) {
                            val res = GlassCoreBridge.clickSelection(
                                mode = selectionMode.toFfi(),
                                selected = selectedIds,
                                anchor = anchor,
                                id = item.id,
                                order = order,
                                toggle = selectionMode == ListSelectionMode.Multiple,
                                range = false,
                            )
                            anchor = res.anchor
                            onSelectionChange(res.selected)
                        }
                        onActivate?.invoke(item.id)
                    }
                    .padding(horizontal = GlassGeneratedTokens.Spacing.s6, vertical = GlassGeneratedTokens.Spacing.s3),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s4),
            ) {
                if (item.icon != null) {
                    GlassIcon(
                        key = item.icon,
                        size = 18.dp,
                        tint = if (selected) colors.textOnAccent else colors.textSecondary,
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = item.title,
                        color = if (selected) colors.textOnAccent else colors.textPrimary,
                        fontSize = GlassGeneratedTokens.Typography.fs15,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    )
                    if (!item.subtitle.isNullOrBlank()) {
                        Text(
                            text = item.subtitle,
                            color = if (selected) colors.textOnAccent.copy(alpha = 0.80f) else colors.textTertiary,
                            fontSize = GlassGeneratedTokens.Typography.fs12,
                        )
                    }
                }
                if (!item.meta.isNullOrBlank()) {
                    Text(
                        text = item.meta,
                        color = if (selected) colors.textOnAccent.copy(alpha = 0.84f) else colors.textSecondary,
                        fontSize = GlassGeneratedTokens.Typography.fs12,
                    )
                }
                if (item.chevron) {
                    GlassIcon(key = GlassGeneratedTokens.IconKey.CHEVRON_RIGHT, size = 14.dp, tint = if (selected) colors.textOnAccent.copy(alpha = 0.85f) else colors.textTertiary)
                } else if (selected && selectionMode == ListSelectionMode.Multiple) {
                    GlassIcon(key = GlassGeneratedTokens.IconKey.CHECK, size = 16.dp, tint = colors.textOnAccent)
                }
            }
            if (idx < items.lastIndex) {
                GlassDivider()
            }
        }
    }
}

@Composable
fun GlassTile(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: String = GlassGeneratedTokens.IconKey.IMAGE,
    badge: String? = null,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val colors = GlassTheme.colors
    val shape = glassShape(14.dp)
    Column(
        modifier = modifier
            .defaultMinSize(minWidth = 104.dp, minHeight = 88.dp)
            .clip(shape)
            .background(if (selected) colors.accent.copy(alpha = 0.92f) else colors.surfaceWell, shape)
            .border(
                width = if (selected) 0.5.dp else 0.5.dp,
                color = if (selected) Color.White.copy(alpha = 0.24f) else colors.lineSoft,
                shape = shape,
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(GlassGeneratedTokens.Spacing.s5),
        verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassIcon(key = icon, size = 20.dp, tint = if (selected) colors.textOnAccent else colors.textSecondary)
            if (!badge.isNullOrBlank()) {
                GlassBadge(label = badge, variant = BadgeVariant.Accent)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                color = if (selected) colors.textOnAccent else colors.textPrimary,
                fontSize = GlassGeneratedTokens.Typography.fs13,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = if (selected) colors.textOnAccent.copy(alpha = 0.80f) else colors.textTertiary,
                    fontSize = GlassGeneratedTokens.Typography.fs11,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

enum class ColAlign {
    Left,
    Center,
    Right,
}

enum class SortDir {
    Asc,
    Desc;

    fun toFfi(): FfiSortDir = if (this == Asc) FfiSortDir.ASC else FfiSortDir.DESC
}

data class SortSpec(
    val key: String,
    val dir: SortDir,
) {
    fun toFfi(): FfiSortSpec = FfiSortSpec(key, dir.toFfi())
}

data class DataColumn(
    val key: String,
    val title: String,
    val width: Dp = 132.dp,
    val align: ColAlign = ColAlign.Left,
    val sortable: Boolean = false,
    val editable: Boolean = false,
)

data class DataRow(
    val id: String,
    val cells: List<String>,
)

@Composable
fun GlassDataTable(
    columns: List<DataColumn>,
    rows: List<DataRow>,
    modifier: Modifier = Modifier,
    selectionMode: ListSelectionMode = ListSelectionMode.Single,
    selectedIds: List<String> = emptyList(),
    onSelectionChange: (List<String>) -> Unit = {},
    sort: SortSpec? = null,
    onSortChange: ((SortSpec?) -> Unit)? = null,
    serverSorted: Boolean = false,
    onCellCommit: ((rowId: String, colKey: String, newValue: String) -> Unit)? = null,
    maxHeight: Dp = 320.dp,
) {
    val colors = GlassTheme.colors
    val strings = GlassTheme.strings
    var internalSort by remember { mutableStateOf(sort) }
    val activeSort = if (onSortChange != null) sort else internalSort

    val colKeys = remember(columns) { columns.map { it.key } }
    val displayRows = remember(rows, colKeys, activeSort, serverSorted) {
        if (serverSorted || activeSort == null) {
            rows
        } else {
            val ffiRows = rows.map { FfiDataRow(it.id, it.cells) }
            val indices = GlassCoreBridge.sortTableRowIndices(ffiRows, colKeys, activeSort.toFfi())
            indices.mapNotNull { rows.getOrNull(it) }
        }
    }
    val rowOrder = remember(displayRows) { displayRows.map { it.id } }
    var editingCell by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    var editDraft by remember { mutableStateOf("") }

    val shape = glassShape(GlassGeneratedTokens.Radii.md)
    val hScroll = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceContent, shape)
            .border(0.5.dp, colors.line, shape),
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(hScroll)
                .background(colors.surfaceSunken),
        ) {
            columns.forEach { col ->
                val isSorted = activeSort?.key == col.key
                Row(
                    modifier = Modifier
                        .width(col.width)
                        .defaultMinSize(minHeight = 44.dp)
                        .then(
                            if (col.sortable) {
                                Modifier.clickable {
                                    val nextFfi = GlassCoreBridge.nextTableSort(
                                        activeSort?.toFfi(),
                                        col.key,
                                        serverSorted,
                                    )
                                    val next = nextFfi?.let {
                                        SortSpec(it.key, if (it.dir == FfiSortDir.ASC) SortDir.Asc else SortDir.Desc)
                                    }
                                    if (onSortChange != null) onSortChange(next) else internalSort = next
                                }
                            } else {
                                Modifier
                            },
                        )
                        .padding(horizontal = GlassGeneratedTokens.Spacing.s4),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = when (col.align) {
                        ColAlign.Right -> Arrangement.End
                        ColAlign.Center -> Arrangement.Center
                        ColAlign.Left -> Arrangement.Start
                    },
                ) {
                    Text(
                        text = col.title,
                        color = if (isSorted) colors.accent else colors.textSecondary,
                        fontSize = GlassGeneratedTokens.Typography.fs12,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isSorted) {
                        Spacer(Modifier.width(4.dp))
                        GlassIcon(
                            key = if (activeSort.dir == SortDir.Asc) {
                                GlassGeneratedTokens.IconKey.CHEVRON_UP
                            } else {
                                GlassGeneratedTokens.IconKey.CHEVRON_DOWN
                            },
                            size = 12.dp,
                            tint = colors.accent,
                        )
                    }
                }
            }
        }
        GlassDivider()

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxHeight),
        ) {
            items(displayRows, key = { it.id }) { row ->
                val selected = row.id in selectedIds
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(hScroll)
                        .defaultMinSize(minHeight = 44.dp)
                        .background(if (selected) colors.surfaceSelectionStrong else Color.Transparent)
                        .clickable {
                            if (selectionMode != ListSelectionMode.None) {
                                val res = GlassCoreBridge.clickSelection(
                                    mode = selectionMode.toFfi(),
                                    selected = selectedIds,
                                    anchor = null,
                                    id = row.id,
                                    order = rowOrder,
                                    toggle = selectionMode == ListSelectionMode.Multiple,
                                    range = false,
                                )
                                onSelectionChange(res.selected)
                            }
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    columns.forEachIndexed { ci, col ->
                        val cellText = row.cells.getOrNull(ci).orEmpty()
                        Box(
                            modifier = Modifier
                                .width(col.width)
                                .defaultMinSize(minHeight = 44.dp)
                                .then(
                                    if (col.editable && onCellCommit != null) {
                                        Modifier.clickable {
                                            editingCell = Triple(row.id, col.key, col.title)
                                            editDraft = cellText
                                        }
                                    } else {
                                        Modifier
                                    },
                                )
                                .padding(horizontal = GlassGeneratedTokens.Spacing.s4),
                            contentAlignment = when (col.align) {
                                ColAlign.Right -> Alignment.CenterEnd
                                ColAlign.Center -> Alignment.Center
                                ColAlign.Left -> Alignment.CenterStart
                            },
                        ) {
                            Text(
                                text = cellText,
                                color = colors.textPrimary,
                                fontSize = GlassGeneratedTokens.Typography.fs13,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                GlassDivider()
            }
        }

        // Status footer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surfaceSunken)
                .padding(horizontal = GlassGeneratedTokens.Spacing.s5, vertical = GlassGeneratedTokens.Spacing.s2),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val statusText = if (selectedIds.isEmpty()) {
                strings.fill(strings.raw.rowsStatusFmt, "n" to displayRows.size.toString())
            } else {
                strings.fill(
                    strings.raw.rowsSelectedFmt,
                    "n" to displayRows.size.toString(),
                    "m" to selectedIds.size.toString(),
                )
            }
            Text(text = statusText, color = colors.textTertiary, fontSize = GlassGeneratedTokens.Typography.fs11)
        }
    }

    editingCell?.let { (rowId, colKey, colTitle) ->
        AlertDialog(
            onDismissRequest = { editingCell = null },
            containerColor = colors.surfaceElevated,
            title = {
                Text(
                    text = strings.fill(strings.raw.editCellFmt, "title" to colTitle),
                    color = colors.textPrimary,
                    fontSize = GlassGeneratedTokens.Typography.fs17,
                    fontWeight = FontWeight.SemiBold,
                )
            },
            text = {
                GlassField(value = editDraft, onValueChange = { editDraft = it })
            },
            confirmButton = {
                GlassButton(
                    label = strings.raw.confirm,
                    variant = ButtonVariant.Primary,
                    onClick = {
                        onCellCommit?.invoke(rowId, colKey, editDraft)
                        editingCell = null
                    },
                )
            },
            dismissButton = {
                GlassButton(
                    label = strings.raw.cancel,
                    variant = ButtonVariant.Plain,
                    onClick = { editingCell = null },
                )
            },
        )
    }
}

data class TreeNodeItem(
    val id: String,
    val parentId: String? = null,
    val label: String,
    val icon: String? = null,
    val badge: String? = null,
    val disabled: Boolean = false,
    val loading: Boolean = false,
    val errorMessage: String? = null,
)

@Composable
fun GlassTreeView(
    nodes: List<TreeNodeItem>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    initialExpandedIds: Set<String> = emptySet(),
    onRetry: ((String) -> Unit)? = null,
    maxHeight: Dp = 320.dp,
) {
    val colors = GlassTheme.colors
    val strings = GlassTheme.strings
    var expandedIds by remember { mutableStateOf(initialExpandedIds) }

    val ffiNodes = remember(nodes) {
        nodes.map {
            FfiTreeInputNode(
                id = it.id,
                parentId = it.parentId,
                label = it.label,
                icon = it.icon,
                badge = it.badge,
                disabled = it.disabled,
                loading = it.loading,
                errorMessage = it.errorMessage,
            )
        }
    }
    val rows = remember(ffiNodes, expandedIds, strings.raw.loading) {
        GlassCoreBridge.flattenTree(ffiNodes, expandedIds.toList(), strings.raw.loading)
    }

    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight),
    ) {
        items(rows, key = { it.key }) { row ->
            val selected = row.key == selectedId && row.kind is FfiTreeRowKind.Node
            val indent = (row.depth.toInt() * 18).dp
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 44.dp)
                    .clip(glassShape(GlassGeneratedTokens.Radii.sm))
                    .background(if (selected) colors.accent.copy(alpha = 0.92f) else Color.Transparent)
                    .alpha(if (row.disabled) 0.45f else 1f)
                    .clickable(enabled = !row.disabled && row.kind is FfiTreeRowKind.Node) {
                        if (row.branch) {
                            expandedIds = if (row.expanded) expandedIds - row.key else expandedIds + row.key
                        }
                        onSelect(row.key)
                    }
                    .padding(start = 8.dp + indent, end = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
            ) {
                when (row.kind) {
                    is FfiTreeRowKind.Loading -> {
                        GlassSpinner(size = 14.dp)
                        Text(row.label, color = colors.textTertiary, fontSize = GlassGeneratedTokens.Typography.fs12)
                    }
                    is FfiTreeRowKind.Error -> {
                        GlassIcon(key = GlassGeneratedTokens.IconKey.TRIANGLE_ALERT, size = 14.dp, tint = colors.danger)
                        Text(row.label, color = colors.danger, fontSize = GlassGeneratedTokens.Typography.fs12, modifier = Modifier.weight(1f))
                        if (onRetry != null) {
                            GlassButton(
                                label = strings.raw.retry,
                                variant = ButtonVariant.Plain,
                                onClick = { row.parent?.let(onRetry) },
                            )
                        }
                    }
                    is FfiTreeRowKind.Node -> {
                        if (row.branch) {
                            GlassIcon(
                                key = if (row.expanded) GlassGeneratedTokens.IconKey.CHEVRON_DOWN else GlassGeneratedTokens.IconKey.CHEVRON_RIGHT,
                                size = 13.dp,
                                tint = colors.textTertiary,
                            )
                        } else {
                            Spacer(Modifier.width(13.dp))
                        }
                        if (row.icon != null) {
                            GlassIcon(
                                key = row.icon!!,
                                size = 16.dp,
                                tint = if (selected) colors.textOnAccent else colors.textSecondary,
                            )
                        }
                        Text(
                            text = row.label,
                            color = if (selected) colors.textOnAccent else colors.textPrimary,
                            fontSize = GlassGeneratedTokens.Typography.fs13,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.weight(1f),
                        )
                        if (row.badge != null) {
                            GlassBadge(label = row.badge!!, variant = BadgeVariant.Default)
                        }
                    }
                }
            }
        }
    }
}

data class CollectionItemData(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val icon: String = GlassGeneratedTokens.IconKey.LAYERS,
)

enum class CollectionLayout {
    Grid,
    List,
}

@Composable
fun GlassCollectionView(
    items: List<CollectionItemData>,
    selectedIds: List<String>,
    onSelectionChange: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
    layout: CollectionLayout = CollectionLayout.Grid,
    columns: Int = 3,
    selectionMode: ListSelectionMode = ListSelectionMode.Multiple,
    maxHeight: Dp = 320.dp,
) {
    val order = remember(items) { items.map { it.id } }
    if (layout == CollectionLayout.List) {
        GlassList(
            items = items.map { GlassListItem(it.id, it.title, it.subtitle, icon = it.icon) },
            selectedIds = selectedIds,
            onSelectionChange = onSelectionChange,
            selectionMode = selectionMode,
            modifier = modifier.heightIn(max = maxHeight),
        )
    } else {
        val chunked = remember(items, columns) { items.chunked(columns.coerceAtLeast(1)) }
        LazyColumn(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(max = maxHeight),
            verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
        ) {
            items(chunked) { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
                ) {
                    rowItems.forEach { item ->
                        val selected = item.id in selectedIds
                        GlassTile(
                            title = item.title,
                            subtitle = item.subtitle,
                            icon = item.icon,
                            selected = selected,
                            onClick = {
                                val res = GlassCoreBridge.clickSelection(
                                    mode = selectionMode.toFfi(),
                                    selected = selectedIds,
                                    anchor = null,
                                    id = item.id,
                                    order = order,
                                    toggle = selectionMode == ListSelectionMode.Multiple,
                                    range = false,
                                )
                                onSelectionChange(res.selected)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat((columns - rowItems.size).coerceAtLeast(0)) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
fun GlassPagination(
    currentPage: Int,
    totalPages: Int,
    onPageChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GlassTheme.colors
    val strings = GlassTheme.strings
    val pages = remember(currentPage, totalPages) {
        GlassCoreBridge.paginationPages(currentPage, totalPages)
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
    ) {
        GlassIconButton(
            icon = GlassGeneratedTokens.IconKey.CHEVRON_LEFT,
            label = strings.raw.prevPage,
            disabled = currentPage <= 1,
            onClick = { onPageChange((currentPage - 1).coerceAtLeast(1)) },
        )
        pages.forEach { pageOpt ->
            if (pageOpt == null) {
                Text("…", color = colors.textTertiary, modifier = Modifier.padding(horizontal = 4.dp))
            } else {
                val active = pageOpt == currentPage
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (active) colors.accent else colors.surfaceControl, CircleShape)
                        .clickable { onPageChange(pageOpt) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = pageOpt.toString(),
                        color = if (active) colors.textOnAccent else colors.textPrimary,
                        fontSize = GlassGeneratedTokens.Typography.fs13,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        GlassIconButton(
            icon = GlassGeneratedTokens.IconKey.CHEVRON_RIGHT,
            label = strings.raw.nextPage,
            disabled = currentPage >= totalPages,
            onClick = { onPageChange((currentPage + 1).coerceAtMost(totalPages)) },
        )
    }
}

@Composable
fun GlassInspector(
    title: String,
    tabs: List<String>,
    selectedTab: String,
    onSelectTab: (String) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = GlassTheme.colors
    val shape = glassShape(GlassGeneratedTokens.Radii.lg)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceCard, shape)
            .border(0.5.dp, colors.lineSoft, shape)
            .padding(GlassGeneratedTokens.Spacing.s6),
        verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s5),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                color = colors.textPrimary,
                fontSize = GlassGeneratedTokens.Typography.fs15,
                fontWeight = FontWeight.SemiBold,
            )
            GlassSegmented(
                options = tabs.map { GlassSegmentedOption(it, it) },
                value = selectedTab,
                onValueChange = onSelectTab,
                compact = true,
            )
        }
        GlassDivider()
        Column(verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s4), content = content)
    }
}

@Composable
fun GlassPropList(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3)) {
        GlassSectionTitle(text = title)
        Column(verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2), content = content)
    }
}

@Composable
fun GlassPropRow(
    label: String,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = GlassTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 36.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, color = colors.textSecondary, fontSize = GlassGeneratedTokens.Typography.fs13)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
            content = content,
        )
    }
}

data class OutlineItemData(
    val id: String,
    val label: String,
    val depth: Int = 0,
    val icon: String? = null,
)

@Composable
fun GlassOutline(
    items: List<OutlineItemData>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GlassTheme.colors
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items.forEach { item ->
            val active = item.id == selectedId
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 40.dp)
                    .clip(glassShape(GlassGeneratedTokens.Radii.sm))
                    .background(if (active) colors.accent.copy(alpha = 0.92f) else Color.Transparent)
                    .clickable { onSelect(item.id) }
                    .padding(start = (10 + item.depth * 16).dp, end = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
            ) {
                if (item.icon != null) {
                    GlassIcon(
                        key = item.icon,
                        size = 15.dp,
                        tint = if (active) colors.textOnAccent else colors.textTertiary,
                    )
                }
                Text(
                    text = item.label,
                    color = if (active) colors.textOnAccent else colors.textSecondary,
                    fontSize = GlassGeneratedTokens.Typography.fs13,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

enum class StatusTone {
    Neutral,
    Success,
    Warning,
    Danger,
}

@Composable
fun GlassStatusBar(
    modifier: Modifier = Modifier,
    right: @Composable RowScope.() -> Unit = {},
    content: @Composable RowScope.() -> Unit,
) {
    val colors = GlassTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surfaceContent)
            .border(0.5.dp, colors.lineSoft)
            .padding(horizontal = GlassGeneratedTokens.Spacing.s5, vertical = GlassGeneratedTokens.Spacing.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s5),
            content = content,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
            content = right,
        )
    }
}

@Composable
fun GlassStatusItem(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    icon: String? = null,
    tone: StatusTone = StatusTone.Neutral,
    onClick: (() -> Unit)? = null,
) {
    val colors = GlassTheme.colors
    val dotColor = when (tone) {
        StatusTone.Success -> colors.success
        StatusTone.Warning -> colors.warning
        StatusTone.Danger -> colors.danger
        StatusTone.Neutral -> null
    }
    Row(
        modifier = modifier
            .clip(glassCapsuleShape())
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
    ) {
        if (dotColor != null) {
            Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(dotColor))
        } else if (icon != null) {
            GlassIcon(key = icon, size = 13.dp, tint = colors.textTertiary)
        }
        Text(text = "$label:", color = colors.textTertiary, fontSize = GlassGeneratedTokens.Typography.fs11)
        Text(text = value, color = colors.textPrimary, fontSize = GlassGeneratedTokens.Typography.fs11, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun GlassStatusProgress(
    label: String,
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val colors = GlassTheme.colors
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
    ) {
        Text(text = label, color = colors.textSecondary, fontSize = GlassGeneratedTokens.Typography.fs11)
        Box(
            modifier = Modifier
                .width(56.dp)
                .height(4.dp)
                .clip(glassCapsuleShape())
                .background(colors.surfaceControlActive),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .height(4.dp)
                    .clip(glassCapsuleShape())
                    .background(colors.accent),
            )
        }
    }
}
