package com.glassdesign.ffi

import com.glassdesign.ffi.verifyEd25519Raw as verifyRustEd25519Raw

/**
 * Idiomatic Kotlin facade over the UniFFI-generated Rust `glass_ffi` bindings (`com.glassdesign.ffi.*`).
 *
 * On Android devices, all token derivation, optical presets, SDF physics, color math,
 * calendar arithmetic, selection state machines, overlay stack arbitration, and SVG icon lookups
 * delegate directly to the native Rust `libglass_ffi.so` library via JNA.
 *
 * When running in environments without the native binary (e.g., Android Studio Compose Previews
 * or host JVM unit tests where `glass_ffi` is absent from `java.library.path`), [isNativeAvailable]
 * evaluates to `false` and deterministic Kotlin parity fallbacks in [GlassFallbackCore] are used
 * so previews and tests remain functional.
 */
// Kept against R8 shrinking/obfuscation via :glass-core-ffi `consumer-rules.pro` (`-keep class com.glassdesign.ffi.**`).
object GlassCoreBridge {

    /**
     * True when the UniFFI JNA binding can load and talk to native `libglass_ffi`/`glass_ffi.dll`.
     * UniFFI's own JNA loader resolves `jna.library.path` (as well as system `java.library.path`),
     * which works both on Android (`libglass_ffi.so` via jniLibs) and on host JVM unit tests when
     * `GLASS_FFI_LIBRARY_DIR` (wired to `jna.library.path` in Gradle test tasks) is provided.
     */
    val isNativeAvailable: Boolean by lazy {
        runCatching {
            designSystemVersion().isNotEmpty()
        }.getOrDefault(false)
    }

    private inline fun <T> withRustOrFallback(rustCall: () -> T, fallback: () -> T): T {
        return if (isNativeAvailable) {
            runCatching(rustCall).getOrElse { fallback() }
        } else {
            fallback()
        }
    }

    fun version(): String = withRustOrFallback(
        rustCall = { designSystemVersion() },
        fallback = { "0.15.0" },
    )

    fun defaultOverscanRows(): Int = withRustOrFallback(
        rustCall = { defaultOverscan().toInt() },
        fallback = { 6 },
    )

    fun colorTokens(isDark: Boolean): FfiColorTokens = withRustOrFallback(
        rustCall = { colorTokensForAppearance(isDark) },
        fallback = { GlassFallbackCore.colorTokens(isDark) },
    )

    fun accentPresetsList(): List<FfiSwatchPreset> = withRustOrFallback(
        rustCall = { accentPresets() },
        fallback = { GlassFallbackCore.accentPresets },
    )

    fun deriveAccentPalette(hex: String, isDark: Boolean): FfiAccentPalette = withRustOrFallback(
        rustCall = { deriveAccentPaletteForHex(hex, isDark) },
        fallback = { GlassFallbackCore.deriveAccentPalette(hex, isDark) },
    )

    fun spacing(): FfiSpacingTokens = withRustOrFallback(
        rustCall = { spacingTokens() },
        fallback = { GlassFallbackCore.spacing },
    )

    fun radii(smooth: Boolean = true): FfiRadiusScale = withRustOrFallback(
        rustCall = { radiusScale(smooth) },
        fallback = { GlassFallbackCore.radiusScale(smooth) },
    )

    fun typography(): FfiTypographyTokens = withRustOrFallback(
        rustCall = { typographyTokens() },
        fallback = { GlassFallbackCore.typography },
    )

    fun metrics(): FfiMetricsTokens = withRustOrFallback(
        rustCall = { metricsTokens() },
        fallback = { GlassFallbackCore.metrics },
    )

    fun motion(): FfiMotionTokens = withRustOrFallback(
        rustCall = { motionTokens() },
        fallback = { GlassFallbackCore.motion },
    )

    fun cycleThemeMode(mode: FfiThemeMode): FfiThemeMode = withRustOrFallback(
        rustCall = { nextThemeMode(mode) },
        fallback = {
            when (mode) {
                FfiThemeMode.LIGHT -> FfiThemeMode.DARK
                FfiThemeMode.DARK -> FfiThemeMode.SYSTEM
                FfiThemeMode.SYSTEM -> FfiThemeMode.LIGHT
            }
        },
    )

