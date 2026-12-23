import GlassCore
import Observation
import SwiftUI

// MARK: - 1. GlassNavigationSplitView (Native adaptive 2- or 3-column split shell)

public struct GlassNavigationSplitView<Sidebar: View, Content: View, Detail: View>: View {
    private let externalSidebarOpen: Binding<Bool>?
    @State private var ownedSidebarOpen: Bool
    private let sidebarWidth: CGFloat
    private let contentWidth: CGFloat
    private let hasContent: Bool
    private let sidebar: () -> Sidebar
    private let content: () -> Content
    private let detail: () -> Detail

    public init(
        sidebarOpen: Binding<Bool>? = nil,
        sidebarWidth: CGFloat = 240,
        contentWidth: CGFloat = 300,
        @ViewBuilder sidebar: @escaping () -> Sidebar,
        @ViewBuilder content: @escaping () -> Content,
        @ViewBuilder detail: @escaping () -> Detail
    ) {
        self.externalSidebarOpen = sidebarOpen
        self._ownedSidebarOpen = State(initialValue: sidebarOpen?.wrappedValue ?? true)
        self.sidebarWidth = min(max(sidebarWidth, 160), 420)
        self.contentWidth = min(max(contentWidth, 200), 520)
        self.hasContent = true
        self.sidebar = sidebar
        self.content = content
        self.detail = detail
    }

    private var effectiveSidebarOpen: Binding<Bool> {
        if let externalSidebarOpen { return externalSidebarOpen }
        return Binding(get: { ownedSidebarOpen }, set: { ownedSidebarOpen = $0 })
    }

    public var body: some View {
        let open = effectiveSidebarOpen
        let visibility = Binding<NavigationSplitViewVisibility>(
            get: { open.wrappedValue ? .all : .detailOnly },
            set: { open.wrappedValue = ($0 != .detailOnly) }
        )

        if hasContent {
            NavigationSplitView(columnVisibility: visibility) {
                sidebar()
                    .navigationSplitViewColumnWidth(min: 160, ideal: sidebarWidth, max: 420)
            } content: {
                content()
                    .navigationSplitViewColumnWidth(min: 200, ideal: contentWidth, max: 520)
            } detail: {
                detail()
            }
        } else {
            NavigationSplitView(columnVisibility: visibility) {
                sidebar()
                    .navigationSplitViewColumnWidth(min: 160, ideal: sidebarWidth, max: 420)
            } detail: {
                detail()
            }
        }
    }
}

public extension GlassNavigationSplitView where Content == EmptyView {
    init(
        sidebarOpen: Binding<Bool>? = nil,
        sidebarWidth: CGFloat = 240,
        @ViewBuilder sidebar: @escaping () -> Sidebar,
        @ViewBuilder detail: @escaping () -> Detail
    ) {
        self.externalSidebarOpen = sidebarOpen
        self._ownedSidebarOpen = State(initialValue: sidebarOpen?.wrappedValue ?? true)
        self.sidebarWidth = min(max(sidebarWidth, 160), 420)
        self.contentWidth = 0
        self.hasContent = false
        self.sidebar = sidebar
        self.content = { EmptyView() }
        self.detail = detail
    }
}

// MARK: - 2. GlassNavigationStack (Native path-based `NavigationStack`)

public struct GlassNavEntry: Identifiable, Hashable, Sendable {
    public let id: String
    public let title: String

    public init(id: String, title: String) {
        self.id = id
        self.title = title
    }
}

/// Thin declarative wrapper over native SwiftUI `NavigationStack(path:)`.
/// Native back buttons (system-localized), push/pop transitions, and Liquid Glass navigation bars
/// are provided by AppKit/SwiftUI automatically.
public struct GlassNavigationStack<Content: View, Destination: View>: View {
    @Binding public var path: [GlassNavEntry]
    public let rootTitle: String
    private let content: () -> Content
    private let destination: (GlassNavEntry) -> Destination

