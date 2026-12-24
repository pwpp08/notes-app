package io.github.pwpp08.notes.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hrm.latex.renderer.LatexAutoWrap
import com.hrm.latex.renderer.measure.rememberLatexMeasurer
import com.hrm.latex.renderer.model.LatexConfig
import com.hrm.latex.renderer.model.LatexTheme
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes

/** For replies and other long text. The design switches to the tablet's own font here. */
val ReadingType = TextStyle(fontFamily = FontFamily.Default, fontSize = 16.sp, lineHeight = 25.sp)

/** Markdown with equations. [live] is for text that is still arriving. */
@Composable
fun RichText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = ReadingType,
    color: Color = colors.ink,
    live: Boolean = false,
) {
    val blocks = remember(text, live) { markdown(text, live) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (block in blocks) when (block) {
            is Block.Text -> Words(block.words, style, color)
            is Block.Item -> Row(Modifier.padding(start = 16.dp * minOf(block.depth, 4))) {
                BasicText(block.mark, Modifier.widthIn(min = 20.dp).padding(end = 6.dp), style.copy(color = color))
                Words(block.words, style, color)
            }
            is Block.Equation -> Box(
                Modifier.fillMaxWidth().clip(NotesShapes.control).background(colors.surface).padding(horizontal = 12.dp, vertical = 16.dp),
                contentAlignment = Alignment.Center,
            ) { LatexAutoWrap(block.tex, config = equations(style, color, 1.1f)) }
            is Block.Code -> Box(
                Modifier.fillMaxWidth().clip(NotesShapes.control).background(colors.surface).horizontalScroll(rememberScrollState()).padding(12.dp),
            ) { BasicText(block.text, style = style.copy(color = color, fontFamily = FontFamily.Monospace, fontSize = style.fontSize * 0.88f)) }
            Block.Rule -> Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
        }
    }
}

@Composable
private fun equations(style: TextStyle, color: Color, larger: Float = 1f) = remember(style, color, larger) {
    LatexConfig(fontSize = style.fontSize * larger, theme = LatexTheme.light(color), accessibilityEnabled = true)
}

@Composable
private fun Words(words: List<Span>, style: TextStyle, color: Color) {
    val config = equations(style, color)
    val measurer = rememberLatexMeasurer(config)
    val linkStyle = TextLinkStyles(SpanStyle(color = colors.bubble, textDecoration = TextDecoration.Underline))
    val inline = mutableMapOf<String, InlineTextContent>()
    val shown = buildAnnotatedString {
        words.forEachIndexed { i, span ->
            if (span.math) {
                val drawn = measurer.inlineContent(span.text, config)
                if (drawn == null) append(span.text) else {
                    inline["$i"] = drawn
                    appendInlineContent("$i", span.text)
                }
                return@forEachIndexed
            }
            val look = SpanStyle(
                fontWeight = if (span.bold) FontWeight.SemiBold else null,
                fontStyle = if (span.italic) FontStyle.Italic else null,
                fontFamily = if (span.code) FontFamily.Monospace else null,
            )
            withStyle(look) {
                if (span.link == null) append(span.text) else withLink(LinkAnnotation.Url(span.link, linkStyle)) { append(span.text) }
            }
        }
    }
    BasicText(shown, style = style.copy(color = color), inlineContent = inline)
}
