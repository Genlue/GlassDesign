import AppKit
import SwiftUI
import XCTest
import GlassCore
@testable import GlassDesign

@MainActor
final class GlassNativeRenderTests: XCTestCase {
    /// Keep every ordered window alive for the process lifetime (same pattern as GlassViewSmokeTests).
    /// Never close these windows or set `contentView = nil` inside a test scope: AppKit/SwiftUI
    /// internal objects left in the outer autorelease pool can be over-released by XCTMemoryChecker.
    private static var retainedWindows: [NSWindow] = []

    private enum RenderError: Error {
        case bitmapUnavailable
        case cgImageUnavailable
        case contextUnavailable
        case pngEncodingFailed
    }

    private struct RenderMetrics {
        let pixelsWide: Int
        let pixelsHigh: Int
        let meanLuminance: Double
        let luminanceStddev: Double
    }

    private struct RenderOutput {
        let rep: NSBitmapImageRep
        let metrics: RenderMetrics
    }

    private func ensureAppKit() {
        _ = NSApplication.shared
        NSApp.setActivationPolicy(.accessory)
    }

    // MARK: - Pure geometry & scroll-state tests

    func testUnifiedLiquidCapsuleGeometry() {
        let circlePath = GlassLiquidCapsuleShape().path(in: CGRect(x: 0, y: 0, width: 34, height: 34))
        let circleBounds = circlePath.boundingRect
        XCTAssertEqual(circleBounds.minX, 0, accuracy: 0.01)
        XCTAssertEqual(circleBounds.minY, 0, accuracy: 0.01)
        XCTAssertEqual(circleBounds.width, 34, accuracy: 0.01)
        XCTAssertEqual(circleBounds.height, 34, accuracy: 0.01)
        XCTAssertTrue(circlePath.contains(CGPoint(x: 17, y: 17)))
        XCTAssertFalse(circlePath.contains(CGPoint(x: 2, y: 2)))
        XCTAssertFalse(circlePath.contains(CGPoint(x: 32, y: 2)))
        XCTAssertTrue(circlePath.contains(CGPoint(x: 17, y: 0.25)))
        XCTAssertTrue(circlePath.contains(CGPoint(x: 17, y: 33.75)))
        XCTAssertTrue(circlePath.contains(CGPoint(x: 0.25, y: 17)))
        XCTAssertTrue(circlePath.contains(CGPoint(x: 33.75, y: 17)))

        let insetCircle = GlassLiquidCapsuleShape()
            .inset(by: 2)
            .path(in: CGRect(x: 0, y: 0, width: 34, height: 34))
        XCTAssertEqual(insetCircle.boundingRect.width, 30, accuracy: 0.01)
        XCTAssertEqual(insetCircle.boundingRect.height, 30, accuracy: 0.01)

        let sizes: [CGSize] = [
            CGSize(width: 56, height: 34),
            CGSize(width: 112, height: 34),
            CGSize(width: 180, height: 34),
            CGSize(width: 34, height: 120)
        ]
        for size in sizes {
            let rect = CGRect(x: 6, y: 9, width: size.width, height: size.height)
            let path = GlassLiquidCapsuleShape().path(in: rect)
            let box = path.boundingRect
            XCTAssertEqual(box.minX, rect.minX, accuracy: 0.5, "bbox minX \(size)")
            XCTAssertEqual(box.minY, rect.minY, accuracy: 0.5, "bbox minY \(size)")
            XCTAssertEqual(box.width, rect.width, accuracy: 0.5, "bbox width \(size)")
            XCTAssertEqual(box.height, rect.height, accuracy: 0.5, "bbox height \(size)")

            // Edge midpoints are inside; diagonal corner points fall outside the rounded end cap.
            XCTAssertTrue(path.contains(CGPoint(x: rect.midX, y: rect.minY + 0.5)), "top midpoint \(size)")
            XCTAssertTrue(path.contains(CGPoint(x: rect.midX, y: rect.maxY - 0.5)), "bottom midpoint \(size)")
            XCTAssertTrue(path.contains(CGPoint(x: rect.minX + 0.5, y: rect.midY)), "left midpoint \(size)")
            XCTAssertTrue(path.contains(CGPoint(x: rect.maxX - 0.5, y: rect.midY)), "right midpoint \(size)")
            XCTAssertFalse(path.contains(CGPoint(x: rect.minX + 1.5, y: rect.minY + 1.5)), "top-left corner \(size)")
            XCTAssertFalse(path.contains(CGPoint(x: rect.maxX - 1.5, y: rect.minY + 1.5)), "top-right corner \(size)")
            XCTAssertFalse(path.contains(CGPoint(x: rect.minX + 1.5, y: rect.maxY - 1.5)), "bottom-left corner \(size)")
            XCTAssertFalse(path.contains(CGPoint(x: rect.maxX - 1.5, y: rect.maxY - 1.5)), "bottom-right corner \(size)")
        }
    }

