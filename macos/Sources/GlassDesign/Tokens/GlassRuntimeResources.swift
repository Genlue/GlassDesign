import CryptoKit
import Foundation
import GlassCore
import Observation
import SwiftUI

/// Current runtime resource schema supported by this SDK.
public let glassRuntimeResourceSchemaVersion: UInt32 = 1

public enum GlassRolloutChannel: String, Sendable, CaseIterable {
    case stable
    case beta
    case canary
}

public enum GlassResourceConsent: Sendable, Equatable {
    case disabled
    case notifyOnly
    case autoApplyCompatible
}

public struct GlassTierOverride: Sendable, Equatable {
    public let surface: FfiSurfaceKind
    public let lightAlpha: Double?
    public let darkAlpha: Double?
    public let blur: Double?
    public let saturate: Double?

    public init(
        surface: FfiSurfaceKind,
        lightAlpha: Double? = nil,
        darkAlpha: Double? = nil,
        blur: Double? = nil,
        saturate: Double? = nil
    ) {
        self.surface = surface
        self.lightAlpha = lightAlpha
        self.darkAlpha = darkAlpha
        self.blur = blur
        self.saturate = saturate
    }
}

public struct GlassRuntimeResourceBundle: Sendable, Equatable {
    public let schemaVersion: UInt32
    public let bundleId: String
    public let version: String
    public let minSdkVersion: String
    public let maxSdkVersion: String?
    public let channel: GlassRolloutChannel
    public let rolloutPercent: UInt8
    public let publishedAtEpochSeconds: UInt64
    public let sha256: String
    public let signatureAlg: String
    public let signature: String
    public let accentDefault: String?
    public let lightColorOverrides: [String: String]
    public let darkColorOverrides: [String: String]
    public let opticsOverrides: [String: Double]
    public let tierOverrides: [GlassTierOverride]
    public let customIcons: [String: String]
    public let cssVarOverrides: [String: String]

    public init(
        schemaVersion: UInt32 = glassRuntimeResourceSchemaVersion,
        bundleId: String,
        version: String,
        minSdkVersion: String,
        maxSdkVersion: String? = nil,
        channel: GlassRolloutChannel = .stable,
        rolloutPercent: UInt8 = 100,
        publishedAtEpochSeconds: UInt64 = 0,
        sha256: String,
        signatureAlg: String = "hmac-sha256",
        signature: String = "",
        accentDefault: String? = nil,
        lightColorOverrides: [String: String] = [:],
        darkColorOverrides: [String: String] = [:],
        opticsOverrides: [String: Double] = [:],
        tierOverrides: [GlassTierOverride] = [],
        customIcons: [String: String] = [:],
        cssVarOverrides: [String: String] = [:]
    ) {
        self.schemaVersion = schemaVersion
        self.bundleId = bundleId
        self.version = version
        self.minSdkVersion = minSdkVersion
        self.maxSdkVersion = maxSdkVersion
        self.channel = channel
        self.rolloutPercent = rolloutPercent
        self.publishedAtEpochSeconds = publishedAtEpochSeconds
        self.sha256 = sha256
        self.signatureAlg = signatureAlg
        self.signature = signature
        self.accentDefault = accentDefault
        self.lightColorOverrides = lightColorOverrides
        self.darkColorOverrides = darkColorOverrides
        self.opticsOverrides = opticsOverrides
        self.tierOverrides = tierOverrides
        self.customIcons = customIcons
        self.cssVarOverrides = cssVarOverrides
    }

