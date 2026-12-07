import AppKit
import GlassCore
import SwiftUI

// MARK: - Tile (Discrete Grid Item)

public struct GlassTile: View {
    @Environment(\.glassTheme) private var theme

    private let iconKey: String
    private let title: String
    private let subtitle: String?
    private let badge: String?
    private let selected: Bool
    private let onTap: (() -> Void)?

    public init(
        icon: String,
        title: String,
        subtitle: String? = nil,
        badge: String? = nil,
        selected: Bool = false,
        onTap: (() -> Void)? = nil
    ) {
        self.iconKey = icon
        self.title = title
        self.subtitle = subtitle
        self.badge = badge
        self.selected = selected
        self.onTap = onTap
    }

    public var body: some View {
        let colors = theme.colors
        let radius = theme.radii.sm

        VStack(alignment: .leading, spacing: GlassSpacing.s3) {
            HStack {
                GlassIcon(iconKey, size: 22, color: selected ? colors.accent : colors.textPrimary)
                Spacer(minLength: 0)
                if let badge, !badge.isEmpty {
                    GlassBadge(badge, variant: selected ? .accent : .default)
                }
            }

            VStack(alignment: .leading, spacing: 2) {
                Text(title)
                    .font(GlassTypography.bodyMedium)
                    .foregroundStyle(colors.textPrimary)
                    .lineLimit(1)
                if let subtitle, !subtitle.isEmpty {
                    Text(subtitle)
                        .font(GlassTypography.caption)
                        .foregroundStyle(colors.textSecondary)
                        .lineLimit(2)
                }
            }
        }
        .padding(GlassSpacing.s5)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            selected ? colors.accentSoft : colors.surfaceCard,
            in: RoundedRectangle(cornerRadius: radius, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: radius, style: .continuous)
                .strokeBorder(selected ? colors.accent.opacity(0.65) : colors.lineSoft, lineWidth: selected ? 1.5 : 1)
        )
        .contentShape(RoundedRectangle(cornerRadius: radius, style: .continuous))
        .onTapGesture { onTap?() }
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

// MARK: - List (Flat Pane List with Rust Multi-Selection)

public struct GlassListItem: Identifiable, Hashable, Sendable {
    public let id: String
    public let title: String
    public let subtitle: String?
    public let meta: String?
    public let iconKey: String?
    public let showsChevron: Bool

    public init(
        id: String,
        title: String,
        subtitle: String? = nil,
        meta: String? = nil,
        icon: String? = nil,
        showsChevron: Bool = false
    ) {
        self.id = id
        self.title = title
        self.subtitle = subtitle
        self.meta = meta
        self.iconKey = icon
        self.showsChevron = showsChevron
    }
}

public struct GlassList: View {
    @Environment(\.glassTheme) private var theme

    private let items: [GlassListItem]
    private let selectionMode: FfiSelectionMode
    @Binding private var selectedIds: [String]
    private let onActivate: ((String) -> Void)?

    @State private var anchorId: String?

    public init(
        items: [GlassListItem],
        selectionMode: FfiSelectionMode = .single,
        selectedIds: Binding<[String]>,
        onActivate: ((String) -> Void)? = nil
    ) {
        self.items = items
        self.selectionMode = selectionMode
        self._selectedIds = selectedIds
        self.onActivate = onActivate
    }