    public init(
        rootTitle: String = "",
        path: Binding<[GlassNavEntry]>,
        @ViewBuilder content: @escaping () -> Content,
        @ViewBuilder destination: @escaping (GlassNavEntry) -> Destination
    ) {
        self._path = path
        self.rootTitle = rootTitle
        self.content = content
        self.destination = destination
    }

    public init(
        path: Binding<[GlassNavEntry]>,
        rootTitle: String = "",
        @ViewBuilder content: @escaping () -> Content,
        @ViewBuilder destination: @escaping (GlassNavEntry) -> Destination
    ) {
        self._path = path
        self.rootTitle = rootTitle
        self.content = content
        self.destination = destination
    }

    public var body: some View {
        NavigationStack(path: $path) {
            content()
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                .navigationTitle(rootTitle)
                .navigationDestination(for: GlassNavEntry.self) { entry in
                    destination(entry)
                }
        }
    }
}

public extension GlassNavigationStack where Destination == EmptyView {
    /// Root-only convenience when callers push `NavigationLink`s directly inside `content`.
    init(
        rootTitle: String = "",
        path: Binding<[GlassNavEntry]>,
        @ViewBuilder content: @escaping () -> Content
    ) {
        self._path = path
        self.rootTitle = rootTitle
        self.content = content
        self.destination = { _ in EmptyView() }
    }

    init(
        path: Binding<[GlassNavEntry]>,
        rootTitle: String = "",
        @ViewBuilder content: @escaping () -> Content
    ) {
        self._path = path
        self.rootTitle = rootTitle
        self.content = content
        self.destination = { _ in EmptyView() }
    }
}

// MARK: - 3. GlassInspectorShell (Trailing native `.inspector(isPresented:)` shell)
// Swift nominal type names cannot be overloaded by generic parameter arity (a second `GlassInspector` struct
// in this module causes `invalid redeclaration`, as seen in commit `837c404`). Therefore:
//   - `GlassInspector<Content>` (`title:tabs:selectedTab:content:` in `GlassOverlays.swift`) remains `main`'s embedded panel.
//   - `GlassInspectorShell<Content, InspectorContent>` (`isPresented:title:width:content:inspector:`) is the native `.inspector` wrapper.

public struct GlassInspectorShell<Content: View, InspectorContent: View>: View {
    @Binding public var isPresented: Bool
    public let title: String
    public let width: CGFloat
    private let content: () -> Content
    private let inspectorContent: () -> InspectorContent

    public init(
        isPresented: Binding<Bool>,
        title: String = "",
        width: CGFloat = 280,
        @ViewBuilder content: @escaping () -> Content,
        @ViewBuilder inspector: @escaping () -> InspectorContent
    ) {
        self._isPresented = isPresented
        self.title = title
        self.width = min(max(width, 220), 480)
        self.content = content
        self.inspectorContent = inspector
    }

    public var body: some View {
        content()
            .inspector(isPresented: $isPresented) {
                VStack(alignment: .leading, spacing: GlassSpacing.s4) {
                    if !title.isEmpty {
                        Text(title)
                            .font(.system(size: 15, weight: .semibold))
                    }
                    inspectorContent()
                    Spacer(minLength: 0)
                }
                .padding(GlassSpacing.s6)
                .inspectorColumnWidth(min: 220, ideal: width, max: 480)
            }
    }
}

/// Typealias for callers that prefer `NativeInspector` naming for the native `.inspector` shell.
public typealias GlassNativeInspector<Content: View, InspectorContent: View> = GlassInspectorShell<Content, InspectorContent>

// MARK: - 4. GlassTabBar (Floating Liquid Glass capsule + optional detached circle action)

public struct GlassTabBarItem: Identifiable, Hashable, Sendable {
    public let id: String
    public let label: String
    public let systemImage: String?
    public let iconKey: String?

    public init(id: String, label: String, systemImage: String? = nil, icon: String? = nil) {
        self.id = id
        self.label = label
        self.systemImage = systemImage
        self.iconKey = icon
    }
}

