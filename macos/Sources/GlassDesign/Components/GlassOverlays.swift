import GlassCore
import SwiftUI

private struct GlassOverlayStackKey: EnvironmentKey {
    static let defaultValue = GlassOverlayStack()
}

public extension EnvironmentValues {
    var glassOverlayStack: GlassOverlayStack {
        get { self[GlassOverlayStackKey.self] }
        set { self[GlassOverlayStackKey.self] = newValue }
    }
}

// MARK: - Menu & MenuButton (Native macOS Menu + Structured Items)

public struct GlassMenuItem: Identifiable, Sendable {
    public let id: String
    public let label: String
    public let iconKey: String?
    public let shortcut: String?
    public let checked: Bool
    public let disabled: Bool
    public let isDanger: Bool
    public let separatorBefore: Bool
    public let children: [GlassMenuItem]

    public init(
        id: String,
        label: String,
        icon: String? = nil,
        shortcut: String? = nil,
        checked: Bool = false,
        disabled: Bool = false,
        danger: Bool = false,
        separatorBefore: Bool = false,
        children: [GlassMenuItem] = []
    ) {
        self.id = id
        self.label = label
        self.iconKey = icon
        self.shortcut = shortcut
        self.checked = checked
        self.disabled = disabled
        self.isDanger = danger
        self.separatorBefore = separatorBefore
        self.children = children
    }
}

public struct GlassMenuButton: View {
    @Environment(\.glassTheme) private var theme
    private let label: String
    private let iconKey: String?
    private let items: [GlassMenuItem]
    private let onSelect: (String) -> Void

    public init(
        _ label: String,
        icon: String? = nil,
        items: [GlassMenuItem],
        onSelect: @escaping (String) -> Void
    ) {
        self.label = label
        self.iconKey = icon
        self.items = items
        self.onSelect = onSelect
    }

    public var body: some View {
        let colors = theme.colors

        Menu {
            GlassMenuItemsBuilder(items: items, onSelect: onSelect)
        } label: {
            HStack(spacing: GlassSpacing.s3) {
                if let iconKey {
                    GlassIcon(iconKey, size: 14, color: colors.textPrimary)
                }
                Text(label)
                    .font(GlassTypography.bodyMedium)
                    .foregroundStyle(colors.textPrimary)
                GlassIcon(GlassGeneratedTokens.IconKey.chevronDown, size: 11, color: colors.textSecondary)
            }
            .padding(.horizontal, GlassSpacing.s5)
            .frame(height: GlassMetrics.controlHeightMd)
            .background(colors.surfaceControl, in: Capsule())
            .overlay(Capsule().strokeBorder(colors.line, lineWidth: 1))
        }
        .menuStyle(.borderlessButton)
        .fixedSize()
    }
}

private struct GlassMenuItemsBuilder: View {
    let items: [GlassMenuItem]
    let onSelect: (String) -> Void

    var body: some View {
        ForEach(items) { item in
            if item.separatorBefore {
                Divider()
            }
            if !item.children.isEmpty {
                Menu(item.label) {
                    GlassMenuItemsBuilder(items: item.children, onSelect: onSelect)
                }
            } else {
                Button(role: item.isDanger ? .destructive : nil) {
                    onSelect(item.id)
                } label: {
                    HStack {
                        if item.checked {
                            Image(systemName: "checkmark")
                        }
                        Text(item.label)
                        if let shortcut = item.shortcut {
                            Spacer()
                            Text(shortcut).foregroundStyle(.secondary)
                        }
                    }
                }
                .disabled(item.disabled)
            }
        }
    }
}

// MARK: - Popover & Tooltip

public struct GlassPopover<Trigger: View, Content: View>: View {
    @Environment(\.glassOverlayStack) private var overlayStack
    @Binding private var isPresented: Bool
    private let arrowEdge: Edge
    private let width: CGFloat?
    private let trigger: Trigger
    private let content: Content

    @State private var overlayId: UInt32?