    public var body: some View {
        let colors = theme.colors
        let order = items.map(\.id)

        VStack(spacing: 0) {
            ForEach(Array(items.enumerated()), id: \.element.id) { index, item in
                let isSelected = selectedIds.contains(item.id)

                HStack(spacing: GlassSpacing.s4) {
                    if let iconKey = item.iconKey {
                        GlassIcon(
                            iconKey,
                            size: 16,
                            color: isSelected ? colors.accent : colors.textSecondary
                        )
                    }

                    VStack(alignment: .leading, spacing: 2) {
                        Text(item.title)
                            .font(GlassTypography.bodyMedium)
                            .foregroundStyle(colors.textPrimary)
                            .lineLimit(1)
                        if let subtitle = item.subtitle, !subtitle.isEmpty {
                            Text(subtitle)
                                .font(GlassTypography.caption)
                                .foregroundStyle(colors.textSecondary)
                                .lineLimit(1)
                        }
                    }

                    Spacer(minLength: GlassSpacing.s4)

                    if let meta = item.meta, !meta.isEmpty {
                        Text(meta)
                            .font(GlassTypography.callout)
                            .foregroundStyle(colors.textTertiary)
                    }

                    if item.showsChevron {
                        GlassIcon(GlassGeneratedTokens.IconKey.chevronRight, size: 13, color: colors.textTertiary)
                    }
                }
                .padding(.horizontal, GlassSpacing.s4)
                .padding(.vertical, GlassSpacing.s3)
                .background(
                    isSelected ? colors.surfaceNavSelected : Color.clear,
                    in: RoundedRectangle(cornerRadius: 7, style: .continuous)
                )
                .contentShape(Rectangle())
                .onTapGesture(count: 2) {
                    handleClick(id: item.id, order: order)
                    onActivate?(item.id)
                }
                .onTapGesture {
                    handleClick(id: item.id, order: order)
                }
                .accessibilityAddTraits(isSelected ? .isSelected : [])

                if index < items.count - 1 {
                    GlassDivider()
                        .padding(.leading, item.iconKey != nil ? 36 : GlassSpacing.s4)
                }
            }
        }
        .background {
            if selectionMode == .multiple {
                Button("") {
                    let result = GlassSelectionEngine.selectAll(order: order, anchor: anchorId)
                    selectedIds = result.selected
                    anchorId = result.anchor
                }
                .keyboardShortcut("a", modifiers: .command)
                .opacity(0)
                .frame(width: 0, height: 0)
                .accessibilityHidden(true)
            }
        }
    }

    private func handleClick(id: String, order: [String]) {
        let mods = NSEvent.modifierFlags
        let result = GlassSelectionEngine.click(
            mode: selectionMode,
            selected: selectedIds,
            anchor: anchorId,
            id: id,
            order: order,
            toggle: mods.contains(.command),
            range: mods.contains(.shift)
        )
        selectedIds = result.selected
        anchorId = result.anchor
    }
}

// MARK: - Data Table (Flat Pane Table with Rust Sort, Selection, Resize & Inline Edit)

public struct GlassDataColumn: Identifiable, Hashable, Sendable {
    public let id: String
    public var key: String { id }
    public let title: String
    public var width: CGFloat
    public let minWidth: CGFloat
    public let alignment: HorizontalAlignment
    public let sortable: Bool
    public let editable: Bool

    public init(
        key: String,
        title: String,
        width: CGFloat = 140,
        minWidth: CGFloat = 72,
        alignment: HorizontalAlignment = .leading,
        sortable: Bool = false,
        editable: Bool = false
    ) {
        self.id = key
        self.title = title
        self.width = max(width, minWidth)
        self.minWidth = minWidth
        self.alignment = alignment
        self.sortable = sortable
        self.editable = editable
    }

    public static func == (lhs: GlassDataColumn, rhs: GlassDataColumn) -> Bool {
        lhs.id == rhs.id &&
        lhs.title == rhs.title &&
        lhs.width == rhs.width &&
        lhs.minWidth == rhs.minWidth &&
        lhs.alignment == rhs.alignment &&
        lhs.sortable == rhs.sortable &&
        lhs.editable == rhs.editable
    }

    public func hash(into hasher: inout Hasher) {
        hasher.combine(id)
        hasher.combine(title)
        hasher.combine(width)
        hasher.combine(minWidth)
        hasher.combine(alignmentHashKey)
        hasher.combine(sortable)
        hasher.combine(editable)
    }

    private var alignmentHashKey: Int {
        switch alignment {
        case .leading: 0
        case .center: 1
        case .trailing: 2
        default: 3
        }
    }
}

public struct GlassCellEdit: Equatable, Sendable {
    public let rowId: String
    public let columnKey: String
    public let value: String

    public init(rowId: String, columnKey: String, value: String) {
        self.rowId = rowId
        self.columnKey = columnKey
        self.value = value
    }
}

public struct GlassDataTable: View {
    @Environment(\.glassTheme) private var theme