public struct GlassTabBar: View {
    @Environment(\.glassTheme) private var theme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.glassMinimization) private var scrollMinimization
    @Namespace private var tabNamespace
    @FocusState private var isBarFocused: Bool

    public let items: [GlassTabBarItem]
    @Binding public var selectedID: String
    public var minimized: Bool
    public var prominentSystemImage: String?
    public var prominentLabel: String
    public var onProminentClick: (() -> Void)?

    public init(
        items: [GlassTabBarItem],
        selectedID: Binding<String>,
        minimized: Bool = false,
        prominentSystemImage: String? = nil,
        prominentLabel: String = "Action",
        onProminentClick: (() -> Void)? = nil
    ) {
        self.items = items
        self._selectedID = selectedID
        self.minimized = minimized
        self.prominentSystemImage = prominentSystemImage
        self.prominentLabel = prominentLabel
        self.onProminentClick = onProminentClick
    }

    private var selectionAnimation: Animation? {
        reduceMotion ? nil : .spring(response: 0.34, dampingFraction: 0.78)
    }

    private var effectiveMinimized: Bool {
        minimized || scrollMinimization.isMinimized
    }

    public var body: some View {
        GlassEffectGroup(spacing: 8) {
            if #available(macOS 26.0, *) {
                // No outer glass background on macOS 26+: the selection capsule and prominent button
                // are independent glass items inside the same GlassEffectGroup (no glass-on-glass).
                HStack(spacing: 8) {
                    tabButtons
                    prominentButton
                }
            } else {
                HStack(spacing: 8) {
                    tabButtons
                        .glassSurface(.capsule, in: GlassLiquidCapsuleShape())
                    prominentButton
                }
            }
        }
        .animation(selectionAnimation, value: effectiveMinimized)
        .animation(selectionAnimation, value: selectedID)
    }

    private var tabButtons: some View {
        let colors = theme.colors
        return HStack(spacing: 2) {
            ForEach(items) { item in
                let isSelected = item.id == selectedID
                Button {
                    select(item.id)
                } label: {
                    HStack(spacing: 6) {
                        if let key = item.iconKey {
                            GlassIcon(key, size: 14, color: isSelected ? colors.accent : colors.textSecondary)
                        } else if let sym = item.systemImage {
                            GlassIcon(
                                systemName: sym,
                                size: 14,
                                weight: .medium,
                                color: isSelected ? colors.accent : colors.textSecondary
                            )
                        }
                        Text(item.label)
                            .font(.system(size: 13, weight: isSelected ? .semibold : .medium))
                            .lineLimit(1)
                            .opacity(effectiveMinimized ? 0 : 1)
                            .frame(width: effectiveMinimized ? 0 : nil)
                            .clipped()
                    }
                    .foregroundStyle(isSelected ? colors.accent : colors.textSecondary)
                    .padding(.horizontal, effectiveMinimized ? 10 : 14)
                    .padding(.vertical, 8)
                    .background {
                        if isSelected {
                            if #available(macOS 26.0, *) {
                                GlassLiquidCapsuleShape()
                                    .fill(colors.accent.opacity(0.12))
                                    .glassEffect(.regular, in: GlassLiquidCapsuleShape())
                                    .glassEffectID("glass-tabbar-selection", in: tabNamespace)
                                    .glassEffectTransition(.matchedGeometry)
                            } else {
                                GlassLiquidCapsuleShape()
                                    .fill(colors.surfaceSelection)
                                    .matchedGeometryEffect(id: "glass-tabbar-selection", in: tabNamespace)
                            }
                        }
                    }
                }
                .buttonStyle(.plain)
                .accessibilityLabel(Text(item.label))
                .accessibilityAddTraits(isSelected ? .isSelected : [])
            }
        }
        .padding(4)
        .focusable()
        .focused($isBarFocused)
        .overlay(
            GlassLiquidCapsuleShape()
                .strokeBorder(isBarFocused ? colors.accentRing : Color.clear, lineWidth: 2)
        )
        .onKeyPress(.leftArrow) {
            moveSelection(by: -1)
            return .handled
        }
        .onKeyPress(.rightArrow) {
            moveSelection(by: 1)
            return .handled
        }
    }

    @ViewBuilder
    private var prominentButton: some View {
        if let sym = prominentSystemImage, let action = onProminentClick {
            Button(action: action) {
                Image(systemName: sym)
                    .font(.system(size: 16, weight: .medium))
                    .frame(width: 44, height: 44)
            }
            .buttonStyle(.plain)
            .accessibilityLabel(prominentLabel)
            .glassSurface(
                .capsule,
                in: GlassConcentricShape(isCircle: true),
                interactive: true
            )
        }
    }

    private func select(_ id: String) {
        withAnimation(selectionAnimation) {
            selectedID = id
        }
    }

    private func moveSelection(by delta: Int) {
        guard !items.isEmpty else { return }
        let currentIndex = items.firstIndex(where: { $0.id == selectedID }) ?? 0
        let count = items.count
        let nextIndex = ((currentIndex + delta) % count + count) % count
        select(items[nextIndex].id)
    }
}

