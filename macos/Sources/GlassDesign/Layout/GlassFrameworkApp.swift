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

/// Declarative grouped settings section eliminating layout boilerplate on macOS.
public struct GlassSettingsGroup<Content: View>: View {
    @Environment(\.glassTheme) private var theme
    private let title: String
    private let description: String?
    private let content: Content

    public init(
        title: String,
        description: String? = nil,
        @ViewBuilder content: () -> Content
    ) {
        self.title = title
        self.description = description
        self.content = content()
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: GlassSpacing.s3) {
            VStack(alignment: .leading, spacing: GlassSpacing.s1) {
                Text(title)
                    .font(.headline)
                    .foregroundStyle(theme.colors.textPrimary)
                if let description {
                    Text(description)
                        .font(.caption)
                        .foregroundStyle(theme.colors.textSecondary)
                }
            }
            VStack(alignment: .leading, spacing: GlassSpacing.s3) {
                content
            }
            .padding(GlassSpacing.s6)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                RoundedRectangle(cornerRadius: theme.radii.md, style: .continuous)
                    .fill(theme.colors.surfaceCard)
            )
        }
    }
}

/// Ready-to-drop-in Settings control for managing Runtime Resources consent, channel, and rollback.
public struct GlassRuntimeResourcesSetting: View {
    @Environment(\.glassResources) private var resources
    @Environment(\.glassTheme) private var theme

    public init() {}

    public var body: some View {
        GlassSettingsGroup(
            title: "Runtime Resources",
            description: "Control verified visual token, optics, and icon updates independently of SDK builds."
        ) {
            HStack {
                Text("Status")
                    .foregroundStyle(theme.colors.textPrimary)
                Spacer()
                if let version = resources.activeVersion {
                    Text("Runtime v\(version)")
                        .font(.caption.weight(.medium))
                        .foregroundStyle(theme.colors.accent)
                    Button("Rollback") {
                        resources.rollback()
                        theme.applyRuntimeBundle(resources.activeBundle)
                    }
                    .buttonStyle(.bordered)
                } else {
                    Text("SDK Embedded v\(resources.sdkVersion)")
                        .font(.caption)
                        .foregroundStyle(theme.colors.textSecondary)
                }
            }

            Picker("Update Policy", selection: Binding(
                get: { resources.consent },
                set: { resources.consent = $0 }
            )) {
                Text("Embedded Offline Only").tag(GlassResourceConsent.disabled)
                Text("Notify When Compatible").tag(GlassResourceConsent.notifyOnly)
                Text("Auto-Apply Verified").tag(GlassResourceConsent.autoApplyCompatible)
            }

            Picker("Release Channel", selection: Binding(
                get: { resources.channel },
                set: { resources.channel = $0 }
            )) {
                Text("Stable").tag(GlassRolloutChannel.stable)
                Text("Beta").tag(GlassRolloutChannel.beta)
                Text("Canary").tag(GlassRolloutChannel.canary)
            }
        }
    }
}
