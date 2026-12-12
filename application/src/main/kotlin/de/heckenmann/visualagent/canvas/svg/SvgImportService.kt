package de.heckenmann.visualagent.canvas.svg

import de.heckenmann.visualagent.canvas.CanvasFigureSnapshot
import org.springframework.stereotype.Service
import org.w3c.dom.Element
import org.w3c.dom.Node
import kotlin.math.min

/** Converts a bounded SVG subset into editable toolkit-neutral Canvas figures. */
@Service
class SvgImportService {
    /** Parses SVG and fits its figures inside a bounded Canvas placement rectangle. */
    fun importSvg(
        source: String,
        left: Double = 0.0,
        top: Double = 0.0,
        targetWidth: Double = 640.0,
        targetHeight: Double = 480.0,
    ): SvgImportResult {
        require(listOf(left, top, targetWidth, targetHeight).all(Double::isFinite) && targetWidth > 0 && targetHeight > 0) {
            "SVG import bounds must be finite and positive."
        }
        val root = SvgXmlReader.parse(source)
        val viewBox = numbers(root.getAttribute("viewBox"))
        val sourceWidth = viewBox.getOrNull(2) ?: number(root, "width") ?: 300.0
        val sourceHeight = viewBox.getOrNull(3) ?: number(root, "height") ?: 150.0
        require(sourceWidth > 0 && sourceHeight > 0) { "SVG dimensions must be positive." }
        val scale = min(targetWidth / sourceWidth, targetHeight / sourceHeight)
        val map =
            SvgCoordinateMap(
                viewBox.getOrNull(0) ?: 0.0,
                viewBox.getOrNull(1) ?: 0.0,
                scale,
                left + (targetWidth - sourceWidth * scale) / 2.0,
                top + (targetHeight - sourceHeight * scale) / 2.0,
            )
        val figures = mutableListOf<CanvasFigureSnapshot>()
        val warnings = linkedSetOf<String>()
        visit(root, map, figures, warnings)
        require(figures.isNotEmpty()) { "SVG contains no supported drawable elements." }
        return SvgImportResult(figures, warnings.toList())
    }

    private fun visit(
        element: Element,
        parentMap: SvgCoordinateMap,
        figures: MutableList<CanvasFigureSnapshot>,
        warnings: MutableSet<String>,
    ) {
        val name = element.localName ?: element.tagName.substringAfter(':')
        if (name in UNSUPPORTED_CONTAINERS) {
            warnings += "SVG <$name> content was skipped because Canvas cannot preserve it."
            return
        }
        val map = parentMap.withTransform(SvgStyles.localProperty(element, "transform"))
        if (map == null) warnings += "Unsupported SVG transform on <$name> was ignored."
        val coordinates = map ?: parentMap
        val opacity = SvgStyles.opacity(element, "opacity")
        val fill = SvgStyles.color(SvgStyles.property(element, "fill"), "#FF000000", opacity * SvgStyles.opacity(element, "fill-opacity"))
        val strokeValue = SvgStyles.property(element, "stroke")
        val stroke =
            strokeValue?.takeUnless { it.isBlank() || it == "none" }?.let {
                SvgStyles.color(it, "#FFF8F8F2", opacity * SvgStyles.opacity(element, "stroke-opacity"))
            }
        val rawWidth = SvgStyles.property(element, "stroke-width")?.removeSuffix("px")?.toDoubleOrNull() ?: 1.0
        val width = rawWidth.coerceAtLeast(0.0) * coordinates.fontScale()
        if (!SvgStyles.property(element, "stroke-linecap").isNullOrBlank() ||
            !SvgStyles.property(element, "stroke-linejoin").isNullOrBlank()
        ) {
            warnings += "SVG stroke cap or join styling was replaced with the Canvas default."
        }
        if (name == "g" && element.getAttribute("id").isNotBlank()) {
            warnings += "SVG group IDs were not retained; child figures remain independently editable."
        }
        figures += SvgFigureFactory.create(element, name, figures.size, coordinates, fill, stroke, width, warnings)
        var child = element.firstChild
        while (child != null) {
            if (child.nodeType == Node.ELEMENT_NODE) visit(child as Element, coordinates, figures, warnings)
            child = child.nextSibling
        }
    }

    private fun number(
        element: Element,
        name: String,
    ): Double? =
        element
            .getAttribute(name)
            .trim()
            .removeSuffix("px")
            .toDoubleOrNull()
            ?.takeIf(Double::isFinite)

    private fun numbers(source: String): List<Double> = source.trim().split(Regex("[\\s,]+")).mapNotNull(String::toDoubleOrNull)

    private companion object {
        val UNSUPPORTED_CONTAINERS =
            setOf("defs", "clipPath", "mask", "filter", "linearGradient", "radialGradient", "pattern", "marker", "style")
    }
}

/** Converted Canvas figures and reduced-fidelity warnings from one SVG import. */
data class SvgImportResult(
    val figures: List<CanvasFigureSnapshot>,
    val warnings: List<String>,
)
