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

/// Declarative error state with icon, message, and optional retry action.
public struct GlassErrorState: View {
    @Environment(\.glassTheme) private var theme
    private let title: String
    private let message: String?
    private let retryLabel: String
    private let onRetry: (() -> Void)?

    public init(
        title: String = "加载失败",
        message: String? = nil,
        retryLabel: String = "重试",
        onRetry: (() -> Void)? = nil
    ) {
        self.title = title
        self.message = message
        self.retryLabel = retryLabel
        self.onRetry = onRetry
    }

    public var body: some View {
        VStack(spacing: GlassSpacing.s3) {
            GlassIcon(GlassGeneratedTokens.IconKey.triangleAlert, size: 28, color: theme.colors.danger)
            Text(title)
                .font(GlassTypography.subheadline)
                .foregroundStyle(theme.colors.textPrimary)
            if let message, !message.isEmpty {
                Text(message)
                    .font(GlassTypography.callout)
                    .foregroundStyle(theme.colors.textSecondary)
                    .multilineTextAlignment(.center)
            }
            if let onRetry {
                GlassButton(retryLabel, variant: .primary, action: onRetry)
                    .padding(.top, GlassSpacing.s2)
            }
        }
        .padding(.vertical, GlassSpacing.s8)
        .frame(maxWidth: .infinity)
    }
}

/// Unified async content state for declarative data-driven screens.
public enum GlassLoadableState<Value> {
    case loading
    case empty
    case error(String)
    case ready(Value)
}

/// Declarative state switcher rendering loading, empty, error (with retry), or ready content
/// automatically with GlassDesign's default visual hierarchy.
public struct GlassLoadable<Value, Content: View>: View {
    private let state: GlassLoadableState<Value>
    private let emptyTitle: String
    private let emptyDescription: String?
    private let onRetry: (() -> Void)?
    private let content: (Value) -> Content

    public init(
        state: GlassLoadableState<Value>,
        emptyTitle: String = "暂无内容",
        emptyDescription: String? = nil,
        onRetry: (() -> Void)? = nil,
        @ViewBuilder content: @escaping (Value) -> Content
    ) {
        self.state = state
        self.emptyTitle = emptyTitle
        self.emptyDescription = emptyDescription
        self.onRetry = onRetry
        self.content = content
    }

    public var body: some View {
        switch state {
        case .loading:
            VStack {
                GlassSpinner()
            }
            .padding(.vertical, GlassSpacing.s9)
            .frame(maxWidth: .infinity)
        case .empty:
            GlassEmptyState(title: emptyTitle, description: emptyDescription)
        case let .error(message):
            GlassErrorState(message: message, onRetry: onRetry)
        case let .ready(value):
            content(value)
        }
    }
}