    public init(
        isPresented: Binding<Bool>,
        arrowEdge: Edge = .bottom,
        width: CGFloat? = nil,
        @ViewBuilder trigger: () -> Trigger,
        @ViewBuilder content: () -> Content
    ) {
        self._isPresented = isPresented
        self.arrowEdge = arrowEdge
        self.width = width
        self.trigger = trigger()
        self.content = content()
    }

    public var body: some View {
        trigger
            .popover(isPresented: $isPresented, arrowEdge: arrowEdge) {
                content
                    .padding(GlassSpacing.s6)
                    .frame(width: width)
                    .onAppear {
                        let pushed = overlayStack.push(kind: .popover)
                        overlayId = pushed.id
                    }
                    .onDisappear {
                        if let overlayId {
                            overlayStack.remove(id: overlayId)
                            self.overlayId = nil
                        }
                    }
            }
    }
}

public struct GlassTooltip<Content: View>: View {
    @Environment(\.glassTheme) private var theme
    private let text: String
    private let edge: Edge
    private let content: Content

    @State private var isHovering = false

    public init(_ text: String, edge: Edge = .top, @ViewBuilder content: () -> Content) {
        self.text = text
        self.edge = edge
        self.content = content()
    }

    public var body: some View {
        content
            .help(text)
            .onHover { hovering in
                isHovering = hovering
            }
            .overlay(alignment: alignmentForEdge) {
                if isHovering {
                    Text(text)
                        .font(GlassTypography.caption)
                        .foregroundStyle(theme.colors.textPrimary)
                        .padding(.horizontal, GlassSpacing.s4)
                        .padding(.vertical, GlassSpacing.s2)
                        .glassSurface(.menu, in: Capsule(), interactive: false)
                        .fixedSize()
                        .offset(offsetForEdge)
                        .allowsHitTesting(false)
                        .zIndex(50)
                }
            }
    }

    private var alignmentForEdge: Alignment {
        switch edge {
        case .top: return .top
        case .bottom: return .bottom
        case .leading: return .leading
        case .trailing: return .trailing
        }
    }

    private var offsetForEdge: CGSize {
        switch edge {
        case .top: return CGSize(width: 0, height: -30)
        case .bottom: return CGSize(width: 0, height: 30)
        case .leading: return CGSize(width: -80, height: 0)
        case .trailing: return CGSize(width: 80, height: 0)
        }
    }
}

// MARK: - Dialog, Sheet & Drawer (Transient Liquid Glass Surfaces)

public enum GlassSheetSize: Sendable {
    case sm
    case md
    case lg

    var width: CGFloat {
        switch self {
        case .sm: return 380
        case .md: return 480
        case .lg: return 620
        }
    }
}

public enum GlassDrawerSide: Sendable {
    case leading
    case trailing
}

public struct GlassDialogPresenter<DialogBody: View>: ViewModifier {
    @Environment(\.glassTheme) private var theme
    @Environment(\.glassOverlayStack) private var overlayStack
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @Binding var isPresented: Bool
    let title: String
    let description: String?
    let width: CGFloat
    let dismissible: Bool
    let dialogContent: () -> DialogBody

    @State private var overlayId: UInt32?

    public func body(content: Content) -> some View {
        content
            .overlay {
                if isPresented {
                    ZStack {
                        theme.colors.scrim
                            .ignoresSafeArea()
                            .onTapGesture {
                                if dismissible { isPresented = false }
                            }

                        VStack(alignment: .leading, spacing: GlassSpacing.s5) {
                            HStack {
                                Text(title)
                                    .font(GlassTypography.headline)
                                    .foregroundStyle(theme.colors.textPrimary)
                                Spacer()
                                if dismissible {
                                    GlassIconButton(icon: GlassGeneratedTokens.IconKey.x, label: theme.strings.close, variant: .plain, size: .sm) {
                                        isPresented = false
                                    }
                                }
                            }

                            if let description, !description.isEmpty {
                                Text(description)
                                    .font(GlassTypography.callout)
                                    .foregroundStyle(theme.colors.textSecondary)
                            }

                            dialogContent()
                        }
                        .padding(GlassSpacing.s7)
                        .frame(width: width)
                        .glassSurface(.sheet, cornerRadius: theme.radii.lg, interactive: false)
                        .transition(reduceMotion ? .opacity : .scale(scale: 0.96).combined(with: .opacity))
                        .onExitCommand {
                            if dismissible { isPresented = false }
                        }
                    }
                    .zIndex(Double(overlayId.map { overlayStack.zIndex(id: $0) } ?? 100))
                    .onAppear {
                        let pushed = overlayStack.push(kind: .dialog)
                        overlayId = pushed.id
                    }
                    .onDisappear {
                        if let overlayId {
                            overlayStack.remove(id: overlayId)
                            self.overlayId = nil
                        }
                    }
                }
            }
            .animation(GlassMotion.quick(reduceMotion: reduceMotion), value: isPresented)
    }
}

