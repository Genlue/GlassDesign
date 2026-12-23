import CoreGraphics
import Foundation
import GlassCore
import SwiftUI

/// Parsed 24×24 vector geometry produced from a Rust `glass-core` SVG icon fragment.
public struct GlassParsedIcon: @unchecked Sendable {
    public let strokePath: Path
    public let fillPath: Path

    public var isEmpty: Bool {
        strokePath.isEmpty && fillPath.isEmpty
    }

    public var boundingBox: CGRect {
        let sBounds = strokePath.isEmpty ? CGRect.null : strokePath.boundingRect
        let fBounds = fillPath.isEmpty ? CGRect.null : fillPath.boundingRect
        return sBounds.union(fBounds)
    }
}

/// Thread-safe parser and cache converting `glass-core` 24×24 SVG markup
/// (`<path>`, `<circle>`, `<rect>`, `<polygon>`, `<line>`, `<polyline>`) into SwiftUI `Path`s.
public enum GlassIconParser {
    private static let lock = NSLock()
    private static var cache: [String: GlassParsedIcon] = [:]
    private static var customCache: [String: GlassParsedIcon] = [:]
    private static var customCacheOrder: [String] = []
    private static let maxCustomCacheEntries = 256

    /// Look up and parse a built-in or media icon key via Rust FFI, caching the result.
    public static func icon(forKey key: String) -> GlassParsedIcon? {
        lock.lock()
        if let cached = cache[key] {
            lock.unlock()
            return cached
        }
        lock.unlock()

        guard let markup = GlassIconRegistry.svgMarkup(for: key) else {
            return nil
        }
        let parsed = parse(svgMarkup: markup)

        lock.lock()
        cache[key] = parsed
        lock.unlock()
        return parsed
    }

