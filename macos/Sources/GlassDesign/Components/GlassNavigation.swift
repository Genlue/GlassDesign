import GlassCore
import SwiftUI

// MARK: - Breadcrumb

public struct GlassCrumb: Identifiable, Hashable, Sendable {
    public let id: String
    public let label: String
    public let iconKey: String?

    public init(id: String = UUID().uuidString, _ label: String, icon: String? = nil) {
        self.id = id
        self.label = label
        self.iconKey = icon
    }
}

public struct GlassBreadcrumb: View {
    @Environment(\.glassTheme) private var theme
    private let items: [GlassCrumb]
    private let onSelect: ((GlassCrumb) -> Void)?

    public init(items: [GlassCrumb], onSelect: ((GlassCrumb) -> Void)? = nil) {
        self.items = items
        self.onSelect = onSelect
    }

    public var body: some View {
        let colors = theme.colors

        HStack(spacing: GlassSpacing.s2) {
            ForEach(Array(items.enumerated()), id: \.element.id) { index, crumb in
                let isLast = (index == items.count - 1)
                Button {
                    onSelect?(crumb)
                } label: {
                    HStack(spacing: GlassSpacing.s2) {
                        if let iconKey = crumb.iconKey {
                            GlassIcon(
                                iconKey,
                                size: 13,
                                color: isLast ? colors.textPrimary : colors.textSecondary
                            )
                        }
                        Text(crumb.label)
                            .font(GlassTypography.callout)
                            .fontWeight(isLast ? .medium : .regular)
                            .foregroundStyle(isLast ? colors.textPrimary : colors.textSecondary)
                    }
                    .padding(.horizontal, GlassSpacing.s2)
                    .padding(.vertical, 2)
                    .contentShape(RoundedRectangle(cornerRadius: 5, style: .continuous))
                }
                .buttonStyle(.plain)
                .disabled(isLast && onSelect == nil)

                if !isLast {
                    GlassIcon(GlassGeneratedTokens.IconKey.chevronRight, size: 11, color: colors.textTertiary)
                }
            }
        }
    }
}

// MARK: - Tabs & Document Tabs (Rust Normalization & Close-Next Logic)

public struct GlassTabItem: Identifiable, Hashable, Sendable {
    public let id: String
    public let label: String
    public let iconKey: String?

    public init(id: String, label: String, icon: String? = nil) {
        self.id = id
        self.label = label
        self.iconKey = icon
    }
}

public struct GlassTabs: View {
    @Environment(\.glassTheme) private var theme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Namespace private var tabNamespace

    private let tabs: [GlassTabItem]
    @Binding private var selection: String
    private let closable: Bool
    private let onClose: ((String) -> Void)?

    public init(
        tabs: [GlassTabItem],
        selection: Binding<String>,
        closable: Bool = false,
        onClose: ((String) -> Void)? = nil
    ) {
        self.tabs = tabs
        self._selection = selection
        self.closable = closable
        self.onClose = onClose
    }

    public var body: some View {
        let colors = theme.colors

        GlassEffectGroup(spacing: 2) {
            HStack(spacing: GlassSpacing.s2) {
                ForEach(tabs) { tab in
                    let isSelected = (tab.id == selection)
                    HStack(spacing: GlassSpacing.s2) {
                        if let iconKey = tab.iconKey {
                            GlassIcon(iconKey, size: 13, color: isSelected ? colors.textPrimary : colors.textSecondary)
                        }
                        Text(tab.label)
                            .font(GlassTypography.callout)
                            .fontWeight(isSelected ? .medium : .regular)
                            .foregroundStyle(isSelected ? colors.textPrimary : colors.textSecondary)
                            .lineLimit(1)

                        if closable {
                            Button {
                                onClose?(tab.id)
                            } label: {
                                GlassIcon(GlassGeneratedTokens.IconKey.x, size: 11, color: colors.textTertiary)
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel(GlassLocalization.format(theme.strings.removeFmt, ["name": tab.label]))
                        }
                    }
                    .padding(.horizontal, GlassSpacing.s4)
                    .frame(height: 26)
                    .background {
                        if isSelected {
                            if #available(macOS 26.0, *) {
                                GlassLiquidCapsuleShape()
                                    .fill(colors.accentSoft.opacity(0.45))
                                    .glassEffect(.regular, in: GlassLiquidCapsuleShape())
                                    .glassEffectID(tab.id, in: tabNamespace)
                            } else {
                                GlassLiquidCapsuleShape()
                                    .fill(colors.surfaceControlSolid)
                                    .matchedGeometryEffect(id: tab.id, in: tabNamespace)
                                    .shadow(color: .black.opacity(colors.isDark ? 0.25 : 0.07), radius: 2, y: 1)
                            }
                        }
                    }
                    .contentShape(GlassLiquidCapsuleShape())
                    .onTapGesture {
                        withAnimation(GlassMotion.quick(reduceMotion: reduceMotion)) {
                            selection = tab.id
                        }
                    }
                    .accessibilityAddTraits(isSelected ? .isSelected : [])
                }
            }
            .padding(3)
            .background(colors.surfaceWell, in: GlassLiquidCapsuleShape())
        }
    }
}

