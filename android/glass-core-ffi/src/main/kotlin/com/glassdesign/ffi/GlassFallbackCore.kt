package com.glassdesign.ffi

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Pure-Kotlin parity implementation matching `crates/glass-core` for Compose Previews and
 * host JVM unit tests when the native `glass_ffi` shared library is not loaded.
 * On Android devices where `libglass_ffi.so` is bundled, [GlassCoreBridge] routes all calls
 * to the Rust UniFFI library.
 */
internal object GlassFallbackCore {

    val accentPresets: List<FfiSwatchPreset> = listOf(
        FfiSwatchPreset("blue", "Blue", "蓝色", "#0a84ff"),
        FfiSwatchPreset("purple", "Purple", "紫色", "#bf5af2"),
        FfiSwatchPreset("pink", "Pink", "粉色", "#ff375f"),
        FfiSwatchPreset("red", "Red", "红色", "#ff453a"),
        FfiSwatchPreset("orange", "Orange", "橙色", "#ff9f0a"),
        FfiSwatchPreset("yellow", "Yellow", "黄色", "#ffd60a"),
        FfiSwatchPreset("green", "Green", "绿色", "#30d158"),
        FfiSwatchPreset("graphite", "Graphite", "石墨", "#8e8e93"),
    )

    val spacing = FfiSpacingTokens(2.0, 4.0, 6.0, 8.0, 10.0, 12.0, 16.0, 20.0, 24.0, 32.0, 40.0)

    private val radiiSmooth = FfiRadiusScale(9.0, 13.0, 17.0, 22.0, 26.0, 22.0, 999.0, 1.15)
    private val radiiRound = FfiRadiusScale(6.0, 9.0, 12.0, 15.0, 18.0, 20.0, 999.0, 1.0)

    fun radiusScale(smooth: Boolean): FfiRadiusScale = if (smooth) radiiSmooth else radiiRound

    val typography = FfiTypographyTokens(
        fs11 = 11.0, fs12 = 12.0, fs13 = 13.0, fs15 = 15.0,
        fs17 = 17.0, fs22 = 22.0, fs28 = 28.0, fs34 = 34.0,
        lhTight = 1.15, lhSnug = 1.3, lhBase = 1.5,
        trackingDisplay = -0.022, trackingTitle = -0.014,
        trackingBody = -0.004, trackingCaption = 0.006, trackingSection = 0.02,
    )

    val metrics = FfiMetricsTokens(
        toolbarHeight = 52.0, capsuleHeight = 34.0,
        controlHeightSm = 24.0, controlHeightMd = 28.0, controlHeightLg = 32.0,
        rowHeight = 28.0, gridGap = 4.0,
        navWidth = 224.0, navWidthMin = 190.0, navWidthMax = 340.0,
        dockButtonSize = 40.0, dockGap = 4.0, dockPadding = 6.0, dockInset = 14.0,
        iconStrokeWidth = 1.8, iconViewbox = 24u, androidMinTouchTarget = 48.0,
    )

    val motion = FfiMotionTokens(
        dur1Ms = 120u, dur2Ms = 200u, dur3Ms = 320u,
        navDurMs = 380u, exitMs = 140u, toastStayMs = 3200u, toastExitMs = 180u,
        lyricSpringStiffness = 105.0, lyricSpringDamping = 20.8,
    )

    private fun rgba(r: Int, g: Int, b: Int, a: Double): FfiRgba {
        val alpha8 = (a.coerceIn(0.0, 1.0) * 255.0).roundToInt().toUInt()
        val u32 = (alpha8 shl 24) or (r.toUInt() shl 16) or (g.toUInt() shl 8) or b.toUInt()
        return FfiRgba(r.toUByte(), g.toUByte(), b.toUByte(), a, u32)
    }

    private val lightColors = FfiColorTokens(
        glassRgb = FfiRgb(242u, 245u, 252u),
        scrim = rgba(0, 0, 0, 0.34),
        surfaceWindow = rgba(255, 255, 255, 1.0),
        surfaceContent = rgba(255, 255, 255, 1.0),
        surfaceElevated = rgba(255, 255, 255, 1.0),
        surfaceSunken = rgba(237, 237, 241, 1.0),
        surfaceCard = rgba(245, 245, 247, 1.0),
        surfaceCardHover = rgba(238, 238, 242, 1.0),
        surfaceWell = rgba(120, 120, 128, 0.09),
        surfaceControl = rgba(120, 120, 128, 0.12),
        surfaceControlHover = rgba(120, 120, 128, 0.18),
        surfaceControlActive = rgba(120, 120, 128, 0.24),
        surfaceControlSolid = rgba(255, 255, 255, 1.0),
        surfaceSelection = rgba(0, 0, 0, 0.06),
        surfaceSelectionStrong = rgba(0, 0, 0, 0.09),
        surfaceHover = rgba(0, 0, 0, 0.04),
        surfaceNavSelected = rgba(0, 0, 0, 0.09),
        surfaceNavCard = rgba(0, 0, 0, 0.045),
        surfaceNavCardHover = rgba(0, 0, 0, 0.065),
        navRing = rgba(255, 255, 255, 0.82),
        textPrimary = rgba(29, 29, 31, 1.0),
        textSecondary = rgba(110, 110, 115, 1.0),
        textTertiary = rgba(142, 142, 147, 1.0),
        textQuaternary = rgba(174, 174, 178, 1.0),
        textOnAccent = rgba(255, 255, 255, 1.0),
        textGlass1 = rgba(29, 29, 31, 1.0),
        textGlass2 = rgba(69, 69, 74, 1.0),
        textGlass3 = rgba(85, 85, 90, 1.0),
        textGlass4 = rgba(106, 106, 112, 1.0),
        line = rgba(0, 0, 0, 0.08),
        lineSoft = rgba(0, 0, 0, 0.06),
        lineStrong = rgba(0, 0, 0, 0.14),
        lineHighlight = rgba(255, 255, 255, 0.55),
        accent = rgba(10, 132, 255, 1.0),
        accentHover = rgba(0, 113, 227, 1.0),
        accentSoft = rgba(10, 132, 255, 0.12),
        accentRing = rgba(10, 132, 255, 0.35),
        danger = rgba(255, 59, 48, 1.0),
        dangerSoft = rgba(255, 59, 48, 0.12),
        warning = rgba(255, 159, 10, 1.0),
        success = rgba(48, 209, 88, 1.0),
    )

