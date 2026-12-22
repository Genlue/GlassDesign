package com.glassdesign.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.glassdesign.ffi.FfiGlassOptics
import com.glassdesign.ffi.FfiGlassTierSpec
import com.glassdesign.ffi.GlassCoreBridge
import com.glassdesign.glass.SurfaceKind
import com.glassdesign.tokens.GlassGeneratedTokens
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Runtime Resources & Auto-Update engine for Android (`glass-design`).
 *
 * Mirrors `glass-core::runtime_resources` semantics with:
 * - Explicit user consent gating
 * - Fail-closed cryptographic signature verification (Ed25519 key ring with `key_id` rotation)
 * - Anti-downgrade (SemVer 2.0 ordering), anti-replay (`expires_at_epoch_s`), and version quarantine
 * - Delimiter-safe canonical serialization & strict JSON parsing (no duplicate keys, strict channel/rollout)
 * - Atomic swap, instant rollback, circuit-breaker (without locking healthy previous versions), and JSON persistence
 */
const val GLASS_RUNTIME_RESOURCE_SCHEMA_VERSION: Int = 1

enum class GlassRolloutChannel(val wireName: String) {
    Stable("stable"),
    Beta("beta"),
    Canary("canary"),
}

enum class GlassResourceConsent(val wireName: String) {
    Disabled("disabled"),
    NotifyOnly("notify_only"),
    AutoApplyCompatible("auto_apply_compatible"),
}

@Immutable
data class GlassSemVer(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val prerelease: String? = null,
) : Comparable<GlassSemVer> {
    override fun compareTo(other: GlassSemVer): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)
        return when {
            prerelease == null && other.prerelease == null -> 0
            prerelease == null && other.prerelease != null -> 1
            prerelease != null && other.prerelease == null -> -1
            else -> comparePrerelease(prerelease!!, other.prerelease!!)
        }
    }

    companion object {
        private fun comparePrerelease(a: String, b: String): Int {
            val pa = a.split('.')
            val pb = b.split('.')
            val max = maxOf(pa.size, pb.size)
            for (i in 0 until max) {
                if (i >= pa.size) return -1
                if (i >= pb.size) return 1
                val sa = pa[i]
                val sb = pb[i]
                if (sa == sb) continue
                val na = sa.toLongOrNull()
                val nb = sb.toLongOrNull()
                val cmp = when {
                    na != null && nb != null -> na.compareTo(nb)
                    na != null -> -1
                    nb != null -> 1
                    else -> sa.compareTo(sb)
                }
                if (cmp != 0) return cmp
            }
            return 0
        }

        private fun isAsciiDigit(ch: Char): Boolean = ch in '0'..'9'
        private fun isAsciiPreChar(ch: Char): Boolean = ch in '0'..'9' || ch in 'a'..'z' || ch in 'A'..'Z' || ch == '-'

        private fun parseNumericSegment(s: String): Int? {
            if (s.isEmpty() || !s.all(::isAsciiDigit)) return null
            if (s.length > 1 && s[0] == '0') return null
            return s.toIntOrNull()?.takeIf { it >= 0 }
        }

        fun parse(raw: String): GlassSemVer? {
            val trimmed = raw.trim().removePrefix("v")
            val withoutBuild = if ('+' in trimmed) {
                val idx = trimmed.indexOf('+')
                if (idx == trimmed.length - 1) return null
                trimmed.substring(0, idx)
            } else {
                trimmed
            }
            val dashIdx = withoutBuild.indexOf('-')
            val core: String
            val prerelease: String?
            if (dashIdx >= 0) {
                core = withoutBuild.substring(0, dashIdx)
                val pre = withoutBuild.substring(dashIdx + 1)
                if (pre.isEmpty() || pre.split('.').any { seg ->
                        seg.isEmpty() ||
                            !seg.all(::isAsciiPreChar) ||
                            (seg.length > 1 && seg[0] == '0' && seg.all(::isAsciiDigit))
                    }
                ) {
                    return null
                }
                prerelease = pre
            } else {
                core = withoutBuild
                prerelease = null
            }
            val parts = core.split('.')
            if (parts.size != 3) return null
            val maj = parseNumericSegment(parts[0]) ?: return null
            val min = parseNumericSegment(parts[1]) ?: return null
            val pat = parseNumericSegment(parts[2]) ?: return null
            return GlassSemVer(maj, min, pat, prerelease)
        }
    }
}

@Immutable
data class GlassTierOverride(
    val surface: SurfaceKind,
    val lightAlpha: Double? = null,
    val darkAlpha: Double? = null,
    val blur: Double? = null,
    val saturate: Double? = null,
)

/**
 * Deterministic cross-platform fixed-point decimal formatter (round half away from zero,
 * `-0.0` normalized to `0.0`). Bit-for-bit identical to Rust, Swift, and Node.js.
 */
internal fun formatCanonicalFixed(value: Double, decimals: Int): String {
    var scale = 1L
    repeat(decimals) { scale *= 10L }
    if (!value.isFinite() || value == 0.0) {
        return "0." + "0".repeat(decimals)
    }
    val neg = value < 0.0
    val scaled = kotlin.math.floor(kotlin.math.abs(value) * scale.toDouble() + 0.5).toLong()
    if (scaled == 0L) {
        return "0." + "0".repeat(decimals)
    }
    val intPart = scaled / scale
    val fracPart = (scaled % scale).toString().padStart(decimals, '0')
    return if (neg) "-$intPart.$fracPart" else "$intPart.$fracPart"
}

