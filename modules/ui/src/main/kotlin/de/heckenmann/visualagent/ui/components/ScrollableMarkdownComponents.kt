package de.heckenmann.visualagent.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.mikepenz.markdown.compose.LocalMarkdownColors
import com.mikepenz.markdown.compose.LocalMarkdownDimens
import com.mikepenz.markdown.compose.LocalMarkdownPadding
import com.mikepenz.markdown.compose.components.MarkdownComponentModel
import com.mikepenz.markdown.compose.components.markdownComponents
import com.mikepenz.markdown.compose.elements.MarkdownCodeBackground
import com.mikepenz.markdown.compose.elements.MarkdownCodeBlock
import com.mikepenz.markdown.compose.elements.MarkdownCodeFence
import com.mikepenz.markdown.compose.elements.MarkdownTable
import com.mikepenz.markdown.compose.elements.MarkdownTableHeader
import com.mikepenz.markdown.compose.elements.MarkdownTableRow
import com.mikepenz.markdown.compose.elements.material.MarkdownBasicText
import com.mikepenz.markdown.m3.elements.MarkdownCheckBox
import org.intellij.markdown.ast.findChildOfType
import org.intellij.markdown.flavours.gfm.GFMElementTypes.HEADER
import org.intellij.markdown.flavours.gfm.GFMTokenTypes.CELL

/** Reuses the Markdown renderer's parsing, styling, and cell rendering with visible overflow controls. */
internal val scrollableMarkdownComponents =
    markdownComponents(
        codeFence = { MarkdownCodeFence(it.content, it.node, it.typography.code, block = ::scrollableMarkdownCode) },
        codeBlock = { MarkdownCodeBlock(it.content, it.node, it.typography.code, block = ::scrollableMarkdownCode) },
        table = { scrollableMarkdownTable(it) },
        checkbox = { MarkdownCheckBox(it.content, it.node, it.typography.text) },
    )

@Composable
private fun scrollableMarkdownCode(
    code: String,
    language: String?,
    style: TextStyle,
) {
    val scroll = rememberScrollState()
    MarkdownCodeBackground(
        color = LocalMarkdownColors.current.codeBackground,
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        shape = RoundedCornerShape(LocalMarkdownDimens.current.codeBackgroundCornerSize),
        language = language,
        code = code,
    ) {
        HorizontalScrollViewport(scroll, "Code block scrollbar") {
            MarkdownBasicText(
                text = AnnotatedString(code),
                style = style,
                modifier = Modifier.horizontalScroll(scroll).padding(LocalMarkdownPadding.current.codeBlock),
            )
        }
    }
}

@Composable
private fun scrollableMarkdownTable(model: MarkdownComponentModel) {
    val columns =
        remember(model.node) {
            model.node
                .findChildOfType(HEADER)
                ?.children
                ?.count { it.type == CELL } ?: 0
        }
    val naturalWidth = LocalMarkdownDimens.current.tableCellWidth * columns
    val scroll = rememberScrollState()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val contentWidth = maxOf(maxWidth, naturalWidth)
        HorizontalScrollViewport(scroll, "Markdown table scrollbar") {
            // Give the library the complete row width so its internal scroll has no overflow.
            Box(Modifier.horizontalScroll(scroll).width(contentWidth)) {
                MarkdownTable(
                    content = model.content,
                    node = model.node,
                    style = model.typography.table,
                    headerBlock = { content, header, width, style ->
                        MarkdownTableHeader(content, header, width, style, maxLines = Int.MAX_VALUE)
                    },
                    rowBlock = { content, row, width, style ->
                        MarkdownTableRow(content, row, width, style, maxLines = Int.MAX_VALUE)
                    },
                )
            }
        }
    }
}
