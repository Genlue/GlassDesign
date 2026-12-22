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

public enum GlassResourceConsent: String, Sendable, Equatable {
    case disabled
    case notifyOnly = "notify_only"
    case autoApplyCompatible = "auto_apply_compatible"
}

/// SemVer 2.0.0 version representation with full prerelease precedence.
public struct GlassSemVer: Comparable, Sendable, Equatable {
    public let major: Int
    public let minor: Int
    public let patch: Int
    public let prerelease: String?

    public init(major: Int, minor: Int, patch: Int, prerelease: String? = nil) {
        self.major = major
        self.minor = minor
        self.patch = patch
        self.prerelease = prerelease
    }

    public static func < (lhs: GlassSemVer, rhs: GlassSemVer) -> Bool {
        if lhs.major != rhs.major { return lhs.major < rhs.major }
        if lhs.minor != rhs.minor { return lhs.minor < rhs.minor }
        if lhs.patch != rhs.patch { return lhs.patch < rhs.patch }
        switch (lhs.prerelease, rhs.prerelease) {
        case (nil, nil): return false
        case (nil, .some): return false
        case (.some, nil): return true
        case let (.some(a), .some(b)): return comparePrerelease(a, b) < 0
        }
    }

    private static func comparePrerelease(_ a: String, _ b: String) -> Int {
        let pa = a.split(separator: ".", omittingEmptySubsequences: false).map(String.init)
        let pb = b.split(separator: ".", omittingEmptySubsequences: false).map(String.init)
        let count = max(pa.count, pb.count)
        for i in 0..<count {
            if i >= pa.count { return -1 }
            if i >= pb.count { return 1 }
            let sa = pa[i]
            let sb = pb[i]
            if sa == sb { continue }
            let na = Int64(sa)
            let nb = Int64(sb)
            switch (na, nb) {
            case let (.some(x), .some(y)):
                if x != y { return x < y ? -1 : 1 }
            case (.some, nil):
                return -1
            case (nil, .some):
                return 1
            case (nil, nil):
                return sa < sb ? -1 : 1
            }
        }
        return 0
    }

    public static func parse(_ raw: String) -> GlassSemVer? {
        var trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.hasPrefix("v") { trimmed.removeFirst() }
        if let plusIdx = trimmed.firstIndex(of: "+") {
            if trimmed.index(after: plusIdx) == trimmed.endIndex { return nil }
            trimmed = String(trimmed[..<plusIdx])
        }
        let core: String
        let prerelease: String?
        if let dashIdx = trimmed.firstIndex(of: "-") {
            core = String(trimmed[..<dashIdx])
            let pre = String(trimmed[trimmed.index(after: dashIdx)...])
            let segs = pre.split(separator: ".", omittingEmptySubsequences: false)
            if pre.isEmpty || segs.contains(where: { seg in
                seg.isEmpty
                    || !seg.allSatisfy { $0.isASCII && ($0.isLetter || $0.isNumber || $0 == "-") }
                    || (seg.count > 1 && seg.first == "0" && seg.allSatisfy { $0.isASCII && $0.isNumber })
            }) {
                return nil
            }
            prerelease = pre
        } else {
            core = trimmed
            prerelease = nil
        }
        let parts = core.split(separator: ".", omittingEmptySubsequences: false)
        func validNum(_ s: Substring) -> Int? {
            guard !s.isEmpty,
                  s.allSatisfy({ $0.isASCII && $0.isNumber }),
                  !(s.count > 1 && s.first == "0"),
                  let n = Int(s), n >= 0 else { return nil }
            return n
        }
        guard parts.count == 3,
              let maj = validNum(parts[0]),
              let min = validNum(parts[1]),
              let pat = validNum(parts[2]) else {
            return nil
        }
        return GlassSemVer(major: maj, minor: min, patch: pat, prerelease: prerelease)
    }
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
    public let expiresAtEpochSeconds: UInt64?
    public let keyId: String?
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
        expiresAtEpochSeconds: UInt64? = nil,
        keyId: String? = nil,
        sha256: String,
        signatureAlg: String = "ed25519",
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
        self.expiresAtEpochSeconds = expiresAtEpochSeconds
        self.keyId = keyId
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