// MARK: - 5. GlassCommandPalette (Native `.sheet` + `⌘K` command palette)

public struct GlassCommandAction: Identifiable, Hashable, Sendable {
    public let id: String
    public let title: String
    public let subtitle: String?
    public let shortcut: String?
    public let systemImage: String?

    public init(
        id: String,
        title: String,
        subtitle: String? = nil,
        shortcut: String? = nil,
        systemImage: String? = nil
    ) {
        self.id = id
        self.title = title
        self.subtitle = subtitle
        self.shortcut = shortcut
        self.systemImage = systemImage
    }
}

/// Self-contained command palette presenter using a native `.sheet`. Place it once inside a window's
/// view hierarchy, or prefer the `.glassCommandPalette(isPresented:actions:...)` view modifier.
public struct GlassCommandPalette: View {
    @Binding public var isPresented: Bool
    public let actions: [GlassCommandAction]
    public let onExecute: (String) -> Void
    public var placeholder: String?
    public var emptyMessage: String?
    public var shortcut: KeyboardShortcut?

    public init(
        isPresented: Binding<Bool>,
        actions: [GlassCommandAction],
        onExecute: @escaping (String) -> Void,
        placeholder: String? = nil,
        emptyMessage: String? = nil,
        shortcut: KeyboardShortcut? = nil
    ) {
        self._isPresented = isPresented
        self.actions = actions
        self.onExecute = onExecute
        self.placeholder = placeholder
        self.emptyMessage = emptyMessage
        self.shortcut = shortcut
    }

    public var body: some View {
        Color.clear
            .frame(width: 0, height: 0)
            .sheet(isPresented: $isPresented) {
                GlassCommandPaletteSheetContent(
                    isPresented: $isPresented,
                    actions: actions,
                    placeholder: placeholder,
                    emptyMessage: emptyMessage,
                    onExecute: onExecute
                )
            }
            .background { shortcutTrigger }
    }

    @ViewBuilder
    private var shortcutTrigger: some View {
        if let shortcut {
            Button("Command Palette") {
                isPresented = true
            }
            .keyboardShortcut(shortcut)
            .opacity(0)
            .frame(width: 0, height: 0)
            .accessibilityHidden(true)
        }
    }
}

private struct GlassCommandPaletteModifier: ViewModifier {
    @Binding var isPresented: Bool
    let actions: [GlassCommandAction]
    let placeholder: String?
    let emptyMessage: String?
    let shortcut: KeyboardShortcut?
    let onExecute: (String) -> Void

    func body(content: Content) -> some View {
        content
            .sheet(isPresented: $isPresented) {
                GlassCommandPaletteSheetContent(
                    isPresented: $isPresented,
                    actions: actions,
                    placeholder: placeholder,
                    emptyMessage: emptyMessage,
                    onExecute: onExecute
                )
            }
            .background {
                if let shortcut {
                    Button("Command Palette") {
                        isPresented = true
                    }
                    .keyboardShortcut(shortcut)
                    .opacity(0)
                    .frame(width: 0, height: 0)
                    .accessibilityHidden(true)
                }
            }
    }
}