    private let initialColumns: [GlassDataColumn]
    private let rows: [FfiDataRow]
    private let selectionMode: FfiSelectionMode
    @Binding private var selectedIds: [String]
    @Binding private var sort: FfiSortSpec?
    private let serverSorted: Bool
    private let rowHeight: CGFloat
    private let maxHeight: CGFloat?
    private let onCellCommit: ((GlassCellEdit) -> Void)?
    private let validateCell: ((GlassCellEdit) -> String?)?

    @State private var columnWidths: [String: CGFloat] = [:]
    @State private var anchorId: String?
    @State private var editingCell: (rowId: String, colKey: String)?
    @State private var editDraft: String = ""
    @State private var editError: String?

    public init(
        columns: [GlassDataColumn],
        rows: [FfiDataRow],
        selectionMode: FfiSelectionMode = .single,
        selectedIds: Binding<[String]> = .constant([]),
        sort: Binding<FfiSortSpec?> = .constant(nil),
        serverSorted: Bool = false,
        rowHeight: CGFloat = 30,
        maxHeight: CGFloat? = nil,
        onCellCommit: ((GlassCellEdit) -> Void)? = nil,
        validateCell: ((GlassCellEdit) -> String?)? = nil
    ) {
        self.initialColumns = columns
        self.rows = rows
        self.selectionMode = selectionMode
        self._selectedIds = selectedIds
        self._sort = sort
        self.serverSorted = serverSorted
        self.rowHeight = rowHeight
        self.maxHeight = maxHeight
        self.onCellCommit = onCellCommit
        self.validateCell = validateCell
    }

    public var body: some View {
        let colors = theme.colors
        let orderedRows = resolvedRows
        let orderIds = orderedRows.map(\.id)

        VStack(spacing: 0) {
            headerRow(colors: colors)
            GlassDivider(strong: true)

            if orderedRows.isEmpty {
                GlassEmptyState(title: theme.strings.tableLabel, description: theme.strings.emptyDefault)
            } else {
                ScrollView {
                    LazyVStack(spacing: 0) {
                        ForEach(Array(orderedRows.enumerated()), id: \.element.id) { idx, row in
                            dataRowView(row: row, index: idx, orderIds: orderIds, colors: colors)
                        }
                    }
                }
                .frame(maxHeight: maxHeight)
            }
        }
        .overlay(alignment: .bottomLeading) {
            if let editError, !editError.isEmpty {
                Text(editError)
                    .font(GlassTypography.caption)
                    .foregroundStyle(colors.danger)
                    .padding(.horizontal, GlassSpacing.s4)
                    .padding(.vertical, 3)
                    .background(colors.dangerSoft, in: Capsule())
                    .padding(GlassSpacing.s2)
            }
        }
        .onAppear {
            for col in initialColumns where columnWidths[col.id] == nil {
                columnWidths[col.id] = col.width
            }
        }
    }

    private var resolvedRows: [FfiDataRow] {
        if serverSorted || sort == nil {
            return rows
        }
        let indices = GlassTableEngine.sortedIndices(
            rows: rows,
            columnKeys: initialColumns.map(\.id),
            spec: sort
        )
        return indices.compactMap { idx in
            rows.indices.contains(idx) ? rows[idx] : nil
        }
    }

    private func effectiveWidth(for col: GlassDataColumn) -> CGFloat {
        max(col.minWidth, columnWidths[col.id] ?? col.width)
    }