    fun parseGlassEffects(raw: String): FfiGlassEffects? = withRustOrFallback(
        rustCall = { glassEffectsFromStr(raw) },
        fallback = {
            when (raw.lowercase()) {
                "auto" -> FfiGlassEffects.AUTO
                "blur" -> FfiGlassEffects.BLUR
                "solid" -> FfiGlassEffects.SOLID
                else -> null
            }
        },
    )

    fun formatGlassEffects(effects: FfiGlassEffects): String = withRustOrFallback(
        rustCall = { glassEffectsAsStr(effects) },
        fallback = {
            when (effects) {
                FfiGlassEffects.AUTO -> "auto"
                FfiGlassEffects.BLUR -> "blur"
                FfiGlassEffects.SOLID -> "solid"
            }
        },
    )

    fun opticsForSurface(surface: FfiSurfaceKind): FfiGlassOptics = withRustOrFallback(
        rustCall = { surfaceOptics(surface) },
        fallback = { GlassFallbackCore.surfaceOptics(surface) },
    )

    fun normalizeOptics(optics: FfiGlassOptics): FfiGlassOptics = withRustOrFallback(
        rustCall = { normalizeGlassOptics(optics) },
        fallback = { GlassFallbackCore.normalizeOptics(optics) },
    )

    fun tierForSurface(surface: FfiSurfaceKind): FfiGlassTierSpec = withRustOrFallback(
        rustCall = { surfaceTier(surface) },
        fallback = { GlassFallbackCore.surfaceTier(surface) },
    )

    fun computeTierBlur(tier: FfiGlassTierSpec, intensity: Double, blurK: Double): Double =
        withRustOrFallback(
            rustCall = { tierBlur(tier, intensity, blurK) },
            fallback = { GlassFallbackCore.tierBlur(tier, intensity, blurK) },
        )

    fun computeTierAlpha(tier: FfiGlassTierSpec, isDark: Boolean, intensity: Double): Double =
        withRustOrFallback(
            rustCall = { tierAlpha(tier, isDark, intensity) },
            fallback = { GlassFallbackCore.tierAlpha(tier, isDark, intensity) },
        )

    fun computeDisplacementScale(optics: FfiGlassOptics): Double = withRustOrFallback(
        rustCall = { displacementScale(optics) },
        fallback = { if (optics.amount > 0.0 && optics.band > 0.0) 2.0 * optics.amount else 0.0 },
    )

    fun displacementMap(
        width: Double,
        height: Double,
        radius: Double,
        optics: FfiGlassOptics,
        mapW: Int,
        mapH: Int,
    ): ByteArray = withRustOrFallback(
        rustCall = {
            computeDisplacementMap(
                width,
                height,
                radius,
                optics,
                mapW.coerceAtLeast(1).toUInt(),
                mapH.coerceAtLeast(1).toUInt(),
            )
        },
        fallback = {
            val w = mapW.coerceAtLeast(1)
            val h = mapH.coerceAtLeast(1)
            ByteArray(w * h * 4) { idx -> if (idx % 4 < 2) 128.toByte() else 255.toByte() }
        },
    )

    fun parseHexColor(text: String): FfiRgba? = withRustOrFallback(
        rustCall = { parseHexRgba(text) },
        fallback = { GlassFallbackCore.parseHex(text) },
    )

    fun normalizeHex(text: String): String = withRustOrFallback(
        rustCall = { normalizeHexColor(text) },
        fallback = { GlassFallbackCore.colorFromHex(text)?.hex ?: text.trim() },
    )

    fun colorResultFromHex(text: String): FfiColorResult? = withRustOrFallback(
        rustCall = { colorFromHex(text) },
        fallback = { GlassFallbackCore.colorFromHex(text) },
    )

    fun colorResultFromHsv(h: Double, s: Double, v: Double, a: Double = 1.0): FfiColorResult =
        withRustOrFallback(
            rustCall = { colorFromHsv(h, s, v, a) },
            fallback = { GlassFallbackCore.colorFromHsv(h, s, v, a) },
        )