    /// Validate, parse, and cache a runtime custom SVG icon fragment (path data or safe SVG markup).
    /// Checks the verified cache first to avoid re-running the SVG sanitizer on repeated renders.
    public static func customIcon(forRaw raw: String) -> GlassParsedIcon? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }

        lock.lock()
        if let cached = customCache[trimmed] {
            lock.unlock()
            return cached
        }
        lock.unlock()

        guard GlassResourceManager.isSafeSvgFragment(trimmed) else {
            return nil
        }

        let markup = trimmed.hasPrefix("<") ? trimmed : "<path d=\"\(trimmed)\"/>"
        let parsed = parse(svgMarkup: markup)
        guard !parsed.isEmpty else { return nil }

        lock.lock()
        if customCache[trimmed] == nil {
            if customCacheOrder.count >= maxCustomCacheEntries, let oldest = customCacheOrder.first {
                customCacheOrder.removeFirst()
                customCache.removeValue(forKey: oldest)
            }
            customCacheOrder.append(trimmed)
            customCache[trimmed] = parsed
        }
        lock.unlock()
        return parsed
    }

    /// Parse raw SVG inner fragment markup in a 24×24 coordinate space.
    public static func parse(svgMarkup: String) -> GlassParsedIcon {
        var strokePath = Path()
        var fillPath = Path()

        let elements = extractElements(from: svgMarkup)
        for element in elements {
            let hasFill = element.attributes["fill"].map { $0 != "none" } ?? false
            let hasStroke = element.attributes["stroke"] != "none"

            guard let shapePath = buildPath(for: element) else { continue }
            if hasFill {
                fillPath.addPath(shapePath)
            }
            if hasStroke {
                strokePath.addPath(shapePath)
            }
        }

        return GlassParsedIcon(strokePath: strokePath, fillPath: fillPath)
    }

    private struct SvgElement {
        let tag: String
        let attributes: [String: String]
    }

    private static func extractElements(from markup: String) -> [SvgElement] {
        var results: [SvgElement] = []
        var index = markup.startIndex

        while let open = markup[index...].firstIndex(of: "<") {
            let afterOpen = markup.index(after: open)
            guard afterOpen < markup.endIndex else { break }

            if markup[afterOpen] == "/" || markup[afterOpen] == "!" || markup[afterOpen] == "?" {
                if let close = markup[afterOpen...].firstIndex(of: ">") {
                    index = markup.index(after: close)
                    continue
                }
                break
            }

            guard let close = markup[afterOpen...].firstIndex(of: ">") else { break }
            var body = String(markup[afterOpen..<close])
            if body.hasSuffix("/") {
                body.removeLast()
            }
            let trimmed = body.trimmingCharacters(in: .whitespacesAndNewlines)
            if !trimmed.isEmpty {
                let parts = splitTagAndAttributes(trimmed)
                if let tag = parts.tag {
                    results.append(SvgElement(tag: tag.lowercased(), attributes: parts.attributes))
                }
            }
            index = markup.index(after: close)
        }

        return results
    }

    private static func splitTagAndAttributes(_ raw: String) -> (tag: String?, attributes: [String: String]) {
        var scanner = raw.startIndex
        while scanner < raw.endIndex, !raw[scanner].isWhitespace {
            scanner = raw.index(after: scanner)
        }
        let tag = String(raw[..<scanner])
        guard !tag.isEmpty else { return (nil, [:]) }

        var attributes: [String: String] = [:]
        var i = scanner

        while i < raw.endIndex {
            while i < raw.endIndex, raw[i].isWhitespace {
                i = raw.index(after: i)
            }
            guard i < raw.endIndex else { break }

            let nameStart = i
            while i < raw.endIndex, raw[i] != "=", !raw[i].isWhitespace {
                i = raw.index(after: i)
            }
            let attrName = String(raw[nameStart..<i]).lowercased()

            while i < raw.endIndex, raw[i].isWhitespace {
                i = raw.index(after: i)
            }
            guard i < raw.endIndex, raw[i] == "=" else {
                continue
            }
            i = raw.index(after: i)

            while i < raw.endIndex, raw[i].isWhitespace {
                i = raw.index(after: i)
            }
            guard i < raw.endIndex else { break }

            let quote = raw[i]
            if quote == "\"" || quote == "'" {
                i = raw.index(after: i)
                let valStart = i
                while i < raw.endIndex, raw[i] != quote {
                    i = raw.index(after: i)
                }
                let value = String(raw[valStart..<i])
                attributes[attrName] = value
                if i < raw.endIndex {
                    i = raw.index(after: i)
                }
            } else {
                let valStart = i
                while i < raw.endIndex, !raw[i].isWhitespace {
                    i = raw.index(after: i)
                }
                attributes[attrName] = String(raw[valStart..<i])
            }
        }

        return (tag, attributes)
    }

    private static func buildPath(for element: SvgElement) -> Path? {
        let a = element.attributes
        switch element.tag {
        case "path":
            guard let d = a["d"] else { return nil }
            return parsePathData(d)

        case "circle":
            let cx = Double(a["cx"] ?? "0") ?? 0
            let cy = Double(a["cy"] ?? "0") ?? 0
            let r = Double(a["r"] ?? "0") ?? 0
            guard r > 0 else { return nil }
            return Path(ellipseIn: CGRect(x: cx - r, y: cy - r, width: r * 2, height: r * 2))

        case "rect":
            let x = Double(a["x"] ?? "0") ?? 0
            let y = Double(a["y"] ?? "0") ?? 0
            let width = Double(a["width"] ?? "0") ?? 0
            let height = Double(a["height"] ?? "0") ?? 0
            guard width > 0, height > 0 else { return nil }

            let rawRx = a["rx"].flatMap(Double.init)
            let rawRy = a["ry"].flatMap(Double.init)
            var rx = rawRx ?? rawRy ?? 0
            var ry = rawRy ?? rawRx ?? 0
            rx = min(max(rx, 0), width / 2)
            ry = min(max(ry, 0), height / 2)

            let rect = CGRect(x: x, y: y, width: width, height: height)
            if rx > 0 || ry > 0 {
                return Path(roundedRect: rect, cornerSize: CGSize(width: rx, height: ry), style: .circular)
            }
            return Path(rect)

        case "line":
            let x1 = Double(a["x1"] ?? "0") ?? 0
            let y1 = Double(a["y1"] ?? "0") ?? 0
            let x2 = Double(a["x2"] ?? "0") ?? 0
            let y2 = Double(a["y2"] ?? "0") ?? 0
            var path = Path()
            path.move(to: CGPoint(x: x1, y: y1))
            path.addLine(to: CGPoint(x: x2, y: y2))
            return path

        case "polyline", "polygon":
            guard let rawPoints = a["points"] else { return nil }
            let coords = parseNumberList(rawPoints)
            guard coords.count >= 2 else { return nil }
            var path = Path()
            path.move(to: CGPoint(x: coords[0], y: coords[1]))
            var idx = 2
            while idx + 1 < coords.count {
                path.addLine(to: CGPoint(x: coords[idx], y: coords[idx + 1]))
                idx += 2
            }
            if element.tag == "polygon" {
                path.closeSubpath()
            }
            return path

        default:
            return nil
        }
    }

    private static func parseNumberList(_ text: String) -> [Double] {
        var scanner = SvgPathScanner(text)
        var out: [Double] = []
        while let val = scanner.nextNumber() {
            out.append(val)
        }
        return out
    }

    // MARK: - Full SVG Path Data Parser

    private static func parsePathData(_ d: String) -> Path {
        var path = Path()
        var scanner = SvgPathScanner(d)

        var current = CGPoint.zero
        var subpathStart = CGPoint.zero
        var lastCubicControl: CGPoint?
        var lastQuadControl: CGPoint?
        var activeCommand: Character?

        while true {
            if let cmd = scanner.nextCommand() {
                activeCommand = cmd
            } else if activeCommand == nil || !scanner.hasMoreNumberLike {
                break
            }

            guard let cmd = activeCommand else { break }

            switch cmd {
            case "M", "m":
                guard let x = scanner.nextNumber(), let y = scanner.nextNumber() else {
                    activeCommand = nil
                    continue
                }
                let pt = cmd == "m" ? CGPoint(x: current.x + x, y: current.y + y) : CGPoint(x: x, y: y)
                path.move(to: pt)
                current = pt
                subpathStart = pt
                lastCubicControl = nil
                lastQuadControl = nil
                // Subsequent coordinate pairs after M/m are treated as implicit L/l.
                activeCommand = (cmd == "m") ? "l" : "L"

            case "L", "l":
                guard let x = scanner.nextNumber(), let y = scanner.nextNumber() else {
                    activeCommand = nil
                    continue
                }
                let pt = cmd == "l" ? CGPoint(x: current.x + x, y: current.y + y) : CGPoint(x: x, y: y)
                path.addLine(to: pt)
                current = pt
                lastCubicControl = nil
                lastQuadControl = nil

            case "H", "h":
                guard let x = scanner.nextNumber() else {
                    activeCommand = nil
                    continue
                }
                let targetX = cmd == "h" ? current.x + x : x
                let pt = CGPoint(x: targetX, y: current.y)
                path.addLine(to: pt)
                current = pt
                lastCubicControl = nil
                lastQuadControl = nil

            case "V", "v":
                guard let y = scanner.nextNumber() else {
                    activeCommand = nil
                    continue
                }
                let targetY = cmd == "v" ? current.y + y : y
                let pt = CGPoint(x: current.x, y: targetY)
                path.addLine(to: pt)
                current = pt
                lastCubicControl = nil
                lastQuadControl = nil

            case "C", "c":
                guard
                    let x1 = scanner.nextNumber(), let y1 = scanner.nextNumber(),
                    let x2 = scanner.nextNumber(), let y2 = scanner.nextNumber(),
                    let x = scanner.nextNumber(), let y = scanner.nextNumber()
                else {
                    activeCommand = nil
                    continue
                }
                let isRel = cmd == "c"
                let c1 = CGPoint(x: (isRel ? current.x : 0) + x1, y: (isRel ? current.y : 0) + y1)
                let c2 = CGPoint(x: (isRel ? current.x : 0) + x2, y: (isRel ? current.y : 0) + y2)
                let end = CGPoint(x: (isRel ? current.x : 0) + x, y: (isRel ? current.y : 0) + y)
                path.addCurve(to: end, control1: c1, control2: c2)
                current = end
                lastCubicControl = c2
                lastQuadControl = nil

            case "S", "s":
                guard
                    let x2 = scanner.nextNumber(), let y2 = scanner.nextNumber(),
                    let x = scanner.nextNumber(), let y = scanner.nextNumber()
                else {
                    activeCommand = nil
                    continue
                }
                let isRel = cmd == "s"
                let c1: CGPoint = if let prev = lastCubicControl {
                    CGPoint(x: 2 * current.x - prev.x, y: 2 * current.y - prev.y)
                } else {
                    current
                }
                let c2 = CGPoint(x: (isRel ? current.x : 0) + x2, y: (isRel ? current.y : 0) + y2)
                let end = CGPoint(x: (isRel ? current.x : 0) + x, y: (isRel ? current.y : 0) + y)
                path.addCurve(to: end, control1: c1, control2: c2)
                current = end
                lastCubicControl = c2
                lastQuadControl = nil

            case "Q", "q":
                guard
                    let x1 = scanner.nextNumber(), let y1 = scanner.nextNumber(),
                    let x = scanner.nextNumber(), let y = scanner.nextNumber()
                else {
                    activeCommand = nil
                    continue
                }
                let isRel = cmd == "q"
                let c1 = CGPoint(x: (isRel ? current.x : 0) + x1, y: (isRel ? current.y : 0) + y1)
                let end = CGPoint(x: (isRel ? current.x : 0) + x, y: (isRel ? current.y : 0) + y)
                path.addQuadCurve(to: end, control: c1)
                current = end
                lastQuadControl = c1
                lastCubicControl = nil

            case "T", "t":
                guard let x = scanner.nextNumber(), let y = scanner.nextNumber() else {
                    activeCommand = nil
                    continue
                }
                let isRel = cmd == "t"
                let c1: CGPoint = if let prev = lastQuadControl {
                    CGPoint(x: 2 * current.x - prev.x, y: 2 * current.y - prev.y)
                } else {
                    current
                }
                let end = CGPoint(x: (isRel ? current.x : 0) + x, y: (isRel ? current.y : 0) + y)
                path.addQuadCurve(to: end, control: c1)
                current = end
                lastQuadControl = c1
                lastCubicControl = nil

            case "A", "a":
                guard
                    let rx = scanner.nextNumber(),
                    let ry = scanner.nextNumber(),
                    let xAxisRotation = scanner.nextNumber(),
                    let largeArc = scanner.nextFlag(),
                    let sweep = scanner.nextFlag(),
                    let x = scanner.nextNumber(),
                    let y = scanner.nextNumber()
                else {
                    activeCommand = nil
                    continue
                }
                let isRel = cmd == "a"
                let end = CGPoint(x: (isRel ? current.x : 0) + x, y: (isRel ? current.y : 0) + y)
                addSvgArc(
                    to: &path,
                    from: current,
                    to: end,
                    rx: rx,
                    ry: ry,
                    xAxisRotationDegrees: xAxisRotation,
                    largeArc: largeArc,
                    sweep: sweep
                )
                current = end
                lastCubicControl = nil
                lastQuadControl = nil

            case "Z", "z":
                path.closeSubpath()
                current = subpathStart
                lastCubicControl = nil
                lastQuadControl = nil
                activeCommand = nil

            default:
                activeCommand = nil
            }
        }

        return path
    }

    /// Converts an SVG elliptical arc (W3C SVG F.6.5/F.6.6) into cubic Bezier curves.
    private static func addSvgArc(
        to path: inout Path,
        from p1: CGPoint,
        to p2: CGPoint,
        rx rawRx: Double,
        ry rawRy: Double,
        xAxisRotationDegrees: Double,
        largeArc: Bool,
        sweep: Bool
    ) {
        if abs(p1.x - p2.x) < 1e-9, abs(p1.y - p2.y) < 1e-9 {
            return
        }
        var rx = abs(rawRx)
        var ry = abs(rawRy)
        if rx < 1e-9 || ry < 1e-9 {
            path.addLine(to: p2)
            return
        }

        let phi = xAxisRotationDegrees * .pi / 180.0
        let cosPhi = cos(phi)
        let sinPhi = sin(phi)

        let dx2 = (p1.x - p2.x) / 2.0
        let dy2 = (p1.y - p2.y) / 2.0
        let x1p = cosPhi * dx2 + sinPhi * dy2
        let y1p = -sinPhi * dx2 + cosPhi * dy2

        let lambda = (x1p * x1p) / (rx * rx) + (y1p * y1p) / (ry * ry)
        if lambda > 1.0 {
            let scale = sqrt(lambda)
            rx *= scale
            ry *= scale
        }

        let rxSq = rx * rx
        let rySq = ry * ry
        let x1pSq = x1p * x1p
        let y1pSq = y1p * y1p

        let num = max(0.0, rxSq * rySq - rxSq * y1pSq - rySq * x1pSq)
        let den = rxSq * y1pSq + rySq * x1pSq
        let factor = den > 1e-12 ? sqrt(num / den) : 0.0
        let sign = (largeArc == sweep) ? -1.0 : 1.0

        let cxp = sign * factor * (rx * y1p / ry)
        let cyp = sign * factor * (-ry * x1p / rx)

        let cx = cosPhi * cxp - sinPhi * cyp + (p1.x + p2.x) / 2.0
        let cy = sinPhi * cxp + cosPhi * cyp + (p1.y + p2.y) / 2.0

        func vectorAngle(ux: Double, uy: Double, vx: Double, vy: Double) -> Double {
            let dot = ux * vx + uy * vy
            let mag = sqrt((ux * ux + uy * uy) * (vx * vx + vy * vy))
            guard mag > 1e-12 else { return 0 }
            let clamped = min(1.0, max(-1.0, dot / mag))
            let angle = acos(clamped)
            return (ux * vy - uy * vx) < 0 ? -angle : angle
        }

        let ux = (x1p - cxp) / rx
        let uy = (y1p - cyp) / ry
        let vx = (-x1p - cxp) / rx
        let vy = (-y1p - cyp) / ry

        let theta1 = vectorAngle(ux: 1.0, uy: 0.0, vx: ux, vy: uy)
        var dTheta = vectorAngle(ux: ux, uy: uy, vx: vx, vy: vy)

        if !sweep, dTheta > 0 {
            dTheta -= 2.0 * .pi
        } else if sweep, dTheta < 0 {
            dTheta += 2.0 * .pi
        }

        let segments = max(1, Int(ceil(abs(dTheta) / (.pi / 2.0))))
        let delta = dTheta / Double(segments)
        let alpha = (4.0 / 3.0) * tan(delta / 4.0)

        for i in 0..<segments {
            let t1 = theta1 + Double(i) * delta
            let t2 = t1 + delta

            let cosT1 = cos(t1), sinT1 = sin(t1)
            let cosT2 = cos(t2), sinT2 = sin(t2)

            let e1x = cosT1 - alpha * sinT1
            let e1y = sinT1 + alpha * cosT1
            let e2x = cosT2 + alpha * sinT2
            let e2y = sinT2 - alpha * cosT2

            func mapPoint(_ px: Double, _ py: Double) -> CGPoint {
                CGPoint(
                    x: cx + cosPhi * (rx * px) - sinPhi * (ry * py),
                    y: cy + sinPhi * (rx * px) + cosPhi * (ry * py)
                )
            }

            let c1 = mapPoint(e1x, e1y)
            let c2 = mapPoint(e2x, e2y)
            let endPt = (i == segments - 1) ? p2 : mapPoint(cosT2, sinT2)
            path.addCurve(to: endPt, control1: c1, control2: c2)
        }
    }
}