private fun escapeCanonical(input: String): String {
    val sb = StringBuilder(input.length)
    for (ch in input) {
        when (ch) {
            '\\' -> sb.append("\\\\")
            '\n' -> sb.append("\\n")
            '\r' -> sb.append("\\r")
            '=' -> sb.append("\\=")
            else -> sb.append(ch)
        }
    }
    return sb.toString()
}

@Immutable
data class GlassRuntimeResourceBundle(
    val schemaVersion: Int = GLASS_RUNTIME_RESOURCE_SCHEMA_VERSION,
    val bundleId: String,
    val version: String,
    val minSdkVersion: String,
    val maxSdkVersion: String? = null,
    val channel: GlassRolloutChannel = GlassRolloutChannel.Stable,
    val rolloutPercent: Int = 100,
    val publishedAtEpochSeconds: Long = 0L,
    val expiresAtEpochSeconds: Long? = null,
    val keyId: String? = null,
    val sha256: String,
    val signatureAlg: String = "ed25519",
    val signature: String = "",
    val accentDefault: String? = null,
    val lightColorOverrides: Map<String, String> = emptyMap(),
    val darkColorOverrides: Map<String, String> = emptyMap(),
    val opticsOverrides: Map<String, Double> = emptyMap(),
    val tierOverrides: List<GlassTierOverride> = emptyList(),
    val customIcons: Map<String, String> = emptyMap(),
    val cssVarOverrides: Map<String, String> = emptyMap(),
) {
    /**
     * Delimiter-safe canonical payload identical to `crates/glass-core/src/runtime_resources.rs`
     * and `scripts/build-resource-bundle.mjs`.
     */
    fun canonicalPayload(): String {
        val sb = StringBuilder()
        sb.append("schema=").append(schemaVersion).append('\n')
        sb.append("id=").append(escapeCanonical(bundleId)).append('\n')
        sb.append("version=").append(escapeCanonical(version)).append('\n')
        sb.append("min_sdk=").append(escapeCanonical(minSdkVersion)).append('\n')
        sb.append("max_sdk=").append(escapeCanonical(maxSdkVersion ?: "")).append('\n')
        sb.append("channel=").append(channel.wireName).append('\n')
        sb.append("rollout=").append(rolloutPercent).append('\n')
        sb.append("published_at=").append(publishedAtEpochSeconds).append('\n')
        sb.append("expires_at=").append(expiresAtEpochSeconds?.toString() ?: "").append('\n')
        sb.append("key_id=").append(escapeCanonical(keyId ?: "")).append('\n')
        sb.append("accent=").append(escapeCanonical(accentDefault ?: "")).append('\n')

        lightColorOverrides.entries.sortedWith(compareBy({ it.key }, { it.value })).forEach { (k, v) ->
            sb.append("light.").append(escapeCanonical(k)).append('=').append(escapeCanonical(v)).append('\n')
        }
        darkColorOverrides.entries.sortedWith(compareBy({ it.key }, { it.value })).forEach { (k, v) ->
            sb.append("dark.").append(escapeCanonical(k)).append('=').append(escapeCanonical(v)).append('\n')
        }
        opticsOverrides.entries.sortedBy { it.key }.forEach { (k, v) ->
            sb.append("optics.").append(escapeCanonical(k)).append('=')
                .append(formatCanonicalFixed(v, 6)).append('\n')
        }
        tierOverrides.sortedBy { it.surface.name.lowercase() }.forEach { t ->
            val fmt = { d: Double? -> d?.let { formatCanonicalFixed(it, 4) } ?: "" }
            sb.append("tier.")
                .append(t.surface.name.lowercase())
                .append('=')
                .append(fmt(t.lightAlpha)).append(',')
                .append(fmt(t.darkAlpha)).append(',')
                .append(fmt(t.blur)).append(',')
                .append(fmt(t.saturate))
                .append('\n')
        }
        customIcons.entries.sortedWith(compareBy({ it.key }, { it.value })).forEach { (k, v) ->
            sb.append("icon.").append(escapeCanonical(k)).append('=').append(escapeCanonical(v)).append('\n')
        }
        cssVarOverrides.entries.sortedWith(compareBy({ it.key }, { it.value })).forEach { (k, v) ->
            sb.append("css.").append(escapeCanonical(k)).append('=').append(escapeCanonical(v)).append('\n')
        }
        return sb.toString()
    }

    companion object {
        /**
         * Strict pure-Kotlin RFC 8259 JSON deserializer matching `scripts/build-resource-bundle.mjs`.
         * Rejects duplicate keys, unknown channels, and out-of-range `rollout_percent`.
         */
        fun fromJson(raw: String): GlassRuntimeResourceBundle? {
            val root = runCatching { MiniJsonParser(raw).parseRoot() }.getOrNull() as? Map<*, *> ?: return null
            val schemaVersion = (root["schema_version"] as? Long)?.toInt() ?: return null
            val bundleId = root["bundle_id"] as? String ?: return null
            val version = root["version"] as? String ?: return null
            val minSdkVersion = root["min_sdk_version"] as? String ?: return null
            val maxSdkVersion = when (val m = root["max_sdk_version"]) {
                null -> null
                is String -> m
                else -> return null
            }
            val channel = if (root.containsKey("channel")) {
                val channelRaw = (root["channel"] as? String)?.lowercase() ?: return null
                GlassRolloutChannel.entries.firstOrNull { it.wireName == channelRaw } ?: return null
            } else {
                GlassRolloutChannel.Stable
            }
            val rolloutPercent = if (root.containsKey("rollout_percent")) {
                val n = (root["rollout_percent"] as? Long)?.toInt() ?: return null
                if (n !in 0..100) return null
                n
            } else {
                100
            }
            val publishedAt = if (root.containsKey("published_at_epoch_s")) {
                (root["published_at_epoch_s"] as? Long) ?: return null
            } else {
                0L
            }
            val expiresAt = when (val e = root["expires_at_epoch_s"]) {
                null -> null
                is Long -> e
                else -> return null
            }
            val keyId = when (val k = root["key_id"]) {
                null -> null
                is String -> k
                else -> return null
            }
            val sha256 = root["sha256"] as? String ?: return null
            val signatureAlg = root["signature_alg"] as? String ?: "none"
            val signature = root["signature"] as? String ?: ""
            val accentDefault = when (val a = root["accent_default"]) {
                null -> null
                is String -> a
                else -> return null
            }

            val lightColors = parseStringMap(root["light_color_overrides"]) ?: return null
            val darkColors = parseStringMap(root["dark_color_overrides"]) ?: return null
            val optics = parseDoubleMap(root["optics_overrides"]) ?: return null
            val customIcons = parseStringMap(root["custom_icons"]) ?: return null
            val cssVars = parseStringMap(root["css_var_overrides"]) ?: return null

            val tierOverrides = mutableListOf<GlassTierOverride>()
            val rawTiers = root["tier_overrides"]
            if (rawTiers != null) {
                val list = rawTiers as? List<*> ?: return null
                for (entry in list) {
                    val obj = entry as? Map<*, *> ?: return null
                    val surfName = (obj["surface"] as? String)?.lowercase() ?: return null
                    val surface = SurfaceKind.entries.firstOrNull { it.name.lowercase() == surfName } ?: return null
                    tierOverrides.add(
                        GlassTierOverride(
                            surface = surface,
                            lightAlpha = (obj["light_alpha"] as? Number)?.toDouble(),
                            darkAlpha = (obj["dark_alpha"] as? Number)?.toDouble(),
                            blur = (obj["blur"] as? Number)?.toDouble(),
                            saturate = (obj["saturate"] as? Number)?.toDouble(),
                        ),
                    )
                }
            }

            return GlassRuntimeResourceBundle(
                schemaVersion = schemaVersion,
                bundleId = bundleId,
                version = version,
                minSdkVersion = minSdkVersion,
                maxSdkVersion = maxSdkVersion,
                channel = channel,
                rolloutPercent = rolloutPercent,
                publishedAtEpochSeconds = publishedAt,
                expiresAtEpochSeconds = expiresAt,
                keyId = keyId,
                sha256 = sha256,
                signatureAlg = signatureAlg,
                signature = signature,
                accentDefault = accentDefault,
                lightColorOverrides = lightColors,
                darkColorOverrides = darkColors,
                opticsOverrides = optics,
                tierOverrides = tierOverrides,
                customIcons = customIcons,
                cssVarOverrides = cssVars,
            )
        }

        private fun parseStringMap(raw: Any?): Map<String, String>? {
            if (raw == null) return emptyMap()
            return when (raw) {
                is Map<*, *> -> buildMap {
                    for ((k, v) in raw) {
                        val ks = k as? String ?: return null
                        val vs = v as? String ?: return null
                        put(ks, vs)
                    }
                }
                is List<*> -> buildMap {
                    for (item in raw) {
                        val pair = item as? List<*> ?: return null
                        if (pair.size != 2) return null
                        val ks = pair[0] as? String ?: return null
                        val vs = pair[1] as? String ?: return null
                        put(ks, vs)
                    }
                }
                else -> null
            }
        }

        private fun parseDoubleMap(raw: Any?): Map<String, Double>? {
            if (raw == null) return emptyMap()
            return when (raw) {
                is Map<*, *> -> buildMap {
                    for ((k, v) in raw) {
                        val ks = k as? String ?: return null
                        val vd = (v as? Number)?.toDouble() ?: return null
                        if (!vd.isFinite()) return null
                        put(ks, vd)
                    }
                }
                is List<*> -> buildMap {
                    for (item in raw) {
                        val pair = item as? List<*> ?: return null
                        if (pair.size != 2) return null
                        val ks = pair[0] as? String ?: return null
                        val vd = (pair[1] as? Number)?.toDouble() ?: return null
                        if (!vd.isFinite()) return null
                        put(ks, vd)
                    }
                }
                else -> null
            }
        }
    }
}