    private val darkColors = FfiColorTokens(
        glassRgb = FfiRgb(34u, 38u, 48u),
        scrim = rgba(0, 0, 0, 0.52),
        surfaceWindow = rgba(28, 28, 30, 1.0),
        surfaceContent = rgba(30, 30, 32, 1.0),
        surfaceElevated = rgba(38, 38, 42, 1.0),
        surfaceSunken = rgba(22, 22, 24, 1.0),
        surfaceCard = rgba(38, 38, 42, 1.0),
        surfaceCardHover = rgba(46, 46, 51, 1.0),
        surfaceWell = rgba(255, 255, 255, 0.06),
        surfaceControl = rgba(255, 255, 255, 0.12),
        surfaceControlHover = rgba(255, 255, 255, 0.18),
        surfaceControlActive = rgba(255, 255, 255, 0.24),
        surfaceControlSolid = rgba(58, 58, 64, 1.0),
        surfaceSelection = rgba(255, 255, 255, 0.10),
        surfaceSelectionStrong = rgba(255, 255, 255, 0.14),
        surfaceHover = rgba(255, 255, 255, 0.06),
        surfaceNavSelected = rgba(255, 255, 255, 0.12),
        surfaceNavCard = rgba(255, 255, 255, 0.05),
        surfaceNavCardHover = rgba(255, 255, 255, 0.075),
        navRing = rgba(28, 28, 30, 0.78),
        textPrimary = rgba(245, 245, 247, 1.0),
        textSecondary = rgba(235, 235, 245, 0.62),
        textTertiary = rgba(235, 235, 245, 0.42),
        textQuaternary = rgba(235, 235, 245, 0.26),
        textOnAccent = rgba(255, 255, 255, 1.0),
        textGlass1 = rgba(247, 247, 249, 1.0),
        textGlass2 = rgba(240, 240, 246, 0.90),
        textGlass3 = rgba(240, 240, 246, 0.76),
        textGlass4 = rgba(240, 240, 246, 0.62),
        line = rgba(255, 255, 255, 0.10),
        lineSoft = rgba(255, 255, 255, 0.06),
        lineStrong = rgba(255, 255, 255, 0.18),
        lineHighlight = rgba(255, 255, 255, 0.14),
        accent = rgba(10, 132, 255, 1.0),
        accentHover = rgba(64, 156, 255, 1.0),
        accentSoft = rgba(10, 132, 255, 0.20),
        accentRing = rgba(10, 132, 255, 0.45),
        danger = rgba(255, 69, 58, 1.0),
        dangerSoft = rgba(255, 69, 58, 0.18),
        warning = rgba(255, 179, 64, 1.0),
        success = rgba(50, 215, 75, 1.0),
    )

    fun colorTokens(isDark: Boolean): FfiColorTokens = if (isDark) darkColors else lightColors

    fun parseHex(text: String): FfiRgba? {
        val trimmed = text.trim()
        if (!trimmed.startsWith("#")) return null
        val body = trimmed.substring(1)
        if (body.isEmpty() || !body.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
            return null
        }
        return when (body.length) {
            3 -> {
                val r = body[0].digitToInt(16) * 17
                val g = body[1].digitToInt(16) * 17
                val b = body[2].digitToInt(16) * 17
                rgba(r, g, b, 1.0)
            }
            4 -> {
                val r = body[0].digitToInt(16) * 17
                val g = body[1].digitToInt(16) * 17
                val b = body[2].digitToInt(16) * 17
                val a = body[3].digitToInt(16) / 15.0
                rgba(r, g, b, a)
            }
            6 -> {
                val r = body.substring(0, 2).toInt(16)
                val g = body.substring(2, 4).toInt(16)
                val b = body.substring(4, 6).toInt(16)
                rgba(r, g, b, 1.0)
            }
            8 -> {
                val r = body.substring(0, 2).toInt(16)
                val g = body.substring(2, 4).toInt(16)
                val b = body.substring(4, 6).toInt(16)
                val a = body.substring(6, 8).toInt(16) / 255.0
                rgba(r, g, b, a)
            }
            else -> null
        }
    }

