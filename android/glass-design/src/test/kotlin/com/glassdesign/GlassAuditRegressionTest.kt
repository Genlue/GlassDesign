package com.glassdesign

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.glassdesign.theme.GlassEffectsTier
import com.glassdesign.components.GlassFrameworkApp
import com.glassdesign.components.GlassToolbarAction
import com.glassdesign.components.GlassToolbarPriority
import com.glassdesign.components.GLASS_TOOLBAR_MORE_WIDTH_DP
import com.glassdesign.components.computeGlassBottomSafePadding
import com.glassdesign.components.estimateGlassToolbarActionWidthDp
import com.glassdesign.components.partitionGlassToolbarActions
import com.glassdesign.theme.GlassLocale
import com.glassdesign.theme.GlassResourceConsent
import com.glassdesign.theme.GlassResourceManager
import com.glassdesign.theme.GlassRolloutChannel
import com.glassdesign.theme.GlassRuntimeManifest
import com.glassdesign.theme.GlassRuntimeResourceBundle
import com.glassdesign.theme.GlassSemVer
import com.glassdesign.theme.GlassTierOverride
import com.glassdesign.theme.MiniJsonParser
import com.glassdesign.theme.ThemeMode
import com.glassdesign.theme.encodeJsonValue
import com.glassdesign.theme.isAllowedDownloadUrl
import com.glassdesign.theme.isSafeBundleFilename
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class GlassAuditRegressionTest {

    private fun repoSpecFile(fileName: String): File {
        var dir = File(System.getProperty("user.dir")).absoluteFile
        repeat(6) {
            val candidate = File(dir, "spec/$fileName")
            if (candidate.isFile) return candidate
            val direct = File(dir, fileName)
            if (direct.isFile) return direct
            dir = dir.parentFile ?: return@repeat
        }
        throw AssertionError("Missing spec/$fileName")
    }

    private fun goldenManifestSpec(): Map<String, Any?> {
        val raw = repoSpecFile("runtime-manifest-golden.json").readText(Charsets.UTF_8)
        @Suppress("UNCHECKED_CAST")
        return MiniJsonParser(raw).parseRoot() as Map<String, Any?>
    }

    private fun goldenPrivateKey(golden: Map<String, Any?>): PrivateKey {
        val pem = golden["private_key_pkcs8_pem"] as String
        val b64 = pem.lines().filter { !it.startsWith("---") }.joinToString("")
        return KeyFactory.getInstance("Ed25519").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(b64)))
    }

    private fun edSign(privateKey: PrivateKey, payload: String): String {
        val signer = Signature.getInstance("Ed25519")
        signer.initSign(privateKey)
        signer.update(payload.toByteArray(Charsets.UTF_8))
        return signer.sign().joinToString("") { "%02x".format(it) }
    }

    private fun signedBundle(
        key: PrivateKey,
        keyId: String = "prod-2026",
        version: String,
        publishedAt: Long,
        accent: String = "#0a84ff",
        channel: GlassRolloutChannel = GlassRolloutChannel.Stable,
    ): GlassRuntimeResourceBundle {
        val now = System.currentTimeMillis() / 1000L
        val base = GlassRuntimeResourceBundle(
            bundleId = "audit-android-bundle",
            version = version,
            minSdkVersion = "0.15.0",
            maxSdkVersion = "0.99.0",
            channel = channel,
            rolloutPercent = 100,
            publishedAtEpochSeconds = publishedAt,
            expiresAtEpochSeconds = maxOf(now, publishedAt) + 86_400L,
            keyId = keyId,
            sha256 = "",
            signatureAlg = "ed25519",
            signature = "",
            accentDefault = accent,
        )
        val sha = GlassResourceManager.sha256Hex(base.canonicalPayload().toByteArray(Charsets.UTF_8))
        val withSha = base.copy(sha256 = sha)
        return withSha.copy(signature = edSign(key, withSha.canonicalPayload()))
    }

    private fun signedManifest(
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

    // Compile-time proof: content is the LAST parameter and supports trailing lambda syntax.
    @Suppress("unused")
    @Composable
    private fun verifyGlassFrameworkAppTrailingLambdaCompile() {
        GlassFrameworkApp(
            trustedEd25519Keys = mapOf("prod" to "00".repeat(32)),
            manifestUrl = "https://cdn.example.com/manifest.stable.json",
            bottomAccessory = null,
            toolbarActions = emptyList(),
            bottomMinimization = null,
            scrollState = null,
        ) { contentPadding ->
            contentPadding.hashCode()
        }

        // Positional optional parameters before content also compile.
        GlassFrameworkApp(
            Modifier,
            GlassResourceManager(),
            ThemeMode.Light,
            null,
            GlassEffectsTier.Auto,
            GlassLocale.ZhCn,
            true,
            null,
            null,
            null,
            null,
            null,
            emptyList(),
            null,
            emptyMap(),
            "https://cdn.example.com/manifest.json",
        ) { contentPadding ->
            contentPadding.hashCode()
        }
    }

    @Test
    fun semverStrictBuildAndIntMaxRange() {
        assertNull(GlassSemVer.parse("1.2.3+a\\b"))
        assertNull(GlassSemVer.parse("1.2.3+a=b"))
        assertNull(GlassSemVer.parse("1.2.3+a..b"))
        assertNull(GlassSemVer.parse("2147483648.0.0"))
        assertNull(GlassSemVer.parse("1.2.3-01"))
        assertNull(GlassSemVer.parse("1.2.3+"))
        assertNull(GlassSemVer.parse("1.2.3+a..b"))
        assertNotNull(GlassSemVer.parse("1.2.3+build.01"))
        assertNotNull(GlassSemVer.parse("2147483647.0.0"))
        val a = GlassSemVer.parse("1.2.3+a")!!
        val b = GlassSemVer.parse("1.2.3+b")!!
        assertEquals(0, a.compareTo(b))
    }

    @Test
    fun filenameRuleAndDownloadAllowlist() {
        val regex = Regex("^[A-Za-z0-9][A-Za-z0-9._-]*\\.json$")
        val samples = listOf(
            "a.json",
            "a..b.json",
            "../a.json",
            "a.json?x",
            "..json",
            ".hidden.json",
            "runtime-bundle.stable.v1.2.3.json",
            "${"a".repeat(123)}.json",
            "${"a".repeat(124)}.json",
            "a\\b.json",
            "a/b.json",
            "a b.json",
            "a#b.json",
            "é.json",
            "A_b-1.c.json",
            "",
            "json",
            "a.JSON",
            "9-_.json",
        )
        for (s in samples) {
            val expected = s.length <= 128 && s.isNotEmpty() && !s.contains("..") && regex.matches(s)
            assertEquals("filename=$s", expected, isSafeBundleFilename(s))
        }
        assertFalse(isSafeBundleFilename("a..b.json"))
        assertTrue(isSafeBundleFilename("runtime-bundle.stable.v1.2.3.json"))

        assertTrue(isAllowedDownloadUrl("https://cdn.example.com/a.json"))
        assertTrue(isAllowedDownloadUrl("https://127.0.0.1/a.json"))
        assertFalse(isAllowedDownloadUrl("http://evil.com/a.json"))
        assertTrue(isAllowedDownloadUrl("http://127.0.0.1:8080/x"))
        assertTrue(isAllowedDownloadUrl("http://localhost:3000"))
        assertFalse(isAllowedDownloadUrl("http://[::1]:8080/x"))
        assertFalse(isAllowedDownloadUrl("http://[::1]"))
        assertFalse(isAllowedDownloadUrl(""))
        assertFalse(isAllowedDownloadUrl("not a url"))
        assertFalse(isAllowedDownloadUrl("ftp://127.0.0.1/x"))
    }

    @Test
    fun manifestAndBundleJsonStrictFieldsAndOverflow() {
        val golden = goldenManifestSpec()
        val key = goldenPrivateKey(golden)
        val pub = golden["public_key_hex"] as String
        val now = System.currentTimeMillis() / 1000L
        val b = signedBundle(key, version = "1.2.3", publishedAt = now)
        val bBytes = b.toJsonString().toByteArray(Charsets.UTF_8)
        val m = signedManifest(key, "prod-2026", b, bBytes, "runtime-bundle.stable.v1.2.3.json", now, now)
        val json = m.toJsonString()
        assertNotNull(GlassRuntimeManifest.fromJson(json))

        assertNull(GlassRuntimeManifest.fromJson(json.replace("\"channel\":\"stable\"", "\"channel\":\"Stable\"")))
        assertNull(GlassRuntimeManifest.fromJson(json.replace("\"channel\":\"stable\"", "\"channel\":\" stable \"")))
        assertNull(GlassRuntimeManifest.fromJson(json.replace("\"key_id\":\"prod-2026\"", "\"key_id\":\"  \"")))
        val noKeyMap = (MiniJsonParser(json).parseRoot() as Map<String, Any?>) - "key_id"
        assertNull(GlassRuntimeManifest.fromJson(encodeJsonValue(noKeyMap)))
        assertNull(GlassRuntimeManifest.fromJson(json.replace(m.bundleSha256, m.bundleSha256.dropLast(1))))
        assertNull(GlassRuntimeManifest.fromJson(json.replace(m.bundleFileSha256, "z".repeat(64))))
        assertNull(GlassRuntimeManifest.fromJson(json.replace("\"schema_version\":1", "\"schema_version\":4294967297")))
        assertNull(GlassRuntimeManifest.fromJson(json.replace("\"schema_version\":1", "\"schema_version\":2")))
        assertNull(GlassRuntimeManifest.fromJson(json.replace("\"rollout_percent\":100", "\"rollout_percent\":4294967297")))

        // Bundle JSON: overflow Longs must not truncate via toInt(); duplicate tier surface rejected.
        val bJson = b.toJsonString()
        assertNotNull(GlassRuntimeResourceBundle.fromJson(bJson))
        assertNull(GlassRuntimeResourceBundle.fromJson(bJson.replace("\"rollout_percent\":100", "\"rollout_percent\":4294967297")))
        assertNull(GlassRuntimeResourceBundle.fromJson(bJson.replace("\"schema_version\":1", "\"schema_version\":4294967297")))
        val dupTierJson = bJson.replace(
            "\"tier_overrides\":[]",
            "\"tier_overrides\":[{\"surface\":\"capsule\",\"blur\":2.0},{\"surface\":\"capsule\",\"blur\":3.0}]",
        )
        assertTrue(dupTierJson.contains("\"surface\":\"capsule\""))
        assertNull(GlassRuntimeResourceBundle.fromJson(dupTierJson))

        // Programmatic validate rejects duplicate tier surface and non-finite/huge tier floats before canonical.
        val mgr = GlassResourceManager(
            sdkVersion = "0.15.16",
            initialConsent = GlassResourceConsent.AutoApplyCompatible,
            allowUnsignedForTesting = true,
        )
        val dupTiers = b.copy(tierOverrides = listOf(GlassTierOverride(com.glassdesign.glass.SurfaceKind.Capsule, blur = 1.0), GlassTierOverride(com.glassdesign.glass.SurfaceKind.Capsule, blur = 2.0)))
        assertEquals("invalid_optics", mgr.activateBundle(dupTiers, nowEpochSeconds = now).errorCode)
        val hugeBlur = b.copy(tierOverrides = listOf(GlassTierOverride(com.glassdesign.glass.SurfaceKind.Panel, blur = 1e10)))
        assertEquals("invalid_optics", mgr.activateBundle(hugeBlur, nowEpochSeconds = now).errorCode)
        val nanBlur = b.copy(tierOverrides = listOf(GlassTierOverride(com.glassdesign.glass.SurfaceKind.Panel, blur = Double.NaN)))
        assertEquals("invalid_optics", mgr.activateBundle(nanBlur, nowEpochSeconds = now).errorCode)
        // Empty keyId manifest validate rejected even if keyring non-empty.
        mgr.addTrustedEd25519Key("prod-2026", pub)
        val blankKeyManifest = m.copy(keyId = " ")
        assertEquals("invalid_signature", mgr.validateManifest(blankKeyManifest, now))
    }

    @Test
    fun downloaderRunsOnIoThreadNotCallerThread() {
        val golden = goldenManifestSpec()
        val key = goldenPrivateKey(golden)
        val pub = golden["public_key_hex"] as String
        val now = System.currentTimeMillis() / 1000L
        val bundle = signedBundle(key, version = "1.5.0", publishedAt = now)
        val bundleBytes = bundle.toJsonString().toByteArray(Charsets.UTF_8)
        val manifestUrl = "https://cdn.example.test/dir/manifest.json"
        val bundleUrl = "https://cdn.example.test/dir/v1.json"
        val manifest = signedManifest(key, "prod-2026", bundle, bundleBytes, "v1.json", now, now)
        val manifestBytes = manifest.toJsonString().toByteArray(Charsets.UTF_8)

        val threads = java.util.Collections.synchronizedList(mutableListOf<String>())
        val downloader: suspend (String) -> ByteArray? = { url ->
            threads.add(Thread.currentThread().name)
            when (url) {
                manifestUrl -> manifestBytes
                bundleUrl -> bundleBytes
                else -> null
            }
        }
        val mgr = GlassResourceManager(
            sdkVersion = "0.15.16",
            initialConsent = GlassResourceConsent.AutoApplyCompatible,
            installId = "thread-test",
            downloader = downloader,
            defaultManifestUrl = manifestUrl,
        )
        mgr.addTrustedEd25519Key("prod-2026", pub)

        val callerThread = Thread.currentThread().name
        runBlocking {
            assertTrue(mgr.checkForUpdates())
        }
        assertEquals(2, threads.size)
        for (t in threads) {
            assertNotEquals("downloader must run off caller thread ($callerThread)", callerThread, t)
        }

        // Async entry also off caller thread and completes.
        threads.clear()
        val doneLatch = CountDownLatch(1)
        val result = AtomicReference<Boolean>(false)
        val launchingThread = Thread.currentThread().name
        mgr.checkForUpdatesAsync(manifestUrl) { ok ->
            result.set(ok)
            doneLatch.countDown()
        }
        assertTrue(doneLatch.await(15, TimeUnit.SECONDS))
        assertTrue(result.get())
        assertTrue(threads.isNotEmpty())
        for (t in threads) assertNotEquals(launchingThread, t)
    }

    @Test
    fun coldStartDeferredRestorePreservesDiskAndUserDecisions() {
        val golden = goldenManifestSpec()
        val key = goldenPrivateKey(golden)
        val pub = golden["public_key_hex"] as String
        val now = System.currentTimeMillis() / 1000L
        val b1 = signedBundle(key, version = "1.2.0", publishedAt = now - 50, accent = "#111111")
        val b2 = signedBundle(key, version = "1.3.0", publishedAt = now, accent = "#222222")

        val prefsMap1 = mutableMapOf<String, String>()
        val m1 = GlassResourceManager(
            sdkVersion = "0.15.16",
            initialConsent = GlassResourceConsent.AutoApplyCompatible,
            persistence = { prefsMap1["state_json"] = it },
        )
        m1.addTrustedEd25519Key("prod-2026", pub)
        assertTrue(m1.activateBundle(b1, nowEpochSeconds = now).ok)
        assertTrue(m1.activateBundle(b2, nowEpochSeconds = now).ok)
        val savedJson = prefsMap1["state_json"]!!
        assertTrue(savedJson.contains("\"version\":\"1.3.0\""))

        // (1) Cold start without key: active not activated, disk original JSON NOT overwritten with null active.
        val prefsMap2 = mutableMapOf("state_json" to savedJson)
        val m2 = GlassResourceManager(
            sdkVersion = "0.15.16",
            initialPersistedStateJson = savedJson,
            persistence = { prefsMap2["state_json"] = it },
            persistedStateReader = { prefsMap2["state_json"] },
        )
        assertNull(m2.activeBundle)
        assertEquals("highWater restored", "1.3.0", m2.highWater)
        assertEquals("disk persisted JSON must keep original active bundle", savedJson, prefsMap2["state_json"])
        assertTrue(prefsMap2["state_json"]!!.contains("\"version\":\"1.3.0\""))

        // (2a) User disables consent before key arrives -> deferred restore never promotes consent or active.
        m2.updateConsent(GlassResourceConsent.Disabled)
        assertTrue(m2.addTrustedEd25519Key("prod-2026", pub))
        assertNull(m2.activeBundle)
        assertEquals(GlassResourceConsent.Disabled, m2.consent)
        assertEquals("1.3.0", m2.highWater)

        // (2b) User sets NotifyOnly + Beta channel before key arrives -> deferred never overwrites consent/channel.
        val prefsMap2b = mutableMapOf("state_json" to savedJson)
        val m2b = GlassResourceManager(
            sdkVersion = "0.15.16",
            initialPersistedStateJson = savedJson,
            persistence = { prefsMap2b["state_json"] = it },
            persistedStateReader = { prefsMap2b["state_json"] },
        )
        m2b.updateConsent(GlassResourceConsent.NotifyOnly)
        m2b.updateChannel(GlassRolloutChannel.Beta)
        m2b.addTrustedEd25519Key("prod-2026", pub)
        assertNull(m2b.activeBundle)
        assertEquals(GlassResourceConsent.NotifyOnly, m2b.consent)
        assertEquals(GlassRolloutChannel.Beta, m2b.channel)
        assertEquals("1.3.0", m2b.highWater)

        // Also: importStateJSON on a Disabled manager NEVER promotes consent to non-Disabled.
        val disabledMgr = GlassResourceManager(initialConsent = GlassResourceConsent.Disabled)
        assertTrue(disabledMgr.importStateJSON(savedJson))
        assertEquals(GlassResourceConsent.Disabled, disabledMgr.consent)
        assertNull(disabledMgr.activeBundle)

        // (3) User did NOT change consent: registering correct key restores verified active/previous and persists.
        val prefsMap3 = mutableMapOf("state_json" to savedJson)
        val m3 = GlassResourceManager(
            sdkVersion = "0.15.16",
            initialPersistedStateJson = savedJson,
            persistence = { prefsMap3["state_json"] = it },
            persistedStateReader = { prefsMap3["state_json"] },
        )
        assertNull(m3.activeBundle)
        assertEquals(savedJson, prefsMap3["state_json"])
        m3.addTrustedEd25519Key("prod-2026", pub)
        assertEquals("1.3.0", m3.activeVersion)
        assertEquals("1.2.0", m3.previousBundleVersion)
        assertEquals(GlassResourceConsent.AutoApplyCompatible, m3.consent)
        assertEquals(GlassRolloutChannel.Stable, m3.channel)
        val persistedAfter = MiniJsonParser(prefsMap3["state_json"]!!).parseRoot() as Map<String, Any?>
        assertNotNull(persistedAfter["active"])
        assertEquals("1.3.0", m3.highWater)

        // Monotonic highWater / lastPublished and quarantine union on explicit import.
        val snapLowHw = """{"consent":"auto_apply_compatible","channel":"stable","high_water_version":"0.9.0","last_published_at_epoch_s":10,"quarantined_versions":[["other-id","9.9.9"]],"active":null,"previous":null}"""
        m3.quarantinedVersionKeys // touch
        assertTrue(m3.importStateJSONVerified(snapLowHw, verifyBundles = false))
        assertEquals("1.3.0", m3.highWater)
        assertEquals(GlassResourceConsent.AutoApplyCompatible, m3.consent) // running manager keeps current consent/channel
        assertTrue("other-id@9.9.9" in m3.quarantinedVersionsSnapshot())
    }

    @Test
    fun immediateFailureRollbackAndConfirmResetsFailureCounter() {
        val golden = goldenManifestSpec()
        val key = goldenPrivateKey(golden)
        val pub = golden["public_key_hex"] as String
        val now = System.currentTimeMillis() / 1000L
        val b1 = signedBundle(key, version = "1.1.0", publishedAt = now - 10)
        val b2 = signedBundle(key, version = "1.2.0", publishedAt = now)
        val mgr = GlassResourceManager(
            sdkVersion = "0.15.16",
            initialConsent = GlassResourceConsent.AutoApplyCompatible,
        )
        mgr.addTrustedEd25519Key("prod-2026", pub)
        assertTrue(mgr.activateBundle(b1, nowEpochSeconds = now).ok)
        assertTrue(mgr.activateBundle(b2, nowEpochSeconds = now).ok)
        assertEquals("1.1.0", mgr.previousBundleVersion)

        // confirmActiveBundle resets consecutive failure count to 0.
        assertFalse(mgr.reportRenderFailure())
        mgr.confirmActiveBundle()
        assertFalse(mgr.reportRenderFailure())
        assertFalse(mgr.reportRenderFailure()) // would be 3 and rollback if confirm did not reset
        assertEquals("1.2.0", mgr.activeVersion)
        mgr.failActiveBundleImmediate()
        assertEquals("1.1.0", mgr.activeVersion)
        assertNull(mgr.previousBundleVersion)
        assertFalse(mgr.circuitBreakerTripped)
        assertTrue("${b2.bundleId}@${b2.version}" in mgr.quarantinedVersionsSnapshot())

        // Second immediate failure with no previous falls back to embedded + trips circuit breaker.
        assertTrue(mgr.failActiveBundleImmediate())
        assertNull(mgr.activeBundle)
        assertTrue(mgr.circuitBreakerTripped)
        assertFalse(mgr.failActiveBundleImmediate())
    }

    @Test
    fun idempotentReactivationWithMixedCaseShaKeepsPreviousForRollback() {
        val golden = goldenManifestSpec()
        val key = goldenPrivateKey(golden)
        val pub = golden["public_key_hex"] as String
        val now = System.currentTimeMillis() / 1000L
        val v1 = signedBundle(key, version = "1.0.0", publishedAt = now - 10)
        val v2 = signedBundle(key, version = "1.1.0", publishedAt = now)
        val mgr = GlassResourceManager(
            sdkVersion = "0.15.16",
            initialConsent = GlassResourceConsent.AutoApplyCompatible,
        )
        mgr.addTrustedEd25519Key("prod-2026", pub)
        assertTrue(mgr.activateBundle(v1, nowEpochSeconds = now).ok)
        assertTrue(mgr.activateBundle(v2, nowEpochSeconds = now).ok)
        assertEquals("1.0.0", mgr.previousBundleVersion)

        // Re-activate v2 with uppercase sha256 hex and build-metadata version precedence equal.
        val v2UpperSha = v2.copy(sha256 = v2.sha256.uppercase())
        assertTrue(mgr.activateBundle(v2UpperSha, nowEpochSeconds = now).ok)
        assertEquals("1.0.0", mgr.previousBundleVersion)

        val rb = mgr.rollback()
        assertTrue(rb.rolledBack)
        assertEquals("1.0.0", mgr.activeVersion)

        // Quarantined identical sha must not be allowed through idempotent replay.
        val v3 = signedBundle(key, version = "1.2.0", publishedAt = now + 5)
        assertTrue(mgr.activateBundle(v3, nowEpochSeconds = now + 5).ok)
        assertTrue(mgr.failActiveBundleImmediate()) // quarantines 1.2.0 and rolls back to previous (1.0.0)
        assertEquals("1.0.0", mgr.activeVersion)
        assertEquals("bundle_quarantined", mgr.activateBundle(v3, nowEpochSeconds = now + 5).errorCode)
    }

    @Test
    fun manifestWatermarksReadOnlyAnd404DoesNotLockUpdates() = runBlocking {
        val golden = goldenManifestSpec()
        val key = goldenPrivateKey(golden)
        val pub = golden["public_key_hex"] as String
        val now = System.currentTimeMillis() / 1000L
        val keyId = "prod-2026"
        val bundle = signedBundle(key, keyId = keyId, version = "1.5.0", publishedAt = now)
        val bundleBytes = bundle.toJsonString().toByteArray(Charsets.UTF_8)
        val manifestUrl = "https://cdn.example.test/runtime/manifest.json"
        val bundleUrl = "https://cdn.example.test/runtime/b.json"
        val manifest = signedManifest(key, keyId, bundle, bundleBytes, "b.json", now, now)

        val responses = mutableMapOf<String, ByteArray?>(
            manifestUrl to manifest.toJsonString().toByteArray(Charsets.UTF_8),
            bundleUrl to bundleBytes,
        )
        val mgr = GlassResourceManager(
            sdkVersion = "0.15.16",
            initialConsent = GlassResourceConsent.AutoApplyCompatible,
            installId = "wm-test",
            downloader = { url -> responses[url] },
        )
        mgr.addTrustedEd25519Key(keyId, pub)
        assertTrue(mgr.checkForUpdates(manifestUrl))
        assertEquals("1.5.0", mgr.activeVersion)
        assertEquals(now, mgr.lastManifestGeneratedAtEpochS)

        // Pure read-only check: manifest published_at older than bundle lastPublished must NOT fail cross-domain.
        val nextBundle = signedBundle(key, keyId = keyId, version = "1.6.0", publishedAt = now + 5)
        val nextBytes = nextBundle.toJsonString().toByteArray(Charsets.UTF_8)
        val olderPublishedManifest = signedManifest(key, keyId, nextBundle, nextBytes, "b-next.json", now + 10, now - 100)
        assertNull(mgr.validateManifest(olderPublishedManifest, nowEpochSeconds = now + 20))
        assertEquals(now, mgr.lastManifestGeneratedAtEpochS)

        val rollbackManifest = signedManifest(key, keyId, nextBundle, nextBytes, "b-next.json", now + 11, now, version = "1.4.0")
        assertEquals("manifest_rollback", mgr.validateManifest(rollbackManifest, nowEpochSeconds = now + 20))

        val replaySha = "11".repeat(32)
        val hwReplay = signedManifest(key, keyId, nextBundle, nextBytes, "b-next.json", now + 12, now, version = "1.5.0")
            .copy(bundleSha256 = replaySha)
            .let { m -> m.copy(signature = edSign(key, m.canonicalPayload())) }
        assertEquals("version_replay", mgr.validateManifest(hwReplay, nowEpochSeconds = now + 20))

        val metaSame = signedManifest(key, keyId, nextBundle, nextBytes, "b-meta.json", now + 13, now, version = "1.5.0+meta")
            .copy(bundleSha256 = bundle.sha256.uppercase())
            .let { m -> m.copy(signature = edSign(key, m.canonicalPayload())) }
        assertNull(mgr.validateManifest(metaSame, nowEpochSeconds = now + 20))

        val staleGen = signedManifest(key, keyId, nextBundle, nextBytes, "b-next.json", now - 1, now, version = "1.6.1")
        assertEquals("manifest_stale_generated_at", mgr.validateManifest(staleGen, nowEpochSeconds = now + 20))
        val sameGenOtherSha = signedManifest(key, keyId, nextBundle, nextBytes, "b-next.json", now, now, version = "1.6.2")
            .copy(bundleSha256 = replaySha)
            .let { m -> m.copy(signature = edSign(key, m.canonicalPayload())) }
        // Same-second generated_at with a higher version (1.6.2) passes freshness; only `< last` is stale.
        assertNull(mgr.validateManifest(sameGenOtherSha, nowEpochSeconds = now + 20))

        // 404 on bundle download of high generated_at manifest must NOT advance lastManifestGeneratedAtEpochS.
        val highBundle = signedBundle(key, keyId = keyId, version = "1.7.0", publishedAt = now + 100)
        val highBytes = highBundle.toJsonString().toByteArray(Charsets.UTF_8)
        val highManifest = signedManifest(key, keyId, highBundle, highBytes, "high404.json", now + 500, now + 100)
        responses[manifestUrl] = highManifest.toJsonString().toByteArray(Charsets.UTF_8)
        responses["https://cdn.example.test/runtime/high404.json"] = null
        assertFalse(mgr.checkForUpdates(manifestUrl))
        assertEquals("404 must not advance generated_at watermark", now, mgr.lastManifestGeneratedAtEpochS)

        // Next smaller generated_at legal update must still activate normally.
        val goodBundle = signedBundle(key, keyId = keyId, version = "1.7.1", publishedAt = now + 120)
        val goodBytes = goodBundle.toJsonString().toByteArray(Charsets.UTF_8)
        val goodManifest = signedManifest(key, keyId, goodBundle, goodBytes, "good.json", now + 50, now + 120)
        responses[manifestUrl] = goodManifest.toJsonString().toByteArray(Charsets.UTF_8)
        responses["https://cdn.example.test/runtime/good.json"] = goodBytes
        assertTrue(mgr.checkForUpdates(manifestUrl))
        assertEquals("1.7.1", mgr.activeVersion)
        assertEquals(now + 50, mgr.lastManifestGeneratedAtEpochS)

        // NotifyOnly parking also must NOT advance lastManifestGeneratedAtEpochS.
        val notifyResponses = mutableMapOf<String, ByteArray?>()
        val notifyMgr = GlassResourceManager(
            sdkVersion = "0.15.16",
            initialConsent = GlassResourceConsent.NotifyOnly,
            installId = "notify-wm",
            downloader = { url -> notifyResponses[url] },
        )
        notifyMgr.addTrustedEd25519Key(keyId, pub)
        val notifyManifest = signedManifest(key, keyId, bundle, bundleBytes, "b.json", now + 900, now)
        notifyResponses[manifestUrl] = notifyManifest.toJsonString().toByteArray(Charsets.UTF_8)
        assertTrue(notifyMgr.checkForUpdates(manifestUrl))
        assertEquals(0L, notifyMgr.lastManifestGeneratedAtEpochS)
    }

    @Test
    fun persistedRestoreSkipsChannelMismatchAndQuarantined() {
        val golden = goldenManifestSpec()
        val key = goldenPrivateKey(golden)
        val pub = golden["public_key_hex"] as String
        val now = System.currentTimeMillis() / 1000L
        val stableBundle = signedBundle(key, version = "1.3.0", publishedAt = now - 10, channel = GlassRolloutChannel.Stable)
        val betaBundle = signedBundle(key, version = "1.4.0", publishedAt = now, channel = GlassRolloutChannel.Beta)
        val mgr = GlassResourceManager(
            sdkVersion = "0.15.16",
            initialConsent = GlassResourceConsent.AutoApplyCompatible,
            initialChannel = GlassRolloutChannel.Stable,
        )
        mgr.addTrustedEd25519Key("prod-2026", pub)
        assertTrue(mgr.activateBundle(stableBundle, nowEpochSeconds = now - 10).ok)
        // Running manager (already has active) importing snapshot with beta active bundle: keeps channel Stable,
        // skips beta bundle whose b.channel != Stable, but keeps metadata.
        val raw = """{"consent":"auto_apply_compatible","channel":"beta","high_water_version":"1.4.0","last_published_at_epoch_s":0,"quarantined_versions":[],"active":${betaBundle.toJsonString()},"previous":null}"""
        assertTrue(mgr.importStateJSONVerified(raw, verifyBundles = true, nowEpochSeconds = now))
        assertEquals(GlassRolloutChannel.Stable, mgr.channel)
        assertNull(mgr.activeBundle)
        assertEquals("1.4.0", mgr.highWater)
    }

    @Test
    fun toolbarPartitionAndBottomSafePaddingPureContracts() {
        val mixed = listOf(
            GlassToolbarAction("pin", "固定", {}, priority = GlassToolbarPriority.Low, pinned = true),
            GlassToolbarAction("save", "保存并同步云端数据", {}, priority = GlassToolbarPriority.High),
            GlassToolbarAction("auto1", "分享链接", {}, priority = GlassToolbarPriority.Automatic),
            GlassToolbarAction("auto2", "刷新列表", {}, priority = GlassToolbarPriority.Automatic),
            GlassToolbarAction("low1", "导出详细报表", {}, priority = GlassToolbarPriority.Low),
        )
        for (budget in listOf(240f, 200f, 400f)) {
            val (vis, over) = partitionGlassToolbarActions(mixed, budget)
            assertTrue("pinned kept at $budget", vis.any { it.id == "pin" })
            assertTrue("High kept at $budget", vis.any { it.id == "save" })
            assertTrue(over.none { it.pinned || it.priority == GlassToolbarPriority.High })
            assertTrue(over.all { it.priority == GlassToolbarPriority.Low || it.priority == GlassToolbarPriority.Automatic })
        }

        val manyLow = listOf(
            GlassToolbarAction("pin", "Pin", {}, priority = GlassToolbarPriority.High),
            GlassToolbarAction("a", "Alpha", {}, priority = GlassToolbarPriority.Automatic),
            GlassToolbarAction("b", "Beta", {}, priority = GlassToolbarPriority.Automatic),
            GlassToolbarAction("c", "Gamma", {}, priority = GlassToolbarPriority.Low),
            GlassToolbarAction("d", "Delta", {}, priority = GlassToolbarPriority.Low),
            GlassToolbarAction("e", "Epsilon", {}, priority = GlassToolbarPriority.Low),
        )
        for (budget in listOf(200f, 240f, 320f, 400f)) {
            val (vis, over) = partitionGlassToolbarActions(manyLow, budget)
            if (over.isNotEmpty()) {
                val inlineEst = vis.sumOf { estimateGlassToolbarActionWidthDp(it).toDouble() }.toFloat()
                assertTrue(
                    "inline ($inlineEst) + More ($GLASS_TOOLBAR_MORE_WIDTH_DP) <= $budget",
                    inlineEst + GLASS_TOOLBAR_MORE_WIDTH_DP <= budget + 6f,
                )
            } else {
                assertEquals(manyLow.size, vis.size)
            }
        }

        val longCjk = GlassToolbarAction("cjk", "这是一个超长的中文按钮标签用来测试估算宽度问题", {})
        assertTrue(estimateGlassToolbarActionWidthDp(longCjk) >= longCjk.label.length * 13f)

        // Bottom safe area: navBottom counted exactly once.
        val navBottom = 48.dp
        val barHeight = 64.dp
        val innerPad = navBottom + 14.dp
        val totalMeasured = barHeight + innerPad
        val safeBottom = computeGlassBottomSafePadding(totalMeasured, navBottom, innerPad)
        assertEquals(navBottom + barHeight + 24.dp, safeBottom)
        assertEquals(safeBottom, computeGlassBottomSafePadding(barHeight, navBottom, 0.dp))
        assertTrue(safeBottom < navBottom * 2 + barHeight + 10.dp)
    }
}