private const val MAX_JSON_CHARS = 2 * 1024 * 1024

private class MiniJsonParser(private val src: String) {
    private var pos = 0

    fun parseRoot(): Any? {
        if (src.length > MAX_JSON_CHARS) error("too_large")
        skipWs()
        val v = parseValue(0)
        skipWs()
        if (pos != src.length) error("trailing")
        return v
    }

    private fun skipWs() {
        while (pos < src.length && (src[pos] == ' ' || src[pos] == '\t' || src[pos] == '\r' || src[pos] == '\n')) {
            pos++
        }
    }

    private fun parseValue(depth: Int): Any? {
        if (depth > 32) error("depth")
        skipWs()
        if (pos >= src.length) error("eof")
        return when (src[pos]) {
            '{' -> parseObject(depth + 1)
            '[' -> parseArray(depth + 1)
            '"' -> parseString()
            't' -> expect("true", true)
            'f' -> expect("false", false)
            'n' -> expect("null", null)
            '-', in '0'..'9' -> parseNumber()
            else -> error("unexpected")
        }
    }

    private fun expect(lit: String, value: Any?): Any? {
        if (!src.startsWith(lit, pos)) error("literal")
        pos += lit.length
        return value
    }

    private fun parseObject(depth: Int): Map<String, Any?> {
        pos++ // '{'
        skipWs()
        val map = LinkedHashMap<String, Any?>()
        if (pos < src.length && src[pos] == '}') {
            pos++
            return map
        }
        while (true) {
            skipWs()
            if (pos >= src.length || src[pos] != '"') error("key")
            val key = parseString()
            if (map.containsKey(key)) error("duplicate_key")
            skipWs()
            if (pos >= src.length || src[pos] != ':') error("colon")
            pos++
            map[key] = parseValue(depth)
            skipWs()
            if (pos >= src.length) error("eof")
            when (src[pos]) {
                ',' -> pos++
                '}' -> {
                    pos++
                    return map
                }
                else -> error("obj")
            }
        }
    }