    func testScrollMinimizationStateTransitions() {
        let state = GlassScrollMinimization()
        state.updateScrollOffset(0)
        state.updateScrollOffset(10)
        state.updateScrollOffset(20)
        XCTAssertFalse(state.isMinimized, "Accumulated downward delta <= 24 must not minimize")

        state.updateScrollOffset(28)
        XCTAssertTrue(state.isMinimized, "Accumulated downward delta > 24 away from top minimizes")

        state.updateScrollOffset(25)
        XCTAssertFalse(state.isMinimized, "Upward delta < -1 restores expanded state")

        state.updateScrollOffset(70)
        XCTAssertTrue(state.isMinimized)
        state.updateScrollOffset(3)
        XCTAssertFalse(state.isMinimized, "Returning near top restores expanded state")

        state.updateScrollOffset(20)
        state.updateScrollOffset(45)
        XCTAssertTrue(state.isMinimized)
        state.updateScrollOffset(598, contentHeight: 1000, viewportHeight: 400)
        XCTAssertFalse(state.isMinimized, "Touching content bottom restores expanded state")

        state.updateScrollOffset(100, contentHeight: 1000, viewportHeight: 400)
        state.updateScrollOffset(130, contentHeight: 1000, viewportHeight: 400)
        XCTAssertTrue(state.isMinimized)
        state.reset()
        XCTAssertFalse(state.isMinimized)
    }

    // MARK: - Real NSWindow rendering + PNG artifacts

    func testNativeWindowFrameworkLightAndDarkRenderingAndSnapshots() throws {
        let light = try renderNativeWindow(Self.frameworkShowcase(dark: false), width: 1080, height: 720, dark: false)
        let dark = try renderNativeWindow(Self.frameworkShowcase(dark: true), width: 1080, height: 720, dark: true)

        for (label, output) in [("light", light), ("dark", dark)] {
            XCTAssertGreaterThan(output.metrics.pixelsWide, 0, "\(label) pixelsWide")
            XCTAssertGreaterThan(output.metrics.pixelsHigh, 0, "\(label) pixelsHigh")
            XCTAssertGreaterThan(output.metrics.luminanceStddev, 8, "\(label) rendered content must not be blank")
        }
        XCTAssertGreaterThan(
            light.metrics.meanLuminance - dark.metrics.meanLuminance,
            25,
            "Light and dark native window renders must have distinctly different luminance"
        )

        try exportPNG(light.rep, named: "macos-framework-light.png")
        try exportPNG(dark.rep, named: "macos-framework-dark.png")
    }

    func testDropletCapsuleSpecimenNativeRenderingAndSnapshot() throws {
        let output = try renderNativeWindow(Self.dropletSpecimen(), width: 820, height: 560, dark: false)
        XCTAssertGreaterThan(output.metrics.pixelsWide, 0)
        XCTAssertGreaterThan(output.metrics.pixelsHigh, 0)
        XCTAssertGreaterThan(output.metrics.luminanceStddev, 8, "Droplet specimen render must contain shapes/text")
        try exportPNG(output.rep, named: "macos-droplet-shapes-light.png")
    }

    // MARK: - Showcase views (deterministic offscreen stage)

