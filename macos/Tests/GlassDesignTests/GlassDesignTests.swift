import AppKit
import SwiftUI
import XCTest
import GlassCore
@testable import GlassDesign

@MainActor
final class GlassDesignTests: XCTestCase {
    func testGeneratedTokensParity() {
        XCTAssertEqual(GlassGeneratedTokens.version, GlassCoreBridge.version)
        XCTAssertEqual(GlassSpacing.s4, 8)
        XCTAssertEqual(GlassMetrics.navWidth, 224)
        XCTAssertEqual(GlassMetrics.toolbarHeight, 52)
        XCTAssertEqual(GlassMetrics.capsuleHeight, 34)
        XCTAssertEqual(GlassGeneratedTokens.Radii.xs, 9)
        XCTAssertEqual(GlassGeneratedTokens.Radii.cornerK, 1.15, accuracy: 0.001)

        let smooth = GlassRadii(smooth: true)
        let round = GlassRadii(smooth: false)
        XCTAssertEqual(smooth.cornerK, 1.15, accuracy: 0.001)
        XCTAssertEqual(round.cornerK, 1.0, accuracy: 0.001)
    }

    func testFfiColorsAndThemeSwitching() {
        let presets = GlassCoreBridge.presets()
        XCTAssertEqual(presets.count, 8)

        let theme = GlassTheme(themeMode: .light, locale: .en, accentHex: "#0a84ff")
        XCTAssertFalse(theme.isDark)
        theme.cycleThemeMode()
        XCTAssertEqual(theme.themeMode, .dark)
        XCTAssertTrue(theme.isDark)

        theme.setAccentHex("007aff")
        XCTAssertEqual(theme.accentHex, "#007aff")
        XCTAssertEqual(theme.colors.accentPalette.base.r, 0)
        XCTAssertEqual(theme.colors.accentPalette.base.g, 122)
        XCTAssertEqual(theme.colors.accentPalette.base.b, 255)
    }

    func testOpticsAndDisplacementMap() {
        let capsuleOptics = GlassOpticsEngine.optics(for: .capsule)
        let scale = GlassOpticsEngine.displacementScale(for: capsuleOptics)
        XCTAssertGreaterThan(scale, 0)

        let bytes = GlassOpticsEngine.displacementMap(
            size: CGSize(width: 120, height: 34),
            cornerRadius: 17,
            optics: capsuleOptics,
            mapWidth: 16,
            mapHeight: 8
        )
        XCTAssertEqual(bytes.count, 16 * 8 * 4)
    }

    func testIconRegistryAndSvgParser() {
        XCTAssertGreaterThanOrEqual(GlassIconRegistry.builtinCount, 97)
        XCTAssertGreaterThanOrEqual(GlassIconRegistry.allMediaKeys.count, 11)

        let house = GlassIconParser.icon(forKey: GlassGeneratedTokens.IconKey.house)
        XCTAssertNotNil(house)
        XCTAssertFalse(house?.isEmpty ?? true)
        XCTAssertFalse(house?.strokePath.isEmpty ?? true)
    }

    func testCalendarSelectionTableAndMediaEngines() {
        let grid = GlassCalendarEngine.grid42(year: 2026, month: 12)
        XCTAssertEqual(grid.count, 42)
        XCTAssertTrue(GlassCalendarEngine.crossesMidnight(start: "22:00", end: "06:30"))

        let sel = GlassSelectionEngine.click(
            mode: .multiple,
            selected: ["a"],
            anchor: "a",
            id: "c",
            order: ["a", "b", "c"],
            toggle: false,
            range: true
        )
        XCTAssertEqual(sel.selected, ["a", "b", "c"])

        let mergedTokens = GlassInputEngine.mergeTokens(existing: ["Win"], raw: "macOS, Android", max: 5)
        XCTAssertEqual(mergedTokens, ["Win", "macOS", "Android"])
        XCTAssertEqual(GlassMediaEngine.formatDuration(ms: 125_000), "02:05")

        let stack = GlassOverlayStack()
        let dlg = stack.push(kind: .dialog)
        XCTAssertTrue(stack.hasModal)
        XCTAssertTrue(stack.remove(id: dlg.id))
        XCTAssertFalse(stack.hasModal)
    }

    func testAllIconsParseAndRender() {
        let allKeys = GlassIconRegistry.allBuiltinKeys + GlassIconRegistry.allMediaKeys
        XCTAssertFalse(allKeys.isEmpty)
        for key in allKeys {
            let parsed = GlassIconParser.icon(forKey: key)
            XCTAssertNotNil(parsed, "Failed to parse SVG icon for key '\(key)'")
            XCTAssertFalse(parsed?.isEmpty ?? true, "Parsed icon path is empty for key '\(key)'")
        }

        let iconView = GlassIcon(GlassGeneratedTokens.IconKey.sparkles, size: 24, color: .white)
            .padding(4)
            .background(Color.black)
        let renderer = ImageRenderer(content: iconView)
        renderer.scale = 2
        let image = renderer.nsImage
        XCTAssertNotNil(image)
        XCTAssertGreaterThan(image?.size.width ?? 0, 0)
    }

