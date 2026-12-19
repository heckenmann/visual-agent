/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.canvas

import kotlinx.serialization.Serializable
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.Rect
import org.jetbrains.skia.paragraph.FontCollection
import org.jetbrains.skia.paragraph.ParagraphBuilder
import org.jetbrains.skia.paragraph.ParagraphStyle
import org.jetbrains.skia.paragraph.TextStyle

/** Uses Skia paragraph layout for width-aware wrapping, shaping and font fallback. */
internal object CanvasTextRasterizer {
    fun measure(
        text: String,
        width: Double?,
        fontSize: Double = 16.0,
    ): CanvasTextLayoutMeasurement {
        require(width == null || width.isFinite() && width in 0.0..MAX_LAYOUT_WIDTH) {
            "Text layout width must be positive and no greater than $MAX_LAYOUT_WIDTH."
        }
        require(fontSize.isFinite() && fontSize in 1.0..256.0) { "Font size must be from 1 to 256." }
        FontCollection().use { fonts ->
            fonts.setDefaultFontManager(FontMgr.default)
            TextStyle().use { textStyle ->
                textStyle.fontSize = fontSize.toFloat()
                ParagraphStyle().use { style ->
                    style.textStyle = textStyle
                    ParagraphBuilder(style, fonts).use { builder ->
                        val bounded = text.take(MAX_TEXT_CHARS)
                        builder.addText(bounded)
                        builder.build().use { paragraph ->
                            paragraph.layout((width ?: MAX_LAYOUT_WIDTH).toFloat())
                            val lineCount = paragraph.lineMetrics.size
                            val measuredWidth = width ?: paragraph.maxIntrinsicWidth.toDouble()
                            return CanvasTextLayoutMeasurement(
                                width = measuredWidth,
                                height = paragraph.height.toDouble(),
                                longestLine = paragraph.longestLine.toDouble(),
                                baseline = paragraph.alphabeticBaseline.toDouble(),
                                lineCount = lineCount,
                                overflow =
                                    lineCount > MAX_RENDERED_LINES ||
                                        paragraph.longestLine > (width?.toFloat() ?: Float.MAX_VALUE) ||
                                        text.length > MAX_TEXT_CHARS,
                                truncated = text.length > MAX_TEXT_CHARS,
                            )
                        }
                    }
                }
            }
        }
    }

    fun draw(
        canvas: Canvas,
        text: String,
        bounds: Rect,
        color: Int,
    ) {
        if (bounds.width <= 0f || bounds.height <= 0f) return
        FontCollection().use { fonts ->
            fonts.setDefaultFontManager(FontMgr.default)
            TextStyle().use { textStyle ->
                textStyle.fontSize = 16f
                textStyle.color = color
                ParagraphStyle().use { style ->
                    // Match the editor's two-line wrapping/ellipsis contract, not just explicit newline characters.
                    style.maxLinesCount = 2
                    style.ellipsis = "\u2026"
                    style.textStyle = textStyle
                    ParagraphBuilder(style, fonts).use { builder ->
                        builder.addText(text.take(MAX_TEXT_CHARS))
                        builder.build().use { paragraph ->
                            paragraph.layout(bounds.width)
                            val saved = canvas.save()
                            try {
                                canvas.clipRect(bounds)
                                paragraph.paint(canvas, bounds.left, bounds.top)
                            } finally {
                                canvas.restoreToCount(saved)
                            }
                        }
                    }
                }
            }
        }
    }

    private const val MAX_TEXT_CHARS = 32_768
    private const val MAX_LAYOUT_WIDTH = 1_000_000.0
    private const val MAX_RENDERED_LINES = 2
}

/**
 * Measured text layout dimensions and shaping limits for canvas rendering.
 */
@Serializable
internal data class CanvasTextLayoutMeasurement(
    /** Requested layout width, or the paragraph's intrinsic width if unbounded by the caller. */
    val width: Double,
    /** Height of the measured paragraph after wrapping. */
    val height: Double,
    /** Width of the widest measured line after wrapping. */
    val longestLine: Double,
    /** Distance from the paragraph top to its alphabetic baseline. */
    val baseline: Double,
    /** Number of wrapped lines in the measured paragraph. */
    val lineCount: Int,
    /** Whether the text exceeded the line, width, or input-length budget. */
    val overflow: Boolean,
    /** Whether the input was shortened before shaping to stay within the character limit. */
    val truncated: Boolean,
) {
    /** Legacy accessor for the complete overflow flag, including width and input truncation. */
    val exceedsMaxLines: Boolean get() = overflow
}
