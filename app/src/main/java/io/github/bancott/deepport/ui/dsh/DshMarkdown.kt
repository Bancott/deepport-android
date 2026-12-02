package io.github.bancott.deepport.ui.dsh

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.bancott.deepport.ui.theme.DsText
import io.github.bancott.deepport.ui.theme.DsTheme

/** 轻量 Markdown：围栏代码块 + 行内代码/加粗，够远程对话阅读。 */
@Composable
fun DshMarkdown(text: String, modifier: Modifier = Modifier) {
    val colors = DsTheme.colors
    val segments = rememberSegments(text)
    Column(modifier) {
        segments.forEach { segment ->
            if (segment.code) {
                SelectionContainer {
                    Text(
                        text = segment.text.trimEnd('\n'),
                        style = DsText.caption.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                        color = colors.textPrimary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .background(colors.surface2, RoundedCornerShape(10.dp))
                            .padding(10.dp),
                    )
                }
            } else if (segment.text.isNotBlank()) {
                SelectionContainer {
                    Text(
                        text = inline(segment.text, colors.textPrimary, colors.primary, colors.surface2),
                        style = DsText.body.copy(fontSize = 15.sp),
                        color = colors.textPrimary,
                    )
                }
            }
        }
    }
}

private data class Segment(val text: String, val code: Boolean)

private fun rememberSegments(text: String): List<Segment> {
    val out = ArrayList<Segment>()
    val buffer = StringBuilder()
    var inCode = false
    for (line in text.split('\n')) {
        if (line.trimStart().startsWith("```")) {
            if (inCode) {
                out += Segment(buffer.toString(), true)
                buffer.clear()
            } else {
                if (buffer.isNotEmpty()) {
                    out += Segment(buffer.toString(), false)
                    buffer.clear()
                }
            }
            inCode = !inCode
            continue
        }
        buffer.append(line).append('\n')
    }
    if (buffer.isNotEmpty()) out += Segment(buffer.toString(), inCode)
    return out
}

private fun inline(text: String, fg: Color, accent: Color, codeBg: Color): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        when {
            text.startsWith("**", i) -> {
                val end = text.indexOf("**", i + 2)
                if (end > 0) {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(text.substring(i + 2, end)) }
                    i = end + 2
                } else {
                    append(text[i]); i++
                }
            }
            text[i] == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end > i) {
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace, color = accent, background = codeBg)) {
                        append(text.substring(i + 1, end))
                    }
                    i = end + 1
                } else {
                    append(text[i]); i++
                }
            }
            else -> {
                append(text[i]); i++
            }
        }
    }
}