public struct GlassDocumentTabs: View {
    @Environment(\.glassTheme) private var theme

    @Binding private var tabs: [FfiDocumentTab]
    @Binding private var activeId: String
    private let onNewTab: (() -> Void)?

    public init(
        tabs: Binding<[FfiDocumentTab]>,
        activeId: Binding<String>,
        onNewTab: (() -> Void)? = nil
    ) {
        self._tabs = tabs
        self._activeId = activeId
        self.onNewTab = onNewTab
    }

    public var body: some View {
        let colors = theme.colors
        let normalized = GlassNavigationEngine.normalizeTabs(tabs)

        HStack(spacing: GlassSpacing.s2) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: GlassSpacing.s2) {
                    ForEach(normalized) { tab in
                        let isActive = (tab.id == activeId)

                        HStack(spacing: GlassSpacing.s2) {
                            if tab.pinned {
                                GlassIcon(GlassGeneratedTokens.IconKey.pin, size: 11, color: colors.accent)
                            }
                            Text(tab.label)
                                .font(GlassTypography.callout)
                                .fontWeight(isActive ? .medium : .regular)
                                .foregroundStyle(isActive ? colors.textPrimary : colors.textSecondary)
                                .lineLimit(1)

                            if tab.dirty {
                                Circle()
                                    .fill(colors.accent)
                                    .frame(width: 6, height: 6)
                            }

                            if tab.closable && !tab.pinned {
                                Button {
                                    closeTab(tab.id)
                                } label: {
                                    GlassIcon(GlassGeneratedTokens.IconKey.x, size: 11, color: colors.textTertiary)
                                }
                                .buttonStyle(.plain)
                                .accessibilityLabel(GlassLocalization.format(theme.strings.removeFmt, ["name": tab.label]))
                            }
                        }
                        .padding(.horizontal, GlassSpacing.s4)
                        .frame(height: 28)
                        .background(
                            isActive ? colors.surfaceControlSolid : colors.surfaceWell,
                            in: RoundedRectangle(cornerRadius: 8, style: .continuous)
                        )
                        .overlay(
                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                .strokeBorder(isActive ? colors.line : Color.clear, lineWidth: 1)
                        )
                        .contentShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                        .onTapGesture {
                            activeId = tab.id
                        }
                        .contextMenu {
                            Button(tab.pinned ? theme.strings.unpin : theme.strings.pin) {
                                togglePin(tab.id)
                            }
                            if tab.closable && !tab.pinned {
                                Button(theme.strings.close) {
                                    closeTab(tab.id)
                                }
                            }
                        }
                    }
                }
            }

            if let onNewTab {
                GlassIconButton(icon: GlassGeneratedTokens.IconKey.plus, label: "New Tab", variant: .plain, size: .sm, action: onNewTab)
            }
        }
    }

    private func closeTab(_ id: String) {
        let nextActive = GlassNavigationEngine.nextTabAfterClosing(tabs: tabs, closingId: id)
        tabs.removeAll { $0.id == id }
        if activeId == id, let nextActive {
            activeId = nextActive
        }
    }

    private func togglePin(_ id: String) {
        if let idx = tabs.firstIndex(where: { $0.id == id }) {
            let old = tabs[idx]
            tabs[idx] = FfiDocumentTab(
                id: old.id,
                label: old.label,
                dirty: old.dirty,
                pinned: !old.pinned,
                closable: old.closable
            )
            tabs = GlassNavigationEngine.normalizeTabs(tabs)
        }
    }
}

