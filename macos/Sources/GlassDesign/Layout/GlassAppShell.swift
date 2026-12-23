import GlassCore
import SwiftUI

/// Golden Gate primary window composition:
/// `[ full-height source-list sidebar ] | [ primary content ] | [ optional trailing inspector ]`
///
/// Uses native `NavigationSplitView`, `.listStyle(.sidebar)`, `.toolbar`, and `.inspector`
/// without any artificial rounded inner window shell.
public struct GlassAppShell<Sidebar: View, Detail: View, InspectorContent: View, ToolbarItems: ToolbarContent>: View {
    @Binding private var columnVisibility: NavigationSplitViewVisibility
    @Binding private var inspectorPresented: Bool
    private let title: String
    private let sidebarWidth: CGFloat
    private let inspectorWidth: CGFloat
    private let sidebar: Sidebar
    private let detail: Detail
    private let inspector: InspectorContent
    private let toolbarContent: ToolbarItems
    private let hasInspector: Bool

    public init(
        title: String,
        columnVisibility: Binding<NavigationSplitViewVisibility> = .constant(.all),
        inspectorPresented: Binding<Bool> = .constant(false),
        sidebarWidth: CGFloat = GlassMetrics.navWidth,
        inspectorWidth: CGFloat = 280,
        @ViewBuilder sidebar: () -> Sidebar,
        @ViewBuilder detail: () -> Detail,
        @ViewBuilder inspector: () -> InspectorContent,
        @ToolbarContentBuilder toolbar: () -> ToolbarItems
    ) {
        self.title = title
        self._columnVisibility = columnVisibility
        self._inspectorPresented = inspectorPresented
        self.sidebarWidth = sidebarWidth
        self.inspectorWidth = inspectorWidth
        self.sidebar = sidebar()
        self.detail = detail()
        self.inspector = inspector()
        self.toolbarContent = toolbar()
        self.hasInspector = InspectorContent.self != EmptyView.self
    }

    public var body: some View {
        let baseSplit = NavigationSplitView(columnVisibility: $columnVisibility) {
            sidebar
                .listStyle(.sidebar)
                .navigationSplitViewColumnWidth(
                    min: GlassMetrics.navWidthMin,
                    ideal: sidebarWidth,
                    max: GlassMetrics.navWidthMax
                )
        } detail: {
            detail
                .navigationTitle(title)
                .glassScrollEdgeStyle(.automatic, for: .top)
                .toolbar {
                    toolbarContent
                }
        }

        if hasInspector {
            baseSplit
                .inspector(isPresented: $inspectorPresented) {
                    inspector
                        .inspectorColumnWidth(min: 240, ideal: inspectorWidth, max: 360)
                }
        } else {
            baseSplit
        }
    }
}

public extension GlassAppShell where InspectorContent == EmptyView {
    init(
        title: String,
        columnVisibility: Binding<NavigationSplitViewVisibility> = .constant(.all),
        sidebarWidth: CGFloat = GlassMetrics.navWidth,
        @ViewBuilder sidebar: () -> Sidebar,
        @ViewBuilder detail: () -> Detail,
        @ToolbarContentBuilder toolbar: () -> ToolbarItems
    ) {
        self.init(
            title: title,
            columnVisibility: columnVisibility,
            inspectorPresented: .constant(false),
            sidebarWidth: sidebarWidth,
            sidebar: sidebar,
            detail: detail,
            inspector: { EmptyView() },
            toolbar: toolbar
        )
    }
}

public extension GlassAppShell where InspectorContent == EmptyView, ToolbarItems == GlassEmptyToolbarContent {
    init(
        title: String,
        columnVisibility: Binding<NavigationSplitViewVisibility> = .constant(.all),
        sidebarWidth: CGFloat = GlassMetrics.navWidth,
        @ViewBuilder sidebar: () -> Sidebar,
        @ViewBuilder detail: () -> Detail
    ) {
        self.init(
            title: title,
            columnVisibility: columnVisibility,
            sidebar: sidebar,
            detail: detail,
            toolbar: { GlassEmptyToolbarContent() }
        )
    }
}

/// Public zero-item `ToolbarContent` for convenience initializers that omit `toolbar:`.
/// SwiftUI's built-in `EmptyToolbarContent` is internal (no public symbol / DocC page), and
/// `ToolbarContentBuilder` has no zero-argument `buildBlock()` (so `toolbar: { }` cannot infer a type).
public struct GlassEmptyToolbarContent: ToolbarContent {
    public init() {}

    public var body: some ToolbarContent {
        ToolbarItem(placement: .automatic) {
            EmptyView().frame(width: 0, height: 0)
        }
    }
}