    /// Deterministic cross-platform fixed-point decimal formatter (round half away from zero,
    /// `-0.0` normalized to `0.0`). Bit-for-bit identical to Rust, Kotlin, and Node.js.
    public static func formatCanonicalFixed(_ value: Double, decimals: Int) -> String {
        var scale: UInt64 = 1
        for _ in 0..<decimals { scale &*= 10 }
        let zeros = String(repeating: "0", count: decimals)
        guard value.isFinite, value != 0.0 else {
            return "0.\(zeros)"
        }
        let neg = value < 0.0
        let scaled = UInt64(floor(abs(value) * Double(scale) + 0.5))
        if scaled == 0 {
            return "0.\(zeros)"
        }
        let intPart = scaled / scale
        let fracRaw = String(scaled % scale)
        let padCount = max(0, decimals - fracRaw.count)
        let fracPart = String(repeating: "0", count: padCount) + fracRaw
        return neg ? "-\(intPart).\(fracPart)" : "\(intPart).\(fracPart)"
    }

    private static func escapeCanonical(_ raw: String) -> String {
        var out = ""
        out.reserveCapacity(raw.count)
        for ch in raw {
            switch ch {
            case "\\": out += "\\\\"
            case "\n": out += "\\n"
            case "\r": out += "\\r"
            case "=": out += "\\="
            default: out.append(ch)
            }
        }
        return out
    }

    /// Delimiter-safe canonical payload matching `glass-core::runtime_resources`,
    /// Android `GlassRuntimeResources.kt`, and `scripts/build-resource-bundle.mjs`.
    public func canonicalPayload() -> String {
        let esc = Self.escapeCanonical
        var out = ""
        out += "schema=\(schemaVersion)\n"
        out += "id=\(esc(bundleId))\n"
        out += "version=\(esc(version))\n"
        out += "min_sdk=\(esc(minSdkVersion))\n"
        out += "max_sdk=\(esc(maxSdkVersion ?? ""))\n"
        out += "channel=\(channel.rawValue)\n"
        out += "rollout=\(rolloutPercent)\n"
        out += "published_at=\(publishedAtEpochSeconds)\n"
        out += "expires_at=\(expiresAtEpochSeconds.map(String.init) ?? "")\n"
        out += "key_id=\(esc(keyId ?? ""))\n"
        out += "accent=\(esc(accentDefault ?? ""))\n"

        for key in lightColorOverrides.keys.sorted() {
            out += "light.\(esc(key))=\(esc(lightColorOverrides[key] ?? ""))\n"
        }
        for key in darkColorOverrides.keys.sorted() {
            out += "dark.\(esc(key))=\(esc(darkColorOverrides[key] ?? ""))\n"
        }
        for key in opticsOverrides.keys.sorted() {
            let v = opticsOverrides[key] ?? 0
            out += "optics.\(esc(key))=\(Self.formatCanonicalFixed(v, decimals: 6))\n"
        }
        for t in tierOverrides.sorted(by: { Self.surfaceKey($0.surface) < Self.surfaceKey($1.surface) }) {
            let fmt: (Double?) -> String = { $0.map { Self.formatCanonicalFixed($0, decimals: 4) } ?? "" }
            out += "tier.\(Self.surfaceKey(t.surface))=\(fmt(t.lightAlpha)),\(fmt(t.darkAlpha)),\(fmt(t.blur)),\(fmt(t.saturate))\n"
        }
        for key in customIcons.keys.sorted() {
            out += "icon.\(esc(key))=\(esc(customIcons[key] ?? ""))\n"
        }
        for key in cssVarOverrides.keys.sorted() {
            out += "css.\(esc(key))=\(esc(cssVarOverrides[key] ?? ""))\n"
        }
        return out
    }

    public func toJSONString() -> String? {
        var root: [String: Any] = [
            "schema_version": schemaVersion,
            "bundle_id": bundleId,
            "version": version,
            "min_sdk_version": minSdkVersion,
            "channel": channel.rawValue,
            "rollout_percent": rolloutPercent,
            "published_at_epoch_s": publishedAtEpochSeconds,
            "sha256": sha256,
            "signature_alg": signatureAlg,
            "signature": signature,
            "light_color_overrides": lightColorOverrides.keys.sorted().map { [$0, lightColorOverrides[$0] ?? ""] },
            "dark_color_overrides": darkColorOverrides.keys.sorted().map { [$0, darkColorOverrides[$0] ?? ""] },
            "optics_overrides": opticsOverrides.keys.sorted().map { [$0, opticsOverrides[$0] ?? 0.0] as [Any] },
            "tier_overrides": tierOverrides.map { t -> [String: Any] in
                var obj: [String: Any] = ["surface": Self.surfaceKey(t.surface)]
                if let v = t.lightAlpha { obj["light_alpha"] = v }
                if let v = t.darkAlpha { obj["dark_alpha"] = v }
                if let v = t.blur { obj["blur"] = v }
                if let v = t.saturate { obj["saturate"] = v }
                return obj
            },
            "custom_icons": customIcons.keys.sorted().map { [$0, customIcons[$0] ?? ""] },
            "css_var_overrides": cssVarOverrides.keys.sorted().map { [$0, cssVarOverrides[$0] ?? ""] },
        ]
        if let maxSdkVersion { root["max_sdk_version"] = maxSdkVersion }
        if let expiresAtEpochSeconds { root["expires_at_epoch_s"] = expiresAtEpochSeconds }
        if let keyId { root["key_id"] = keyId }
        if let accentDefault { root["accent_default"] = accentDefault }
        guard let data = try? JSONSerialization.data(withJSONObject: root, options: [.sortedKeys]) else {
            return nil
        }
        return String(data: data, encoding: .utf8)
    }