    // Offscreen `cacheDisplay` / `ImageRenderer` cannot sample WindowServer backdrop buffers used by
    // native macOS 26 `.glassEffect` / `.glass` button styles / sidebar NSVisualEffectView materials:
    // those render as black boxes, uninitialized shader noise, or opaque white. The snapshot stage uses
    // explicit sidebar colors, soft low-saturation wallpaper, and vector-translucent `GlassLiquidCapsuleShape`
    // layers; control capsules and tabs are drawn directly with `GlassLiquidCapsuleShape` so no native
    // `.glassEffect` / `.glassSurface` material path runs during offscreen capture (non-material cards stay).
    private static let sidebarEntries: [(String, String, Bool)] = [
        ("Overview", "square.grid.2x2", true),
        ("Capsules", "circle.hexagongrid", false),
        ("Materials", "paintbrush", false),
        ("Components", "square.stack.3d.up", false),
        ("Settings", "slider.horizontal.3", false)
    ]

    private static let dropletSizes: [(String, CGFloat)] = [
        ("1:1 circle 34×34", 34),
        ("Subtle pill 56×34", 56),
        ("Pill 112×34", 112),
        ("Long capsule 180×34", 180)
    ]

    private static func srgb(_ r: Double, _ g: Double, _ b: Double, opacity: Double = 1) -> Color {
        Color(.sRGB, red: r, green: g, blue: b, opacity: opacity)
    }

    private static func softWallpaper(dark: Bool) -> some View {
        let stops: [Color] = dark
            ? [
                Self.srgb(0.10, 0.16, 0.25),
                Self.srgb(0.16, 0.13, 0.25),
                Self.srgb(0.09, 0.24, 0.27)
            ]
            : [
                Self.srgb(0.80, 0.88, 0.97),
                Self.srgb(0.88, 0.85, 0.96),
                Self.srgb(0.80, 0.94, 0.92)
            ]
        let blobA: Color = dark ? Self.srgb(0.28, 0.48, 0.86, opacity: 0.30) : Self.srgb(0.36, 0.62, 0.96, opacity: 0.22)
        let blobB: Color = dark ? Self.srgb(0.58, 0.34, 0.82, opacity: 0.26) : Self.srgb(0.62, 0.44, 0.90, opacity: 0.18)
        let gridColor: Color = dark ? Color.white.opacity(0.055) : Self.srgb(0.24, 0.40, 0.62, opacity: 0.11)

        return ZStack {
            LinearGradient(colors: stops, startPoint: .topLeading, endPoint: .bottomTrailing)
            GeometryReader { proxy in
                ZStack {
                    Circle()
                        .fill(blobA)
                        .frame(width: proxy.size.width * 0.65, height: proxy.size.width * 0.65)
                        .blur(radius: 36)
                        .offset(x: -proxy.size.width * 0.2, y: -proxy.size.height * 0.18)
                    Circle()
                        .fill(blobB)
                        .frame(width: proxy.size.width * 0.52, height: proxy.size.width * 0.52)
                        .blur(radius: 42)
                        .offset(x: proxy.size.width * 0.28, y: proxy.size.height * 0.24)
                    Canvas { context, size in
                        var lines = Path()
                        for x in stride(from: CGFloat(0), through: size.width, by: 28) {
                            lines.move(to: CGPoint(x: x, y: 0))
                            lines.addLine(to: CGPoint(x: x, y: size.height))
                        }
                        for y in stride(from: CGFloat(0), through: size.height, by: 28) {
                            lines.move(to: CGPoint(x: 0, y: y))
                            lines.addLine(to: CGPoint(x: size.width, y: y))
                        }
                        context.stroke(lines, with: .color(gridColor), lineWidth: 0.6)
                    }
                }
                .frame(width: proxy.size.width, height: proxy.size.height)
                .clipped()
            }
        }
    }

    private static func sidebarRow(title: String, icon: String, selected: Bool, colors: GlassResolvedColors) -> some View {
        HStack(spacing: 10) {
            Image(systemName: icon)
                .font(.system(size: 13, weight: .medium))
                .frame(width: 18)
            Text(title)
                .font(.callout.weight(selected ? .semibold : .regular))
            Spacer(minLength: 0)
        }
        .foregroundStyle(selected ? colors.accent : colors.textPrimary)
        .padding(.horizontal, 10)
        .frame(height: 32)
        .background(
            RoundedRectangle(cornerRadius: 8, style: .continuous)
                .fill(selected ? colors.accentSoft : Color.clear)
        )
    }