/// Source-list sidebar section header following macOS 27 Golden Gate typography.
public struct GlassNavSection<Content: View>: View {
    private let title: String
    private let content: Content

    public init(_ title: String, @ViewBuilder content: () -> Content) {
        self.title = title
        self.content = content()
    }

    public var body: some View {
        Section(title) {
            content
        }
    }
}

/// Source-list navigation item for `List(selection:)`, keeping unselected rows quiet
/// and applying semibold emphasis when selected.
public struct GlassNavItem: View {
    @Environment(\.glassTheme) private var theme

    private let title: String
    private let iconKey: String?
    private let systemImage: String?
    private let badge: String?
    private let isSelected: Bool

    public init(
        _ title: String,
        icon: String? = nil,
        systemImage: String? = nil,
        badge: String? = nil,
        isSelected: Bool = false
    ) {
        self.title = title
        self.iconKey = icon
        self.systemImage = systemImage
        self.badge = badge
        self.isSelected = isSelected
    }

    private var iconColor: Color {
        isSelected ? theme.colors.accent : theme.colors.textSecondary
    }

    public var body: some View {
        HStack(spacing: GlassSpacing.s4) {
            if let iconKey {
                GlassIcon(
                    iconKey,
                    size: 15,
                    color: iconColor
                )
                .foregroundStyle(iconColor)
            } else if let systemImage {
                Image(systemName: systemImage)
                    .font(.system(size: 14, weight: isSelected ? .semibold : .regular))
                    .foregroundStyle(iconColor)
                    .frame(width: 16, height: 16)
                    .accessibilityHidden(true)
            }

            Text(title)
                .font(GlassTypography.body)
                .fontWeight(isSelected ? .semibold : .regular)
                .lineLimit(1)

            Spacer(minLength: GlassSpacing.s2)

            if let badge, !badge.isEmpty {
                Text(badge)
                    .font(GlassTypography.caption)
                    .foregroundStyle(.secondary)
                    .padding(.horizontal, GlassSpacing.s3)
                    .padding(.vertical, 1)
                    .background(theme.colors.surfaceWell, in: Capsule())
            }
        }
        .accessibilityLabel(badge.map { "\(title), \($0)" } ?? title)
    }
}

/// Declarative toolbar grouping helper that uses native `ToolbarSpacer(.fixed)` and shared Liquid Glass
/// background visibility on macOS 26+ (plus `ToolbarItemVisibilityPriority` on macOS 26.1+) so adjacent
/// items fuse into one system-managed glass group without any custom toolbar background overlays.
public struct GlassToolbarGroup<Content: ToolbarContent>: ToolbarContent {
    private let placement: ToolbarItemPlacement
    private let sharedBackgroundVisible: Bool
    private let highPriority: Bool
    private let content: Content

    public init(
        placement: ToolbarItemPlacement = .automatic,
        sharedBackgroundVisible: Bool = true,
        highPriority: Bool = false,
        @ToolbarContentBuilder content: () -> Content
    ) {
        self.placement = placement
        self.sharedBackgroundVisible = sharedBackgroundVisible
        self.highPriority = highPriority
        self.content = content()
    }

    @ToolbarContentBuilder
    public var body: some ToolbarContent {
        if #available(macOS 26.0, *) {
            groupBody
        } else {
            content
        }
    }

    @available(macOS 26.0, *)
    @ToolbarContentBuilder
    private var groupBody: some ToolbarContent {
        let sharedContent = content.sharedBackgroundVisibility(sharedBackgroundVisible ? .visible : .hidden)
        ToolbarSpacer(.fixed, placement: placement)
        if #available(macOS 26.1, *) {
            if highPriority {
                sharedContent.visibilityPriority(.high)
            } else {
                sharedContent.visibilityPriority(.automatic)
            }
        } else {
            sharedContent
        }
    }
}

/// Native `ToolbarSpacer` wrapper on macOS 26+ (fixed by default, `.flexible` optional), or an empty
/// toolbar group on macOS 14–15 so callers do not need availability checks at every call site.
public struct GlassToolbarSpacer: ToolbarContent {
    private let flexible: Bool
    private let placement: ToolbarItemPlacement

    public init(flexible: Bool = false, placement: ToolbarItemPlacement = .automatic) {
        self.flexible = flexible
        self.placement = placement
    }

    @ToolbarContentBuilder
    public var body: some ToolbarContent {
        if #available(macOS 26.0, *) {
            if flexible {
                ToolbarSpacer(.flexible, placement: placement)
            } else {
                ToolbarSpacer(.fixed, placement: placement)
            }
        }
    }
}