    private fun parseArray(depth: Int): List<Any?> {
        pos++ // '['
        skipWs()
        val list = ArrayList<Any?>()
        if (pos < src.length && src[pos] == ']') {
            pos++
            return list
        }
        while (true) {
            list.add(parseValue(depth))
            skipWs()
            if (pos >= src.length) error("eof")
            when (src[pos]) {
                ',' -> pos++
                ']' -> {
                    pos++
                    return list
                }
                else -> error("arr")
            }
        }
    }

    private fun parseString(): String {
        pos++ // '"'
        val sb = StringBuilder()
        while (pos < src.length) {
            val ch = src[pos++]
            when (ch) {
                '"' -> return sb.toString()
                '\\' -> {
                    if (pos >= src.length) error("esc")
                    when (val e = src[pos++]) {
                        '"', '\\', '/' -> sb.append(e)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 > src.length) error("hex")
                            val code = src.substring(pos, pos + 4).toInt(16)
                            pos += 4
                            sb.append(code.toChar())
                        }
                        else -> error("esc")
                    }
                }
                else -> {
                    if (ch.code < 0x20) error("ctrl")
                    sb.append(ch)
                }
            }
        }
        error("unterminated")
    }

    private fun parseNumber(): Number {
        val start = pos
        if (src[pos] == '-') pos++
        val digitStart = pos
        if (pos >= src.length) error("num")
        if (src[pos] == '0') {
            pos++
            if (pos < src.length && src[pos] in '0'..'9') error("leading_zero")
        } else if (src[pos] in '1'..'9') {
            pos++
            while (pos < src.length && src[pos] in '0'..'9') pos++
        } else {
            error("num")
        }
        if (pos == digitStart) error("num")
        var isFloat = false
        if (pos < src.length && src[pos] == '.') {
            isFloat = true
            pos++
            val fracStart = pos
            while (pos < src.length && src[pos] in '0'..'9') pos++
            if (pos == fracStart) error("frac")
        }
        if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
            isFloat = true
            pos++
            if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
            val expStart = pos
            while (pos < src.length && src[pos] in '0'..'9') pos++
            if (pos == expStart) error("exp")
        }
        val token = src.substring(start, pos)
        return if (isFloat) token.toDouble() else token.toLongOrNull() ?: token.toDouble()
    }
}

@Immutable
data class GlassActivationOutcome(
    val ok: Boolean,
    val errorCode: String? = null,
    val activeVersion: String? = null,
    val previousVersion: String? = null,
)

@Immutable
data class GlassRollbackResult(
    val rolledBack: Boolean,
    val activeVersion: String? = null,
    val usingEmbeddedFallback: Boolean = true,
)

