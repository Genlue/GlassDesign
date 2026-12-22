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
import com.glassdesign.glass.SurfaceKind
import com.glassdesign.tokens.GlassGeneratedTokens
import java.nio.ByteBuffer
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Runtime Resources & Auto-Update engine for Android (`glass-design`).
 *
 * Mirrors `glass-core::runtime_resources` semantics so published Android apps can
 * independently fetch and apply verified visual resource bundles (tokens, colors,
 * optics overrides, tier specs, custom icons) without repackaging, protected by:
 * - Explicit user consent gating
 * - Schema & SemVer SDK compatibility checks
 * - Channel & deterministic staged rollout bucketing
 * - SHA-256 integrity & HMAC-SHA256 / pluggable Ed25519 signature verification
 * - Atomic swap, instant rollback, failure circuit-breaker, and offline embedded fallback
 */
const val GLASS_RUNTIME_RESOURCE_SCHEMA_VERSION: Int = 1

enum class GlassRolloutChannel(val wireName: String) {
    Stable("stable"),
    Beta("beta"),
    Canary("canary"),
}

enum class GlassResourceConsent {
    Disabled,
    NotifyOnly,
    AutoApplyCompatible,
}

@Immutable
data class GlassTierOverride(
    val surface: SurfaceKind,
    val lightAlpha: Double? = null,
    val darkAlpha: Double? = null,
    val blur: Double? = null,
    val saturate: Double? = null,
)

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
    val sha256: String,
    val signatureAlg: String = "hmac-sha256",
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
     * Canonical payload identical to `crates/glass-core/src/runtime_resources.rs`
     * and `scripts/build-resource-bundle.mjs`.
     */
    fun canonicalPayload(): String {
        val sb = StringBuilder()
        sb.append("schema=").append(schemaVersion).append('\n')
        sb.append("id=").append(bundleId).append('\n')
        sb.append("version=").append(version).append('\n')
        sb.append("min_sdk=").append(minSdkVersion).append('\n')
        sb.append("max_sdk=").append(maxSdkVersion ?: "").append('\n')
        sb.append("channel=").append(channel.wireName).append('\n')
        sb.append("rollout=").append(rolloutPercent).append('\n')
        sb.append("published_at=").append(publishedAtEpochSeconds).append('\n')
        sb.append("accent=").append(accentDefault ?: "").append('\n')

        lightColorOverrides.entries.sortedBy { it.key }.forEach { (k, v) ->
            sb.append("light.").append(k).append('=').append(v).append('\n')
        }
        darkColorOverrides.entries.sortedBy { it.key }.forEach { (k, v) ->
            sb.append("dark.").append(k).append('=').append(v).append('\n')
        }
        opticsOverrides.entries.sortedBy { it.key }.forEach { (k, v) ->
            sb.append("optics.").append(k).append('=').append(String.format(java.util.Locale.US, "%.6f", v)).append('\n')
        }
        tierOverrides.sortedBy { it.surface.name.lowercase() }.forEach { t ->
            val fmt = { d: Double? -> d?.let { String.format(java.util.Locale.US, "%.4f", it) } ?: "" }
            sb.append("tier.")
                .append(t.surface.name.lowercase())
                .append('=')
                .append(fmt(t.lightAlpha)).append(',')
                .append(fmt(t.darkAlpha)).append(',')
                .append(fmt(t.blur)).append(',')
                .append(fmt(t.saturate))
                .append('\n')
        }
        customIcons.entries.sortedBy { it.key }.forEach { (k, v) ->
            sb.append("icon.").append(k).append('=').append(v).append('\n')
        }
        cssVarOverrides.entries.sortedBy { it.key }.forEach { (k, v) ->
            sb.append("css.").append(k).append('=').append(v).append('\n')
        }
        return sb.toString()
    }

    companion object {
        /**
         * Pure-Kotlin zero-dependency JSON deserializer matching `scripts/build-resource-bundle.mjs`.
         * Accepts both tuple arrays (`[["k","v"]]`) and object maps (`{"k":"v"}`) for overrides.
         */
        fun fromJson(raw: String): GlassRuntimeResourceBundle? {
            val root = runCatching { MiniJsonParser(raw).parseRoot() }.getOrNull() as? Map<*, *> ?: return null
            val schemaVersion = (root["schema_version"] as? Number)?.toInt() ?: return null
            val bundleId = root["bundle_id"] as? String ?: return null
            val version = root["version"] as? String ?: return null
            val minSdkVersion = root["min_sdk_version"] as? String ?: return null
            val maxSdkVersion = root["max_sdk_version"] as? String
            val channelRaw = (root["channel"] as? String)?.lowercase() ?: "stable"
            val channel = GlassRolloutChannel.entries.firstOrNull { it.wireName == channelRaw }
                ?: GlassRolloutChannel.Stable
            val rolloutPercent = (root["rollout_percent"] as? Number)?.toInt() ?: 100
            val publishedAt = (root["published_at_epoch_s"] as? Number)?.toLong() ?: 0L
            val sha256 = root["sha256"] as? String ?: return null
            val signatureAlg = root["signature_alg"] as? String ?: "none"
            val signature = root["signature"] as? String ?: ""
            val accentDefault = root["accent_default"] as? String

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

private class MiniJsonParser(private val src: String) {
    private var pos = 0

    fun parseRoot(): Any? {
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
                else -> sb.append(ch)
            }
        }
        error("unterminated")
    }

    private fun parseNumber(): Number {
        val start = pos
        if (src[pos] == '-') pos++
        while (pos < src.length && src[pos] in '0'..'9') pos++
        var isFloat = false
        if (pos < src.length && src[pos] == '.') {
            isFloat = true
            pos++
            while (pos < src.length && src[pos] in '0'..'9') pos++
        }
        if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
            isFloat = true
            pos++
            if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
            while (pos < src.length && src[pos] in '0'..'9') pos++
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

    val isUsingEmbeddedFallback: Boolean
        get() = activeBundle == null

    val activeVersion: String?
        get() = activeBundle?.version

    fun activateBundle(
        bundle: GlassRuntimeResourceBundle,
        hmacSecret: ByteArray? = null,
        signatureVerifier: ((algorithm: String, payload: ByteArray, signatureHex: String) -> Boolean)? = null,
        explicitUserApproval: Boolean = false,
    ): GlassActivationOutcome {
        val error = validate(bundle, hmacSecret, signatureVerifier, explicitUserApproval)
        if (error != null) {
            return GlassActivationOutcome(ok = false, errorCode = error, activeVersion = activeVersion)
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
        explicitUserApproval: Boolean = false,
    ): GlassActivationOutcome {
        val bundle = GlassRuntimeResourceBundle.fromJson(rawJson)
            ?: return GlassActivationOutcome(
                ok = false,
                errorCode = "invalid_bundle_json",
                activeVersion = activeVersion,
            )
        return activateBundle(bundle, hmacSecret, signatureVerifier, explicitUserApproval)
    }

    fun rollback(): GlassRollbackResult {
        if (activeBundle == null && previousBundle == null) {
            return GlassRollbackResult(rolledBack = false, activeVersion = null, usingEmbeddedFallback = true)
        }
        activeBundle = previousBundle
        previousBundle = null
        consecutiveFailures = 0
        revision += 1
        return GlassRollbackResult(
            rolledBack = true,
            activeVersion = activeBundle?.version,
            usingEmbeddedFallback = activeBundle == null,
        )
    }

    fun reportRenderFailure(): Boolean {
        if (activeBundle == null) return false
        consecutiveFailures += 1
        if (consecutiveFailures >= maxFailuresBeforeRollback.coerceAtLeast(1)) {
            rollback()
            circuitBreakerTripped = true
            return true
        }
        return false
    }

    fun resolveCustomIcon(key: String): String? = activeBundle?.customIcons?.get(key)

    private fun validate(
        bundle: GlassRuntimeResourceBundle,
        hmacSecret: ByteArray?,
        signatureVerifier: ((String, ByteArray, String) -> Boolean)?,
        explicitUserApproval: Boolean,
    ): String? {
        if (circuitBreakerTripped && !explicitUserApproval) return "circuit_breaker_tripped"
        when (consent) {
            GlassResourceConsent.Disabled -> return "consent_required"
            GlassResourceConsent.NotifyOnly -> if (!explicitUserApproval) return "consent_required"
            GlassResourceConsent.AutoApplyCompatible -> Unit
        }
        if (bundle.schemaVersion != GLASS_RUNTIME_RESOURCE_SCHEMA_VERSION) return "unsupported_schema_version"
        if (bundle.bundleId.isBlank()) return "empty_bundle_id"
        if (parseSemVer(bundle.version) == null) return "invalid_version"
        if (!isSdkVersionCompatible(sdkVersion, bundle.minSdkVersion, bundle.maxSdkVersion)) {
            return "sdk_incompatible"
        }
        if (bundle.channel != channel) return "channel_mismatch"
        if (!isRolloutEligible(bundle.bundleId, installId, bundle.rolloutPercent)) {
            return "rollout_not_eligible"
        }

        val payloadBytes = bundle.canonicalPayload().toByteArray(Charsets.UTF_8)
        val computed = sha256Hex(payloadBytes)
        if (!constantTimeEqualsIgnoreCase(computed, bundle.sha256)) {
            return "integrity_mismatch"
        }

        if (signatureVerifier != null) {
            if (!signatureVerifier(bundle.signatureAlg, payloadBytes, bundle.signature)) {
                return "invalid_signature"
            }
        } else if (hmacSecret != null) {
            if (!bundle.signatureAlg.equals("hmac-sha256", ignoreCase = true)) {
                return "invalid_signature"
            }
            val expectedSig = hmacSha256Hex(hmacSecret, payloadBytes)
            if (!constantTimeEqualsIgnoreCase(expectedSig, bundle.signature)) {
                return "invalid_signature"
            }
        }

        return null
    }

    companion object {
        fun parseSemVer(raw: String): Triple<Int, Int, Int>? {
            val core = raw.trim().removePrefix("v").substringBefore('-').substringBefore('+')
            val parts = core.split('.')
            if (parts.size != 3) return null
            val maj = parts[0].toIntOrNull() ?: return null
            val min = parts[1].toIntOrNull() ?: return null
            val pat = parts[2].toIntOrNull() ?: return null
            return Triple(maj, min, pat)
        }

        private fun compareSemVer(a: Triple<Int, Int, Int>, b: Triple<Int, Int, Int>): Int {
            if (a.first != b.first) return a.first.compareTo(b.first)
            if (a.second != b.second) return a.second.compareTo(b.second)
            return a.third.compareTo(b.third)
        }

        fun isSdkVersionCompatible(sdk: String, minSdk: String, maxSdk: String?): Boolean {
            val cur = parseSemVer(sdk) ?: return false
            val minV = parseSemVer(minSdk) ?: return false
            if (compareSemVer(cur, minV) < 0) return false
            if (maxSdk != null) {
                val maxV = parseSemVer(maxSdk) ?: return false
                if (compareSemVer(cur, maxV) > 0) return false
            }
            return true
        }

        fun isRolloutEligible(bundleId: String, installId: String, rolloutPercent: Int): Boolean {
            if (rolloutPercent >= 100) return true
            if (rolloutPercent <= 0) return false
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

private fun parseRuntimeHexColor(raw: String): Color? {
    val clean = raw.trim().removePrefix("#")
    val argb = when (clean.length) {
        6 -> ("FF$clean").toLongOrNull(16)
        8 -> clean.toLongOrNull(16)
        else -> null
    } ?: return null
    return Color(argb)
}

internal fun applyRuntimeColorOverrides(
    base: GlassColors,
    bundle: GlassRuntimeResourceBundle?,
    isDark: Boolean,
): GlassColors {
    if (bundle == null) return base
    val overrides = if (isDark) bundle.darkColorOverrides else bundle.lightColorOverrides
    if (overrides.isEmpty()) return base
    fun pick(key: String, fallback: Color): Color =
        overrides[key]?.let(::parseRuntimeHexColor) ?: fallback

    return base.copy(
        surfaceWindow = pick("surfaceWindow", base.surfaceWindow),
        surfaceContent = pick("surfaceContent", base.surfaceContent),
        surfaceElevated = pick("surfaceElevated", base.surfaceElevated),
        surfaceSunken = pick("surfaceSunken", base.surfaceSunken),
        surfaceCard = pick("surfaceCard", base.surfaceCard),
        surfaceCardHover = pick("surfaceCardHover", base.surfaceCardHover),
        textPrimary = pick("textPrimary", base.textPrimary),
        textSecondary = pick("textSecondary", base.textSecondary),
        textTertiary = pick("textTertiary", base.textTertiary),
        textGlass1 = pick("textGlass1", base.textGlass1),
        textGlass2 = pick("textGlass2", base.textGlass2),
        accent = pick("accent", base.accent),
        accentHover = pick("accentHover", base.accentHover),
        danger = pick("danger", base.danger),
        warning = pick("warning", base.warning),
        success = pick("success", base.success),
    )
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