    private func headerRow(colors: GlassResolvedColors) -> some View {
        HStack(spacing: 0) {
            ForEach(initialColumns) { col in
                let w = effectiveWidth(for: col)
                let activeDir = sort?.key == col.id ? sort?.dir : nil

                HStack(spacing: GlassSpacing.s2) {
                    if col.alignment == .trailing { Spacer(minLength: 0) }

                    Text(col.title)
                        .font(GlassTypography.caption)
                        .fontWeight(.semibold)
                        .foregroundStyle(colors.textSecondary)
                        .lineLimit(1)

                    if col.sortable {
                        let iconKey = switch activeDir {
                        case .asc: GlassGeneratedTokens.IconKey.chevronUp
                        case .desc: GlassGeneratedTokens.IconKey.chevronDown
                        case .none: GlassGeneratedTokens.IconKey.sort
                        }
                        GlassIcon(
                            iconKey,
                            size: 11,
                            color: activeDir != nil ? colors.accent : colors.textTertiary
                        )
                    }

                    if col.alignment != .trailing { Spacer(minLength: 0) }
                }
                .padding(.horizontal, GlassSpacing.s4)
                .frame(width: w, height: 28)
                .contentShape(Rectangle())
                .onTapGesture {
                    guard col.sortable else { return }
                    sort = GlassTableEngine.cycleSort(current: sort, key: col.id, server: serverSorted)
                }
                .overlay(alignment: .trailing) {
                    Rectangle()
                        .fill(colors.lineSoft)
                        .frame(width: 1, height: 14)
                        .padding(.horizontal, 3)
                        .contentShape(Rectangle())
                        .gesture(
                            DragGesture(minimumDistance: 1)
                                .onChanged { value in
                                    let next = max(col.minWidth, w + value.translation.width)
                                    columnWidths[col.id] = next
                                }
                        )
                }
            }
            Spacer(minLength: 0)
        }
        .background(colors.surfaceSunken.opacity(0.45))
    }

    private func dataRowView(
        row: FfiDataRow,
        index: Int,
        orderIds: [String],
        colors: GlassResolvedColors
    ) -> some View {
        let isSelected = selectedIds.contains(row.id)
        let rowBg: Color = if isSelected {
            colors.accentSoft
        } else if index.isMultiple(of: 2) {
            .clear
        } else {
            colors.surfaceHover.opacity(0.55)
        }

        return HStack(spacing: 0) {
            ForEach(Array(initialColumns.enumerated()), id: \.element.id) { colIdx, col in
                let w = effectiveWidth(for: col)
                let cellText = row.cells.indices.contains(colIdx) ? row.cells[colIdx] : ""
                let isEditing = editingCell?.rowId == row.id && editingCell?.colKey == col.id

                Group {
                    if isEditing {
                        TextField("", text: $editDraft)
                            .textFieldStyle(.plain)
                            .font(GlassTypography.body)
                            .padding(.horizontal, 4)
                            .frame(height: rowHeight - 6)
                            .background(colors.surfaceControlSolid, in: RoundedRectangle(cornerRadius: 4, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 4, style: .continuous).strokeBorder(colors.accent, lineWidth: 1))
                            .onSubmit {
                                commitEdit(rowId: row.id, colKey: col.id)
                            }
                            .onExitCommand {
                                editingCell = nil
                                editError = nil
                            }
                    } else {
                        Text(cellText)
                            .font(GlassTypography.body)
                            .foregroundStyle(colors.textPrimary)
                            .lineLimit(1)
                            .frame(
                                maxWidth: .infinity,
                                alignment: col.alignment == .trailing ? .trailing : .leading
                            )
                    }
                }
                .padding(.horizontal, GlassSpacing.s4)
                .frame(width: w, height: rowHeight)
                .contentShape(Rectangle())
                .onTapGesture(count: 2) {
                    if col.editable {
                        editingCell = (row.id, col.id)
                        editDraft = cellText
                        editError = nil
                    }
                }
                .onTapGesture {
                    handleRowClick(id: row.id, order: orderIds)
                }
            }
            Spacer(minLength: 0)
        }
        .background(rowBg)
        .accessibilityAddTraits(isSelected ? .isSelected : [])
    }

    private func handleRowClick(id: String, order: [String]) {
        guard selectionMode != .none else { return }
        let mods = NSEvent.modifierFlags
        let result = GlassSelectionEngine.click(
            mode: selectionMode,
            selected: selectedIds,
            anchor: anchorId,
            id: id,
            order: order,
            toggle: mods.contains(.command),
            range: mods.contains(.shift)
        )
        selectedIds = result.selected
        anchorId = result.anchor
    }

