package de.heckenmann.visualagent.canvas.svg

import org.w3c.dom.Element
import org.w3c.dom.Node
import kotlin.math.roundToInt

/** Resolves the presentation-attribute and inline-style subset supported by Canvas import. */
internal object SvgStyles {
    private val namedColors =
        mapOf(
            "black" to "#FF000000",
            "white" to "#FFFFFFFF",
            "red" to "#FFFF0000",
            "green" to "#FF008000",
            "blue" to "#FF0000FF",
            "yellow" to "#FFFFFF00",
            "orange" to "#FFFFA500",
            "purple" to "#FF800080",
            "gray" to "#FF808080",
            "grey" to "#FF808080",
            "cyan" to "#FF00FFFF",
            "magenta" to "#FFFF00FF",
            "transparent" to "#00000000",
        )

    fun property(
        element: Element,
        name: String,
    ): String? {
        var current: Node? = element
        while (current is Element) {
            localProperty(current, name)?.let { return it }
            current = current.parentNode
        }
        return null
    }

    fun opacity(
        element: Element,
        propertyName: String,
    ): Double {
        var current: Node? = element
        var result = 1.0
        while (current is Element) {
            val value = localProperty(current, propertyName)?.toDoubleOrNull()
            if (value != null && value.isFinite()) result *= value.coerceIn(0.0, 1.0)
            current = current.parentNode
        }
        return result
    }

    fun localProperty(
        element: Element,
        name: String,
    ): String? {
        val style =
            element
                .getAttribute("style")
                .split(';')
                .mapNotNull { declaration ->
                    val parts = declaration.split(':', limit = 2)
                    if (parts.size == 2 && parts[0].trim().equals(name, ignoreCase = true)) parts[1].trim() else null
                }.lastOrNull()
        if (!style.isNullOrBlank()) return style
        return element.getAttribute(name).trim().takeIf(String::isNotEmpty)
    }

    fun color(
        source: String?,
        fallback: String,
        opacity: Double,
    ): String {
        val value = source?.trim()?.lowercase().orEmpty()
        if (value == "none") return "#00000000"
        val argb = namedColors[value] ?: parseColor(value) ?: return fallback
        val alpha = argb.substring(1, 3).toIntOrNull(16) ?: 255
        val adjustedAlpha = (alpha * opacity.coerceIn(0.0, 1.0)).roundToInt().coerceIn(0, 255)
        return "#%02X%s".format(adjustedAlpha, argb.drop(3))
    }

    private fun parseColor(value: String): String? {
        if (value.startsWith('#')) {
            val digits = value.drop(1)
            return when (digits.length) {
                3 -> "#FF" + digits.map { "$it$it" }.joinToString("").uppercase()
                4 ->
                    "#${digits[3]}${digits[3]}" +
                        digits
                            .take(3)
                            .map { "$it$it" }
                            .joinToString("")
                            .uppercase()
                6 -> "#FF${digits.uppercase()}"
                8 -> "#${digits.takeLast(2)}${digits.take(6)}".uppercase()
                else -> null
            }
        }
        val components =
            Regex("rgba?\\(([^)]+)\\)")
                .matchEntire(value)
                ?.groupValues
                ?.get(1)
                ?.split(',') ?: return null
        if (components.size !in 3..4) return null
        val channels =
            components.take(3).map { component ->
                component
                    .trim()
                    .removeSuffix("%")
                    .toDoubleOrNull()
                    ?.let { number ->
                        if (component.trim().endsWith('%')) (number * 2.55).roundToInt() else number.roundToInt()
                    }?.coerceIn(0, 255) ?: return null
            }
        val alpha =
            components
                .getOrNull(3)
                ?.trim()
                ?.toDoubleOrNull()
                ?.let { (it * 255).roundToInt() }
                ?.coerceIn(0, 255) ?: 255
        return "#%02X%02X%02X%02X".format(alpha, channels[0], channels[1], channels[2])
    }
}