private struct SvgPathScanner {
    private let chars: [Character]
    private var idx: Int = 0

    init(_ text: String) {
        self.chars = Array(text)
    }

    var hasMoreNumberLike: Bool {
        var j = idx
        skipSeparators(from: &j)
        guard j < chars.count else { return false }
        let ch = chars[j]
        return ch.isNumber || ch == "+" || ch == "-" || ch == "."
    }

    mutating func nextCommand() -> Character? {
        skipSeparators(from: &idx)
        guard idx < chars.count else { return nil }
        let ch = chars[idx]
        if ch.isLetter {
            idx += 1
            return ch
        }
        return nil
    }

    mutating func nextFlag() -> Bool? {
        skipSeparators(from: &idx)
        guard idx < chars.count else { return nil }
        let ch = chars[idx]
        if ch == "0" || ch == "1" {
            idx += 1
            return ch == "1"
        }
        return nil
    }

    mutating func nextNumber() -> Double? {
        skipSeparators(from: &idx)
        guard idx < chars.count else { return nil }

        let start = idx
        if chars[idx] == "+" || chars[idx] == "-" {
            idx += 1
        }

        var hasDigits = false
        while idx < chars.count, chars[idx].isNumber {
            hasDigits = true
            idx += 1
        }

        if idx < chars.count, chars[idx] == "." {
            idx += 1
            while idx < chars.count, chars[idx].isNumber {
                hasDigits = true
                idx += 1
            }
        }

        guard hasDigits else {
            idx = start
            return nil
        }

        if idx < chars.count, chars[idx] == "e" || chars[idx] == "E" {
            let expPos = idx
            idx += 1
            if idx < chars.count, chars[idx] == "+" || chars[idx] == "-" {
                idx += 1
            }
            var expDigits = false
            while idx < chars.count, chars[idx].isNumber {
                expDigits = true
                idx += 1
            }
            if !expDigits {
                idx = expPos
            }
        }

        let token = String(chars[start..<idx])
        return Double(token)
    }

