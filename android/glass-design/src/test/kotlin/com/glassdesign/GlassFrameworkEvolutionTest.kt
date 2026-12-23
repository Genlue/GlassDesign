package com.glassdesign

import com.glassdesign.components.GlassBarMinimizationState
import com.glassdesign.components.GlassToolbarAction
import com.glassdesign.components.GlassToolbarPriority
import com.glassdesign.components.computeGlassBarMinimized
import com.glassdesign.components.partitionGlassToolbarActions
import com.glassdesign.ffi.GlassCoreBridge
import com.glassdesign.ffi.runtimeManifestCanonicalPayload
import com.glassdesign.ffi.verifyManifestBundleFileSha256
import com.glassdesign.ffi.verifyRuntimeManifestEd25519
import com.glassdesign.glass.SurfaceKind
import com.glassdesign.glass.computeGlassBlurDp
import com.glassdesign.glass.computeGlassCoatingAlpha
import com.glassdesign.glass.computeGlassRefractionDp
import com.glassdesign.icons.SvgIconParser
import com.glassdesign.theme.GlassOpticsRegistry
import com.glassdesign.theme.GlassResourceConsent
import com.glassdesign.theme.GlassResourceManager
import com.glassdesign.theme.GlassResourceStatus
import com.glassdesign.theme.GlassRolloutChannel
import com.glassdesign.theme.GlassRuntimeManifest
import com.glassdesign.theme.GlassRuntimeResourceBundle
import com.glassdesign.theme.MiniJsonParser
import com.glassdesign.theme.encodeJsonValue
import com.glassdesign.theme.isSafeSvgFragment
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64

class GlassFrameworkEvolutionTest {

    private fun repoSpecFile(fileName: String): File {
        var dir = File(System.getProperty("user.dir")).absoluteFile
        repeat(6) {
            val candidate = File(dir, "spec/$fileName")
            if (candidate.isFile) return candidate
            val direct = File(dir, fileName)
            if (direct.isFile) return direct
            dir = dir.parentFile ?: return@repeat
        }
        throw AssertionError("Missing spec/$fileName searched upward from ${System.getProperty("user.dir")}")
    }

    private fun specJson(fileName: String): Map<String, Any?> {
        val raw = repoSpecFile(fileName).readText(Charsets.UTF_8)
        @Suppress("UNCHECKED_CAST")
        return MiniJsonParser(raw).parseRoot() as Map<String, Any?>
    }

    private fun edSign(privateKey: PrivateKey, payload: String): String {
        val signer = Signature.getInstance("Ed25519")
        signer.initSign(privateKey)
        signer.update(payload.toByteArray(Charsets.UTF_8))
        return signer.sign().joinToString("") { "%02x".format(it) }
    }