// MARK: - Nav Dock (Compact Floating Liquid Glass Dock)

public enum GlassDockOrientation: Sendable {
    case left
    case right
    case bottom
}

public struct GlassDockItem: Identifiable, Hashable, Sendable {
    public let id: String
    public let label: String
    public let iconKey: String
    public let badge: String?

    public init(id: String, label: String, icon: String, badge: String? = nil) {
        self.id = id
        self.label = label
        self.iconKey = icon
        self.badge = badge
    }
}

public struct GlassNavDock: View {
    @Environment(\.glassTheme) private var theme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Namespace private var dockNamespace

    private let items: [GlassDockItem]
    @Binding private var selection: String
    private let orientation: GlassDockOrientation
    private let separatorAfterId: String?

    public init(
        items: [GlassDockItem],
        selection: Binding<String>,
        orientation: GlassDockOrientation = .left,
        separatorAfterId: String? = nil
    ) {
        self.items = items
        self._selection = selection
        self.orientation = orientation
        self.separatorAfterId = separatorAfterId
    }

    public var body: some View {
        GlassEffectGroup(spacing: 6) {
            if #available(macOS 26.0, *) {
                // Outer container carries no glass background on macOS 26+ so only the selected
                // circle renders glass (no glass-on-glass inside the dock).
                dockStack
                    .padding(6)
            } else {
                dockStack
                    .padding(6)
                    .glassSurface(.dock, in: Capsule(), interactive: true)
            }
        }
    }

    private var dockStack: some View {
        let colors = theme.colors
        let isVertical = (orientation != .bottom)
        let stackLayout = isVertical ? AnyLayout(VStackLayout(spacing: 4)) : AnyLayout(HStackLayout(spacing: 4))

        return stackLayout {
                ForEach(items) { item in
                    let isSelected = (item.id == selection)

                    Button {
                        withAnimation(GlassMotion.quick(reduceMotion: reduceMotion)) {
                            selection = item.id
                        }
                    } label: {
                        ZStack(alignment: .topTrailing) {
                            GlassIcon(
                                item.iconKey,
                                size: 17,
                                color: isSelected ? colors.accent : colors.textPrimary
                            )
                            .frame(width: GlassMetrics.dockButtonSize, height: GlassMetrics.dockButtonSize)
                            .background {
                                if isSelected {
                                    if #available(macOS 26.0, *) {
                                        Circle()
                                            .fill(colors.accentSoft.opacity(0.55))
                                            .glassEffect(.regular, in: Circle())
                                            .glassEffectID("dock-selection", in: dockNamespace)
                                    } else {
                                        Circle()
                                            .fill(colors.accentSoft)
                                            .matchedGeometryEffect(id: item.id, in: dockNamespace)
                                    }
                                }
                            }

                            if let badge = item.badge, !badge.isEmpty {
                                Text(badge)
                                    .font(.system(size: 9, weight: .bold))
                                    .foregroundStyle(colors.textOnAccent)
                                    .padding(.horizontal, 4)
                                    .frame(minWidth: 15, minHeight: 15)
                                    .background(colors.danger, in: Capsule())
                                    .offset(x: -2, y: 2)
                            }
                        }
                    }
                    .buttonStyle(.plain)
                    .help(item.label)
                    .accessibilityLabel(item.badge.map { "\(item.label), \($0)" } ?? item.label)
                    .accessibilityAddTraits(isSelected ? .isSelected : [])

                    if item.id == separatorAfterId {
                        Rectangle()
                            .fill(colors.line)
                            .frame(width: isVertical ? 20 : 1, height: isVertical ? 1 : 20)
                            .padding(2)
                    }
                }
            }
    }
}

// MARK: - Nav Info & Nav Card

public struct GlassNavInfo: View {
    @Environment(\.glassTheme) private var theme
    private let iconKey: String?
    private let title: String
    private let subtitle: String
    private let action: (() -> Void)?

    public init(icon: String? = nil, title: String, subtitle: String, action: (() -> Void)? = nil) {
        self.iconKey = icon
        self.title = title
        self.subtitle = subtitle
        self.action = action
    }

