package com.glassdesign.ffi

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassCoreBridgeNativeTest {
    @Test
    fun directUniFFIVerifyEd25519RawAndRustResourceHelpers() {
        if (System.getenv("GLASS_FFI_LIBRARY_DIR") != null) {
            assertTrue("Native glass_ffi must be loaded via UniFFI JNA in host unit tests", GlassCoreBridge.isNativeAvailable)
        }
        // RFC 8032 test vector 1: public key d75a..., empty message, signature e556...
        val pk = "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a"
        val sig = "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e065224901555fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b"
        assertTrue(GlassCoreBridge.verifyEd25519Raw(pk, "", sig))
        assertFalse(GlassCoreBridge.verifyEd25519Raw(pk, "mutated", sig))
        assertFalse(GlassCoreBridge.verifyEd25519Raw("zzzz", "bad", "bad"))

        if (GlassCoreBridge.isNativeAvailable) {
            val mgr = FfiResourceManager(
                sdkVersion = "0.15.16",
                consent = FfiResourceConsent.AUTO_APPLY_COMPATIBLE,
                channel = FfiRolloutChannel.STABLE,
                installId = "jvm-native-test",
            )
            try {
                assertTrue(mgr.isUsingEmbeddedFallback())
                assertNotNull(computeSha256Hex("abc"))
                assertTrue(mgr.consent() == FfiResourceConsent.AUTO_APPLY_COMPATIBLE)
                mgr.disableAndClear()
                assertTrue(mgr.consent() == FfiResourceConsent.DISABLED)
            } finally {
                mgr.close()
            }
        }
    }
}