    fun colorResultFromRgba(
        r: Int,
        g: Int,
        b: Int,
        a: Double = 1.0,
        prevHue: Double? = null,
    ): FfiColorResult = withRustOrFallback(
        rustCall = {
            colorFromRgba(
                r.coerceIn(0, 255).toUByte(),
                g.coerceIn(0, 255).toUByte(),
                b.coerceIn(0, 255).toUByte(),
                a,
                prevHue,
            )
        },
        fallback = { GlassFallbackCore.colorFromRgba(r, g, b, a, prevHue) },
    )

    fun strings(locale: FfiLocale): FfiStrings = withRustOrFallback(
        rustCall = { localizedStrings(locale) },
        fallback = { GlassFallbackCore.strings(locale) },
    )

    fun fill(template: String, vararg pairs: Pair<String, String>): String = withRustOrFallback(
        rustCall = {
            fillTemplate(
                template,
                pairs.map { it.first },
                pairs.map { it.second },
            )
        },
        fallback = {
            var out = template
            for ((k, v) in pairs) {
                out = out.replace("{$k}", v)
            }
            out
        },
    )

    fun iconCount(): Int = withRustOrFallback(
        rustCall = { builtinIconCount().toInt() },
        fallback = { GlassFallbackCore.builtinIcons.size },
    )

    fun iconPath(key: String): String? = withRustOrFallback(
        rustCall = { iconSvgPath(key) },
        fallback = { GlassFallbackCore.iconPath(key) },
    )

    fun allBuiltinIconKeys(): List<String> = withRustOrFallback(
        rustCall = { builtinIconKeys() },
        fallback = { GlassFallbackCore.builtinIcons.keys.toList() },
    )

    fun allMediaIconKeys(): List<String> = withRustOrFallback(
        rustCall = { mediaIconKeys() },
        fallback = { GlassFallbackCore.mediaIcons.keys.toList() },
    )

    fun clickSelection(
        mode: FfiSelectionMode,
        selected: List<String>,
        anchor: String?,
        id: String,
        order: List<String>,
        toggle: Boolean = false,
        range: Boolean = false,
    ): FfiSelectionResult = withRustOrFallback(
        rustCall = { selectionClick(mode, selected, anchor, id, order, toggle, range) },
        fallback = { GlassFallbackCore.selectionClick(mode, selected, anchor, id, order, toggle, range) },
    )

    fun selectAllSelection(order: List<String>, anchor: String?): FfiSelectionResult =
        withRustOrFallback(
            rustCall = { selectionSelectAll(order, anchor) },
            fallback = {
                FfiSelectionResult(
                    selected = order,
                    anchor = anchor ?: order.firstOrNull(),
                    changed = order.isNotEmpty(),
                )
            },
        )

    fun initials(name: String): String = withRustOrFallback(
        rustCall = { computeInitials(name) },
        fallback = { GlassFallbackCore.initials(name) },
    )

    fun formatBytes(bytes: Double): String = withRustOrFallback(
        rustCall = { formatByteSize(bytes) },
        fallback = { GlassFallbackCore.formatBytes(bytes) },
    )

    fun matchesAccept(name: String, mime: String, tokens: List<String>): Boolean =
        withRustOrFallback(
            rustCall = { fileMatchesAccept(name, mime, tokens) },
            fallback = { GlassFallbackCore.matchesAccept(name, mime, tokens) },
        )

    fun quantize(value: Double, min: Double, max: Double, step: Double): Double =
        withRustOrFallback(
            rustCall = { quantizeValue(value, min, max, step) },
            fallback = { GlassFallbackCore.quantize(value, min, max, step) },
        )

    fun normalizeRange(a: Double, b: Double, min: Double, max: Double, step: Double): FfiRangePair =
        withRustOrFallback(
            rustCall = { normalizeRangeValues(a, b, min, max, step) },
            fallback = {
                val qa = GlassFallbackCore.quantize(a, min, max, step)
                val qb = GlassFallbackCore.quantize(b, min, max, step)
                if (qa <= qb) FfiRangePair(qa, qb) else FfiRangePair(qb, qa)
            },
        )

