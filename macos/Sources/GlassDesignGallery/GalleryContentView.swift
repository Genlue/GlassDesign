import GlassCore
import GlassDesign
import SwiftUI

struct GalleryContentView: View {
    @Environment(\.glassTheme) private var theme
    @Environment(\.glassToastCenter) private var toastCenter

    @Binding var selectedSection: GallerySection
    @Binding var inspectorPresented: Bool
    @Binding var commandPalettePresented: Bool

    @State private var columnVisibility: NavigationSplitViewVisibility = .all
    @State private var selectedInspectorTab: String = "Tokens"

    var body: some View {
        @Bindable var bindableTheme = theme

        GlassAppShell(
            title: selectedSection.title(for: theme.locale),
            columnVisibility: $columnVisibility,
            inspectorPresented: $inspectorPresented,
            sidebar: {
                List {
                    ForEach(GallerySection.Group.allCases, id: \.self) { group in
                        GlassNavSection(group.title(for: theme.locale)) {
                            ForEach(GallerySection.allCases.filter { $0.group == group }) { section in
                                Button {
                                    selectedSection = section
                                } label: {
                                    GlassNavItem(
                                        section.title(for: theme.locale),
                                        icon: section.iconKey,
                                        badge: section.badge,
                                        isSelected: selectedSection == section
                                    )
                                }
                                .buttonStyle(.plain)
                                .focusEffectDisabled()
                                .listRowBackground(Color.clear)
                                .listRowSeparator(.hidden)
                                .listRowInsets(EdgeInsets(top: 1, leading: 6, bottom: 1, trailing: 6))
                            }
                        }
                    }
                }
                .tint(theme.colors.accent)
                .safeAreaInset(edge: .bottom) {
                    VStack(spacing: GlassSpacing.s2) {
                        GlassDivider()
                        HStack {
                            Text("GlassDesign v\(GlassCoreBridge.version)")
                                .font(GlassTypography.caption)
                                .foregroundStyle(theme.colors.textTertiary)
                            Spacer()
                            Text("macOS")
                                .font(GlassTypography.caption)
                                .foregroundStyle(theme.colors.textTertiary)
                        }
                        .padding(.horizontal, GlassSpacing.s6)
                        .padding(.bottom, GlassSpacing.s4)
                    }
                }
            },
            detail: {
                ScrollView {
                    VStack(alignment: .leading, spacing: GlassSpacing.s7) {
                        sectionHeader
                        sectionBody
                    }
                    .padding(.horizontal, GlassSpacing.s9)
                    .padding(.vertical, GlassSpacing.s8)
                    .frame(maxWidth: 1020, alignment: .leading)
                }
                .background(theme.colors.surfaceWindow)
                .glassScrollEdgeStyle(.soft, for: .top)
                .overlay(alignment: .topTrailing) {
                    GlassToastHost(center: toastCenter)
                        .padding(GlassSpacing.s7)
                }
            },
            inspector: {
                GalleryInspectorView(
                    section: selectedSection,
                    selectedTab: $selectedInspectorTab
                )
            },
            toolbar: {
                ToolbarItemGroup(placement: .primaryAction) {
                    Menu {
                        ForEach(theme.accentPresets) { preset in
                            Button {
                                theme.setAccentHex(preset.hex)
                            } label: {
                                Label(
                                    preset.localizedTitle(for: theme.locale),
                                    systemImage: preset.hex == theme.accentHex ? "checkmark" : "circle.fill"
                                )
                            }
                        }
                    } label: {
                        Label(
                            localized("强调色", "Accent Color", locale: theme.locale),
                            systemImage: "paintpalette"
                        )
                    }
                    .help(localized("选择强调色", "Accent Color", locale: theme.locale))

                    Button {
                        bindableTheme.locale = (theme.locale == .zhCn) ? .en : .zhCn
                    } label: {
                        Label(
                            localized("切换语言", "Toggle Language", locale: theme.locale),
                            systemImage: "globe"
                        )
                    }
                    .help(localized("切换语言 (中 / En)", "Toggle Language (Zh / En)", locale: theme.locale))

                    Button {
                        theme.cycleThemeMode()
                    } label: {
                        Label(
                            theme.themeLabel(for: theme.themeMode),
                            systemImage: themeSystemImage(for: theme.themeMode)
                        )
                    }
                    .help(
                        GlassLocalization.format(
                            theme.strings.themeCycleFmt,
                            [
                                "cur": theme.themeLabel(for: theme.themeMode),
                                "next": theme.themeLabel(for: nextThemeMode(mode: theme.themeMode)),
                            ]
                        )
                    )

                    Button {
                        inspectorPresented.toggle()
                    } label: {
                        Label(
                            localized("检查器", "Inspector", locale: theme.locale),
                            systemImage: "sidebar.right"
                        )
                    }
                    .help(localized("显示/隐藏检查器", "Toggle Inspector", locale: theme.locale))
                }
            }
        )
    }

