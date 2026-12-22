import GlassCore
import SwiftUI

/// High-level declarative Framework root for macOS apps.
///
/// Unites `GlassTheme`, `GlassResourceManager`, and `GlassAppShell` so developers declare
/// title, sidebar, detail, and toolbar content in one call without boilerplate.
/// Uses `@State`-backed owned instances when `theme` or `resources` is omitted so SwiftUI
/// view re-evaluations never recreate `@Observable` state in `init`.
public struct GlassFrameworkApp<Sidebar: View, Detail: View, ToolbarItems: ToolbarContent>: View {
    private let externalTheme: GlassTheme?
    private let externalResources: GlassResourceManager?
    @State private var ownedTheme: GlassTheme
    @State private var ownedResources: GlassResourceManager
    private let title: String
    @Binding private var columnVisibility: NavigationSplitViewVisibility
    private let sidebar: Sidebar
    private let detail: Detail
    private let toolbarContent: ToolbarItems

    public init(
        title: String,
        theme: GlassTheme? = nil,
        resources: GlassResourceManager? = nil,
        columnVisibility: Binding<NavigationSplitViewVisibility> = .constant(.all),
        @ViewBuilder sidebar: () -> Sidebar,
        @ViewBuilder detail: () -> Detail,
        @ToolbarContentBuilder toolbar: () -> ToolbarItems
    ) {
        self.title = title
        self.externalTheme = theme
        self.externalResources = resources
        self._ownedTheme = State(initialValue: theme ?? GlassTheme())
        self._ownedResources = State(initialValue: resources ?? GlassResourceManager())
        self._columnVisibility = columnVisibility
        self.sidebar = sidebar()
        self.detail = detail()
        self.toolbarContent = toolbar()
    }

    private var activeTheme: GlassTheme { externalTheme ?? ownedTheme }
    private var activeResources: GlassResourceManager { externalResources ?? ownedResources }

    public var body: some View {
        let theme = activeTheme
        let resources = activeResources
        let syncKey = "\(ObjectIdentifier(theme))-\(ObjectIdentifier(resources))-\(resources.revision)"
        GlassThemeRoot(theme: theme) {
            GlassAppShell(
                title: title,
                columnVisibility: $columnVisibility,
                sidebar: { sidebar },
                detail: { detail },
                toolbar: { toolbarContent }
            )
            .environment(\.glassResources, resources)
            .onChange(of: syncKey, initial: true) { _, _ in
                theme.applyRuntimeBundle(resources.activeBundle)
            }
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

    private var isZh: Bool { theme.locale == .zhCn }

    public var body: some View {
        GlassSettingsGroup(
            title: isZh ? "运行时资源更新" : "Runtime Resources",
            description: isZh
                ? "独立于 SDK 版本安全热更新视觉令牌、光学参数与自定义图标。"
                : "Control verified visual token, optics, and icon updates independently of SDK builds."
        ) {
            HStack {
                Text(isZh ? "当前状态" : "Status")
                    .foregroundStyle(theme.colors.textPrimary)
                Spacer()
                if let version = resources.activeVersion {
                    Text(isZh ? "运行时 v\(version)" : "Runtime v\(version)")
                        .font(.caption.weight(.medium))
                        .foregroundStyle(theme.colors.accent)
                    Button(isZh ? "回滚" : "Rollback") {
                        resources.rollback()
                        theme.applyRuntimeBundle(resources.activeBundle)
                    }
                    .buttonStyle(.bordered)
                } else {
                    Text(isZh ? "SDK 内置 v\(resources.sdkVersion)" : "SDK Embedded v\(resources.sdkVersion)")
                        .font(.caption)
                        .foregroundStyle(theme.colors.textSecondary)
                }
            }

            Picker(isZh ? "更新策略" : "Update Policy", selection: Binding(
                get: { resources.consent },
                set: { resources.consent = $0 }
            )) {
                Text(isZh ? "仅使用内置离线资源" : "Embedded Offline Only").tag(GlassResourceConsent.disabled)
                Text(isZh ? "兼容更新时通知" : "Notify When Compatible").tag(GlassResourceConsent.notifyOnly)
                Text(isZh ? "自动应用已签名更新" : "Auto-Apply Verified").tag(GlassResourceConsent.autoApplyCompatible)
            }

            Picker(isZh ? "发布通道" : "Release Channel", selection: Binding(
                get: { resources.channel },
                set: { resources.channel = $0 }
            )) {
                Text(isZh ? "稳定版 (Stable)" : "Stable").tag(GlassRolloutChannel.stable)
                Text(isZh ? "测试版 (Beta)" : "Beta").tag(GlassRolloutChannel.beta)
                Text(isZh ? "尝鲜版 (Canary)" : "Canary").tag(GlassRolloutChannel.canary)
            }
        }
    }
}

/// Declarative error state with icon, message, and optional retry action.
public struct GlassErrorState: View {
    @Environment(\.glassTheme) private var theme
    private let title: String?
    private let message: String?
    private let retryLabel: String?
    private let onRetry: (() -> Void)?

    public init(
        title: String? = nil,
        message: String? = nil,
        retryLabel: String? = nil,
        onRetry: (() -> Void)? = nil
    ) {
        self.title = title
        self.message = message
        self.retryLabel = retryLabel
        self.onRetry = onRetry
    }

    private var resolvedTitle: String {
        if let title { return title }
        return theme.locale == .zhCn ? "加载失败" : "Failed to load"
    }

    private var resolvedRetryLabel: String {
        if let retryLabel { return retryLabel }
        return theme.locale == .zhCn ? "重试" : "Retry"
    }

    public var body: some View {
        VStack(spacing: GlassSpacing.s3) {
            GlassIcon(GlassGeneratedTokens.IconKey.triangleAlert, size: 28, color: theme.colors.danger)
            Text(resolvedTitle)
                .font(GlassTypography.subheadline)
                .foregroundStyle(theme.colors.textPrimary)
            if let message, !message.isEmpty {
                Text(message)
                    .font(GlassTypography.callout)
                    .foregroundStyle(theme.colors.textSecondary)
                    .multilineTextAlignment(.center)
            }
            if let onRetry {
                GlassButton(resolvedRetryLabel, variant: .primary, action: onRetry)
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
    @Environment(\.glassTheme) private var theme
    private let state: GlassLoadableState<Value>
    private let emptyTitle: String?
    private let emptyDescription: String?
    private let onRetry: (() -> Void)?
    private let content: (Value) -> Content

    public init(
        state: GlassLoadableState<Value>,
        emptyTitle: String? = nil,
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
            GlassEmptyState(
                title: emptyTitle ?? (theme.locale == .zhCn ? "暂无内容" : "No content"),
                description: emptyDescription
            )
        case let .error(message):
            GlassErrorState(message: message, onRetry: onRetry)
        case let .ready(value):
            content(value)
        }
    }
}
