/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.canvas

import kotlin.math.pow

/**
 * The result of comparing foreground and background contrast.
 */
internal data class CanvasContrastResult(
    /** Computed contrast ratio, or null when the colors cannot be evaluated. */
    val ratio: Double? = null,
    /** Explanation of why the contrast ratio could not be calculated. */
    val unknownReason: String? = null,
)

internal object CanvasLayoutContrast {
    fun inspect(
        text: CanvasFigureSnapshot,
        textBounds: CanvasGeometryBounds,
        figures: List<CanvasFigureSnapshot>,
        boundsById: Map<String, CanvasGeometryBounds>,
    ): CanvasContrastResult {
        val foreground = parseColor(text.color) ?: return CanvasContrastResult(unknownReason = "text color is unsupported")
        val backgroundLayers =
            figures
                .asSequence()
                .filter { it.index < text.index && it.id != text.id }
                .filter { boundsById[it.id]?.intersects(textBounds) == true }
                .sortedBy(CanvasFigureSnapshot::index)
                .toList()
        val containingBaseIndex =
            backgroundLayers.indexOfFirst { figure ->
                figure.type in setOf("rectangle", "rect") &&
                    boundsById[figure.id]?.contains(textBounds) == true &&
                    (parseColor(figure.color)?.alpha ?: 0) > 0
            }
        if (containingBaseIndex < 0) return CanvasContrastResult(unknownReason = "no opaque canvas background is known")

        val base =
            parseColor(backgroundLayers[containingBaseIndex].color)
                ?: return CanvasContrastResult(unknownReason = "background color is unsupported")
        if (base.alpha != 255) return CanvasContrastResult(unknownReason = "the covering background is transparent")

        var background = base
        for (layer in backgroundLayers.drop(containingBaseIndex + 1)) {
            val layerBounds = boundsById[layer.id] ?: continue
            if (!layerBounds.intersects(textBounds)) continue
            if (layer.type !in setOf("rectangle", "rect") || !layerBounds.contains(textBounds)) {
                return CanvasContrastResult(unknownReason = "an image or partial overlay changes the text background")
            }
            val color = parseColor(layer.color) ?: return CanvasContrastResult(unknownReason = "overlay color is unsupported")
            background = composite(color, background)
        }
        return CanvasContrastResult(contrastRatio(composite(foreground, background), background))
    }

    private fun parseColor(value: String): Rgba? {
        val digits = value.removePrefix("#")
        if (digits.length != 6 && digits.length != 8) return null
        val packed = digits.toLongOrNull(16) ?: return null
        return if (digits.length == 6) {
            Rgba(255, ((packed shr 16) and 255).toInt(), ((packed shr 8) and 255).toInt(), (packed and 255).toInt())
        } else {
            Rgba(
                ((packed shr 24) and 255).toInt(),
                ((packed shr 16) and 255).toInt(),
                ((packed shr 8) and 255).toInt(),
                (packed and 255).toInt(),
            )
        }
    }

    private fun composite(
        foreground: Rgba,
        background: Rgba,
    ): Rgba {
        val alpha = foreground.alpha / 255.0
        return Rgba(
            255,
            blend(foreground.red, background.red, alpha),
            blend(foreground.green, background.green, alpha),
            blend(foreground.blue, background.blue, alpha),
        )
    }

    private fun blend(
        foreground: Int,
        background: Int,
        alpha: Double,
    ) = (foreground * alpha + background * (1.0 - alpha)).toInt()

    private fun contrastRatio(
        foreground: Rgba,
        background: Rgba,
    ): Double {
        val first = luminance(foreground)
        val second = luminance(background)
        return (maxOf(first, second) + 0.05) / (minOf(first, second) + 0.05)
    }

    private fun luminance(color: Rgba): Double {
        fun linear(value: Int): Double {
            val srgb = value / 255.0
            return if (srgb <= 0.04045) srgb / 12.92 else ((srgb + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linear(color.red) + 0.7152 * linear(color.green) + 0.0722 * linear(color.blue)
    }

    /**
     * The parsed alpha and color channels used by contrast calculations.
     */
    private data class Rgba(
        /** Alpha byte used to composite the color with its background. */
        val alpha: Int,
        /** Red component of the parsed color as an eight-bit value. */
        val red: Int,
        /** Green component of the parsed color as an eight-bit value. */
        val green: Int,
        /** Blue component of the parsed color as an eight-bit value. */
        val blue: Int,
    )
}