    func testDarkModeAndOpticsRendering() {
        let lightTheme = GlassTheme(themeMode: .light, locale: .en)
        let darkTheme = GlassTheme(themeMode: .dark, locale: .en)

        XCTAssertFalse(lightTheme.isDark)
        XCTAssertEqual(lightTheme.preferredColorScheme, .light)
        XCTAssertTrue(darkTheme.isDark)
        XCTAssertEqual(darkTheme.preferredColorScheme, .dark)
        XCTAssertNotEqual(lightTheme.colors.tokens.surfaceWindow.argbU32, darkTheme.colors.tokens.surfaceWindow.argbU32)

        func renderStage(theme: GlassTheme) -> NSBitmapImageRep? {
            let optics = theme.optics(for: .panel)
            let view = GlassOpticsStageSurface(
                kind: .panel,
                optics: optics,
                in: RoundedRectangle(cornerRadius: 14, style: .continuous)
            ) {
                HStack(spacing: 8) {
                    GlassIcon(GlassGeneratedTokens.IconKey.palette, size: 16, color: theme.colors.accent)
                    Text("Stage")
                        .foregroundStyle(theme.colors.textPrimary)
                }
                .frame(width: 180, height: 80)
            }
            .glassThemeRoot(theme: theme)

            let renderer = ImageRenderer(content: view)
            renderer.scale = 1
            guard let tiff = renderer.nsImage?.tiffRepresentation else { return nil }
            return NSBitmapImageRep(data: tiff)
        }

        let lightStage = renderStage(theme: lightTheme)
        let darkStage = renderStage(theme: darkTheme)
        XCTAssertNotNil(lightStage)
        XCTAssertNotNil(darkStage)

        let lightSample = lightStage?.colorAt(x: 90, y: 12)
        let darkSample = darkStage?.colorAt(x: 90, y: 12)
        XCTAssertGreaterThan(lightSample?.alphaComponent ?? 0, 0.2)
        XCTAssertGreaterThan(darkSample?.alphaComponent ?? 0, 0.2)
        XCTAssertGreaterThan(lightSample?.brightnessComponent ?? 0, darkSample?.brightnessComponent ?? 1)

        // Verify GlassOptics override & reset round-trip.
        var customOptics = darkTheme.optics(for: .panel)
        customOptics.coating = 1.4
        customOptics.dispersion = 0.85
        customOptics.bloom = 0.9
        customOptics.cornerK = 1.35
        darkTheme.setOptics(customOptics, for: .panel)
        XCTAssertEqual(darkTheme.optics(for: .panel).dispersion, 0.85, accuracy: 0.001)
        XCTAssertEqual(darkTheme.optics(for: .panel).cornerK, 1.35, accuracy: 0.001)
        XCTAssertNotNil(renderStage(theme: darkTheme))

        darkTheme.resetOptics(for: .panel)
        XCTAssertNotEqual(darkTheme.optics(for: .panel).dispersion, 0.85, accuracy: 0.001)
    }