    fun sliderRefraction(progress: Double): Double = withRustOrFallback(
        rustCall = { sliderRefractionFactor(progress) },
        fallback = {
            val p = progress.coerceIn(0.0, 1.0)
            minOf(p * 12.0, (1.0 - p) * 12.0, 1.0)
        },
    )

    fun splitTokens(raw: String): List<String> = withRustOrFallback(
        rustCall = { splitInputTokens(raw) },
        fallback = { GlassFallbackCore.splitTokens(raw) },
    )

    fun mergeTokens(existing: List<String>, raw: String, max: Int): List<String> =
        withRustOrFallback(
            rustCall = { mergeInputTokens(existing, raw, max.coerceAtLeast(0).toUInt()) },
            fallback = { GlassFallbackCore.mergeTokens(existing, raw, max) },
        )

    fun calendarGrid(year: Int, month: Int): List<FfiCalendarCell> = withRustOrFallback(
        rustCall = { buildCalendarGrid42(year, month.coerceIn(1, 12).toUInt()) },
        fallback = { GlassFallbackCore.calendarGrid42(year, month) },
    )

    fun addMonths(date: FfiDate, delta: Int): FfiDate = withRustOrFallback(
        rustCall = { addCalendarMonths(date, delta) },
        fallback = { GlassFallbackCore.addMonths(date, delta) },
    )

    fun parseDate(raw: String): FfiDate? = withRustOrFallback(
        rustCall = { parseDateYmd(raw) },
        fallback = { GlassFallbackCore.parseDate(raw) },
    )

    fun formatDate(date: FfiDate): String = withRustOrFallback(
        rustCall = { formatDateYmd(date) },
        fallback = { "%04d-%02d-%02d".format(date.year, date.month.toInt(), date.day.toInt()) },
    )

    fun orderDates(a: FfiDate, b: FfiDate): FfiDatePair = withRustOrFallback(
        rustCall = { orderDatePair(a, b) },
        fallback = { GlassFallbackCore.orderPair(a, b) },
    )

    fun parseTime(raw: String): Int? = withRustOrFallback(
        rustCall = { parseTimeSeconds(raw)?.toInt() },
        fallback = { GlassFallbackCore.parseTime(raw) },
    )

    fun formatTime(seconds: Int, showSeconds: Boolean): String = withRustOrFallback(
        rustCall = { formatTimeSeconds(seconds.coerceAtLeast(0).toUInt(), showSeconds) },
        fallback = { GlassFallbackCore.formatTime(seconds, showSeconds) },
    )

    fun snapTime(seconds: Int, stepSecs: Int): Int = withRustOrFallback(
        rustCall = { snapTimeSeconds(seconds.coerceAtLeast(0).toUInt(), stepSecs.coerceAtLeast(1).toUInt()).toInt() },
        fallback = {
            val step = if (stepSecs <= 0 || stepSecs > 60) 60 else stepSecs
            val s = seconds % 60
            (seconds - s) + (s / step) * step
        },
    )

    fun crossesMidnight(start: String, end: String): Boolean = withRustOrFallback(
        rustCall = { timeCrossesMidnight(start, end) },
        fallback = {
            val a = GlassFallbackCore.parseTime(start)
            val b = GlassFallbackCore.parseTime(end)
            a != null && b != null && a > b
        },
    )

    fun nextTableSort(current: FfiSortSpec?, key: String, server: Boolean): FfiSortSpec? =
        withRustOrFallback(
            rustCall = { cycleTableSort(current, key, server) },
            fallback = { GlassFallbackCore.cycleSort(current, key, server) },
        )

    fun sortTableRowIndices(
        rows: List<FfiDataRow>,
        colKeys: List<String>,
        spec: FfiSortSpec?,
    ): List<Int> = withRustOrFallback(
        rustCall = { sortedTableRowIndices(rows, colKeys, spec).map { it.toInt() } },
        fallback = { GlassFallbackCore.sortedRowIndices(rows, colKeys, spec) },
    )

    fun flattenTree(
        nodes: List<FfiTreeInputNode>,
        expandedIds: List<String>,
        loadingLabel: String,
    ): List<FfiFlatTreeRow> = withRustOrFallback(
        rustCall = { flattenTreeNodes(nodes, expandedIds, loadingLabel) },
        fallback = { GlassFallbackCore.flattenTree(nodes, expandedIds, loadingLabel) },
    )

