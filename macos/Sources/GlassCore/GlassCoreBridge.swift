import CoreGraphics
import Foundation
import Observation
import SwiftUI

// MARK: - SwiftUI Color Extensions on FFI Color Types

public extension FfiRgb {
    /// Convert to a SwiftUI `Color` in the sRGB color space.
    var swiftUIColor: Color {
        Color(
            .sRGB,
            red: Double(r) / 255.0,
            green: Double(g) / 255.0,
            blue: Double(b) / 255.0,
            opacity: 1.0
        )
    }
}

public extension FfiRgba {
    /// Convert to a SwiftUI `Color` in the sRGB color space.
    var swiftUIColor: Color {
        Color(
            .sRGB,
            red: Double(r) / 255.0,
            green: Double(g) / 255.0,
            blue: Double(b) / 255.0,
            opacity: a
        )
    }

    /// Return a copy with modified opacity clamped to `0...1`.
    func withAlpha(_ alpha: Double) -> FfiRgba {
        let clamped = min(max(alpha, 0.0), 1.0)
        let aByte = UInt32((clamped * 255.0).rounded()) & 0xFF
        let newArgb = (aByte << 24) | (UInt32(r) << 16) | (UInt32(g) << 8) | UInt32(b)
        return FfiRgba(r: r, g: g, b: b, a: clamped, argbU32: newArgb)
    }
}

// MARK: - Enum Conveniences

extension FfiThemeMode: CaseIterable {
    public static var allCases: [FfiThemeMode] { [.light, .dark, .system] }
}

extension FfiGlassEffects: CaseIterable {
    public static var allCases: [FfiGlassEffects] { [.auto, .blur, .solid] }

    public var key: String { glassEffectsAsStr(effects: self) }

    public init?(key: String) {
        guard let parsed = glassEffectsFromStr(value: key) else { return nil }
        self = parsed
    }
}

extension FfiSurfaceKind: CaseIterable {
    public static var allCases: [FfiSurfaceKind] {
        [.chrome, .panel, .capsule, .dock, .menu, .toast, .sheet, .thumb]
    }
}

extension FfiLocale: CaseIterable {
    public static var allCases: [FfiLocale] { [.zhCn, .en] }
}

extension FfiPlayMode: CaseIterable {
    public static var allCases: [FfiPlayMode] { [.sequential, .loopList, .loopOne, .shuffle] }
}

extension FfiSwatchPreset: Identifiable {}
extension FfiCalendarCell: Identifiable {
    public var id: String { key }
}
extension FfiFlatTreeRow: Identifiable {
    public var id: String { key }
}
extension FfiDocumentTab: Identifiable {}
extension FfiToolbarField: Identifiable {}

// MARK: - Core Namespace & Token Wrappers

public enum GlassCoreBridge {
    public static var version: String {
        designSystemVersion()
    }

    public static var defaultOverscanRows: Int {
        Int(defaultOverscan())
    }

    public static func colorTokens(isDark: Bool) -> FfiColorTokens {
        colorTokensForAppearance(isDark: isDark)
    }

    public static func accentPalette(hex: String, isDark: Bool) -> FfiAccentPalette {
        deriveAccentPaletteForHex(hex: hex, isDark: isDark)
    }

    public static func presets() -> [FfiSwatchPreset] {
        accentPresets()
    }

    public static func spacing() -> FfiSpacingTokens {
        spacingTokens()
    }

    public static func radii(smooth: Bool) -> FfiRadiusScale {
        radiusScale(smooth: smooth)
    }

    public static func typography() -> FfiTypographyTokens {
        typographyTokens()
    }

    public static func metrics() -> FfiMetricsTokens {
        metricsTokens()
    }

    public static func motion() -> FfiMotionTokens {
        motionTokens()
    }
}

// MARK: - Optics & Displacement Engine

public enum GlassOpticsEngine {
    public static func optics(for surface: FfiSurfaceKind) -> FfiGlassOptics {
        surfaceOptics(surface: surface)
    }

    public static func tier(for surface: FfiSurfaceKind) -> FfiGlassTierSpec {
        surfaceTier(surface: surface)
    }

    public static func normalize(_ optics: FfiGlassOptics) -> FfiGlassOptics {
        normalizeGlassOptics(optics: optics)
    }

    public static func displacementScale(for optics: FfiGlassOptics) -> CGFloat {
        CGFloat(GlassCore.displacementScale(optics: optics))
    }

    public static func blurRadius(tier: FfiGlassTierSpec, intensity: Double, blurScale: Double) -> CGFloat {
        CGFloat(tierBlur(tier: tier, lg: intensity, blurK: blurScale))
    }

