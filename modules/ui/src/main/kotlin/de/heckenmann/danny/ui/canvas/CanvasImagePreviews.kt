/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.ui.canvas

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.IntSize
import de.heckenmann.danny.protocol.CanvasFigureSnapshot
import de.heckenmann.danny.protocol.WorkspaceFilePort
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import kotlin.math.roundToInt

private const val MAX_PREVIEW_SIDE = 512
private const val MAX_SOURCE_BYTES = 16 * 1024 * 1024
private const val MAX_SOURCE_SIDE = 8192
private const val MAX_SOURCE_PIXELS = 16_777_216L

/**
 * The workspace image path and bounded preview size for canvas placement.
 */
internal data class CanvasImagePlacement(
    /** Workspace-relative image path used to load the source. */
    val path: String,
    /** Bounded preview dimensions requested for the image. */
    val size: IntSize,
)

/**
 * PNG texture bytes and pixel dimensions prepared for canvas rendering.
 */
internal data class CanvasImageTexture(
    /** PNG-encoded texture bytes used by the canvas renderer. */
    val png: ByteArray,
    /** Pixel dimensions of the encoded texture. */
    val size: IntSize,
)

/**
 * Decoded source textures cached by workspace-relative image path.
 */
private data class CanvasImageCache(
    /**
     * Decoded source textures by workspace path. A missing key has not been loaded;
     * a cached null means reading or decoding failed and is not retried while retained.
     */
    val sources: Map<String, CanvasImageTexture?> = emptyMap(),
    /**
     * Resized textures by placement. A missing key has not been prepared;
     * a cached null means no preview could be prepared and is not retried while retained.
     */
    val textures: Map<CanvasImagePlacement, CanvasImageTexture?> = emptyMap(),
)

internal fun CanvasFigureSnapshot.imagePlacement(): CanvasImagePlacement? {
    if (type != "image") return null
    return boundedSize(width, height)?.let { CanvasImagePlacement(content, it) }
}

@Composable
internal fun rememberCanvasImageTextures(
    workspace: WorkspaceFilePort,
    figures: List<CanvasFigureSnapshot>,
): Map<CanvasImagePlacement, CanvasImageTexture?> {
    val placements =
        remember(figures) {
            figures.mapNotNull(CanvasFigureSnapshot::imagePlacement).toSet()
        }
    var cache by remember(workspace) { mutableStateOf(CanvasImageCache()) }
    LaunchedEffect(workspace, placements) {
        val paths = placements.mapTo(mutableSetOf(), CanvasImagePlacement::path)
        val sources = cache.sources.filterKeys { it in paths }.toMutableMap()
        for (path in paths - sources.keys) {
            val encoded =
                try {
                    withContext(Dispatchers.IO) { workspace.readBytes(path) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            sources[path] = encoded?.let { withContext(Dispatchers.Default) { prepareCanvasImage(it) } }
        }
        val retained = cache.textures.filterKeys { it in placements }
        val textures =
            withContext(Dispatchers.Default) {
                retained +
                    (placements - retained.keys).associateWith { placement ->
                        runCatching { sources[placement.path]?.fitTo(placement.size) }.getOrNull()
                    }
            }
        cache = CanvasImageCache(sources, textures)
    }
    return cache.textures
}

/** Fully decodes a bounded source on the background dispatcher before it reaches DrawBox. */
internal fun prepareCanvasImage(encoded: ByteArray): CanvasImageTexture? {
    if (encoded.size > MAX_SOURCE_BYTES) return null
    return try {
        Data.makeFromBytes(encoded).use { data ->
            Codec.makeFromData(data).use { codec ->
                if (codec.width !in 1..MAX_SOURCE_SIDE ||
                    codec.height !in 1..MAX_SOURCE_SIDE ||
                    codec.width.toLong() * codec.height > MAX_SOURCE_PIXELS
                ) {
                    return null
                }
                val size = checkNotNull(boundedSize(codec.width.toDouble(), codec.height.toDouble()))
                Bitmap().use { bitmap ->
                    if (!bitmap.allocN32Pixels(codec.width, codec.height)) return null
                    codec.readPixels(bitmap)
                    Image.makeFromBitmap(bitmap).use { it.asTexture(size, fit = false) }
                }
            }
        }
    } catch (_: Exception) {
        null
    }
}

/** Pads the prepared texture to match the figure rectangle without stretching its contents. */
internal fun CanvasImageTexture.fitTo(target: IntSize): CanvasImageTexture =
    if (size == target) this else Image.makeFromEncoded(png).use { it.asTexture(target, fit = true) }

private fun Image.asTexture(
    size: IntSize,
    fit: Boolean,
): CanvasImageTexture =
    Surface.makeRasterN32Premul(size.width, size.height).use { surface ->
        surface.canvas.clear(0)
        val scale = minOf(size.width.toFloat() / width, size.height.toFloat() / height)
        val drawWidth = if (fit) width * scale else size.width.toFloat()
        val drawHeight = if (fit) height * scale else size.height.toFloat()
        val destination = Rect.makeXYWH((size.width - drawWidth) / 2f, (size.height - drawHeight) / 2f, drawWidth, drawHeight)
        surface.canvas.drawImageRect(this, destination)
        surface.makeImageSnapshot().use { preview ->
            checkNotNull(preview.encodeToData(EncodedImageFormat.PNG)).use { CanvasImageTexture(it.bytes, size) }
        }
    }

private fun boundedSize(
    width: Double,
    height: Double,
): IntSize? {
    if (!width.isFinite() || !height.isFinite() || width <= 0.0 || height <= 0.0) return null
    val scale = minOf(1.0, MAX_PREVIEW_SIDE / maxOf(width, height))
    return IntSize((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1))
}
