package com.glassdesign.theme

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.glassdesign.ffi.FfiGlassOptics
import com.glassdesign.ffi.GlassCoreBridge
import com.glassdesign.glass.SurfaceKind
import com.glassdesign.tokens.GlassGeneratedTokens
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.abs

/**
 * Runtime Resources & Auto-Update engine for Android (`glass-design`).
 *
 * Mirrors `glass-core::runtime_resources` semantics with:
 * - Explicit user consent gating and immediate `disableAndClear()` semantics
 * - Fail-closed Ed25519 key-ring verification (with JCA + Rust UniFFI fallback for API 26–32)
 * - Anti-downgrade, anti-replay (`version_replay`, `published_in_future`, `published_at_rollback`),
 *   quarantine, high-water mark and SharedPreferences persistence with verified restore
 * - Signed 13-line canonical manifest verification and injectable HTTP downloader pipeline
 */
const val GLASS_RUNTIME_RESOURCE_SCHEMA_VERSION: Int = 1
const val GLASS_MAX_SVG_FRAGMENT_LEN: Int = 16_384
const val GLASS_MANIFEST_MAX_BYTES: Int = 64 * 1024
const val GLASS_BUNDLE_FILE_MAX_BYTES: Int = 2 * 1024 * 1024
const val PUBLISHED_AT_CLOCK_SKEW_S: Long = 300L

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

enum class GlassResourceStatus {
    Idle,
    Checking,
    UpToDate,
    PendingApproval,
    Downloading,
    Updated,
    Disabled,
    Error,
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