    /// Canonical payload matching `glass-core::runtime_resources` and `scripts/build-resource-bundle.mjs`.
    public func canonicalPayload() -> String {
        var out = ""
        out += "schema=\(schemaVersion)\n"
        out += "id=\(bundleId)\n"
        out += "version=\(version)\n"
        out += "min_sdk=\(minSdkVersion)\n"
        out += "max_sdk=\(maxSdkVersion ?? "")\n"
        out += "channel=\(channel.rawValue)\n"
        out += "rollout=\(rolloutPercent)\n"
        out += "published_at=\(publishedAtEpochSeconds)\n"
        out += "accent=\(accentDefault ?? "")\n"

        for key in lightColorOverrides.keys.sorted() {
            out += "light.\(key)=\(lightColorOverrides[key] ?? "")\n"
        }
        for key in darkColorOverrides.keys.sorted() {
            out += "dark.\(key)=\(darkColorOverrides[key] ?? "")\n"
        }
        let posix = Locale(identifier: "en_US_POSIX")
        for key in opticsOverrides.keys.sorted() {
            let v = opticsOverrides[key] ?? 0
            out += "optics.\(key)=\(String(format: "%.6f", locale: posix, v))\n"
        }
        for t in tierOverrides.sorted(by: { surfaceKey($0.surface) < surfaceKey($1.surface) }) {
            let fmt: (Double?) -> String = { $0.map { String(format: "%.4f", locale: posix, $0) } ?? "" }
            out += "tier.\(surfaceKey(t.surface))=\(fmt(t.lightAlpha)),\(fmt(t.darkAlpha)),\(fmt(t.blur)),\(fmt(t.saturate))\n"
        }
        for key in customIcons.keys.sorted() {
            out += "icon.\(key)=\(customIcons[key] ?? "")\n"
        }
        for key in cssVarOverrides.keys.sorted() {
            out += "css.\(key)=\(cssVarOverrides[key] ?? "")\n"
        }
        return out
    }

    private func surfaceKey(_ s: FfiSurfaceKind) -> String {
        switch s {
        case .chrome: return "chrome"
        case .panel: return "panel"
        case .capsule: return "capsule"
        case .dock: return "dock"
        case .menu: return "menu"
        case .toast: return "toast"
        case .sheet: return "sheet"
        case .thumb: return "thumb"
        }
    }

    private static func parseSurfaceKind(_ raw: String) -> FfiSurfaceKind? {
        switch raw.lowercased() {
        case "chrome": return .chrome
        case "panel": return .panel
        case "capsule": return .capsule
        case "dock": return .dock
        case "menu": return .menu
        case "toast": return .toast
        case "sheet": return .sheet
        case "thumb": return .thumb
        default: return nil
        }
    }

    /// Deserializes a JSON runtime resource bundle produced by `scripts/build-resource-bundle.mjs`.
    /// Supports both tuple arrays (`[["k","v"]]`) and object maps (`{"k":"v"}`) for overrides.
    public static func fromJSON(_ rawString: String) -> GlassRuntimeResourceBundle? {
        fromJSON(Data(rawString.utf8))
    }