public extension View {
    func glassDialog<Content: View>(
        isPresented: Binding<Bool>,
        title: String,
        description: String? = nil,
        width: CGFloat = 380,
        dismissible: Bool = true,
        @ViewBuilder content: @escaping () -> Content
    ) -> some View {
        modifier(
            GlassDialogPresenter(
                isPresented: isPresented,
                title: title,
                description: description,
                width: width,
                dismissible: dismissible,
                dialogContent: content
            )
        )
    }

    func glassSheet<Content: View>(
        isPresented: Binding<Bool>,
        size: GlassSheetSize = .md,
        @ViewBuilder content: @escaping () -> Content
    ) -> some View {
        self.sheet(isPresented: isPresented) {
            content()
                .frame(minWidth: size.width, minHeight: 260)
                .padding(GlassSpacing.s7)
        }
    }

    func glassDrawer<Content: View>(
        isPresented: Binding<Bool>,
        side: GlassDrawerSide = .trailing,
        width: CGFloat = 320,
        @ViewBuilder content: @escaping () -> Content
    ) -> some View {
        modifier(
            GlassDrawerPresenter(
                isPresented: isPresented,
                side: side,
                width: width,
                drawerContent: content
            )
        )
    }
}

private struct GlassDrawerPresenter<DrawerBody: View>: ViewModifier {
    @Environment(\.glassTheme) private var theme
    @Environment(\.glassOverlayStack) private var overlayStack
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @Binding var isPresented: Bool
    let side: GlassDrawerSide
    let width: CGFloat
    let drawerContent: () -> DrawerBody

    @State private var overlayId: UInt32?

    func body(content: Content) -> some View {
        content.overlay {
            if isPresented {
                ZStack(alignment: side == .leading ? .leading : .trailing) {
                    theme.colors.scrim
                        .ignoresSafeArea()
                        .onTapGesture { isPresented = false }

                    VStack(alignment: .leading, spacing: GlassSpacing.s5) {
                        drawerContent()
                    }
                    .padding(GlassSpacing.s7)
                    .frame(width: width)
                    .frame(maxHeight: .infinity, alignment: .topLeading)
                    .glassSurface(.sheet, cornerRadius: theme.radii.lg, interactive: false)
                    .padding(GlassSpacing.s4)
                    .transition(
                        reduceMotion
                            ? .opacity
                            : .move(edge: side == .leading ? .leading : .trailing).combined(with: .opacity)
                    )
                    .onExitCommand { isPresented = false }
                }
                .zIndex(Double(overlayId.map { overlayStack.zIndex(id: $0) } ?? 90))
                .onAppear {
                    let pushed = overlayStack.push(kind: .drawer)
                    overlayId = pushed.id
                }
                .onDisappear {
                    if let overlayId {
                        overlayStack.remove(id: overlayId)
                        self.overlayId = nil
                    }
                }
            }
        }
        .animation(GlassMotion.standard(reduceMotion: reduceMotion), value: isPresented)
    }
}

// MARK: - Expand Card (Smooth Morphing Container)

public struct GlassExpandCard<Summary: View, ExpandedContent: View>: View {
    @Environment(\.glassTheme) private var theme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Namespace private var expandNamespace

    @Binding private var isExpanded: Bool
    private let title: String
    private let summary: Summary
    private let expandedContent: ExpandedContent