    private func skipSeparators(from pointer: inout Int) {
        while pointer < chars.count {
            let ch = chars[pointer]
            if ch.isWhitespace || ch == "," {
                pointer += 1
            } else {
                break
            }
        }
    }
}

/// Maps GlassDesign's 97 built-in and 11 media icon keys to native Apple SF Symbols on macOS.
/// Keeps `GlassIconParser` available as a fallback for custom/unknown SVG keys and unit tests.
public enum GlassSFSymbolMapper {
    private static let map: [String: String] = [
        // 97 Built-in icons
        "house": "house",
        "images": "photo.on.rectangle.angled",
        "album": "photo.stack",
        "layout-grid": "square.grid.2x2",
        "star": "star",
        "compass": "safari",
        "settings": "gearshape",
        "person": "person",
        "users": "person.2",
        "cloud": "cloud",
        "folder-plus": "folder.badge.plus",
        "refresh-cw": "arrow.clockwise",
        "trash": "trash",
        "arrow-left": "arrow.left",
        "search": "magnifyingglass",
        "list-filter": "line.3.horizontal.decrease",
        "grid-2x2": "square.grid.2x2",
        "list": "list.bullet",
        "square-check": "checkmark.square",
        "minus": "minus",
        "maximize": "arrow.up.left.and.arrow.down.right",
        "x": "xmark",
        "folder-open": "folder",
        "columns-2": "rectangle.split.2x1",
        "shuffle": "shuffle",
        "play": "play.fill",
        "chevron-left": "chevron.left",
        "chevron-right": "chevron.right",
        "zoom-out": "minus.magnifyingglass",
        "zoom-in": "plus.magnifyingglass",
        "fullscreen": "viewfinder",
        "undo": "arrow.uturn.backward",
        "external-link": "arrow.up.forward.square",
        "pause": "pause.fill",
        "hard-drive": "internaldrive",
        "image": "photo",
        "file-text": "doc.text",
        "folder": "folder",
        "folder-tree": "list.bullet.indent",
        "palette": "paintpalette",
        "calendar-range": "calendar",
        "star-off": "star.slash",
        "plus": "plus",
        "arrow-up": "arrow.up",
        "square-pen": "square.and.pencil",
        "arrow-up-from-line": "arrow.up.to.line",
        "rotate-cw": "arrow.clockwise",
        "rotate-ccw": "arrow.counterclockwise",
        "chevron-down": "chevron.down",
        "chevron-up": "chevron.up",
        "more": "ellipsis",
        "more-vertical": "ellipsis",
        "info": "info.circle",
        "check": "checkmark",
        "circle-check": "checkmark.circle",
        "x-circle": "xmark.circle",
        "sort": "arrow.up.arrow.down",
        "heart": "heart",
        "sparkles": "sparkles",
        "panel-left": "sidebar.left",
        "panel-right": "sidebar.right",
        "monitor": "desktopcomputer",
        "moon": "moon",
        "sun": "sun.max",
        "download": "arrow.down.to.line",
        "upload": "arrow.up.to.line",
        "clock": "clock",
        "layers": "square.3.layers.3d",
        "arrow-right": "arrow.right",
        "arrow-up-right": "arrow.up.right",
        "eye": "eye",
        "move": "arrow.up.and.down.and.arrow.left.and.right",
        "sliders": "slider.horizontal.3",
        "loader": "arrow.triangle.2.circlepath",
        "square-dashed": "square.dashed",
        "grip": "line.3.horizontal",
        "keyboard": "keyboard",
        "folder-search": "doc.text.magnifyingglass",
        "image-off": "rectangle.slash",
        "plus-circle": "plus.circle",
        "minus-circle": "minus.circle",
        "rotate": "arrow.clockwise",
        "corner-down-right": "arrow.turn.down.right",
        "lock": "lock",
        "shield": "shield",
        "volume-2": "speaker.wave.2",
        "volume-x": "speaker.slash",
        "pin": "pin",
        "puzzle": "puzzlepiece.extension",
        "globe": "globe",
        "bookmark": "bookmark",
        "triangle-alert": "exclamationmark.triangle",
        "copy": "doc.on.doc",
        "mouse-pointer": "cursorarrow",
        "printer": "printer",
        "app-window": "macwindow",
        "ban": "nosign",
        // 11 Media icons
        "media-music": "music.note",
        "media-disc": "opticaldisc",
        "media-skip-back": "backward.end.fill",
        "media-skip-forward": "forward.end.fill",
        "media-sequential": "list.number",
        "media-repeat": "repeat",
        "media-repeat-1": "repeat.1",
        "media-list-music": "music.note.list",
        "media-lyrics": "quote.bubble",
        "media-heart-filled": "heart.fill",
        "media-volume-1": "speaker.wave.1",
    ]