    public static func fromJSON(_ data: Data) -> GlassRuntimeResourceBundle? {
        guard let root = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else {
            return nil
        }
        guard let schemaNum = asRealNumber(root["schema_version"]),
              let bundleId = root["bundle_id"] as? String,
              let version = root["version"] as? String,
              let minSdkVersion = root["min_sdk_version"] as? String,
              let sha256 = root["sha256"] as? String else {
            return nil
        }
        let maxSdkVersion = root["max_sdk_version"] as? String
        let channelRaw = (root["channel"] as? String)?.lowercased() ?? "stable"
        let channel = GlassRolloutChannel(rawValue: channelRaw) ?? .stable
        let rolloutPercent = UInt8(clamping: asRealNumber(root["rollout_percent"])?.intValue ?? 100)
        let publishedAt = asRealNumber(root["published_at_epoch_s"])?.uint64Value ?? 0
        let signatureAlg = root["signature_alg"] as? String ?? "none"
        let signature = root["signature"] as? String ?? ""
        let accentDefault = root["accent_default"] as? String

        guard let lightColors = parseStringDict(root["light_color_overrides"]),
              let darkColors = parseStringDict(root["dark_color_overrides"]),
              let optics = parseDoubleDict(root["optics_overrides"]),
              let customIcons = parseStringDict(root["custom_icons"]),
              let cssVars = parseStringDict(root["css_var_overrides"]) else {
            return nil
        }

        var tiers: [GlassTierOverride] = []
        if let rawTiers = root["tier_overrides"], !(rawTiers is NSNull) {
            guard let list = rawTiers as? [[String: Any]] else { return nil }
            for item in list {
                guard let sRaw = item["surface"] as? String,
                      let surface = parseSurfaceKind(sRaw) else { return nil }
                tiers.append(GlassTierOverride(
                    surface: surface,
                    lightAlpha: (item["light_alpha"] as? NSNumber)?.doubleValue,
                    darkAlpha: (item["dark_alpha"] as? NSNumber)?.doubleValue,
                    blur: (item["blur"] as? NSNumber)?.doubleValue,
                    saturate: (item["saturate"] as? NSNumber)?.doubleValue
                ))
            }
        }

        return GlassRuntimeResourceBundle(
            schemaVersion: schemaNum.uint32Value,
            bundleId: bundleId,
            version: version,
            minSdkVersion: minSdkVersion,
            maxSdkVersion: maxSdkVersion,
            channel: channel,
            rolloutPercent: rolloutPercent,
            publishedAtEpochSeconds: publishedAt,
            sha256: sha256,
            signatureAlg: signatureAlg,
            signature: signature,
            accentDefault: accentDefault,
            lightColorOverrides: lightColors,
            darkColorOverrides: darkColors,
            opticsOverrides: optics,
            tierOverrides: tiers,
            customIcons: customIcons,
            cssVarOverrides: cssVars
        )
    }

    private static func parseStringDict(_ raw: Any?) -> [String: String]? {
        guard let raw, !(raw is NSNull) else { return [:] }
        if let dict = raw as? [String: String] { return dict }
        if let pairs = raw as? [[Any]] {
            var out: [String: String] = [:]
            for p in pairs {
                guard p.count == 2, let k = p[0] as? String, let v = p[1] as? String else { return nil }
                out[k] = v
            }
            return out
        }
        return nil
    }

    private static func asRealNumber(_ raw: Any?) -> NSNumber? {
        guard let num = raw as? NSNumber, CFGetTypeID(num) != CFBooleanGetTypeID() else {
            return nil
        }
        return num
    }

    private static func parseDoubleDict(_ raw: Any?) -> [String: Double]? {
        guard let raw, !(raw is NSNull) else { return [:] }
        if let dict = raw as? [String: Any] {
            var out: [String: Double] = [:]
            for (k, rawV) in dict {
                guard let v = asRealNumber(rawV)?.doubleValue, v.isFinite else { return nil }
                out[k] = v
            }
            return out
        }
        if let pairs = raw as? [[Any]] {
            var out: [String: Double] = [:]
            for p in pairs {
                guard p.count == 2, let k = p[0] as? String, let v = asRealNumber(p[1])?.doubleValue, v.isFinite else { return nil }
                out[k] = v
            }
            return out
        }
        return nil
    }
}

public struct GlassActivationOutcome: Sendable, Equatable {
    public let ok: Bool
    public let errorCode: String?
    public let activeVersion: String?
    public let previousVersion: String?
}

public struct GlassRollbackResult: Sendable, Equatable {
    public let rolledBack: Bool
    public let activeVersion: String?
    public let usingEmbeddedFallback: Bool
}

/// Observable Runtime Resources & Auto-Update manager for macOS / SwiftUI.
@Observable
public final class GlassResourceManager {
    public let sdkVersion: String
    public var consent: GlassResourceConsent
    public var channel: GlassRolloutChannel
    public let installId: String
    public let maxFailuresBeforeRollback: Int

    public private(set) var activeBundle: GlassRuntimeResourceBundle?
    private var previousBundle: GlassRuntimeResourceBundle?
    private var consecutiveFailures: Int = 0
    public private(set) var circuitBreakerTripped: Bool = false
    public private(set) var revision: Int = 0