    private fun goldenPrivateKey(golden: Map<String, Any?>): PrivateKey {
        val pem = golden["private_key_pkcs8_pem"] as String
        val b64 = pem.lines().filter { !it.startsWith("---") }.joinToString("")
        return KeyFactory.getInstance("Ed25519").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(b64)))
    }

    @Test
    fun nativeRustFfiEd25519AndManifestSymbolsExecuteRealRust() {
        assertTrue(
            "Expected native glass_ffi.dll to load via UniFFI JNA when GLASS_FFI_LIBRARY_DIR is set",
            GlassCoreBridge.isNativeAvailable,
        )
        // RFC 8032 Test Vector 1 (empty message)
        val pk = "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a"
        val sigEmpty = "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e065224901555fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b"
        assertTrue(GlassCoreBridge.verifyEd25519Raw(pk, "", sigEmpty))
        assertFalse(GlassCoreBridge.verifyEd25519Raw(pk, "tampered", sigEmpty))

        val golden = specJson("runtime-manifest-golden.json")
        val manifestMap = golden["manifest"] as Map<String, Any?>
        val manifestJson = encodeJsonValue(manifestMap)
        val manifest = GlassRuntimeManifest.fromJson(manifestJson)
        assertNotNull(manifest)
        assertEquals(golden["expected_canonical_payload"], manifest!!.canonicalPayload())
        assertEquals(golden["expected_canonical_payload"], runtimeManifestCanonicalPayload(manifestJson))
        assertTrue(GlassCoreBridge.verifyEd25519Raw(pk, manifest.canonicalPayload(), golden["expected_signature"] as String))
        // Direct Kotlin-native manifest.verifyEd25519 using the manifest's own canonical payload + signature.
        assertTrue(manifest.verifyEd25519(pk))
        assertFalse(manifest.copy(version = "9.9.9").verifyEd25519(pk))
        assertFalse(manifest.copy(signature = "00".repeat(64)).verifyEd25519(pk))
        assertTrue(verifyRuntimeManifestEd25519(manifestJson, pk))
        assertFalse(verifyRuntimeManifestEd25519(manifestJson, "00".repeat(32)))
        val bundleText = golden["bundle_file_text"] as String
        assertTrue(verifyManifestBundleFileSha256(manifestJson, bundleText))
        assertFalse(verifyManifestBundleFileSha256(manifestJson, bundleText + " "))
        assertTrue(manifest.verifyBundleFileBytes(bundleText.toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun runtimeBundleGoldenCanonicalShaAndUtf8SortMatch() {
        val golden = specJson("runtime-bundle-golden.json")
        val bundleMap = golden["bundle"] as Map<String, Any?>
        val bundle = GlassRuntimeResourceBundle.fromJson(encodeJsonValue(bundleMap))
        assertNotNull(bundle)
        assertEquals(golden["expected_canonical_payload"], bundle!!.canonicalPayload())
        assertEquals(golden["expected_sha256"], GlassResourceManager.sha256Hex(bundle.canonicalPayload().toByteArray(Charsets.UTF_8)))

        val cross = golden["ed25519_cross_test"] as Map<String, Any?>
        val crossPk = cross["public_key_hex"] as String
        // Direct Kotlin-native bundle verification using bundle.canonicalPayload() and bundle.signature.
        assertTrue(bundle.verifySha256())
        assertTrue(bundle.verifyEd25519(crossPk))
        assertFalse(bundle.copy(version = "9.9.9").verifyEd25519(crossPk))
        assertFalse(bundle.copy(sha256 = "00".repeat(32)).verifySha256())
        val crossMsg = cross["message"] as String
        val crossSig = cross["signature_hex"] as String
        assertTrue(GlassCoreBridge.verifyEd25519Raw(crossPk, crossMsg, crossSig))
        assertFalse(GlassCoreBridge.verifyEd25519Raw(crossPk, crossMsg + "\n", crossSig))
        assertTrue(GlassResourceManager.verifyEd25519Raw(
            GlassResourceManager.decodeHex(crossPk, 32)!!,
            crossMsg.toByteArray(Charsets.UTF_8),
            GlassResourceManager.decodeHex(crossSig, 64)!!,
        ))

        val sortCases = golden["unicode_sort_cases"] as List<*>
        for (c in sortCases) {
            val case = c as Map<String, Any?>
            val keys = (case["keys"] as List<*>).map { it as String }
            val expected = (case["expected_order"] as List<*>).map { it as String }
            val b = bundle.copy(opticsOverrides = keys.associateWith { 0.25 })
            val actualOrder = b.canonicalPayload().lineSequence()
                .filter { it.startsWith("optics.") }
                .map { it.removePrefix("optics.").substringBefore('=') }
                .toList()
            assertEquals(expected, actualOrder)
        }
    }

    @Test
    fun svgSafetyVectors100PercentAndParserNonEmpty() {
        val spec = specJson("svg-safety-vectors.json")
        val valid = spec["valid"] as List<*>
        val invalid = spec["invalid"] as List<*>
        assertTrue(valid.size >= 24)
        assertTrue(invalid.size >= 78)
        for (raw in valid) {
            val svg = raw as String
            assertTrue("Expected valid SVG to pass sanitizer: ${svg.take(80)}", isSafeSvgFragment(svg))
            val trimmed = svg.trim()
            val fragment = if (trimmed.startsWith("<")) trimmed else "<path d=\"$trimmed\"/>"
            val parsed = SvgIconParser.parseFragment(fragment)
            assertTrue("Expected non-empty primitives for valid SVG: ${svg.take(80)}", parsed.isNotEmpty())
        }
        for (raw in invalid) {
            val svg = raw as String
            assertFalse("Expected invalid SVG to be rejected: ${svg.take(80)}", isSafeSvgFragment(svg))
        }
    }

    private fun signedBundle(
        key: PrivateKey,
        keyId: String = "prod-2026",
        version: String = "1.2.3",
        publishedAt: Long,
        accent: String = "#0a84ff",
        expiresAt: Long = 4_000_000_000L,
    ): GlassRuntimeResourceBundle {
        val base = GlassRuntimeResourceBundle(
            bundleId = "golden-android-test",
            version = version,
            minSdkVersion = "0.15.0",
            maxSdkVersion = "0.99.0",
            channel = GlassRolloutChannel.Stable,
            rolloutPercent = 100,
            publishedAtEpochSeconds = publishedAt,
            expiresAtEpochSeconds = expiresAt,
            keyId = keyId,
            sha256 = "",
            signatureAlg = "ed25519",
            signature = "",
            accentDefault = accent,
            customIcons = mapOf("brand_star" to "<path d=\"M12 2L15 9L22 12L15 15L12 22L9 15L2 12L9 9Z\"/>"),
        )
        val sha = GlassResourceManager.sha256Hex(base.canonicalPayload().toByteArray(Charsets.UTF_8))
        val withSha = base.copy(sha256 = sha)
        val sig = edSign(key, withSha.canonicalPayload())
        return withSha.copy(signature = sig)
    }

    @Test
    fun rollbackBoundariesDisableClearAndOpticsHealthContract() {
        val golden = specJson("runtime-manifest-golden.json")
        val key = goldenPrivateKey(golden)
        val pub = golden["public_key_hex"] as String
        var persisted: String? = null
        val mgr = GlassResourceManager(
            sdkVersion = "0.15.16",
            initialConsent = GlassResourceConsent.AutoApplyCompatible,
            initialChannel = GlassRolloutChannel.Stable,
            installId = "device-rollback",
            persistence = { persisted = it },
        )
        mgr.addTrustedEd25519Key("prod-2026", pub)
        val now = System.currentTimeMillis() / 1000L
        val b1 = signedBundle(key, version = "1.2.0", publishedAt = now - 100, accent = "#111111")
        val b2 = signedBundle(key, version = "1.2.1", publishedAt = now, accent = "#222222")
        assertTrue(mgr.activateBundle(b1, nowEpochSeconds = now).ok)
        assertTrue(mgr.pendingConfirmation)
        mgr.confirmActiveBundle()
        assertFalse(mgr.pendingConfirmation)
        assertTrue(mgr.activateBundle(b2, nowEpochSeconds = now).ok)
        assertNotNull(persisted)

        // Replay & future & rollback timestamps rejected with locked error codes.
        val sameVerDifferent = signedBundle(key, version = "1.2.1", publishedAt = now, accent = "#333333")
        assertEquals("version_replay", mgr.activateBundle(sameVerDifferent, nowEpochSeconds = now).errorCode)
        // Identical idempotent re-send is allowed.
        assertTrue(mgr.activateBundle(b2, nowEpochSeconds = now).ok)
        val future = signedBundle(key, version = "1.3.0", publishedAt = now + 301)
        assertEquals("published_in_future", mgr.activateBundle(future, nowEpochSeconds = now).errorCode)
        val skewOk = signedBundle(key, version = "1.3.0", publishedAt = now + 300)
        assertTrue(mgr.activateBundle(skewOk, nowEpochSeconds = now).ok)
        val staleTime = signedBundle(key, version = "1.3.1", publishedAt = now - 10)
        assertEquals("published_at_rollback", mgr.activateBundle(staleTime, nowEpochSeconds = now).errorCode)

        // Fresh manager to isolate rollback boundaries.
        val r = GlassResourceManager(
            sdkVersion = "0.15.16",
            initialConsent = GlassResourceConsent.AutoApplyCompatible,
            allowUnsignedForTesting = true,
        )
        r.updateConsent(GlassResourceConsent.AutoApplyCompatible)
        r.addTrustedEd25519Key("prod-2026", pub)
        assertTrue(r.activateBundle(b1, nowEpochSeconds = now).ok)
        // Only active, no previous: rollback keeps active and returns false.
        val rb0 = r.rollback()
        assertFalse(rb0.rolledBack)
        assertEquals("1.2.0", r.activeVersion)

        assertTrue(r.activateBundle(b2, nowEpochSeconds = now).ok)
        // Idempotent re-activation of the current active bundle must NOT clobber previous (b1).
        assertTrue(r.activateBundle(b2, nowEpochSeconds = now).ok)
        assertEquals("1.2.0", r.previousBundleVersion)
        val rb1 = r.rollback()
        assertTrue(rb1.rolledBack)
        assertEquals("1.2.0", r.activeVersion)
        val rb2 = r.rollback()
        assertFalse(rb2.rolledBack)
        assertEquals("1.2.0", r.activeVersion)

        r.resetToEmbedded()
        assertNull(r.activeBundle)

        // Disable clears active/previous immediately and preserves high-water + quarantine.
        r.updateConsent(GlassResourceConsent.AutoApplyCompatible)
        r.activateBundle(b1, nowEpochSeconds = now)
        r.activateBundle(b2, nowEpochSeconds = now)
        val hwBefore = r.highWater
        r.updateConsent(GlassResourceConsent.Disabled)
        assertNull(r.activeBundle)
        assertEquals(GlassResourceConsent.Disabled, r.consent)
        assertEquals(hwBefore, r.highWater)
        assertEquals("disabled", r.statusMessage)
    }

    @Test
    fun persistenceRoundTripRestoresMetadataAndOnlyVerifiedBundles() {
        val golden = specJson("runtime-manifest-golden.json")
        val key = goldenPrivateKey(golden)
        val pub = golden["public_key_hex"] as String
        var stored: String? = null
        val now = System.currentTimeMillis() / 1000L
        val b1 = signedBundle(key, version = "1.2.0", publishedAt = now - 50)
        val b2 = signedBundle(key, version = "1.3.0", publishedAt = now, accent = "#22c55e")
        val m1 = GlassResourceManager(
            sdkVersion = "0.15.16",
            initialConsent = GlassResourceConsent.AutoApplyCompatible,
            persistence = { stored = it },
        )
        m1.addTrustedEd25519Key("prod-2026", pub)
        assertTrue(m1.activateBundle(b1, nowEpochSeconds = now).ok)
        assertTrue(m1.activateBundle(b2, nowEpochSeconds = now).ok)
        assertNotNull(stored)

        // Before any trusted key registered, persisted bundles are NOT activated, but prefs are restored.
        val m2 = GlassResourceManager(
            sdkVersion = "0.15.16",
            initialPersistedStateJson = stored,
        )
        assertNull(m2.activeBundle)
        assertEquals(b2.version, m2.highWater)
        // Once public key is registered, verified restore activates active + previous.
        assertTrue(m2.addTrustedEd25519Key("prod-2026", pub))
        assertEquals("1.3.0", m2.activeVersion)
        assertEquals("1.2.0", m2.previousBundleVersion)
        assertTrue(m2.rollback().rolledBack)
        assertEquals("1.2.0", m2.activeVersion)

        // Tampered persisted bundle payload must be dropped fail-closed.
        val tampered = stored!!.replace("\"accent_default\":\"#22c55e\"", "\"accent_default\":\"#ff0000\"")
        assertTrue(tampered != stored)
        val m3 = GlassResourceManager(
            sdkVersion = "0.15.16",
            initialPersistedStateJson = tampered,
        )
        m3.addTrustedEd25519Key("prod-2026", pub)
        assertNull(m3.activeBundle)
        assertEquals(b2.version, m3.highWater)
    }

    private fun buildManifest(
        key: PrivateKey,
        keyId: String,
        bundle: GlassRuntimeResourceBundle,
        bundleBytes: ByteArray,
        bundleFile: String,
        generatedAt: Long,
        publishedAt: Long,
        version: String = bundle.version,
    ): GlassRuntimeManifest {
        val base = GlassRuntimeManifest(
            generatedAtEpochS = generatedAt,
            channel = GlassRolloutChannel.Stable,
            keyId = keyId,
            bundleFile = bundleFile,
            bundleFileSha256 = GlassResourceManager.sha256Hex(bundleBytes),
            bundleSha256 = bundle.sha256,
            version = version,
            minSdkVersion = "0.15.0",
            maxSdkVersion = "0.99.0",
            rolloutPercent = 100,
            publishedAtEpochS = publishedAt,
            expiresAtEpochS = generatedAt + 86_400L,
            signatureAlg = "ed25519",
            signature = "",
        )
        return base.copy(signature = edSign(key, base.canonicalPayload()))
    }

    @Test
    fun manifestHttpUpdateClosedLoopWithFakeDownloaderOffline() = runBlocking {
        val golden = specJson("runtime-manifest-golden.json")
        val key = goldenPrivateKey(golden)
        val pub = golden["public_key_hex"] as String
        val keyId = "test-key-2026"
        val now = System.currentTimeMillis() / 1000L
        val bundle = signedBundle(key, keyId = keyId, version = "1.5.0", publishedAt = now)
        val bundleJson = bundle.toJsonString()
        val bundleBytes = bundleJson.toByteArray(Charsets.UTF_8)
        val manifestUrl = "https://cdn.example.test/runtime/manifest.json"
        val bundleUrl = "https://cdn.example.test/runtime/bundle-v1.5.0.json"
        val manifest = buildManifest(
            key, keyId, bundle, bundleBytes, "bundle-v1.5.0.json",
            generatedAt = now, publishedAt = now, version = "1.5.0",
        )
        val manifestBytes = manifest.toJsonString().toByteArray(Charsets.UTF_8)
        val responses = mutableMapOf<String, ByteArray?>(
            manifestUrl to manifestBytes,
            bundleUrl to bundleBytes,
        )
        var lastDownloadUrl: String? = null
        val downloader: suspend (String) -> ByteArray? = { url ->
            lastDownloadUrl = url
            responses[url]
        }

        // 1) NotifyOnly parks the verified manifest and never activates until user approval.
        val notifyMgr = GlassResourceManager(
            sdkVersion = "0.15.16",
            initialConsent = GlassResourceConsent.NotifyOnly,
            initialChannel = GlassRolloutChannel.Stable,
            installId = "install-notify",
            downloader = downloader,
        )
        notifyMgr.addTrustedEd25519Key(keyId, pub)
        assertTrue(notifyMgr.checkForUpdates(manifestUrl))
        assertEquals(GlassResourceStatus.PendingApproval, notifyMgr.status)
        assertEquals("1.5.0", notifyMgr.pendingManifestVersion)
        assertNull(notifyMgr.activeBundle)
        assertTrue(notifyMgr.applyPendingUpdate())
        assertEquals("1.5.0", notifyMgr.activeVersion)
        assertEquals(bundleUrl, lastDownloadUrl)
        assertNull(notifyMgr.pendingManifestVersion)

        // 2) AutoApply downloads, checks raw file SHA-256, activates and persists in one shot.
        var persistedJson: String? = null
        val autoMgr = GlassResourceManager(
            sdkVersion = "0.15.16",
            initialConsent = GlassResourceConsent.AutoApplyCompatible,
            initialChannel = GlassRolloutChannel.Stable,
            installId = "install-auto",
            persistence = { persistedJson = it },
            downloader = downloader,
        )
        autoMgr.addTrustedEd25519Key(keyId, pub)
        assertTrue(autoMgr.checkForUpdates(manifestUrl))
        assertEquals("1.5.0", autoMgr.activeVersion)
        assertTrue(autoMgr.lastManifestGeneratedAtEpochS >= now)
        assertNotNull(persistedJson)

        // 3) Corrupted bundle bytes (sha mismatch) never touch current active bundle.
        val v2 = signedBundle(key, keyId = keyId, version = "1.6.0", publishedAt = now + 1)
        val v2Manifest = buildManifest(key, keyId, v2, v2.toJsonString().toByteArray(Charsets.UTF_8), "v2.json", now + 2, now + 1, "1.6.0")
        responses[manifestUrl] = v2Manifest.toJsonString().toByteArray(Charsets.UTF_8)
        responses["https://cdn.example.test/runtime/v2.json"] = "corrupted-bytes".toByteArray(Charsets.UTF_8)
        assertFalse(autoMgr.checkForUpdates(manifestUrl))
        assertEquals(GlassResourceStatus.Error, autoMgr.status)
        assertEquals("integrity_mismatch", autoMgr.lastErrorCode)
        assertEquals("1.5.0", autoMgr.activeVersion)

        // 4) Path traversal bundle_file rejected at parse time without fetching attacker path.
        val traversalJson = manifest.toJsonString().replace(
            "\"bundle_file\":\"${manifest.bundleFile}\"",
            "\"bundle_file\":\"../escape.json\"",
        )
        responses[manifestUrl] = traversalJson.toByteArray(Charsets.UTF_8)
        val beforeActive = autoMgr.activeBundle
        assertFalse(autoMgr.checkForUpdates(manifestUrl))
        assertEquals(beforeActive, autoMgr.activeBundle)
        assertFalse(responses.containsKey("../escape.json"))

        // 5) Offline downloader failure preserves active bundle.
        responses[manifestUrl] = null
        assertFalse(autoMgr.checkForUpdates(manifestUrl))
        assertEquals("1.5.0", autoMgr.activeVersion)

        // 6) Disable clears active immediately.
        autoMgr.disableAndClear()
        assertNull(autoMgr.activeBundle)
        assertEquals(GlassResourceConsent.Disabled, autoMgr.consent)
    }

    @Test
    fun opticsIntensityMappingToolbarPriorityAndScrollMinimization() {
        val lowIntensity = computeGlassCoatingAlpha(0.26f, 0.5f, 0.3f, 0.2)
        val highIntensity = computeGlassCoatingAlpha(0.26f, 0.5f, 1.3f, 0.2)
        assertTrue(highIntensity > lowIntensity)
        assertTrue(lowIntensity in 0.16f..0.38f && highIntensity in 0.16f..0.38f)
        val blurDefault = computeGlassBlurDp(10f, 10f, 10f, 1.0)
        val blurOverridden = computeGlassBlurDp(10f, 20f, 10f, 1.0)
        assertTrue(blurOverridden > blurDefault * 1.8f)
        val (band, amount) = computeGlassRefractionDp(12f, 16f, 44.0, 22.0, 40.0, 20.0)
        assertTrue(band > 12f && amount > 16f)

        val actions = listOf(
            GlassToolbarAction("save", "保存并同步云端数据", {}, priority = GlassToolbarPriority.High),
            GlassToolbarAction("share", "分享链接给团队成员", {}, priority = GlassToolbarPriority.Automatic),
            GlassToolbarAction("pin", "固定", {}, pinned = true),
            GlassToolbarAction("export", "导出详细报表", {}, priority = GlassToolbarPriority.Low),
            GlassToolbarAction("theme", "更换主题配色方案", {}, priority = GlassToolbarPriority.Low),
        )
        val (wideVis, wideOver) = partitionGlassToolbarActions(actions, 2000f)
        assertEquals(actions.size, wideVis.size)
        assertTrue(wideOver.isEmpty())
        val (narrowVis, narrowOver) = partitionGlassToolbarActions(actions, 240f)
        assertTrue(narrowOver.isNotEmpty())
        assertTrue(narrowVis.any { it.id == "pin" })
        assertTrue(narrowVis.none { it.priority == GlassToolbarPriority.Low })

        assertTrue(computeGlassBarMinimized(false, 300f, 100f, 48f))
        assertFalse(computeGlassBarMinimized(true, 220f, 300f, 48f))
        assertFalse(computeGlassBarMinimized(true, 20f, 60f, 48f))
        assertFalse(computeGlassBarMinimized(true, 300f, 100f, 48f, isAtBottom = true))
        val barState = GlassBarMinimizationState()
        assertFalse(barState.minimized)

        val registry = GlassOpticsRegistry()
        assertEquals(1.0f, registry.globalWeight, 0.0001f)
        assertEquals(registry.globalWeight, registry.component2(), 0.0001f)
        assertEquals(SurfaceKind.entries.size, registry.tiers.size)
    }
}