        private fun isValidSemverIdentifiers(s: String, disallowNumericLeadingZero: Boolean): Boolean =
            s.isNotEmpty() && s.split('.').all { seg ->
                seg.isNotEmpty() &&
                    seg.all(::isAsciiPreChar) &&
                    !(disallowNumericLeadingZero && seg.length > 1 && seg[0] == '0' && seg.all(::isAsciiDigit))
            }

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
                val build = trimmed.substring(idx + 1)
                if (!isValidSemverIdentifiers(build, disallowNumericLeadingZero = false)) return null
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
                if (!isValidSemverIdentifiers(pre, disallowNumericLeadingZero = true)) {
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

/** Matches Rust `str::cmp` (unsigned UTF-8 byte lexicographic order). */
private val Utf8ByteComparator = Comparator<String> { a, b ->
    val ba = a.toByteArray(Charsets.UTF_8)
    val bb = b.toByteArray(Charsets.UTF_8)
    val n = minOf(ba.size, bb.size)
    var i = 0
    while (i < n) {
        val cmp = (ba[i].toInt() and 0xFF).compareTo(bb[i].toInt() and 0xFF)
        if (cmp != 0) return@Comparator cmp
        i++
    }
    ba.size.compareTo(bb.size)
}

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

private fun escapeJsonString(input: String): String {
    val sb = StringBuilder(input.length + 2)
    sb.append('"')
    for (ch in input) {
        when {
            ch == '"' -> sb.append("\\\"")
            ch == '\\' -> sb.append("\\\\")
            ch == '\b' -> sb.append("\\b")
            ch == '\u000C' -> sb.append("\\f")
            ch == '\n' -> sb.append("\\n")
            ch == '\r' -> sb.append("\\r")
            ch == '\t' -> sb.append("\\t")
            ch.code < 0x20 -> sb.append("\\u%04x".format(ch.code))
            else -> sb.append(ch)
        }
    }
    sb.append('"')
    return sb.toString()
}

internal fun encodeJsonValue(value: Any?): String = when (value) {
    null -> "null"
    is String -> escapeJsonString(value)
    is Boolean, is Int, is Long -> value.toString()
    is Double -> if (value.isFinite()) value.toString() else "null"
    is Map<*, *> -> value.entries.joinToString(",", "{", "}") { (k, v) ->
        escapeJsonString(k.toString()) + ":" + encodeJsonValue(v)
    }
    is Iterable<*> -> value.joinToString(",", "[", "]") { encodeJsonValue(it) }
    else -> escapeJsonString(value.toString())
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

        val pairComparator = compareBy(Utf8ByteComparator) { p: Map.Entry<String, String> -> p.key }
            .thenBy(Utf8ByteComparator) { p -> p.value }
        lightColorOverrides.entries.sortedWith(pairComparator).forEach { (k, v) ->
            sb.append("light.").append(escapeCanonical(k)).append('=').append(escapeCanonical(v)).append('\n')
        }
        darkColorOverrides.entries.sortedWith(pairComparator).forEach { (k, v) ->
            sb.append("dark.").append(escapeCanonical(k)).append('=').append(escapeCanonical(v)).append('\n')
        }
        opticsOverrides.entries.sortedWith(compareBy(Utf8ByteComparator) { it.key }).forEach { (k, v) ->
            sb.append("optics.").append(escapeCanonical(k)).append('=')
                .append(formatCanonicalFixed(v, 6)).append('\n')
        }
        tierOverrides.sortedWith(compareBy(Utf8ByteComparator) { it.surface.wireName })
            .forEach { t ->
                val fmt = { d: Double? -> d?.let { formatCanonicalFixed(it, 4) } ?: "" }
                sb.append("tier.")
                    .append(t.surface.wireName)
                    .append('=')
                    .append(fmt(t.lightAlpha)).append(',')
                    .append(fmt(t.darkAlpha)).append(',')
                    .append(fmt(t.blur)).append(',')
                    .append(fmt(t.saturate))
                    .append('\n')
            }
        customIcons.entries.sortedWith(pairComparator).forEach { (k, v) ->
            sb.append("icon.").append(escapeCanonical(k)).append('=').append(escapeCanonical(v)).append('\n')
        }
        cssVarOverrides.entries.sortedWith(pairComparator).forEach { (k, v) ->
            sb.append("css.").append(escapeCanonical(k)).append('=').append(escapeCanonical(v)).append('\n')
        }
        return sb.toString()
    }

    fun toJsonMap(): Map<String, Any?> {
        val map = linkedMapOf<String, Any?>(
            "schema_version" to schemaVersion,
            "bundle_id" to bundleId,
            "version" to version,
            "min_sdk_version" to minSdkVersion,
            "max_sdk_version" to maxSdkVersion,
            "channel" to channel.wireName,
            "rollout_percent" to rolloutPercent,
            "published_at_epoch_s" to publishedAtEpochSeconds,
            "expires_at_epoch_s" to expiresAtEpochSeconds,
            "key_id" to keyId,
            "sha256" to sha256,
            "signature_alg" to signatureAlg,
            "signature" to signature,
            "accent_default" to accentDefault,
        )
        map["light_color_overrides"] = lightColorOverrides.map { listOf(it.key, it.value) }
        map["dark_color_overrides"] = darkColorOverrides.map { listOf(it.key, it.value) }
        map["optics_overrides"] = opticsOverrides.map { listOf(it.key, it.value) }
        map["tier_overrides"] = tierOverrides.map { t ->
            mapOf(
                "surface" to t.surface.wireName,
                "light_alpha" to t.lightAlpha,
                "dark_alpha" to t.darkAlpha,
                "blur" to t.blur,
                "saturate" to t.saturate,
            )
        }
        map["custom_icons"] = customIcons.map { listOf(it.key, it.value) }
        map["css_var_overrides"] = cssVarOverrides.map { listOf(it.key, it.value) }
        return map
    }

    fun toJsonString(): String = encodeJsonValue(toJsonMap())

    fun verifySha256(): Boolean =
        GlassResourceManager.sha256Hex(canonicalPayload().toByteArray(Charsets.UTF_8)).equals(sha256, ignoreCase = true)

    fun verifyEd25519(publicKeyHex: String): Boolean {
        if (signatureAlg != "ed25519" || !verifySha256()) return false
        val pk = GlassResourceManager.decodeHex(publicKeyHex, 32) ?: return false
        val sig = GlassResourceManager.decodeHex(signature, 64) ?: return false
        return GlassResourceManager.verifyEd25519Raw(pk, canonicalPayload().toByteArray(Charsets.UTF_8), sig)
    }

    companion object {
        fun fromJson(raw: String): GlassRuntimeResourceBundle? {
            val root = runCatching { MiniJsonParser(raw).parseRoot() }.getOrNull() as? Map<*, *> ?: return null
            @Suppress("UNCHECKED_CAST")
            return fromMap(root as Map<String, Any?>)
        }

        internal fun fromMap(root: Map<String, Any?>): GlassRuntimeResourceBundle? {
            val schemaLong = root["schema_version"] as? Long ?: return null
            if (schemaLong != GLASS_RUNTIME_RESOURCE_SCHEMA_VERSION.toLong()) return null
            val schemaVersion = schemaLong.toInt()
            val bundleId = root["bundle_id"] as? String ?: return null
            val version = root["version"] as? String ?: return null
            val minSdkVersion = root["min_sdk_version"] as? String ?: return null
            val maxSdkVersion = when (val m = root["max_sdk_version"]) {
                null -> null
                is String -> m
                else -> return null
            }
            val channel = if (root.containsKey("channel")) {
                val channelRaw = (root["channel"] as? String)?.trim()?.lowercase() ?: return null
                GlassRolloutChannel.entries.firstOrNull { it.wireName == channelRaw } ?: return null
            } else {
                GlassRolloutChannel.Stable
            }
            val rolloutPercent = if (root.containsKey("rollout_percent")) {
                val rawN = root["rollout_percent"] as? Long ?: return null
                if (rawN !in 0L..100L) return null
                rawN.toInt()
            } else {
                100
            }
            val publishedAt = if (root.containsKey("published_at_epoch_s")) {
                (root["published_at_epoch_s"] as? Long)?.takeIf { it >= 0L } ?: return null
            } else {
                0L
            }
            val expiresAt = when (val e = root["expires_at_epoch_s"]) {
                null -> null
                is Long -> if (e < 0L) return null else e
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
            val seenTierSurfaces = mutableSetOf<SurfaceKind>()
            val rawTiers = root["tier_overrides"]
            if (rawTiers != null) {
                val list = rawTiers as? List<*> ?: return null
                for (entry in list) {
                    val obj = entry as? Map<*, *> ?: return null
                    val surfName = (obj["surface"] as? String)?.lowercase() ?: return null
                    val surface = SurfaceKind.entries.firstOrNull { it.wireName == surfName || it.name.lowercase() == surfName } ?: return null
                    if (!seenTierSurfaces.add(surface)) return null
                    val lightA = parseOptNullableDouble(obj, "light_alpha") ?: if (obj.containsKey("light_alpha") && obj["light_alpha"] != null) return null else null
                    val darkA = parseOptNullableDouble(obj, "dark_alpha") ?: if (obj.containsKey("dark_alpha") && obj["dark_alpha"] != null) return null else null
                    val blur = parseOptNullableDouble(obj, "blur") ?: if (obj.containsKey("blur") && obj["blur"] != null) return null else null
                    val sat = parseOptNullableDouble(obj, "saturate") ?: if (obj.containsKey("saturate") && obj["saturate"] != null) return null else null
                    tierOverrides.add(GlassTierOverride(surface, lightA, darkA, blur, sat))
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

        private fun parseOptNullableDouble(obj: Map<*, *>, key: String): Double? {
            val v = obj[key] ?: return null
            val d = (v as? Number)?.toDouble() ?: return null
            if (!d.isFinite() || abs(d) > 1e9) return null
            return d
        }

        private fun parseStringMap(raw: Any?): Map<String, String>? {
            if (raw == null) return emptyMap()
            return when (raw) {
                is Map<*, *> -> buildMap {
                    for ((k, v) in raw) {
                        val ks = k as? String ?: return null
                        val vs = v as? String ?: return null
                        if (containsKey(ks)) return null
                        put(ks, vs)
                    }
                }
                is List<*> -> buildMap {
                    for (item in raw) {
                        val pair = item as? List<*> ?: return null
                        if (pair.size != 2) return null
                        val ks = pair[0] as? String ?: return null
                        val vs = pair[1] as? String ?: return null
                        if (containsKey(ks)) return null
                        put(ks, vs)
                    }
                }
                else -> null
            }
        }

        private fun parseDoubleMap(raw: Any?): Map<String, Double>? {
            if (raw == null) return emptyMap()
            fun validDouble(v: Any?): Double? {
                val d = (v as? Number)?.toDouble() ?: return null
                if (!d.isFinite() || abs(d) > 1e9) return null
                return d
            }
            return when (raw) {
                is Map<*, *> -> buildMap {
                    for ((k, v) in raw) {
                        val ks = k as? String ?: return null
                        val vd = validDouble(v) ?: return null
                        if (containsKey(ks)) return null
                        put(ks, vd)
                    }
                }
                is List<*> -> buildMap {
                    for (item in raw) {
                        val pair = item as? List<*> ?: return null
                        if (pair.size != 2) return null
                        val ks = pair[0] as? String ?: return null
                        val vd = validDouble(pair[1]) ?: return null
                        if (containsKey(ks)) return null
                        put(ks, vd)
                    }
                }
                else -> null
            }
        }
    }
}

private val SurfaceKind.wireName: String get() = name.lowercase()

private val SAFE_BUNDLE_FILENAME_REGEX = Regex("^[A-Za-z0-9][A-Za-z0-9._-]*\\.json$")

/** Cross-platform rule: length <= 128, ASCII `^[A-Za-z0-9][A-Za-z0-9._-]*\.json$`, no `..` substring. */
fun isSafeBundleFilename(name: String): Boolean =
    name.isNotEmpty() &&
        name.length <= 128 &&
        !name.contains("..") &&
        SAFE_BUNDLE_FILENAME_REGEX.matches(name)

internal fun isSha256Hex64(s: String): Boolean =
    s.length == 64 && s.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

/** Download URL allowlist: `https` (any host) or `http` restricted to `127.0.0.1`/`localhost`. */
fun isAllowedDownloadUrl(url: String): Boolean {
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase() ?: return false
    val host = uri.host?.lowercase() ?: return false
    if (scheme == "https") return true
    return scheme == "http" && (host == "127.0.0.1" || host == "localhost")
}

/**
 * Signed runtime update manifest matching `RuntimeResourceManifest` in Rust and
 * `spec/runtime-manifest-golden.json` (13-line canonical Ed25519 payload).
 */
@Immutable
data class GlassRuntimeManifest(
    val schemaVersion: Int = GLASS_RUNTIME_RESOURCE_SCHEMA_VERSION,
    val generatedAtEpochS: Long,
    val channel: GlassRolloutChannel,
    val keyId: String,
    val bundleFile: String,
    val bundleFileSha256: String,
    val bundleSha256: String,
    val version: String,
    val minSdkVersion: String,
    val maxSdkVersion: String? = null,
    val rolloutPercent: Int = 100,
    val publishedAtEpochS: Long,
    val expiresAtEpochS: Long? = null,
    val signatureAlg: String = "ed25519",
    val signature: String,
) {
    fun canonicalPayload(): String = buildString {
        append("schema=").append(schemaVersion).append('\n')
        append("generated_at=").append(generatedAtEpochS).append('\n')
        append("channel=").append(channel.wireName).append('\n')
        append("key_id=").append(escapeCanonical(keyId)).append('\n')
        append("file=").append(escapeCanonical(bundleFile)).append('\n')
        append("file_sha256=").append(escapeCanonical(bundleFileSha256)).append('\n')
        append("bundle_sha256=").append(escapeCanonical(bundleSha256)).append('\n')
        append("version=").append(escapeCanonical(version)).append('\n')
        append("min_sdk=").append(escapeCanonical(minSdkVersion)).append('\n')
        append("max_sdk=").append(escapeCanonical(maxSdkVersion ?: "")).append('\n')
        append("rollout=").append(rolloutPercent).append('\n')
        append("published_at=").append(publishedAtEpochS).append('\n')
        append("expires_at=").append(expiresAtEpochS?.toString() ?: "").append('\n')
    }

    fun toJsonString(): String = encodeJsonValue(
        mapOf(
            "schema_version" to schemaVersion,
            "generated_at_epoch_s" to generatedAtEpochS,
            "channel" to channel.wireName,
            "key_id" to keyId,
            "bundle_file" to bundleFile,
            "bundle_file_sha256" to bundleFileSha256,
            "bundle_sha256" to bundleSha256,
            "version" to version,
            "min_sdk_version" to minSdkVersion,
            "max_sdk_version" to maxSdkVersion,
            "rollout_percent" to rolloutPercent,
            "published_at_epoch_s" to publishedAtEpochS,
            "expires_at_epoch_s" to expiresAtEpochS,
            "signature_alg" to signatureAlg,
            "signature" to signature,
        ),
    )

    fun verifyEd25519(publicKeyHex: String): Boolean {
        if (signatureAlg != "ed25519") return false
        val pk = GlassResourceManager.decodeHex(publicKeyHex, 32) ?: return false
        val sig = GlassResourceManager.decodeHex(signature, 64) ?: return false
        return GlassResourceManager.verifyEd25519Raw(pk, canonicalPayload().toByteArray(Charsets.UTF_8), sig)
    }

    fun verifyBundleFileBytes(bytes: ByteArray): Boolean =
        GlassResourceManager.sha256Hex(bytes).equals(bundleFileSha256, ignoreCase = true)

    companion object {
        fun fromJson(raw: String): GlassRuntimeManifest? {
            if (raw.toByteArray(Charsets.UTF_8).size > GLASS_MANIFEST_MAX_BYTES) return null
            val root = runCatching { MiniJsonParser(raw, maxChars = GLASS_MANIFEST_MAX_BYTES).parseRoot() }.getOrNull() as? Map<*, *>
                ?: return null
            val schemaLong = root["schema_version"] as? Long ?: return null
            if (schemaLong != GLASS_RUNTIME_RESOURCE_SCHEMA_VERSION.toLong()) return null
            val schemaVersion = schemaLong.toInt()
            val generatedAt = (root["generated_at_epoch_s"] as? Long)?.takeIf { it >= 0L } ?: return null
            val channelRaw = root["channel"] as? String ?: return null
            val channel = GlassRolloutChannel.entries.firstOrNull { it.wireName == channelRaw } ?: return null
            val keyId = root["key_id"] as? String ?: return null
            if (keyId.isBlank()) return null
            val bundleFile = root["bundle_file"] as? String ?: return null
            if (!isSafeBundleFilename(bundleFile)) return null
            val bundleFileSha = root["bundle_file_sha256"] as? String ?: return null
            if (!isSha256Hex64(bundleFileSha)) return null
            val bundleSha = root["bundle_sha256"] as? String ?: return null
            if (!isSha256Hex64(bundleSha)) return null
            val version = root["version"] as? String ?: return null
            val minSdk = root["min_sdk_version"] as? String ?: return null
            val maxSdk = when (val v = root["max_sdk_version"]) {
                null -> null
                is String -> v
                else -> return null
            }
            val rollout = if (root.containsKey("rollout_percent")) {
                (root["rollout_percent"] as? Long)?.takeIf { it in 0L..100L }?.toInt() ?: return null
            } else {
                100
            }
            val publishedAt = (root["published_at_epoch_s"] as? Long)?.takeIf { it >= 0L } ?: return null
            val expiresAt = when (val v = root["expires_at_epoch_s"]) {
                null -> null
                is Long -> if (v < 0L) return null else v
                else -> return null
            }
            val alg = root["signature_alg"] as? String ?: return null
            if (alg != "ed25519") return null
            val sig = root["signature"] as? String ?: return null
            if (sig.length != 128 || !sig.all { it in '0'..'9' || it in 'a'..'f' }) return null

            return GlassRuntimeManifest(
                schemaVersion = schemaVersion,
                generatedAtEpochS = generatedAt,
                channel = channel,
                keyId = keyId,
                bundleFile = bundleFile,
                bundleFileSha256 = bundleFileSha,
                bundleSha256 = bundleSha,
                version = version,
                minSdkVersion = minSdk,
                maxSdkVersion = maxSdk,
                rolloutPercent = rollout,
                publishedAtEpochS = publishedAt,
                expiresAtEpochS = expiresAt,
                signatureAlg = alg,
                signature = sig,
            )
        }
    }
}

private const val MAX_JSON_CHARS = 2 * 1024 * 1024

internal class MiniJsonParser(private val src: String, private val maxChars: Int = MAX_JSON_CHARS) {
    private var pos = 0

    fun parseRoot(): Any? {
        if (src.length > maxChars) error("too_large")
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
        pos++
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
        pos++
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
        pos++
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
                            val code = src.substring(pos, pos + 4).toIntOrNull(16) ?: error("hex")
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

private val HTTP_REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
private const val MAX_HTTP_REDIRECTS = 5

private fun httpGetWithRedirects(startUrl: String): ByteArray? {
    var currentUrl = startUrl
    var redirects = 0
    while (true) {
        if (!isAllowedDownloadUrl(currentUrl)) return null
        val conn = runCatching { URL(currentUrl).openConnection() as HttpURLConnection }.getOrNull() ?: return null
        conn.instanceFollowRedirects = false
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        try {
            val code = conn.responseCode
            if (code in HTTP_REDIRECT_CODES) {
                if (redirects >= MAX_HTTP_REDIRECTS) return null
                val location = conn.getHeaderField("Location") ?: return null
                val nextUrl = runCatching { URL(URL(currentUrl), location).toExternalForm() }.getOrNull() ?: return null
                redirects += 1
                currentUrl = nextUrl
                continue
            }
            if (code !in 200..299) return null
            conn.inputStream.use { stream ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                var read: Int
                while (stream.read(buf).also { read = it } != -1) {
                    total += read
                    if (total > GLASS_BUNDLE_FILE_MAX_BYTES) return null
                    out.write(buf, 0, read)
                }
                return out.toByteArray()
            }
        } finally {
            conn.disconnect()
        }
    }
}

private val defaultHttpDownloader: suspend (String) -> ByteArray? = { urlString ->
    withContext(Dispatchers.IO) {
        runCatching { httpGetWithRedirects(urlString) }.getOrNull()
    }
}

@Stable
class GlassResourceManager(
    val sdkVersion: String = GlassGeneratedTokens.VERSION,
    initialConsent: GlassResourceConsent = GlassResourceConsent.Disabled,
    initialChannel: GlassRolloutChannel = GlassRolloutChannel.Stable,
    val installId: String = UUID.randomUUID().toString(),
    val maxFailuresBeforeRollback: Int = 3,
    var allowUnsignedForTesting: Boolean = false,
    private val persistence: ((String) -> Unit)? = null,
    initialPersistedStateJson: String? = null,
    private val coroutineScope: CoroutineScope? = null,
    private val downloader: suspend (String) -> ByteArray? = defaultHttpDownloader,
    private val defaultManifestUrl: String? = null,
    private val persistedStateReader: (() -> String?)? = null,
) {
    var manifestUrl: String? by mutableStateOf(defaultManifestUrl)
    var consent: GlassResourceConsent by mutableStateOf(initialConsent)
        private set
    var channel: GlassRolloutChannel by mutableStateOf(initialChannel)
        private set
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
    var lastPublishedAtEpochSeconds: Long by mutableStateOf(0L)
        private set
    var lastManifestGeneratedAtEpochS: Long by mutableStateOf(0L)
        private set
    val quarantinedVersionKeys: Set<String>
        get() = quarantinedVersions.mapTo(linkedSetOf()) { "${it.first}@${it.second}" }
    val highWater: String? get() = highWaterVersion
    val previousBundleVersion: String? get() = previousBundle?.version

    private val trustedEd25519Keys = LinkedHashMap<String, ByteArray>()
    private var deferredPersistedStateJson: String? = null
    private var confirmedBundleKey: String? by mutableStateOf(null)
    private var pendingManifest: GlassRuntimeManifest? = null
    private var lastCheckedManifestUrl: String? = defaultManifestUrl
    private val fallbackScope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.IO) }

    var pendingManifestVersion: String? by mutableStateOf(null)
        private set
    var status: GlassResourceStatus by mutableStateOf(if (initialConsent == GlassResourceConsent.Disabled) GlassResourceStatus.Disabled else GlassResourceStatus.Idle)
        private set
    var statusMessage: String by mutableStateOf("")
        private set
    var lastErrorCode: String? by mutableStateOf(null)
        private set

    val isUsingEmbeddedFallback: Boolean
        get() = activeBundle == null

    val activeVersion: String?
        get() = activeBundle?.version

    /** True while a newly activated bundle is inside its 8-second staging health window. */
    val pendingConfirmation: Boolean
        get() = activeBundle?.let { bundleKeyOf(it) != confirmedBundleKey } == true

    init {
        if (initialPersistedStateJson != null) {
            // Cold-start recovery restores metadata only and NEVER persists over the stored JSON.
            importStateJSONVerifiedInternal(
                raw = initialPersistedStateJson,
                verifyBundles = false,
                nowEpochSeconds = System.currentTimeMillis() / 1000L,
                persist = false,
                initialRestore = true,
                deferredRestore = false,
            )
            deferredPersistedStateJson = initialPersistedStateJson
            tryRestoreDeferredBundles()
        }
    }

    fun confirmActiveBundle() {
        val current = activeBundle ?: return
        confirmedBundleKey = bundleKeyOf(current)
        consecutiveFailures = 0
        persistIfConfigured()
    }

    private fun bundleKeyOf(b: GlassRuntimeResourceBundle): String = "${b.bundleId}@${b.version}@${b.sha256}"

    fun updateConsent(next: GlassResourceConsent) {
        deferredPersistedStateJson = null
        if (next == GlassResourceConsent.Disabled) {
            disableAndClear()
            return
        }
        consent = next
        if (status == GlassResourceStatus.Disabled) status = GlassResourceStatus.Idle
        revision += 1
        persistIfConfigured()
    }

    /** Mirrors Rust `disable_and_clear`: disables remote resources and immediately drops overrides. */
    fun disableAndClear() {
        deferredPersistedStateJson = null
        consent = GlassResourceConsent.Disabled
        activeBundle = null
        previousBundle = null
        pendingManifest = null
        pendingManifestVersion = null
        confirmedBundleKey = null
        consecutiveFailures = 0
        circuitBreakerTripped = false
        status = GlassResourceStatus.Disabled
        statusMessage = "disabled"
        lastErrorCode = null
        revision += 1
        persistIfConfigured()
    }

    fun updateChannel(next: GlassRolloutChannel) {
        deferredPersistedStateJson = null
        channel = next
        revision += 1
        persistIfConfigured()
    }

    fun addTrustedEd25519Key(keyId: String, publicKeyHex: String): Boolean {
        if (keyId.isBlank()) return false
        val raw = decodeHex(publicKeyHex, 32) ?: return false
        trustedEd25519Keys[keyId.trim()] = raw
        if (activeBundle == null || deferredPersistedStateJson != null) {
            tryRestoreDeferredBundles()
        }
        return true
    }

    fun removeTrustedEd25519Key(keyId: String): Boolean {
        val removed = trustedEd25519Keys.remove(keyId) != null
        if (removed) persistIfConfigured()
        return removed
    }

    fun clearQuarantine() {
        quarantinedVersions.clear()
        revision += 1
        persistIfConfigured()
    }

    fun quarantinedVersionsSnapshot(): Set<String> = quarantinedVersionKeys

    private fun tryRestoreDeferredBundles() {
        val deferred = deferredPersistedStateJson ?: return
        if (trustedEd25519Keys.isEmpty() && !allowUnsignedForTesting) return
        val raw = runCatching { persistedStateReader?.invoke() }.getOrNull() ?: deferred
        if (
            importStateJSONVerifiedInternal(
                raw = raw,
                verifyBundles = true,
                nowEpochSeconds = System.currentTimeMillis() / 1000L,
                persist = true,
                initialRestore = false,
                deferredRestore = true,
            )
        ) {
            deferredPersistedStateJson = null
        }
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
        deferredPersistedStateJson = null
        val active = activeBundle
        val candVerForIdempotent = GlassSemVer.parse(bundle.version)
        if (active != null && candVerForIdempotent != null) {
            val activeVer = GlassSemVer.parse(active.version)
            val sameVersion = activeVer != null && activeVer.compareTo(candVerForIdempotent) == 0
            if (active.bundleId == bundle.bundleId &&
                sameVersion &&
                active.sha256.equals(bundle.sha256, ignoreCase = true)
            ) {
                // Idempotent re-activation: preserve rollback history and all failure/confirmation state.
                return GlassActivationOutcome(
                    ok = true,
                    activeVersion = bundle.version,
                    previousVersion = active.version,
                )
            }
        }
        val candVer = candVerForIdempotent
        val hwVer = highWaterVersion?.let(GlassSemVer::parse)
        if (candVer != null && (hwVer == null || candVer > hwVer)) {
            highWaterVersion = bundle.version
        }
        lastPublishedAtEpochSeconds = maxOf(lastPublishedAtEpochSeconds, bundle.publishedAtEpochSeconds)
        val prevVersion = activeBundle?.version
        previousBundle = activeBundle
        activeBundle = bundle
        confirmedBundleKey = null
        consecutiveFailures = 0
        circuitBreakerTripped = false
        lastErrorCode = null
        revision += 1
        persistIfConfigured()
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

    /**
     * Locked cross-platform rollback semantics: rolls back to `previous` only when present and
     * returns `rolledBack = true`; otherwise keeps `active` untouched and returns `rolledBack = false`.
     */
    fun rollback(): GlassRollbackResult {
        val prev = previousBundle
        if (prev == null) {
            return GlassRollbackResult(
                rolledBack = false,
                activeVersion = activeBundle?.version,
                usingEmbeddedFallback = activeBundle == null,
            )
        }
        activeBundle = prev
        previousBundle = null
        deferredPersistedStateJson = null
        consecutiveFailures = 0
        confirmedBundleKey = bundleKeyOf(prev)
        if (activeBundle != null) {
            circuitBreakerTripped = false
        }
        revision += 1
        persistIfConfigured()
        return GlassRollbackResult(
            rolledBack = true,
            activeVersion = activeBundle?.version,
            usingEmbeddedFallback = activeBundle == null,
        )
    }

    fun resetToEmbedded() {
        deferredPersistedStateJson = null
        activeBundle = null
        previousBundle = null
        confirmedBundleKey = null
        consecutiveFailures = 0
        circuitBreakerTripped = false
        revision += 1
        persistIfConfigured()
    }

    fun resetCircuitBreaker() {
        consecutiveFailures = 0
        circuitBreakerTripped = false
        revision += 1
        persistIfConfigured()
    }

    fun reportRenderFailure(): Boolean {
        val current = activeBundle ?: return false
        consecutiveFailures += 1
        if (consecutiveFailures >= maxFailuresBeforeRollback.coerceAtLeast(1)) {
            quarantinedVersions.add(current.bundleId to current.version)
            if (previousBundle != null) {
                rollback()
            } else {
                activeBundle = null
                confirmedBundleKey = null
                consecutiveFailures = 0
                circuitBreakerTripped = true
            }
            revision += 1
            persistIfConfigured()
            return true
        }
        return false
    }

    /**
     * Immediate fail-closed breaker for a staging bundle that fails critical legibility checks.
     * Quarantines the bad bundle; falls back to healthy `previous` when available, otherwise
     * falls back to the embedded bundle and trips the global circuit breaker.
     */
    fun failActiveBundleImmediate(): Boolean {
        val current = activeBundle ?: return false
        quarantinedVersions.add(current.bundleId to current.version)
        val prev = previousBundle
        if (prev != null) {
            activeBundle = prev
            previousBundle = null
            confirmedBundleKey = bundleKeyOf(prev)
            circuitBreakerTripped = false
        } else {
            activeBundle = null
            previousBundle = null
            confirmedBundleKey = null
            circuitBreakerTripped = true
        }
        consecutiveFailures = 0
        lastErrorCode = null
        revision += 1
        persistIfConfigured()
        return true
    }

    fun resolveCustomIcon(key: String): String? {
        val raw = activeBundle?.customIcons?.get(key) ?: return null
        return if (isSafeSvgFragment(raw)) raw else null
    }

    fun exportStateJSON(): String {
        val obj = linkedMapOf<String, Any?>(
            "state_version" to 1,
            "consent" to consent.wireName,
            "channel" to channel.wireName,
            "circuit_breaker_tripped" to circuitBreakerTripped,
            "high_water_version" to highWaterVersion,
            "last_published_at_epoch_s" to lastPublishedAtEpochSeconds,
            "last_manifest_generated_at_epoch_s" to lastManifestGeneratedAtEpochS,
            "confirmed_bundle_key" to confirmedBundleKey,
            "active" to activeBundle?.toJsonMap(),
            "previous" to previousBundle?.toJsonMap(),
            "pending_manifest" to pendingManifest?.let {
                runCatching { MiniJsonParser(it.toJsonString()).parseRoot() }.getOrNull()
            },
            "quarantined_versions" to quarantinedVersions.map { listOf(it.first, it.second) },
        )
        return encodeJsonValue(obj)
    }

    /** Restores safe preferences/quarantine/high-water; never activates unverified bundles. */
    fun importStateJSON(
        raw: String,
        nowEpochSeconds: Long? = System.currentTimeMillis() / 1000L,
        persist: Boolean = true,
    ): Boolean = importStateJSONVerifiedInternal(
        raw = raw,
        verifyBundles = allowUnsignedForTesting,
        nowEpochSeconds = nowEpochSeconds,
        persist = persist,
        initialRestore = false,
        deferredRestore = false,
    )

    /** Restores state and re-verifies persisted active/previous bundles before activating them. */
    fun importStateJSONVerified(
        raw: String,
        verifyBundles: Boolean = true,
        nowEpochSeconds: Long? = System.currentTimeMillis() / 1000L,
        persist: Boolean = true,
    ): Boolean = importStateJSONVerifiedInternal(
        raw = raw,
        verifyBundles = verifyBundles,
        nowEpochSeconds = nowEpochSeconds,
        persist = persist,
        initialRestore = false,
        deferredRestore = false,
    )

    @Suppress("UNCHECKED_CAST")
    private fun importStateJSONVerifiedInternal(
        raw: String,
        verifyBundles: Boolean,
        nowEpochSeconds: Long?,
        persist: Boolean = true,
        initialRestore: Boolean = false,
        deferredRestore: Boolean = false,
    ): Boolean {
        if (raw.length > MAX_JSON_CHARS) return false
        val obj = runCatching { MiniJsonParser(raw).parseRoot() }.getOrNull() as? Map<String, Any?> ?: return false
        val snapshotConsent = when (val c = obj["consent"]) {
            null -> consent
            is String -> GlassResourceConsent.entries.firstOrNull { it.wireName == c } ?: return false
            else -> return false
        }
        val nextConsent = when {
            deferredRestore -> consent
            initialRestore -> snapshotConsent
            consent == GlassResourceConsent.Disabled -> GlassResourceConsent.Disabled
            activeBundle == null && previousBundle == null -> snapshotConsent
            else -> consent
        }
        val snapshotChannel = when (val c = obj["channel"]) {
            null -> channel
            is String -> GlassRolloutChannel.entries.firstOrNull { it.wireName == c } ?: return false
            else -> return false
        }
        val nextChannel = when {
            deferredRestore -> channel
            initialRestore || (activeBundle == null && previousBundle == null) -> snapshotChannel
            else -> channel
        }
        val nextCb = when (val cb = obj["circuit_breaker_tripped"]) {
            null -> circuitBreakerTripped
            is Boolean -> cb
            else -> return false
        }
        val effectiveCb = if (deferredRestore) circuitBreakerTripped else nextCb
        val snapshotHw: String? = when (val hw = obj["high_water_version"]) {
            null -> null
            is String -> hw.takeIf { GlassSemVer.parse(it) != null }
            else -> null
        }
        val curHwVer = highWaterVersion?.let(GlassSemVer::parse)
        val snapHwVer = snapshotHw?.let(GlassSemVer::parse)
        val nextHw: String? = when {
            curHwVer != null && snapHwVer != null -> if (curHwVer >= snapHwVer) highWaterVersion else snapshotHw
            curHwVer != null -> highWaterVersion
            else -> snapshotHw
        }
        val snapLastPublished = (obj["last_published_at_epoch_s"] as? Long)?.takeIf { it >= 0L } ?: 0L
        val nextLastPublished = maxOf(lastPublishedAtEpochSeconds, snapLastPublished)
        val snapManifestGen = (obj["last_manifest_generated_at_epoch_s"] as? Long)?.takeIf { it >= 0L } ?: 0L
        val nextManifestGen = maxOf(lastManifestGeneratedAtEpochS, snapManifestGen)

        val nextQuarantine = linkedSetOf<Pair<String, String>>()
        nextQuarantine.addAll(quarantinedVersions)
        when (val q = obj["quarantined_versions"]) {
            null -> Unit
            is List<*> -> {
                for (item in q) {
                    when (item) {
                        is List<*> -> {
                            val a = item.getOrNull(0) as? String ?: return false
                            val b = item.getOrNull(1) as? String ?: return false
                            nextQuarantine.add(a to b)
                        }
                        is String -> {
                            val idx = item.lastIndexOf('@')
                            if (idx > 0) nextQuarantine.add(item.substring(0, idx) to item.substring(idx + 1))
                        }
                        else -> return false
                    }
                }
            }
            else -> return false
        }

        val parsedActive = (obj["active"] as? Map<String, Any?>)?.let { GlassRuntimeResourceBundle.fromMap(it) }
        val parsedPrevious = (obj["previous"] as? Map<String, Any?>)?.let { GlassRuntimeResourceBundle.fromMap(it) }

        fun hasValidFloatsAndTiers(b: GlassRuntimeResourceBundle): Boolean =
            b.opticsOverrides.values.all { it.isFinite() && abs(it) <= 1e9 } &&
                b.tierOverrides.map { it.surface }.toSet().size == b.tierOverrides.size &&
                b.tierOverrides.all { t ->
                    listOf(t.lightAlpha, t.darkAlpha, t.blur, t.saturate).all { v ->
                        v == null || (v.isFinite() && abs(v) <= 1e9)
                    }
                }

        fun verifyPersisted(b: GlassRuntimeResourceBundle): Boolean {
            if (nextConsent == GlassResourceConsent.Disabled) return false
            if (b.schemaVersion != GLASS_RUNTIME_RESOURCE_SCHEMA_VERSION ||
                b.bundleId.isBlank() || b.rolloutPercent !in 0..100 ||
                GlassSemVer.parse(b.version) == null ||
                !hasValidFloatsAndTiers(b)
            ) return false
            if (b.channel != nextChannel) return false
            if (nowEpochSeconds != null && b.expiresAtEpochSeconds != null && nowEpochSeconds > b.expiresAtEpochSeconds) return false
            if (!isSdkVersionCompatible(sdkVersion, b.minSdkVersion, b.maxSdkVersion)) return false
            if ((b.bundleId to b.version) in nextQuarantine) return false
            if (!sha256Hex(b.canonicalPayload().toByteArray(Charsets.UTF_8)).equals(b.sha256, ignoreCase = true)) return false
            val payload = b.canonicalPayload().toByteArray(Charsets.UTF_8)
            if (trustedEd25519Keys.isNotEmpty()) {
                if (!b.signatureAlg.equals("ed25519", ignoreCase = true) ||
                    !verifyEd25519WithKeyRing(b.keyId, payload, b.signature)
                ) return false
            } else if (!allowUnsignedForTesting) {
                return false
            }
            return true
        }

        consent = nextConsent
        channel = nextChannel
        circuitBreakerTripped = effectiveCb
        quarantinedVersions.clear()
        quarantinedVersions.addAll(nextQuarantine)
        highWaterVersion = nextHw
        lastPublishedAtEpochSeconds = nextLastPublished
        lastManifestGeneratedAtEpochS = nextManifestGen

        val verifiedActive = if (verifyBundles && !effectiveCb) parsedActive?.takeIf(::verifyPersisted) else null
        val verifiedPrevious = if (verifyBundles) parsedPrevious?.takeIf(::verifyPersisted) else null
        if (verifyBundles) {
            if (deferredRestore) {
                // Deferred restore never overwrites an already-active bundle or user choices.
                if (activeBundle == null && verifiedActive != null) {
                    activeBundle = verifiedActive
                    confirmedBundleKey = bundleKeyOf(verifiedActive)
                }
                if (previousBundle == null && verifiedPrevious != null) {
                    previousBundle = verifiedPrevious
                }
            } else {
                activeBundle = verifiedActive
                previousBundle = verifiedPrevious
                confirmedBundleKey = verifiedActive?.let(::bundleKeyOf)
            }
        }
        // When verifyBundles == false, existing in-memory active/previous are intentionally untouched.

        lastPublishedAtEpochSeconds = maxOf(
            lastPublishedAtEpochSeconds,
            verifiedActive?.publishedAtEpochSeconds ?: 0L,
            verifiedPrevious?.publishedAtEpochSeconds ?: 0L,
        )
        if (!deferredRestore) {
            consecutiveFailures = 0
            pendingManifest = (obj["pending_manifest"] as? Map<String, Any?>)?.let { m ->
                GlassRuntimeManifest.fromJson(encodeJsonValue(m as Map<String, Any?>))
            }
            pendingManifestVersion = pendingManifest?.version
        }
        revision += 1
        if (persist) persistIfConfigured()
        return true
    }

    private fun persistIfConfigured() {
        val cb = persistence ?: return
        runCatching { cb(exportStateJSON()) }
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

        // Validate floats / duplicate tier surfaces BEFORE canonical serialization (formatCanonicalFixed).
        if (bundle.opticsOverrides.values.any { !it.isFinite() || abs(it) > 1e9 }) return "invalid_optics"
        if (bundle.tierOverrides.map { it.surface }.toSet().size != bundle.tierOverrides.size) return "invalid_optics"
        if (bundle.tierOverrides.any { t ->
                listOf(t.lightAlpha, t.darkAlpha, t.blur, t.saturate).any { v ->
                    v != null && (!v.isFinite() || abs(v) > 1e9)
                }
            }
        ) {
            return "invalid_optics"
        }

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
        if (nowEpochSeconds != null && isAfterSkewWindow(bundle.publishedAtEpochSeconds, nowEpochSeconds)) {
            return "published_in_future"
        }
        if (bundle.publishedAtEpochSeconds < lastPublishedAtEpochSeconds) {
            return "published_at_rollback"
        }

        val candidateVer = GlassSemVer.parse(bundle.version) ?: return "invalid_version"
        activeBundle?.let { current ->
            val activeVer = GlassSemVer.parse(current.version)
            if (activeVer != null && candidateVer < activeVer) {
                return "downgrade_not_allowed"
            }
        }
        var matchesHighWater = false
        highWaterVersion?.let { hw ->
            GlassSemVer.parse(hw)?.let { hwVer ->
                if (candidateVer < hwVer) {
                    return "downgrade_not_allowed"
                }
                if (candidateVer == hwVer || bundle.version == hw) matchesHighWater = true
            }
        }

        if ((bundle.bundleId to bundle.version) in quarantinedVersions) {
            return "bundle_quarantined"
        }

        val matchesActiveVersion = activeBundle?.let { a ->
            GlassSemVer.parse(a.version)?.let { av -> av == candidateVer || a.version == bundle.version }
        } == true
        if (matchesHighWater || matchesActiveVersion) {
            val current = activeBundle
            val idempotent = current != null && current.bundleId == bundle.bundleId &&
                current.sha256.equals(bundle.sha256, ignoreCase = true)
            if (!idempotent) return "version_replay"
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

    /**
     * Pure read-only manifest validation (signature first, fail-closed) shared by unit tests and updater.
     * Never mutates or persists `lastManifestGeneratedAtEpochS`.
     */
    fun validateManifest(
        manifest: GlassRuntimeManifest,
        nowEpochSeconds: Long = System.currentTimeMillis() / 1000L,
        explicitUserApproval: Boolean = false,
    ): String? {
        if (manifest.schemaVersion != GLASS_RUNTIME_RESOURCE_SCHEMA_VERSION) return "unsupported_schema_version"
        if (manifest.signatureAlg != "ed25519") return "invalid_signature"
        if (!isSafeBundleFilename(manifest.bundleFile)) return "invalid_bundle_file"
        if (!isSha256Hex64(manifest.bundleFileSha256) || !isSha256Hex64(manifest.bundleSha256)) return "integrity_mismatch"
        if (manifest.signature.length != 128) return "invalid_signature"
        val trimmedKeyId = manifest.keyId.trim()
        if (trimmedKeyId.isEmpty()) return "invalid_signature"
        val pk = trustedEd25519Keys[trimmedKeyId] ?: return "invalid_signature"
        val sigBytes = decodeHex(manifest.signature, 64) ?: return "invalid_signature"
        if (!verifyEd25519Raw(pk, manifest.canonicalPayload().toByteArray(Charsets.UTF_8), sigBytes)) {
            return "invalid_signature"
        }
        if (manifest.channel != channel) return "channel_mismatch"
        if (manifest.rolloutPercent !in 0..100) return "invalid_rollout_percent"
        if (nowEpochSeconds > manifest.expiresAtEpochS ?: Long.MAX_VALUE) return "manifest_expired"
        if (isAfterSkewWindow(manifest.publishedAtEpochS, nowEpochSeconds)) return "published_in_future"
        if (!isSdkVersionCompatible(sdkVersion, manifest.minSdkVersion, manifest.maxSdkVersion)) return "sdk_incompatible"
        val candidateVer = GlassSemVer.parse(manifest.version) ?: return "invalid_version"

        val active = activeBundle
        val activeVer = active?.version?.let(GlassSemVer::parse)
        val activeSameVersion = activeVer != null && activeVer.compareTo(candidateVer) == 0
        val activeShaMatches = active != null && active.sha256.equals(manifest.bundleSha256, ignoreCase = true)

        highWaterVersion?.let { hw ->
            GlassSemVer.parse(hw)?.let { hwVer ->
                if (candidateVer < hwVer) return "manifest_rollback"
                if (candidateVer.compareTo(hwVer) == 0 && !(activeSameVersion && activeShaMatches)) {
                    return "version_replay"
                }
            }
        }
        if (activeSameVersion && !activeShaMatches) return "version_replay"

        // Anti-freeze only rejects strictly older manifests; same-second signed releases pass freshness
        // (version_replay / high_water above gate same-version different-sha replays).
        if (manifest.generatedAtEpochS < lastManifestGeneratedAtEpochS) return "manifest_stale_generated_at"

        if (!isRolloutEligible(manifest.bundleFile, installId, manifest.rolloutPercent)) return "rollout_not_eligible"
        if (consent == GlassResourceConsent.Disabled) return "consent_required"
        if (consent == GlassResourceConsent.NotifyOnly && !explicitUserApproval && !applyImmediatelyForConsent()) {
            return null
        }
        return null
    }

    private fun applyImmediatelyForConsent(): Boolean = consent == GlassResourceConsent.AutoApplyCompatible

    private fun isAfterSkewWindow(publishedAt: Long, now: Long): Boolean {
        return publishedAt > now && publishedAt - now > PUBLISHED_AT_CLOCK_SKEW_S
    }

    fun checkForUpdatesAsync(manifestUrl: String? = null, onComplete: ((Boolean) -> Unit)? = null) {
        val scope = coroutineScope ?: fallbackScope
        scope.launch {
            val ok = checkForUpdates(manifestUrl)
            onComplete?.invoke(ok)
        }
    }

    fun applyPendingUpdateAsync(onComplete: ((Boolean) -> Unit)? = null) {
        val scope = coroutineScope ?: fallbackScope
        scope.launch {
            val ok = applyPendingUpdate()
            onComplete?.invoke(ok)
        }
    }

    /** Fetches and verifies a signed manifest over HTTP(S) and applies/parks it per consent. */
    suspend fun checkForUpdates(manifestUrl: String? = null): Boolean {
        if (consent == GlassResourceConsent.Disabled) {
            status = GlassResourceStatus.Disabled
            statusMessage = "consent_required"
            lastErrorCode = "consent_required"
            return false
        }
        val url = manifestUrl ?: lastCheckedManifestUrl ?: defaultManifestUrl
        if (url.isNullOrBlank()) {
            status = GlassResourceStatus.Error
            statusMessage = "missing_manifest_url"
            lastErrorCode = "missing_manifest_url"
            return false
        }
        lastCheckedManifestUrl = url
        this.manifestUrl = url
        status = GlassResourceStatus.Checking
        statusMessage = "checking"
        val bytes = runCatching { withContext(Dispatchers.IO) { downloader(url) } }.getOrNull()
        if (bytes == null || bytes.size > GLASS_MANIFEST_MAX_BYTES) {
            status = GlassResourceStatus.Error
            statusMessage = "manifest_fetch_failed"
            lastErrorCode = "manifest_fetch_failed"
            return false
        }
        val text = runCatching { bytes.toString(Charsets.UTF_8) }.getOrNull()
            ?: return manifestError("invalid_manifest_json")
        val manifest = GlassRuntimeManifest.fromJson(text) ?: return manifestError("invalid_manifest_json")
        val error = validateManifest(manifest, nowEpochSeconds = System.currentTimeMillis() / 1000L)
        if (error != null) return manifestError(error)

        // Do not advance lastManifestGeneratedAtEpochS until download + hash check + activation succeed.
        val active = activeBundle
        val activeVer = active?.version?.let(GlassSemVer::parse)
        val manifestVer = GlassSemVer.parse(manifest.version)
        val alreadyActive = active != null && activeVer != null && manifestVer != null &&
            activeVer.compareTo(manifestVer) == 0 &&
            active.sha256.equals(manifest.bundleSha256, ignoreCase = true)
        if (alreadyActive) {
            status = GlassResourceStatus.UpToDate
            statusMessage = "up_to_date"
            lastErrorCode = null
            revision += 1
            persistIfConfigured()
            return true
        }

        return if (consent == GlassResourceConsent.AutoApplyCompatible) {
            downloadAndActivateManifest(manifest, explicitUserApproval = false)
        } else {
            pendingManifest = manifest
            pendingManifestVersion = manifest.version
            status = GlassResourceStatus.PendingApproval
            statusMessage = "pending_approval"
            lastErrorCode = null
            revision += 1
            persistIfConfigured()
            true
        }
    }

    /** User-confirmed application of a manifest previously parked under `NotifyOnly`. */
    suspend fun applyPendingUpdate(): Boolean {
        val manifest = pendingManifest ?: return manifestError("no_pending_manifest")
        if (consent == GlassResourceConsent.Disabled) return manifestError("consent_required")
        return downloadAndActivateManifest(manifest, explicitUserApproval = true)
    }

    private suspend fun downloadAndActivateManifest(
        manifest: GlassRuntimeManifest,
        explicitUserApproval: Boolean,
    ): Boolean {
        status = GlassResourceStatus.Downloading
        statusMessage = "downloading"
        lastErrorCode = null
        val downloadUrl = resolveBundleDownloadUrl(lastCheckedManifestUrl, manifest.bundleFile)
        val bundleBytes = runCatching { withContext(Dispatchers.IO) { downloader(downloadUrl) } }.getOrNull()
        if (bundleBytes == null || bundleBytes.size > GLASS_BUNDLE_FILE_MAX_BYTES) {
            return manifestError("bundle_download_failed")
        }
        if (!manifest.verifyBundleFileBytes(bundleBytes)) {
            return manifestError("integrity_mismatch")
        }
        val bundleText = runCatching { bundleBytes.toString(Charsets.UTF_8) }.getOrNull()
            ?: return manifestError("invalid_bundle_json")
        val parsedBundle = GlassRuntimeResourceBundle.fromJson(bundleText)
            ?: return manifestError("invalid_bundle_json")
        if (!parsedBundle.sha256.equals(manifest.bundleSha256, ignoreCase = true)) {
            return manifestError("integrity_mismatch")
        }
        val outcome = activateJsonBundle(
            rawJson = bundleText,
            nowEpochSeconds = System.currentTimeMillis() / 1000L,
            explicitUserApproval = explicitUserApproval || consent == GlassResourceConsent.AutoApplyCompatible,
        )
        if (!outcome.ok) {
            return manifestError(outcome.errorCode ?: "activation_failed")
        }
        lastManifestGeneratedAtEpochS = maxOf(lastManifestGeneratedAtEpochS, manifest.generatedAtEpochS)
        pendingManifest = null
        pendingManifestVersion = null
        status = GlassResourceStatus.Updated
        statusMessage = "updated"
        lastErrorCode = null
        revision += 1
        persistIfConfigured()
        return true
    }

    private fun manifestError(code: String): Boolean {
        status = GlassResourceStatus.Error
        statusMessage = code
        lastErrorCode = code
        revision += 1
        persistIfConfigured()
        return false
    }

    private fun resolveBundleDownloadUrl(manifestUrl: String?, bundleFile: String): String {
        if (manifestUrl.isNullOrBlank()) return bundleFile
        return runCatching { URL(URL(manifestUrl), bundleFile).toExternalForm() }.getOrDefault(bundleFile)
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

private val ALLOWED_SVG_TAGS = setOf("path", "circle", "rect", "line", "polyline", "polygon")
private val SVG_COMMON_ATTRS = setOf(
    "fill", "stroke", "stroke-width", "stroke-linecap", "stroke-linejoin",
    "opacity", "fill-opacity", "stroke-opacity",
)
private val SVG_GEOMETRY_ATTRS = mapOf(
    "path" to setOf("d"),
    "circle" to setOf("cx", "cy", "r"),
    "rect" to setOf("x", "y", "width", "height", "rx", "ry"),
    "line" to setOf("x1", "y1", "x2", "y2"),
    "polyline" to setOf("points"),
    "polygon" to setOf("points"),
)
private val PATH_D_ALLOWED_CHARS = "MmLlHhVvCcSsQqTtAaZz0123456789.,+-eE \t\r\n".toSet()
private val FORBIDDEN_VALUE_SUBSTRINGS = listOf("url", "expression", "javascript", "vbscript", "data:", "behavior", "@")
private val FORBIDDEN_VALUE_CHARS = "<>'&\\;(){}".toSet()

/**
 * Strict SVG sanitizer matching `glass-core::runtime_resources::is_safe_svg_fragment` and
 * `spec/svg-safety-vectors.json` byte-for-byte (24 valid / 78 invalid).
 */
fun isSafeSvgFragment(raw: String): Boolean {
    val trimmed = raw.trim()
    if (trimmed.isEmpty() || trimmed.toByteArray(Charsets.UTF_8).size > GLASS_MAX_SVG_FRAGMENT_LEN) return false
    if (trimmed[0] != '<') {
        return trimmed.all { it in PATH_D_ALLOWED_CHARS }
    }
    if ('&' in trimmed) return false
    val len = trimmed.length
    var i = 0
    var seenTag = false
    fun isAsciiSpace(c: Char) = c == ' ' || c == '\t' || c == '\n' || c == '\r'
    fun isTagOrAttrChar(c: Char) = c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '-'

    while (i < len) {
        if (trimmed[i] != '<') {
            if (isAsciiSpace(trimmed[i])) {
                i++
                continue
            }
            return false
        }
        seenTag = true
        var j = i + 1
        if (j >= len || trimmed[j] == '/' || trimmed[j] == '!' || trimmed[j] == '?') return false
        val nameStart = j
        while (j < len && isTagOrAttrChar(trimmed[j])) j++
        val tagName = trimmed.substring(nameStart, j)
        if (tagName !in ALLOWED_SVG_TAGS) return false
        val geom = SVG_GEOMETRY_ATTRS[tagName] ?: emptySet()
        val seenAttrs = HashSet<String>()
        while (true) {
            while (j < len && isAsciiSpace(trimmed[j])) j++
            if (j >= len) return false
            if (trimmed[j] == '/') {
                if (j + 1 >= len || trimmed[j + 1] != '>') return false
                j += 2
                break
            }
            val attrStart = j
            while (j < len && isTagOrAttrChar(trimmed[j])) j++
            if (attrStart == j) return false
            val attrName = trimmed.substring(attrStart, j)
            if ((attrName !in SVG_COMMON_ATTRS && attrName !in geom) || !seenAttrs.add(attrName)) return false
            if (j >= len || trimmed[j] != '=') return false
            j++
            if (j >= len || trimmed[j] != '"') return false
            j++
            val valStart = j
            while (j < len && trimmed[j] != '"') {
                val c = trimmed[j]
                if (c.code !in 0x20..0x7e || c in FORBIDDEN_VALUE_CHARS) return false
                j++
            }
            if (j >= len || j == valStart) return false
            val valLower = trimmed.substring(valStart, j).lowercase()
            if (FORBIDDEN_VALUE_SUBSTRINGS.any { it in valLower }) return false
            j++
        }
        i = j
    }
    return seenTag
}

/** Parses 3/4/6/8-digit hex via [GlassCoreBridge.parseHexColor] (same entry point as Rust). */
internal fun parseRuntimeHexColor(raw: String): Color? {
    val parsed = GlassCoreBridge.parseHexColor(raw.trim()) ?: return null
    return Color(
        red = parsed.r.toInt(),
        green = parsed.g.toInt(),
        blue = parsed.b.toInt(),
        alpha = (parsed.a.coerceIn(0.0, 1.0) * 255.0).toInt(),
    )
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

    fun applyOptics(o: FfiGlassOptics, overrides: Iterable<Pair<String, Double>>): FfiGlassOptics {
        var cur = o
        for ((k, v) in overrides) {
            if (!v.isFinite() || abs(v) > 1e9) continue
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
        return GlassCoreBridge.normalizeOptics(cur)
    }

    val updatedSurfaces = if (bundle.opticsOverrides.isEmpty()) {
        base.surfaces
    } else {
        base.surfaces.mapValues { (surface, o) ->
            val prefix = surface.name.lowercase() + "."
            val scoped = bundle.opticsOverrides.mapNotNull { (k, v) ->
                when {
                    k.startsWith(prefix) -> k.removePrefix(prefix) to v
                    !k.contains('.') -> k to v
                    else -> null
                }
            }
            applyOptics(o, scoped)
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

private fun persistRuntimeStateToPrefs(prefs: SharedPreferences, stateJson: String) {
    val obj = runCatching { MiniJsonParser(stateJson).parseRoot() as? Map<String, Any?> }.getOrNull() ?: return
    val editor = prefs.edit()
    editor.putString("state_json", stateJson)
    val active = obj["active"]
    if (active == null) editor.remove("activeBundle") else editor.putString("activeBundle", encodeJsonValue(active))
    val previous = obj["previous"]
    if (previous == null) editor.remove("previousBundle") else editor.putString("previousBundle", encodeJsonValue(previous))
    val hw = obj["high_water_version"] as? String
    if (hw == null) editor.remove("highWaterVersion") else editor.putString("highWaterVersion", hw)
    val qSet = linkedSetOf<String>()
    (obj["quarantined_versions"] as? List<*>)?.forEach { item ->
        val l = item as? List<*>
        if (l != null && l.size == 2) qSet.add("${l[0]}@${l[1]}")
    }
    editor.putStringSet("quarantinedVersions", qSet)
    (obj["consent"] as? String)?.let { editor.putString("consent", it) }
    (obj["channel"] as? String)?.let { editor.putString("channel", it) }
    editor.putLong("lastManifestGeneratedAt", (obj["last_manifest_generated_at_epoch_s"] as? Long) ?: 0L)
    editor.putLong("lastPublishedAt", (obj["last_published_at_epoch_s"] as? Long) ?: 0L)
    editor.apply()
}

@Composable
fun rememberGlassResourceManager(
    sdkVersion: String = GlassGeneratedTokens.VERSION,
    consent: GlassResourceConsent = GlassResourceConsent.Disabled,
    channel: GlassRolloutChannel = GlassRolloutChannel.Stable,
    installId: String? = null,
    manifestUrl: String? = null,
    trustedEd25519Keys: Map<String, String> = emptyMap(),
): GlassResourceManager {
    val rawContext = LocalContext.current
    val appContext = rawContext.applicationContext ?: rawContext
    val prefs = remember(appContext) {
        appContext.getSharedPreferences("glassdesign.runtime_resources.v1", Context.MODE_PRIVATE)
    }
    val scope = rememberCoroutineScope()
    val resolvedInstallId = remember(prefs, installId) {
        installId
            ?: prefs.getString("installId", null)
            ?: UUID.randomUUID().toString().also { prefs.edit().putString("installId", it).apply() }
    }
    val manager = remember(sdkVersion, resolvedInstallId, manifestUrl, scope) {
        GlassResourceManager(
            sdkVersion = sdkVersion,
            initialConsent = consent,
            initialChannel = channel,
            installId = resolvedInstallId,
            persistence = { stateJson -> persistRuntimeStateToPrefs(prefs, stateJson) },
            initialPersistedStateJson = prefs.getString("state_json", null),
            coroutineScope = scope,
            defaultManifestUrl = manifestUrl,
            persistedStateReader = { prefs.getString("state_json", null) },
        )
    }
    LaunchedEffect(manager, trustedEd25519Keys, manifestUrl) {
        if (manifestUrl != null) manager.manifestUrl = manifestUrl
        trustedEd25519Keys.forEach { (keyId, pubKeyHex) ->
            manager.addTrustedEd25519Key(keyId, pubKeyHex)
        }
    }
    return manager
}