    func testRuntimeResourcesLifecycleAndRollback() {
        let secret = Data("macos-signing-secret".utf8)
        let unsigned = GlassRuntimeResourceBundle(
            bundleId: "gd-macos-test",
            version: "1.1.0",
            minSdkVersion: "0.15.0",
            maxSdkVersion: "0.99.0",
            channel: .stable,
            rolloutPercent: 100,
            publishedAtEpochSeconds: 1_766_000_000,
            sha256: "",
            signatureAlg: "hmac-sha256",
            signature: "",
            accentDefault: "#bf5af2",
            opticsOverrides: ["dispersion": 0.30],
            customIcons: ["brand_spark": "M12 2L15 9L22 12L15 15L12 22L9 15L2 12L9 9Z"]
        )
        let payload = Data(unsigned.canonicalPayload().utf8)
        let bundle = GlassRuntimeResourceBundle(
            bundleId: unsigned.bundleId,
            version: unsigned.version,
            minSdkVersion: unsigned.minSdkVersion,
            maxSdkVersion: unsigned.maxSdkVersion,
            channel: unsigned.channel,
            rolloutPercent: unsigned.rolloutPercent,
            publishedAtEpochSeconds: unsigned.publishedAtEpochSeconds,
            sha256: GlassResourceManager.sha256Hex(payload),
            signatureAlg: "hmac-sha256",
            signature: GlassResourceManager.hmacSha256Hex(key: secret, message: payload),
            accentDefault: unsigned.accentDefault,
            opticsOverrides: unsigned.opticsOverrides,
            customIcons: unsigned.customIcons
        )

        let mgr = GlassResourceManager(sdkVersion: "0.15.16", consent: .disabled, channel: .stable, installId: "mac-1")
        let denied = mgr.activateBundle(bundle, hmacSecret: secret)
        XCTAssertFalse(denied.ok)
        XCTAssertEqual(denied.errorCode, "consent_required")

        mgr.consent = .autoApplyCompatible
        let ok = mgr.activateBundle(bundle, hmacSecret: secret)
        XCTAssertTrue(ok.ok)
        XCTAssertEqual(mgr.activeVersion, "1.1.0")
        XCTAssertFalse(mgr.isUsingEmbeddedFallback)

        let theme = GlassTheme(themeMode: .dark)
        theme.applyRuntimeBundle(mgr.activeBundle)
        XCTAssertEqual(theme.accentHex, "#bf5af2")
        XCTAssertEqual(theme.optics(for: .capsule).dispersion, 0.30, accuracy: 0.001)

        XCTAssertFalse(mgr.reportRenderFailure())
        XCTAssertFalse(mgr.reportRenderFailure())
        XCTAssertTrue(mgr.reportRenderFailure())
        XCTAssertTrue(mgr.isUsingEmbeddedFallback)
        XCTAssertTrue(mgr.circuitBreakerTripped)

        theme.applyRuntimeBundle(mgr.activeBundle)
        XCTAssertEqual(theme.accentHex, GlassGeneratedTokens.defaultAccentHex)
    }

    func testRuntimeResourceJSONParsingAndActivation() {
        let secret = Data("macos-json-secret".utf8)
        let unsigned = GlassRuntimeResourceBundle(
            bundleId: "gd-macos-json",
            version: "1.2.0",
            minSdkVersion: "0.15.0",
            maxSdkVersion: "0.99.0",
            channel: .stable,
            rolloutPercent: 100,
            publishedAtEpochSeconds: 1_766_000_000,
            sha256: "",
            signatureAlg: "hmac-sha256",
            signature: "",
            accentDefault: "#bf5af2",
            lightColorOverrides: ["surfaceCard": "#f7f8fa"],
            darkColorOverrides: ["surfaceCard": "#24252a"],
            opticsOverrides: ["dispersion": 0.25],
            tierOverrides: [GlassTierOverride(surface: .capsule, blur: 9.5)],
            customIcons: ["brand_spark": "M12 2L15 9L22 12L15 15L12 22L9 15L2 12L9 9Z"]
        )
        let payload = Data(unsigned.canonicalPayload().utf8)
        let sha = GlassResourceManager.sha256Hex(payload)
        let sig = GlassResourceManager.hmacSha256Hex(key: secret, message: payload)

        let json = """
        {
          "schema_version": 1,
          "bundle_id": "gd-macos-json",
          "version": "1.2.0",
          "min_sdk_version": "0.15.0",
          "max_sdk_version": "0.99.0",
          "channel": "stable",
          "rollout_percent": 100,
          "published_at_epoch_s": 1766000000,
          "sha256": "\(sha)",
          "signature_alg": "hmac-sha256",
          "signature": "\(sig)",
          "accent_default": "#bf5af2",
          "light_color_overrides": [["surfaceCard", "#f7f8fa"]],
          "dark_color_overrides": {"surfaceCard": "#24252a"},
          "optics_overrides": [["dispersion", 0.25]],
          "tier_overrides": [{"surface": "capsule", "blur": 9.5}],
          "custom_icons": [["brand_spark", "M12 2L15 9L22 12L15 15L12 22L9 15L2 12L9 9Z"]],
          "css_var_overrides": []
        }
        """

        let mgr = GlassResourceManager(sdkVersion: "0.15.16", consent: .autoApplyCompatible, channel: .stable, installId: "mac-json")
        let ok = mgr.activateJSONBundle(json, hmacSecret: secret)
        XCTAssertTrue(ok.ok)
        XCTAssertEqual(mgr.activeVersion, "1.2.0")
        XCTAssertEqual(mgr.resolveCustomIcon("brand_spark"), "M12 2L15 9L22 12L15 15L12 22L9 15L2 12L9 9Z")

        let bad = mgr.activateJSONBundle("{not valid json", hmacSecret: secret)
        XCTAssertFalse(bad.ok)
        XCTAssertEqual(bad.errorCode, "invalid_bundle_json")
    }
}
