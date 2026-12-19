/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.agent.tools.canvas

import de.heckenmann.danny.agent.tools.api.CanvasToolPort
import de.heckenmann.danny.agent.tools.api.ToolResult
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.util.Base64

/** Bounded projections and revision-bound paging for model-facing canvas reads. */
internal object CanvasToolQuery {
    private const val DEFAULT_PAGE_SIZE = 40
    private const val MAX_PAGE_SIZE = 100
    private const val MAX_RESULT_CHARACTERS = 28_000
    private const val MAX_TEXT_CHARACTERS = 2_000
    private const val MAX_SUMMARY_TEXT_CHARACTERS = 160
    private const val MAX_STROKE_POINTS = 256
    private val allowedFields =
        setOf(
            "id",
            "index",
            "type",
            "x",
            "y",
            "width",
            "height",
            "content",
            "color",
            "strokeWidth",
            "points",
            "strokeColor",
            "rotation",
            "bend",
            "startBinding",
            "endBinding",
            "strokeStyle",
            "mindMapId",
            "mindMapNodeId",
            "mindMapRole",
            "displayName",
            "groupId",
        )
    private val json = Json { encodeDefaults = true }

    fun isRequested(input: JsonObject): Boolean = input["query"] is JsonObject

    fun execute(
        canvas: CanvasToolPort,
        input: JsonObject,
    ): ToolResult {
        val source = json.parseToJsonElement(canvas.snapshot()).jsonObject
        return query(source, input["query"]?.jsonObject ?: JsonObject(emptyMap()))
    }

    fun query(
        snapshot: JsonObject,
        input: JsonObject,
    ): ToolResult {
        val detail = input.stringValue("detail") ?: "full"
        require(detail in setOf("summary", "selected", "full")) { "detail must be summary, selected or full." }
        val requestedFields =
            input["fields"]
                ?.jsonArray
                ?.map { it.jsonPrimitive.content }
                ?.toSet()
                .orEmpty()
        if (detail == "selected") require(requestedFields.isNotEmpty()) { "Provide fields when detail is selected." }
        require(requestedFields.all { it in allowedFields }) { "fields contains an unsupported canvas field." }
        require(input.stringValue("order") == null || input.stringValue("order") in setOf("drawOrder", "id")) {
            "order must be drawOrder or id."
        }

        val revision = snapshot.longValue("revision") ?: 0L
        val documentId = snapshot.stringValue("documentId").orEmpty()
        val figures = snapshot["figures"]?.jsonArray.orEmpty()
        val selected =
            snapshot["selectedFigureIndices"]
                ?.jsonArray
                ?.mapNotNull { it.jsonPrimitive.intOrNull }
                ?.toSet()
                .orEmpty()
        val ids = input["ids"]?.jsonArray?.map { it.jsonPrimitive.content }?.toSet()
        val types = input["types"]?.jsonArray?.map { it.jsonPrimitive.content.lowercase() }?.toSet()
        val name =
            input
                .stringValue("nameContains")
                ?.trim()
                ?.lowercase()
                ?.takeIf { it.isNotEmpty() }
        val region = input["filterBounds"]?.jsonObject
        val freeSpace = input["freeSpace"]?.jsonObject
        val includeGeometryValue = input["includeGeometry"]?.jsonPrimitive?.booleanOrNull
        require("includeGeometry" !in input || includeGeometryValue != null) { "includeGeometry must be a boolean." }
        val includeGeometry = includeGeometryValue == true || freeSpace != null
        val geometry = if (includeGeometry) CanvasGeometry.describe(snapshot, freeSpace) else null
        val ordered =
            figures
                .map { it.jsonObject }
                .filter { figure ->
                    (ids == null || figure.stringValue("id") in ids) &&
                        (types == null || figure.stringValue("type")?.lowercase() in types) &&
                        (input.booleanValue("selectionOnly") != true || figure.intValue("index") in selected) &&
                        (
                            name == null ||
                                listOfNotNull(figure.stringValue("displayName"), figure.stringValue("content"))
                                    .any { it.lowercase().contains(name) }
                        ) &&
                        (region == null || intersects(figure, region))
                }.let { matches ->
                    if (input.stringValue("order") == "id") {
                        matches.sortedBy { it.stringValue("id").orEmpty() }
                    } else {
                        matches.sortedBy { it.intValue("index") ?: Int.MAX_VALUE }
                    }
                }
        val queryKey = queryKey(input)
        val offset = input.stringValue("cursor")?.let { decodeCursor(it, revision, documentId, queryKey) } ?: 0
        require(offset <= ordered.size) { "Cursor no longer matches this canvas query. Call get again." }
        val pageSize =
            (input.intValue("limit") ?: DEFAULT_PAGE_SIZE).also {
                require(it in 1..MAX_PAGE_SIZE) { "limit must be between 1 and $MAX_PAGE_SIZE." }
            }
        val projected = mutableListOf<JsonObject>()
        var index = offset
        var anyTruncated = false
        while (index < ordered.size && projected.size < pageSize) {
            val (item, wasTruncated) = project(ordered[index], detail, requestedFields, includeGeometry)
            val candidate =
                response(
                    snapshot,
                    revision,
                    documentId,
                    ordered.size,
                    projected + item,
                    null,
                    false,
                    anyTruncated || wasTruncated,
                    geometry,
                )
            if (candidate.toString().length > MAX_RESULT_CHARACTERS && projected.isNotEmpty()) break
            projected += item
            anyTruncated = anyTruncated || wasTruncated
            index++
        }
        val hasMore = index < ordered.size
        val next = if (hasMore) encodeCursor(revision, documentId, index, queryKey) else null
        val result = response(snapshot, revision, documentId, ordered.size, projected, next, hasMore, anyTruncated, geometry)
        return ToolResult(CanvasToolConstants.TOOL_ID, true, result.toString(), data = result)
    }

