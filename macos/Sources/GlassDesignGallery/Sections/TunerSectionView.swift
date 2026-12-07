import GlassCore
import GlassDesign
import SwiftUI

struct TunerSectionView: View {
    @Environment(\.glassTheme) private var theme
    @Environment(\.glassToastCenter) private var toastCenter

    @State private var selectedSurface: FfiSurfaceKind = .capsule

    var body: some View {
        @Bindable var bindableTheme = theme
        let locale = theme.locale
        let optics = theme.optics(for: selectedSurface)
        let tier = theme.tier(for: selectedSurface)
        let dispScale = GlassOpticsEngine.displacementScale(for: optics)
        let resolvedAlpha = GlassOpticsEngine.alpha(
            tier: tier,
            isDark: theme.isDark,
            intensity: theme.glassIntensity
        )

        VStack(alignment: .leading, spacing: GlassSpacing.s8) {
            GlassSection(localized("实时光学合成舞台", "Live Optical Synthesis Stage", locale: locale)) {
                VStack(alignment: .leading, spacing: GlassSpacing.s5) {
                    GlassSegmented(
                        options: FfiSurfaceKind.allCases.map {
                            GlassSegmentedOption(id: $0, label: surfaceName($0))
                        },
                        selection: $selectedSurface,
                        size: .sm
                    )

                    ZStack {
                        RoundedRectangle(cornerRadius: theme.radii.lg, style: .continuous)
                            .fill(
                                LinearGradient(
                                    colors: [
                                        theme.colors.accent.opacity(0.65),
                                        Color.purple.opacity(0.50),
                                        Color.teal.opacity(0.55),
                                        theme.colors.accentHover.opacity(0.60),
                                    ],
                                    startPoint: .topLeading,
                                    endPoint: .bottomTrailing
                                )
                            )
                            .overlay(
                                Circle()
                                    .fill(Color.white.opacity(theme.isDark ? 0.14 : 0.34))
                                    .frame(width: 180, height: 180)
                                    .offset(x: -110, y: -30)
                            )

                        GlassOpticsStageSurface(
                            kind: selectedSurface,
                            optics: optics,
                            in: RoundedRectangle(cornerRadius: theme.radii.lg, style: .continuous)
                        ) {
                            VStack(alignment: .leading, spacing: GlassSpacing.s3) {
                                HStack {
                                    GlassIcon(GlassGeneratedTokens.IconKey.sparkles, size: 18, color: theme.colors.accent)
                                    Text("\(surfaceName(selectedSurface)) · L\(tier.level)")
                                        .font(GlassTypography.headline)
                                        .foregroundStyle(theme.colors.textPrimary)
                                    Spacer()
                                    GlassBadge("disp=\(String(format: "%.1f", dispScale))", variant: .accent)
                                }
                                Text("alpha=\(String(format: "%.3f", resolvedAlpha)) · blur=\(String(format: "%.1f", tier.blur)) · cornerK=\(String(format: "%.2f", optics.cornerK))")
                                    .font(GlassTypography.mono)
                                    .foregroundStyle(theme.colors.textSecondary)
                            }
                            .padding(GlassSpacing.s7)
                            .frame(maxWidth: 460)
                        }
                        .padding(GlassSpacing.s8)
                    }
                    .frame(height: 220)
                }
            }

            GlassSection(localized("全局光学与轮廓", "Global Optical Controls", locale: locale)) {
                VStack(alignment: .leading, spacing: GlassSpacing.s4) {
                    GlassSlider(
                        value: $bindableTheme.glassIntensity,
                        min: 0.2,
                        max: 2.0,
                        step: 0.05,
                        label: localized("玻璃总强度 (glassIntensity)", "Glass Intensity", locale: locale)
                    )
                    GlassSlider(
                        value: $bindableTheme.shadowMultiplier,
                        min: 0.0,
                        max: 2.0,
                        step: 0.05,
                        label: localized("阴影倍率 (shadowMultiplier)", "Shadow Multiplier", locale: locale)
                    )
                    GlassSlider(
                        value: Binding(
                            get: { Double(theme.iconStrokeWidth) },
                            set: { bindableTheme.iconStrokeWidth = CGFloat($0) }
                        ),
                        min: 1.0,
                        max: 2.8,
                        step: 0.05,
                        label: localized("图标描边宽度 (iconStrokeWidth)", "Icon Stroke Width", locale: locale)
                    )
                }
                .frame(maxWidth: 520)
            }

            GlassSection(localized("表面 20 项光学微调 (FfiGlassOptics)", "Per-Surface FfiGlassOptics", locale: locale)) {
                VStack(alignment: .leading, spacing: GlassSpacing.s4) {
                    opticsSlider("band", range: 0...48, step: 0.5, get: \.band) { copy, v in copy.band = v }
                    opticsSlider("amount", range: 0...48, step: 0.5, get: \.amount) { copy, v in copy.amount = v }
                    opticsSlider("dispersion", range: 0...1, step: 0.02, get: \.dispersion) { copy, v in copy.dispersion = v }
                    opticsSlider("vibrancy", range: 0.5...2.2, step: 0.05, get: \.vibrancy) { copy, v in copy.vibrancy = v }
                    opticsSlider("coating", range: 0...1.8, step: 0.05, get: \.coating) { copy, v in copy.coating = v }
                    opticsSlider("bloom", range: 0...1, step: 0.02, get: \.bloom) { copy, v in copy.bloom = v }
                    opticsSlider("strokeAlpha", range: 0...1, step: 0.02, get: \.strokeAlpha) { copy, v in copy.strokeAlpha = v }
                    opticsSlider("hlBottom", range: 0...1, step: 0.02, get: \.hlBottom) { copy, v in copy.hlBottom = v }
                    opticsSlider("cornerK", range: 0.8...1.6, step: 0.01, get: \.cornerK) { copy, v in copy.cornerK = v }

                    HStack(spacing: GlassSpacing.s4) {
                        GlassButton(localized("重置当前表面", "Reset Current Surface", locale: locale), variant: .default) {
                            theme.resetOptics(for: selectedSurface)
                            toastCenter.show("Reset optics: \(surfaceName(selectedSurface))", tone: .info)
                        }
                        GlassButton(localized("全部重置", "Reset All", locale: locale), variant: .danger) {
                            theme.resetOptics(for: nil)
                            theme.glassIntensity = 1.0
                            theme.shadowMultiplier = 1.0
                            theme.iconStrokeWidth = GlassMetrics.iconStrokeWidth
                            toastCenter.show("Reset all surfaces", tone: .warning)
                        }
                    }
                    .padding(.top, GlassSpacing.s3)
                }
                .frame(maxWidth: 520)
            }
        }
    }

    private func opticsSlider(
        _ label: String,
        range: ClosedRange<Double>,
        step: Double,
        get: @escaping (FfiGlassOptics) -> Double,
        update: @escaping (inout FfiGlassOptics, Double) -> Void
    ) -> some View {
        let binding = Binding<Double>(
            get: { get(theme.optics(for: selectedSurface)) },
            set: { next in
                var copy = theme.optics(for: selectedSurface)
                update(&copy, next)
                theme.setOptics(GlassOpticsEngine.normalize(copy), for: selectedSurface)
            }
        )
        return GlassSlider(
            value: binding,
            min: range.lowerBound,
            max: range.upperBound,
            step: step,
            label: label
        )
    }

    private func surfaceName(_ kind: FfiSurfaceKind) -> String {
        switch kind {
        case .chrome: return "Chrome"
        case .panel: return "Panel"
        case .capsule: return "Capsule"
        case .dock: return "Dock"
        case .menu: return "Menu"
        case .toast: return "Toast"
        case .sheet: return "Sheet"
        case .thumb: return "Thumb"
        }
    }
}
