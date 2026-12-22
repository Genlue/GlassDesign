import GlassCore
import SwiftUI

// MARK: - 1. GlassNavigationSplitView (SwiftUI 27 adaptive 2- or 3-column split shell)

public struct GlassNavigationSplitView<Sidebar: View, Content: View, Detail: View>: View {
    @Binding public var sidebarOpen: Bool
    private let sidebarWidth: CGFloat
    private let contentWidth: CGFloat
    private let hasContent: Bool
    private let sidebar: () -> Sidebar
    private let content: () -> Content
    private let detail: () -> Detail

    public init(
        sidebarOpen: Binding<Bool> = .constant(true),
        sidebarWidth: CGFloat = 240,
        contentWidth: CGFloat = 300,
        @ViewBuilder sidebar: @escaping () -> Sidebar,
        @ViewBuilder content: @escaping () -> Content,
        @ViewBuilder detail: @escaping () -> Detail
    ) {
        self._sidebarOpen = sidebarOpen
        self.sidebarWidth = min(max(sidebarWidth, 160), 420)
        self.contentWidth = min(max(contentWidth, 200), 520)
        self.hasContent = true
        self.sidebar = sidebar
        self.content = content
        self.detail = detail
    }

    public var body: some View {
        let visibility = Binding<NavigationSplitViewVisibility>(
            get: { sidebarOpen ? .all : .detailOnly },
            set: { sidebarOpen = ($0 != .detailOnly) }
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
        sidebarOpen: Binding<Bool> = .constant(true),
        sidebarWidth: CGFloat = 240,
        @ViewBuilder sidebar: @escaping () -> Sidebar,
        @ViewBuilder detail: @escaping () -> Detail
    ) {
        self._sidebarOpen = sidebarOpen
        self.sidebarWidth = min(max(sidebarWidth, 160), 420)
        self.contentWidth = 0
        self.hasContent = false
        self.sidebar = sidebar
        self.content = { EmptyView() }
        self.detail = detail
    }
}

// MARK: - 2. GlassNavigationStack (Declarative path-based navigation stack)

public struct GlassNavEntry: Identifiable, Hashable, Sendable {
    public let id: String
    public let title: String

    public init(id: String, title: String) {
        self.id = id
        self.title = title
    }
}

public struct GlassNavigationStack<Content: View>: View {
    @Binding public var path: [GlassNavEntry]
    public let rootTitle: String
    private let content: () -> Content

    public init(
        path: Binding<[GlassNavEntry]>,
        rootTitle: String = "",
        @ViewBuilder content: @escaping () -> Content
    ) {
        self._path = path
        self.rootTitle = rootTitle
        self.content = content
    }

    public var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 10) {
                if !path.isEmpty {
                    Button {
                        _ = path.popLast()
                    } label: {
                        Label("Back", systemImage: "chevron.left")
                            .font(.system(size: 13, weight: .medium))
                            .padding(.horizontal, 12)
                            .padding(.vertical, 6)
                    }
                    .buttonStyle(.plain)
                    .glassEffectPrimitive(.capsule, in: Capsule(), interactive: true)
                }

                let title = path.last?.title ?? rootTitle
                if !title.isEmpty {
                    Text(title)
                        .font(.system(size: 16, weight: .semibold))
                        .lineLimit(1)
                }
                Spacer()
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)

            content()
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }
}

// MARK: - 3. GlassInspectorShell (Trailing `.inspector(isPresented:)` wrapper)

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
                VStack(alignment: .leading, spacing: 12) {
                    if !title.isEmpty {
                        Text(title)
                            .font(.system(size: 15, weight: .semibold))
                    }
                    inspectorContent()
                    Spacer(minLength: 0)
                }
                .padding(16)
                .inspectorColumnWidth(min: 220, ideal: width, max: 480)
            }
    }
}

// MARK: - 4. GlassTabBar (Floating Liquid Glass capsule + optional detached circle action)

public struct GlassTabBarItem: Identifiable, Hashable, Sendable {
    public let id: String
    public let label: String
    public let systemImage: String?

    public init(id: String, label: String, systemImage: String? = nil) {
        self.id = id
        self.label = label
        self.systemImage = systemImage
    }
}

public struct GlassTabBar: View {
    @Environment(\.glassTheme) private var theme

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

