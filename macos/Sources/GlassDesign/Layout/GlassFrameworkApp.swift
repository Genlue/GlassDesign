import GlassCore
import SwiftUI

/// High-level declarative Framework root for macOS apps.
///
/// Unites `GlassTheme`, `GlassResourceManager`, and `GlassAppShell` so developers declare
/// title, sidebar, detail, and toolbar content in one call without boilerplate.
public struct GlassFrameworkApp<Sidebar: View, Detail: View, ToolbarItems: ToolbarContent>: View {
    private let theme: GlassTheme
    private let resources: GlassResourceManager
    private let title: String
    @Binding private var columnVisibility: NavigationSplitViewVisibility
    private let sidebar: Sidebar
    private let detail: Detail
    private let toolbarContent: ToolbarItems

    public init(
        title: String,
        theme: GlassTheme = GlassTheme(),
        resources: GlassResourceManager = GlassResourceManager(),
        columnVisibility: Binding<NavigationSplitViewVisibility> = .constant(.all),
        @ViewBuilder sidebar: () -> Sidebar,
        @ViewBuilder detail: () -> Detail,
        @ToolbarContentBuilder toolbar: () -> ToolbarItems
    ) {
        self.title = title
        self.theme = theme
        self.resources = resources
        self._columnVisibility = columnVisibility
        self.sidebar = sidebar()
        self.detail = detail()
        self.toolbarContent = toolbar()
    }

    public var body: some View {
        GlassThemeRoot(theme: theme) {
            GlassAppShell(
                title: title,
                columnVisibility: $columnVisibility,
                sidebar: { sidebar },
                detail: { detail },
                toolbar: { toolbarContent }
            )
            .environment(\.glassResources, resources)
        }
    }
}

/// Declarative Edge-to-Edge content screen with balanced spacing and optional header.
public struct GlassScreen<Content: View>: View {
    @Environment(\.glassTheme) private var theme
    private let heading: String?
    private let description: String?
    private let content: Content

    public init(
        heading: String? = nil,
        description: String? = nil,
        @ViewBuilder content: () -> Content
    ) {
        self.heading = heading
        self.description = description
        self.content = content()
    }

    public var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: GlassSpacing.s6) {
                if heading != nil || description != nil {
                    VStack(alignment: .leading, spacing: GlassSpacing.s2) {
                        if let heading {
                            Text(heading)
                                .font(.title2.weight(.semibold))
                                .foregroundStyle(theme.colors.textPrimary)
                        }
                        if let description {
                            Text(description)
                                .font(.subheadline)
                                .foregroundStyle(theme.colors.textSecondary)
                        }
                    }
                }
                content
            }
            .padding(GlassSpacing.s7)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .glassScrollEdgeStyle(.automatic, for: .top)
    }
}