@Stable
class GlassResourceManager(
    val sdkVersion: String = GlassGeneratedTokens.VERSION,
    initialConsent: GlassResourceConsent = GlassResourceConsent.Disabled,
    initialChannel: GlassRolloutChannel = GlassRolloutChannel.Stable,
    val installId: String = "android-local",
    val maxFailuresBeforeRollback: Int = 3,
    var allowUnsignedForTesting: Boolean = false,
) {
    var consent: GlassResourceConsent by mutableStateOf(initialConsent)
    var channel: GlassRolloutChannel by mutableStateOf(initialChannel)
    var activeBundle: GlassRuntimeResourceBundle? by mutableStateOf(null)
        private set
    private var previousBundle: GlassRuntimeResourceBundle? = null
    private var consecutiveFailures: Int = 0
    var circuitBreakerTripped: Boolean by mutableStateOf(false)
        private set
    var revision: Int by mutableIntStateOf(0)
        private set
    private val quarantinedVersions = mutableSetOf<Pair<String, String>>()
    private var highWaterVersion: String? = null
    private val trustedEd25519Keys = LinkedHashMap<String, ByteArray>()

    val isUsingEmbeddedFallback: Boolean
        get() = activeBundle == null

    val activeVersion: String?
        get() = activeBundle?.version

    fun updateConsent(next: GlassResourceConsent) {
        consent = next
        revision += 1
    }

    fun updateChannel(next: GlassRolloutChannel) {
        channel = next
        revision += 1
    }

    /** Registers a trusted 32-byte Ed25519 public key (64 hex chars) for fail-closed verification. */
    fun addTrustedEd25519Key(keyId: String, publicKeyHex: String): Boolean {
        val raw = decodeHex(publicKeyHex, 32) ?: return false
        trustedEd25519Keys[keyId] = raw
        return true
    }

    fun removeTrustedEd25519Key(keyId: String): Boolean = trustedEd25519Keys.remove(keyId) != null

    fun clearQuarantine() {
        quarantinedVersions.clear()
        revision += 1
    }

    fun activateBundle(
        bundle: GlassRuntimeResourceBundle,
        hmacSecret: ByteArray? = null,
        signatureVerifier: ((algorithm: String, payload: ByteArray, signatureHex: String) -> Boolean)? = null,
        nowEpochSeconds: Long? = System.currentTimeMillis() / 1000L,
        explicitUserApproval: Boolean = false,
    ): GlassActivationOutcome {
        val error = validate(bundle, hmacSecret, signatureVerifier, nowEpochSeconds, explicitUserApproval)
        if (error != null) {
            return GlassActivationOutcome(ok = false, errorCode = error, activeVersion = activeVersion)
        }
        val candVer = GlassSemVer.parse(bundle.version)
        val hwVer = highWaterVersion?.let(GlassSemVer::parse)
        if (candVer != null && (hwVer == null || candVer > hwVer)) {
            highWaterVersion = bundle.version
        }
        val prevVersion = activeBundle?.version
        previousBundle = activeBundle
        activeBundle = bundle
        consecutiveFailures = 0
        circuitBreakerTripped = false
        revision += 1
        return GlassActivationOutcome(
            ok = true,
            activeVersion = bundle.version,
            previousVersion = prevVersion,
        )
    }

    fun activateJsonBundle(
        rawJson: String,
        hmacSecret: ByteArray? = null,
        signatureVerifier: ((algorithm: String, payload: ByteArray, signatureHex: String) -> Boolean)? = null,
        nowEpochSeconds: Long? = System.currentTimeMillis() / 1000L,
        explicitUserApproval: Boolean = false,
    ): GlassActivationOutcome {
        val bundle = GlassRuntimeResourceBundle.fromJson(rawJson)
            ?: return GlassActivationOutcome(
                ok = false,
                errorCode = "invalid_bundle_json",
                activeVersion = activeVersion,
            )
        return activateBundle(bundle, hmacSecret, signatureVerifier, nowEpochSeconds, explicitUserApproval)
    }

    fun rollback(): GlassRollbackResult {
        if (activeBundle == null && previousBundle == null) {
            return GlassRollbackResult(rolledBack = false, activeVersion = null, usingEmbeddedFallback = true)
        }
        activeBundle = previousBundle
        previousBundle = null
        consecutiveFailures = 0
        if (activeBundle != null) {
            circuitBreakerTripped = false
        }
        revision += 1
        return GlassRollbackResult(
            rolledBack = true,
            activeVersion = activeBundle?.version,
            usingEmbeddedFallback = activeBundle == null,
        )
    }

    fun resetToEmbedded() {
        activeBundle = null
        previousBundle = null
        consecutiveFailures = 0
        circuitBreakerTripped = false
        revision += 1
    }

    fun resetCircuitBreaker() {
        consecutiveFailures = 0
        circuitBreakerTripped = false
        revision += 1
    }

    fun reportRenderFailure(): Boolean {
        val current = activeBundle ?: return false
        consecutiveFailures += 1
        if (consecutiveFailures >= maxFailuresBeforeRollback.coerceAtLeast(1)) {
            quarantinedVersions.add(current.bundleId to current.version)
            val res = rollback()
            if (res.usingEmbeddedFallback) {
                circuitBreakerTripped = true
            }
            return true
        }
        return false
    }

    fun resolveCustomIcon(key: String): String? {
        val raw = activeBundle?.customIcons?.get(key) ?: return null
        return if (isSafeSvgFragment(raw)) raw else null
    }

    private fun validate(
        bundle: GlassRuntimeResourceBundle,
        hmacSecret: ByteArray?,
        signatureVerifier: ((String, ByteArray, String) -> Boolean)?,
        nowEpochSeconds: Long?,
        explicitUserApproval: Boolean,
    ): String? {
        if (circuitBreakerTripped) return "circuit_breaker_tripped"
        when (consent) {
            GlassResourceConsent.Disabled -> return "consent_required"
            GlassResourceConsent.NotifyOnly -> if (!explicitUserApproval) return "consent_required"
            GlassResourceConsent.AutoApplyCompatible -> Unit
        }

        // Security-first: verify integrity and cryptographic signature BEFORE trusting metadata fields.
        val payloadBytes = bundle.canonicalPayload().toByteArray(Charsets.UTF_8)
        val computed = sha256Hex(payloadBytes)
        if (!constantTimeEqualsIgnoreCase(computed, bundle.sha256)) {
            return "integrity_mismatch"
        }

        val alg = bundle.signatureAlg.trim()
        if (signatureVerifier != null) {
            if (alg.isEmpty() || alg.equals("none", ignoreCase = true) ||
                !signatureVerifier(alg, payloadBytes, bundle.signature)
            ) {
                return "invalid_signature"
            }
        } else if (trustedEd25519Keys.isNotEmpty()) {
            if (!alg.equals("ed25519", ignoreCase = true) ||
                !verifyEd25519WithKeyRing(bundle.keyId, payloadBytes, bundle.signature)
            ) {
                return "invalid_signature"
            }
        } else if (hmacSecret != null) {
            if (!alg.equals("hmac-sha256", ignoreCase = true)) {
                return "invalid_signature"
            }
            val expectedSig = hmacSha256Hex(hmacSecret, payloadBytes)
            if (!constantTimeEqualsIgnoreCase(expectedSig, bundle.signature)) {
                return "invalid_signature"
            }
        } else if (!allowUnsignedForTesting) {
            return "signature_required"
        }

        if (bundle.schemaVersion != GLASS_RUNTIME_RESOURCE_SCHEMA_VERSION) return "unsupported_schema_version"
        if (bundle.bundleId.isBlank()) return "empty_bundle_id"
        if (bundle.rolloutPercent !in 0..100) return "invalid_rollout_percent"

        if (nowEpochSeconds != null && bundle.expiresAtEpochSeconds != null && nowEpochSeconds > bundle.expiresAtEpochSeconds) {
            return "bundle_expired"
        }

        val candidateVer = GlassSemVer.parse(bundle.version) ?: return "invalid_version"
        activeBundle?.let { current ->
            val activeVer = GlassSemVer.parse(current.version)
            if (activeVer != null && candidateVer < activeVer) {
                return "downgrade_not_allowed"
            }
        }
        highWaterVersion?.let(GlassSemVer::parse)?.let { hwVer ->
            if (candidateVer < hwVer) {
                return "downgrade_not_allowed"
            }
        }

        if ((bundle.bundleId to bundle.version) in quarantinedVersions) {
            return "bundle_quarantined"
        }

        if (!isSdkVersionCompatible(sdkVersion, bundle.minSdkVersion, bundle.maxSdkVersion)) {
            return "sdk_incompatible"
        }
        if (bundle.channel != channel) return "channel_mismatch"
        if (!isRolloutEligible(bundle.bundleId, installId, bundle.rolloutPercent)) {
            return "rollout_not_eligible"
        }

        return null
    }

    private fun verifyEd25519WithKeyRing(keyId: String?, payload: ByteArray, signatureHex: String): Boolean {
        val sigBytes = decodeHex(signatureHex, 64) ?: return false
        val candidates = if (!keyId.isNullOrBlank()) {
            val pk = trustedEd25519Keys[keyId.trim()] ?: return false
            listOf(pk)
        } else {
            trustedEd25519Keys.values.toList()
        }
        return candidates.any { pk -> verifyEd25519Raw(pk, payload, sigBytes) }
    }

    companion object {
        // X.509 SubjectPublicKeyInfo prefix for raw 32-byte Ed25519 public key (RFC 8410)
        private val ED25519_SPKI_PREFIX = byteArrayOf(
            0x30, 0x2a, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x70, 0x03, 0x21, 0x00,
        )

        fun verifyEd25519Raw(publicKey32: ByteArray, message: ByteArray, signature64: ByteArray): Boolean {
            if (publicKey32.size != 32 || signature64.size != 64) return false
            val jcaResult = runCatching {
                val spki = ED25519_SPKI_PREFIX + publicKey32
                val pubKey = KeyFactory.getInstance("Ed25519").generatePublic(X509EncodedKeySpec(spki))
                val verifier = Signature.getInstance("Ed25519")
                verifier.initVerify(pubKey)
                verifier.update(message)
                verifier.verify(signature64)
            }
            if (jcaResult.isSuccess) return jcaResult.getOrDefault(false)
            // Fallback for Android API 26–32 (pre-JCA Ed25519): delegate to Rust glass-core Ed25519 via UniFFI.
            return runCatching {
                val pkHex = publicKey32.joinToString("") { "%02x".format(it) }
                val sigHex = signature64.joinToString("") { "%02x".format(it) }
                GlassCoreBridge.verifyEd25519Raw(pkHex, message.toString(Charsets.UTF_8), sigHex)
            }.getOrDefault(false)
        }

        fun decodeHex(hex: String, expectedBytes: Int): ByteArray? {
            val s = hex.trim()
            if (s.length != expectedBytes * 2) return null
            val out = ByteArray(expectedBytes)
            for (i in 0 until expectedBytes) {
                val hi = s[i * 2].digitToIntOrNull(16) ?: return null
                val lo = s[i * 2 + 1].digitToIntOrNull(16) ?: return null
                out[i] = ((hi shl 4) or lo).toByte()
            }
            return out
        }

        fun parseSemVer(raw: String): GlassSemVer? = GlassSemVer.parse(raw)

        fun isSdkVersionCompatible(sdk: String, minSdk: String, maxSdk: String?): Boolean {
            val cur = GlassSemVer.parse(sdk) ?: return false
            val minV = GlassSemVer.parse(minSdk) ?: return false
            if (cur < minV) return false
            if (maxSdk != null) {
                val maxV = GlassSemVer.parse(maxSdk) ?: return false
                if (cur > maxV) return false
            }
            return true
        }

        fun isRolloutEligible(bundleId: String, installId: String, rolloutPercent: Int): Boolean {
            if (rolloutPercent !in 0..100) return false
            if (rolloutPercent == 100) return true
            if (rolloutPercent == 0) return false
            val digest = MessageDigest.getInstance("SHA-256")
                .digest("$bundleId:$installId".toByteArray(Charsets.UTF_8))
            val unsigned = ByteBuffer.wrap(digest, 0, 4).int.toLong() and 0xffffffffL
            return (unsigned % 100L).toInt() < rolloutPercent
        }

        fun sha256Hex(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

        fun hmacSha256Hex(secret: ByteArray, message: ByteArray): String {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(secret, "HmacSHA256"))
            return mac.doFinal(message).joinToString("") { "%02x".format(it) }
        }

        private fun constantTimeEqualsIgnoreCase(a: String, b: String): Boolean {
            if (a.length != b.length) return false
            var diff = 0
            for (i in a.indices) {
                diff = diff or (a[i].lowercaseChar().code xor b[i].lowercaseChar().code)
            }
            return diff == 0
        }
    }
}

