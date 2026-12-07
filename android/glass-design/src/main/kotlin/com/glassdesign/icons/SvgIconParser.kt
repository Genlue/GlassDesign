package com.glassdesign.icons

/**
 * Pure-Kotlin representation of SVG primitives parsed from Rust UniFFI `iconSvgPath(key)` fragments
 * in a `24×24` viewBox (`<path>`, `<circle>`, `<rect>`, `<line>`, `<polyline>`, `<polygon>`).
 */
sealed interface SvgPrimitive {
    val fillCurrentColor: Boolean
    val strokeNone: Boolean

    data class Path(
        val d: String,
        override val fillCurrentColor: Boolean = false,
        override val strokeNone: Boolean = false,
    ) : SvgPrimitive

    data class Circle(
        val cx: Float,
        val cy: Float,
        val r: Float,
        override val fillCurrentColor: Boolean = false,
        override val strokeNone: Boolean = false,
    ) : SvgPrimitive

    data class Rect(
        val x: Float,
        val y: Float,
        val width: Float,
        val height: Float,
        val rx: Float = 0f,
        val ry: Float = 0f,
        override val fillCurrentColor: Boolean = false,
        override val strokeNone: Boolean = false,
    ) : SvgPrimitive

    data class Line(
        val x1: Float,
        val y1: Float,
        val x2: Float,
        val y2: Float,
        override val fillCurrentColor: Boolean = false,
        override val strokeNone: Boolean = false,
    ) : SvgPrimitive

    data class Polyline(
        val points: List<Pair<Float, Float>>,
        val closed: Boolean,
        override val fillCurrentColor: Boolean = false,
        override val strokeNone: Boolean = false,
    ) : SvgPrimitive
}

data class PathCommandToken(
    val command: Char,
    val args: List<Float>,
)

object SvgIconParser {
    private val tagRegex = Regex("""<(\w+)([^>]*)/>""")
    private val attrRegex = Regex("""([a-zA-Z0-9_-]+)\s*=\s*"([^"]*)"""")
    private val numberRegex = Regex("""[-+]?(?:\d*\.\d+|\d+\.?)(?:[eE][-+]?\d+)?""")
    private val cmdTokenRegex = Regex("""([a-zA-Z])|([-+]?(?:\d*\.\d+|\d+\.?)(?:[eE][-+]?\d+)?)""")

    fun parseFragment(svgFragment: String): List<SvgPrimitive> {
        if (svgFragment.isBlank()) return emptyList()
        val primitives = mutableListOf<SvgPrimitive>()
        for (match in tagRegex.findAll(svgFragment)) {
            val tag = match.groupValues[1].lowercase()
            val attrsRaw = match.groupValues[2]
            val attrs = buildMap {
                for (attrMatch in attrRegex.findAll(attrsRaw)) {
                    put(attrMatch.groupValues[1].lowercase(), attrMatch.groupValues[2])
                }
            }
            val fillCurrent = attrs["fill"] == "currentColor"
            val strokeNone = attrs["stroke"] == "none"

            when (tag) {
                "path" -> {
                    val d = attrs["d"]?.takeIf { it.isNotBlank() } ?: continue
                    primitives.add(SvgPrimitive.Path(d, fillCurrent, strokeNone))
                }
                "circle" -> {
                    val cx = attrs["cx"]?.toFloatOrNull() ?: 0f
                    val cy = attrs["cy"]?.toFloatOrNull() ?: 0f
                    val r = attrs["r"]?.toFloatOrNull() ?: continue
                    primitives.add(SvgPrimitive.Circle(cx, cy, r, fillCurrent, strokeNone))
                }
                "rect" -> {
                    val x = attrs["x"]?.toFloatOrNull() ?: 0f
                    val y = attrs["y"]?.toFloatOrNull() ?: 0f
                    val w = attrs["width"]?.toFloatOrNull() ?: continue
                    val h = attrs["height"]?.toFloatOrNull() ?: continue
                    val rx = attrs["rx"]?.toFloatOrNull() ?: attrs["ry"]?.toFloatOrNull() ?: 0f
                    val ry = attrs["ry"]?.toFloatOrNull() ?: rx
                    primitives.add(SvgPrimitive.Rect(x, y, w, h, rx, ry, fillCurrent, strokeNone))
                }
                "line" -> {
                    val x1 = attrs["x1"]?.toFloatOrNull() ?: 0f
                    val y1 = attrs["y1"]?.toFloatOrNull() ?: 0f
                    val x2 = attrs["x2"]?.toFloatOrNull() ?: 0f
                    val y2 = attrs["y2"]?.toFloatOrNull() ?: 0f
                    primitives.add(SvgPrimitive.Line(x1, y1, x2, y2, fillCurrent, strokeNone))
                }
                "polyline", "polygon" -> {
                    val pts = parsePoints(attrs["points"].orEmpty())
                    if (pts.isNotEmpty()) {
                        primitives.add(
                            SvgPrimitive.Polyline(
                                points = pts,
                                closed = tag == "polygon",
                                fillCurrentColor = fillCurrent,
                                strokeNone = strokeNone,
                            ),
                        )
                    }
                }
            }
        }
        return primitives
    }

    fun parsePoints(raw: String): List<Pair<Float, Float>> {
        val nums = numberRegex.findAll(raw).mapNotNull { it.value.toFloatOrNull() }.toList()
        val pairs = ArrayList<Pair<Float, Float>>(nums.size / 2)
        var i = 0
        while (i + 1 < nums.size) {
            pairs.add(nums[i] to nums[i + 1])
            i += 2
        }
        return pairs
    }

    /**
     * Tokenizes an SVG path `d` attribute into structured command + numeric argument groups.
     * Supports standard SVG path commands (`M, m, L, l, H, h, V, v, C, c, S, s, Q, q, T, t, A, a, Z, z`)
     * including concatenated negative signs and flag sequences.
     */
    fun tokenizePathData(d: String): List<PathCommandToken> {
        if (d.isBlank()) return emptyList()
        val out = mutableListOf<PathCommandToken>()
        var currentCmd: Char? = null
        val currentArgs = mutableListOf<Float>()

        fun flush() {
            val cmd = currentCmd ?: return
            out.add(PathCommandToken(cmd, currentArgs.toList()))
            currentArgs.clear()
        }

        for (match in cmdTokenRegex.findAll(d)) {
            val cmdPart = match.groupValues[1]
            if (cmdPart.isNotEmpty()) {
                flush()
                currentCmd = cmdPart[0]
            } else {
                val num = match.groupValues[2].toFloatOrNull() ?: continue
                currentArgs.add(num)
            }
        }
        flush()
        return out
    }
}