    public init(
        sdkVersion: String = GlassGeneratedTokens.version,
        consent: GlassResourceConsent = .disabled,
        channel: GlassRolloutChannel = .stable,
        installId: String = "macos-local",
        maxFailuresBeforeRollback: Int = 3
    ) {
        self.sdkVersion = sdkVersion
        self.consent = consent
        self.channel = channel
        self.installId = installId
        self.maxFailuresBeforeRollback = max(1, maxFailuresBeforeRollback)
    }

    public var isUsingEmbeddedFallback: Bool { activeBundle == nil }
    public var activeVersion: String? { activeBundle?.version }

    @discardableResult
    public func activateBundle(
        _ bundle: GlassRuntimeResourceBundle,
        hmacSecret: Data? = nil,
        signatureVerifier: ((_ algorithm: String, _ payload: Data, _ signatureHex: String) -> Bool)? = nil,
        explicitUserApproval: Bool = false
    ) -> GlassActivationOutcome {
        if let err = validate(bundle, hmacSecret: hmacSecret, signatureVerifier: signatureVerifier, explicitUserApproval: explicitUserApproval) {
            return GlassActivationOutcome(ok: false, errorCode: err, activeVersion: activeVersion, previousVersion: nil)
        }
        let prev = activeBundle?.version
        previousBundle = activeBundle
        activeBundle = bundle
        consecutiveFailures = 0
        circuitBreakerTripped = false
        revision += 1
        return GlassActivationOutcome(ok: true, errorCode: nil, activeVersion: bundle.version, previousVersion: prev)
    }

    @discardableResult
    public func activateJSONBundle(
        _ rawJSON: String,
        hmacSecret: Data? = nil,
        signatureVerifier: ((_ algorithm: String, _ payload: Data, _ signatureHex: String) -> Bool)? = nil,
        explicitUserApproval: Bool = false
    ) -> GlassActivationOutcome {
        guard let bundle = GlassRuntimeResourceBundle.fromJSON(rawJSON) else {
            return GlassActivationOutcome(ok: false, errorCode: "invalid_bundle_json", activeVersion: activeVersion, previousVersion: nil)
        }
        return activateBundle(bundle, hmacSecret: hmacSecret, signatureVerifier: signatureVerifier, explicitUserApproval: explicitUserApproval)
    }

    @discardableResult
    public func rollback() -> GlassRollbackResult {
        guard activeBundle != nil || previousBundle != nil else {
            return GlassRollbackResult(rolledBack: false, activeVersion: nil, usingEmbeddedFallback: true)
        }
        activeBundle = previousBundle
        previousBundle = nil
        consecutiveFailures = 0
        revision += 1
        return GlassRollbackResult(
            rolledBack: true,
            activeVersion: activeBundle?.version,
            usingEmbeddedFallback: activeBundle == nil
        )
    }

    @discardableResult
    public func reportRenderFailure() -> Bool {
        guard activeBundle != nil else { return false }
        consecutiveFailures += 1
        if consecutiveFailures >= maxFailuresBeforeRollback {
            rollback()
            circuitBreakerTripped = true
            return true
        }
        return false
    }

    public func resolveCustomIcon(_ key: String) -> String? {
        activeBundle?.customIcons[key]
    }