    public static func symbolName(for key: String) -> String? {
        map[key]
    }
}

/// Renders a native Apple SF Symbol on macOS for built-in/media GlassDesign icon keys,
/// falling back to the Rust `glass-core` 24×24 SVG parser for custom keys.
public struct GlassIcon: View {
    @Environment(\.glassTheme) private var theme
    @Environment(\.glassResources) private var resources

    private enum Source {
        case key(String)
        case system(String, Font.Weight)
    }

    private let source: Source
    private let size: CGFloat
    private let strokeWidth: CGFloat?
    private let color: Color?

    public init(
        _ key: String,
        size: CGFloat = 16,
        strokeWidth: CGFloat? = nil,
        color: Color? = nil
    ) {
        self.source = .key(key)
        self.size = size
        self.strokeWidth = strokeWidth
        self.color = color
    }

    public init(
        systemName: String,
        size: CGFloat = 16,
        weight: Font.Weight = .regular,
        color: Color? = nil
    ) {
        self.source = .system(systemName, weight)
        self.size = size
        self.strokeWidth = nil
        self.color = color
    }

    private var symbolWeight: Font.Weight {
        let w = strokeWidth ?? theme.iconStrokeWidth
        if w <= 1.35 { return .light }
        if w <= 1.75 { return .regular }
        if w <= 2.15 { return .medium }
        return .semibold
    }

