package de.heckenmann.visualagent.canvas.svg

import de.heckenmann.visualagent.canvas.CanvasPoint
import kotlin.math.max
import kotlin.math.sqrt

/** Composes SVG transforms with the importer viewBox-to-Canvas placement. */
internal data class SvgCoordinateMap(
    private val originX: Double,
    private val originY: Double,
    private val scale: Double,
    private val offsetX: Double,
    private val offsetY: Double,
    private val transform: SvgAffine = SvgAffine.IDENTITY,
) {
    val isAxisAligned: Boolean
        get() = transform.b == 0.0 && transform.c == 0.0 || transform.a == 0.0 && transform.d == 0.0

    fun withTransform(source: String?): SvgCoordinateMap? {
        val local = SvgAffine.parse(source) ?: return null
        return copy(transform = transform * local)
    }

    fun point(
        x: Double,
        y: Double,
    ): CanvasPoint {
        val transformed = transform.map(x, y)
        return CanvasPoint(offsetX + (transformed.x - originX) * scale, offsetY + (transformed.y - originY) * scale)
    }

    fun bounds(
        x: Double,
        y: Double,
        width: Double,
        height: Double,
    ): SvgBounds {
        val corners = listOf(point(x, y), point(x + width, y), point(x, y + height), point(x + width, y + height))
        val left = corners.minOf(CanvasPoint::x)
        val top = corners.minOf(CanvasPoint::y)
        val right = corners.maxOf(CanvasPoint::x)
        val bottom = corners.maxOf(CanvasPoint::y)
        return SvgBounds(left, top, max(0.0, right - left), max(0.0, bottom - top))
    }

    fun fontScale(): Double = scale * sqrt(transform.a * transform.a + transform.b * transform.b)
}

internal data class SvgBounds(
    val x: Double,
    val y: Double,
    val width: Double,
    val height: Double,
)

/** Bounded affine subset: translate, scale, rotate, and matrix. */
internal data class SvgAffine(
    val a: Double,
    val b: Double,
    val c: Double,
    val d: Double,
    val e: Double,
    val f: Double,
) {
    fun map(
        x: Double,
        y: Double,
    ) = CanvasPoint(a * x + c * y + e, b * x + d * y + f)

    operator fun times(other: SvgAffine) =
        SvgAffine(
            a * other.a + c * other.b,
            b * other.a + d * other.b,
            a * other.c + c * other.d,
            b * other.c + d * other.d,
            a * other.e + c * other.f + e,
            b * other.e + d * other.f + f,
        )

    companion object {
        val IDENTITY = SvgAffine(1.0, 0.0, 0.0, 1.0, 0.0, 0.0)
        private val transformPattern = Regex("([A-Za-z]+)\\s*\\(([^)]*)\\)")
        private val numberPattern = Regex("[-+]?(?:\\d*\\.)?\\d+(?:[eE][-+]?\\d+)?")

        fun parse(source: String?): SvgAffine? {
            if (source.isNullOrBlank()) return IDENTITY
            var result = IDENTITY
            var cursor = 0
            val matches = transformPattern.findAll(source).toList()
            if (matches.isEmpty() || matches.size > 64) return null
            for (match in matches) {
                if (!source.substring(cursor, match.range.first).all { it.isWhitespace() || it == ',' }) return null
                cursor = match.range.last + 1
                val argsText = match.groupValues[2]
                val args = mutableListOf<Double>()
                for (token in numberPattern.findAll(argsText)) args += token.value.toDoubleOrNull() ?: return null
                if (argsText.replace(numberPattern, "").any { !it.isWhitespace() && it != ',' } || args.any { !it.isFinite() }) return null
                val transform =
                    when (match.groupValues[1].lowercase()) {
                        "translate" -> if (args.size in 1..2) IDENTITY.copy(e = args[0], f = args.getOrElse(1) { 0.0 }) else return null
                        "scale" -> if (args.size in 1..2) IDENTITY.copy(a = args[0], d = args.getOrElse(1) { args[0] }) else return null
                        "rotate" -> rotation(args) ?: return null
                        "matrix" -> if (args.size == 6) SvgAffine(args[0], args[1], args[2], args[3], args[4], args[5]) else return null
                        else -> return null
                    }
                result *= transform
            }
            if (!source.substring(cursor).all { it.isWhitespace() || it == ',' }) return null
            return result
        }

        private fun rotation(args: List<Double>): SvgAffine? {
            if (args.size !in 1..3) return null
            val radians = Math.toRadians(args[0])
            val cos = kotlin.math.cos(radians)
            val sin = kotlin.math.sin(radians)
            val cx = args.getOrElse(1) { 0.0 }
            val cy = args.getOrElse(2) { 0.0 }
            return SvgAffine(cos, sin, -sin, cos, cx - cos * cx + sin * cy, cy - sin * cx - cos * cy)
        }
    }
}