    private fun mixRgb(r1: Int, g1: Int, b1: Int, r2: Int, g2: Int, b2: Int, t: Float): Triple<Int, Int, Int> {
        fun m(a: Int, b: Int) = (a + (b - a) * t).roundToInt().coerceIn(0, 255)
        return Triple(m(r1, r2), m(g1, g2), m(b1, b2))
    }

    private fun relativeLuminance(r: Int, g: Int, b: Int): Float {
        fun lin(v: Int): Float {
            val s = v / 255f
            return if (s <= 0.03928f) s / 12.92f else ((s + 0.055f) / 1.055f).pow(2.4f)
        }
        return 0.2126f * lin(r) + 0.7152f * lin(g) + 0.0722f * lin(b)
    }

    fun deriveAccentPalette(hex: String, isDark: Boolean): FfiAccentPalette {
        val parsed = parseHex(hex)
        val br = parsed?.r?.toInt() ?: 0x0a
        val bg = parsed?.g?.toInt() ?: 0x84
        val bb = parsed?.b?.toInt() ?: 0xff
        val (ar, ag, ab) = if (isDark) mixRgb(br, bg, bb, 255, 255, 255, 0.06f) else mixRgb(br, bg, bb, 0, 0, 0, 0.10f)
        val (hr, hg, hb) = if (isDark) mixRgb(br, bg, bb, 255, 255, 255, 0.16f) else mixRgb(br, bg, bb, 0, 0, 0, 0.22f)
        val ink = if (relativeLuminance(br, bg, bb) > 0.62f) {
            FfiRgb(0x1du, 0x1du, 0x1fu)
        } else {
            FfiRgb(0xffu, 0xffu, 0xffu)
        }
        return FfiAccentPalette(
            base = FfiRgb(br.toUByte(), bg.toUByte(), bb.toUByte()),
            accent = rgba(ar, ag, ab, 1.0),
            accentHover = rgba(hr, hg, hb, 1.0),
            accentSoft = rgba(br, bg, bb, if (isDark) 0.22 else 0.12),
            accentRing = rgba(br, bg, bb, if (isDark) 0.48 else 0.36),
            textOnAccent = ink,
        )
    }

    fun colorFromHex(text: String): FfiColorResult? {
        val c = parseHex(text) ?: return null
        return colorFromRgba(c.r.toInt(), c.g.toInt(), c.b.toInt(), c.a, null)
    }