    fun paginationPages(current: Int, total: Int): List<Int?> = withRustOrFallback(
        rustCall = {
            paginationWindowPages(
                current.coerceAtLeast(1).toUInt(),
                total.coerceAtLeast(1).toUInt(),
            ).map { it?.toInt() }
        },
        fallback = { GlassFallbackCore.windowPages(current, total) },
    )

    fun placeDropdown(
        anchor: FfiRect,
        panelNaturalW: Double,
        panelContentH: Double,
        viewport: FfiViewport,
        spec: FfiAnchorSpec? = null,
    ): FfiPlacement = withRustOrFallback(
        rustCall = {
            placeAnchoredRect(anchor, panelNaturalW, panelContentH, viewport, spec ?: defaultDropdownSpec())
        },
        fallback = {
            FfiPlacement(
                side = FfiSide.BELOW,
                left = anchor.left.coerceIn(8.0, (viewport.width - panelNaturalW - 8.0).coerceAtLeast(8.0)),
                top = (anchor.top + anchor.height + 6.0).coerceAtMost((viewport.height - 160.0).coerceAtLeast(8.0)),
                width = panelNaturalW,
                maxHeight = 360.0,
            )
        },
    )

    fun placePopover(
        anchor: FfiRect,
        panelNaturalW: Double,
        panelContentH: Double,
        viewport: FfiViewport,
        placement: FfiPopoverPlacement,
    ): FfiPlacement = withRustOrFallback(
        rustCall = {
            val spec = FfiAnchorSpec(
                gap = 6.0,
                matchWidth = false,
                margin = 8.0,
                maxHeight = 420.0,
                minWidth = 0.0,
                scroll = false,
                flip = true,
            )
            placePopoverRect(anchor, panelNaturalW, panelContentH, viewport, spec, placement)
        },
        fallback = {
            FfiPlacement(
                side = FfiSide.BELOW,
                left = anchor.left.coerceIn(8.0, (viewport.width - panelNaturalW - 8.0).coerceAtLeast(8.0)),
                top = (anchor.top + anchor.height + 6.0).coerceAtMost((viewport.height - 160.0).coerceAtLeast(8.0)),
                width = panelNaturalW,
                maxHeight = 420.0,
            )
        },
    )

    fun cyclePlayMode(mode: FfiPlayMode): FfiPlayMode = withRustOrFallback(
        rustCall = { nextPlayMode(mode) },
        fallback = {
            when (mode) {
                FfiPlayMode.SEQUENTIAL -> FfiPlayMode.LOOP_LIST
                FfiPlayMode.LOOP_LIST -> FfiPlayMode.LOOP_ONE
                FfiPlayMode.LOOP_ONE -> FfiPlayMode.SHUFFLE
                FfiPlayMode.SHUFFLE -> FfiPlayMode.SEQUENTIAL
            }
        },
    )

    fun playModeIcon(mode: FfiPlayMode): String = withRustOrFallback(
        rustCall = { playModeIconKey(mode) },
        fallback = {
            when (mode) {
                FfiPlayMode.SEQUENTIAL -> "media-sequential"
                FfiPlayMode.LOOP_LIST -> "media-repeat"
                FfiPlayMode.LOOP_ONE -> "media-repeat-1"
                FfiPlayMode.SHUFFLE -> "shuffle"
            }
        },
    )

    fun formatDuration(ms: Long): String = withRustOrFallback(
        rustCall = { formatMediaDurationMs(ms.coerceAtLeast(0L).toULong()) },
        fallback = { GlassFallbackCore.formatDuration(ms) },
    )

    fun formatLyricTimestamp(ms: Long): String = withRustOrFallback(
        rustCall = { formatMediaLyricTimestamp(ms.coerceAtLeast(0L).toULong()) },
        fallback = {
            val totalSecs = ms.coerceAtLeast(0L) / 1000L
            "%02d:%02d".format(totalSecs / 60L, totalSecs % 60L)
        },
    )