    private func commitEdit(rowId: String, colKey: String) {
        let edit = GlassCellEdit(rowId: rowId, columnKey: colKey, value: editDraft)
        if let err = validateCell?(edit), !err.isEmpty {
            editError = err
            return
        }
        editError = nil
        editingCell = nil
        onCellCommit?(edit)
    }
}

// MARK: - Tree View & Outline (Powered by Rust flattenTreeNodes)

public struct GlassTreeView: View {
    @Environment(\.glassTheme) private var theme

    private let nodes: [FfiTreeInputNode]
    @Binding private var expandedIds: Set<String>
    @Binding private var selectedId: String?
    private let maxHeight: CGFloat?
    private let onRetry: ((String) -> Void)?

    public init(
        nodes: [FfiTreeInputNode],
        expandedIds: Binding<Set<String>>,
        selectedId: Binding<String?>,
        maxHeight: CGFloat? = nil,
        onRetry: ((String) -> Void)? = nil
    ) {
        self.nodes = nodes
        self._expandedIds = expandedIds
        self._selectedId = selectedId
        self.maxHeight = maxHeight
        self.onRetry = onRetry
    }

    public var body: some View {
        let colors = theme.colors
        let flatRows = GlassTreeEngine.flatten(
            nodes: nodes,
            expandedIds: expandedIds,
            loadingLabel: theme.strings.loading
        )

        if flatRows.isEmpty {
            GlassEmptyState(title: theme.strings.treeLabel, description: theme.strings.emptyTree)
        } else {
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 1) {
                    ForEach(flatRows) { row in
                        treeRowView(row: row, colors: colors)
                    }
                }
                .padding(.vertical, GlassSpacing.s2)
            }
            .frame(maxHeight: maxHeight)
        }
    }

    @ViewBuilder
    private func treeRowView(row: FfiFlatTreeRow, colors: GlassResolvedColors) -> some View {
        let isSelected = selectedId == row.key

        HStack(spacing: GlassSpacing.s2) {
            Color.clear.frame(width: CGFloat(row.depth) * 16, height: 1)

            if row.branch {
                Button {
                    if expandedIds.contains(row.key) {
                        expandedIds.remove(row.key)
                    } else {
                        expandedIds.insert(row.key)
                    }
                } label: {
                    GlassIcon(
                        row.expanded ? GlassGeneratedTokens.IconKey.chevronDown : GlassGeneratedTokens.IconKey.chevronRight,
                        size: 12,
                        color: colors.textSecondary
                    )
                    .frame(width: 18, height: 18)
                }
                .buttonStyle(.plain)
            } else {
                Color.clear.frame(width: 18, height: 18)
            }

            switch row.kind {
            case .node:
                if let icon = row.icon {
                    GlassIcon(icon, size: 14, color: isSelected ? colors.accent : colors.textSecondary)
                }
                Text(row.label)
                    .font(GlassTypography.body)
                    .fontWeight(isSelected ? .medium : .regular)
                    .foregroundStyle(row.disabled ? colors.textTertiary : colors.textPrimary)
                    .lineLimit(1)
                Spacer(minLength: GlassSpacing.s3)
                if let badge = row.badge, !badge.isEmpty {
                    GlassBadge(badge)
                }

            case .loading:
                GlassSpinner(size: 12)
                Text(row.label)
                    .font(GlassTypography.callout)
                    .foregroundStyle(colors.textSecondary)
                Spacer()

            case let .error(message):
                GlassIcon(GlassGeneratedTokens.IconKey.triangleAlert, size: 13, color: colors.danger)
                Text(message)
                    .font(GlassTypography.callout)
                    .foregroundStyle(colors.danger)
                Spacer()
                if let onRetry {
                    GlassButton(theme.strings.retry, variant: .plain, size: .sm) {
                        onRetry(row.key)
                    }
                }
            }
        }
        .padding(.horizontal, GlassSpacing.s3)
        .frame(height: 26)
        .background(
            isSelected ? colors.surfaceNavSelected : Color.clear,
            in: RoundedRectangle(cornerRadius: 6, style: .continuous)
        )
        .contentShape(Rectangle())
        .onTapGesture {
            guard !row.disabled, case .node = row.kind else { return }
            selectedId = row.key
        }
        .accessibilityAddTraits(isSelected ? .isSelected : [])
    }
}

