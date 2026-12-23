import GlassCore
import GlassDesign
import SwiftUI

/// Interactive dogfood page for the declarative SwiftUI framework skeleton and Liquid Glass features.
struct FrameworkShowcaseSectionView: View {
    @Environment(\.glassTheme) private var theme
    @Binding var commandPalettePresented: Bool

    @State private var tabSelection: String = "overview"
    @State private var minimizedTabBar: Bool = false
    @State private var navPath: [GlassNavEntry] = []
    @State private var loadableIndex: Int = 3
    @State private var capsuleExpanded: Bool = false
    @State private var legacyCapsuleExpanded: Bool = false
    @State private var nativeButtonTaps: Int = 0

    private let tabItems: [GlassTabBarItem] = [
        GlassTabBarItem(id: "overview", label: "Overview", systemImage: "square.grid.2x2"),
        GlassTabBarItem(id: "compose", label: "Compose", icon: GlassGeneratedTokens.IconKey.squarePen),
        GlassTabBarItem(id: "pulse", label: "Pulse", systemImage: "waveform.path.ecg"),
    ]

    private var isZh: Bool { theme.locale == .zhCn }

    private var loadableState: GlassLoadableState<String> {
        switch loadableIndex {
        case 0: return .loading
        case 1: return .empty
        case 2: return .error(isZh ? "示例网络请求失败，可点击重试。" : "Sample network request failed; retry to recover.")
        default: return .ready(isZh ? "数据已就绪：原生容器、语义色与令牌间距全部生效。" : "Ready: native containers, semantic colors, and spacing tokens are active.")
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: GlassSpacing.s7) {
            tabBarGroup
            navigationGroup
            nativeGlassAndCapsuleGroup
            concentricAndUnionGroup
            loadableGroup
            GlassRuntimeResourcesSetting()
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var tabBarGroup: some View {
        GlassSettingsGroup(
            title: isZh ? "GlassTabBar 液态滑移与键盘导航" : "GlassTabBar Liquid Morph & Keyboard Navigation",
            description: isZh
                ? "26+ 选中胶囊为真实玻璃面并绑定 glassEffectID，支持左右方向键切换与最小化。"
                : "On macOS 26+ the selection pill is native Liquid Glass bound to glassEffectID; use ←/→ keys after focusing."
        ) {
            VStack(alignment: .leading, spacing: GlassSpacing.s4) {
                GlassTabBar(
                    items: tabItems,
                    selectedID: $tabSelection,
                    minimized: minimizedTabBar,
                    prominentSystemImage: "plus",
                    prominentLabel: "New Item",
                    onProminentClick: { tabSelection = "pulse" }
                )
                HStack(spacing: GlassSpacing.s4) {
                    Toggle(isZh ? "最小化标签栏" : "Minimize tab bar", isOn: $minimizedTabBar)
                        .toggleStyle(.switch)
                    Spacer()
                    Text(isZh ? "当前选中: \(tabSelection)" : "Selected: \(tabSelection)")
                        .font(GlassTypography.caption)
                        .foregroundStyle(theme.colors.textSecondary)
                }
            }
            // Custom non-native floating bar supplement: GlassScrollEdgeVeil sits beneath custom bars
            // only (native NavigationStack / TabView chrome already uses native scrollEdgeEffectStyle).
            ZStack(alignment: .top) {
                Color.clear.frame(height: 52)
                GlassScrollEdgeVeil(style: .soft, position: .top, height: 36)
            }
            .accessibilityHidden(true)
        }
    }

    private var navigationGroup: some View {
        GlassSettingsGroup(
            title: isZh ? "原生 NavigationStack 路径导航" : "Native NavigationStack Path Navigation",
            description: isZh
                ? "直接封装 SwiftUI NavigationStack(path:)，系统本地化返回按钮与推入转场自动生效。"
                : "Wraps SwiftUI NavigationStack(path:) directly, providing localized back buttons and push/pop transitions."
        ) {
            VStack(alignment: .leading, spacing: GlassSpacing.s4) {
                HStack(spacing: GlassSpacing.s4) {
                    GlassButton(
                        isZh ? "推入详情页" : "Push Detail",
                        variant: .glass,
                        action: pushNextDetail
                    )
                    GlassButton(isZh ? "弹出全部" : "Pop to Root", variant: .plain) {
                        navPath.removeAll()
                    }
                    .disabled(navPath.isEmpty)
                    Spacer()
                    Text(isZh ? "栈深度: \(navPath.count)" : "Depth: \(navPath.count)")
                        .font(GlassTypography.caption)
                        .foregroundStyle(theme.colors.textSecondary)
                }

                GlassNavigationStack(
                    rootTitle: isZh ? "框架首页" : "Framework Root",
                    path: $navPath,
                    content: {
                        VStack(alignment: .leading, spacing: GlassSpacing.s4) {
                            Text(isZh ? "根页面内容：可通过按钮或下方原生 NavigationLink 推入。" : "Root content: push via the button above or the native NavigationLink below.")
                                .font(GlassTypography.body)
                                .foregroundStyle(theme.colors.textSecondary)
                            NavigationLink(value: GlassNavEntry(id: "linked", title: isZh ? "链接详情" : "Linked Detail")) {
                                Label(
                                    isZh ? "通过原生 NavigationLink 推入" : "Push via native NavigationLink",
                                    systemImage: "arrow.right.circle"
                                )
                            }
                            Spacer()
                        }
                        .padding(GlassSpacing.s4)
                    },
                    destination: { entry in
                        FrameworkDestinationCard(entry: entry)
                    }
                )
                .frame(height: 230)
                .clipShape(RoundedRectangle(cornerRadius: theme.radii.md, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: theme.radii.md, style: .continuous)
                        .strokeBorder(theme.colors.lineSoft, lineWidth: GlassMetrics.hairline)
                )
            }
        }
    }

    private var nativeGlassAndCapsuleGroup: some View {
        GlassSettingsGroup(
            title: isZh ? "原生玻璃按钮、命令面板与双签名胶囊" : "Native Glass Buttons, Command Palette & Capsules",
            description: isZh
                ? "26+ `.primary` 走 .glassProminent，`.glass` 走 .glass；命令面板通过原生 .sheet 呈现。"
                : "On macOS 26+ `.primary` maps to .glassProminent and `.glass` to .glass; command palette presents via native .sheet."
        ) {
            VStack(alignment: .leading, spacing: GlassSpacing.s4) {
                HStack(spacing: GlassSpacing.s4) {
                    GlassButton(isZh ? "主要玻璃" : "Glass Prominent", icon: GlassGeneratedTokens.IconKey.sparkles, variant: .primary) {
                        nativeButtonTaps += 1
                    }
                    GlassButton(isZh ? "普通玻璃" : "Glass Button", systemImage: "wand.and.stars", variant: .glass) {
                        nativeButtonTaps += 1
                    }
                    Button(isZh ? "声明式玻璃" : "Plain .glassButtonStyle") {
                        nativeButtonTaps += 1
                    }
                    .glassButtonStyle()
                    Button(isZh ? "声明式重点" : "Prominent .glassButtonStyle") {
                        nativeButtonTaps += 1
                    }
                    .glassButtonStyle(prominent: true)
                    GlassButton(isZh ? "打开命令面板 (⌘K)" : "Open Palette (⌘K)", systemImage: "command", variant: .default) {
                        commandPalettePresented = true
                    }
                    Spacer()
                    Text("\(nativeButtonTaps)")
                        .font(GlassTypography.mono)
                        .foregroundStyle(theme.colors.textSecondary)
                }

                HStack(spacing: GlassSpacing.s6) {
                    GlassCollapsibleCapsule(
                        isExpanded: $capsuleExpanded,
                        expandedMinWidth: 180,
                        collapsed: {
                            GlassIcon(GlassGeneratedTokens.IconKey.search, size: 15)
                        },
                        expanded: {
                            Text(isZh ? "新版槽位胶囊 · Esc 收起" : "Slot capsule · Esc to collapse")
                                .font(GlassTypography.callout)
                        }
                    )
                    GlassCollapsibleCapsule(
                        isExpanded: $legacyCapsuleExpanded,
                        expandedMaxWidth: 260,
                        tint: theme.colors.accent,
                        onExpand: { nativeButtonTaps += 1 },
                        icon: {
                            Image(systemName: "magnifyingglass")
                        },
                        expandedContent: {
                            Text(isZh ? "旧版 icon 签名兼容" : "Legacy icon signature")
                                .font(GlassTypography.callout)
                        }
                    )
                    Spacer()
                }
            }
        }
    }

    private var concentricAndUnionGroup: some View {
        GlassSettingsGroup(
            title: isZh ? "同心圆角、玻璃联合与背景延展" : "Concentric Corners, Glass Union & Background Extension",
            description: isZh
                ? "containerShape + ConcentricRectangle 自动对齐容器曲率；glassUnion 无需手写 Namespace。"
                : "containerShape + ConcentricRectangle aligns curvature automatically; glassUnion needs no manual Namespace."
        ) {
            VStack(alignment: .leading, spacing: GlassSpacing.s4) {
                concentricDemoBox
                GlassEffectGroup(spacing: 14) {
                    HStack(spacing: 10) {
                        Text("Merge A")
                            .padding(.horizontal, GlassSpacing.s5)
                            .padding(.vertical, GlassSpacing.s3)
                            .glassSurface(.capsule, in: Capsule(), interactive: true)
                            .glassUnion(id: "showcase-union")
                        Text("Merge B")
                            .padding(.horizontal, GlassSpacing.s5)
                            .padding(.vertical, GlassSpacing.s3)
                            .glassSurface(.capsule, in: Capsule(), interactive: true)
                            .glassUnion(id: "showcase-union")
                    }
                }
                LinearGradient(
                    colors: [theme.colors.accent.opacity(0.45), theme.colors.accentSoft],
                    startPoint: .leading,
                    endPoint: .trailing
                )
                .frame(height: 56)
                .clipShape(RoundedRectangle(cornerRadius: theme.radii.md, style: .continuous))
                .glassBackgroundExtension()
            }
        }
    }

    @ViewBuilder
    private var concentricDemoBox: some View {
        if #available(macOS 26.0, *) {
            concentricInner
                .containerShape(RoundedRectangle(cornerRadius: theme.radii.lg, style: .continuous))
        } else {
            concentricInner
        }
    }

    private var concentricInner: some View {
        RoundedRectangle(cornerRadius: theme.radii.lg, style: .continuous)
            .fill(theme.colors.surfaceCard)
            .frame(height: 116)
            .overlay {
                GlassConcentricBackground(
                    fill: theme.colors.accent.opacity(0.2),
                    fallbackCornerRadius: theme.radii.md
                )
                .padding(GlassSpacing.s5)
            }
            .overlay {
                HStack(spacing: GlassSpacing.s4) {
                    GlassConcentricShape(outerRadius: 16, isCircle: true)
                        .fill(theme.colors.accent)
                        .frame(width: 24, height: 24)
                    Text("ConcentricRectangle · containerShape")
                        .font(GlassTypography.bodyMedium)
                        .foregroundStyle(theme.colors.textPrimary)
                }
            }
    }

    private var loadableGroup: some View {
        GlassSettingsGroup(
            title: isZh ? "GlassLoadable 四态切换" : "GlassLoadable Four-State Switcher",
            description: isZh
                ? "同一数据源在 loading / empty / error / ready 之间切换并带原生玻璃重试动作。"
                : "Switch between loading, empty, error, and ready states with native retry action."
        ) {
            VStack(alignment: .leading, spacing: GlassSpacing.s4) {
                Picker("Loadable State", selection: $loadableIndex) {
                    Text("Loading").tag(0)
                    Text("Empty").tag(1)
                    Text("Error").tag(2)
                    Text("Ready").tag(3)
                }
                .pickerStyle(.segmented)

                GlassLoadable(
                    state: loadableState,
                    onRetry: { loadableIndex = 0 }
                ) { value in
                    GlassSurfaceCardBox(text: value)
                }
            }
        }
    }

    private func pushNextDetail() {
        let next = navPath.count + 1
        navPath.append(GlassNavEntry(id: "detail-\(next)", title: "\(isZh ? "详情" : "Detail") \(next)"))
    }
}

private struct GlassSurfaceCardBox: View {
    let text: String