    public var body: some View {
        let colors = theme.colors
        let row = HStack(spacing: GlassSpacing.s4) {
            if let iconKey {
                GlassIcon(iconKey, size: 18, color: colors.accent)
                    .frame(width: 30, height: 30)
                    .background(colors.accentSoft, in: Circle())
            } else {
                GlassAvatar(name: title, size: .md)
            }

            VStack(alignment: .leading, spacing: 1) {
                Text(title).font(GlassTypography.bodyMedium).foregroundStyle(colors.textPrimary)
                Text(subtitle).font(GlassTypography.caption).foregroundStyle(colors.textSecondary)
            }
            Spacer()
            if action != nil {
                GlassIcon(GlassGeneratedTokens.IconKey.chevronRight, size: 13, color: colors.textTertiary)
            }
        }
        .padding(.vertical, GlassSpacing.s2)

        if let action {
            Button(action: action) { row }
                .buttonStyle(.plain)
        } else {
            row
        }
    }
}

public struct GlassNavCard: View {
    @Environment(\.glassTheme) private var theme
    private let iconKey: String
    private let title: String
    private let description: String

    public init(icon: String, title: String, description: String) {
        self.iconKey = icon
        self.title = title
        self.description = description
    }

    public var body: some View {
        let colors = theme.colors
        HStack(spacing: GlassSpacing.s4) {
            GlassIcon(iconKey, size: 18, color: colors.accent)
                .frame(width: 32, height: 32)
                .background(colors.accentSoft, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(GlassTypography.bodyMedium).foregroundStyle(colors.textPrimary)
                Text(description).font(GlassTypography.caption).foregroundStyle(colors.textSecondary)
            }
            Spacer()
        }
        .padding(GlassSpacing.s4)
        .background(colors.surfaceCard, in: RoundedRectangle(cornerRadius: theme.radii.sm, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: theme.radii.sm, style: .continuous)
                .strokeBorder(colors.lineSoft, lineWidth: 1)
        )
    }
}

// MARK: - Section Wave Indicator (Powered by Rust computeSectionWaveWeights)

public struct GlassSectionWave: View {
    @Environment(\.glassTheme) private var theme
    private let labels: [String]
    @Binding private var activeIndex: Int
    private let trackHeight: CGFloat

    public init(labels: [String], activeIndex: Binding<Int>, trackHeight: CGFloat = 140) {
        self.labels = labels
        self._activeIndex = activeIndex
        self.trackHeight = trackHeight
    }