    public static func alpha(tier: FfiGlassTierSpec, isDark: Bool, intensity: Double) -> Double {
        tierAlpha(tier: tier, isDark: isDark, lg: intensity)
    }

    public static func displacementMap(
        size: CGSize,
        cornerRadius: CGFloat,
        optics: FfiGlassOptics,
        mapWidth: Int,
        mapHeight: Int
    ) -> Data {
        computeDisplacementMap(
            width: Double(max(size.width, 1)),
            height: Double(max(size.height, 1)),
            radius: Double(max(cornerRadius, 0)),
            optics: optics,
            mapW: UInt32(max(mapWidth, 1)),
            mapH: UInt32(max(mapHeight, 1))
        )
    }
}

// MARK: - Localization

public enum GlassLocalization {
    public static func strings(for locale: FfiLocale) -> FfiStrings {
        localizedStrings(locale: locale)
    }

    public static func format(_ template: String, _ replacements: [String: String]) -> String {
        let keys = Array(replacements.keys)
        let values = keys.map { replacements[$0] ?? "" }
        return fillTemplate(tpl: template, keys: keys, values: values)
    }

    public static func format(_ template: String, pairs: [(String, String)]) -> String {
        fillTemplate(
            tpl: template,
            keys: pairs.map(\.0),
            values: pairs.map(\.1)
        )
    }
}

// MARK: - Icons

public enum GlassIconRegistry {
    public static var builtinCount: Int {
        Int(builtinIconCount())
    }

    public static var allBuiltinKeys: [String] {
        builtinIconKeys()
    }

    public static var allMediaKeys: [String] {
        mediaIconKeys()
    }

    public static func svgMarkup(for key: String) -> String? {
        iconSvgPath(key: key)
    }
}

// MARK: - Selection Engine

public enum GlassSelectionEngine {
    public static func click(
        mode: FfiSelectionMode,
        selected: [String],
        anchor: String?,
        id: String,
        order: [String],
        toggle: Bool,
        range: Bool
    ) -> FfiSelectionResult {
        selectionClick(
            mode: mode,
            selected: selected,
            anchor: anchor,
            id: id,
            order: order,
            toggle: toggle,
            range: range
        )
    }

    public static func selectAll(order: [String], anchor: String? = nil) -> FfiSelectionResult {
        selectionSelectAll(order: order, anchor: anchor)
    }
}

// MARK: - Virtualization Wrappers

public enum GlassVirtualWindow {
    public static func fixedWindow(
        scrollTop: CGFloat,
        viewportHeight: CGFloat,
        rowHeight: CGFloat,
        totalCount: Int,
        overscan: Int? = nil
    ) -> FfiWindow {
        computeFixedWindow(
            scrollTop: Double(scrollTop),
            viewH: Double(viewportHeight),
            rowH: Double(rowHeight),
            total: UInt32(max(0, totalCount)),
            overscan: UInt32(max(0, overscan ?? GlassCoreBridge.defaultOverscanRows))
        )
    }

    public static func clamp(
        start: Int,
        end: Int,
        totalCount: Int,
        rowHeight: CGFloat
    ) -> FfiWindow {
        clampFixedWindow(
            start: UInt32(max(0, start)),
            end: UInt32(max(0, end)),
            total: UInt32(max(0, totalCount)),
            rowH: Double(rowHeight)
        )
    }
}

@MainActor
@Observable
public final class GlassVarHeights {
    private let ffi: FfiVarHeights
    public private(set) var revision: UInt64 = 0

    public init(count: Int, estimatedHeight: CGFloat) {
        self.ffi = FfiVarHeights.uniform(
            n: UInt32(max(0, count)),
            estimatedHeight: Double(estimatedHeight)
        )
    }

    public init(heights: [CGFloat]) {
        self.ffi = FfiVarHeights.fromHeights(heights: heights.map { Double($0) })
    }

    public var count: Int {
        Int(ffi.len())
    }

    public var totalHeight: CGFloat {
        _ = revision
        return CGFloat(ffi.total())
    }

    public func offset(forRow row: Int) -> CGFloat {
        _ = revision
        return CGFloat(ffi.offset(row: UInt32(max(0, row))))
    }

    public func setHeight(_ height: CGFloat, forRow row: Int) {
        ffi.setHeight(row: UInt32(max(0, row)), height: Double(height))
        revision &+= 1
    }

    public func truncate(to count: Int) {
        ffi.truncate(n: UInt32(max(0, count)))
        revision &+= 1
    }

    public func index(atY y: CGFloat) -> Int {
        _ = revision
        return Int(ffi.indexAt(y: Double(y)))
    }