public extension View {
    /// Presents the command palette in a native window-level `.sheet` and optionally registers a `⌘K` shortcut.
    /// Apply this modifier once at the window root (pass `shortcut: nil` to disable the in-view shortcut
    /// and use `GlassCommandPaletteCommands` in `WindowGroup.commands` instead).
    func glassCommandPalette(
        isPresented: Binding<Bool>,
        actions: [GlassCommandAction],
        placeholder: String? = nil,
        emptyMessage: String? = nil,
        shortcut: KeyboardShortcut? = KeyboardShortcut("k", modifiers: .command),
        onExecute: @escaping (String) -> Void
    ) -> some View {
        modifier(
            GlassCommandPaletteModifier(
                isPresented: isPresented,
                actions: actions,
                placeholder: placeholder,
                emptyMessage: emptyMessage,
                shortcut: shortcut,
                onExecute: onExecute
            )
        )
    }
}

/// Scene-level `Commands` alternative for registering `⌘K` in `WindowGroup.commands`.
public struct GlassCommandPaletteCommands: Commands {
    @Binding public var isPresented: Bool
    public let title: String
    public let shortcut: KeyboardShortcut

    public init(
        isPresented: Binding<Bool>,
        title: String = "Command Palette",
        shortcut: KeyboardShortcut = KeyboardShortcut("k", modifiers: .command)
    ) {
        self._isPresented = isPresented
        self.title = title
        self.shortcut = shortcut
    }

    public var body: some Commands {
        CommandGroup(after: .appInfo) {
            Button(title) {
                isPresented = true
            }
            .keyboardShortcut(shortcut)
        }
    }
}

private struct GlassCommandPaletteSheetContent: View {
    @Environment(\.glassTheme) private var theme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Binding var isPresented: Bool
    let actions: [GlassCommandAction]
    let placeholder: String?
    let emptyMessage: String?
    let onExecute: (String) -> Void

    @State private var query: String = ""
    @State private var activeID: String?
    @FocusState private var isSearchFocused: Bool

    private var isZh: Bool { theme.locale == .zhCn }
    private var resolvedPlaceholder: String {
        placeholder ?? (isZh ? "搜索命令或跳转…" : "Search commands or jump to…")
    }
    private var resolvedEmptyMessage: String {
        emptyMessage ?? (isZh ? "未找到匹配的命令" : "No matching commands")
    }

    private var filtered: [GlassCommandAction] {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !q.isEmpty else { return actions }
        return actions.filter {
            $0.title.lowercased().contains(q)
                || ($0.subtitle?.lowercased().contains(q) ?? false)
        }
    }