val LocalGlassResources = staticCompositionLocalOf { GlassResourceManager() }

private val ALLOWED_SVG_TAGS = setOf("path", "circle", "rect", "line", "polyline", "polygon", "ellipse", "g")
private val PATH_D_ALLOWED_CHARS = "MmLlHhVvCcSsQqTtAaZz0123456789.,+-eE \t\r\n".toSet()

/** Allowlist SVG sanitizer matching `glass-core::runtime_resources::is_safe_svg_fragment`. */
fun isSafeSvgFragment(raw: String): Boolean {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return false
    if (!trimmed.startsWith("<")) {
        return trimmed.all { it in PATH_D_ALLOWED_CHARS }
    }
    if ('&' in trimmed) return false
    val lower = trimmed.lowercase()
    val forbidden = listOf("javascript:", "vbscript:", "data:", "xlink:href", "href=", "style=", "<!--", "<![cdata[")
    if (forbidden.any { it in lower }) return false

    var i = 0
    while (i < lower.length) {
        if (lower[i] == '<') {
            var j = i + 1
            if (j < lower.length && lower[j] == '/') j++
            val nameStart = j
            while (j < lower.length && (lower[j].isLetterOrDigit() || lower[j] == '-' || lower[j] == ':')) j++
            val tag = lower.substring(nameStart, j)
            if (tag.isEmpty() || tag !in ALLOWED_SVG_TAGS) return false
            val closeIdx = lower.indexOf('>', j)
            if (closeIdx < 0) return false
            i = closeIdx + 1
        } else {
            i++
        }
    }
    if (Regex("""(^|[\s/"'])on[a-z]+\s*=""").containsMatchIn(lower)) return false
    return true
}