    fun lyricLineState(idx: Int, active: Int?): FfiLyricLineState = withRustOrFallback(
        rustCall = { computeLyricLineState(idx.coerceAtLeast(0).toUInt(), active?.coerceAtLeast(0)?.toUInt()) },
        fallback = {
            when {
                active != null && idx == active -> FfiLyricLineState.ACTIVE
                active != null && idx < active -> FfiLyricLineState.PAST
                else -> FfiLyricLineState.FUTURE
            }
        },
    )

    fun normalizeSpectrum(value: Float, active: Boolean): Float = withRustOrFallback(
        rustCall = { normalizeSpectrumBar(value, active) },
        fallback = { if (!active || !value.isFinite()) 0.06f else value.coerceIn(0.06f, 1.0f) },
    )

    fun normalizeTabs(tabs: List<FfiDocumentTab>): List<FfiDocumentTab> = withRustOrFallback(
        rustCall = { normalizeDocumentTabs(tabs) },
        fallback = {
            val seen = HashSet<String>()
            val unique = tabs.filter { seen.add(it.id) }
            unique.filter { it.pinned } + unique.filterNot { it.pinned }
        },
    )

    fun nextTabIdAfterClose(tabs: List<FfiDocumentTab>, closingId: String): String? =
        withRustOrFallback(
            rustCall = { nextTabAfterClose(tabs, closingId) },
            fallback = {
                val idx = tabs.indexOfFirst { it.id == closingId }
                when {
                    idx < 0 -> null
                    idx + 1 < tabs.size -> tabs[idx + 1].id
                    idx > 0 -> tabs[idx - 1].id
                    else -> null
                }
            },
        )

    fun toolbarOverflowOrder(actionIds: List<String>, priority: List<String>): List<String> =
        withRustOrFallback(
            rustCall = { toolbarOverflowRemovalOrder(actionIds, priority) },
            fallback = {
                val out = mutableListOf<String>()
                for (id in priority) {
                    if (id in actionIds && id !in out) out.add(id)
                }
                for (id in actionIds.asReversed()) {
                    if (id !in out) out.add(id)
                }
                out
            },
        )

    fun mergeToolbarFields(
        defaults: List<FfiToolbarField>,
        savedIds: List<String>,
        savedVisible: List<Boolean>,
    ): List<FfiToolbarField> = withRustOrFallback(
        rustCall = { mergeToolbarCustomization(defaults, savedIds, savedVisible) },
        fallback = {
            val byId = defaults.associateBy { it.id }.toMutableMap()
            val merged = mutableListOf<FfiToolbarField>()
            savedIds.zip(savedVisible).forEach { (id, vis) ->
                val item = byId.remove(id) ?: return@forEach
                merged.add(if (item.locked) item.copy(visible = true) else item.copy(visible = vis))
            }
            defaults.forEach { d ->
                byId.remove(d.id)?.let { merged.add(if (it.locked) it.copy(visible = true) else it) }
            }
            merged
        },
    )

    fun waveWeights(count: Int, activeIdx: Int, trackHeight: Double): List<FfiWaveBarMetrics> =
        withRustOrFallback(
            rustCall = {
                computeSectionWaveWeights(
                    count.coerceAtLeast(0).toUInt(),
                    activeIdx.coerceAtLeast(0).toUInt(),
                    trackHeight,
                )
            },
            fallback = { GlassFallbackCore.waveWeights(count, activeIdx, trackHeight) },
        )

    fun createOverlayStack(): FfiOverlayStack? = runCatching {
        if (isNativeAvailable) FfiOverlayStack() else null
    }.getOrNull()

    fun createVarHeights(count: Int, estimatedHeight: Double): FfiVarHeights? = runCatching {
        if (isNativeAvailable) FfiVarHeights.uniform(count.coerceAtLeast(0).toUInt(), estimatedHeight) else null
    }.getOrNull()

    /**
     * Verifies an RFC 8032 Ed25519 signature via Rust `glass-core` UniFFI (critical fallback for
     * Android API 26–32 where JCA does not ship an Ed25519 provider). Fail-closed: any native error
     * or unavailable native library returns `false`.
     */
    fun verifyEd25519Raw(publicKeyHex: String, message: String, signatureHex: String): Boolean =
        runCatching {
            verifyRustEd25519Raw(publicKeyHex, message, signatureHex)
        }.getOrDefault(false)
}
