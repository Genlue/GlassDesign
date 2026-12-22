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
