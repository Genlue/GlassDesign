import GlassCore
import SwiftUI

/// Golden Gate primary window composition:
/// `[ full-height source-list sidebar ] | [ primary content ] | [ optional trailing inspector ]`
///
/// Uses native `NavigationSplitView`, `.listStyle(.sidebar)`, `.toolbar`, and `.inspector`
/// without any artificial rounded inner window shell.
public struct GlassAppShell<Sidebar: View, Detail: View, InspectorContent: View, ToolbarItems: ToolbarContent>: View {
    @Environment(\.glassTheme) private var theme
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
        self.init(
            title: title,
            columnVisibility: columnVisibility,
            inspectorPresented: inspectorPresented,
            sidebarWidth: sidebarWidth,
            inspectorWidth: inspectorWidth,
            sidebarContent: sidebar(),
            detailContent: detail(),
            inspectorContent: inspector(),
            toolbarValue: toolbar()
        )
    }

    /// Value-based initializer that bypasses `@ToolbarContentBuilder` single-expression
    /// opaque wrapping (`some ToolbarContent`), which otherwise cannot satisfy a concrete
    /// `ToolbarItems == GlassEmptyToolbarContent` constraint.
    init(
        title: String,
        columnVisibility: Binding<NavigationSplitViewVisibility>,
        inspectorPresented: Binding<Bool>,
        sidebarWidth: CGFloat,
        inspectorWidth: CGFloat,
        sidebarContent: Sidebar,
        detailContent: Detail,
        inspectorContent: InspectorContent,
        toolbarValue: ToolbarItems
    ) {
        self.title = title
        self._columnVisibility = columnVisibility
        self._inspectorPresented = inspectorPresented
        self.sidebarWidth = sidebarWidth
        self.inspectorWidth = inspectorWidth
        self.sidebar = sidebarContent
        self.detail = detailContent
        self.inspector = inspectorContent
        self.toolbarContent = toolbarValue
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
                .tint(theme.colors.accent)
                .inspector(isPresented: $inspectorPresented) {
                    inspector
                        .inspectorColumnWidth(min: 240, ideal: inspectorWidth, max: 360)
                }
        } else {
            baseSplit
                .tint(theme.colors.accent)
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
            inspectorPresented: .constant(false),
            sidebarWidth: sidebarWidth,
            inspectorWidth: 280,
            sidebarContent: sidebar(),
            detailContent: detail(),
            inspectorContent: EmptyView(),
            toolbarValue: GlassEmptyToolbarContent()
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
        isSelected ? theme.colors.textOnAccent : theme.colors.textSecondary
    }

    private var labelColor: Color {
        isSelected ? theme.colors.textOnAccent : theme.colors.textPrimary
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
                .foregroundStyle(labelColor)
                .lineLimit(1)

            Spacer(minLength: GlassSpacing.s2)

            if let badge, !badge.isEmpty {
                Text(badge)
                    .font(GlassTypography.caption)
                    .fontWeight(.semibold)
                    .foregroundStyle(isSelected ? theme.colors.textOnAccent : theme.colors.textSecondary)
                    .padding(.horizontal, GlassSpacing.s3)
                    .padding(.vertical, 1)
                    .background(
                        isSelected ? Color.white.opacity(0.24) : theme.colors.surfaceWell,
                        in: Capsule()
                    )
            }
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 6)
        .background(
            Capsule()
                .fill(isSelected ? theme.colors.accent.opacity(0.92) : Color.clear)
        )
        .contentShape(Capsule())
        .listRowBackground(Color.clear)
        .accessibilityLabel(badge.map { "\(title), \($0)" } ?? title)
    }
}

/// Declarative toolbar grouping helper that uses native `ToolbarSpacer(.fixed)` and shared Liquid Glass
/// background visibility on macOS 26+ so adjacent items fuse into one system-managed glass group without
/// custom toolbar background overlays. `highPriority` additionally maps to native
/// `ToolbarContent.visibilityPriority` when compiling against a macOS 27+ SDK that provides the symbol;
/// on macOS 26.x SDK builds the parameter is preserved for source compatibility without emitting an
/// unavailable selector.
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

#if GLASS_SDK_HAS_VISIBILITY_PRIORITY
    @available(macOS 26.0, *)
    @ToolbarContentBuilder
    private var groupBody: some ToolbarContent {
        let sharedContent = content.sharedBackgroundVisibility(sharedBackgroundVisible ? .visible : .hidden)
        ToolbarSpacer(.fixed, placement: placement)
        if #available(macOS 27.0, *) {
            if highPriority {
                sharedContent.visibilityPriority(.high)
            } else {
                sharedContent.visibilityPriority(.automatic)
            }
        } else {
            sharedContent
        }
    }
#else
    @available(macOS 26.0, *)
    @ToolbarContentBuilder
    private var groupBody: some ToolbarContent {
        content.sharedBackgroundVisibility(sharedBackgroundVisible ? .visible : .hidden)
        ToolbarSpacer(.fixed, placement: placement)
    }
#endif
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