public struct GlassOutlineItem: Identifiable, Hashable, Sendable {
    public let id: String
    public let title: String
    public let depth: Int
    public let iconKey: String?

    public init(id: String, title: String, depth: Int = 0, icon: String? = nil) {
        self.id = id
        self.title = title
        self.depth = max(0, depth)
        self.iconKey = icon
    }
}

public struct GlassOutline: View {
    @Environment(\.glassTheme) private var theme
    private let items: [GlassOutlineItem]
    @Binding private var selectedId: String

    public init(items: [GlassOutlineItem], selectedId: Binding<String>) {
        self.items = items
        self._selectedId = selectedId
    }

    public var body: some View {
        let colors = theme.colors

        VStack(alignment: .leading, spacing: 2) {
            ForEach(items) { item in
                let isSelected = (item.id == selectedId)
                HStack(spacing: GlassSpacing.s3) {
                    Color.clear.frame(width: CGFloat(item.depth) * 14, height: 1)
                    if let icon = item.iconKey {
                        GlassIcon(icon, size: 14, color: isSelected ? colors.accent : colors.textSecondary)
                    }
                    Text(item.title)
                        .font(GlassTypography.body)
                        .fontWeight(isSelected ? .medium : .regular)
                        .foregroundStyle(colors.textPrimary)
                    Spacer()
                }
                .padding(.horizontal, GlassSpacing.s3)
                .frame(height: 26)
                .background(
                    isSelected ? colors.surfaceNavSelected : Color.clear,
                    in: RoundedRectangle(cornerRadius: 6, style: .continuous)
                )
                .contentShape(Rectangle())
                .onTapGesture {
                    selectedId = item.id
                }
                .accessibilityAddTraits(isSelected ? .isSelected : [])
            }
        }
    }
}

// MARK: - Collection View (Grid & List + Rust Multi-Selection)

public enum GlassCollectionLayoutMode: Sendable {
    case grid(columns: Int)
    case list
}

public struct GlassCollectionItem: Identifiable, Hashable, Sendable {
    public let id: String
    public let title: String
    public let subtitle: String?
    public let iconKey: String

    public init(id: String, title: String, subtitle: String? = nil, icon: String = GlassGeneratedTokens.IconKey.layers) {
        self.id = id
        self.title = title
        self.subtitle = subtitle
        self.iconKey = icon
    }
}

public struct GlassCollectionView: View {
    @Environment(\.glassTheme) private var theme

    private let items: [GlassCollectionItem]
    private let layoutMode: GlassCollectionLayoutMode
    private let selectionMode: FfiSelectionMode
    @Binding private var selectedIds: [String]
    private let maxHeight: CGFloat?

    @State private var anchorId: String?

    public init(
        items: [GlassCollectionItem],
        layout: GlassCollectionLayoutMode = .grid(columns: 3),
        selectionMode: FfiSelectionMode = .single,
        selectedIds: Binding<[String]>,
        maxHeight: CGFloat? = nil
    ) {
        self.items = items
        self.layoutMode = layout
        self.selectionMode = selectionMode
        self._selectedIds = selectedIds
        self.maxHeight = maxHeight
    }