    public init(
        title: String,
        isExpanded: Binding<Bool>,
        @ViewBuilder summary: () -> Summary,
        @ViewBuilder expanded: () -> ExpandedContent
    ) {
        self.title = title
        self._isExpanded = isExpanded
        self.summary = summary()
        self.expandedContent = expanded()
    }

    public var body: some View {
        let colors = theme.colors

        GlassEffectGroup(spacing: 8) {
            VStack(alignment: .leading, spacing: GlassSpacing.s4) {
                HStack {
                    Text(title)
                        .font(GlassTypography.bodyMedium)
                        .foregroundStyle(colors.textPrimary)
                    Spacer()
                    GlassIconButton(
                        icon: isExpanded ? GlassGeneratedTokens.IconKey.chevronUp : GlassGeneratedTokens.IconKey.chevronDown,
                        label: theme.strings.expandCardLabel,
                        variant: .plain,
                        size: .sm
                    ) {
                        withAnimation(GlassMotion.spring(reduceMotion: reduceMotion)) {
                            isExpanded.toggle()
                        }
                    }
                }

                if isExpanded {
                    expandedContent
                        .transition(.opacity)
                } else {
                    summary
                        .transition(.opacity)
                }
            }
            .padding(GlassSpacing.s5)
            .glassSurface(.panel, cornerRadius: theme.radii.md, interactive: false)
            .glassMorphID("expand-card-\(title)", in: expandNamespace)
        }
    }
}

// MARK: - Subordinate Inspector & Property List

public struct GlassInspector<Content: View>: View {
    @Environment(\.glassTheme) private var theme

    private let title: String
    private let tabs: [String]
    @Binding private var selectedTab: String
    private let content: Content

    public init(
        title: String,
        tabs: [String] = [],
        selectedTab: Binding<String> = .constant(""),
        @ViewBuilder content: () -> Content
    ) {
        self.title = title
        self.tabs = tabs
        self._selectedTab = selectedTab
        self.content = content()
    }

    public var body: some View {
        let colors = theme.colors

        VStack(alignment: .leading, spacing: 0) {
            VStack(alignment: .leading, spacing: GlassSpacing.s4) {
                Text(title)
                    .font(GlassTypography.headline)
                    .foregroundStyle(colors.textPrimary)

                if !tabs.isEmpty {
                    let segOpts = tabs.map { GlassSegmentedOption(id: $0, label: $0) }
                    GlassSegmented(options: segOpts, selection: $selectedTab, size: .sm)
                }
            }
            .padding(GlassSpacing.s5)

            GlassDivider()

            ScrollView {
                VStack(alignment: .leading, spacing: GlassSpacing.s5) {
                    content
                }
                .padding(GlassSpacing.s5)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    }
}

public struct GlassPropList<Content: View>: View {
    @Environment(\.glassTheme) private var theme
    private let title: String
    private let content: Content

    public init(_ title: String, @ViewBuilder content: () -> Content) {
        self.title = title
        self.content = content()
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: GlassSpacing.s3) {
            Text(title)
                .font(GlassTypography.sectionHeader)
                .foregroundStyle(theme.colors.textSecondary)
                .textCase(.uppercase)
            VStack(alignment: .leading, spacing: GlassSpacing.s3) {
                content
            }
        }
    }
}

public struct GlassPropRow<ValueContent: View>: View {
    @Environment(\.glassTheme) private var theme
    private let label: String
    private let valueContent: ValueContent

    public init(_ label: String, @ViewBuilder value: () -> ValueContent) {
        self.label = label
        self.valueContent = value()
    }

    public var body: some View {
        HStack(alignment: .center, spacing: GlassSpacing.s4) {
            Text(label)
                .font(GlassTypography.callout)
                .foregroundStyle(theme.colors.textSecondary)
            Spacer(minLength: GlassSpacing.s3)
            valueContent
                .font(GlassTypography.callout)
                .foregroundStyle(theme.colors.textPrimary)
        }
        .frame(minHeight: 24)
    }
}