    fun colorFromHsv(h: Double, s: Double, v: Double, a: Double): FfiColorResult {
        val hue = ((h % 360.0) + 360.0) % 360.0
        val sat = s.coerceIn(0.0, 1.0)
        val valC = v.coerceIn(0.0, 1.0)
        val alpha = a.coerceIn(0.0, 1.0)
        val c = valC * sat
        val x = c * (1.0 - abs(((hue / 60.0) % 2.0) - 1.0))
        val m = valC - c
        val (r1, g1, b1) = when {
            hue < 60.0 -> Triple(c, x, 0.0)
            hue < 120.0 -> Triple(x, c, 0.0)
            hue < 180.0 -> Triple(0.0, c, x)
            hue < 240.0 -> Triple(0.0, x, c)
            hue < 300.0 -> Triple(x, 0.0, c)
            else -> Triple(c, 0.0, x)
        }
        val r = ((r1 + m) * 255.0).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255.0).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255.0).roundToInt().coerceIn(0, 255)
        val a8 = (alpha * 255.0).roundToInt().coerceIn(0, 255)
        val hexRgb = "#%02x%02x%02x".format(r, g, b)
        val hex = if (a8 == 255) hexRgb else "#%02x%02x%02x%02x".format(r, g, b, a8)
        return FfiColorResult(
            h = hue, s = sat, v = valC, a = alpha,
            rgba = rgba(r, g, b, alpha),
            hex = hex,
            hexRgb = hexRgb,
            alphaPct = (alpha * 100.0).roundToInt(),
        )
    }

    fun colorFromRgba(r: Int, g: Int, b: Int, a: Double, prevHue: Double?): FfiColorResult {
        val rf = r / 255.0
        val gf = g / 255.0
        val bf = b / 255.0
        val max = maxOf(rf, gf, bf)
        val min = minOf(rf, gf, bf)
        val d = max - min
        var hue = when {
            d <= 0.0 -> prevHue ?: 0.0
            max == rf -> (((gf - bf) / d) % 6.0) * 60.0
            max == gf -> ((bf - rf) / d + 2.0) * 60.0
            else -> ((rf - gf) / d + 4.0) * 60.0
        }
        if (hue < 0.0) hue += 360.0
        val sat = if (max <= 0.0) 0.0 else d / max
        return colorFromHsv(hue, sat, max, a)
    }

    fun surfaceOptics(surface: FfiSurfaceKind): FfiGlassOptics = when (surface) {
        FfiSurfaceKind.CHROME -> FfiGlassOptics(28.0, 18.0, 0.65, 0.24, 1.85, 0.22, 0.85, 0.32, 0.52, 0.52, 1.0, 0.0, 0.55, 0.16, 6.0, 0.45, 0.55, 0.22, 0.88, 1.15)
        FfiSurfaceKind.PANEL -> FfiGlassOptics(34.0, 24.0, 0.70, 0.32, 1.85, 0.24, 0.90, 0.28, 0.62, 0.62, 1.0, 0.0, 0.60, 0.20, 7.0, 0.45, 0.55, 0.24, 0.88, 1.15)
        FfiSurfaceKind.CAPSULE -> FfiGlassOptics(20.0, 18.0, 0.72, 0.30, 1.85, 0.18, 0.85, 0.30, 0.58, 0.12, 1.0, 0.0, 0.35, 0.18, 5.5, 0.45, 0.55, 0.22, 0.88, 1.00)
        FfiSurfaceKind.DOCK -> FfiGlassOptics(24.0, 20.0, 0.72, 0.32, 1.85, 0.18, 0.85, 0.30, 0.58, 0.12, 1.0, 0.0, 0.35, 0.18, 6.0, 0.45, 0.55, 0.22, 0.88, 1.00)
        FfiSurfaceKind.MENU -> FfiGlassOptics(28.0, 20.0, 0.68, 0.26, 1.80, 0.32, 0.85, 0.30, 0.56, 0.56, 1.0, 0.0, 0.65, 0.18, 6.5, 0.45, 0.55, 0.24, 0.88, 1.15)
        FfiSurfaceKind.TOAST -> FfiGlassOptics(18.0, 16.0, 0.70, 0.28, 1.85, 0.16, 0.85, 0.30, 0.56, 0.12, 1.0, 0.0, 0.35, 0.18, 5.5, 0.45, 0.55, 0.22, 0.88, 1.00)
        FfiSurfaceKind.SHEET -> FfiGlassOptics(36.0, 24.0, 0.68, 0.28, 1.80, 0.38, 0.90, 0.28, 0.62, 0.62, 1.0, 0.0, 0.75, 0.20, 7.5, 0.45, 0.55, 0.24, 0.88, 1.15)
        FfiSurfaceKind.THUMB -> FfiGlassOptics(6.0, 10.5, 0.78, 0.24, 1.35, 0.14, 0.70, 0.35, 0.0, 0.0, 1.0, 0.0, 0.30, 0.16, 4.5, 0.45, 0.50, 0.18, 0.88, 1.00)
    }

    fun normalizeOptics(o: FfiGlassOptics): FfiGlassOptics = FfiGlassOptics(
        band = o.band.coerceIn(0.0, 240.0),
        amount = o.amount.coerceIn(0.0, 120.0),
        depth = o.depth.coerceIn(0.0, 1.0),
        dispersion = o.dispersion.coerceIn(0.0, 1.0),
        vibrancy = o.vibrancy.coerceIn(0.0, 4.0),
        coating = o.coating.coerceIn(0.0, 1.0),
        strokeHalf = o.strokeHalf.coerceIn(0.0, 20.0),
        strokeFeather = o.strokeFeather.coerceIn(0.0, 20.0),
        strokeAlpha = o.strokeAlpha.coerceIn(0.0, 1.0),
        bloom = o.bloom.coerceIn(0.0, 1.0),
        falloff = o.falloff.coerceIn(0.05, 20.0),
        light = ((o.light % 360.0) + 360.0) % 360.0,
        blurK = o.blurK.coerceIn(0.0, 3.0),
        sheen = o.sheen.coerceIn(0.0, 1.0),
        sheenDepth = o.sheenDepth.coerceIn(0.0, 240.0),
        cornerGap = o.cornerGap.coerceIn(0.0, 20.0),
        darkWidth = o.darkWidth.coerceIn(0.0, 10.0),
        darkAlpha = o.darkAlpha.coerceIn(0.0, 1.0),
        hlBottom = o.hlBottom.coerceIn(0.0, 1.0),
        cornerK = o.cornerK.coerceIn(0.5, 4.0),
    )

    fun surfaceTier(surface: FfiSurfaceKind): FfiGlassTierSpec = when (surface) {
        FfiSurfaceKind.CHROME -> FfiGlassTierSpec(1u, 0.32, 0.32, 8.0, 1.80)
        FfiSurfaceKind.PANEL -> FfiGlassTierSpec(2u, 0.28, 0.30, 10.0, 1.85)
        FfiSurfaceKind.CAPSULE -> FfiGlassTierSpec(3u, 0.42, 0.44, 10.0, 1.85)
        FfiSurfaceKind.DOCK -> FfiGlassTierSpec(3u, 0.24, 0.26, 10.0, 1.85)
        FfiSurfaceKind.MENU -> FfiGlassTierSpec(3u, 0.42, 0.44, 10.0, 1.80)
        FfiSurfaceKind.TOAST -> FfiGlassTierSpec(3u, 0.22, 0.24, 10.0, 1.85)
        FfiSurfaceKind.SHEET -> FfiGlassTierSpec(4u, 0.50, 0.52, 14.0, 1.80)
        FfiSurfaceKind.THUMB -> FfiGlassTierSpec(3u, 0.18, 0.20, 4.0, 1.35)
    }

    fun tierBlur(tier: FfiGlassTierSpec, lg: Double, blurK: Double): Double {
        val clamped = lg.coerceIn(0.0, 1.0)
        val base = when (tier.level.toInt()) {
            1 -> 12.0 - 4.0 * clamped
            2 -> 16.0 - 6.0 * clamped
            4 -> 20.0 - 6.0 * clamped
            else -> 16.0 - 6.0 * clamped
        }
        return (base * blurK.coerceIn(0.0, 3.0)).coerceAtLeast(0.0)
    }

    fun tierAlpha(tier: FfiGlassTierSpec, isDark: Boolean, lg: Double): Double {
        val clamped = lg.coerceIn(0.0, 1.0)
        return when (tier.level.toInt() to isDark) {
            1 to false -> 0.16 + 0.16 * clamped
            1 to true -> 0.16 + 0.16 * clamped
            3 to false -> 0.24 + 0.18 * clamped
            3 to true -> 0.26 + 0.18 * clamped
            4 to false -> 0.30 + 0.20 * clamped
            4 to true -> 0.32 + 0.20 * clamped
            else -> if (isDark) tier.darkAlpha else tier.lightAlpha
        }
    }

    fun strings(locale: FfiLocale): FfiStrings = if (locale == FfiLocale.EN) enStrings else zhStrings

    private val zhStrings = FfiStrings(
        emptyDefault = "没有数据",
        emptyCollection = "没有内容",
        emptyTree = "暂无内容",
        loading = "正在加载…",
        selectPlaceholder = "请选择",
        menuLabel = "菜单",
        dialogLabel = "对话框",
        popoverLabel = "浮层",
        expandCardLabel = "扩展信息",
        sheetLabel = "流程面板",
        drawerLabel = "抽屉",
        tableLabel = "数据表",
        collectionLabel = "集合",
        treeLabel = "树",
        paginationLabel = "分页",
        filePickerLabel = "选择文件",
        close = "关闭",
        pin = "固定面板",
        unpin = "取消固定",
        cancel = "取消",
        confirm = "确定",
        today = "今天",
        clear = "清除",
        retry = "重试",
        dragClose = "向下拖动关闭",
        monthYearFmt = "{y} 年 {m} 月",
        dayLabelFmt = "{y} 年 {m} 月 {d} 日",
        weekdays = listOf("一", "二", "三", "四", "五", "六", "日"),
        prevMonth = "上个月",
        nextMonth = "下个月",
        dateLabel = "日期",
        dateRangeLabel = "日期区间",
        pickDate = "选择日期",
        pickDateRange = "选择日期区间",
        pickRangeBlank = "选择区间",
        timeLabel = "时间",
        timeRangeLabel = "时间区间",
        startTime = "开始时间",
        endTime = "结束时间",
        crossesMidnight = "跨零点",
        hour = "小时",
        minute = "分钟",
        second = "秒",
        meridiem = "上午或下午",
        am = "上午",
        pm = "下午",
        prevPage = "上一页",
        nextPage = "下一页",
        pageLabelFmt = "第 {n} 页",
        pagesLabel = "页码",
        pageStatusFmt = "第 {page} 页，共 {total} 页",
        rowsStatusFmt = "{n} 行",
        selectedFmt = "已选 {n}",
        rowsSelectedFmt = "{n} 行 · 已选 {m}",
        editCellFmt = "编辑 {title}",
        resizeColumn = "调整列宽",
        searchPlaceholder = "搜索",
        suggestionsLabel = "候选",
        noResults = "没有匹配项",
        enterToUse = "回车使用当前输入",
        dropHint = "把文件拖到这里",
        dropSubHint = "或点击选择文件",
        browse = "浏览…",
        selectedFilesLabel = "已选文件",
        filesSelectedFmt = "已选 {n} 个文件",
        removeFmt = "移除 {name}",
        fileUnsupportedFmt = "{name}：类型不支持",
        fileTooLargeFmt = "{name}：超过 {size}",
        fileLimitFmt = "{name}：最多 {limit} 个",
        listSep = "；",
        requiredFmt = "{name}不能为空",
        glassEffectsLabel = "玻璃效果",
        glassEffectsAuto = "完整效果",
        glassEffectsBlur = "仅模糊",
        glassEffectsSolid = "性能优先",
        themeLight = "浅色",
        themeDark = "深色",
        themeSystem = "跟随系统",
        themeCycleFmt = "主题：{cur}（点击切换为{next}）",
    )

    private val enStrings = FfiStrings(
        emptyDefault = "No data",
        emptyCollection = "Nothing here",
        emptyTree = "No items",
        loading = "Loading…",
        selectPlaceholder = "Select…",
        menuLabel = "Menu",
        dialogLabel = "Dialog",
        popoverLabel = "Popover",
        expandCardLabel = "Expanded card",
        sheetLabel = "Sheet",
        drawerLabel = "Drawer",
        tableLabel = "Data table",
        collectionLabel = "Collection",
        treeLabel = "Tree",
        paginationLabel = "Pagination",
        filePickerLabel = "Choose files",
        close = "Close",
        pin = "Pin panel",
        unpin = "Unpin panel",
        cancel = "Cancel",
        confirm = "OK",
        today = "Today",
        clear = "Clear",
        retry = "Retry",
        dragClose = "Drag down to close",
        monthYearFmt = "{m} / {y}",
        dayLabelFmt = "{m}/{d}/{y}",
        weekdays = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"),
        prevMonth = "Previous month",
        nextMonth = "Next month",
        dateLabel = "Date",
        dateRangeLabel = "Date range",
        pickDate = "Pick a date",
        pickDateRange = "Pick a date range",
        pickRangeBlank = "Select a range",
        timeLabel = "Time",
        timeRangeLabel = "Time range",
        startTime = "Start time",
        endTime = "End time",
        crossesMidnight = "Crosses midnight",
        hour = "Hour",
        minute = "Minute",
        second = "Second",
        meridiem = "AM or PM",
        am = "AM",
        pm = "PM",
        prevPage = "Previous page",
        nextPage = "Next page",
        pageLabelFmt = "Page {n}",
        pagesLabel = "Pages",
        pageStatusFmt = "Page {page} of {total}",
        rowsStatusFmt = "{n} rows",
        selectedFmt = "{n} selected",
        rowsSelectedFmt = "{n} rows · {m} selected",
        editCellFmt = "Edit {title}",
        resizeColumn = "Resize column",
        searchPlaceholder = "Search",
        suggestionsLabel = "Suggestions",
        noResults = "No matches",
        enterToUse = "Press Enter to use this text",
        dropHint = "Drop files here",
        dropSubHint = "or click to choose",
        browse = "Browse…",
        selectedFilesLabel = "Selected files",
        filesSelectedFmt = "{n} files selected",
        removeFmt = "Remove {name}",
        fileUnsupportedFmt = "{name}: unsupported type",
        fileTooLargeFmt = "{name}: exceeds {size}",
        fileLimitFmt = "{name}: at most {limit} files",
        listSep = "; ",
        requiredFmt = "{name} is required",
        glassEffectsLabel = "Glass effects",
        glassEffectsAuto = "Full effects",
        glassEffectsBlur = "Blur only",
        glassEffectsSolid = "Prioritize performance",
        themeLight = "Light",
        themeDark = "Dark",
        themeSystem = "System",
        themeCycleFmt = "Theme: {cur} (switch to {next})",
    )

    val builtinIcons: Map<String, String> get() = GlassFallbackIcons.builtin
    val mediaIcons: Map<String, String> get() = GlassFallbackIcons.media

    fun iconPath(key: String): String? = GlassFallbackIcons.builtin[key] ?: GlassFallbackIcons.media[key]

    fun quantize(value: Double, min: Double, max: Double, step: Double): Double {
        val hi = if (max <= min) min + 100.0 else max
        val st = if (step <= 0.0) 1.0 else step
        val v = if (value.isFinite()) value else min
        val q = (min + Math.round((v - min) / st) * st).coerceIn(min, hi)
        return Math.round(q * 1_000_000.0) / 1_000_000.0
    }

    fun splitTokens(raw: String): List<String> =
        raw.split(',', ';', '，', '；', '\n', '\r')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    fun mergeTokens(existing: List<String>, raw: String, max: Int): List<String> {
        val out = existing.toMutableList()
        for (part in splitTokens(raw)) {
            if (max > 0 && out.size >= max) break
            if (part !in out) out.add(part)
        }
        return out
    }

    fun initials(name: String): String {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.any { it.code >= 0x3400 }) {
            return trimmed.first().toString()
        }
        val parts = trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }
        return if (parts.size >= 2) {
            "${parts.first().first()}${parts.last().first()}".uppercase()
        } else {
            trimmed.take(2).uppercase()
        }
    }

    fun formatBytes(bytes: Double): String {
        val b = bytes.coerceAtLeast(0.0)
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            b < kb -> "%.0f B".format(b)
            b < mb -> "%.1f KB".format(b / kb)
            b < gb -> "%.1f MB".format(b / mb)
            else -> "%.1f GB".format(b / gb)
        }
    }

    fun matchesAccept(name: String, mime: String, tokens: List<String>): Boolean {
        if (tokens.isEmpty()) return true
        val n = name.lowercase()
        val m = mime.lowercase()
        return tokens.any { raw ->
            val t = raw.trim().lowercase()
            when {
                t.startsWith(".") -> n.endsWith(t)
                t.endsWith("/*") -> m.startsWith(t.removeSuffix("*"))
                t == "*" || t == "*/*" -> true
                else -> m == t
            }
        }
    }

    fun selectionClick(
        mode: FfiSelectionMode,
        selected: List<String>,
        anchor: String?,
        id: String,
        order: List<String>,
        toggle: Boolean,
        range: Boolean,
    ): FfiSelectionResult {
        if (mode == FfiSelectionMode.NONE) {
            return FfiSelectionResult(selected, anchor, false)
        }
        if (mode == FfiSelectionMode.SINGLE) {
            val changed = selected.size != 1 || selected.firstOrNull() != id
            return FfiSelectionResult(listOf(id), id, changed)
        }
        if (range && anchor != null) {
            val a = order.indexOf(anchor)
            val b = order.indexOf(id)
            if (a >= 0 && b >= 0) {
                val next = order.subList(minOf(a, b), maxOf(a, b) + 1).toList()
                return FfiSelectionResult(next, anchor, next != selected)
            }
        }
        if (toggle) {
            val mutable = selected.toMutableList()
            if (!mutable.remove(id)) mutable.add(id)
            val ordered = order.filter { it in mutable } + mutable.filter { it !in order }
            return FfiSelectionResult(ordered, id, true)
        }
        val changed = selected.size != 1 || selected.firstOrNull() != id
        return FfiSelectionResult(listOf(id), id, changed)
    }

    private fun isLeap(y: Int) = (y % 4 == 0 && y % 100 != 0) || y % 400 == 0

    private fun daysInMonth(y: Int, m: Int): Int = when (m) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        2 -> if (isLeap(y)) 29 else 28
        else -> 30
    }

    private fun daysFromCivil(y: Int, m: Int, d: Int): Long {
        val adjY = y.toLong() - if (m <= 2) 1L else 0L
        val era = (if (adjY >= 0) adjY else adjY - 399L) / 400L
        val yoe = adjY - era * 400L
        val mp = (m.toLong() + 9L) % 12L
        val doy = (153L * mp + 2L) / 5L + d.toLong() - 1L
        val doe = yoe * 365L + yoe / 4L - yoe / 100L + doy
        return era * 146_097L + doe - 719_468L
    }

    private fun civilFromDays(zIn: Long): Triple<Int, Int, Int> {
        val z = zIn + 719_468L
        val era = (if (z >= 0) z else z - 146_096L) / 146_097L
        val doe = z - era * 146_097L
        val yoe = (doe - doe / 1460L + doe / 36_524L - doe / 146_096L) / 365L
        val y = yoe + era * 400L
        val doy = doe - (365L * yoe + yoe / 4L - yoe / 100L)
        val mp = (5L * doy + 2L) / 153L
        val d = (doy - (153L * mp + 2L) / 5L + 1L).toInt()
        val m = (if (mp < 10L) mp + 3L else mp - 9L).toInt()
        val finalY = (if (m <= 2) y + 1L else y).toInt()
        return Triple(finalY, m, d)
    }

    fun calendarGrid42(year: Int, month: Int): List<FfiCalendarCell> {
        val m = month.coerceIn(1, 12)
        val firstDays = daysFromCivil(year, m, 1)
        val lead = Math.floorMod(firstDays + 3L, 7L)
        val start = firstDays - lead
        return (0 until 42).map { i ->
            val (cy, cm, cd) = civilFromDays(start + i)
            FfiCalendarCell(
                year = cy,
                month = cm.toUInt(),
                day = cd.toUInt(),
                key = "%04d-%02d-%02d".format(cy, cm, cd),
                inMonth = cy == year && cm == m,
            )
        }
    }

    fun addMonths(date: FfiDate, delta: Int): FfiDate {
        val total = date.year * 12 + (date.month.toInt() - 1) + delta
        val ny = Math.floorDiv(total, 12)
        val nm = Math.floorMod(total, 12) + 1
        val nd = date.day.toInt().coerceAtMost(daysInMonth(ny, nm))
        return FfiDate(ny, nm.toUInt(), nd.toUInt())
    }

    fun parseDate(raw: String): FfiDate? {
        val parts = raw.trim().split('-')
        if (parts.size != 3) return null
        val y = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        val d = parts[2].toIntOrNull() ?: return null
        if (m !in 1..12 || d < 1 || d > daysInMonth(y, m)) return null
        return FfiDate(y, m.toUInt(), d.toUInt())
    }

    fun orderPair(a: FfiDate, b: FfiDate): FfiDatePair {
        val da = daysFromCivil(a.year, a.month.toInt(), a.day.toInt())
        val db = daysFromCivil(b.year, b.month.toInt(), b.day.toInt())
        return if (da <= db) FfiDatePair(a, b) else FfiDatePair(b, a)
    }

    fun parseTime(raw: String): Int? {
        val parts = raw.trim().split(':')
        if (parts.size !in 2..3) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        val s = if (parts.size == 3) parts[2].toIntOrNull() ?: return null else 0
        if (h !in 0..23 || m !in 0..59 || s !in 0..59) return null
        return h * 3600 + m * 60 + s
    }

    fun formatTime(t: Int, showSeconds: Boolean): String {
        val clamped = t.coerceIn(0, 86399)
        val h = clamped / 3600
        val m = (clamped / 60) % 60
        val s = clamped % 60
        return if (showSeconds) "%02d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(h, m)
    }

    fun cycleSort(current: FfiSortSpec?, key: String, server: Boolean): FfiSortSpec? {
        if (current != null && current.key == key) {
            return when (current.dir) {
                FfiSortDir.ASC -> FfiSortSpec(key, FfiSortDir.DESC)
                FfiSortDir.DESC -> if (server) FfiSortSpec(key, FfiSortDir.ASC) else null
            }
        }
        return FfiSortSpec(key, FfiSortDir.ASC)
    }

    fun sortedRowIndices(rows: List<FfiDataRow>, colKeys: List<String>, spec: FfiSortSpec?): List<Int> {
        val indices = rows.indices.toMutableList()
        if (spec == null) return indices
        val ci = colKeys.indexOf(spec.key)
        if (ci < 0) return indices
        indices.sortWith { ai, bi ->
            val ca = rows[ai].cells.getOrNull(ci).orEmpty()
            val cb = rows[bi].cells.getOrNull(ci).orEmpty()
            if (ca.isEmpty() || cb.isEmpty()) {
                return@sortWith ca.isEmpty().compareTo(cb.isEmpty())
            }
            val na = ca.trim().toDoubleOrNull()
            val nb = cb.trim().toDoubleOrNull()
            val cmp = if (na != null && nb != null) {
                na.compareTo(nb).let { if (it == 0) ca.compareTo(cb) else it }
            } else {
                ca.compareTo(cb)
            }
            if (spec.dir == FfiSortDir.ASC) cmp else -cmp
        }
        return indices
    }

    fun flattenTree(
        nodes: List<FfiTreeInputNode>,
        expandedIds: List<String>,
        loadingLabel: String,
    ): List<FfiFlatTreeRow> {
        val byParent = nodes.groupBy { it.parentId }
        val expanded = expandedIds.toSet()
        val out = mutableListOf<FfiFlatTreeRow>()
        fun walk(parentId: String?, depth: Int) {
            if (depth > 64) return
            val children = byParent[parentId].orEmpty()
            for (n in children) {
                val ownChildren = byParent[n.id].orEmpty()
                val branch = ownChildren.isNotEmpty() || n.loading || n.errorMessage != null
                val open = branch && n.id in expanded
                out.add(
                    FfiFlatTreeRow(
                        key = n.id,
                        label = n.label,
                        icon = n.icon,
                        badge = n.badge,
                        disabled = n.disabled,
                        branch = branch,
                        expanded = open,
                        depth = depth.toUInt(),
                        level = (depth + 1).toUInt(),
                        parent = parentId,
                        firstChild = ownChildren.firstOrNull()?.id,
                        kind = FfiTreeRowKind.Node,
                    ),
                )
                if (!open) continue
                when {
                    n.loading -> out.add(
                        FfiFlatTreeRow(
                            key = "${n.id}::state",
                            label = loadingLabel,
                            icon = null,
                            badge = null,
                            disabled = true,
                            branch = false,
                            expanded = false,
                            depth = (depth + 1).toUInt(),
                            level = (depth + 2).toUInt(),
                            parent = n.id,
                            firstChild = null,
                            kind = FfiTreeRowKind.Loading,
                        ),
                    )
                    n.errorMessage != null -> out.add(
                        FfiFlatTreeRow(
                            key = "${n.id}::state",
                            label = n.errorMessage!!,
                            icon = null,
                            badge = null,
                            disabled = false,
                            branch = false,
                            expanded = false,
                            depth = (depth + 1).toUInt(),
                            level = (depth + 2).toUInt(),
                            parent = n.id,
                            firstChild = null,
                            kind = FfiTreeRowKind.Error(n.errorMessage!!),
                        ),
                    )
                    else -> walk(n.id, depth + 1)
                }
            }
        }
        walk(null, 0)
        return out
    }

    fun windowPages(current: Int, total: Int): List<Int?> {
        val tot = total.coerceAtLeast(1)
        val cur = current.coerceIn(1, tot)
        if (tot <= 7) return (1..tot).toList()
        val set = sortedSetOf(1, tot)
        for (d in -1..1) {
            val p = cur + d
            if (p in 1..tot) set.add(p)
        }
        val out = mutableListOf<Int?>()
        var prev = 0
        for (p in set) {
            if (p > prev + 1) out.add(null)
            out.add(p)
            prev = p
        }
        return out
    }

    fun formatDuration(ms: Long): String {
        val totalSecs = ms.coerceAtLeast(0L) / 1000L
        val h = totalSecs / 3600L
        val m = (totalSecs % 3600L) / 60L
        val s = totalSecs % 60L
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
    }

    fun waveWeights(count: Int, activeIdx: Int, trackHeight: Double): List<FfiWaveBarMetrics> {
        if (count <= 0 || trackHeight <= 0.0) return emptyList()
        val sigma = 1.7
        val amp = 1.5
        val active = activeIdx.coerceIn(0, count - 1)
        val mags = (0 until count).map { i ->
            val d = (i - active).toDouble()
            1.0 + amp * exp(-(d * d) / (2.0 * sigma * sigma))
        }
        val unit = trackHeight / mags.sum()
        return mags.map { mag ->
            val t = ((mag - 1.0) / amp).coerceIn(0.0, 1.0)
            FfiWaveBarMetrics(height = unit * mag, width = 8.0 + (30.0 - 8.0) * t)
        }
    }
}