    private static func tabPreview(colors: GlassResolvedColors) -> some View {
        let tabs: [(String, String, Bool)] = [
            ("Home", "house", true),
            ("Search", "magnifyingglass", false),
            ("Library", "folder", false)
        ]
        return HStack(spacing: 16) {
            HStack(spacing: 4) {
                ForEach(tabs, id: \.0) { title, icon, selected in
                    HStack(spacing: 7) {
                        Image(systemName: icon)
                            .font(.system(size: 13, weight: .medium))
                        Text(title)
                            .font(.system(size: 13, weight: selected ? .semibold : .medium))
                    }
                    .foregroundStyle(selected ? colors.accent : colors.textSecondary)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 9)
                    .background {
                        if selected {
                            GlassLiquidCapsuleShape()
                                .fill(colors.accentSoft)
                                .overlay(
                                    GlassLiquidCapsuleShape()
                                        .strokeBorder(colors.accent.opacity(0.28), lineWidth: 1)
                                )
                        }
                    }
                }
            }
            .padding(4)
            .background(
                GlassLiquidCapsuleShape()
                    .fill(colors.glassBase.opacity(colors.isDark ? 0.34 : 0.55))
                    .overlay(
                        GlassLiquidCapsuleShape()
                            .strokeBorder(Color.white.opacity(colors.isDark ? 0.16 : 0.55), lineWidth: 1)
                    )
            )

            Spacer(minLength: 8)

            HStack(spacing: 6) {
                Image(systemName: "plus")
                    .font(.system(size: 14, weight: .semibold))
                Text("Create")
                    .font(.callout.weight(.semibold))
            }
            .foregroundStyle(colors.textOnAccent)
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
            .background(GlassLiquidCapsuleShape().fill(colors.accent))
        }
    }

    private static func segmentedPreview(colors: GlassResolvedColors) -> some View {
        HStack(spacing: 2) {
            ForEach(["All", "Glass", "Shapes"], id: \.self) { item in
                let selected = item == "Glass"
                Text(item)
                    .font(.caption.weight(selected ? .semibold : .medium))
                    .foregroundStyle(selected ? colors.textPrimary : colors.textSecondary)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 6)
                    .background {
                        if selected {
                            GlassLiquidCapsuleShape()
                                .fill(colors.surfaceElevated)
                                .overlay(
                                    GlassLiquidCapsuleShape()
                                        .strokeBorder(colors.lineSoft, lineWidth: 1)
                                )
                        }
                    }
            }
        }
        .padding(3)
        .background(GlassLiquidCapsuleShape().fill(colors.surfaceWell.opacity(0.85)))
    }

    private static func capsuleButtonPreview(
        _ title: String,
        icon: String,
        prominent: Bool,
        colors: GlassResolvedColors
    ) -> some View {
        HStack(spacing: 8) {
            Text(title)
                .font(.callout.weight(.semibold))
            Image(systemName: icon)
                .font(.system(size: 12, weight: .semibold))
        }
        .foregroundStyle(prominent ? colors.textOnAccent : colors.textPrimary)
        .padding(.horizontal, 18)
        .frame(height: 36)
        .background {
            GlassLiquidCapsuleShape()
                .fill(prominent ? colors.accent : colors.surfaceElevated)
        }
        .overlay {
            GlassLiquidCapsuleShape()
                .strokeBorder(prominent ? Color.clear : colors.line, lineWidth: 1)
        }
        .shadow(color: colors.accent.opacity(prominent ? 0.22 : 0), radius: 6, y: 2)
    }

    private static func glassPillSample(
        _ title: String,
        _ icon: String,
        tint: Color,
        colors: GlassResolvedColors
    ) -> some View {
        HStack(spacing: 8) {
            Image(systemName: icon)
                .font(.system(size: 14, weight: .semibold))
            Text(title)
                .font(.callout.weight(.semibold))
        }
        .foregroundStyle(colors.textPrimary)
        .padding(.horizontal, 18)
        .frame(height: 38)
        .background {
            GlassLiquidCapsuleShape()
                .fill(
                    LinearGradient(
                        colors: [
                            tint.opacity(colors.isDark ? 0.34 : 0.32),
                            Color.white.opacity(colors.isDark ? 0.14 : 0.42)
                        ],
                        startPoint: .topLeading,
                        endPoint: .bottomTrailing
                    )
                )
        }
        .overlay {
            GlassLiquidCapsuleShape()
                .strokeBorder(
                    LinearGradient(
                        colors: [
                            Color.white.opacity(colors.isDark ? 0.48 : 0.85),
                            tint.opacity(0.28)
                        ],
                        startPoint: .top,
                        endPoint: .bottom
                    ),
                    lineWidth: 1.2
                )
        }
        .shadow(color: tint.opacity(0.20), radius: 8, y: 3)
    }

    private static func frameworkShowcase(dark: Bool) -> some View {
        let mode: FfiThemeMode = dark ? .dark : .light
        let theme = GlassTheme(themeMode: mode, locale: .en)
        let resources = GlassResourceManager(persistenceKey: nil)
        let colors = theme.colors
        let sidebarBackground = dark
            ? Self.srgb(0.12, 0.14, 0.19)
            : Self.srgb(0.93, 0.95, 0.98)
        let dividerColor = dark ? Color.white.opacity(0.09) : Self.srgb(0.72, 0.77, 0.86)

        return GlassThemeRoot(theme: theme, resources: resources) {
            HStack(spacing: 0) {
                VStack(alignment: .leading, spacing: 8) {
                    HStack(spacing: 12) {
                        RoundedRectangle(cornerRadius: 10, style: .continuous)
                            .fill(
                                LinearGradient(
                                    colors: [colors.accent, Self.srgb(0.34, 0.68, 0.92)],
                                    startPoint: .topLeading,
                                    endPoint: .bottomTrailing
                                )
                            )
                            .frame(width: 36, height: 36)
                            .overlay(
                                Image(systemName: "drop.fill")
                                    .foregroundStyle(Color.white)
                            )
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Glass Studio")
                                .font(.headline)
                                .foregroundStyle(colors.textPrimary)
                            Text("macOS Framework")
                                .font(.caption)
                                .foregroundStyle(colors.textSecondary)
                        }
                    }
                    .padding(.bottom, 16)

                    Text("WORKSPACE")
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(colors.textTertiary)
                        .padding(.leading, 10)
                        .padding(.bottom, 2)

                    ForEach(Self.sidebarEntries, id: \.0) { title, icon, selected in
                        Self.sidebarRow(title: title, icon: icon, selected: selected, colors: colors)
                    }

                    Spacer(minLength: 16)

                    HStack(spacing: 10) {
                        Circle()
                            .fill(LinearGradient(colors: [colors.accent, Self.srgb(0.45, 0.78, 0.82)], startPoint: .top, endPoint: .bottom))
                            .frame(width: 26, height: 26)
                        VStack(alignment: .leading, spacing: 1) {
                            Text("Design Tokens")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(colors.textPrimary)
                            Text(dark ? "Dark appearance" : "Light appearance")
                                .font(.caption2)
                                .foregroundStyle(colors.textSecondary)
                        }
                        Spacer(minLength: 0)
                    }
                    .padding(10)
                    .background(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .fill(colors.surfaceCard.opacity(dark ? 0.65 : 0.85))
                    )
                }
                .padding(16)
                .frame(width: 238, height: 720, alignment: .topLeading)
                .background(sidebarBackground)

                Rectangle()
                    .fill(dividerColor)
                    .frame(width: 1, height: 720)

                VStack(alignment: .leading, spacing: 20) {
                    HStack(alignment: .center) {
                        VStack(alignment: .leading, spacing: 5) {
                            Text("Liquid Glass Components")
                                .font(.title2.weight(.semibold))
                                .foregroundStyle(colors.textPrimary)
                            Text("Unified four-arc droplet curvature over soft simulated wallpaper")
                                .font(.callout)
                                .foregroundStyle(colors.textSecondary)
                        }
                        Spacer()
                        Text("Four-arc tangent G1")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(colors.accent)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 6)
                            .background(GlassLiquidCapsuleShape().fill(colors.accentSoft))
                    }

                    Self.tabPreview(colors: colors)

                    VStack(alignment: .leading, spacing: 12) {
                        Text("Droplet Glass Capsules")
                            .font(.headline)
                            .foregroundStyle(colors.textPrimary)
                        HStack(spacing: 18) {
                            Self.glassPillSample("Explore", "safari", tint: Self.srgb(0.22, 0.56, 0.95), colors: colors)
                            Self.glassPillSample("Capture", "camera", tint: Self.srgb(0.20, 0.74, 0.68), colors: colors)
                            Self.glassPillSample("Effects", "sparkles", tint: Self.srgb(0.62, 0.42, 0.90), colors: colors)
                        }
                        .padding(20)
                        .background {
                            Self.softWallpaper(dark: dark)
                                .clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
                        }
                        .overlay {
                            RoundedRectangle(cornerRadius: 24, style: .continuous)
                                .strokeBorder(Color.white.opacity(dark ? 0.14 : 0.55), lineWidth: 1)
                        }
                    }

                    HStack(spacing: 16) {
                        Self.capsuleButtonPreview("Primary Action", icon: "arrow.right", prominent: true, colors: colors)
                        Self.capsuleButtonPreview("Secondary", icon: "slider.horizontal.3", prominent: false, colors: colors)
                        Self.segmentedPreview(colors: colors)
                        Spacer(minLength: 0)
                    }

                    GlassSettingsGroup(title: "Unified Capsule Surface", description: "Consistent pill geometry across controls and floating chrome") {
                        HStack(spacing: 24) {
                            HStack(spacing: 10) {
                                Circle().fill(colors.accent).frame(width: 14, height: 14)
                                Text("Exact 1:1 circle")
                            }
                            HStack(spacing: 10) {
                                GlassLiquidCapsuleShape()
                                    .fill(colors.accentSoft)
                                    .frame(width: 52, height: 22)
                                Text("Droplet capsule")
                            }
                            Spacer()
                            Text("G1 continuous joins")
                                .foregroundStyle(colors.textSecondary)
                        }
                        .font(.callout)
                        .foregroundStyle(colors.textPrimary)
                    }

                    Spacer(minLength: 0)
                }
                .padding(28)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                .background(Self.softWallpaper(dark: dark))
            }
            .frame(width: 1080, height: 720)
            .background(sidebarBackground)
        }
        .preferredColorScheme(dark ? .dark : .light)
    }

    private static func dropletSpecimen() -> some View {
        let theme = GlassTheme(themeMode: .light, locale: .en)
        let resources = GlassResourceManager(persistenceKey: nil)
        let colors = theme.colors

        return GlassThemeRoot(theme: theme, resources: resources) {
            VStack(alignment: .leading, spacing: 22) {
                VStack(alignment: .leading, spacing: 6) {
                    Text("Unified Droplet Capsule Specimen")
                        .font(.title2.weight(.semibold))
                        .foregroundStyle(colors.textPrimary)
                    Text("Exact circle at 1:1 · four internally tangent arcs · gentle side-wall arch · one shape per specimen")
                        .font(.callout)
                        .foregroundStyle(colors.textSecondary)
                }

                HStack(alignment: .center, spacing: 44) {
                    VStack(alignment: .leading, spacing: 16) {
                        ForEach(Self.dropletSizes, id: \.0) { label, width in
                            HStack(spacing: 20) {
                                Text(label)
                                    .font(.callout)
                                    .foregroundStyle(colors.textPrimary)
                                    .frame(width: 170, alignment: .leading)
                                Self.dropletSwatch(width: width, height: 34, colors: colors)
                                Spacer(minLength: 0)
                            }
                            .frame(width: 420, alignment: .leading)
                        }
                    }

                    VStack(spacing: 12) {
                        Text("Vertical 34×80")
                            .font(.callout.weight(.medium))
                            .foregroundStyle(colors.textPrimary)
                        Self.dropletSwatch(width: 34, height: 80, colors: colors)
                    }
                    .padding(20)
                    .background {
                        RoundedRectangle(cornerRadius: 20, style: .continuous)
                            .fill(Color.white.opacity(0.45))
                    }
                    .overlay {
                        RoundedRectangle(cornerRadius: 20, style: .continuous)
                            .strokeBorder(Color.white.opacity(0.8), lineWidth: 1)
                    }
                }

                HStack(spacing: 24) {
                    Self.glassPillSample("Capsule Glass Preview", "sparkles", tint: Self.srgb(0.28, 0.56, 0.95), colors: colors)
                    Self.glassPillSample("Translucent GlassLiquidCapsuleShape", "drop", tint: Self.srgb(0.22, 0.56, 0.95), colors: colors)
                }

                Spacer(minLength: 0)
            }
            .padding(30)
            .frame(width: 820, height: 560, alignment: .topLeading)
            .background(Self.softWallpaper(dark: false))
        }
        .preferredColorScheme(.light)
    }

    private static func dropletSwatch(width: CGFloat, height: CGFloat, colors: GlassResolvedColors) -> some View {
        GlassLiquidCapsuleShape()
            .fill(colors.accent.opacity(0.20))
            .overlay(
                GlassLiquidCapsuleShape()
                    .strokeBorder(colors.accent, lineWidth: 1.6)
            )
            .frame(width: width, height: height)
    }

    // MARK: - AppKit rendering & pixel inspection helpers

    private func renderNativeWindow<V: View>(
        _ view: V,
        width: CGFloat,
        height: CGFloat,
        dark: Bool
    ) throws -> RenderOutput {
        ensureAppKit()
        let hosting = NSHostingView(rootView: view)
        hosting.frame = NSRect(x: 0, y: 0, width: width, height: height)

        let window = NSWindow(
            contentRect: NSRect(x: 0, y: 0, width: width, height: height),
            styleMask: [.borderless],
            backing: .buffered,
            defer: false
        )
        window.isReleasedWhenClosed = false
        window.hasShadow = false
        window.appearance = NSAppearance(named: dark ? .darkAqua : .aqua)
        window.backgroundColor = dark
            ? NSColor(calibratedRed: 0.11, green: 0.14, blue: 0.21, alpha: 1)
            : NSColor(calibratedRed: 0.86, green: 0.90, blue: 0.96, alpha: 1)
        window.contentView = hosting
        Self.retainedWindows.append(window)

        // Order offscreen first so a real NSWindow render is attempted without appearing on desktop.
        window.setFrameOrigin(NSPoint(x: -20_000, y: -20_000))
        window.orderFront(nil)

        // Hard-bounded retry: 2 attempts × 4 RunLoop slices (<= 0.4 s of RunLoop pumping total).
        // If an offscreen window is treated as non-visible on a headless runner, the second attempt
        // orders it at a small onscreen origin (CI uses a virtual WindowServer display).
        for attempt in 0..<2 {
            if attempt == 1 {
                window.setFrameOrigin(NSPoint(x: 20, y: 20))
                window.orderFront(nil)
            }
            for _ in 0..<4 {
                hosting.layoutSubtreeIfNeeded()
                window.displayIfNeeded()
                RunLoop.current.run(until: Date().addingTimeInterval(0.05))
            }
            hosting.layoutSubtreeIfNeeded()

            if let rep = hosting.bitmapImageRepForCachingDisplay(in: hosting.bounds) {
                hosting.cacheDisplay(in: hosting.bounds, to: rep)
                if let cgImage = rep.cgImage,
                   let metrics = try? measurePixels(cgImage: cgImage, fallbackRep: rep),
                   metrics.luminanceStddev > 8 {
                    return RenderOutput(rep: rep, metrics: metrics)
                }
            }
        }

        // Fallback when window compositing never draws on a display-less CI host: render the exact
        // same SwiftUI hierarchy via ImageRenderer. Returns NSBitmapImageRep so PNG export is identical.
        return try renderWithImageRenderer(view, width: width, height: height)
    }

    private func renderWithImageRenderer<V: View>(
        _ view: V,
        width: CGFloat,
        height: CGFloat
    ) throws -> RenderOutput {
        let sized = view.frame(width: width, height: height)
        let renderer = ImageRenderer(content: sized)
        renderer.scale = 1
        guard let image = renderer.nsImage,
              let cgImage = image.cgImage(forProposedRect: nil, context: nil, hints: nil)
        else {
            throw RenderError.cgImageUnavailable
        }
        let rep = NSBitmapImageRep(cgImage: cgImage)
        let metrics = try measurePixels(cgImage: cgImage, fallbackRep: rep)
        return RenderOutput(rep: rep, metrics: metrics)
    }

    private func measurePixels(cgImage: CGImage, fallbackRep: NSBitmapImageRep) throws -> RenderMetrics {
        let width = cgImage.width
        let height = cgImage.height
        guard width > 0, height > 0 else {
            return RenderMetrics(
                pixelsWide: fallbackRep.pixelsWide,
                pixelsHigh: fallbackRep.pixelsHigh,
                meanLuminance: 0,
                luminanceStddev: 0
            )
        }

        // Convert to fixed RGBA8888 sRGB-compatible bytes; never query NSColor components from
        // arbitrary bitmap color spaces. Luminance checks use thresholds (no per-pixel golden diffs).
        let byteCount = width * height * 4
        let buffer = UnsafeMutablePointer<UInt8>.allocate(capacity: byteCount)
        defer { buffer.deallocate() }
        buffer.initialize(repeating: 0, count: byteCount)

        let rgbaBitmapInfo = CGBitmapInfo.byteOrder32Big.rawValue | CGImageAlphaInfo.premultipliedLast.rawValue
        guard let context = CGContext(
            data: buffer,
            width: width,
            height: height,
            bitsPerComponent: 8,
            bytesPerRow: width * 4,
            space: CGColorSpaceCreateDeviceRGB(),
            bitmapInfo: rgbaBitmapInfo
        ) else {
            throw RenderError.contextUnavailable
        }
        context.draw(cgImage, in: CGRect(x: 0, y: 0, width: width, height: height))

        var sum = 0.0
        var sumSquares = 0.0
        var count = 0.0
        var y = 0
        while y < height {
            var x = 0
            while x < width {
                let index = (y * width + x) * 4
                let luminance = 0.299 * Double(buffer[index])
                    + 0.587 * Double(buffer[index + 1])
                    + 0.114 * Double(buffer[index + 2])
                sum += luminance
                sumSquares += luminance * luminance
                count += 1
                x += 4
            }
            y += 4
        }

        let mean = count > 0 ? sum / count : 0
        let variance = count > 0 ? max(0, sumSquares / count - mean * mean) : 0
        return RenderMetrics(
            pixelsWide: width,
            pixelsHigh: height,
            meanLuminance: mean,
            luminanceStddev: sqrt(variance)
        )
    }

    private func exportPNG(_ rep: NSBitmapImageRep, named fileName: String) throws {
        let env = ProcessInfo.processInfo.environment
        let directory: String
        if let configured = env["GLASS_MACOS_SNAPSHOT_DIR"], !configured.isEmpty {
            directory = configured
        } else {
            directory = FileManager.default.currentDirectoryPath + "/.build/macos-snapshots"
        }

        let fileManager = FileManager.default
        try fileManager.createDirectory(atPath: directory, withIntermediateDirectories: true)
        guard let pngData = rep.representation(using: .png, properties: [:]) else {
            throw RenderError.pngEncodingFailed
        }

        let fileURL = URL(fileURLWithPath: directory, isDirectory: true)
            .appendingPathComponent(fileName, isDirectory: false)
        try pngData.write(to: fileURL, options: .atomic)

        XCTAssertTrue(fileManager.fileExists(atPath: fileURL.path), "PNG must exist at \(fileURL.path)")
        let written = try Data(contentsOf: fileURL)
        XCTAssertGreaterThan(written.count, 5 * 1024, "PNG \(fileName) must be a real non-empty render")
    }
}