    public var body: some View {
        let colors = theme.colors
        GlassEffectGroup(spacing: 8) {
            HStack(spacing: 8) {
                HStack(spacing: 2) {
                    ForEach(items) { item in
                        let isSelected = item.id == selectedID
                        Button {
                            selectedID = item.id
                        } label: {
                            HStack(spacing: 6) {
                                if let sym = item.systemImage {
                                    Image(systemName: sym)
                                        .font(.system(size: 14, weight: .medium))
                                }
                                if !minimized {
                                    Text(item.label)
                                        .font(.system(size: 13, weight: isSelected ? .semibold : .medium))
                                        .lineLimit(1)
                                }
                            }
                            .foregroundStyle(isSelected ? colors.accent : colors.textSecondary)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 8)
                            .background(
                                isSelected ? colors.surfaceSelection : Color.clear,
                                in: Capsule()
                            )
                        }
                        .buttonStyle(.plain)
                        .accessibilityAddTraits(isSelected ? .isSelected : [])
                    }
                }
                .padding(4)
                .glassEffectPrimitive(.capsule, in: Capsule())

                if let sym = prominentSystemImage, let action = onProminentClick {
                    Button(action: action) {
                        Image(systemName: sym)
                            .font(.system(size: 16, weight: .medium))
                            .frame(width: 44, height: 44)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(prominentLabel)
                    .glassEffectPrimitive(
                        .capsule,
                        in: GlassConcentricShape(isCircle: true),
                        interactive: true
                    )
                }
            }
        }
    }
}

// MARK: - 5. GlassCommandPalette (Spotlight ⌘K Liquid Glass palette)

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

public struct GlassCommandPalette: View {
    @Environment(GlassTheme.self) private var theme

    @Binding public var isPresented: Bool
    public let actions: [GlassCommandAction]
    public let onExecute: (String) -> Void
    public var placeholder: String
    public var emptyMessage: String

    @State private var query: String = ""
    @FocusState private var isSearchFocused: Bool

    public init(
        isPresented: Binding<Bool>,
        actions: [GlassCommandAction],
        onExecute: @escaping (String) -> Void,
        placeholder: String = "Search commands or jump to…",
        emptyMessage: String = "No matching commands"
    ) {
        self._isPresented = isPresented
        self.actions = actions
        self.onExecute = onExecute
        self.placeholder = placeholder
        self.emptyMessage = emptyMessage
    }

    private var filtered: [GlassCommandAction] {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !q.isEmpty else { return actions }
        return actions.filter {
            $0.title.lowercased().contains(q)
                || ($0.subtitle?.lowercased().contains(q) ?? false)
        }
    }

    public var body: some View {
        ZStack(alignment: .top) {
            if isPresented {
                let colors = theme.colors
                Color.black.opacity(0.28)
                    .ignoresSafeArea()
                    .onTapGesture {
                        isPresented = false
                    }

                VStack(spacing: 0) {
                    TextField(placeholder, text: $query)
                        .textFieldStyle(.plain)
                        .font(.system(size: 15))
                        .padding(.horizontal, 18)
                        .padding(.vertical, 14)
                        .focused($isSearchFocused)

                    Divider().opacity(0.35)

                    if filtered.isEmpty {
                        Text(emptyMessage)
                            .font(.system(size: 13))
                            .foregroundStyle(colors.textTertiary)
                            .padding(24)
                    } else {
                        ScrollView {
                            LazyVStack(spacing: 2) {
                                ForEach(filtered) { item in
                                    Button {
                                        onExecute(item.id)
                                        isPresented = false
                                    } label: {
                                        HStack(spacing: 10) {
                                            if let sym = item.systemImage {
                                                Image(systemName: sym)
                                                    .foregroundStyle(colors.textSecondary)
                                                    .frame(width: 18)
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
                                            Spacer()
                                            if let sc = item.shortcut, !sc.isEmpty {
                                                Text(sc)
                                                    .font(.system(size: 12))
                                                    .foregroundStyle(colors.textTertiary)
                                            }
                                        }
                                        .padding(.horizontal, 12)
                                        .padding(.vertical, 9)
                                        .contentShape(Rectangle())
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                            .padding(6)
                        }
                        .frame(maxHeight: 320)
                    }
                }
                .frame(maxWidth: 560)
                .glassEffectPrimitive(.sheet, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
                .padding(.top, 84)
                .padding(.horizontal, 16)
                .onExitCommand {
                    isPresented = false
                }
                .onAppear {
                    isSearchFocused = true
                }
            }
        }
        .onChange(of: isPresented) { _, newValue in
            if !newValue { query = "" }
        }
    }
}

// MARK: - 6. GlassFormValidator (Swift 6 @MainActor form validation helper)

@MainActor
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