    public func window(scrollTop: CGFloat, viewportHeight: CGFloat, overscanPx: CGFloat) -> FfiVarWindow {
        _ = revision
        return ffi.window(
            scrollTop: Double(scrollTop),
            viewH: Double(viewportHeight),
            overscanPx: Double(overscanPx)
        )
    }
}

// MARK: - Overlay Stack Wrapper

@MainActor
@Observable
public final class GlassOverlayStack {
    private let ffi = FfiOverlayStack()
    public private(set) var revision: UInt64 = 0

    nonisolated public init() {}

    public var modalDepth: Int {
        _ = revision
        return Int(ffi.modalDepth())
    }

    public var hasModal: Bool {
        _ = revision
        return ffi.hasModal()
    }

    public var topDismissTarget: UInt32? {
        _ = revision
        return ffi.topDismissTarget()
    }

    @discardableResult
    public func push(kind: FfiOverlayKind, parentId: UInt32? = nil) -> FfiOverlayPushResult {
        let res = ffi.push(kind: kind, parentId: parentId)
        revision &+= 1
        return res
    }

    @discardableResult
    public func markClosing(id: UInt32) -> Bool {
        let changed = ffi.markClosing(id: id)
        if changed { revision &+= 1 }
        return changed
    }

    @discardableResult
    public func remove(id: UInt32) -> Bool {
        let removed = ffi.remove(id: id)
        if removed { revision &+= 1 }
        return removed
    }

    public func isOpen(id: UInt32) -> Bool {
        _ = revision
        return ffi.isOpen(id: id)
    }

    public func isTop(id: UInt32) -> Bool {
        _ = revision
        return ffi.isTop(id: id)
    }

    public func zIndex(id: UInt32) -> Int {
        _ = revision
        return Int(ffi.zIndex(id: id))
    }

    public func isDescendant(ancestor: UInt32, candidate: UInt32) -> Bool {
        _ = revision
        return ffi.isDescendant(ancestor: ancestor, candidate: candidate)
    }

    public func hasActiveDescendant(ancestor: UInt32) -> Bool {
        _ = revision
        return ffi.hasActiveDescendant(ancestor: ancestor)
    }
}

// MARK: - Calendar & Time Engine

public enum GlassCalendarEngine {
    public static func isLeapYear(_ year: Int) -> Bool {
        GlassCore.isLeapYear(year: Int32(year))
    }

    public static func daysInMonth(year: Int, month: Int) -> Int {
        Int(monthDaysCount(year: Int32(year), month: UInt32(max(1, month))))
    }

    public static func addDays(to date: FfiDate, delta: Int) -> FfiDate {
        addCalendarDays(date: date, delta: Int64(delta))
    }

    public static func addMonths(to date: FfiDate, delta: Int) -> FfiDate {
        addCalendarMonths(date: date, delta: Int32(delta))
    }

    public static func weekdayMonday(_ date: FfiDate) -> Int {
        Int(calendarWeekdayMonday(date: date))
    }

    public static func parseDate(_ raw: String) -> FfiDate? {
        parseDateYmd(raw: raw)
    }

    public static func formatDate(_ date: FfiDate) -> String {
        formatDateYmd(date: date)
    }

    public static func grid42(year: Int, month: Int) -> [FfiCalendarCell] {
        buildCalendarGrid42(year: Int32(year), month: UInt32(max(1, min(12, month))))
    }

    public static func orderedPair(_ a: FfiDate, _ b: FfiDate) -> FfiDatePair {
        orderDatePair(a: a, b: b)
    }

    public static func parseTime(_ raw: String) -> UInt32? {
        parseTimeSeconds(raw: raw)
    }

    public static func formatTime(seconds: UInt32, showSeconds: Bool) -> String {
        formatTimeSeconds(seconds: seconds, showSeconds: showSeconds)
    }

    public static func snapTime(seconds: UInt32, stepSeconds: UInt32) -> UInt32 {
        snapTimeSeconds(seconds: seconds, stepSecs: max(1, stepSeconds))
    }

    public static func crossesMidnight(start: String, end: String) -> Bool {
        timeCrossesMidnight(start: start, end: end)
    }
}

// MARK: - Collections, Tables, Trees & Pagination

public enum GlassTableEngine {
    public static func compareCells(_ a: String, _ b: String) -> ComparisonResult {
        let ord = compareTableCells(a: a, b: b)
        if ord < 0 { return .orderedAscending }
        if ord > 0 { return .orderedDescending }
        return .orderedSame
    }

    public static func cycleSort(current: FfiSortSpec?, key: String, server: Bool) -> FfiSortSpec? {
        cycleTableSort(current: current, key: key, server: server)
    }