    public var body: some View {
        let colors = theme.colors
        let metrics = GlassNavigationEngine.sectionWaveWeights(
            count: labels.count,
            activeIndex: activeIndex,
            trackHeight: trackHeight
        )

        VStack(alignment: .trailing, spacing: 4) {
            ForEach(Array(labels.enumerated()), id: \.offset) { idx, label in
                let bar = metrics.indices.contains(idx) ? metrics[idx] : FfiWaveBarMetrics(height: 3, width: 12)
                let isActive = (idx == activeIndex)

                Button {
                    activeIndex = idx
                } label: {
                    HStack(spacing: GlassSpacing.s3) {
                        if isActive {
                            Text(label)
                                .font(GlassTypography.caption)
                                .foregroundStyle(colors.accent)
                        }
                        Capsule()
                            .fill(isActive ? colors.accent : colors.textTertiary.opacity(0.5))
                            .frame(width: CGFloat(bar.width), height: max(3, CGFloat(bar.height)))
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .help(label)
                .accessibilityLabel(label)
                .accessibilityAddTraits(isActive ? .isSelected : [])
            }
        }
    }
}

// MARK: - Toolbar Overflow & Customization (Powered by Rust Navigation Engine)

public struct GlassToolbarAction: Identifiable, Hashable, Sendable {
    public let id: String
    public let label: String
    public let iconKey: String

    public init(id: String, label: String, icon: String) {
        self.id = id
        self.label = label
        self.iconKey = icon
    }
}

public struct GlassToolbarOverflow: View {
    @Environment(\.glassTheme) private var theme

    private let actions: [GlassToolbarAction]
    private let priorityOrder: [String]
    private let availableWidth: CGFloat
    private let onAction: (String) -> Void

    public init(
        actions: [GlassToolbarAction],
        priorityOrder: [String] = [],
        availableWidth: CGFloat = 420,
        onAction: @escaping (String) -> Void
    ) {
        self.actions = actions
        self.priorityOrder = priorityOrder
        self.availableWidth = availableWidth
        self.onAction = onAction
    }

    public var body: some View {
        let itemSlotWidth: CGFloat = 38
        let overflowButtonSlot: CGFloat = 40
        let maxTotal = max(1, Int(floor((availableWidth - 16) / itemSlotWidth)))
        let allIds = actions.map(\.id)
        let removalOrder = GlassNavigationEngine.overflowRemovalOrder(actionIds: allIds, priority: priorityOrder)

        let needOverflow = actions.count > maxTotal
        let visibleCapacity = needOverflow ? max(0, Int(floor((availableWidth - overflowButtonSlot - 16) / itemSlotWidth))) : actions.count
        let removeCount = max(0, actions.count - visibleCapacity)
        let hiddenIds = Set(removalOrder.prefix(removeCount))

        let visibleActions = actions.filter { !hiddenIds.contains($0.id) }
        let overflowActions = actions.filter { hiddenIds.contains($0.id) }

        HStack(spacing: GlassSpacing.s2) {
            ForEach(visibleActions) { action in
                GlassIconButton(icon: action.iconKey, label: action.label, variant: .plain, size: .sm) {
                    onAction(action.id)
                }
            }

            if !overflowActions.isEmpty {
                Menu {
                    ForEach(overflowActions) { action in
                        Button {
                            onAction(action.id)
                        } label: {
                            Label(action.label, systemImage: "ellipsis")
                        }
                    }
                } label: {
                    GlassIcon(GlassGeneratedTokens.IconKey.more, size: 14)
                        .frame(width: 28, height: 24)
                }
                .menuStyle(.borderlessButton)
                .fixedSize()
                .accessibilityLabel("More actions")
            }
        }
        .padding(.horizontal, GlassSpacing.s4)
        .frame(height: 36)
        .glassSurface(.chrome, in: Capsule(), interactive: false)
    }
}

public struct GlassToolbarCustomization: View {
    @Environment(\.glassTheme) private var theme
    @Binding private var fields: [FfiToolbarField]

    public init(fields: Binding<[FfiToolbarField]>) {
        self._fields = fields
    }

    public var body: some View {
        let colors = theme.colors

        VStack(spacing: 0) {
            ForEach(Array(fields.enumerated()), id: \.element.id) { index, field in
                HStack(spacing: GlassSpacing.s3) {
                    GlassIcon(GlassGeneratedTokens.IconKey.grip, size: 13, color: colors.textTertiary)
                    Text(field.label)
                        .font(GlassTypography.body)
                        .foregroundStyle(colors.textPrimary)

                    if field.locked {
                        GlassIcon(GlassGeneratedTokens.IconKey.lock, size: 12, color: colors.textTertiary)
                    }

                    Spacer()

                    GlassIconButton(icon: GlassGeneratedTokens.IconKey.chevronUp, label: "Move Up", variant: .plain, size: .sm) {
                        move(from: index, to: index - 1)
                    }
                    .disabled(index == 0)

                    GlassIconButton(icon: GlassGeneratedTokens.IconKey.chevronDown, label: "Move Down", variant: .plain, size: .sm) {
                        move(from: index, to: index + 1)
                    }
                    .disabled(index == fields.count - 1)

                    Toggle("", isOn: Binding(
                        get: { field.visible },
                        set: { next in
                            guard !field.locked else { return }
                            fields[index] = FfiToolbarField(
                                id: field.id,
                                label: field.label,
                                visible: next,
                                locked: field.locked
                            )
                        }
                    ))
                    .toggleStyle(.switch)
                    .controlSize(.small)
                    .labelsHidden()
                    .disabled(field.locked)
                }
                .padding(.vertical, GlassSpacing.s2)

                if index < fields.count - 1 {
                    GlassDivider()
                }
            }
        }
    }

    private func move(from: Int, to: Int) {
        guard to >= 0 && to < fields.count && from != to else { return }
        let item = fields.remove(at: from)
        fields.insert(item, at: to)
    }
}

// MARK: - Split View & Grip

public enum GlassSplitOrientation: Sendable {
    case horizontal
    case vertical
}

public struct GlassSplitView<First: View, Second: View>: View {
    @Environment(\.glassTheme) private var theme

    private let orientation: GlassSplitOrientation
    private let minRatio: CGFloat
    private let maxRatio: CGFloat
    private let defaultRatio: CGFloat
    @State private var ratio: CGFloat
    @State private var collapsed: Bool = false
    private let collapsible: Bool
    private let first: First
    private let second: Second

    public init(
        orientation: GlassSplitOrientation = .horizontal,
        initial: CGFloat = 0.35,
        min: CGFloat = 0.2,
        max: CGFloat = 0.75,
        collapsible: Bool = false,
        @ViewBuilder first: () -> First,
        @ViewBuilder second: () -> Second
    ) {
        self.orientation = orientation
        self.defaultRatio = initial
        self._ratio = State(initialValue: Swift.min(max, Swift.max(min, initial)))
        self.minRatio = min
        self.maxRatio = max
        self.collapsible = collapsible
        self.first = first()
        self.second = second()
    }

    public var body: some View {
        let colors = theme.colors

        GeometryReader { geo in
            let total = (orientation == .horizontal) ? geo.size.width : geo.size.height
            let firstSize = collapsed ? 0 : max(0, (total - 9) * ratio)

            if orientation == .horizontal {
                HStack(spacing: 0) {
                    if !collapsed {
                        first.frame(width: firstSize, height: geo.size.height)
                    }
                    GlassSplitGrip(orientation: .horizontal, colors: colors) { delta in
                        collapsed = false
                        let next = (firstSize + delta) / max(1, total - 9)
                        ratio = min(maxRatio, max(minRatio, next))
                    } onDoubleTap: {
                        if collapsible {
                            collapsed.toggle()
                        } else {
                            ratio = defaultRatio
                        }
                    }
                    second.frame(maxWidth: .infinity, maxHeight: geo.size.height)
                }
            } else {
                VStack(spacing: 0) {
                    if !collapsed {
                        first.frame(width: geo.size.width, height: firstSize)
                    }
                    GlassSplitGrip(orientation: .vertical, colors: colors) { delta in
                        collapsed = false
                        let next = (firstSize + delta) / max(1, total - 9)
                        ratio = min(maxRatio, max(minRatio, next))
                    } onDoubleTap: {
                        if collapsible {
                            collapsed.toggle()
                        } else {
                            ratio = defaultRatio
                        }
                    }
                    second.frame(maxWidth: .infinity, maxHeight: .infinity)
                }
            }
        }
        .overlay(
            RoundedRectangle(cornerRadius: theme.radii.sm, style: .continuous)
                .strokeBorder(colors.lineSoft, lineWidth: 1)
        )
        .clipShape(RoundedRectangle(cornerRadius: theme.radii.sm, style: .continuous))
    }
}

public struct GlassSplitGrip: View {
    let orientation: GlassSplitOrientation
    let colors: GlassResolvedColors
    let onDragDelta: (CGFloat) -> Void
    let onDoubleTap: () -> Void

    @State private var isHovering = false

    public var body: some View {
        ZStack {
            Rectangle()
                .fill(isHovering ? colors.line : colors.lineSoft)
                .frame(
                    width: orientation == .horizontal ? 1 : nil,
                    height: orientation == .vertical ? 1 : nil
                )
            Capsule()
                .fill(isHovering ? colors.accent : colors.textTertiary.opacity(0.45))
                .frame(
                    width: orientation == .horizontal ? 3 : 28,
                    height: orientation == .horizontal ? 28 : 3
                )
        }
        .frame(
            width: orientation == .horizontal ? 9 : nil,
            height: orientation == .vertical ? 9 : nil
        )
        .contentShape(Rectangle())
        .onHover { isHovering = $0 }
        .gesture(
            DragGesture(minimumDistance: 1)
                .onChanged { value in
                    onDragDelta(orientation == .horizontal ? value.translation.width : value.translation.height)
                }
        )
        .onTapGesture(count: 2, perform: onDoubleTap)
    }
}