/** Parses `#RRGGBB` or CSS-order `#RRGGBBAA` hex colors consistently with Web/Core. */
internal fun parseRuntimeHexColor(raw: String): Color? {
    val clean = raw.trim().removePrefix("#")
    return when (clean.length) {
        6 -> {
            val rgb = clean.toLongOrNull(16) ?: return null
            Color(0xFF000000L or rgb)
        }
        8 -> {
            val r = clean.substring(0, 2).toIntOrNull(16) ?: return null
            val g = clean.substring(2, 4).toIntOrNull(16) ?: return null
            val b = clean.substring(4, 6).toIntOrNull(16) ?: return null
            val a = clean.substring(6, 8).toIntOrNull(16) ?: return null
            Color(red = r, green = g, blue = b, alpha = a)
        }
        else -> null
    }
}

internal fun applyRuntimeColorOverrides(
    base: GlassColors,
    bundle: GlassRuntimeResourceBundle?,
    isDark: Boolean,
): GlassColors {
    if (bundle == null) return base
    val overrides = if (isDark) bundle.darkColorOverrides else bundle.lightColorOverrides
    if (overrides.isEmpty()) return base
    fun pick(camel: String, snake: String, fallback: Color): Color =
        (overrides[camel] ?: overrides[snake])?.let(::parseRuntimeHexColor) ?: fallback

    return base.copy(
        scrim = pick("scrim", "scrim", base.scrim),
        surfaceWindow = pick("surfaceWindow", "surface_window", base.surfaceWindow),
        surfaceContent = pick("surfaceContent", "surface_content", base.surfaceContent),
        surfaceElevated = pick("surfaceElevated", "surface_elevated", base.surfaceElevated),
        surfaceSunken = pick("surfaceSunken", "surface_sunken", base.surfaceSunken),
        surfaceCard = pick("surfaceCard", "surface_card", base.surfaceCard),
        surfaceCardHover = pick("surfaceCardHover", "surface_card_hover", base.surfaceCardHover),
        surfaceWell = pick("surfaceWell", "surface_well", base.surfaceWell),
        surfaceControl = pick("surfaceControl", "surface_control", base.surfaceControl),
        surfaceControlHover = pick("surfaceControlHover", "surface_control_hover", base.surfaceControlHover),
        surfaceControlActive = pick("surfaceControlActive", "surface_control_active", base.surfaceControlActive),
        surfaceControlSolid = pick("surfaceControlSolid", "surface_control_solid", base.surfaceControlSolid),
        surfaceSelection = pick("surfaceSelection", "surface_selection", base.surfaceSelection),
        surfaceSelectionStrong = pick("surfaceSelectionStrong", "surface_selection_strong", base.surfaceSelectionStrong),
        surfaceHover = pick("surfaceHover", "surface_hover", base.surfaceHover),
        surfaceNavSelected = pick("surfaceNavSelected", "surface_nav_selected", base.surfaceNavSelected),
        surfaceNavCard = pick("surfaceNavCard", "surface_nav_card", base.surfaceNavCard),
        surfaceNavCardHover = pick("surfaceNavCardHover", "surface_nav_card_hover", base.surfaceNavCardHover),
        navRing = pick("navRing", "nav_ring", base.navRing),
        textPrimary = pick("textPrimary", "text_primary", base.textPrimary),
        textSecondary = pick("textSecondary", "text_secondary", base.textSecondary),
        textTertiary = pick("textTertiary", "text_tertiary", base.textTertiary),
        textQuaternary = pick("textQuaternary", "text_quaternary", base.textQuaternary),
        textOnAccent = pick("textOnAccent", "text_on_accent", base.textOnAccent),
        textGlass1 = pick("textGlass1", "text_glass_1", base.textGlass1),
        textGlass2 = pick("textGlass2", "text_glass_2", base.textGlass2),
        textGlass3 = pick("textGlass3", "text_glass_3", base.textGlass3),
        textGlass4 = pick("textGlass4", "text_glass_4", base.textGlass4),
        line = pick("line", "line", base.line),
        lineSoft = pick("lineSoft", "line_soft", base.lineSoft),
        lineStrong = pick("lineStrong", "line_strong", base.lineStrong),
        lineHighlight = pick("lineHighlight", "line_highlight", base.lineHighlight),
        accent = pick("accent", "accent", base.accent),
        accentHover = pick("accentHover", "accent_hover", base.accentHover),
        accentSoft = pick("accentSoft", "accent_soft", base.accentSoft),
        accentRing = pick("accentRing", "accent_ring", base.accentRing),
        danger = pick("danger", "danger", base.danger),
        dangerSoft = pick("dangerSoft", "danger_soft", base.dangerSoft),
        warning = pick("warning", "warning", base.warning),
        success = pick("success", "success", base.success),
    )
}