    public static func sortedIndices(
        rows: [FfiDataRow],
        columnKeys: [String],
        spec: FfiSortSpec?
    ) -> [Int] {
        sortedTableRowIndices(rows: rows, colKeys: columnKeys, spec: spec).map { Int($0) }
    }

    public static func reorderColumns(order: [String], from: Int, insertAt: Int) -> [String] {
        reorderTableColumns(order: order, from: UInt32(max(0, from)), insert: UInt32(max(0, insertAt)))
    }
}

public enum GlassTreeEngine {
    public static func flatten(
        nodes: [FfiTreeInputNode],
        expandedIds: Set<String>,
        loadingLabel: String
    ) -> [FfiFlatTreeRow] {
        flattenTreeNodes(
            nodes: nodes,
            expandedIds: Array(expandedIds),
            loadingLabel: loadingLabel
        )
    }
}

public enum GlassPaginationEngine {
    public static func pageWindow(current: Int, total: Int) -> [Int?] {
        paginationWindowPages(
            current: UInt32(max(1, current)),
            total: UInt32(max(1, total))
        ).map { $0.map(Int.init) }
    }
}

// MARK: - Color, Input, Media & Navigation Engines

public enum GlassColorEngine {
    public static func parseHex(_ text: String) -> FfiRgba? {
        parseHexRgba(text: text)
    }

    public static func normalizeHex(_ text: String) -> String {
        normalizeHexColor(text: text)
    }

    public static func fromHex(_ text: String) -> FfiColorResult? {
        colorFromHex(text: text)
    }

    public static func fromHsv(h: Double, s: Double, v: Double, a: Double = 1.0) -> FfiColorResult {
        colorFromHsv(h: h, s: s, v: v, a: a)
    }

    public static func fromRgba(r: UInt8, g: UInt8, b: UInt8, a: Double = 1.0, prevHue: Double? = nil) -> FfiColorResult {
        colorFromRgba(r: r, g: g, b: b, a: a, prevHue: prevHue)
    }
}

public enum GlassInputEngine {
    public static func quantize(_ value: Double, min: Double, max: Double, step: Double) -> Double {
        quantizeValue(value: value, min: min, max: max, step: step)
    }

    public static func normalizeRange(_ a: Double, _ b: Double, min: Double, max: Double, step: Double) -> FfiRangePair {
        normalizeRangeValues(a: a, b: b, min: min, max: max, step: step)
    }

    public static func sliderRefractionFactor(progress: Double) -> Double {
        GlassCore.sliderRefractionFactor(progress: progress)
    }

    public static func splitTokens(_ raw: String) -> [String] {
        splitInputTokens(raw: raw)
    }

    public static func mergeTokens(existing: [String], raw: String, max: Int) -> [String] {
        mergeInputTokens(existing: existing, raw: raw, max: UInt32(Swift.max(0, max)))
    }

    public static func initials(for name: String) -> String {
        computeInitials(name: name)
    }

    public static func formatByteSize(_ bytes: Double) -> String {
        GlassCore.formatByteSize(bytes: bytes)
    }

    public static func matchesAccept(fileName: String, mimeType: String, tokens: [String]) -> Bool {
        fileMatchesAccept(name: fileName, mime: mimeType, tokens: tokens)
    }
}

public enum GlassMediaEngine {
    public static func nextMode(_ mode: FfiPlayMode) -> FfiPlayMode {
        nextPlayMode(mode: mode)
    }

    public static func iconKey(for mode: FfiPlayMode) -> String {
        playModeIconKey(mode: mode)
    }

    public static func formatDuration(ms: UInt64) -> String {
        formatMediaDurationMs(ms: ms)
    }

    public static func formatLyricTimestamp(ms: UInt64) -> String {
        formatMediaLyricTimestamp(ms: ms)
    }

    public static func lyricLineState(index: Int, activeIndex: Int?) -> FfiLyricLineState {
        computeLyricLineState(
            idx: UInt32(max(0, index)),
            active: activeIndex.map { UInt32(max(0, $0)) }
        )
    }

    public static func lyricDistanceBucket(index: Int, activeIndex: Int?) -> String {
        computeLyricDistanceBucket(
            idx: UInt32(max(0, index)),
            active: activeIndex.map { UInt32(max(0, $0)) }
        )
    }

    public static func normalizeSpectrumBar(_ value: Float, active: Bool) -> CGFloat {
        CGFloat(GlassCore.normalizeSpectrumBar(value: value, active: active))
    }