    private fun project(
        figure: JsonObject,
        detail: String,
        fields: Set<String>,
        includeGeometry: Boolean,
    ): Pair<JsonObject, Boolean> {
        val requested =
            when (detail) {
                "summary" -> allowedFields - setOf("points", "bend")
                "selected" -> fields + setOf("id", "index")
                else -> allowedFields
            }
        var truncated = false
        val result =
            buildJsonObject {
                requested.forEach { field ->
                    val value = figure[field] ?: return@forEach
                    when {
                        field == "points" -> {
                            val points = value.jsonArray
                            val clipped = points.take(MAX_STROKE_POINTS)
                            put(field, JsonArray(clipped))
                            if (points.size > clipped.size) {
                                put("pointCount", JsonPrimitive(points.size))
                                put("pointsTruncated", JsonPrimitive(true))
                                truncated = true
                            }
                        }
                        value is JsonPrimitive && value.isString -> {
                            val content = value.jsonPrimitive.content
                            val limit = if (detail == "summary") MAX_SUMMARY_TEXT_CHARACTERS else MAX_TEXT_CHARACTERS
                            val safeContent = content.take(limit)
                            put(field, JsonPrimitive(safeContent))
                            if (content.length > safeContent.length) truncated = true
                        }
                        else -> put(field, value)
                    }
                }
                if (includeGeometry) put("bounds", CanvasGeometry.figureBoundsJson(figure))
            }
        return result to truncated
    }

    private fun response(
        snapshot: JsonObject,
        revision: Long,
        documentId: String,
        total: Int,
        figures: List<JsonObject>,
        nextCursor: String?,
        hasMore: Boolean,
        truncated: Boolean,
        geometry: JsonObject?,
    ): JsonObject =
        buildJsonObject {
            put("documentId", documentId)
            put("revision", revision)
            put("figureCount", snapshot.intValue("figureCount") ?: total)
            put("figures", JsonArray(figures))
            geometry?.let { put("geometry", it) }
            put(
                "query",
                buildJsonObject {
                    put("total", total)
                    put("returned", figures.size)
                    put("truncated", hasMore || truncated)
                    if (nextCursor != null) put("nextCursor", nextCursor)
                },
            )
        }

    private fun queryKey(input: JsonObject): String {
        val relevant =
            input.filterKeys {
                it in
                    setOf(
                        "detail",
                        "fields",
                        "ids",
                        "types",
                        "selectionOnly",
                        "nameContains",
                        "filterBounds",
                        "order",
                        "includeGeometry",
                        "freeSpace",
                    )
            }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(relevant.toString().toByteArray())
    }

    private fun encodeCursor(
        revision: Long,
        documentId: String,
        offset: Int,
        queryKey: String,
    ): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(
            json.encodeToString(Cursor(revision, documentId, offset, queryKey)).toByteArray(),
        )

    private fun decodeCursor(
        cursor: String,
        revision: Long,
        documentId: String,
        queryKey: String,
    ): Int {
        val decoded =
            runCatching { json.decodeFromString<Cursor>(Base64.getUrlDecoder().decode(cursor).decodeToString()) }
                .getOrElse { error("Cursor is invalid. Call get again.") }
        require(decoded.revision == revision && decoded.documentId == documentId && decoded.queryKey == queryKey) {
            "Canvas changed or query filters differ. Call get again for a fresh cursor."
        }
        return decoded.offset
    }

    private fun intersects(
        figure: JsonObject,
        region: JsonObject,
    ): Boolean {
        val x = region.doubleValue("x") ?: error("region.x is required.")
        val y = region.doubleValue("y") ?: error("region.y is required.")
        val width = region.doubleValue("width") ?: error("region.width is required.")
        val height = region.doubleValue("height") ?: error("region.height is required.")
        require(width > 0 && height > 0) { "region width and height must be positive." }
        val fx = figure.doubleValue("x") ?: return false
        val fy = figure.doubleValue("y") ?: return false
        val fw = figure.doubleValue("width") ?: return false
        val fh = figure.doubleValue("height") ?: return false
        return fx <= x + width && fy <= y + height && fx + fw >= x && fy + fh >= y
    }

    private fun JsonObject.stringValue(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull

    private fun JsonObject.intValue(key: String): Int? = this[key]?.jsonPrimitive?.intOrNull

    private fun JsonObject.longValue(key: String): Long? = this[key]?.jsonPrimitive?.longOrNull

    private fun JsonObject.doubleValue(key: String): Double? = this[key]?.jsonPrimitive?.doubleOrNull

    private fun JsonObject.booleanValue(key: String): Boolean? = this[key]?.jsonPrimitive?.booleanOrNull

    /**
     * The revision and row position used to continue a canvas query page.
     */
    @kotlinx.serialization.Serializable
    private data class Cursor(
        /** Snapshot revision to which the pagination position applies. */
        val revision: Long,
        /** Identity of the canvas document originally queried. */
        val documentId: String,
        /** Offset used to resume reading the filtered results. */
        val offset: Int,
        /** Query identity used to reject a cursor from another filter. */
        val queryKey: String,
    )
}