    @ViewBuilder
    private func renderParsedIcon(_ parsed: GlassParsedIcon) -> some View {
        let scale = size / 24.0
        let baseStroke = strokeWidth ?? theme.iconStrokeWidth
        let effectiveStroke = baseStroke * pow(max(scale, 0.25), 0.30)
        let transform = CGAffineTransform(scaleX: scale, y: scale)
        let scaledStroke = parsed.strokePath.applying(transform)
        let scaledFill = parsed.fillPath.applying(transform)

        let canvas = Canvas(opaque: false) { context, _ in
            if !scaledFill.isEmpty {
                context.fill(scaledFill, with: .foreground)
            }
            if !scaledStroke.isEmpty {
                context.stroke(
                    scaledStroke,
                    with: .foreground,
                    style: StrokeStyle(
                        lineWidth: effectiveStroke,
                        lineCap: .round,
                        lineJoin: .round
                    )
                )
            }
        }
        // When `color` is nil, inherit environment foreground style (so native sidebar List tint/accent applies).
        Group {
            if let color {
                canvas.foregroundStyle(color)
            } else {
                canvas
            }
        }
        .frame(width: size, height: size)
        .accessibilityHidden(true)
    }

    public var body: some View {
        switch source {
        case let .key(key):
            if let customRaw = resources.resolveCustomIcon(key),
               let parsedCustom = GlassIconParser.customIcon(forRaw: customRaw) {
                renderParsedIcon(parsedCustom)
            } else if let sfName = GlassSFSymbolMapper.symbolName(for: key) {
                let image = Image(systemName: sfName)
                    .font(.system(size: size * 0.88, weight: symbolWeight))
                    .imageScale(.medium)
                    .symbolRenderingMode(.monochrome)
                    .frame(width: size, height: size, alignment: .center)
                    .accessibilityHidden(true)

                if let color {
                    image.foregroundStyle(color)
                } else {
                    image
                }
            } else if let parsed = GlassIconParser.icon(forKey: key) {
                renderParsedIcon(parsed)
            } else {
                Image(systemName: "questionmark.square.dashed")
                    .font(.system(size: size * 0.85, weight: .regular))
                    .foregroundStyle(color ?? .secondary)
                    .frame(width: size, height: size)
                    .accessibilityHidden(true)
            }

        case let .system(name, weight):
            let image = Image(systemName: name)
                .font(.system(size: size * 0.88, weight: weight))
                .frame(width: size, height: size)
                .accessibilityHidden(true)

            if let color {
                image.foregroundStyle(color)
            } else {
                image
            }
        }
    }
}