    private func themeSystemImage(for mode: FfiThemeMode) -> String {
        switch mode {
        case .light: return "sun.max"
        case .dark: return "moon"
        case .system: return "laptopcomputer"
        }
    }

    private var sectionHeader: some View {
        VStack(alignment: .leading, spacing: GlassSpacing.s2) {
            HStack(alignment: .firstTextBaseline, spacing: GlassSpacing.s4) {
                Text(selectedSection.title(for: theme.locale))
                    .font(GlassTypography.pageTitle)
                    .foregroundStyle(theme.colors.textPrimary)
                GlassBadge("glass-core v\(GlassCoreBridge.version)", variant: .accent)
            }
            Text(selectedSection.subtitle(for: theme.locale))
                .font(GlassTypography.body)
                .foregroundStyle(theme.colors.textSecondary)
        }
        .padding(.bottom, GlassSpacing.s3)
    }

    @ViewBuilder
    private var sectionBody: some View {
        switch selectedSection {
        case .basics:
            BasicsSectionView()
        case .forms:
            FormsSectionView()
        case .appearance:
            AppearanceSectionView()
        case .data:
            DataSectionView()
        case .navigation:
            NavigationSectionView()
        case .panels:
            PanelsSectionView()
        case .toolbars:
            ToolbarsSectionView()
        case .overlays:
            OverlaysSectionView()
        case .tuner:
            TunerSectionView()
        case .framework:
            FrameworkShowcaseSectionView(commandPalettePresented: $commandPalettePresented)
        }
    }
}

private struct GalleryInspectorView: View {
    @Environment(\.glassTheme) private var theme
    let section: GallerySection
    @Binding var selectedTab: String

    var body: some View {
        let capsuleOptics = theme.optics(for: .capsule)
        let radii = theme.radii

        GlassInspector(
            title: localized("设计检查器", "Inspector", locale: theme.locale),
            tabs: ["Tokens", "Optics"],
            selectedTab: $selectedTab
        ) {
            ScrollView {
                VStack(alignment: .leading, spacing: GlassSpacing.s6) {
                    if selectedTab == "Optics" {
                        GlassPropList(localized("胶囊表面光学参数 (FFI)", "Capsule Optics (FFI)", locale: theme.locale)) {
                            GlassPropRow("band") { Text(String(format: "%.1f", capsuleOptics.band)).font(GlassTypography.mono) }
                            GlassPropRow("amount") { Text(String(format: "%.1f", capsuleOptics.amount)).font(GlassTypography.mono) }
                            GlassPropRow("dispersion") { Text(String(format: "%.2f", capsuleOptics.dispersion)).font(GlassTypography.mono) }
                            GlassPropRow("vibrancy") { Text(String(format: "%.2f", capsuleOptics.vibrancy)).font(GlassTypography.mono) }
                            GlassPropRow("coating") { Text(String(format: "%.2f", capsuleOptics.coating)).font(GlassTypography.mono) }
                            GlassPropRow("cornerK") { Text(String(format: "%.2f", capsuleOptics.cornerK)).font(GlassTypography.mono) }
                            GlassPropRow("dispScale") {
                                Text(String(format: "%.1f", GlassOpticsEngine.displacementScale(for: capsuleOptics)))
                                    .font(GlassTypography.mono)
                            }
                        }
                    } else {
                        GlassPropList(localized("当前页面与主题", "Context & Theme", locale: theme.locale)) {
                            GlassPropRow(localized("页面", "Section", locale: theme.locale)) {
                                Text(section.title(for: theme.locale))
                            }
                            GlassPropRow(localized("主题模式", "Theme", locale: theme.locale)) {
                                Text(theme.themeLabel(for: theme.themeMode))
                            }
                            GlassPropRow(localized("强调色", "Accent", locale: theme.locale)) {
                                HStack(spacing: GlassSpacing.s2) {
                                    Circle()
                                        .fill(theme.colors.accent)
                                        .frame(width: 10, height: 10)
                                    Text(theme.accentHex)
                                        .font(GlassTypography.mono)
                                }
                            }
                            GlassPropRow(localized("圆角轨迹", "Corner Track", locale: theme.locale)) {
                                Text(theme.cornerSmooth ? "Smooth (K=\(String(format: "%.2f", radii.cornerK)))" : "Round (K=1.00)")
                                    .font(GlassTypography.mono)
                            }
                            GlassPropRow("FFI Icons") {
                                Text("\(GlassIconRegistry.builtinCount) + \(GlassIconRegistry.allMediaKeys.count)")
                                    .font(GlassTypography.mono)
                            }
                        }
                    }
                }
                .padding(.vertical, GlassSpacing.s2)
            }
        }
    }
}