    private func validate(
        _ bundle: GlassRuntimeResourceBundle,
        hmacSecret: Data?,
        signatureVerifier: ((String, Data, String) -> Bool)?,
        explicitUserApproval: Bool
    ) -> String? {
        if circuitBreakerTripped && !explicitUserApproval { return "circuit_breaker_tripped" }
        switch consent {
        case .disabled: return "consent_required"
        case .notifyOnly: if !explicitUserApproval { return "consent_required" }
        case .autoApplyCompatible: break
        }
        if bundle.schemaVersion != glassRuntimeResourceSchemaVersion { return "unsupported_schema_version" }
        if bundle.bundleId.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return "empty_bundle_id" }
        if Self.parseSemVer(bundle.version) == nil { return "invalid_version" }
        if !Self.isSdkCompatible(sdkVersion, min: bundle.minSdkVersion, max: bundle.maxSdkVersion) {
            return "sdk_incompatible"
        }
        if bundle.channel != channel { return "channel_mismatch" }
        if !Self.isRolloutEligible(bundleId: bundle.bundleId, installId: installId, percent: bundle.rolloutPercent) {
            return "rollout_not_eligible"
        }

        let payloadData = Data(bundle.canonicalPayload().utf8)
        let computed = Self.sha256Hex(payloadData)
        if !Self.constantTimeEqualsIgnoreCase(computed, bundle.sha256) {
            return "integrity_mismatch"
        }

        if let verifier = signatureVerifier {
            if !verifier(bundle.signatureAlg, payloadData, bundle.signature) {
                return "invalid_signature"
            }
        } else if let secret = hmacSecret {
            if bundle.signatureAlg.lowercased() != "hmac-sha256" {
                return "invalid_signature"
            }
            let expected = Self.hmacSha256Hex(key: secret, message: payloadData)
            if !Self.constantTimeEqualsIgnoreCase(expected, bundle.signature) {
                return "invalid_signature"
            }
        }
        return nil
    }

    public static func parseSemVer(_ raw: String) -> (Int, Int, Int)? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        let withoutV = trimmed.hasPrefix("v") ? String(trimmed.dropFirst()) : trimmed
        let core = withoutV.split(whereSeparator: { $0 == "-" || $0 == "+" }).first.map(String.init) ?? withoutV
        let parts = core.split(separator: ".")
        guard parts.count == 3,
              let maj = Int(parts[0]),
              let min = Int(parts[1]),
              let pat = Int(parts[2]) else { return nil }
        return (maj, min, pat)
    }

    public static func isSdkCompatible(_ sdk: String, min: String, max: String?) -> Bool {
        guard let cur = parseSemVer(sdk), let minV = parseSemVer(min) else { return false }
        if cur < minV { return false }
        if let maxRaw = max {
            guard let maxV = parseSemVer(maxRaw) else { return false }
            if cur > maxV { return false }
        }
        return true
    }

    public static func isRolloutEligible(bundleId: String, installId: String, percent: UInt8) -> Bool {
        if percent >= 100 { return true }
        if percent == 0 { return false }
        let digest = Array(SHA256.hash(data: Data("\(bundleId):\(installId)".utf8)))
        let val = (UInt32(digest[0]) << 24) | (UInt32(digest[1]) << 16) | (UInt32(digest[2]) << 8) | UInt32(digest[3])
        return UInt8(val % 100) < percent
    }

    public static func sha256Hex(_ data: Data) -> String {
        SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
    }

    public static func hmacSha256Hex(key: Data, message: Data) -> String {
        let symKey = SymmetricKey(data: key)
        let mac = HMAC<SHA256>.authenticationCode(for: message, using: symKey)
        return mac.map { String(format: "%02x", $0) }.joined()
    }

    private static func constantTimeEqualsIgnoreCase(_ a: String, _ b: String) -> Bool {
        let ab = Array(a.lowercased().utf8)
        let bb = Array(b.lowercased().utf8)
        guard ab.count == bb.count else { return false }
        var diff: UInt8 = 0
        for (x, y) in zip(ab, bb) {
            diff |= x ^ y
        }
        return diff == 0
    }
}

private struct GlassResourcesEnvironmentKey: EnvironmentKey {
    static let defaultValue: GlassResourceManager = GlassResourceManager()
}

public extension EnvironmentValues {
    var glassResources: GlassResourceManager {
        get { self[GlassResourcesEnvironmentKey.self] }
        set { self[GlassResourcesEnvironmentKey.self] = newValue }
    }
}