    var body: some View {
        Text(text)
            .font(GlassTypography.body)
            .padding(GlassSpacing.s5)
            .frame(maxWidth: .infinity, alignment: .leading)
            .glassSurface(.panel, cornerRadius: 14)
    }
}

private struct FrameworkDestinationCard: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.glassTheme) private var theme
    let entry: GlassNavEntry

    var body: some View {
        VStack(alignment: .leading, spacing: GlassSpacing.s4) {
            Text(entry.title)
                .font(GlassTypography.title)
            Text("GlassNavEntry(id: \"\(entry.id)\")")
                .font(GlassTypography.mono)
                .foregroundStyle(theme.colors.textSecondary)
            GlassButton("Dismiss / Back", variant: .glass) {
                dismiss()
            }
            Spacer()
        }
        .padding(GlassSpacing.s5)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .navigationTitle(entry.title)
        .toolbar {
            GlassToolbarGroup(placement: .primaryAction, highPriority: true) {
                ToolbarItem(placement: .primaryAction) {
                    Button(isZhDestination ? "固定" : "Pin") {}
                }
                ToolbarItem(placement: .primaryAction) {
                    Button(isZhDestination ? "分享" : "Share") {}
                }
            }
            GlassToolbarSpacer(placement: .primaryAction)
        }
    }

    private var isZhDestination: Bool {
        theme.locale == .zhCn
    }
}
