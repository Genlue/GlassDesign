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
            let build = String(trimmed[trimmed.index(after: plusIdx)...])
            if !isValidDotSeparatedIdentifiers(build, allowLeadingZeroNumeric: true) {
                return nil
            }
            trimmed = String(trimmed[..<plusIdx])
        }
        let core: String
        let prerelease: String?
        if let dashIdx = trimmed.firstIndex(of: "-") {
            core = String(trimmed[..<dashIdx])
            let pre = String(trimmed[trimmed.index(after: dashIdx)...])
            guard isValidDotSeparatedIdentifiers(pre, allowLeadingZeroNumeric: false) else {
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
                  let n = Int(s), n >= 0, n <= Int(Int32.max) else { return nil }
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

    private static func isValidDotSeparatedIdentifiers(_ value: String, allowLeadingZeroNumeric: Bool) -> Bool {
        guard !value.isEmpty else { return false }
        let segs = value.split(separator: ".", omittingEmptySubsequences: false)
        return segs.allSatisfy { seg in
            !seg.isEmpty
                && seg.allSatisfy { $0.isASCII && ($0.isLetter || $0.isNumber || $0 == "-") }
                && (allowLeadingZeroNumeric || !(seg.count > 1 && seg.first == "0" && seg.allSatisfy { $0.isASCII && $0.isNumber }))
        }
    }

    static func precedenceEquals(_ lhs: GlassSemVer, _ rhs: GlassSemVer) -> Bool {
        !(lhs < rhs) && !(rhs < lhs)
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

    static let maxCanonicalMagnitude: Double = 1_000_000_000.0

    static func isBoundedFinite(_ value: Double) -> Bool {
        value.isFinite && abs(value) <= maxCanonicalMagnitude
    }

    static func canonicalKeyLess(_ lhs: String, _ rhs: String) -> Bool {
        lhs.utf8.lexicographicallyPrecedes(rhs.utf8)
    }

    /// Deterministic cross-platform fixed-point decimal formatter (round half away from zero,
    /// `-0.0` normalized to `0.0`). Bit-for-bit identical to Rust, Kotlin, and Node.js.
    /// Never traps on non-finite, oversized (`abs(value) > 1e9`), or excessive-decimal inputs.
    public static func formatCanonicalFixed(_ value: Double, decimals: Int) -> String {
        let safeDecimals = max(0, min(decimals, 9))
        var scale: UInt64 = 1
        for _ in 0..<safeDecimals { scale *= 10 }
        let zeros = String(repeating: "0", count: safeDecimals)
        guard isBoundedFinite(value), value != 0.0 else {
            return "0.\(zeros)"
        }
        let neg = value < 0.0
        let scaled = UInt64(floor(abs(value) * Double(scale) + 0.5))
        if scaled == 0 {
            return "0.\(zeros)"
        }
        let intPart = scaled / scale
        let fracRaw = String(scaled % scale)
        let padCount = max(0, safeDecimals - fracRaw.count)
        let fracPart = String(repeating: "0", count: padCount) + fracRaw
        return neg ? "-\(intPart).\(fracPart)" : "\(intPart).\(fracPart)"
    }

    static func escapeCanonical(_ raw: String) -> String {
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

        for key in lightColorOverrides.keys.sorted(by: Self.canonicalKeyLess) {
            out += "light.\(esc(key))=\(esc(lightColorOverrides[key] ?? ""))\n"
        }
        for key in darkColorOverrides.keys.sorted(by: Self.canonicalKeyLess) {
            out += "dark.\(esc(key))=\(esc(darkColorOverrides[key] ?? ""))\n"
        }
        for key in opticsOverrides.keys.sorted(by: Self.canonicalKeyLess) {
            let v = opticsOverrides[key] ?? 0
            out += "optics.\(esc(key))=\(Self.formatCanonicalFixed(v, decimals: 6))\n"
        }
        for t in tierOverrides.sorted(by: { Self.canonicalKeyLess(Self.surfaceKey($0.surface), Self.surfaceKey($1.surface)) }) {
            let fmt: (Double?) -> String = { $0.map { Self.formatCanonicalFixed($0, decimals: 4) } ?? "" }
            out += "tier.\(Self.surfaceKey(t.surface))=\(fmt(t.lightAlpha)),\(fmt(t.darkAlpha)),\(fmt(t.blur)),\(fmt(t.saturate))\n"
        }
        for key in customIcons.keys.sorted(by: Self.canonicalKeyLess) {
            out += "icon.\(esc(key))=\(esc(customIcons[key] ?? ""))\n"
        }
        for key in cssVarOverrides.keys.sorted(by: Self.canonicalKeyLess) {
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
            "light_color_overrides": lightColorOverrides.keys.sorted(by: Self.canonicalKeyLess).map { [$0, lightColorOverrides[$0] ?? ""] },
            "dark_color_overrides": darkColorOverrides.keys.sorted(by: Self.canonicalKeyLess).map { [$0, darkColorOverrides[$0] ?? ""] },
            "optics_overrides": opticsOverrides.keys.sorted(by: Self.canonicalKeyLess).map { [$0, opticsOverrides[$0] ?? 0.0] as [Any] },
            "tier_overrides": tierOverrides.map { t -> [String: Any] in
                var obj: [String: Any] = ["surface": Self.surfaceKey(t.surface)]
                if let v = t.lightAlpha { obj["light_alpha"] = v }
                if let v = t.darkAlpha { obj["dark_alpha"] = v }
                if let v = t.blur { obj["blur"] = v }
                if let v = t.saturate { obj["saturate"] = v }
                return obj
            },
            "custom_icons": customIcons.keys.sorted(by: Self.canonicalKeyLess).map { [$0, customIcons[$0] ?? ""] },
            "css_var_overrides": cssVarOverrides.keys.sorted(by: Self.canonicalKeyLess).map { [$0, cssVarOverrides[$0] ?? ""] },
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
        guard let schemaNum = asUInt64(root["schema_version"]), schemaNum <= UInt64(UInt32.max),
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
            guard let value = asUInt64(rawPub) else { return nil }
            publishedAt = value
        } else {
            publishedAt = 0
        }

        let expiresAt: UInt64?
        if let rawExp = root["expires_at_epoch_s"], !(rawExp is NSNull) {
            guard let value = asUInt64(rawExp) else { return nil }
            expiresAt = value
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
                      let surface = parseSurfaceKind(sRaw),
                      !tiers.contains(where: { $0.surface == surface }) else { return nil }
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
            schemaVersion: UInt32(schemaNum),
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
        guard let num = asRealNumber(raw), isBoundedFinite(num.doubleValue) else { return nil }
        return .some(num.doubleValue)
    }

    static func asUInt64(_ raw: Any?) -> UInt64? {
        guard let num = asRealNumber(raw) else { return nil }
        let d = num.doubleValue
        // 2^53 - 1 is the largest integer guaranteed exact in JSON IEEE-754 doubles.
        guard d.isFinite, d >= 0, d <= 9_007_199_254_740_991.0, d.rounded() == d else { return nil }
        return UInt64(d)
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

    static func asRealNumber(_ raw: Any?) -> NSNumber? {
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
                guard let v = asRealNumber(rawV)?.doubleValue, isBoundedFinite(v) else { return nil }
                out[k] = v
            }
            return out
        }
        if let pairs = raw as? [[Any]] {
            var out: [String: Double] = [:]
            for p in pairs {
                guard p.count == 2, let k = p[0] as? String, let v = asRealNumber(p[1])?.doubleValue, isBoundedFinite(v) else { return nil }
                if out[k] != nil { return nil }
                out[k] = v
            }
            return out
        }
        return nil
    }

    /// Scans JSON bytes to detect duplicate keys or oversized payloads before `JSONSerialization` collapses them.
    static func hasDuplicateJSONKeys(_ data: Data, maxBytes: Int = 2 * 1024 * 1024) -> Bool {
        guard data.count <= maxBytes else { return true }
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

/// Signed runtime manifest model. Canonical payload is exactly 13 `key=value\n` lines in fixed order
/// (excludes `signature_alg` and `signature`), matching `spec/runtime-manifest-golden.json`.
public struct GlassRuntimeResourceManifest: Sendable, Equatable {
    public let schemaVersion: UInt32
    public let generatedAtEpochSeconds: UInt64
    public let channel: GlassRolloutChannel
    public let keyId: String
    public let bundleFile: String
    public let bundleFileSha256: String
    public let bundleSha256: String
    public let version: String
    public let minSdkVersion: String
    public let maxSdkVersion: String?
    public let rolloutPercent: UInt8
    public let publishedAtEpochSeconds: UInt64
    public let expiresAtEpochSeconds: UInt64?
    public let signatureAlg: String
    public let signature: String

    public init(
        schemaVersion: UInt32 = glassRuntimeResourceSchemaVersion,
        generatedAtEpochSeconds: UInt64,
        channel: GlassRolloutChannel = .stable,
        keyId: String,
        bundleFile: String,
        bundleFileSha256: String,
        bundleSha256: String,
        version: String,
        minSdkVersion: String,
        maxSdkVersion: String? = nil,
        rolloutPercent: UInt8 = 100,
        publishedAtEpochSeconds: UInt64,
        expiresAtEpochSeconds: UInt64? = nil,
        signatureAlg: String = "ed25519",
        signature: String = ""
    ) {
        self.schemaVersion = schemaVersion
        self.generatedAtEpochSeconds = generatedAtEpochSeconds
        self.channel = channel
        self.keyId = keyId
        self.bundleFile = bundleFile
        self.bundleFileSha256 = bundleFileSha256
        self.bundleSha256 = bundleSha256
        self.version = version
        self.minSdkVersion = minSdkVersion
        self.maxSdkVersion = maxSdkVersion
        self.rolloutPercent = rolloutPercent
        self.publishedAtEpochSeconds = publishedAtEpochSeconds
        self.expiresAtEpochSeconds = expiresAtEpochSeconds
        self.signatureAlg = signatureAlg
        self.signature = signature
    }

    public func canonicalPayload() -> String {
        let esc = GlassRuntimeResourceBundle.escapeCanonical
        var out = ""
        out += "schema=\(esc(String(schemaVersion)))\n"
        out += "generated_at=\(esc(String(generatedAtEpochSeconds)))\n"
        out += "channel=\(esc(channel.rawValue))\n"
        out += "key_id=\(esc(keyId))\n"
        out += "file=\(esc(bundleFile))\n"
        out += "file_sha256=\(esc(bundleFileSha256))\n"
        out += "bundle_sha256=\(esc(bundleSha256))\n"
        out += "version=\(esc(version))\n"
        out += "min_sdk=\(esc(minSdkVersion))\n"
        out += "max_sdk=\(esc(maxSdkVersion ?? ""))\n"
        out += "rollout=\(esc(String(rolloutPercent)))\n"
        out += "published_at=\(esc(String(publishedAtEpochSeconds)))\n"
        out += "expires_at=\(esc(expiresAtEpochSeconds.map(String.init) ?? ""))\n"
        return out
    }

    /// Pure-filename check matching `^[A-Za-z0-9][A-Za-z0-9._-]*\.json$` with length <= 128.
    public static func isValidBundleFileName(_ name: String) -> Bool {
        let bytes = Array(name.utf8)
        guard bytes.count >= 5, bytes.count <= 128, name.hasSuffix(".json"), !name.contains("..") else { return false }
        func isAlphaNumeric(_ b: UInt8) -> Bool {
            (b >= 48 && b <= 57) || (b >= 65 && b <= 90) || (b >= 97 && b <= 122)
        }
        guard isAlphaNumeric(bytes[0]) else { return false }
        return bytes.allSatisfy { isAlphaNumeric($0) || $0 == 0x2E || $0 == 0x5F || $0 == 0x2D }
    }

    private static func isHex64(_ value: String) -> Bool {
        let bytes = Array(value.utf8)
        guard bytes.count == 64 else { return false }
        return bytes.allSatisfy {
            ($0 >= 48 && $0 <= 57) || ($0 >= 65 && $0 <= 70) || ($0 >= 97 && $0 <= 102)
        }
    }

    public func toJSONString() -> String? {
        var root: [String: Any] = [
            "schema_version": schemaVersion,
            "generated_at_epoch_s": generatedAtEpochSeconds,
            "channel": channel.rawValue,
            "key_id": keyId,
            "bundle_file": bundleFile,
            "bundle_file_sha256": bundleFileSha256,
            "bundle_sha256": bundleSha256,
            "version": version,
            "min_sdk_version": minSdkVersion,
            "rollout_percent": rolloutPercent,
            "published_at_epoch_s": publishedAtEpochSeconds,
            "signature_alg": signatureAlg,
            "signature": signature,
        ]
        if let maxSdkVersion { root["max_sdk_version"] = maxSdkVersion }
        if let expiresAtEpochSeconds { root["expires_at_epoch_s"] = expiresAtEpochSeconds }
        guard let data = try? JSONSerialization.data(withJSONObject: root, options: [.sortedKeys]) else { return nil }
        return String(data: data, encoding: .utf8)
    }

    public static func fromJSON(_ rawString: String) -> GlassRuntimeResourceManifest? {
        fromJSON(Data(rawString.utf8))
    }

    public static func fromJSON(_ data: Data) -> GlassRuntimeResourceManifest? {
        guard data.count <= 65_536 else { return nil }
        guard !GlassRuntimeResourceBundle.hasDuplicateJSONKeys(data, maxBytes: 65_536) else { return nil }
        guard let root = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else { return nil }
        guard let schema = GlassRuntimeResourceBundle.asUInt64(root["schema_version"]), schema <= UInt64(UInt32.max),
              let generated = GlassRuntimeResourceBundle.asUInt64(root["generated_at_epoch_s"]),
              let chanRaw = root["channel"] as? String,
              let channel = GlassRolloutChannel(rawValue: chanRaw),
              let keyId = root["key_id"] as? String,
              let bundleFile = root["bundle_file"] as? String, isValidBundleFileName(bundleFile),
              let bundleFileSha = root["bundle_file_sha256"] as? String,
              let bundleSha = root["bundle_sha256"] as? String,
              let version = root["version"] as? String,
              let minSdk = root["min_sdk_version"] as? String,
              let published = GlassRuntimeResourceBundle.asUInt64(root["published_at_epoch_s"]),
              let signatureAlg = root["signature_alg"] as? String, signatureAlg == "ed25519",
              let signature = root["signature"] as? String,
              !keyId.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
              isHex64(bundleFileSha),
              isHex64(bundleSha) else {
            return nil
        }
        let rollout: UInt8
        if let rawRollout = root["rollout_percent"], !(rawRollout is NSNull) {
            guard let num = GlassRuntimeResourceBundle.asRealNumber(rawRollout) else { return nil }
            let d = num.doubleValue
            guard d.isFinite, d >= 0, d <= 100, d.rounded() == d else { return nil }
            rollout = UInt8(d)
        } else {
            rollout = 100
        }
        guard signature.count == 128,
              signature.utf8.allSatisfy({ $0 >= 48 && $0 <= 57 || $0 >= 97 && $0 <= 102 }) else {
            return nil
        }

        var maxSdk: String? = nil
        if let rawMax = root["max_sdk_version"], !(rawMax is NSNull) {
            guard let s = rawMax as? String else { return nil }
            maxSdk = s
        }
        var expires: UInt64? = nil
        if let rawExp = root["expires_at_epoch_s"], !(rawExp is NSNull) {
            guard let e = GlassRuntimeResourceBundle.asUInt64(rawExp) else { return nil }
            expires = e
        }

        return GlassRuntimeResourceManifest(
            schemaVersion: UInt32(schema),
            generatedAtEpochSeconds: generated,
            channel: channel,
            keyId: keyId,
            bundleFile: bundleFile,
            bundleFileSha256: bundleFileSha,
            bundleSha256: bundleSha,
            version: version,
            minSdkVersion: minSdk,
            maxSdkVersion: maxSdk,
            rolloutPercent: rollout,
            publishedAtEpochSeconds: published,
            expiresAtEpochSeconds: expires,
            signatureAlg: signatureAlg,
            signature: signature
        )
    }
}

public struct GlassManifestCandidate: Sendable, Equatable {
    public let manifest: GlassRuntimeResourceManifest
    public let manifestURL: URL?

    public init(manifest: GlassRuntimeResourceManifest, manifestURL: URL?) {
        self.manifest = manifest
        self.manifestURL = manifestURL
    }

    public func bundleDownloadURL() -> URL? {
        guard GlassRuntimeResourceManifest.isValidBundleFileName(manifest.bundleFile) else { return nil }
        let base = manifestURL ?? URL(string: "https://localhost/manifest.json")
        guard let resolved = URL(string: manifest.bundleFile, relativeTo: base)?.absoluteURL,
              GlassResourceManager.isAllowedDownloadURL(resolved) else { return nil }
        return resolved
    }
}

public enum GlassUpdateOutcome: Sendable, Equatable {
    case disabled
    case unconfigured
    case failed(String)
    case upToDate
    case pendingApproval(version: String)
    case applied(version: String)
}

public struct GlassResourceVerificationError: Error, Sendable, Equatable {
    public let code: String
    public init(code: String) { self.code = code }
}

/// Observable Runtime Resources & Auto-Update manager for macOS / SwiftUI.
@MainActor
@Observable
public final class GlassResourceManager {
    public let sdkVersion: String
    private var isRestoringState: Bool = false

    public var consent: GlassResourceConsent {
        didSet {
            guard !isRestoringState else { return }
            if consent == .disabled {
                let hadLiveState = activeBundle != nil || previousBundle != nil
                    || consecutiveFailures != 0 || circuitBreakerTripped
                activeBundle = nil
                previousBundle = nil
                consecutiveFailures = 0
                circuitBreakerTripped = false
                pendingManifest = nil
                if consent != oldValue || hadLiveState {
                    revision += 1
                    persistIfConfigured()
                }
            } else if consent != oldValue {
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
    public private(set) var highWaterVersion: String?
    public private(set) var lastPublishedAtEpochSeconds: UInt64 = 0
    public private(set) var lastManifestGeneratedAt: UInt64 = 0
    public var manifestURLString: String?
    public private(set) var pendingManifest: GlassManifestCandidate?
    @ObservationIgnored public var bundleDownloader: (@Sendable (URL) async throws -> Data)?
    public private(set) var revision: Int = 0
    private var trustedEd25519Keys: [String: Data] = [:]

    public init(
        sdkVersion: String = GlassGeneratedTokens.version,
        consent: GlassResourceConsent = .disabled,
        channel: GlassRolloutChannel = .stable,
        installId: String? = nil,
        maxFailuresBeforeRollback: Int = 3,
        persistenceKey: String? = "GlassDesign.RuntimeResources.v1"
    ) {
        self.sdkVersion = sdkVersion
        self.consent = consent
        self.channel = channel
        self.installId = installId ?? Self.persistentInstallID()
        self.maxFailuresBeforeRollback = max(1, maxFailuresBeforeRollback)
        self.persistenceKey = persistenceKey
        if let key = persistenceKey, let saved = UserDefaults.standard.string(forKey: key) {
            _ = importStateJSON(saved)
        }
    }

    private nonisolated static func persistentInstallID() -> String {
        let key = "GlassDesign.RuntimeResources.installID"
        if let existing = UserDefaults.standard.string(forKey: key), !existing.isEmpty {
            return existing
        }
        let fresh = UUID().uuidString
        UserDefaults.standard.set(fresh, forKey: key)
        return fresh
    }

    public var isUsingEmbeddedFallback: Bool { activeBundle == nil }
    public var activeVersion: String? { activeBundle?.version }
    public var previousVersion: String? { previousBundle?.version }
    public var hasTrustedSigningKeys: Bool { !trustedEd25519Keys.isEmpty }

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
            return GlassActivationOutcome(ok: false, errorCode: err, activeVersion: activeVersion, previousVersion: previousVersion)
        }

        // Identical bundle re-activation is a true no-op on rollback history.
        if let active = activeBundle,
           active.bundleId == bundle.bundleId,
           active.version == bundle.version,
           active.sha256.lowercased() == bundle.sha256.lowercased() {
            return GlassActivationOutcome(ok: true, errorCode: nil, activeVersion: active.version, previousVersion: previousVersion)
        }

        if let candVer = GlassSemVer.parse(bundle.version) {
            let hwVer = highWaterVersion.flatMap(GlassSemVer.parse)
            if hwVer == nil || candVer > hwVer! {
                highWaterVersion = bundle.version
            }
        }
        lastPublishedAtEpochSeconds = max(lastPublishedAtEpochSeconds, bundle.publishedAtEpochSeconds)
        let prev = activeVersion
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
        guard rawJSON.utf8.count <= 2 * 1024 * 1024,
              let bundle = GlassRuntimeResourceBundle.fromJSON(rawJSON) else {
            return GlassActivationOutcome(ok: false, errorCode: "invalid_bundle_json", activeVersion: activeVersion, previousVersion: previousVersion)
        }
        return activateBundle(
            bundle,
            hmacSecret: hmacSecret,
            signatureVerifier: signatureVerifier,
            explicitUserApproval: explicitUserApproval,
            nowEpochSeconds: nowEpochSeconds
        )
    }

    /// Unified cross-platform rollback: rolls back only when a `previous` bundle exists.
    /// When `previous == nil`, returns `rolledBack: false` and preserves `activeBundle` unchanged.
    /// Use `resetToEmbedded()` to explicitly clear to built-in resources.
    @discardableResult
    public func rollback() -> GlassRollbackResult {
        guard let previous = previousBundle else {
            return GlassRollbackResult(
                rolledBack: false,
                activeVersion: activeBundle?.version,
                usingEmbeddedFallback: activeBundle == nil
            )
        }
        activeBundle = previous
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

    /// Disables runtime resources, immediately clears `active` and `previous`, resets failure/breaker state,
    /// while preserving monotonic `highWaterVersion`, `lastPublishedAtEpochSeconds`, and `quarantinedVersions`.
    public func disableAndClear() {
        activeBundle = nil
        previousBundle = nil
        consecutiveFailures = 0
        circuitBreakerTripped = false
        pendingManifest = nil
        isRestoringState = true
        consent = .disabled
        isRestoringState = false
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
            if previousBundle != nil {
                _ = rollback()
            } else {
                // Render circuit breaker must never leave a known-broken bundle active.
                activeBundle = nil
                previousBundle = nil
                circuitBreakerTripped = true
                revision += 1
                persistIfConfigured()
            }
            return true
        }
        return false
    }

    public func resolveCustomIcon(_ key: String) -> String? {
        guard consent != .disabled, let raw = activeBundle?.customIcons[key] else { return nil }
        return Self.isSafeSvgFragment(raw) ? raw : nil
    }

    public func exportStateJSON() -> String? {
        var obj: [String: Any] = [
            "consent": consent.rawValue,
            "channel": channel.rawValue,
            "circuit_breaker_tripped": circuitBreakerTripped,
            "quarantined_versions": Array(quarantinedVersions).sorted(by: GlassRuntimeResourceBundle.canonicalKeyLess),
            "last_published_at_epoch_s": lastPublishedAtEpochSeconds,
            "last_manifest_generated_at": lastManifestGeneratedAt,
            "install_id": installId,
        ]
        if let hw = highWaterVersion { obj["high_water_version"] = hw }
        if let activeJson = activeBundle?.toJSONString() { obj["active_bundle_json"] = activeJson }
        if let previousJson = previousBundle?.toJSONString() { obj["previous_bundle_json"] = previousJson }
        if let manifestURLString { obj["manifest_url"] = manifestURLString }
        guard let data = try? JSONSerialization.data(withJSONObject: obj, options: [.sortedKeys]) else {
            return nil
        }
        return String(data: data, encoding: .utf8)
    }

    /// Fail-closed state restore: restores preferences, quarantine, and high-water marks.
    /// Does NOT activate persisted bundles without cryptographic verification (use `importStateJSONVerified`).
    @discardableResult
    public func importStateJSON(_ raw: String) -> Bool {
        importStateJSONVerified(raw, verifyBundles: false)
    }

    /// Restores persistent state and cryptographically re-verifies any persisted active and previous
    /// bundles against registered Ed25519 keys before trusting them.
    @discardableResult
    public func importStateJSONVerified(
        _ raw: String,
        verifyBundles: Bool = true,
        nowEpochSeconds: UInt64? = nil
    ) -> Bool {
        guard let data = raw.data(using: .utf8), data.count <= 4 * 1024 * 1024,
              !GlassRuntimeResourceBundle.hasDuplicateJSONKeys(data, maxBytes: 4 * 1024 * 1024),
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
            // Keep canonical `bundleId@version` entries; ignore legacy bare-version entries that could cross-ban bundles.
            self.quarantinedVersions = Set(q.filter { $0.contains("@") })
        }
        if let hw = obj["high_water_version"] as? String, let parsedHW = GlassSemVer.parse(hw) {
            if let current = self.highWaterVersion.flatMap(GlassSemVer.parse), current > parsedHW {
                // Keep higher monotonic high-water mark.
            } else {
                self.highWaterVersion = hw
            }
        }
        if let lp = GlassRuntimeResourceBundle.asUInt64(obj["last_published_at_epoch_s"]) {
            self.lastPublishedAtEpochSeconds = max(self.lastPublishedAtEpochSeconds, lp)
        }
        if let lg = GlassRuntimeResourceBundle.asUInt64(obj["last_manifest_generated_at"]) {
            self.lastManifestGeneratedAt = max(self.lastManifestGeneratedAt, lg)
        }
        if let mu = obj["manifest_url"] as? String {
            self.manifestURLString = mu
        }

        self.activeBundle = nil
        self.previousBundle = nil
        let now = nowEpochSeconds ?? UInt64(max(0, Date().timeIntervalSince1970))
        if verifyBundles, !self.circuitBreakerTripped, self.consent != .disabled {
            if let bundleJson = obj["active_bundle_json"] as? String,
               let bundle = GlassRuntimeResourceBundle.fromJSON(bundleJson),
               validate(
                   bundle,
                   hmacSecret: nil,
                   signatureVerifier: nil,
                   explicitUserApproval: true,
                   nowEpochSeconds: now
               ) == nil {
                self.activeBundle = bundle
            }

            if let prevJson = obj["previous_bundle_json"] as? String,
               let prev = GlassRuntimeResourceBundle.fromJSON(prevJson),
               verifyPersistedRollbackTarget(prev, nowEpochSeconds: now) {
                self.previousBundle = prev
            }
        }
        revision += 1
        return true
    }

    private func verifyPersistedRollbackTarget(_ bundle: GlassRuntimeResourceBundle, nowEpochSeconds: UInt64) -> Bool {
        if bundle.schemaVersion != glassRuntimeResourceSchemaVersion { return false }
        if bundle.bundleId.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return false }
        if let exp = bundle.expiresAtEpochSeconds, nowEpochSeconds > exp { return false }
        guard GlassSemVer.parse(bundle.version) != nil else { return false }
        if !Self.isSdkCompatible(sdkVersion, min: bundle.minSdkVersion, max: bundle.maxSdkVersion) { return false }
        if bundle.channel != channel { return false }
        if quarantinedVersions.contains("\(bundle.bundleId)@\(bundle.version)") { return false }
        if !Self.isRolloutEligible(bundleId: bundle.bundleId, installId: installId, percent: bundle.rolloutPercent) {
            return false
        }
        for value in bundle.opticsOverrides.values where !GlassRuntimeResourceBundle.isBoundedFinite(value) {
            return false
        }
        for tier in bundle.tierOverrides {
            for value in [tier.lightAlpha, tier.darkAlpha, tier.blur, tier.saturate] {
                if let v = value, !GlassRuntimeResourceBundle.isBoundedFinite(v) { return false }
            }
        }
        let payloadData = Data(bundle.canonicalPayload().utf8)
        guard Self.constantTimeEqualsIgnoreCase(Self.sha256Hex(payloadData), bundle.sha256) else { return false }

        // Ed25519 keyring signature required for persisted rollback target.
        guard !trustedEd25519Keys.isEmpty,
              bundle.signatureAlg.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() == "ed25519" else {
            return false
        }
        let candidates: [Data]
        if let kid = bundle.keyId?.trimmingCharacters(in: .whitespacesAndNewlines), !kid.isEmpty {
            guard let keyData = trustedEd25519Keys[kid] else { return false }
            candidates = [keyData]
        } else {
            candidates = Array(trustedEd25519Keys.values)
        }
        guard candidates.contains(where: { Self.verifyEd25519(publicKeyData: $0, message: payloadData, signatureHex: bundle.signature) }) else {
            return false
        }

        guard let prevVer = GlassSemVer.parse(bundle.version) else { return false }
        if let active = activeBundle {
            guard let activeVer = GlassSemVer.parse(active.version), prevVer <= activeVer else { return false }
        }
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

        // Tier surface uniqueness and numeric domain guard must precede canonical formatting.
        var seenSurfaces: [FfiSurfaceKind] = []
        for tier in bundle.tierOverrides {
            if seenSurfaces.contains(tier.surface) { return "invalid_tier_surface" }
            seenSurfaces.append(tier.surface)
        }
        for value in bundle.opticsOverrides.values where !GlassRuntimeResourceBundle.isBoundedFinite(value) {
            return "invalid_numeric_range"
        }
        for tier in bundle.tierOverrides {
            for value in [tier.lightAlpha, tier.darkAlpha, tier.blur, tier.saturate] {
                if let v = value, !GlassRuntimeResourceBundle.isBoundedFinite(v) {
                    return "invalid_numeric_range"
                }
            }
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
        if bundle.publishedAtEpochSeconds > nowEpochSeconds
            && bundle.publishedAtEpochSeconds - nowEpochSeconds > 300 {
            return "published_in_future"
        }
        if !isRestoringState, bundle.publishedAtEpochSeconds < lastPublishedAtEpochSeconds {
            return "published_at_rollback"
        }

        guard let incomingVer = GlassSemVer.parse(bundle.version) else { return "invalid_version" }
        // Quarantine takes precedence over idempotent / version_replay outcomes.
        if quarantinedVersions.contains("\(bundle.bundleId)@\(bundle.version)") {
            return "bundle_quarantined"
        }
        if let active = activeBundle, let activeVer = GlassSemVer.parse(active.version), incomingVer < activeVer {
            return "downgrade_not_allowed"
        }
        if let hw = highWaterVersion, let hwVer = GlassSemVer.parse(hw), incomingVer < hwVer {
            return "downgrade_not_allowed"
        }
        if !isRestoringState {
            let matchesHighWater = highWaterVersion.flatMap(GlassSemVer.parse).map {
                GlassSemVer.precedenceEquals(incomingVer, $0)
            } ?? false
            let matchesActiveVersion = activeBundle.flatMap { GlassSemVer.parse($0.version) }.map {
                GlassSemVer.precedenceEquals(incomingVer, $0)
            } ?? false
            if matchesHighWater || matchesActiveVersion {
                let idempotent = activeBundle.map {
                    $0.bundleId == bundle.bundleId
                        && $0.sha256.lowercased() == bundle.sha256.lowercased()
                } ?? false
                if !idempotent { return "version_replay" }
            }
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

    // MARK: - Manifest verification and update loop

    /// Pure offline verification of a signed manifest string (no network I/O).
    public func verifyManifest(
        _ raw: String,
        manifestURL: URL? = nil,
        expectedChannel: GlassRolloutChannel? = nil,
        nowEpochSeconds: TimeInterval? = nil,
        explicitUserApproval: Bool = false
    ) -> Result<GlassManifestCandidate, GlassResourceVerificationError> {
        _ = explicitUserApproval
        func fail(_ code: String) -> Result<GlassManifestCandidate, GlassResourceVerificationError> {
            .failure(GlassResourceVerificationError(code: code))
        }

        guard let data = raw.data(using: .utf8), data.count <= 65_536 else { return fail("manifest_too_large") }
        guard let manifest = GlassRuntimeResourceManifest.fromJSON(data) else { return fail("invalid_manifest_json") }
        guard manifest.signatureAlg == "ed25519" else { return fail("invalid_manifest_signature") }
        guard !trustedEd25519Keys.isEmpty else { return fail("signature_required") }

        let trimmedKeyId = manifest.keyId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedKeyId.isEmpty, let keyData = trustedEd25519Keys[trimmedKeyId] else {
            return fail("invalid_signature")
        }
        let payload = Data(manifest.canonicalPayload().utf8)
        guard Self.verifyEd25519(publicKeyData: keyData, message: payload, signatureHex: manifest.signature) else {
            return fail("invalid_manifest_signature")
        }

        guard manifest.schemaVersion == glassRuntimeResourceSchemaVersion else { return fail("unsupported_schema_version") }
        let targetChannel = expectedChannel ?? channel
        guard manifest.channel == targetChannel else { return fail("manifest_channel_mismatch") }
        guard Self.isSdkCompatible(sdkVersion, min: manifest.minSdkVersion, max: manifest.maxSdkVersion) else {
            return fail("sdk_incompatible")
        }
        guard let now = nowEpochSeconds ?? Optional(Date().timeIntervalSince1970) else { return fail("invalid_time") }
        if let exp = manifest.expiresAtEpochSeconds, now > TimeInterval(exp) { return fail("bundle_expired") }
        if TimeInterval(manifest.publishedAtEpochSeconds) > now + 300 { return fail("published_in_future") }
        guard let manifestVer = GlassSemVer.parse(manifest.version) else { return fail("invalid_version") }

        var activeSameVersion = false
        var activeShaMatches = false
        if let active = activeBundle, let activeVer = GlassSemVer.parse(active.version) {
            activeSameVersion = GlassSemVer.precedenceEquals(activeVer, manifestVer)
            activeShaMatches = active.sha256.lowercased() == manifest.bundleSha256.lowercased()
        }
        let isIdempotentActive = activeSameVersion && activeShaMatches

        if let hw = highWaterVersion, let hwVer = GlassSemVer.parse(hw) {
            if manifestVer < hwVer { return fail("manifest_rollback") }
            if GlassSemVer.precedenceEquals(manifestVer, hwVer) && !isIdempotentActive {
                return fail("version_replay")
            }
        }
        if activeSameVersion && !isIdempotentActive {
            return fail("version_replay")
        }

        // Anti-freeze only rejects strictly older manifests; same-second signed releases pass freshness.
        if manifest.generatedAtEpochSeconds < lastManifestGeneratedAt {
            return fail("manifest_stale_generated_at")
        }
        guard Self.isRolloutEligible(
            bundleId: manifest.bundleFile,
            installId: installId,
            percent: manifest.rolloutPercent
        ) else {
            return fail("rollout_not_eligible")
        }

        return .success(GlassManifestCandidate(manifest: manifest, manifestURL: manifestURL))
    }

    nonisolated static func isAllowedDownloadURL(_ url: URL) -> Bool {
        guard let scheme = url.scheme?.lowercased() else { return false }
        if scheme == "https" { return true }
        if scheme == "http", let host = url.host?.lowercased(), host == "127.0.0.1" || host == "localhost" {
            return true
        }
        return false
    }

    /// Checks for a signed manifest update. When `manifestURL` is omitted, uses `manifestURLString`.
    /// Never performs network I/O when consent is `.disabled`, URL is missing/invalid, or no trusted key exists.
    public func checkForUpdates(manifestURL: URL? = nil) async -> GlassUpdateOutcome {
        guard consent != .disabled else { return .disabled }
        let targetURL = manifestURL ?? manifestURLString.flatMap { URL(string: $0) }
        guard let url = targetURL else { return .unconfigured }
        guard Self.isAllowedDownloadURL(url) else { return .failed("invalid_manifest_url") }
        guard !trustedEd25519Keys.isEmpty else { return .failed("signature_required") }

        do {
            let manifestData = try await fetchData(from: url, maxBytes: 65_536)
            guard let raw = String(data: manifestData, encoding: .utf8) else {
                return .failed("invalid_manifest_json")
            }
            switch verifyManifest(raw, manifestURL: url) {
            case .failure(let err):
                return .failed(err.code)
            case .success(let candidate):
                // Never advance lastManifestGeneratedAt before bundle download + hash check + activation succeed.
                if consent == .autoApplyCompatible {
                    return await downloadAndActivate(candidate, explicitUserApproval: false)
                } else {
                    pendingManifest = candidate
                    persistIfConfigured()
                    return .pendingApproval(version: candidate.manifest.version)
                }
            }
        } catch {
            return .failed("network_error")
        }
    }

    /// Downloads and activates the pending manifest candidate after explicit user approval.
    public func applyPendingUpdate() async -> Bool {
        guard let candidate = pendingManifest, consent != .disabled else { return false }
        let outcome = await downloadAndActivate(candidate, explicitUserApproval: true)
        if case .applied = outcome {
            pendingManifest = nil
            return true
        }
        return false
    }

    private func downloadAndActivate(
        _ candidate: GlassManifestCandidate,
        explicitUserApproval: Bool
    ) async -> GlassUpdateOutcome {
        let m = candidate.manifest
        guard let bundleURL = candidate.bundleDownloadURL() else {
            return .failed("invalid_bundle_file")
        }
        do {
            let bundleData = try await fetchData(from: bundleURL, maxBytes: 2 * 1024 * 1024)
            guard Self.constantTimeEqualsIgnoreCase(Self.sha256Hex(bundleData), m.bundleFileSha256) else {
                return .failed("integrity_mismatch")
            }
            guard var rawBundle = String(data: bundleData, encoding: .utf8) else {
                return .failed("invalid_bundle_json")
            }
            if rawBundle.hasPrefix("\u{FEFF}") { rawBundle.removeFirst() }
            guard let parsed = GlassRuntimeResourceBundle.fromJSON(rawBundle) else {
                return .failed("invalid_bundle_json")
            }
            guard Self.constantTimeEqualsIgnoreCase(parsed.sha256, m.bundleSha256) else {
                return .failed("bundle_hash_mismatch")
            }
            guard parsed.version == m.version, parsed.channel == m.channel else {
                return .failed("bundle_version_mismatch")
            }

            let outcome = activateJSONBundle(
                rawBundle,
                explicitUserApproval: explicitUserApproval,
                nowEpochSeconds: UInt64(max(0, Date().timeIntervalSince1970))
            )
            if outcome.ok {
                lastManifestGeneratedAt = max(lastManifestGeneratedAt, m.generatedAtEpochSeconds)
                pendingManifest = nil
                persistIfConfigured()
                return .applied(version: parsed.version)
            }
            return .failed(outcome.errorCode ?? "activation_failed")
        } catch {
            return .failed("network_error")
        }
    }

    private func fetchData(from url: URL, maxBytes: Int) async throws -> Data {
        if let downloader = bundleDownloader {
            let data = try await downloader(url)
            guard data.count <= maxBytes else { throw URLError(.dataLengthExceedsMaximum) }
            return data
        }
        return try await Self.downloadDataWithSession(from: url, maxBytes: maxBytes)
    }

    private nonisolated static func downloadDataWithSession(from url: URL, maxBytes: Int) async throws -> Data {
        let config = URLSessionConfiguration.ephemeral
        config.timeoutIntervalForRequest = 15
        config.timeoutIntervalForResource = 30
        let session = URLSession(configuration: config)
        defer { session.finishTasksAndInvalidate() }
        let (data, response) = try await session.data(from: url)
        guard let http = response as? HTTPURLResponse, http.statusCode == 200,
              let finalURL = response.url, isAllowedDownloadURL(finalURL) else {
            throw URLError(.badServerResponse)
        }
        guard data.count <= maxBytes else { throw URLError(.dataLengthExceedsMaximum) }
        return data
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

    /// Strict allowlist SVG fragment sanitizer matching `spec/svg-safety-vectors.json` and
    /// `glass-core::runtime_resources::is_safe_svg_fragment` byte-for-byte:
    /// - Trimmed UTF-8 length 1...16384.
    /// - Bare path `d` strings only contain `[MmLlHhVvCcSsQqTtAaZz0-9.,+-eE \t\r\n]`.
    /// - Markup contains 1+ exact-lowercase self-closing tags from the 6-shape allowlist (`path`, `circle`,
    ///   `rect`, `line`, `polyline`, `polygon`), with per-tag + common attribute allowlists, no duplicate
    ///   attributes, exact `name="value"` syntax (no whitespace around `=`, double quotes only), non-empty
    ///   printable ASCII values excluding `< > ' & \ ; ( ) { }` and case-insensitive unsafe substrings.
    public nonisolated static func isSafeSvgFragment(_ raw: String) -> Bool {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        let bytes = Array(trimmed.utf8)
        let n = bytes.count
        guard n >= 1, n <= 16_384 else { return false }

        let ws: Set<UInt8> = [0x20, 0x09, 0x0A, 0x0D]
        let bareAllowed: Set<UInt8> = Set("MmLlHhVvCcSsQqTtAaZz0123456789.,+-eE \t\r\n".utf8)

        if bytes[0] != 0x3C { // '<'
            return bytes.allSatisfy { bareAllowed.contains($0) }
        }
        // '&' entity injection never allowed in markup.
        if bytes.contains(0x26) { return false }

        let tagAttrs: [String: Set<String>] = [
            "path": ["d"],
            "circle": ["cx", "cy", "r"],
            "rect": ["x", "y", "width", "height", "rx", "ry"],
            "line": ["x1", "y1", "x2", "y2"],
            "polyline": ["points"],
            "polygon": ["points"],
        ]
        let commonAttrs: Set<String> = [
            "fill", "stroke", "stroke-width", "stroke-linecap", "stroke-linejoin",
            "opacity", "fill-opacity", "stroke-opacity",
        ]
        let forbiddenValueBytes: Set<UInt8> = [
            0x3C, 0x3E, 0x27, 0x26, 0x5C, 0x3B, 0x28, 0x29, 0x7B, 0x7D,
        ] // < > ' & \ ; ( ) { }
        let badValueSubstrings = ["url", "expression", "javascript", "vbscript", "data:", "behavior", "@"]

        var i = 0
        var tagCount = 0

        while true {
            while i < n, ws.contains(bytes[i]) { i += 1 }
            if i >= n { break }
            guard bytes[i] == 0x3C else { return false } // '<'
            i += 1
            if i < n, bytes[i] == 0x2F || bytes[i] == 0x21 || bytes[i] == 0x3F { // '/', '!', '?'
                return false
            }

            // Tag name token scan matching Rust (`[A-Za-z0-9-]`), then exact lowercase allowlist lookup.
            let nameStart = i
            while i < n,
                  (bytes[i] >= 65 && bytes[i] <= 90) || (bytes[i] >= 97 && bytes[i] <= 122)
                      || (bytes[i] >= 48 && bytes[i] <= 57) || bytes[i] == 0x2D {
                i += 1
            }
            guard i > nameStart else { return false }
            let tag = String(decoding: bytes[nameStart..<i], as: UTF8.self)
            guard let geometryAttrs = tagAttrs[tag] else { return false }
            tagCount += 1

            let allowedAttrs = geometryAttrs.union(commonAttrs)
            var seenAttrs: Set<String> = []

            // Tag body loop until self-closing `/>`, aligned with Rust `is_safe_svg_fragment`.
            while true {
                while i < n, ws.contains(bytes[i]) { i += 1 }
                if i >= n { return false }
                if bytes[i] == 0x2F { // '/'
                    guard i + 1 < n, bytes[i + 1] == 0x3E else { return false } // '>'
                    i += 2
                    break
                }

                let attrStart = i
                while i < n,
                      (bytes[i] >= 65 && bytes[i] <= 90) || (bytes[i] >= 97 && bytes[i] <= 122)
                          || (bytes[i] >= 48 && bytes[i] <= 57) || bytes[i] == 0x2D {
                    i += 1
                }
                guard i > attrStart else { return false }
                let attrName = String(decoding: bytes[attrStart..<i], as: UTF8.self)
                guard allowedAttrs.contains(attrName), !seenAttrs.contains(attrName) else { return false }
                seenAttrs.insert(attrName)

                // Exact '=' immediately after name, then immediate '"'.
                guard i < n, bytes[i] == 0x3D else { return false }
                i += 1
                guard i < n, bytes[i] == 0x22 else { return false }
                i += 1

                let valueStart = i
                while i < n, bytes[i] != 0x22 {
                    let b = bytes[i]
                    guard b >= 0x20, b <= 0x7E, !forbiddenValueBytes.contains(b) else { return false }
                    i += 1
                }
                guard i > valueStart, i < n, bytes[i] == 0x22 else { return false }
                let value = String(decoding: bytes[valueStart..<i], as: UTF8.self).lowercased()
                for bad in badValueSubstrings where value.contains(bad) {
                    return false
                }
                i += 1 // closing quote
            }
        }
        return tagCount > 0
    }

    /// Uppercase acronym alias for callers spelling the acronym explicitly.
    public nonisolated static func isSafeSVGFragment(_ raw: String) -> Bool {
        isSafeSvgFragment(raw)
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

// All mutable state of `GlassResourceManager` is isolated to `@MainActor`.
extension GlassResourceManager: @unchecked Sendable {}

private struct GlassResourcesEnvironmentKey: EnvironmentKey {
    // Nonisolated EnvironmentKey conformance. Per-root `GlassThemeRoot`/`GlassFrameworkApp` always injects
    // a fresh per-tree `GlassResourceManager`; this default only serves unrooted previews/smoke hosts and
    // intentionally avoids shared UserDefaults persistence side effects.
    nonisolated static let defaultValue: GlassResourceManager = MainActor.assumeIsolated {
        GlassResourceManager(persistenceKey: nil)
    }
}

public extension EnvironmentValues {
    var glassResources: GlassResourceManager {
        get { self[GlassResourcesEnvironmentKey.self] }
        set { self[GlassResourcesEnvironmentKey.self] = newValue }
    }
}
