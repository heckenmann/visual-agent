package de.heckenmann.visualagent.canvas.svg

import de.heckenmann.visualagent.protocol.MAX_CANVAS_SVG_IMPORT_BYTES
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.SAXException
import java.io.ByteArrayInputStream
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

/** Parses bounded SVG XML with external entities and resource resolution disabled. */
internal object SvgXmlReader {
    const val MAX_SOURCE_BYTES = MAX_CANVAS_SVG_IMPORT_BYTES
    const val MAX_ELEMENTS = 2_000
    const val MAX_DEPTH = 32

    fun parse(source: String): Element {
        val bytes = source.toByteArray(Charsets.UTF_8)
        require(bytes.size <= MAX_SOURCE_BYTES) { "SVG input exceeds the 1 MiB limit." }
        val factory =
            DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                setFeature("http://xml.org/sax/features/external-general-entities", false)
                setFeature("http://xml.org/sax/features/external-parameter-entities", false)
                setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
                setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "")
                setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "")
                isXIncludeAware = false
                isExpandEntityReferences = false
            }
        val document =
            try {
                factory
                    .newDocumentBuilder()
                    .apply {
                        setEntityResolver { _, _ -> throw SAXException("External SVG resources are not allowed.") }
                    }.parse(ByteArrayInputStream(bytes))
            } catch (failure: Exception) {
                throw IllegalArgumentException("SVG is malformed or contains prohibited XML features.", failure)
            }
        val root = document.documentElement
        require(root.localName == "svg" && root.namespaceURI in listOf(null, "http://www.w3.org/2000/svg")) {
            "The document root must be an SVG element."
        }
        validateTree(root, 1, intArrayOf(0))
        return root
    }

    private fun validateTree(
        element: Element,
        depth: Int,
        count: IntArray,
    ) {
        require(depth <= MAX_DEPTH) { "SVG nesting exceeds the $MAX_DEPTH element limit." }
        count[0]++
        require(count[0] <= MAX_ELEMENTS) { "SVG contains more than $MAX_ELEMENTS elements." }
        require(!element.tagName.substringAfter(':').equals("script", ignoreCase = true)) {
            "SVG scripts are not supported."
        }
        val attributes = element.attributes
        for (index in 0 until attributes.length) {
            val name = attributes.item(index).nodeName.lowercase()
            require(!name.startsWith("on")) { "SVG event handlers are not supported." }
            require(name !in setOf("href", "xlink:href", "src")) { "External SVG references are not supported." }
            require(!attributes.item(index).nodeValue.contains("url(", ignoreCase = true)) {
                "SVG resource references are not supported."
            }
        }
        var child = element.firstChild
        while (child != null) {
            if (child.nodeType == Node.ELEMENT_NODE) validateTree(child as Element, depth + 1, count)
            child = child.nextSibling
        }
    }
}