internal fun applyRuntimeOpticsAndTierOverrides(
    base: GlassOpticsRegistry,
    bundle: GlassRuntimeResourceBundle?,
): GlassOpticsRegistry {
    if (bundle == null) return base
    if (bundle.opticsOverrides.isEmpty() && bundle.tierOverrides.isEmpty()) return base

    val updatedSurfaces = if (bundle.opticsOverrides.isEmpty()) {
        base.surfaces
    } else {
        base.surfaces.mapValues { (_, o) ->
            var cur = o
            for ((k, v) in bundle.opticsOverrides) {
                if (!v.isFinite()) continue
                cur = when (k) {
                    "band" -> cur.copy(band = v)
                    "amount" -> cur.copy(amount = v)
                    "depth" -> cur.copy(depth = v)
                    "dispersion" -> cur.copy(dispersion = v)
                    "vibrancy" -> cur.copy(vibrancy = v)
                    "coating" -> cur.copy(coating = v)
                    "stroke_half", "strokeHalf" -> cur.copy(strokeHalf = v)
                    "stroke_feather", "strokeFeather" -> cur.copy(strokeFeather = v)
                    "stroke_alpha", "strokeAlpha" -> cur.copy(strokeAlpha = v)
                    "bloom" -> cur.copy(bloom = v)
                    "falloff" -> cur.copy(falloff = v)
                    "light" -> cur.copy(light = v)
                    "blur_k", "blurK" -> cur.copy(blurK = v)
                    "sheen" -> cur.copy(sheen = v)
                    "sheen_depth", "sheenDepth" -> cur.copy(sheenDepth = v)
                    "corner_gap", "cornerGap" -> cur.copy(cornerGap = v)
                    "dark_width", "darkWidth" -> cur.copy(darkWidth = v)
                    "dark_alpha", "darkAlpha" -> cur.copy(darkAlpha = v)
                    "hl_bottom", "hlBottom" -> cur.copy(hlBottom = v)
                    "corner_k", "cornerK" -> cur.copy(cornerK = v)
                    else -> cur
                }
            }
            GlassCoreBridge.normalizeOptics(cur)
        }
    }

    val updatedTiers = if (bundle.tierOverrides.isEmpty()) {
        base.tiers
    } else {
        val next = base.tiers.toMutableMap()
        for (ov in bundle.tierOverrides) {
            val cur = next[ov.surface] ?: GlassCoreBridge.tierForSurface(ov.surface.toFfi())
            next[ov.surface] = cur.copy(
                lightAlpha = ov.lightAlpha?.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: cur.lightAlpha,
                darkAlpha = ov.darkAlpha?.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: cur.darkAlpha,
                blur = ov.blur?.takeIf { it.isFinite() }?.coerceIn(0.0, 64.0) ?: cur.blur,
                saturate = ov.saturate?.takeIf { it.isFinite() }?.coerceIn(0.5, 3.0) ?: cur.saturate,
            )
        }
        next.toMap()
    }

    return base.copy(surfaces = updatedSurfaces, tiers = updatedTiers)
}

@Composable
fun rememberGlassResourceManager(
    sdkVersion: String = GlassGeneratedTokens.VERSION,
    consent: GlassResourceConsent = GlassResourceConsent.Disabled,
    channel: GlassRolloutChannel = GlassRolloutChannel.Stable,
    installId: String = "android-local",
): GlassResourceManager = remember(sdkVersion, installId) {
    GlassResourceManager(
        sdkVersion = sdkVersion,
        initialConsent = consent,
        initialChannel = channel,
        installId = installId,
    )
}
