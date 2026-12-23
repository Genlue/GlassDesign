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
        let light = try renderNativeWindow(frameworkShowcase(dark: false), width: 1080, height: 720, dark: false)
        let dark = try renderNativeWindow(frameworkShowcase(dark: true), width: 1080, height: 720, dark: true)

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
        let output = try renderNativeWindow(dropletSpecimen(), width: 820, height: 560, dark: false)
        XCTAssertGreaterThan(output.metrics.pixelsWide, 0)
        XCTAssertGreaterThan(output.metrics.pixelsHigh, 0)
        XCTAssertGreaterThan(output.metrics.luminanceStddev, 8, "Droplet specimen render must contain shapes/text")
        try exportPNG(output.rep, named: "macos-droplet-shapes-light.png")
    }

    // MARK: - Showcase views

    private func frameworkShowcase(dark: Bool) -> some View {
        let mode: FfiThemeMode = dark ? .dark : .light
        let theme = GlassTheme(themeMode: mode, locale: .en)
        let resources = GlassResourceManager(persistenceKey: nil)
        let tabItems = [
            GlassTabBarItem(id: "home", label: "Home", systemImage: "house"),
            GlassTabBarItem(id: "search", label: "Search", systemImage: "magnifyingglass"),
            GlassTabBarItem(id: "library", label: "Library", systemImage: "folder")
        ]

        return GlassThemeRoot(theme: theme, resources: resources) {
            GlassFrameworkApp(
                title: dark ? "Dark Studio" : "Light Studio",
                theme: theme,
                resources: resources,
                sidebar: {
                    VStack(alignment: .leading, spacing: 12) {
                        Text("Workspace")
                            .font(.headline)
                            .padding(.bottom, 4)
                        GlassNavItem("Overview", systemImage: "square.grid.2x2", isSelected: true)
                        GlassNavItem("Components", systemImage: "square.stack.3d.up", isSelected: false)
                        GlassNavItem("Materials", systemImage: "paintbrush", isSelected: false)
                        Spacer()
                    }
                    .padding()
                },
                detail: {
                    GlassScreen(heading: "Liquid Glass Components", description: "Unified four-arc droplet capsules & native scroll minimization") {
                        GlassTabBar(
                            items: tabItems,
                            selectedID: .constant("home"),
                            prominentSystemImage: "plus",
                            prominentLabel: "Create",
                            onProminentClick: {}
                        )
                        GlassSegmented(
                            options: [
                                GlassSegmentedOption(id: "all", label: "All"),
                                GlassSegmentedOption(id: "glass", label: "Glass"),
                                GlassSegmentedOption(id: "shapes", label: "Shapes")
                            ],
                            selection: .constant("glass")
                        )
                        HStack(spacing: 14) {
                            GlassButton("Primary Action", variant: .primary) {}
                            GlassButton("Glass", variant: .glass) {}
                            GlassCapsule(tint: .accentColor, interactive: true) {
                                Text("Floating Capsule")
                                    .font(.callout.weight(.medium))
                            }
                        }
                        GlassSettingsGroup(title: "Optical Surface", description: "Native glass materials with shared curvature") {
                            HStack {
                                Text("Translucency")
                                Slider(value: .constant(0.68), in: 0...1)
                                Text("68%").monospacedDigit()
                            }
                            HStack(spacing: 16) {
                                Circle().fill(theme.colors.accent).frame(width: 28, height: 28)
                                RoundedRectangle(cornerRadius: 10, style: .continuous)
                                    .fill(theme.colors.accentSoft)
                                    .frame(width: 90, height: 32)
                                Spacer()
                                Text("G1 tangent four arcs").foregroundStyle(theme.colors.textSecondary)
                            }
                        }
                        ForEach(0..<8, id: \.self) { index in
                            Text("Scrollable specimen row \(index + 1)")
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(10)
                                .background(theme.colors.surfaceCard, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        }
                    }
                }
            )
            .background(theme.colors.surfaceWindow)
            .preferredColorScheme(dark ? .dark : .light)
        }
    }

    private func dropletSpecimen() -> some View {
        let theme = GlassTheme(themeMode: .light, locale: .en)
        let resources = GlassResourceManager(persistenceKey: nil)
        let horizontalSizes: [(String, CGFloat)] = [
            ("1:1 circle 34×34", 34),
            ("Subtle pill 56×34", 56),
            ("Pill 112×34", 112),
            ("Long capsule 180×34", 180)
        ]

        return GlassThemeRoot(theme: theme, resources: resources) {
            HStack(alignment: .center, spacing: 36) {
                VStack(alignment: .leading, spacing: 18) {
                    Text("Unified Droplet Capsule Specimen")
                        .font(.title2.weight(.semibold))
                    Text("Exact circle at 1:1 · four internally tangent arcs · arched side walls")
                        .foregroundStyle(theme.colors.textSecondary)
                    ForEach(horizontalSizes, id: \.0) { label, width in
                        HStack(spacing: 20) {
                            Text(label)
                                .frame(width: 165, alignment: .leading)
                                .font(.callout)
                            self.dropletSwatch(width: width, height: 34, colors: theme.colors)
                            GlassLiquidCapsuleShape()
                                .fill(.clear)
                                .glassSurface(.capsule, in: GlassLiquidCapsuleShape(), interactive: false)
                                .frame(width: width, height: 34)
                        }
                    }
                    HStack(spacing: 24) {
                        GlassCapsule(interactive: true) {
                            Text("GlassCapsule")
                                .font(.callout.weight(.medium))
                        }
                        GlassSegmented(
                            options: [
                                GlassSegmentedOption(id: "a", label: "First"),
                                GlassSegmentedOption(id: "b", label: "Second")
                            ],
                            selection: .constant("a")
                        )
                    }
                    .padding(.top, 8)
                }

                VStack(spacing: 12) {
                    Text("Vertical 34×80")
                        .font(.callout.weight(.medium))
                    self.dropletSwatch(width: 34, height: 80, colors: theme.colors)
                }
                .padding(.horizontal, 8)
            }
            .padding(30)
            .frame(width: 820, height: 560)
            .background(theme.colors.surfaceWindow)
        }
    }

    private func dropletSwatch(width: CGFloat, height: CGFloat, colors: GlassResolvedColors) -> some View {
        GlassLiquidCapsuleShape()
            .fill(colors.accent.opacity(0.22))
            .overlay(
                GlassLiquidCapsuleShape()
                    .strokeBorder(colors.accent, lineWidth: 1.5)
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
        window.appearance = NSAppearance(named: dark ? .darkAqua : .aqua)
        window.backgroundColor = dark
            ? NSColor(calibratedRed: 0.12, green: 0.12, blue: 0.13, alpha: 1)
            : NSColor(calibratedRed: 0.97, green: 0.97, blue: 0.98, alpha: 1)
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