    var body: some View {
        let colors = theme.colors
        VStack(spacing: 0) {
            HStack(spacing: GlassSpacing.s3) {
                Image(systemName: "magnifyingglass")
                    .font(.system(size: 15, weight: .medium))
                    .foregroundStyle(colors.textSecondary)
                    .accessibilityHidden(true)
                TextField(resolvedPlaceholder, text: $query)
                    .textFieldStyle(.plain)
                    .font(.system(size: 15))
                    .foregroundStyle(colors.textPrimary)
                    .focused($isSearchFocused)
                    .onSubmit { executeActive() }
                    .onKeyPress(.upArrow) {
                        moveActive(by: -1)
                        return .handled
                    }
                    .onKeyPress(.downArrow) {
                        moveActive(by: 1)
                        return .handled
                    }
            }
            .padding(.horizontal, GlassSpacing.s6)
            .padding(.vertical, GlassSpacing.s4)

            Divider().opacity(0.35)

            if filtered.isEmpty {
                Text(resolvedEmptyMessage)
                    .font(.system(size: 13))
                    .foregroundStyle(colors.textTertiary)
                    .padding(GlassSpacing.s7)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                ScrollViewReader { proxy in
                    ScrollView {
                        LazyVStack(spacing: 2) {
                            ForEach(filtered) { item in
                                let isActive = item.id == currentActiveID
                                Button {
                                    execute(item)
                                } label: {
                                    HStack(spacing: GlassSpacing.s4) {
                                        if let sym = item.systemImage {
                                            Image(systemName: sym)
                                                .foregroundStyle(colors.textSecondary)
                                                .frame(width: 18)
                                                .accessibilityHidden(true)
                                        }
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text(item.title)
                                                .font(.system(size: 14))
                                                .foregroundStyle(colors.textPrimary)
                                                .lineLimit(1)
                                            if let sub = item.subtitle, !sub.isEmpty {
                                                Text(sub)
                                                    .font(.system(size: 12))
                                                    .foregroundStyle(colors.textTertiary)
                                                    .lineLimit(1)
                                            }
                                        }
                                        Spacer(minLength: GlassSpacing.s4)
                                        if let sc = item.shortcut, !sc.isEmpty {
                                            Text(sc)
                                                .font(.system(size: 12))
                                                .foregroundStyle(colors.textTertiary)
                                        }
                                    }
                                    .padding(.horizontal, GlassSpacing.s4)
                                    .padding(.vertical, GlassSpacing.s3)
                                    .background(
                                        isActive ? colors.surfaceSelection : Color.clear,
                                        in: RoundedRectangle(cornerRadius: theme.radii.xs, style: .continuous)
                                    )
                                    .contentShape(Rectangle())
                                }
                                .buttonStyle(.plain)
                                .accessibilityAddTraits(isActive ? .isSelected : [])
                                .id(item.id)
                            }
                        }
                        .padding(GlassSpacing.s2)
                    }
                    .onChange(of: activeID) { _, newID in
                        guard let newID else { return }
                        withAnimation(reduceMotion ? nil : .easeOut(duration: 0.14)) {
                            proxy.scrollTo(newID, anchor: .center)
                        }
                    }
                }
            }
        }
        .frame(minWidth: 520, idealWidth: 560, maxWidth: 640, minHeight: 320, idealHeight: 420, maxHeight: 600)
        .focusable()
        .onMoveCommand { direction in
            switch direction {
            case .up: moveActive(by: -1)
            case .down: moveActive(by: 1)
            default: break
            }
        }
        .onExitCommand {
            isPresented = false
        }
        .onAppear {
            query = ""
            syncActiveSelection()
            isSearchFocused = true
        }
        .onChange(of: query) { _, _ in
            syncActiveSelection()
        }
    }

    private var currentActiveID: String? {
        if let activeID, filtered.contains(where: { $0.id == activeID }) {
            return activeID
        }
        return filtered.first?.id
    }

    private func syncActiveSelection() {
        activeID = currentActiveID
    }

    private func moveActive(by delta: Int) {
        guard !filtered.isEmpty else { return }
        let current = filtered.firstIndex(where: { $0.id == currentActiveID }) ?? 0
        let count = filtered.count
        let next = ((current + delta) % count + count) % count
        activeID = filtered[next].id
    }

    private func executeActive() {
        guard let id = currentActiveID,
              let item = filtered.first(where: { $0.id == id }) else { return }
        execute(item)
    }

    private func execute(_ item: GlassCommandAction) {
        onExecute(item.id)
        isPresented = false
    }
}

// MARK: - 6. GlassFormValidator (Swift 6 @MainActor @Observable form validation helper)

@MainActor
@Observable
public final class GlassFormValidator {
    private var errors: [String: String] = [:]

    public init() {}

    public func validateRequired(field: String, value: String, message: String) {
        if value.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            errors[field] = message
        } else {
            errors.removeValue(forKey: field)
        }
    }

    public func validateRule(field: String, condition: Bool, message: String) {
        if !condition {
            errors[field] = message
        } else {
            errors.removeValue(forKey: field)
        }
    }

    public func errorFor(field: String) -> String? {
        errors[field]
    }

    public var isValid: Bool {
        errors.isEmpty
    }

    public func clear() {
        errors.removeAll()
    }
}