    public static func stepLyricSpring(pos: Double, vel: Double, target: Double, dtSec: Double) -> FfiSpringStepResult {
        GlassCore.stepLyricSpring(pos: pos, vel: vel, target: target, dtSec: dtSec)
    }
}

public enum GlassNavigationEngine {
    public static func normalizeTabs(_ tabs: [FfiDocumentTab]) -> [FfiDocumentTab] {
        normalizeDocumentTabs(tabs: tabs)
    }

    public static func nextTabAfterClosing(tabs: [FfiDocumentTab], closingId: String) -> String? {
        nextTabAfterClose(tabs: tabs, closingId: closingId)
    }

    public static func overflowRemovalOrder(actionIds: [String], priority: [String]) -> [String] {
        toolbarOverflowRemovalOrder(actionIds: actionIds, priority: priority)
    }

    public static func mergeToolbarFields(
        defaults: [FfiToolbarField],
        savedIds: [String],
        savedVisible: [Bool]
    ) -> [FfiToolbarField] {
        mergeToolbarCustomization(defaults: defaults, savedIds: savedIds, savedVisible: savedVisible)
    }

    public static func sectionWaveWeights(
        count: Int,
        activeIndex: Int,
        trackHeight: CGFloat
    ) -> [FfiWaveBarMetrics] {
        computeSectionWaveWeights(
            count: UInt32(max(0, count)),
            activeIdx: UInt32(max(0, activeIndex)),
            trackHeight: Double(trackHeight)
        )
    }

    public static func isStickyBarStuck(
        sentinelTop: CGFloat,
        containerTop: CGFloat,
        stickOffset: CGFloat
    ) -> Bool {
        stickyBarIsStuck(
            sentinelTop: Double(sentinelTop),
            containerTop: Double(containerTop),
            stickOffset: Double(stickOffset)
        )
    }

    public static var dropdownAnchorSpec: FfiAnchorSpec {
        defaultDropdownSpec()
    }

    public static func placeAnchored(
        anchor: CGRect,
        panelWidth: CGFloat,
        contentHeight: CGFloat,
        viewport: CGSize,
        spec: FfiAnchorSpec = dropdownAnchorSpec
    ) -> FfiPlacement {
        placeAnchoredRect(
            anchor: FfiRect(left: Double(anchor.minX), top: Double(anchor.minY), width: Double(anchor.width), height: Double(anchor.height)),
            panelNaturalW: Double(panelWidth),
            panelContentH: Double(contentHeight),
            viewport: FfiViewport(width: Double(viewport.width), height: Double(viewport.height)),
            spec: spec
        )
    }

    public static func placePopover(
        anchor: CGRect,
        panelWidth: CGFloat,
        contentHeight: CGFloat,
        viewport: CGSize,
        spec: FfiAnchorSpec = dropdownAnchorSpec,
        placement: FfiPopoverPlacement
    ) -> FfiPlacement {
        placePopoverRect(
            anchor: FfiRect(left: Double(anchor.minX), top: Double(anchor.minY), width: Double(anchor.width), height: Double(anchor.height)),
            panelNaturalW: Double(panelWidth),
            panelContentH: Double(contentHeight),
            viewport: FfiViewport(width: Double(viewport.width), height: Double(viewport.height)),
            spec: spec,
            placement: placement
        )
    }

    public static func placeTooltip(
        anchor: CGRect,
        panelWidth: CGFloat,
        panelHeight: CGFloat,
        viewport: CGSize,
        spec: FfiAnchorSpec = dropdownAnchorSpec,
        placement: FfiTooltipPlacement
    ) -> FfiPlacement {
        placeTooltipRect(
            anchor: FfiRect(left: Double(anchor.minX), top: Double(anchor.minY), width: Double(anchor.width), height: Double(anchor.height)),
            panelW: Double(panelWidth),
            panelH: Double(panelHeight),
            viewport: FfiViewport(width: Double(viewport.width), height: Double(viewport.height)),
            spec: spec,
            placement: placement
        )
    }

    public static func expandLayout(
        trigger: CGRect,
        panelWidth: CGFloat,
        contentHeight: CGFloat,
        maxHeightCap: CGFloat,
        viewport: CGSize,
        margin: CGFloat,
        origin: FfiExpandOrigin
    ) -> FfiInPlaceLayout {
        computeExpandLayout(
            trigger: FfiRect(left: Double(trigger.minX), top: Double(trigger.minY), width: Double(trigger.width), height: Double(trigger.height)),
            panelW: Double(panelWidth),
            contentH: Double(contentHeight),
            maxHCap: Double(maxHeightCap),
            viewport: FfiViewport(width: Double(viewport.width), height: Double(viewport.height)),
            margin: Double(margin),
            origin: origin
        )
    }
}
