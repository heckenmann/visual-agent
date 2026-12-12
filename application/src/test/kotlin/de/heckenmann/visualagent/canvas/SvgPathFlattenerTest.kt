package de.heckenmann.visualagent.canvas

import de.heckenmann.visualagent.canvas.svg.SvgPathFlattener
import de.heckenmann.visualagent.canvas.svg.SvgXmlReader
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SvgPathFlattenerTest {
    @Test
    fun `imports supported SVG primitives as editable Canvas figures`() {
        val result =
            de.heckenmann.visualagent.canvas.svg.SvgImportService().importSvg(
                """<svg viewBox="0 0 100 50"><rect x="10" y="10" width="20" height="12" fill="#ff0000"/><circle cx="60" cy="20" r="8"/><path d="M 5 40 C 20 20 30 50 45 40" stroke="#0000ff" fill="none"/></svg>""",
                targetWidth = 200.0,
                targetHeight = 100.0,
            )

        assertEquals(listOf("rect", "circle", "stroke"), result.figures.map { it.type })
        assertEquals("#FFFF0000", result.figures.first().color)
        assertEquals(
            13,
            result.figures
                .last()
                .points.size,
        )
    }

    @Test
    fun `inherits group styles and retains opacity and shorthand colors`() {
        val result =
            de.heckenmann.visualagent.canvas.svg.SvgImportService().importSvg(
                """<svg viewBox="0 0 20 20"><g fill="#f00" opacity="0.5"><rect style="fill: rgb(0,0,255)" width="10" height="10"/></g></svg>""",
            )

        assertEquals("#800000FF", result.figures.single().color)
        assertTrue(result.warnings.isEmpty())
    }

    @Test
    fun `keeps multiple path subpaths as separate editable figures`() {
        val result =
            de.heckenmann.visualagent.canvas.svg.SvgImportService().importSvg(
                """<svg viewBox="0 0 20 20"><path d="M1 1 L2 2 M10 10 L12 12" fill="none" stroke="#f00"/></svg>""",
            )

        assertEquals(2, result.figures.size)
        assertEquals(listOf(0, 1), result.figures.map { it.index })
        assertEquals(
            CanvasPoint(0.0, 0.0),
            result.figures
                .first()
                .points
                .first(),
        )
        assertEquals(
            CanvasPoint(0.0, 0.0),
            result.figures
                .last()
                .points
                .first(),
        )
    }

    @Test
    fun `composes group and element translate scale and rotation transforms`() {
        val result =
            de.heckenmann.visualagent.canvas.svg.SvgImportService().importSvg(
                """<svg viewBox="0 0 100 100"><g transform="translate(5 5)"><rect transform="scale(2)" x="1" y="2" width="10" height="5"/><path transform="rotate(90)" d="M10 10 L20 10" fill="none" stroke="red"/></g></svg>""",
                targetWidth = 100.0,
                targetHeight = 100.0,
            )

        assertEquals(7.0, result.figures.first().x)
        assertEquals(9.0, result.figures.first().y)
        assertEquals(20.0, result.figures.first().width)
        assertEquals(10.0, result.figures.first().height)
        assertEquals(1.0, result.figures.last().width)
        assertEquals(10.0, result.figures.last().height)
        assertEquals(-5.0, result.figures.last().x)
        assertEquals(15.0, result.figures.last().y)
        assertTrue(result.warnings.isEmpty())
    }

    @Test
    fun `flattens absolute and relative line and curve commands`() {
        val points = SvgPathFlattener.flatten("M 10 20 l 10 0 h 5 v 5 q 5 5 10 0 t 10 0 c 1 1 2 2 3 3 s 2 2 3 3")

        assertEquals(CanvasPoint(10.0, 20.0), points.first())
        assertEquals(CanvasPoint(25.0, 25.0), points[3])
        assertEquals(CanvasPoint(51.0, 31.0), points.last())
        assertTrue(points.size > 30)
    }

    @Test
    fun `flattens arcs and closes subpaths`() {
        val points = SvgPathFlattener.flatten("M0 0 A10 10 0 0 1 20 0 Z")

        assertEquals(CanvasPoint(0.0, 0.0), points.first())
        assertEquals(CanvasPoint(0.0, 0.0), points.last())
        assertTrue(points.size >= 4)
    }

    @Test
    fun `rejects external entities scripts and resource references`() {
        val entitySvg = "<!DOCTYPE svg [<!ENTITY x SYSTEM 'file:///etc/passwd'>]><svg>&x;</svg>"
        assertThrows(IllegalArgumentException::class.java) { SvgXmlReader.parse(entitySvg) }
        assertThrows(IllegalArgumentException::class.java) { SvgXmlReader.parse("<svg><script>alert(1)</script></svg>") }
        assertThrows(IllegalArgumentException::class.java) { SvgXmlReader.parse("<svg><image href='file:///tmp/x'/></svg>") }
    }

    @Test
    fun `rejects excessive nesting and malformed paths`() {
        val nested = "<svg>" + "<g>".repeat(SvgXmlReader.MAX_DEPTH) + "</g>".repeat(SvgXmlReader.MAX_DEPTH) + "</svg>"
        assertThrows(IllegalArgumentException::class.java) { SvgXmlReader.parse(nested) }
        assertThrows(IllegalArgumentException::class.java) { SvgPathFlattener.flatten("M 0") }
        assertThrows(IllegalArgumentException::class.java) { SvgPathFlattener.flatten("M 0 0 X 1 1") }
    }

    @Test
    fun `rejects SVG input above the shared byte limit`() {
        val oversized = "<svg>" + " ".repeat(SvgXmlReader.MAX_SOURCE_BYTES) + "</svg>"

        assertThrows(IllegalArgumentException::class.java) { SvgXmlReader.parse(oversized) }
    }
}
