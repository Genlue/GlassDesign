package com.glassdesign

import com.glassdesign.glass.SurfaceKind
import com.glassdesign.theme.GlassResourceConsent
import com.glassdesign.theme.GlassResourceManager
import com.glassdesign.theme.GlassRolloutChannel
import com.glassdesign.theme.GlassRuntimeResourceBundle
import com.glassdesign.theme.GlassSemVer
import com.glassdesign.theme.GlassTierOverride
import com.glassdesign.theme.applyRuntimeColorOverrides
import com.glassdesign.theme.applyRuntimeOpticsAndTierOverrides
import com.glassdesign.theme.parseHexColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature

class GlassRuntimeResourcesTest {
    private fun signedHmacBundle(
        secret: ByteArray,
        version: String = "1.1.0",
        expiresAt: Long? = null,
        keyId: String? = null,
    ): GlassRuntimeResourceBundle {
        val base = GlassRuntimeResourceBundle(
            bundleId = "gd-android-test",
            version = version,
            minSdkVersion = "0.15.0",
            maxSdkVersion = "0.99.0",
            channel = GlassRolloutChannel.Stable,
            rolloutPercent = 100,
            publishedAtEpochSeconds = 1_766_000_000L,
            expiresAtEpochSeconds = expiresAt,
            keyId = keyId,
            sha256 = "",
            signatureAlg = "hmac-sha256",
            signature = "",
            accentDefault = "#bf5af2",
            lightColorOverrides = mapOf("surfaceCard" to "#f7f8fa"),
            darkColorOverrides = mapOf("surfaceCard" to "#24252a"),
            opticsOverrides = mapOf("dispersion" to 0.25, "stroke_alpha" to 0.42),
            tierOverrides = listOf(GlassTierOverride(SurfaceKind.Capsule, blur = 9.5)),
            customIcons = mapOf("brand_star" to "M12 2L15 9L22 12L15 15L12 22L9 15L2 12L9 9Z"),
        )
        val payload = base.canonicalPayload().toByteArray(Charsets.UTF_8)
        return base.copy(
            sha256 = GlassResourceManager.sha256Hex(payload),
            signature = GlassResourceManager.hmacSha256Hex(secret, payload),
        )
    }

