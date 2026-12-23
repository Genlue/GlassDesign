import CryptoKit
import Foundation
import GlassCore
import Observation
import XCTest
@testable import GlassDesign

private final class ObservationChangeBox: @unchecked Sendable {
    var count = 0
}

private final class DownloadScriptBox: @unchecked Sendable {
    var manifestData: Data = Data()
    var bundlesByName: [String: Data] = [:]
    var failingBundleNames: Set<String> = []
}

@MainActor
final class GlassResourceGoldenTests: XCTestCase {
    private let fixedNow: UInt64 = 1_767_225_600 // 2026-01-01T00:00:00Z, deterministic golden timestamp

    private func specDirectory() throws -> URL {
        let fm = FileManager.default
        let required = [
            "runtime-bundle-golden.json",
            "runtime-manifest-golden.json",
            "svg-safety-vectors.json",
        ]
        var rootsToProbe: [URL] = []

        // 1. Compile-time absolute source path: .../<repo>/macos/Tests/GlassDesignTests/<file>.swift
        var sourceDir = URL(fileURLWithPath: #filePath).deletingLastPathComponent()
        for _ in 0..<10 {
            rootsToProbe.append(sourceDir)
            sourceDir = sourceDir.deletingLastPathComponent()
        }

        // 2. Process CWD (may be repo root, macos/ package dir, or a .build subdirectory) and its ancestors.
        var cwdDir = URL(fileURLWithPath: fm.currentDirectoryPath, isDirectory: true)
        for _ in 0..<6 {
            rootsToProbe.append(cwdDir)
            cwdDir = cwdDir.deletingLastPathComponent()
        }

        var searchedPaths: [String] = []
        for root in rootsToProbe {
            let spec = root.appendingPathComponent("spec", isDirectory: true)
            let specPath = spec.standardizedFileURL.path
            if searchedPaths.contains(specPath) { continue }
            searchedPaths.append(specPath)
            let missing = required.filter {
                !fm.fileExists(atPath: spec.appendingPathComponent($0).path)
            }
            if missing.isEmpty {
                return spec
            }
        }

        let message = "Golden spec files not found. CWD=\(fm.currentDirectoryPath), #filePath=\(#filePath). Checked spec dirs: \(searchedPaths.joined(separator: ", "))"
        XCTFail(message)
        throw NSError(
            domain: "GlassResourceGoldenTests",
            code: 1,
            userInfo: [NSLocalizedDescriptionKey: message]
        )
    }

    private func loadSpecJSON(_ filename: String) throws -> [String: Any] {
        let url = try specDirectory().appendingPathComponent(filename)
        let data = try Data(contentsOf: url)
        return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    private func jsonData(_ obj: Any) throws -> Data {
        try JSONSerialization.data(withJSONObject: obj, options: [.sortedKeys])
    }

    private func hexData(_ hex: String) -> Data? {
        let chars = Array(hex.utf8)
        guard chars.count % 2 == 0 else { return nil }
        func nib(_ c: UInt8) -> UInt8? {
            switch c {
            case 48...57: return c - 48
            case 65...70: return c - 55
            case 97...102: return c - 87
            default: return nil
            }
        }
        var out = Data()
        var i = 0
        while i < chars.count {
            guard let hi = nib(chars[i]), let lo = nib(chars[i + 1]) else { return nil }
            out.append((hi << 4) | lo)
            i += 2
        }
        return out
    }

    private func hexString(_ data: Data) -> String {
        data.map { String(format: "%02x", $0) }.joined()
    }

    private func makeEd25519Bundle(
        bundleId: String = "gd-golden-suite",
        version: String,
        publishedAt: UInt64 = 1_767_000_000,
        expiresAt: UInt64? = nil,
        accent: String = "#bf5af2",
        channel: GlassRolloutChannel = .stable,
        privateKey: Curve25519.Signing.PrivateKey,
        keyId: String = "test-key"
    ) throws -> GlassRuntimeResourceBundle {
        let draft = GlassRuntimeResourceBundle(
            bundleId: bundleId,
            version: version,
            minSdkVersion: "0.15.0",
            maxSdkVersion: "2.0.0",
            channel: channel,
            rolloutPercent: 100,
            publishedAtEpochSeconds: publishedAt,
            expiresAtEpochSeconds: expiresAt,
            keyId: keyId,
            sha256: "",
            signatureAlg: "ed25519",
            signature: "",
            accentDefault: accent,
            lightColorOverrides: ["accent": accent],
            darkColorOverrides: ["accent": accent],
            opticsOverrides: ["dispersion": 0.25, "stroke_alpha": 0.4],
            tierOverrides: [GlassTierOverride(surface: .capsule, lightAlpha: 0.5, blur: 10.0)]
        )
        let payload = Data(draft.canonicalPayload().utf8)
        let sha = GlassResourceManager.sha256Hex(payload)
        let sig = hexString(try privateKey.signature(for: payload))
        return GlassRuntimeResourceBundle(
            schemaVersion: draft.schemaVersion,
            bundleId: draft.bundleId,
            version: draft.version,
            minSdkVersion: draft.minSdkVersion,
            maxSdkVersion: draft.maxSdkVersion,
            channel: draft.channel,
            rolloutPercent: draft.rolloutPercent,
            publishedAtEpochSeconds: draft.publishedAtEpochSeconds,
            expiresAtEpochSeconds: draft.expiresAtEpochSeconds,
            keyId: draft.keyId,
            sha256: sha,
            signatureAlg: "ed25519",
            signature: sig,
            accentDefault: draft.accentDefault,
            lightColorOverrides: draft.lightColorOverrides,
            darkColorOverrides: draft.darkColorOverrides,
            opticsOverrides: draft.opticsOverrides,
            tierOverrides: draft.tierOverrides,
            customIcons: draft.customIcons,
            cssVarOverrides: draft.cssVarOverrides
        )
    }

    private func signManifest(
        version: String,
        bundleFile: String,
        bundleFileSha256: String,
        bundleSha256: String,
        generatedAt: UInt64,
        publishedAt: UInt64,
        expiresAt: UInt64? = nil,
        rolloutPercent: UInt8 = 100,
        keyId: String = "test-key",
        channel: GlassRolloutChannel = .stable,
        privateKey: Curve25519.Signing.PrivateKey
    ) throws -> GlassRuntimeResourceManifest {
        let unsigned = GlassRuntimeResourceManifest(
            generatedAtEpochSeconds: generatedAt,
            channel: channel,
            keyId: keyId,
            bundleFile: bundleFile,
            bundleFileSha256: bundleFileSha256,
            bundleSha256: bundleSha256,
            version: version,
            minSdkVersion: "0.15.0",
            maxSdkVersion: "2.0.0",
            rolloutPercent: rolloutPercent,
            publishedAtEpochSeconds: publishedAt,
            expiresAtEpochSeconds: expiresAt,
            signatureAlg: "ed25519",
            signature: ""
        )
        let sig = hexString(try privateKey.signature(for: Data(unsigned.canonicalPayload().utf8)))
        return GlassRuntimeResourceManifest(
            schemaVersion: unsigned.schemaVersion,
            generatedAtEpochSeconds: unsigned.generatedAtEpochSeconds,
            channel: unsigned.channel,
            keyId: unsigned.keyId,
            bundleFile: unsigned.bundleFile,
            bundleFileSha256: unsigned.bundleFileSha256,
            bundleSha256: unsigned.bundleSha256,
            version: unsigned.version,
            minSdkVersion: unsigned.minSdkVersion,
            maxSdkVersion: unsigned.maxSdkVersion,
            rolloutPercent: unsigned.rolloutPercent,
            publishedAtEpochSeconds: unsigned.publishedAtEpochSeconds,
            expiresAtEpochSeconds: unsigned.expiresAtEpochSeconds,
            signatureAlg: "ed25519",
            signature: sig
        )
    }

    // MARK: - Golden bundle & manifest vectors

    func testBundleGoldenFloatFormattingCanonicalHashAndUnicodeSort() throws {
        let golden = try loadSpecJSON("runtime-bundle-golden.json")

        for key in ["float_cases_4", "float_cases_6"] {
            let cases = try XCTUnwrap(golden[key] as? [[String: Any]])
            XCTAssertFalse(cases.isEmpty)
            for item in cases {
                let input = try XCTUnwrap((item["input"] as? NSNumber)?.doubleValue)
                let expected = try XCTUnwrap(item["expected"] as? String)
                let decimals = key == "float_cases_4" ? 4 : 6
                XCTAssertEqual(
                    GlassRuntimeResourceBundle.formatCanonicalFixed(input, decimals: decimals),
                    expected,
                    "Mismatch for \(input) at \(decimals) decimals"
                )
            }
        }

        let bundleObj = try XCTUnwrap(golden["bundle"] as? [String: Any])
        let bundleData = try jsonData(bundleObj)
        let bundle = try XCTUnwrap(GlassRuntimeResourceBundle.fromJSON(bundleData))
        let expectedCanonical = try XCTUnwrap(golden["expected_canonical_payload"] as? String)
        XCTAssertEqual(bundle.canonicalPayload(), expectedCanonical)
        let payloadData = Data(bundle.canonicalPayload().utf8)
        let expectedSHA = try XCTUnwrap(golden["expected_sha256"] as? String)
        XCTAssertEqual(GlassResourceManager.sha256Hex(payloadData), expectedSHA)
        XCTAssertEqual(bundle.sha256, expectedSHA)

        // Cross-check bundle canonical key sorting directly against UTF-8 byte order golden vectors.
        let unicodeCases = try XCTUnwrap(golden["unicode_sort_cases"] as? [[String: Any]])
        XCTAssertFalse(unicodeCases.isEmpty)
        for entry in unicodeCases {
            let keys = try XCTUnwrap(entry["keys"] as? [String])
            let expectedOrder = try XCTUnwrap(entry["expected_order"] as? [String])
            var optics: [String: Double] = [:]
            for (idx, key) in keys.enumerated() {
                optics[key] = Double(idx) / 10.0
            }
            let b = GlassRuntimeResourceBundle(
                bundleId: "unicode-sort",
                version: "1.0.0",
                minSdkVersion: "0.15.0",
                sha256: "00",
                opticsOverrides: optics
            )
            let opticsLines = b.canonicalPayload()
                .split(separator: "\n")
                .map(String.init)
                .filter { $0.hasPrefix("optics.") }
            XCTAssertEqual(opticsLines.count, keys.count)
            let actualOrder = opticsLines.map { String($0.dropFirst("optics.".count)).split(separator: "=").first.map(String.init) ?? "" }
            XCTAssertEqual(actualOrder, expectedOrder)
        }

        // Ed25519 cross-test signature over canonical payload.
        let ed = try XCTUnwrap(golden["ed25519_cross_test"] as? [String: Any])
        let pubData = try XCTUnwrap(hexData(try XCTUnwrap(ed["public_key_hex"] as? String)))
        let sigHex = try XCTUnwrap(ed["signature_hex"] as? String)
        let message = try XCTUnwrap(ed["message"] as? String)
        XCTAssertTrue(GlassResourceManager.verifyEd25519(publicKeyData: pubData, message: Data(message.utf8), signatureHex: sigHex))
        XCTAssertFalse(GlassResourceManager.verifyEd25519(publicKeyData: pubData, message: Data("\(message)tamper".utf8), signatureHex: sigHex))

        // Bundle file text in manifest golden also parses and matches bundle_sha256 + file sha256.
        let manifestGolden = try loadSpecJSON("runtime-manifest-golden.json")
        let bundleFileText = try XCTUnwrap(manifestGolden["bundle_file_text"] as? String)
        let parsedFromText = try XCTUnwrap(GlassRuntimeResourceBundle.fromJSON(bundleFileText))
        XCTAssertEqual(parsedFromText.canonicalPayload(), expectedCanonical)
        XCTAssertEqual(GlassResourceManager.sha256Hex(Data(bundleFileText.utf8)), manifestGoldenFileSHA(manifestGolden))
    }

    private func manifestGoldenFileSHA(_ manifestGolden: [String: Any]) -> String {
        (manifestGolden["manifest"] as? [String: Any])?["bundle_file_sha256"] as? String ?? ""
    }

    func testManifestGoldenCanonicalAndEd25519Verification() throws {
        let golden = try loadSpecJSON("runtime-manifest-golden.json")
        let manifestObj = try XCTUnwrap(golden["manifest"] as? [String: Any])
        let manifest = try XCTUnwrap(GlassRuntimeResourceManifest.fromJSON(try jsonData(manifestObj)))
        let canonical = manifest.canonicalPayload()
        let expectedCanonical = try XCTUnwrap(golden["expected_canonical_payload"] as? String)
        XCTAssertEqual(canonical, expectedCanonical)
        XCTAssertEqual(canonical.split(separator: "\n", omittingEmptySubsequences: false).count - 1, 13)
        XCTAssertTrue(canonical.hasSuffix("\n"))

        let expectedSig = try XCTUnwrap(golden["expected_signature"] as? String)
        XCTAssertEqual(manifest.signature, expectedSig)
        let pubData = try XCTUnwrap(hexData(try XCTUnwrap(golden["public_key_hex"] as? String)))
        XCTAssertTrue(GlassResourceManager.verifyEd25519(publicKeyData: pubData, message: Data(canonical.utf8), signatureHex: expectedSig))
        XCTAssertFalse(GlassResourceManager.verifyEd25519(publicKeyData: pubData, message: Data((canonical + "x").utf8), signatureHex: expectedSig))

        // CryptoKit raw seed import from `private_key_hex` signs custom manifests accepted by verifier.
        let seedHex = try XCTUnwrap(golden["private_key_hex"] as? String)
        let seedData = try XCTUnwrap(hexData(seedHex))
        XCTAssertEqual(seedData.count, 32)
        let privateKey = try Curve25519.Signing.PrivateKey(rawRepresentation: seedData)
        XCTAssertEqual(privateKey.publicKey.rawRepresentation, pubData)

        let mgr = GlassResourceManager(
            sdkVersion: "0.15.16",
            consent: .autoApplyCompatible,
            channel: .stable,
            installId: "golden-manifest-test",
            persistenceKey: nil
        )
        XCTAssertTrue(mgr.addTrustedEd25519Key(keyId: "test-key-2026", publicKeyHex: golden["public_key_hex"] as? String ?? ""))

        let rawManifest = String(decoding: try jsonData(manifestObj), as: UTF8.self)
        let url = try XCTUnwrap(URL(string: "https://example.com/manifest.json"))
        switch mgr.verifyManifest(rawManifest, manifestURL: url, expectedChannel: .stable, nowEpochSeconds: TimeInterval(fixedNow)) {
        case .success(let candidate):
            XCTAssertEqual(candidate.manifest.version, "1.2.3")
            XCTAssertEqual(candidate.bundleDownloadURL()?.absoluteString, "https://example.com/runtime-bundle.stable.v1.2.3.json")
        case .failure(let err):
            XCTFail("Expected golden manifest to verify, got \(err.code)")
        }

        // Signature tamper rejected.
        let tamperedObj: [String: Any] = {
            var copy = manifestObj
            copy["version"] = "1.2.4"
            return copy
        }()
        let tamperedRaw = String(decoding: try jsonData(tamperedObj), as: UTF8.self)
        assertManifestFails(mgr.verifyManifest(tamperedRaw, manifestURL: url, nowEpochSeconds: TimeInterval(fixedNow)), code: "invalid_manifest_signature")

        // Channel mismatch and future publish checks.
        assertManifestFails(mgr.verifyManifest(rawManifest, expectedChannel: .beta, nowEpochSeconds: TimeInterval(fixedNow)), code: "manifest_channel_mismatch")
        let earlier = TimeInterval(fixedNow) - 400
        assertManifestFails(mgr.verifyManifest(rawManifest, nowEpochSeconds: earlier), code: "published_in_future")

        // Duplicate JSON keys and path-traversing bundle_file rejected.
        XCTAssertNil(GlassRuntimeResourceManifest.fromJSON(#"{"schema_version":1,"schema_version":1}"#))
        XCTAssertFalse(GlassRuntimeResourceManifest.isValidBundleFileName("../evil.json"))
        XCTAssertFalse(GlassRuntimeResourceManifest.isValidBundleFileName("sub/dir.json"))
        XCTAssertFalse(GlassRuntimeResourceManifest.isValidBundleFileName("a\\b.json"))
        XCTAssertTrue(GlassRuntimeResourceManifest.isValidBundleFileName("runtime-bundle.stable.v1.2.3.json"))
    }

    private func assertManifestFails(
        _ result: Result<GlassManifestCandidate, GlassResourceVerificationError>,
        code: String
    ) {
        switch result {
        case .success:
            XCTFail("Expected manifest failure \(code), but verification succeeded")
        case .failure(let err):
            XCTAssertEqual(err.code, code)
        }
    }

    // MARK: - SVG safety vectors

    func testSVGSafetyVectorsAndIconParserParity() throws {
        let vectors = try loadSpecJSON("svg-safety-vectors.json")
        let valid = try XCTUnwrap(vectors["valid"] as? [String])
        let invalid = try XCTUnwrap(vectors["invalid"] as? [String])
        XCTAssertEqual(valid.count, 24)
        XCTAssertEqual(invalid.count, 78)

        for (index, fragment) in valid.enumerated() {
            XCTAssertTrue(GlassResourceManager.isSafeSvgFragment(fragment), "valid[\(index)] rejected")
            XCTAssertTrue(GlassResourceManager.isSafeSVGFragment(fragment))
            let parsed = GlassIconParser.customIcon(forRaw: fragment)
            XCTAssertNotNil(parsed, "valid[\(index)] customIcon parser returned nil")
            XCTAssertFalse(parsed?.isEmpty ?? true, "valid[\(index)] parsed empty paths")
        }
        for (index, fragment) in invalid.enumerated() {
            XCTAssertFalse(GlassResourceManager.isSafeSvgFragment(fragment), "invalid[\(index)] accepted")
            XCTAssertNil(GlassIconParser.customIcon(forRaw: fragment), "invalid[\(index)] parsed by customIcon")
        }
    }

    // MARK: - Numeric bounds / DoS protection

    func testLargeFloatDoSRejectedWithoutCrashAndDuplicatePairsRejected() throws {
        XCTAssertEqual(GlassRuntimeResourceBundle.formatCanonicalFixed(1e30, decimals: 4), "0.0000")
        XCTAssertEqual(GlassRuntimeResourceBundle.formatCanonicalFixed(-1e30, decimals: 6), "0.000000")
        XCTAssertEqual(GlassRuntimeResourceBundle.formatCanonicalFixed(1e300, decimals: 2), "0.00")
        XCTAssertEqual(GlassRuntimeResourceBundle.formatCanonicalFixed(.infinity, decimals: 4), "0.0000")
        XCTAssertEqual(GlassRuntimeResourceBundle.formatCanonicalFixed(.nan, decimals: 4), "0.0000")
        XCTAssertEqual(GlassRuntimeResourceBundle.formatCanonicalFixed(1.25, decimals: Int.max), "1.250000000")

        let baseJSON = """
        {
          "schema_version": 1, "bundle_id": "dos", "version": "1.0.0",
          "min_sdk_version": "0.15.0", "sha256": "00",
          "optics_overrides": [["band", 1e30]]
        }
        """
        XCTAssertNil(GlassRuntimeResourceBundle.fromJSON(baseJSON))
        XCTAssertNil(GlassRuntimeResourceBundle.fromJSON(baseJSON.replacingOccurrences(of: "1e30", with: "1e300")))
        XCTAssertNil(GlassRuntimeResourceBundle.fromJSON(baseJSON.replacingOccurrences(of: "1e30", with: "-1e30")))
        XCTAssertNil(GlassRuntimeResourceBundle.fromJSON(baseJSON.replacingOccurrences(
            of: #""optics_overrides": [["band", 1e30]]"#,
            with: #""optics_overrides": [["band", 0.1], ["band", 0.2]]"#
        )))
        XCTAssertNil(GlassRuntimeResourceBundle.fromJSON(baseJSON.replacingOccurrences(
            of: #""sha256": "00""#,
            with: #""sha256": "00", "tier_overrides": [{"surface": "panel", "blur": 1e30}]"#
        )))

        // Even a programmatically constructed bundle with 1e30 fails validation cleanly with error code.
        let secret = Data("dos-secret".utf8)
        let draft = GlassRuntimeResourceBundle(
            bundleId: "dos-prog", version: "1.0.0", minSdkVersion: "0.15.0",
            sha256: "", signatureAlg: "hmac-sha256",
            opticsOverrides: ["band": 1e30]
        )
        let payload = Data(draft.canonicalPayload().utf8)
        let bundle = GlassRuntimeResourceBundle(
            bundleId: draft.bundleId, version: draft.version, minSdkVersion: draft.minSdkVersion,
            sha256: GlassResourceManager.sha256Hex(payload), signatureAlg: "hmac-sha256",
            signature: GlassResourceManager.hmacSha256Hex(key: secret, message: payload),
            opticsOverrides: draft.opticsOverrides
        )
        let mgr = GlassResourceManager(sdkVersion: "0.15.16", consent: .autoApplyCompatible, persistenceKey: nil)
        let outcome = mgr.activateBundle(bundle, hmacSecret: secret, nowEpochSeconds: fixedNow)
        XCTAssertFalse(outcome.ok)
        XCTAssertEqual(outcome.errorCode, "invalid_numeric_range")
    }

    // MARK: - Replay, publish timestamp, quarantine scope, rollback & disable

    func testReplayPublishTimestampsQuarantineScopeAndUnifiedRollback() throws {
        let priv = Curve25519.Signing.PrivateKey()
        let mgr = GlassResourceManager(
            sdkVersion: "0.15.16", consent: .autoApplyCompatible, channel: .stable,
            installId: "replay-suite", persistenceKey: nil
        )
        XCTAssertTrue(mgr.addTrustedEd25519Key(keyId: "test-key", publicKeyData: priv.publicKey.rawRepresentation))

        let v1 = try makeEd25519Bundle(version: "1.0.0", publishedAt: 10_000, accent: "#111111", privateKey: priv)
        XCTAssertTrue(mgr.activateBundle(v1, nowEpochSeconds: 20_000).ok)
        XCTAssertEqual(mgr.lastPublishedAtEpochSeconds, 10_000)

        // Same version different hash must be rejected with version_replay.
        let replay = try makeEd25519Bundle(version: "1.0.0", publishedAt: 10_000, accent: "#222222", privateKey: priv)
        let replayOutcome = mgr.activateBundle(replay, nowEpochSeconds: 20_000)
        XCTAssertFalse(replayOutcome.ok)
        XCTAssertEqual(replayOutcome.errorCode, "version_replay")

        // Identical re-activation is idempotent and does not overwrite previous rollback slot.
        XCTAssertTrue(mgr.activateBundle(v1, nowEpochSeconds: 20_000).ok)
        XCTAssertNil(mgr.previousVersion)

        // published_in_future (+300 allowed, +301 rejected) and published_at_rollback.
        let future = try makeEd25519Bundle(version: "1.1.0", publishedAt: 20_301, privateKey: priv)
        XCTAssertEqual(mgr.activateBundle(future, nowEpochSeconds: 20_000).errorCode, "published_in_future")
        let futureBoundary = try makeEd25519Bundle(version: "1.1.0", publishedAt: 20_300, privateKey: priv)
        XCTAssertTrue(mgr.activateBundle(futureBoundary, nowEpochSeconds: 20_000).ok)
        XCTAssertEqual(mgr.lastPublishedAtEpochSeconds, 20_300)

        let oldPub = try makeEd25519Bundle(version: "1.2.0", publishedAt: 20_299, privateKey: priv)
        XCTAssertEqual(mgr.activateBundle(oldPub, nowEpochSeconds: 20_000).errorCode, "published_at_rollback")

        // Double rollback never clears an active bundle.
        let secondRollback = mgr.rollback()
        XCTAssertTrue(secondRollback.rolledBack)
        XCTAssertEqual(mgr.activeVersion, "1.0.0")
        let thirdClick = mgr.rollback()
        XCTAssertFalse(thirdClick.rolledBack)
        XCTAssertEqual(mgr.activeVersion, "1.0.0")
        XCTAssertFalse(thirdClick.usingEmbeddedFallback)

        // Consent switch to .disabled clears active/previous, preserves highWater & quarantine, restores theme.
        let theme = GlassTheme(themeMode: .dark, locale: .en)
        theme.applyRuntimeBundle(mgr.activeBundle)
        let revBefore = mgr.revision
        mgr.consent = .disabled
        XCTAssertNil(mgr.activeBundle)
        XCTAssertNil(mgr.previousVersion)
        XCTAssertGreaterThan(mgr.revision, revBefore)
        XCTAssertEqual(mgr.highWaterVersion, "1.1.0")
        theme.applyRuntimeBundle(mgr.activeBundle)
        XCTAssertEqual(theme.accentHex, GlassGeneratedTokens.defaultAccentHex)

        // Explicit disableAndClear also resets circuit breaker and keeps monotonic watermarks.
        mgr.consent = .autoApplyCompatible
        let highWaterBeforeDisable = mgr.highWaterVersion
        mgr.disableAndClear()
        XCTAssertEqual(mgr.consent, .disabled)
        XCTAssertNil(mgr.activeBundle)
        XCTAssertNil(mgr.previousVersion)
        XCTAssertEqual(mgr.highWaterVersion, highWaterBeforeDisable)
        XCTAssertEqual(mgr.lastPublishedAtEpochSeconds, 20_300)

        // Quarantine is exact per bundleId@version (bundle A quarantine does not block bundle B same version).
        let quarantineMgr = GlassResourceManager(sdkVersion: "0.15.16", consent: .autoApplyCompatible, persistenceKey: nil)
        XCTAssertTrue(quarantineMgr.addTrustedEd25519Key(keyId: "test-key", publicKeyData: priv.publicKey.rawRepresentation))
        XCTAssertTrue(quarantineMgr.importStateJSON(#"{"consent":"auto_apply_compatible","channel":"stable","quarantined_versions":["bundleA@2.0.0"]}"#))
        let aBundle = try makeEd25519Bundle(bundleId: "bundleA", version: "2.0.0", publishedAt: 10_000, privateKey: priv)
        let bBundle = try makeEd25519Bundle(bundleId: "bundleB", version: "2.0.0", publishedAt: 10_000, privateKey: priv)
        // Test quarantined bundle A first (highWater still unset so validation reaches quarantine check).
        XCTAssertEqual(quarantineMgr.activateBundle(aBundle, nowEpochSeconds: 20_000).errorCode, "bundle_quarantined")
        XCTAssertTrue(quarantineMgr.activateBundle(bBundle, nowEpochSeconds: 20_000).ok)
    }

    func testPersistenceRoundtripRestoresVerifiedPreviousAndDropsTamperedPrevious() throws {
        let key = "test.glass.resources.\(UUID().uuidString)"
        defer { UserDefaults.standard.removeObject(forKey: key) }

        let priv = Curve25519.Signing.PrivateKey()
        let pubData = priv.publicKey.rawRepresentation
        let mgr = GlassResourceManager(
            sdkVersion: "0.15.16", consent: .autoApplyCompatible, channel: .stable,
            installId: "persist-install", persistenceKey: key
        )
        XCTAssertTrue(mgr.addTrustedEd25519Key(keyId: "test-key", publicKeyData: pubData))
        let v1 = try makeEd25519Bundle(version: "1.0.0", publishedAt: 10_000, privateKey: priv)
        let v2 = try makeEd25519Bundle(version: "1.1.0", publishedAt: 10_500, privateKey: priv)
        XCTAssertTrue(mgr.activateBundle(v1, nowEpochSeconds: 20_000).ok)
        XCTAssertTrue(mgr.activateBundle(v2, nowEpochSeconds: 20_000).ok)
        XCTAssertEqual(mgr.previousVersion, "1.0.0")

        let exported = try XCTUnwrap(mgr.exportStateJSON())
        XCTAssertTrue(exported.contains("previous_bundle_json"))
        XCTAssertTrue(exported.contains("last_published_at_epoch_s"))
        XCTAssertTrue(exported.contains("last_manifest_generated_at"))

        // Fresh instance with same key restores verified active AND previous after adding trusted key.
        let restored = GlassResourceManager(sdkVersion: "0.15.16", installId: "persist-install", persistenceKey: key)
        XCTAssertNil(restored.activeVersion) // not trusted before key registration
        XCTAssertTrue(restored.addTrustedEd25519Key(keyId: "test-key", publicKeyData: pubData))
        XCTAssertEqual(restored.activeVersion, "1.1.0")
        XCTAssertEqual(restored.previousVersion, "1.0.0")
        XCTAssertEqual(restored.installId, mgr.installId)
        XCTAssertEqual(restored.rollback().rolledBack, true)
        XCTAssertEqual(restored.activeVersion, "1.0.0")

        // Tamper previous_bundle_json in serialized state: untrusted previous dropped, active & highWater preserved.
        var obj = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(exported.utf8)) as? [String: Any])
        let prevJSON = try XCTUnwrap(obj["previous_bundle_json"] as? String)
        obj["previous_bundle_json"] = prevJSON.replacingOccurrences(of: "1.0.0", with: "8.8.8")
        let tamperedState = String(decoding: try jsonData(obj), as: UTF8.self)

        let tamperedTarget = GlassResourceManager(
            sdkVersion: "0.15.16", consent: .autoApplyCompatible, persistenceKey: nil
        )
        XCTAssertTrue(tamperedTarget.addTrustedEd25519Key(keyId: "test-key", publicKeyData: pubData))
        XCTAssertTrue(tamperedTarget.importStateJSONVerified(tamperedState, nowEpochSeconds: 20_000))
        XCTAssertEqual(tamperedTarget.activeVersion, "1.1.0")
        XCTAssertNil(tamperedTarget.previousVersion)
        XCTAssertEqual(tamperedTarget.highWaterVersion, "1.1.0")
        XCTAssertEqual(tamperedTarget.lastPublishedAtEpochSeconds, 10_500)
    }

    // MARK: - Offline HTTP manifest -> bundle update loop

    func testOfflineManifestDownloadNotifyAutoAndTamperPaths() async throws {
        let priv = Curve25519.Signing.PrivateKey()
        let pubData = priv.publicKey.rawRepresentation
        let manifestURL = try XCTUnwrap(URL(string: "https://cdn.example.test/manifest.json"))

        func makeRemoteAssets(version: String, generatedAt: UInt64, accent: String) throws -> (Data, Data) {
            let bundle = try makeEd25519Bundle(
                version: version,
                publishedAt: 1_767_000_000,
                expiresAt: 4_000_000_000,
                accent: accent,
                privateKey: priv
            )
            let bundleText = try XCTUnwrap(bundle.toJSONString())
            let bundleData = Data(bundleText.utf8)
            let manifest = try signManifest(
                version: version,
                bundleFile: "bundle.stable.v\(version).json",
                bundleFileSha256: GlassResourceManager.sha256Hex(bundleData),
                bundleSha256: bundle.sha256,
                generatedAt: generatedAt,
                publishedAt: 1_767_000_000,
                expiresAt: 4_000_000_000,
                privateKey: priv
            )
            let manifestText = try XCTUnwrap(manifest.toJSONString())
            return (Data(manifestText.utf8), bundleData)
        }

        let (notifyManifestData, notifyBundleData) = try makeRemoteAssets(
            version: "3.0.0", generatedAt: fixedNow, accent: "#34c759"
        )
        let notifyDownloader: @Sendable (URL) async throws -> Data = { url in
            if url.lastPathComponent.hasSuffix("3.0.0.json") { return notifyBundleData }
            return notifyManifestData
        }

        let notifyMgr = GlassResourceManager(
            sdkVersion: "0.15.16", consent: .notifyOnly, channel: .stable,
            installId: "offline-notify", persistenceKey: nil
        )
        XCTAssertTrue(notifyMgr.addTrustedEd25519Key(keyId: "test-key", publicKeyData: pubData))
        notifyMgr.bundleDownloader = notifyDownloader

        let notifyOutcome = await notifyMgr.checkForUpdates(manifestURL: manifestURL)
        XCTAssertEqual(notifyOutcome, .pendingApproval(version: "3.0.0"))
        XCTAssertNil(notifyMgr.activeVersion) // NotifyOnly must not auto-apply
        XCTAssertNotNil(notifyMgr.pendingManifest)

        // Disabled consent never invokes downloader.
        notifyMgr.consent = .disabled
        let disabledOutcome = await notifyMgr.checkForUpdates(manifestURL: manifestURL)
        XCTAssertEqual(disabledOutcome, .disabled)
        XCTAssertNil(notifyMgr.pendingManifest)

        // Re-fetch with auto policy for full end-to-end apply and tamper rejection.
        let autoMgr = GlassResourceManager(
            sdkVersion: "0.15.16", consent: .autoApplyCompatible, channel: .stable,
            installId: "offline-auto", persistenceKey: nil
        )
        XCTAssertTrue(autoMgr.addTrustedEd25519Key(keyId: "test-key", publicKeyData: pubData))
        autoMgr.bundleDownloader = notifyDownloader

        let applyOutcome = await autoMgr.checkForUpdates(manifestURL: manifestURL)
        XCTAssertEqual(applyOutcome, .applied(version: "3.0.0"))
        XCTAssertEqual(autoMgr.activeVersion, "3.0.0")
        XCTAssertEqual(autoMgr.lastManifestGeneratedAt, fixedNow)

        // Apply the theme via shared root pipeline and check accent applied.
        let theme = GlassTheme(themeMode: .light, locale: .en)
        theme.applyRuntimeBundle(autoMgr.activeBundle)
        XCTAssertEqual(theme.accentHex, "#34c759")

        // Manifest declares a wrong file sha256 -> bundle rejected and active unchanged.
        let badShaManifest = try signManifest(
            version: "3.1.0",
            bundleFile: "bundle.stable.v3.1.0.json",
            bundleFileSha256: String(repeating: "0", count: 64),
            bundleSha256: autoMgr.activeBundle?.sha256 ?? "",
            generatedAt: fixedNow + 100,
            publishedAt: 1_767_000_000,
            expiresAt: 4_000_000_000,
            privateKey: priv
        )
        let badManifestData = Data((try XCTUnwrap(badShaManifest.toJSONString())).utf8)
        autoMgr.bundleDownloader = { url in
            if url.lastPathComponent.hasSuffix("3.1.0.json") { return notifyBundleData }
            return badManifestData
        }

        let badOutcome = await autoMgr.checkForUpdates(manifestURL: manifestURL)
        XCTAssertEqual(badOutcome, .failed("integrity_mismatch"))
        XCTAssertEqual(autoMgr.activeVersion, "3.0.0")

        // NotifyOnly -> user applyPendingUpdate path with good assets.
        let pendingMgr = GlassResourceManager(
            sdkVersion: "0.15.16", consent: .notifyOnly, channel: .stable,
            installId: "offline-pending", persistenceKey: nil
        )
        XCTAssertTrue(pendingMgr.addTrustedEd25519Key(keyId: "test-key", publicKeyData: pubData))
        pendingMgr.bundleDownloader = notifyDownloader
        _ = await pendingMgr.checkForUpdates(manifestURL: manifestURL)
        let didApplyPending = await pendingMgr.applyPendingUpdate()
        XCTAssertTrue(didApplyPending)
        XCTAssertEqual(pendingMgr.activeVersion, "3.0.0")
        XCTAssertNil(pendingMgr.pendingManifest)
    }

    // MARK: - Locked cross-platform state machine & manifest contract

    func testSemVerBoundsBuildMetadataAndIdentifierCharset() throws {
        for bad in [
            "3000000000.0.0", "2147483648.0.0", "1.2147483648.0", "1.2.2147483648",
            "1.2.3+a\\b", "1.2.3+a=b", "1.2.3+a..b", "1.2.3+", "1.2.3+a+b",
            "1.2.3+a b", "1.2.3+a\tb", "1.2.3+a\u{7F}b", "1.2.3+aéb",
            "1.2.3-01", "1.2.3-a..b", "01.2.3", "1.2.3-"
        ] {
            XCTAssertNil(GlassSemVer.parse(bad), "Expected nil for \(bad)")
        }
        for good in [
            "2147483647.0.0", "1.2.3+build.1", "1.2.3+001", "1.2.3+build-01",
            "1.2.3-0", "1.2.3-alpha.1+build.007"
        ] {
            XCTAssertNotNil(GlassSemVer.parse(good), "Expected valid SemVer for \(good)")
        }
        let buildMeta = try XCTUnwrap(GlassSemVer.parse("1.2.3+build.7"))
        let plain = try XCTUnwrap(GlassSemVer.parse("1.2.3"))
        XCTAssertFalse(buildMeta < plain)
        XCTAssertFalse(plain < buildMeta)
    }

    func testManifestFieldValidationAndCanonicalEscaping() throws {
        let priv = Curve25519.Signing.PrivateKey()
        let base = try signManifest(
            version: "1.2.3",
            bundleFile: "bundle.stable.v1.2.3.json",
            bundleFileSha256: String(repeating: "a", count: 64),
            bundleSha256: String(repeating: "B", count: 64),
            generatedAt: fixedNow,
            publishedAt: fixedNow - 10,
            privateKey: priv
        )
        let baseObj = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(try XCTUnwrap(base.toJSONString()).utf8)) as? [String: Any])

        func mutated(_ key: String, _ value: Any?) throws -> Data {
            var copy = baseObj
            copy[key] = value
            return try jsonData(copy)
        }

        // key_id must exist and be non-blank after trimming.
        XCTAssertNil(GlassRuntimeResourceManifest.fromJSON(try mutated("key_id", nil)))
        XCTAssertNil(GlassRuntimeResourceManifest.fromJSON(try mutated("key_id", NSNull())))
        XCTAssertNil(GlassRuntimeResourceManifest.fromJSON(try mutated("key_id", "")))
        XCTAssertNil(GlassRuntimeResourceManifest.fromJSON(try mutated("key_id", " \n\t ")))

        // channel must be exact lowercase literal.
        for badChannel in ["Stable", " stable ", "BETA", "Canary"] {
            XCTAssertNil(GlassRuntimeResourceManifest.fromJSON(try mutated("channel", badChannel)))
        }

        // Both sha fields must be 64 hex characters (uppercase allowed).
        for badSha in [String(repeating: "a", count: 63), String(repeating: "g", count: 64), "abcd"] {
            XCTAssertNil(GlassRuntimeResourceManifest.fromJSON(try mutated("bundle_sha256", badSha)))
            XCTAssertNil(GlassRuntimeResourceManifest.fromJSON(try mutated("bundle_file_sha256", badSha)))
        }
        XCTAssertNotNil(GlassRuntimeResourceManifest.fromJSON(try mutated("bundle_sha256", String(repeating: "F", count: 64))))

        // bundle_file strict pattern ^[A-Za-z0-9][A-Za-z0-9._-]*\.json$ and <= 128 bytes.
        for badFile in [
            "../evil.json", "sub/dir.json", "a\\b.json", ".hidden.json",
            "bad name.json", "bad.json?x=1", "é.json", "a.exe",
            String(repeating: "a", count: 124) + ".json"
        ] {
            XCTAssertFalse(GlassRuntimeResourceManifest.isValidBundleFileName(badFile), badFile)
            XCTAssertNil(GlassRuntimeResourceManifest.fromJSON(try mutated("bundle_file", badFile)), badFile)
        }
        XCTAssertTrue(GlassRuntimeResourceManifest.isValidBundleFileName("A_1-.json"))
        XCTAssertFalse(GlassRuntimeResourceManifest.isValidBundleFileName("a..b.json"))
        XCTAssertTrue(GlassRuntimeResourceManifest.isValidBundleFileName(String(repeating: "a", count: 123) + ".json"))

        // All 13 canonical value fields go through escapeCanonical (and normal values stay byte-identical).
        let escaped = GlassRuntimeResourceManifest(
            generatedAtEpochSeconds: fixedNow,
            keyId: "kid=one\\two\nline",
            bundleFile: "bundle.stable.v1.2.3.json",
            bundleFileSha256: "ab=cd\\ef",
            bundleSha256: String(repeating: "b", count: 64),
            version: "1.2.3=x\\y",
            minSdkVersion: "0.15.0",
            maxSdkVersion: "2.0.0\n",
            rolloutPercent: 100,
            publishedAtEpochSeconds: fixedNow,
            signature: String(repeating: "0", count: 128)
        )
        let lines = escaped.canonicalPayload().split(separator: "\n", omittingEmptySubsequences: false).map(String.init)
        XCTAssertEqual(lines.count, 14)
        XCTAssertTrue(lines.contains("key_id=kid\\=one\\\\two\\nline"))
        XCTAssertTrue(lines.contains("file_sha256=ab\\=cd\\\\ef"))
        XCTAssertTrue(lines.contains("version=1.2.3\\=x\\\\y"))
        XCTAssertTrue(lines.contains("max_sdk=2.0.0\\n"))
    }

    func testBundleSchemaOverflowTierUniquenessAndQuarantinePriority() throws {
        var schemaObj: [String: Any] = [
            "schema_version": 1, "bundle_id": "schema-check", "version": "1.0.0",
            "min_sdk_version": "0.15.0", "sha256": "00"
        ]
        schemaObj["schema_version"] = 4_294_967_297 // UInt32.max + 1
        XCTAssertNil(GlassRuntimeResourceBundle.fromJSON(try jsonData(schemaObj)))
        schemaObj["schema_version"] = 1.5
        XCTAssertNil(GlassRuntimeResourceBundle.fromJSON(try jsonData(schemaObj)))
        schemaObj["schema_version"] = true
        XCTAssertNil(GlassRuntimeResourceBundle.fromJSON(try jsonData(schemaObj)))
        schemaObj["schema_version"] = 4_294_967_295
        XCTAssertNotNil(GlassRuntimeResourceBundle.fromJSON(try jsonData(schemaObj)))

        let duplicateTierJSON = """
        {
          "schema_version": 1, "bundle_id": "dup-json", "version": "1.0.0",
          "min_sdk_version": "0.15.0", "sha256": "00",
          "tier_overrides": [{"surface": "panel"}, {"surface": "panel"}]
        }
        """
        XCTAssertNil(GlassRuntimeResourceBundle.fromJSON(duplicateTierJSON))

        // Programmatically constructed duplicate tier surface rejected before canonicalization.
        let secret = Data("tier-secret".utf8)
        let tiers = [
            GlassTierOverride(surface: .panel, lightAlpha: 0.5),
            GlassTierOverride(surface: .panel, darkAlpha: 0.4)
        ]
        let draft = GlassRuntimeResourceBundle(
            bundleId: "dup-tier-prog", version: "1.0.0", minSdkVersion: "0.15.0",
            sha256: "", signatureAlg: "hmac-sha256", tierOverrides: tiers
        )
        let payload = Data(draft.canonicalPayload().utf8)
        let bundle = GlassRuntimeResourceBundle(
            bundleId: draft.bundleId, version: draft.version, minSdkVersion: draft.minSdkVersion,
            sha256: GlassResourceManager.sha256Hex(payload), signatureAlg: "hmac-sha256",
            signature: GlassResourceManager.hmacSha256Hex(key: secret, message: payload),
            tierOverrides: tiers
        )
        let hmacMgr = GlassResourceManager(sdkVersion: "0.15.16", consent: .autoApplyCompatible, persistenceKey: nil)
        let dupOutcome = hmacMgr.activateBundle(bundle, hmacSecret: secret, nowEpochSeconds: fixedNow)
        XCTAssertFalse(dupOutcome.ok)
        XCTAssertEqual(dupOutcome.errorCode, "invalid_tier_surface")

        // Quarantine wins over high-water / version_replay and idempotent paths.
        let priv = Curve25519.Signing.PrivateKey()
        let qMgr = GlassResourceManager(
            sdkVersion: "0.15.16", consent: .autoApplyCompatible, channel: .stable,
            persistenceKey: nil
        )
        XCTAssertTrue(qMgr.addTrustedEd25519Key(keyId: "test-key", publicKeyData: priv.publicKey.rawRepresentation))
        let state: [String: Any] = [
            "consent": "auto_apply_compatible",
            "high_water_version": "1.0.0",
            "quarantined_versions": ["bundleA@1.0.0"]
        ]
        XCTAssertTrue(qMgr.importStateJSON(String(decoding: try jsonData(state), as: UTF8.self)))
        let quarantined = try makeEd25519Bundle(bundleId: "bundleA", version: "1.0.0", privateKey: priv)
        let qOutcome = qMgr.activateBundle(quarantined, nowEpochSeconds: fixedNow)
        XCTAssertFalse(qOutcome.ok)
        XCTAssertEqual(qOutcome.errorCode, "bundle_quarantined")
    }

    func testIdempotentReactivationPreservesPreviousAndIgnoresShaCase() throws {
        let priv = Curve25519.Signing.PrivateKey()
        let mgr = GlassResourceManager(
            sdkVersion: "0.15.16", consent: .autoApplyCompatible, channel: .stable,
            persistenceKey: nil
        )
        XCTAssertTrue(mgr.addTrustedEd25519Key(keyId: "test-key", publicKeyData: priv.publicKey.rawRepresentation))
        let v1 = try makeEd25519Bundle(version: "1.0.0", publishedAt: 10_000, privateKey: priv)
        let v2 = try makeEd25519Bundle(version: "1.1.0", publishedAt: 11_000, privateKey: priv)
        XCTAssertTrue(mgr.activateBundle(v1, nowEpochSeconds: 20_000).ok)
        XCTAssertTrue(mgr.activateBundle(v2, nowEpochSeconds: 20_000).ok)
        XCTAssertEqual(mgr.previousVersion, "1.0.0")

        let upperShaV2 = GlassRuntimeResourceBundle(
            schemaVersion: v2.schemaVersion, bundleId: v2.bundleId, version: v2.version,
            minSdkVersion: v2.minSdkVersion, maxSdkVersion: v2.maxSdkVersion,
            channel: v2.channel, rolloutPercent: v2.rolloutPercent,
            publishedAtEpochSeconds: v2.publishedAtEpochSeconds,
            expiresAtEpochSeconds: v2.expiresAtEpochSeconds, keyId: v2.keyId,
            sha256: v2.sha256.uppercased(), signatureAlg: v2.signatureAlg, signature: v2.signature,
            accentDefault: v2.accentDefault, lightColorOverrides: v2.lightColorOverrides,
            darkColorOverrides: v2.darkColorOverrides, opticsOverrides: v2.opticsOverrides,
            tierOverrides: v2.tierOverrides, customIcons: v2.customIcons, cssVarOverrides: v2.cssVarOverrides
        )
        let reactivate = mgr.activateBundle(upperShaV2, nowEpochSeconds: 20_000)
        XCTAssertTrue(reactivate.ok)
        XCTAssertEqual(reactivate.previousVersion, "1.0.0")
        XCTAssertEqual(mgr.previousVersion, "1.0.0")
        XCTAssertEqual(mgr.activeVersion, "1.1.0")

        let rb = mgr.rollback()
        XCTAssertTrue(rb.rolledBack)
        XCTAssertEqual(mgr.activeVersion, "1.0.0")
    }

    func testManifestKeyIdExactLookupAndReplayAndGeneratedAtRules() throws {
        let privA = Curve25519.Signing.PrivateKey()
        let privB = Curve25519.Signing.PrivateKey()
        let multiKeyMgr = GlassResourceManager(
            sdkVersion: "0.15.16", consent: .autoApplyCompatible, channel: .stable,
            persistenceKey: nil
        )
        XCTAssertTrue(multiKeyMgr.addTrustedEd25519Key(keyId: "key-a", publicKeyData: privA.publicKey.rawRepresentation))
        XCTAssertTrue(multiKeyMgr.addTrustedEd25519Key(keyId: "key-b", publicKeyData: privB.publicKey.rawRepresentation))
        let url = try XCTUnwrap(URL(string: "https://example.com/manifest.json"))

        func check(_ m: GlassRuntimeResourceManifest, on mgr: GlassResourceManager) -> Result<GlassManifestCandidate, GlassResourceVerificationError> {
            let raw = m.toJSONString() ?? ""
            return mgr.verifyManifest(raw, manifestURL: url, nowEpochSeconds: TimeInterval(fixedNow))
        }
        func makeM(
            version: String = "1.5.0",
            generatedAt: UInt64? = nil,
            keyId: String = "key-a",
            bundleSha: String? = nil,
            privateKey: Curve25519.Signing.PrivateKey
        ) throws -> GlassRuntimeResourceManifest {
            try signManifest(
                version: version,
                bundleFile: "bundle.stable.v1.5.0.json",
                bundleFileSha256: String(repeating: "a", count: 64),
                bundleSha256: bundleSha ?? String(repeating: "b", count: 64),
                generatedAt: generatedAt ?? (fixedNow - 100),
                publishedAt: fixedNow - 200,
                keyId: keyId,
                privateKey: privateKey
            )
        }

        // Trimmed non-empty key_id resolves keyring entry while signature covers raw canonical payload.
        let paddedKeyManifest = try makeM(keyId: " key-a ", privateKey: privA)
        switch check(paddedKeyManifest, on: multiKeyMgr) {
        case .success: break
        case .failure(let err): XCTFail("Trimmed key_id should resolve, got \(err.code)")
        }
        assertManifestFails(check(try makeM(keyId: "missing-key", privateKey: privA), on: multiKeyMgr), code: "invalid_signature")
        // key_id points to key-b but signed by key-a: other key in ring must NOT rescue it.
        assertManifestFails(check(try makeM(keyId: "key-b", privateKey: privA), on: multiKeyMgr), code: "invalid_manifest_signature")

        // Empty key_id rejected even when keyring has exactly one key (never falls back).
        let singleMgr = GlassResourceManager(sdkVersion: "0.15.16", consent: .autoApplyCompatible, persistenceKey: nil)
        XCTAssertTrue(singleMgr.addTrustedEd25519Key(keyId: "key-a", publicKeyData: privA.publicKey.rawRepresentation))
        let emptyKid = try makeM(keyId: "", privateKey: privA)
        if case .success = check(emptyKid, on: singleMgr) {
            XCTFail("Empty key_id must never fall back to sole trusted key")
        }

        // High-water / same-version precedence replay and generated_at monotonic rules.
        let mgr = GlassResourceManager(
            sdkVersion: "0.15.16", consent: .autoApplyCompatible, channel: .stable,
            persistenceKey: nil
        )
        XCTAssertTrue(mgr.addTrustedEd25519Key(keyId: "key-a", publicKeyData: privA.publicKey.rawRepresentation))
        XCTAssertTrue(mgr.importStateJSON(#"{"last_manifest_generated_at":5000}"#))
        let activeBundle = try makeEd25519Bundle(version: "1.2.3", publishedAt: 10_000, accent: "#123456", privateKey: privA, keyId: "key-a")
        XCTAssertTrue(mgr.activateBundle(activeBundle, nowEpochSeconds: fixedNow).ok)
        XCTAssertEqual(mgr.highWaterVersion, "1.2.3")

        // Same version precedence (with build metadata) but different sha -> version_replay.
        assertManifestFails(check(try makeM(version: "1.2.3+meta", generatedAt: 6001, bundleSha: String(repeating: "c", count: 64), privateKey: privA), on: mgr), code: "version_replay")
        // Same version precedence + identical sha (case-insensitive) -> idempotent pass.
        let idemMeta = try makeM(version: "1.2.3+meta", generatedAt: 6001, bundleSha: activeBundle.sha256.uppercased(), privateKey: privA)
        if case .failure(let err) = check(idemMeta, on: mgr) { XCTFail("Expected idempotent pass, got \(err.code)") }
        // Below high-water -> existing high_water downgrade code.
        assertManifestFails(check(try makeM(version: "1.2.2", generatedAt: 6002, privateKey: privA), on: mgr), code: "manifest_rollback")

        // generated_at < watermark rejected even with same active sha.
        assertManifestFails(check(try makeM(version: "1.2.3", generatedAt: 4999, bundleSha: activeBundle.sha256, privateKey: privA), on: mgr), code: "manifest_stale_generated_at")
        // generated_at == watermark passes freshness even for a different bundle sha (same-second release).
        if case .failure(let err) = check(try makeM(version: "1.3.0", generatedAt: 5000, bundleSha: String(repeating: "d", count: 64), privateKey: privA), on: mgr) { XCTFail("Expected == generated_at newer version pass, got \(err.code)") }
        let equalGenSameSha = try makeM(version: "1.2.3", generatedAt: 5000, bundleSha: activeBundle.sha256, privateKey: privA)
        if case .failure(let err) = check(equalGenSameSha, on: mgr) { XCTFail("Expected == generated_at same sha pass, got \(err.code)") }

        // High-water equal version with no active bundle -> version_replay (not idempotent).
        let noActiveMgr = GlassResourceManager(sdkVersion: "0.15.16", consent: .autoApplyCompatible, persistenceKey: nil)
        XCTAssertTrue(noActiveMgr.addTrustedEd25519Key(keyId: "key-a", publicKeyData: privA.publicKey.rawRepresentation))
        XCTAssertTrue(noActiveMgr.importStateJSON(#"{"high_water_version":"2.0.0","last_manifest_generated_at":10}"#))
        assertManifestFails(check(try makeM(version: "2.0.0", generatedAt: 6000, privateKey: privA), on: noActiveMgr), code: "version_replay")
    }

    func testFailedBundleDownloadDoesNotFreezeLaterWatermarkUpdates() async throws {
        let key = "test.glass.watermark.\(UUID().uuidString)"
        defer { UserDefaults.standard.removeObject(forKey: key) }

        let priv = Curve25519.Signing.PrivateKey()
        let pubData = priv.publicKey.rawRepresentation
        let manifestURL = try XCTUnwrap(URL(string: "https://cdn.example.test/manifest.json"))

        func remotePair(version: String, generatedAt: UInt64, publishedAt: UInt64 = 1_767_000_000, accent: String) throws -> (Data, Data, GlassRuntimeResourceBundle) {
            let bundle = try makeEd25519Bundle(version: version, publishedAt: publishedAt, accent: accent, privateKey: priv)
            let bundleText = try XCTUnwrap(bundle.toJSONString())
            let bundleData = Data(bundleText.utf8)
            let manifest = try signManifest(
                version: version,
                bundleFile: "bundle.stable.v\(version).json",
                bundleFileSha256: GlassResourceManager.sha256Hex(bundleData),
                bundleSha256: bundle.sha256,
                generatedAt: generatedAt,
                publishedAt: publishedAt,
                privateKey: priv
            )
            return (Data(try XCTUnwrap(manifest.toJSONString()).utf8), bundleData, bundle)
        }

        let mgr = GlassResourceManager(
            sdkVersion: "0.15.16", consent: .autoApplyCompatible, channel: .stable,
            installId: "anti-freeze", persistenceKey: key
        )
        XCTAssertTrue(mgr.addTrustedEd25519Key(keyId: "test-key", publicKeyData: pubData))
        XCTAssertTrue(mgr.importStateJSON(#"{"last_manifest_generated_at":1000}"#))
        mgr.clearQuarantine() // persist initial watermark
        XCTAssertEqual(mgr.lastManifestGeneratedAt, 1000)

        let box = DownloadScriptBox()
        let badGenHigh: UInt64 = 9000
        let (_, _, badBundle) = try remotePair(version: "1.1.0", generatedAt: badGenHigh, accent: "#ff0000")
        // Declare a wrong bundle_file_sha256 (properly signed) so bundle fetch runs and fails integrity_mismatch.
        let badSigned = try signManifest(
            version: "1.1.0",
            bundleFile: "bundle.stable.v1.1.0.json",
            bundleFileSha256: String(repeating: "0", count: 64),
            bundleSha256: badBundle.sha256,
            generatedAt: badGenHigh,
            publishedAt: 1_767_000_000,
            privateKey: priv
        )
        box.manifestData = Data(try XCTUnwrap(badSigned.toJSONString()).utf8)
        box.bundlesByName["bundle.stable.v1.1.0.json"] = Data(badBundle.toJSONString()!.utf8)
        mgr.bundleDownloader = { url in
            if url.lastPathComponent == "manifest.json" { return box.manifestData }
            if box.failingBundleNames.contains(url.lastPathComponent) {
                throw URLError(.cannotConnectToHost)
            }
            guard let data = box.bundlesByName[url.lastPathComponent] else { throw URLError(.fileDoesNotExist) }
            return data
        }

        let failedOutcome = await mgr.checkForUpdates(manifestURL: manifestURL)
        XCTAssertEqual(failedOutcome, .failed("integrity_mismatch"))
        XCTAssertEqual(mgr.lastManifestGeneratedAt, 1000)
        XCTAssertNil(mgr.activeVersion)

        // Also simulate thrown network error on a higher generated_at manifest -> watermark unchanged.
        let (errManifestData, errBundleData, _) = try remotePair(version: "1.1.1", generatedAt: 9500, accent: "#ff1111")
        box.manifestData = errManifestData
        box.bundlesByName["bundle.stable.v1.1.1.json"] = errBundleData
        box.failingBundleNames.insert("bundle.stable.v1.1.1.json")
        let thrownOutcome = await mgr.checkForUpdates(manifestURL: manifestURL)
        XCTAssertEqual(thrownOutcome, .failed("network_error"))
        XCTAssertEqual(mgr.lastManifestGeneratedAt, 1000)

        // Fresh persisted instance must NOT have observed the failed 9000/9500 watermarks.
        let persistedBefore = GlassResourceManager(sdkVersion: "0.15.16", persistenceKey: key)
        XCTAssertEqual(persistedBefore.lastManifestGeneratedAt, 1000)

        // Smaller generated_at (between 1000 and 9000) with valid assets now succeeds and advances watermark.
        let (goodManifestData, goodBundleData, _) = try remotePair(version: "1.0.5", generatedAt: 5000, accent: "#00ff00")
        box.manifestData = goodManifestData
        box.bundlesByName["bundle.stable.v1.0.5.json"] = goodBundleData
        let goodOutcome = await mgr.checkForUpdates(manifestURL: manifestURL)
        XCTAssertEqual(goodOutcome, .applied(version: "1.0.5"))
        XCTAssertEqual(mgr.activeVersion, "1.0.5")
        XCTAssertEqual(mgr.lastManifestGeneratedAt, 5000)
        let persistedAfter = GlassResourceManager(sdkVersion: "0.15.16", persistenceKey: key)
        XCTAssertEqual(persistedAfter.lastManifestGeneratedAt, 5000)

        // BOM-prefixed raw bundle bytes are hashed raw, then BOM stripped before JSON parsing.
        let (_, bomBundleData, _) = try remotePair(version: "1.0.6", generatedAt: 5001, accent: "#0000ff")
        var bomBytes = Data([0xEF, 0xBB, 0xBF])
        bomBytes.append(bomBundleData)
        let bomManifest = try signManifest(
            version: "1.0.6", bundleFile: "bundle.stable.v1.0.6.json",
            bundleFileSha256: GlassResourceManager.sha256Hex(bomBytes),
            bundleSha256: GlassRuntimeResourceBundle.fromJSON(bomBundleData)?.sha256 ?? "",
            generatedAt: 5001, publishedAt: 1_767_000_000, privateKey: priv
        )
        box.manifestData = Data(try XCTUnwrap(bomManifest.toJSONString()).utf8)
        box.bundlesByName["bundle.stable.v1.0.6.json"] = bomBytes
        let bomOutcome = await mgr.checkForUpdates(manifestURL: manifestURL)
        XCTAssertEqual(bomOutcome, .applied(version: "1.0.6"))
        XCTAssertEqual(mgr.lastManifestGeneratedAt, 5001)

        // NotifyOnly parks pendingManifest without advancing watermark until applyPendingUpdate succeeds.
        let notifyMgr = GlassResourceManager(
            sdkVersion: "0.15.16", consent: .notifyOnly, channel: .stable,
            persistenceKey: nil
        )
        XCTAssertTrue(notifyMgr.addTrustedEd25519Key(keyId: "test-key", publicKeyData: pubData))
        let (nManifest, nBundle, _) = try remotePair(version: "2.0.0", generatedAt: 7777, accent: "#123123")
        notifyMgr.bundleDownloader = { url in
            url.lastPathComponent == "manifest.json" ? nManifest : nBundle
        }
        let pendingOutcome = await notifyMgr.checkForUpdates(manifestURL: manifestURL)
        XCTAssertEqual(pendingOutcome, .pendingApproval(version: "2.0.0"))
        XCTAssertEqual(notifyMgr.lastManifestGeneratedAt, 0)
        XCTAssertNotNil(notifyMgr.pendingManifest)
        let didApplyPendingNotify = await notifyMgr.applyPendingUpdate()
        XCTAssertTrue(didApplyPendingNotify)
        XCTAssertEqual(notifyMgr.lastManifestGeneratedAt, 7777)
        XCTAssertEqual(notifyMgr.activeVersion, "2.0.0")
    }

    func testPersistedHighWaterMonotonicAndDownloadURLSafety() throws {
        let key = "test.glass.monotonic.\(UUID().uuidString)"
        defer { UserDefaults.standard.removeObject(forKey: key) }

        let mgr = GlassResourceManager(
            sdkVersion: "0.15.16", consent: .autoApplyCompatible, persistenceKey: key
        )
        XCTAssertTrue(mgr.importStateJSON(#"{"high_water_version":"5.0.0","last_manifest_generated_at":8000,"last_published_at_epoch_s":9000}"#))
        mgr.clearQuarantine() // triggers persistIfConfigured without changing watermarks

        let restored = GlassResourceManager(sdkVersion: "0.15.16", persistenceKey: key)
        XCTAssertEqual(restored.highWaterVersion, "5.0.0")
        XCTAssertEqual(restored.lastManifestGeneratedAt, 8000)
        XCTAssertEqual(restored.lastPublishedAtEpochSeconds, 9000)

        XCTAssertTrue(restored.importStateJSON(#"{"high_water_version":"4.0.0","last_manifest_generated_at":7000,"last_published_at_epoch_s":8000}"#))
        XCTAssertEqual(restored.highWaterVersion, "5.0.0")
        XCTAssertEqual(restored.lastManifestGeneratedAt, 8000)
        XCTAssertEqual(restored.lastPublishedAtEpochSeconds, 9000)
        XCTAssertTrue(restored.importStateJSON(#"{"high_water_version":"5.1.0","last_manifest_generated_at":8500}"#))
        XCTAssertEqual(restored.highWaterVersion, "5.1.0")
        XCTAssertEqual(restored.lastManifestGeneratedAt, 8500)

        // Download URL allowlist: https ok; http only 127.0.0.1/localhost (never [::1]).
        XCTAssertTrue(GlassResourceManager.isAllowedDownloadURL(try XCTUnwrap(URL(string: "https://example.com/b.json"))))
        XCTAssertTrue(GlassResourceManager.isAllowedDownloadURL(try XCTUnwrap(URL(string: "http://127.0.0.1/b.json"))))
        XCTAssertTrue(GlassResourceManager.isAllowedDownloadURL(try XCTUnwrap(URL(string: "http://localhost:8080/b.json"))))
        XCTAssertFalse(GlassResourceManager.isAllowedDownloadURL(try XCTUnwrap(URL(string: "http://example.com/b.json"))))
        XCTAssertFalse(GlassResourceManager.isAllowedDownloadURL(try XCTUnwrap(URL(string: "http://[::1]:8080/b.json"))))
    }

    // MARK: - Observation form validator & layered theme optics

    func testFormValidatorObservationAndUserOpticsLayerPreserved() throws {
        let validator = GlassFormValidator()
        XCTAssertTrue(validator.isValid)
        let box = ObservationChangeBox()
        withObservationTracking {
            _ = validator.isValid
        } onChange: {
            box.count += 1
        }
        validator.validateRequired(field: "title", value: "   ", message: "标题必填")
        XCTAssertEqual(box.count, 1)
        XCTAssertFalse(validator.isValid)
        XCTAssertEqual(validator.errorFor(field: "title"), "标题必填")
        validator.validateRule(field: "title", condition: true, message: "标题必填")
        XCTAssertTrue(validator.isValid)
        validator.validateRequired(field: "title", value: "", message: "标题必填")
        validator.clear()
        XCTAssertTrue(validator.isValid)

        // User `setOptics` is never clobbered by runtime bundle apply or removal.
        let theme = GlassTheme(themeMode: .dark)
        var userOptics = GlassOpticsEngine.optics(for: .panel)
        userOptics.dispersion = 0.91
        theme.setOptics(userOptics, for: .panel)

        let bundle = GlassRuntimeResourceBundle(
            bundleId: "optics-layer", version: "2.0.0", minSdkVersion: "0.15.0",
            sha256: "00", opticsOverrides: ["dispersion": 0.11]
        )
        theme.applyRuntimeBundle(bundle)
        XCTAssertEqual(theme.optics(for: .panel).dispersion, 0.91, accuracy: 0.0001)
        // Non-user-overridden surface still receives runtime optics values.
        XCTAssertEqual(theme.optics(for: .capsule).dispersion, 0.11, accuracy: 0.0001)
        theme.applyRuntimeBundle(nil)
        XCTAssertEqual(theme.optics(for: .panel).dispersion, 0.91, accuracy: 0.0001)
        theme.resetOptics(for: .panel)
        XCTAssertNotEqual(theme.optics(for: .panel).dispersion, 0.91, accuracy: 0.0001)

        // Hex / CSS color parsing tolerates bad strings without crashing.
        XCTAssertNil(GlassResolvedColors.parseCssColor("not-a-color"))
        XCTAssertNil(GlassResolvedColors.parseCssColor("#12345"))
        XCTAssertNotNil(GlassResolvedColors.parseCssColor("#abc"))
        XCTAssertNotNil(GlassResolvedColors.parseCssColor("rgba(10, 20, 30, 0.5)"))
    }
}
