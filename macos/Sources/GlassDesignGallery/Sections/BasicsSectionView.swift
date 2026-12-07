import GlassCore
import GlassDesign
import SwiftUI

struct BasicsSectionView: View {
    @Environment(\.glassTheme) private var theme
    @Environment(\.glassToastCenter) private var toastCenter

    @State private var toggleOn: Bool = true
    @State private var checkboxOn: Bool = true
    @State private var activeChip: String = "macOS 27"
    @State private var disclosureExpanded: Bool = true
    @State private var iconFilter: String = ""

    private let chips = ["macOS 27", "Windows 11", "Android 15", "UniFFI"]

    var body: some View {
        let locale = theme.locale

        VStack(alignment: .leading, spacing: GlassSpacing.s8) {
            GlassSection(
                localized("按钮与尺寸", "Buttons & Sizes", locale: locale),
                subtitle: localized("默认采用原生克制填充，仅在胶囊/工具浮层使用 .glass 材质。", "Solid/tonal inside content regions; .glass reserved for capsule & chrome utilities.", locale: locale)
            ) {
                VStack(alignment: .leading, spacing: GlassSpacing.s5) {
                    HStack(spacing: GlassSpacing.s3) {
                        GlassButton(localized("主要", "Primary", locale: locale), icon: GlassGeneratedTokens.IconKey.sparkles, variant: .primary) {
                            toastCenter.show(localized("触发主要动作", "Primary action triggered", locale: locale), tone: .info)
                        }
                        GlassButton(localized("色调", "Tonal", locale: locale), variant: .tonal) {}
                        GlassButton(localized("默认", "Default", locale: locale), variant: .default) {}
                        GlassButton(localized("纯文本", "Plain", locale: locale), variant: .plain) {}
                        GlassButton(localized("危险", "Danger", locale: locale), icon: GlassGeneratedTokens.IconKey.trash, variant: .danger) {
                            toastCenter.show(localized("已记录危险确认", "Destructive action previewed", locale: locale), tone: .warning)
                        }
                        GlassButton(localized("液态玻璃", "Liquid Glass", locale: locale), icon: GlassGeneratedTokens.IconKey.layers, variant: .glass) {}
                    }

                    HStack(spacing: GlassSpacing.s3) {
                        GlassButton("SM (24pt)", size: .sm) {}
                        GlassButton("MD (28pt)", size: .md) {}
                        GlassButton("LG (32pt)", size: .lg) {}
                        Spacer()
                        GlassIconButton(icon: GlassGeneratedTokens.IconKey.search, label: "Search", variant: .default) {}
                        GlassIconButton(icon: GlassGeneratedTokens.IconKey.sliders, label: "Filter", variant: .tonal) {}
                        GlassIconButton(icon: GlassGeneratedTokens.IconKey.star, label: "Star", variant: .glass) {}
                        GlassIconButton(icon: GlassGeneratedTokens.IconKey.moreVertical, label: "More", variant: .plain) {}
                    }
                }
            }

            GlassSection(localized("开关、徽章、芯片与头像", "Switches, Badges, Chips & Avatars", locale: locale)) {
                VStack(alignment: .leading, spacing: GlassSpacing.s5) {
                    HStack(spacing: GlassSpacing.s7) {
                        GlassToggleSwitch(localized("实时光学合成", "Live Optical Synthesis", locale: locale), isOn: $toggleOn)
                        GlassCheckbox(localized("启用无障碍对比度跟随", "Follow Contrast Setting", locale: locale), isChecked: $checkboxOn)
                    }

                    HStack(spacing: GlassSpacing.s3) {
                        GlassBadge("Default")
                        GlassBadge("Accent", variant: .accent)
                        GlassBadge("Success", variant: .success)
                        GlassBadge("Warning", variant: .warning)
                        GlassBadge("Danger", variant: .danger)
                    }

                    HStack(spacing: GlassSpacing.s3) {
                        ForEach(chips, id: \.self) { label in
                            GlassChip(label, icon: GlassGeneratedTokens.IconKey.check, selected: activeChip == label, onTap: {
                                activeChip = label
                            })
                        }
                    }

                    HStack(spacing: GlassSpacing.s5) {
                        GlassAvatar(name: "Ada Lovelace", size: .sm, status: .online)
                        GlassAvatar(name: "Alan Kay", size: .md, status: .busy)
                        GlassAvatar(name: "Linus Torvalds", size: .lg, status: .away, square: true)
                    }
                }
            }

            GlassSection(localized("折叠面板与矢量图标目录", "Disclosure & Rust FFI Vector Icons", locale: locale)) {
                VStack(alignment: .leading, spacing: GlassSpacing.s5) {
                    GlassDisclosure(
                        localized("单一真理源 SVG 图标引擎", "Single-Source Rust SVG Icon Engine", locale: locale),
                        hint: "\(GlassIconRegistry.builtinCount) icons",
                        isExpanded: $disclosureExpanded
                    ) {
                        VStack(alignment: .leading, spacing: GlassSpacing.s4) {
                            GlassSearchField(
                                text: $iconFilter,
                                placeholder: localized("筛选 Rust 内置图标...", "Filter built-in icons...", locale: locale),
                                width: 260
                            )

                            let filtered = GlassIconRegistry.allBuiltinKeys.filter {
                                iconFilter.trimmingCharacters(in: .whitespaces).isEmpty || $0.localizedCaseInsensitiveContains(iconFilter)
                            }
                            let columns = [GridItem(.adaptive(minimum: 112), spacing: GlassSpacing.s3)]
                            LazyVGrid(columns: columns, spacing: GlassSpacing.s3) {
                                ForEach(Array(filtered.prefix(24)), id: \.self) { key in
                                    HStack(spacing: GlassSpacing.s3) {
                                        GlassIcon(key, size: 16, color: theme.colors.accent)
                                        Text(key)
                                            .font(GlassTypography.caption)
                                            .foregroundStyle(theme.colors.textSecondary)
                                            .lineLimit(1)
                                    }
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .padding(.horizontal, GlassSpacing.s4)
                                    .padding(.vertical, GlassSpacing.s3)
                                    .background(theme.colors.surfaceWell, in: RoundedRectangle(cornerRadius: theme.radii.xs, style: .continuous))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