    @Test
    fun semVerPrereleaseAndSha256MatchSpec() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            GlassResourceManager.sha256Hex("abc".toByteArray(Charsets.UTF_8)),
        )
        assertTrue(GlassResourceManager.isSdkVersionCompatible("0.15.16", "0.15.0", "0.16.0"))
        assertFalse(GlassResourceManager.isSdkVersionCompatible("0.14.0", "0.15.0", null))

        val alpha = GlassSemVer.parse("1.0.0-alpha.1")!!
        val beta = GlassSemVer.parse("1.0.0-beta.1")!!
        val stable = GlassSemVer.parse("1.0.0")!!
        assertTrue(alpha < beta)
        assertTrue(beta < stable)
        assertNull(GlassSemVer.parse("1.0.0-"))
    }

    @Test
    fun failClosedWithoutVerifier() {
        val secret = "android-signing-secret".toByteArray(Charsets.UTF_8)
        val bundle = signedHmacBundle(secret)
        val mgr = GlassResourceManager(
            sdkVersion = "0.15.16",
            initialConsent = GlassResourceConsent.AutoApplyCompatible,
            initialChannel = GlassRolloutChannel.Stable,
            installId = "device-failclosed",
        )
        val res = mgr.activateBundle(bundle)
        assertFalse(res.ok)
        assertEquals("signature_required", res.errorCode)
    }

    @Test
    fun ed25519KeyRingVerificationAndRotation() {
        val kpg = try {
            KeyPairGenerator.getInstance("Ed25519")
        } catch (_: Exception) {
            return
        }
        val kp = kpg.generateKeyPair()
        // X.509 SPKI encoding for Ed25519 has 12-byte ASN.1 header + 32-byte raw public key.
        val spki = kp.public.encoded
        assertEquals(44, spki.size)
        val rawPub = spki.copyOfRange(12, 44)
        val rawPubHex = rawPub.joinToString("") { "%02x".format(it) }

        val base = GlassRuntimeResourceBundle(
            bundleId = "gd-ed25519-test",
            version = "2.0.0",
            minSdkVersion = "0.15.0",
            maxSdkVersion = "0.99.0",
            channel = GlassRolloutChannel.Stable,
            rolloutPercent = 100,
            publishedAtEpochSeconds = 1_766_000_000L,
            expiresAtEpochSeconds = 1_900_000_000L,
            keyId = "prod-2026",
            sha256 = "",
            signatureAlg = "ed25519",
            signature = "",
            accentDefault = "#0a84ff",
        )
        val payload = base.canonicalPayload().toByteArray(Charsets.UTF_8)
        val signer = Signature.getInstance("Ed25519")
        signer.initSign(kp.private)
        signer.update(payload)
        val sigHex = signer.sign().joinToString("") { "%02x".format(it) }

        val signed = base.copy(
            sha256 = GlassResourceManager.sha256Hex(payload),
            signature = sigHex,
        )

        val mgr = GlassResourceManager(
            sdkVersion = "0.15.16",
            initialConsent = GlassResourceConsent.AutoApplyCompatible,
            initialChannel = GlassRolloutChannel.Stable,
            installId = "device-ed25519",
        )
        assertTrue(mgr.addTrustedEd25519Key("prod-2026", rawPubHex))

        val ok = mgr.activateBundle(signed, nowEpochSeconds = 1_800_000_000L)
        assertTrue(ok.ok)
        assertEquals("2.0.0", mgr.activeVersion)

        // Expired bundle rejected
        val expired = mgr.activateBundle(signed, nowEpochSeconds = 1_900_000_001L)
        assertFalse(expired.ok)
        assertEquals("bundle_expired", expired.errorCode)

        // Unknown key_id rejected
        val wrongKey = signed.copy(keyId = "rotated-out")
        val wrongKeyRes = mgr.activateBundle(wrongKey, nowEpochSeconds = 1_800_000_000L)
        assertFalse(wrongKeyRes.ok)
    }

    @Test
    fun consentAntiDowngradeQuarantineAndCircuitBreaker() {
        val secret = "android-signing-secret".toByteArray(Charsets.UTF_8)
        val v1 = signedHmacBundle(secret, version = "1.1.0")
        val v2 = signedHmacBundle(secret, version = "1.2.0")
        val mgr = GlassResourceManager(
            sdkVersion = "0.15.16",
            initialConsent = GlassResourceConsent.Disabled,
            initialChannel = GlassRolloutChannel.Stable,
            installId = "device-42",
        )

        val denied = mgr.activateBundle(v1, hmacSecret = secret)
        assertFalse(denied.ok)
        assertEquals("consent_required", denied.errorCode)

        mgr.consent = GlassResourceConsent.AutoApplyCompatible
        assertTrue(mgr.activateBundle(v1, hmacSecret = secret).ok)
        assertEquals("1.1.0", mgr.activeVersion)
        assertFalse(mgr.isUsingEmbeddedFallback)
        assertEquals("M12 2L15 9L22 12L15 15L12 22L9 15L2 12L9 9Z", mgr.resolveCustomIcon("brand_star"))

        val tampered = v1.copy(signature = "00".repeat(32))
        val badSig = mgr.activateBundle(tampered, hmacSecret = secret)
        assertFalse(badSig.ok)
        assertEquals("invalid_signature", badSig.errorCode)

        // Upgrade to v2
        assertTrue(mgr.activateBundle(v2, hmacSecret = secret).ok)
        assertEquals("1.2.0", mgr.activeVersion)

        // Anti-downgrade: cannot go back to v1 via activateBundle
        val downgrade = mgr.activateBundle(v1, hmacSecret = secret)
        assertFalse(downgrade.ok)
        assertEquals("downgrade_not_allowed", downgrade.errorCode)

        // 3 render failures on v2 roll back to healthy v1 and quarantine v2 WITHOUT tripping global breaker
        assertFalse(mgr.reportRenderFailure())
        assertFalse(mgr.reportRenderFailure())
        assertTrue(mgr.reportRenderFailure())
        assertEquals("1.1.0", mgr.activeVersion)
        assertFalse(mgr.isUsingEmbeddedFallback)
        assertFalse(mgr.circuitBreakerTripped)

        // Re-activating quarantined v2 is blocked
        val quarantined = mgr.activateBundle(v2, hmacSecret = secret)
        assertFalse(quarantined.ok)
        assertEquals("bundle_quarantined", quarantined.errorCode)

        // 3 render failures on v1 with no fallback left trips global breaker and falls back to embedded
        assertFalse(mgr.reportRenderFailure())
        assertFalse(mgr.reportRenderFailure())
        assertTrue(mgr.reportRenderFailure())
        assertTrue(mgr.isUsingEmbeddedFallback)
        assertNull(mgr.activeVersion)
        assertTrue(mgr.circuitBreakerTripped)
    }

    @Test
    fun strictJsonParsingAndDuplicateKeyRejection() {
        val secret = "android-json-secret".toByteArray(Charsets.UTF_8)
        val expected = signedHmacBundle(secret, version = "1.2.0")
        val json = """
            {
              "schema_version": 1,
              "bundle_id": "gd-android-test",
              "version": "1.2.0",
              "min_sdk_version": "0.15.0",
              "max_sdk_version": "0.99.0",
              "channel": "stable",
              "rollout_percent": 100,
              "published_at_epoch_s": 1766000000,
              "sha256": "${expected.sha256}",
              "signature_alg": "hmac-sha256",
              "signature": "${expected.signature}",
              "accent_default": "#bf5af2",
              "light_color_overrides": [["surfaceCard", "#f7f8fa"]],
              "dark_color_overrides": {"surfaceCard": "#24252a"},
              "optics_overrides": [["dispersion", 0.25], ["stroke_alpha", 0.42]],
              "tier_overrides": [{"surface": "capsule", "blur": 9.5}],
              "custom_icons": [["brand_star", "M12 2L15 9L22 12L15 15L12 22L9 15L2 12L9 9Z"]],
              "css_var_overrides": []
            }
        """.trimIndent()

        val parsed = GlassRuntimeResourceBundle.fromJson(json)
        assertEquals(expected, parsed)

        // Reject duplicate keys
        val dupJson = json.replace("\"channel\": \"stable\",", "\"channel\": \"stable\", \"channel\": \"beta\",")
        assertNull(GlassRuntimeResourceBundle.fromJson(dupJson))

        // Reject unknown channel
        val badChan = json.replace("\"channel\": \"stable\"", "\"channel\": \"nightly\"")
        assertNull(GlassRuntimeResourceBundle.fromJson(badChan))

        // Reject rollout > 100
        val badRollout = json.replace("\"rollout_percent\": 100", "\"rollout_percent\": 150")
        assertNull(GlassRuntimeResourceBundle.fromJson(badRollout))

        val mgr = GlassResourceManager(
            sdkVersion = "0.15.16",
            initialConsent = GlassResourceConsent.AutoApplyCompatible,
            initialChannel = GlassRolloutChannel.Stable,
            installId = "device-json",
        )
        val ok = mgr.activateJsonBundle(json, hmacSecret = secret)
        assertTrue(ok.ok)
        assertEquals("1.2.0", mgr.activeVersion)

        val bad = mgr.activateJsonBundle("{invalid", hmacSecret = secret)
        assertFalse(bad.ok)
        assertEquals("invalid_bundle_json", bad.errorCode)
    }

    @Test
    fun eightDigitHexCssRgbaOrderAndSvgSanitizer() {
        // #RRGGBBAA: red=0xFF, green=0x00, blue=0x00, alpha=0x80 (~0.502)
        val c = parseHexColor("#FF000080")
        assertNotNull(c)
        assertEquals(1.0f, c!!.red, 0.01f)
        assertEquals(0.0f, c.green, 0.01f)
        assertEquals(0.0f, c.blue, 0.01f)
        assertEquals(128f / 255f, c.alpha, 0.01f)

        // SVG sanitizer allowlist
        assertTrue(GlassResourceManager.isSafeSvgFragment("<path d=\"M0 0L24 24\"/>"))
        assertTrue(GlassResourceManager.isSafeSvgFragment("M12 2L15 9Z"))
        assertFalse(GlassResourceManager.isSafeSvgFragment("<script>alert(1)</script>"))
        assertFalse(GlassResourceManager.isSafeSvgFragment("<path d=\"M0 0\" onclick=\"alert(1)\"/>"))
        assertFalse(GlassResourceManager.isSafeSvgFragment("<foreignObject><body>x</body></foreignObject>"))
        assertFalse(GlassResourceManager.isSafeSvgFragment("<image href=\"javascript:alert(1)\"/>"))
    }
}