    private static func surfaceKey(_ s: FfiSurfaceKind) -> String {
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

    /// Strict JSON parser rejecting duplicate object keys, unknown channels,
    /// out-of-range `rollout_percent`, and `CFBoolean` impersonating numbers.
    public static func fromJSON(_ rawString: String) -> GlassRuntimeResourceBundle? {
        fromJSON(Data(rawString.utf8))
    }

    public static func fromJSON(_ data: Data) -> GlassRuntimeResourceBundle? {
        guard !hasDuplicateJSONKeys(data) else { return nil }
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
        let maxSdkVersion: String?
        if let rawMax = root["max_sdk_version"], !(rawMax is NSNull) {
            guard let s = rawMax as? String else { return nil }
            maxSdkVersion = s
        } else {
            maxSdkVersion = nil
        }

        let channel: GlassRolloutChannel
        if let rawChan = root["channel"], !(rawChan is NSNull) {
            guard let s = rawChan as? String,
                  let parsed = GlassRolloutChannel(rawValue: s.lowercased()) else {
                return nil
            }
            channel = parsed
        } else {
            channel = .stable
        }

        let rolloutPercent: UInt8
        if let rawRollout = root["rollout_percent"], !(rawRollout is NSNull) {
            guard let num = asRealNumber(rawRollout) else { return nil }
            let d = num.doubleValue
            guard d.isFinite, d >= 0, d <= 100, d.rounded() == d else { return nil }
            rolloutPercent = UInt8(d)
        } else {
            rolloutPercent = 100
        }

        let publishedAt: UInt64
        if let rawPub = root["published_at_epoch_s"], !(rawPub is NSNull) {
            guard let num = asRealNumber(rawPub), num.doubleValue >= 0 else { return nil }
            publishedAt = num.uint64Value
        } else {
            publishedAt = 0
        }

        let expiresAt: UInt64?
        if let rawExp = root["expires_at_epoch_s"], !(rawExp is NSNull) {
            guard let num = asRealNumber(rawExp), num.doubleValue >= 0 else { return nil }
            expiresAt = num.uint64Value
        } else {
            expiresAt = nil
        }

        let keyId: String?
        if let rawKid = root["key_id"], !(rawKid is NSNull) {
            guard let s = rawKid as? String else { return nil }
            keyId = s
        } else {
            keyId = nil
        }

        let signatureAlg = root["signature_alg"] as? String ?? "none"
        let signature = root["signature"] as? String ?? ""
        let accentDefault: String?
        if let rawAccent = root["accent_default"], !(rawAccent is NSNull) {
            guard let s = rawAccent as? String else { return nil }
            accentDefault = s
        } else {
            accentDefault = nil
        }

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
                guard let lightAlpha = parseOptionalFiniteDouble(item["light_alpha"]),
                      let darkAlpha = parseOptionalFiniteDouble(item["dark_alpha"]),
                      let blur = parseOptionalFiniteDouble(item["blur"]),
                      let saturate = parseOptionalFiniteDouble(item["saturate"]) else {
                    return nil
                }
                tiers.append(GlassTierOverride(
                    surface: surface,
                    lightAlpha: lightAlpha,
                    darkAlpha: darkAlpha,
                    blur: blur,
                    saturate: saturate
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
            expiresAtEpochSeconds: expiresAt,
            keyId: keyId,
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

    private static func parseOptionalFiniteDouble(_ raw: Any?) -> Double?? {
        guard let raw, !(raw is NSNull) else { return .some(nil) }
        guard let num = asRealNumber(raw), num.doubleValue.isFinite else { return nil }
        return .some(num.doubleValue)
    }

    private static func parseStringDict(_ raw: Any?) -> [String: String]? {
        guard let raw, !(raw is NSNull) else { return [:] }
        if let dict = raw as? [String: String] { return dict }
        if let pairs = raw as? [[Any]] {
            var out: [String: String] = [:]
            for p in pairs {
                guard p.count == 2, let k = p[0] as? String, let v = p[1] as? String else { return nil }
                if out[k] != nil { return nil }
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
                if out[k] != nil { return nil }
                out[k] = v
            }
            return out
        }
        return nil
    }

    /// Scans JSON bytes to detect duplicate keys or oversized payloads before `JSONSerialization` collapses them.
    private static func hasDuplicateJSONKeys(_ data: Data) -> Bool {
        guard data.count <= 2 * 1024 * 1024 else { return true }
        let bytes = Array(data)
        var i = 0
        enum Frame {
            case object(keys: Set<String>, expectingKey: Bool)
            case array
        }
        var stack: [Frame] = []

        func skipWS() {
            while i < bytes.count {
                let b = bytes[i]
                if b == 0x20 || b == 0x09 || b == 0x0A || b == 0x0D { i += 1 } else { break }
            }
        }

        func readString() -> String? {
            guard i < bytes.count, bytes[i] == 0x22 else { return nil }
            let start = i
            i += 1
            while i < bytes.count {
                let b = bytes[i]
                if b == 0x5C {
                    guard i + 1 < bytes.count else { return nil }
                    i += 2
                    continue
                }
                if b == 0x22 {
                    i += 1
                    let slice = Data(bytes[start..<i])
                    return (try? JSONSerialization.jsonObject(with: slice, options: [.fragmentsAllowed])) as? String
                }
                i += 1
            }
            return nil
        }

        while i < bytes.count {
            skipWS()
            guard i < bytes.count else { break }
            let b = bytes[i]
            if b == 0x7B { // '{'
                stack.append(.object(keys: [], expectingKey: true))
                i += 1
            } else if b == 0x7D { // '}'
                if stack.isEmpty { return true }
                stack.removeLast()
                i += 1
            } else if b == 0x5B { // '['
                stack.append(.array)
                i += 1
            } else if b == 0x5D { // ']'
                if stack.isEmpty { return true }
                stack.removeLast()
                i += 1
            } else if b == 0x2C { // ','
                if case .object(let keys, _) = stack.last {
                    stack[stack.count - 1] = .object(keys: keys, expectingKey: true)
                }
                i += 1
            } else if b == 0x3A { // ':'
                if case .object(let keys, _) = stack.last {
                    stack[stack.count - 1] = .object(keys: keys, expectingKey: false)
                }
                i += 1
            } else if b == 0x22 { // '"'
                guard let str = readString() else { return true }
                if case .object(var keys, let expectingKey) = stack.last, expectingKey {
                    if keys.contains(str) { return true }
                    keys.insert(str)
                    stack[stack.count - 1] = .object(keys: keys, expectingKey: false)
                }
            } else {
                i += 1
            }
        }
        return false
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
@MainActor
@Observable
public final class GlassResourceManager {
    public let sdkVersion: String
    private var isRestoringState: Bool = false
    public var consent: GlassResourceConsent {
        didSet {
            if !isRestoringState && consent != oldValue {
                revision += 1
                persistIfConfigured()
            }
        }
    }
    public var channel: GlassRolloutChannel {
        didSet {
            if !isRestoringState && channel != oldValue {
                revision += 1
                persistIfConfigured()
            }
        }
    }
    public let installId: String
    public let maxFailuresBeforeRollback: Int
    private let persistenceKey: String?

    public private(set) var activeBundle: GlassRuntimeResourceBundle?
    private var previousBundle: GlassRuntimeResourceBundle?
    private var consecutiveFailures: Int = 0
    public private(set) var circuitBreakerTripped: Bool = false
    /// Quarantined versions keyed as `"<bundleId>@<version>"`.
    public private(set) var quarantinedVersions: Set<String> = []
    public private(set) var highWaterVersion: String? = nil
    public private(set) var revision: Int = 0
    private var trustedEd25519Keys: [String: Data] = [:]

    public init(
        sdkVersion: String = GlassGeneratedTokens.version,
        consent: GlassResourceConsent = .disabled,
        channel: GlassRolloutChannel = .stable,
        installId: String = "macos-local",
        maxFailuresBeforeRollback: Int = 3,
        persistenceKey: String? = nil
    ) {
        self.sdkVersion = sdkVersion
        self.consent = consent
        self.channel = channel
        self.installId = installId
        self.maxFailuresBeforeRollback = max(1, maxFailuresBeforeRollback)
        self.persistenceKey = persistenceKey
        if let key = persistenceKey, let saved = UserDefaults.standard.string(forKey: key) {
            _ = importStateJSON(saved)
        }
    }

    public var isUsingEmbeddedFallback: Bool { activeBundle == nil }
    public var activeVersion: String? { activeBundle?.version }

    @discardableResult
    public func addTrustedEd25519Key(keyId: String, publicKeyHex: String) -> Bool {
        guard !keyId.isEmpty, let bytes = Self.decodeHex(publicKeyHex), bytes.count == 32 else {
            return false
        }
        trustedEd25519Keys[keyId] = bytes
        restorePersistedBundleIfVerified()
        return true
    }

    @discardableResult
    public func addTrustedEd25519Key(keyId: String, publicKeyData: Data) -> Bool {
        guard !keyId.isEmpty, publicKeyData.count == 32 else { return false }
        trustedEd25519Keys[keyId] = publicKeyData
        restorePersistedBundleIfVerified()
        return true
    }

    @discardableResult
    public func removeTrustedEd25519Key(keyId: String) -> Bool {
        trustedEd25519Keys.removeValue(forKey: keyId) != nil
    }

    private func restorePersistedBundleIfVerified() {
        guard activeBundle == nil,
              let key = persistenceKey,
              let saved = UserDefaults.standard.string(forKey: key) else {
            return
        }
        _ = importStateJSONVerified(saved)
    }

    @discardableResult
    public func activateBundle(
        _ bundle: GlassRuntimeResourceBundle,
        hmacSecret: Data? = nil,
        signatureVerifier: ((_ algorithm: String, _ payload: Data, _ signatureHex: String) -> Bool)? = nil,
        explicitUserApproval: Bool = false,
        nowEpochSeconds: UInt64? = nil
    ) -> GlassActivationOutcome {
        let now = nowEpochSeconds ?? UInt64(max(0, Date().timeIntervalSince1970))
        if let err = validate(
            bundle,
            hmacSecret: hmacSecret,
            signatureVerifier: signatureVerifier,
            explicitUserApproval: explicitUserApproval,
            nowEpochSeconds: now
        ) {
            return GlassActivationOutcome(ok: false, errorCode: err, activeVersion: activeVersion, previousVersion: nil)
        }
        if let candVer = GlassSemVer.parse(bundle.version) {
            let hwVer = highWaterVersion.flatMap(GlassSemVer.parse)
            if hwVer == nil || candVer > hwVer! {
                highWaterVersion = bundle.version
            }
        }
        let prev = activeBundle?.version
        previousBundle = activeBundle
        activeBundle = bundle
        consecutiveFailures = 0
        circuitBreakerTripped = false
        revision += 1
        persistIfConfigured()
        return GlassActivationOutcome(ok: true, errorCode: nil, activeVersion: bundle.version, previousVersion: prev)
    }

    @discardableResult
    public func activateJSONBundle(
        _ rawJSON: String,
        hmacSecret: Data? = nil,
        signatureVerifier: ((_ algorithm: String, _ payload: Data, _ signatureHex: String) -> Bool)? = nil,
        explicitUserApproval: Bool = false,
        nowEpochSeconds: UInt64? = nil
    ) -> GlassActivationOutcome {
        guard let bundle = GlassRuntimeResourceBundle.fromJSON(rawJSON) else {
            return GlassActivationOutcome(ok: false, errorCode: "invalid_bundle_json", activeVersion: activeVersion, previousVersion: nil)
        }
        return activateBundle(
            bundle,
            hmacSecret: hmacSecret,
            signatureVerifier: signatureVerifier,
            explicitUserApproval: explicitUserApproval,
            nowEpochSeconds: nowEpochSeconds
        )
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
        persistIfConfigured()
        return GlassRollbackResult(
            rolledBack: true,
            activeVersion: activeBundle?.version,
            usingEmbeddedFallback: activeBundle == nil
        )
    }

    public func resetToEmbedded() {
        activeBundle = nil
        previousBundle = nil
        consecutiveFailures = 0
        circuitBreakerTripped = false
        revision += 1
        persistIfConfigured()
    }

    public func resetCircuitBreaker() {
        circuitBreakerTripped = false
        consecutiveFailures = 0
        revision += 1
        persistIfConfigured()
    }

    public func clearQuarantine() {
        quarantinedVersions.removeAll()
        revision += 1
        persistIfConfigured()
    }

    @discardableResult
    public func reportRenderFailure() -> Bool {
        guard let failing = activeBundle else { return false }
        consecutiveFailures += 1
        if consecutiveFailures >= maxFailuresBeforeRollback {
            quarantinedVersions.insert("\(failing.bundleId)@\(failing.version)")
            let res = rollback()
            if res.usingEmbeddedFallback {
                circuitBreakerTripped = true
            }
            persistIfConfigured()
            return true
        }
        return false
    }

    public func resolveCustomIcon(_ key: String) -> String? {
        guard let raw = activeBundle?.customIcons[key] else { return nil }
        return Self.isSafeSvgFragment(raw) ? raw : nil
    }

    public func exportStateJSON() -> String? {
        var obj: [String: Any] = [
            "consent": consent.rawValue,
            "channel": channel.rawValue,
            "circuit_breaker_tripped": circuitBreakerTripped,
            "quarantined_versions": Array(quarantinedVersions).sorted(),
        ]
        if let hw = highWaterVersion {
            obj["high_water_version"] = hw
        }
        if let activeJson = activeBundle?.toJSONString() {
            obj["active_bundle_json"] = activeJson
        }
        guard let data = try? JSONSerialization.data(withJSONObject: obj, options: [.sortedKeys]) else {
            return nil
        }
        return String(data: data, encoding: .utf8)
    }

    /// Fail-closed state restore: restores preferences, quarantine, and high-water mark.
    /// Does NOT activate persisted bundles without cryptographic verification (use `importStateJSONVerified`).
    @discardableResult
    public func importStateJSON(_ raw: String) -> Bool {
        importStateJSONVerified(raw, verifyBundles: false)
    }

    /// Restores persistent state and cryptographically re-verifies any persisted bundle against
    /// registered Ed25519 keys before activating it.
    @discardableResult
    public func importStateJSONVerified(
        _ raw: String,
        verifyBundles: Bool = true,
        nowEpochSeconds: UInt64? = nil
    ) -> Bool {
        guard let data = raw.data(using: .utf8),
              let obj = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else {
            return false
        }
        isRestoringState = true
        defer { isRestoringState = false }
        if let cRaw = obj["consent"] as? String, let c = GlassResourceConsent(rawValue: cRaw) {
            self.consent = c
        }
        if let chRaw = obj["channel"] as? String, let ch = GlassRolloutChannel(rawValue: chRaw) {
            self.channel = ch
        }
        if let cb = obj["circuit_breaker_tripped"] as? Bool {
            self.circuitBreakerTripped = cb
        }
        if let q = obj["quarantined_versions"] as? [String] {
            self.quarantinedVersions = Set(q)
        }
        if let hw = obj["high_water_version"] as? String, GlassSemVer.parse(hw) != nil {
            self.highWaterVersion = hw
        }
        self.activeBundle = nil
        if verifyBundles, !self.circuitBreakerTripped, self.consent != .disabled,
           let bundleJson = obj["active_bundle_json"] as? String,
           let bundle = GlassRuntimeResourceBundle.fromJSON(bundleJson) {
            let now = nowEpochSeconds ?? UInt64(max(0, Date().timeIntervalSince1970))
            let err = validate(
                bundle,
                hmacSecret: nil,
                signatureVerifier: nil,
                explicitUserApproval: true,
                nowEpochSeconds: now
            )
            if err == nil {
                self.activeBundle = bundle
            }
        }
        revision += 1
        return true
    }

    private func persistIfConfigured() {
        guard let key = persistenceKey, let json = exportStateJSON() else { return }
        UserDefaults.standard.set(json, forKey: key)
    }

    /// Security-first validation pipeline aligned with `glass-core::runtime_resources` and Android.
    private func validate(
        _ bundle: GlassRuntimeResourceBundle,
        hmacSecret: Data?,
        signatureVerifier: ((String, Data, String) -> Bool)?,
        explicitUserApproval: Bool,
        nowEpochSeconds: UInt64
    ) -> String? {
        if circuitBreakerTripped { return "circuit_breaker_tripped" }
        switch consent {
        case .disabled: return "consent_required"
        case .notifyOnly: if !explicitUserApproval { return "consent_required" }
        case .autoApplyCompatible: break
        }

        let payloadData = Data(bundle.canonicalPayload().utf8)
        let computed = Self.sha256Hex(payloadData)
        if !Self.constantTimeEqualsIgnoreCase(computed, bundle.sha256) {
            return "integrity_mismatch"
        }

        // Fail-closed cryptographic verification (Ed25519 keyring prioritized over HMAC).
        let alg = bundle.signatureAlg.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if let verifier = signatureVerifier {
            if alg.isEmpty || alg == "none" || !verifier(bundle.signatureAlg, payloadData, bundle.signature) {
                return "invalid_signature"
            }
        } else if !trustedEd25519Keys.isEmpty {
            guard alg == "ed25519" else { return "invalid_signature" }
            let candidates: [Data]
            if let kid = bundle.keyId?.trimmingCharacters(in: .whitespacesAndNewlines), !kid.isEmpty {
                guard let keyData = trustedEd25519Keys[kid] else { return "invalid_signature" }
                candidates = [keyData]
            } else {
                candidates = Array(trustedEd25519Keys.values)
            }
            guard candidates.contains(where: { Self.verifyEd25519(publicKeyData: $0, message: payloadData, signatureHex: bundle.signature) }) else {
                return "invalid_signature"
            }
        } else if let secret = hmacSecret {
            if alg != "hmac-sha256" {
                return "invalid_signature"
            }
            let expected = Self.hmacSha256Hex(key: secret, message: payloadData)
            if !Self.constantTimeEqualsIgnoreCase(expected, bundle.signature) {
                return "invalid_signature"
            }
        } else {
            return "signature_required"
        }

        if bundle.schemaVersion != glassRuntimeResourceSchemaVersion { return "unsupported_schema_version" }
        if bundle.bundleId.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return "empty_bundle_id" }
        if bundle.rolloutPercent > 100 { return "invalid_rollout_percent" }
        if let exp = bundle.expiresAtEpochSeconds, nowEpochSeconds > exp {
            return "bundle_expired"
        }
        guard let incomingVer = GlassSemVer.parse(bundle.version) else { return "invalid_version" }
        if let active = activeBundle, let activeVer = GlassSemVer.parse(active.version) {
            if incomingVer < activeVer {
                return "downgrade_not_allowed"
            }
        }
        if let hw = highWaterVersion, let hwVer = GlassSemVer.parse(hw) {
            if incomingVer < hwVer {
                return "downgrade_not_allowed"
            }
        }
        let qKey = "\(bundle.bundleId)@\(bundle.version)"
        if quarantinedVersions.contains(qKey) || quarantinedVersions.contains(bundle.version) {
            return "bundle_quarantined"
        }
        if !Self.isSdkCompatible(sdkVersion, min: bundle.minSdkVersion, max: bundle.maxSdkVersion) {
            return "sdk_incompatible"
        }
        if bundle.channel != channel { return "channel_mismatch" }
        if !Self.isRolloutEligible(bundleId: bundle.bundleId, installId: installId, percent: bundle.rolloutPercent) {
            return "rollout_not_eligible"
        }
        return nil
    }

    public static func parseSemVer(_ raw: String) -> (Int, Int, Int)? {
        guard let v = GlassSemVer.parse(raw) else { return nil }
        return (v.major, v.minor, v.patch)
    }

    public static func isSdkCompatible(_ sdk: String, min: String, max: String?) -> Bool {
        guard let cur = GlassSemVer.parse(sdk), let minV = GlassSemVer.parse(min) else { return false }
        if cur < minV { return false }
        if let maxRaw = max {
            guard let maxV = GlassSemVer.parse(maxRaw) else { return false }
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

    public static func verifyEd25519(publicKeyData: Data, message: Data, signatureHex: String) -> Bool {
        guard let sigBytes = decodeHex(signatureHex), sigBytes.count == 64,
              let pubKey = try? Curve25519.Signing.PublicKey(rawRepresentation: publicKeyData) else {
            return false
        }
        return pubKey.isValidSignature(sigBytes, for: message)
    }

    /// Strict allowlist SVG fragment sanitizer matching `glass-core::runtime_resources::is_safe_svg_fragment`.
    public nonisolated static func isSafeSvgFragment(_ raw: String) -> Bool {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, trimmed.count <= 16_384 else { return false }
        if trimmed.contains("&") { return false }
        let lower = trimmed.lowercased()
        let forbidden = [
            "<script", "<foreignobject", "<iframe", "<object", "<embed",
            "<image", "<use", "<animate", "<set", "javascript:", "vbscript:",
            "data:", "url(", "expression(", "xlink:href", "href=", "style=",
        ]
        if forbidden.contains(where: { lower.contains($0) }) { return false }
        // Raw path data without tags
        if !trimmed.contains("<") && !trimmed.contains(">") {
            return trimmed.allSatisfy { ch in
                ch.isASCII && (ch.isNumber || ch.isWhitespace || "MmLlHhVvCcSsQqTtAaZz,.-+eE".contains(ch))
            }
        }
        let allowedTags: Set<String> = ["path", "circle", "rect", "line", "polyline", "polygon", "ellipse", "g"]
        let allowedAttrs: Set<String> = [
            "d", "cx", "cy", "r", "rx", "ry", "x", "y", "x1", "y1", "x2", "y2",
            "width", "height", "points", "fill", "stroke", "stroke-width",
            "stroke-linecap", "stroke-linejoin", "stroke-miterlimit",
            "stroke-dasharray", "stroke-dashoffset", "fill-rule", "clip-rule",
            "opacity", "fill-opacity", "stroke-opacity", "transform",
        ]
        var idx = trimmed.startIndex
        var tagCount = 0
        var tagStack: [String] = []
        while idx < trimmed.endIndex {
            while idx < trimmed.endIndex, trimmed[idx].isWhitespace { idx = trimmed.index(after: idx) }
            guard idx < trimmed.endIndex else { break }
            guard trimmed[idx] == "<" else { return false }
            let afterOpen = trimmed.index(after: idx)
            guard afterOpen < trimmed.endIndex,
                  let close = trimmed[afterOpen...].firstIndex(of: ">") else {
                return false
            }
            var body = String(trimmed[afterOpen..<close]).trimmingCharacters(in: .whitespacesAndNewlines)
            if body.hasPrefix("!") || body.hasPrefix("?") { return false }
            if body.hasPrefix("/") {
                let closingTag = String(body.dropFirst()).trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
                guard allowedTags.contains(closingTag), tagStack.popLast() == closingTag else { return false }
                idx = trimmed.index(after: close)
                continue
            }
            let isSelfClosing = body.hasSuffix("/")
            if isSelfClosing { body.removeLast() }
            let trimmedBody = body.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !trimmedBody.isEmpty else { return false }
            var scanner = trimmedBody.startIndex
            while scanner < trimmedBody.endIndex, !trimmedBody[scanner].isWhitespace {
                scanner = trimmedBody.index(after: scanner)
            }
            let tag = String(trimmedBody[..<scanner]).lowercased()
            guard allowedTags.contains(tag) else { return false }
            tagCount += 1
            if !isSelfClosing { tagStack.append(tag) }

            var p = scanner
            while p < trimmedBody.endIndex {
                while p < trimmedBody.endIndex, trimmedBody[p].isWhitespace { p = trimmedBody.index(after: p) }
                guard p < trimmedBody.endIndex else { break }
                let nameStart = p
                while p < trimmedBody.endIndex, trimmedBody[p] != "=", !trimmedBody[p].isWhitespace {
                    p = trimmedBody.index(after: p)
                }
                let attrName = String(trimmedBody[nameStart..<p]).lowercased()
                if attrName.hasPrefix("on") || !allowedAttrs.contains(attrName) { return false }
                guard p < trimmedBody.endIndex, trimmedBody[p] == "=" else { return false }
                p = trimmedBody.index(after: p)
                guard p < trimmedBody.endIndex else { return false }
                let quote = trimmedBody[p]
                guard quote == "\"" || quote == "'" else { return false }
                p = trimmedBody.index(after: p)
                while p < trimmedBody.endIndex, trimmedBody[p] != quote {
                    if trimmedBody[p] == "<" || trimmedBody[p] == ">" { return false }
                    p = trimmedBody.index(after: p)
                }
                guard p < trimmedBody.endIndex else { return false }
                p = trimmedBody.index(after: p)
            }
            idx = trimmed.index(after: close)
        }
        return tagCount > 0 && tagStack.isEmpty
    }

    private static func decodeHex(_ hex: String) -> Data? {
        let chars = Array(hex.trimmingCharacters(in: .whitespacesAndNewlines).utf8)
        guard chars.count % 2 == 0 else { return nil }
        var out = Data(capacity: chars.count / 2)
        func nibble(_ c: UInt8) -> UInt8? {
            switch c {
            case 48...57: return c - 48
            case 65...70: return c - 55
            case 97...102: return c - 87
            default: return nil
            }
        }
        var i = 0
        while i < chars.count {
            guard let hi = nibble(chars[i]), let lo = nibble(chars[i + 1]) else { return nil }
            out.append((hi << 4) | lo)
            i += 2
        }
        return out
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
    @MainActor static let defaultValue: GlassResourceManager = GlassResourceManager()
}

public extension EnvironmentValues {
    @MainActor var glassResources: GlassResourceManager {
        get { self[GlassResourcesEnvironmentKey.self] }
        set { self[GlassResourcesEnvironmentKey.self] = newValue }
    }
}
