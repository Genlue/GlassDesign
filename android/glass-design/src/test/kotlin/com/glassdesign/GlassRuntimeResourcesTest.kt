package com.glassdesign

import com.glassdesign.glass.SurfaceKind
import com.glassdesign.theme.GlassResourceConsent
import com.glassdesign.theme.GlassResourceManager
import com.glassdesign.theme.GlassRolloutChannel
import com.glassdesign.theme.GlassRuntimeResourceBundle
import com.glassdesign.theme.GlassTierOverride
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassRuntimeResourcesTest {
    private fun signedBundle(secret: ByteArray, version: String = "1.1.0"): GlassRuntimeResourceBundle {
        val base = GlassRuntimeResourceBundle(
            bundleId = "gd-android-test",
            version = version,
            minSdkVersion = "0.15.0",
            maxSdkVersion = "0.99.0",
            channel = GlassRolloutChannel.Stable,
            rolloutPercent = 100,
            publishedAtEpochSeconds = 1_766_000_000L,
            sha256 = "",
            signatureAlg = "hmac-sha256",
            signature = "",
            accentDefault = "#bf5af2",
            lightColorOverrides = mapOf("surfaceCard" to "#f7f8fa"),
            darkColorOverrides = mapOf("surfaceCard" to "#24252a"),
            opticsOverrides = mapOf("dispersion" to 0.25),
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
    fun semVerAndSha256MatchSpec() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            GlassResourceManager.sha256Hex("abc".toByteArray(Charsets.UTF_8)),
        )
        assertTrue(GlassResourceManager.isSdkVersionCompatible("0.15.16", "0.15.0", "0.16.0"))
        assertFalse(GlassResourceManager.isSdkVersionCompatible("0.14.0", "0.15.0", null))
    }

    @Test
    fun consentVerificationRollbackAndCircuitBreaker() {
        val secret = "android-signing-secret".toByteArray(Charsets.UTF_8)
        val bundle = signedBundle(secret)
        val mgr = GlassResourceManager(
            sdkVersion = "0.15.16",
            initialConsent = GlassResourceConsent.Disabled,
            initialChannel = GlassRolloutChannel.Stable,
            installId = "device-42",
        )

        val denied = mgr.activateBundle(bundle, hmacSecret = secret)
        assertFalse(denied.ok)
        assertEquals("consent_required", denied.errorCode)

        mgr.consent = GlassResourceConsent.AutoApplyCompatible
        val ok = mgr.activateBundle(bundle, hmacSecret = secret)
        assertTrue(ok.ok)
        assertEquals("1.1.0", mgr.activeVersion)
        assertFalse(mgr.isUsingEmbeddedFallback)
        assertEquals("M12 2L15 9L22 12L15 15L12 22L9 15L2 12L9 9Z", mgr.resolveCustomIcon("brand_star"))

        val tampered = bundle.copy(signature = "00".repeat(32))
        val badSig = mgr.activateBundle(tampered, hmacSecret = secret)
        assertFalse(badSig.ok)
        assertEquals("invalid_signature", badSig.errorCode)

        assertFalse(mgr.reportRenderFailure())
        assertFalse(mgr.reportRenderFailure())
        assertTrue(mgr.reportRenderFailure())
        assertTrue(mgr.isUsingEmbeddedFallback)
        assertNull(mgr.activeVersion)
        assertTrue(mgr.circuitBreakerTripped)
    }

    @Test
    fun jsonBundleParsingAndActivation() {
        val secret = "android-json-secret".toByteArray(Charsets.UTF_8)
        val expected = signedBundle(secret, version = "1.2.0")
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
              "optics_overrides": [["dispersion", 0.25]],
              "tier_overrides": [{"surface": "capsule", "blur": 9.5}],
              "custom_icons": [["brand_star", "M12 2L15 9L22 12L15 15L12 22L9 15L2 12L9 9Z"]],
              "css_var_overrides": []
            }
        """.trimIndent()

        val parsed = GlassRuntimeResourceBundle.fromJson(json)
        assertEquals(expected, parsed)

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
}