    public var body: some View {
        let colors = theme.colors
        let order = items.map(\.id)

        if items.isEmpty {
            GlassEmptyState(title: theme.strings.collectionLabel, description: theme.strings.emptyCollection)
        } else {
            ScrollView {
                switch layoutMode {
                case let .grid(columns):
                    let gridColumns = Array(repeating: GridItem(.flexible(), spacing: GlassSpacing.s4), count: max(1, columns))
                    LazyVGrid(columns: gridColumns, spacing: GlassSpacing.s4) {
                        ForEach(items) { item in
                            GlassTile(
                                icon: item.iconKey,
                                title: item.title,
                                subtitle: item.subtitle,
                                selected: selectedIds.contains(item.id)
                            ) {
                                handleClick(id: item.id, order: order)
                            }
                        }
                    }
                    .padding(GlassSpacing.s2)

                case .list:
                    LazyVStack(spacing: 2) {
                        ForEach(items) { item in
                            let isSelected = selectedIds.contains(item.id)
                            HStack(spacing: GlassSpacing.s4) {
                                GlassIcon(item.iconKey, size: 16, color: isSelected ? colors.accent : colors.textSecondary)
                                Text(item.title).font(GlassTypography.bodyMedium)
                                Spacer()
                                if let sub = item.subtitle {
                                    Text(sub).font(GlassTypography.callout).foregroundStyle(colors.textSecondary)
                                }
                            }
                            .padding(.horizontal, GlassSpacing.s4)
                            .padding(.vertical, GlassSpacing.s3)
                            .background(
                                isSelected ? colors.surfaceNavSelected : Color.clear,
                                in: RoundedRectangle(cornerRadius: 7, style: .continuous)
                            )
                            .contentShape(Rectangle())
                            .onTapGesture {
                                handleClick(id: item.id, order: order)
                            }
                        }
                    }
                }
            }
            .frame(maxHeight: maxHeight)
        }
    }

    private func handleClick(id: String, order: [String]) {
        let mods = NSEvent.modifierFlags
        let res = GlassSelectionEngine.click(
            mode: selectionMode,
            selected: selectedIds,
            anchor: anchorId,
            id: id,
            order: order,
            toggle: mods.contains(.command),
            range: mods.contains(.shift)
        )
        selectedIds = res.selected
        anchorId = res.anchor
    }
}

// MARK: - Pagination (Powered by Rust paginationWindowPages)

public struct GlassPagination: View {
    @Environment(\.glassTheme) private var theme

    @Binding private var currentPage: Int
    private let totalPages: Int

    public init(currentPage: Binding<Int>, totalPages: Int) {
        self._currentPage = currentPage
        self.totalPages = max(1, totalPages)
    }

    public var body: some View {
        let colors = theme.colors
        let strings = theme.strings
        let window = GlassPaginationEngine.pageWindow(current: currentPage, total: totalPages)

        HStack(spacing: GlassSpacing.s3) {
            GlassIconButton(
                icon: GlassGeneratedTokens.IconKey.chevronLeft,
                label: strings.prevPage,
                variant: .default,
                size: .sm
            ) {
                currentPage = max(1, currentPage - 1)
            }
            .disabled(currentPage <= 1)

            ForEach(Array(window.enumerated()), id: \.offset) { _, entry in
                if let pageNum = entry {
                    let isActive = (pageNum == currentPage)
                    Button {
                        currentPage = pageNum
                    } label: {
                        Text("\(pageNum)")
                            .font(GlassTypography.callout)
                            .fontWeight(isActive ? .semibold : .regular)
                            .monospacedDigit()
                            .foregroundStyle(isActive ? colors.textOnAccent : colors.textPrimary)
                            .frame(minWidth: 26)
                            .frame(height: 24)
                            .padding(.horizontal, 4)
                            .background(
                                isActive ? colors.accent : colors.surfaceControl,
                                in: RoundedRectangle(cornerRadius: 6, style: .continuous)
                            )
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(
                        GlassLocalization.format(strings.pageLabelFmt, ["n": String(pageNum)])
                    )
                    .accessibilityAddTraits(isActive ? .isSelected : [])
                } else {
                    Text("…")
                        .font(GlassTypography.callout)
                        .foregroundStyle(colors.textTertiary)
                        .padding(.horizontal, 4)
                }
            }

            GlassIconButton(
                icon: GlassGeneratedTokens.IconKey.chevronRight,
                label: strings.nextPage,
                variant: .default,
                size: .sm
            ) {
                currentPage = min(totalPages, currentPage + 1)
            }
            .disabled(currentPage >= totalPages)

            Spacer(minLength: GlassSpacing.s4)

            Text(
                GlassLocalization.format(
                    strings.pageStatusFmt,
                    ["page": String(currentPage), "total": String(totalPages)]
                )
            )
            .font(GlassTypography.caption)
            .foregroundStyle(colors.textSecondary)
        }
    }
}
