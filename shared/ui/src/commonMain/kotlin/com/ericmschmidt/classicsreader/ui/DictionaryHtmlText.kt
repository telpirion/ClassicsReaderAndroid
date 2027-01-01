package com.ericmschmidt.classicsreader.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

private val HTML_TAG_REGEX = Regex("<(/?)([a-zA-Z0-9]+)([^>]*)>")
private val HTML_ENTITY_REGEX = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z]+);")

/** Parses lightweight dictionary `body_html` (`<b>`, `<i>`, `<em>`, `<br>`, `<p>`) into styled Compose text. */
fun formatDictionaryHtml(
    html: String,
    accentColor: Color,
    mutedColor: Color,
): AnnotatedString = buildAnnotatedString {
    var boldDepth = 0
    var italicDepth = 0
    var cursor = 0

    fun emitText(raw: String) {
        val decoded = decodeHtmlEntities(raw)
        if (decoded.isEmpty()) return
        val style = when {
            boldDepth > 0 && italicDepth > 0 -> SpanStyle(fontWeight = FontWeight.SemiBold, fontStyle = FontStyle.Italic, color = accentColor)
            boldDepth > 0 -> SpanStyle(fontWeight = FontWeight.SemiBold, color = accentColor)
            italicDepth > 0 -> SpanStyle(fontStyle = FontStyle.Italic, color = mutedColor)
            else -> null
        }
        if (style != null) {
            pushStyle(style)
            append(decoded)
            pop()
        } else {
            append(decoded)
        }
    }

    for (match in HTML_TAG_REGEX.findAll(html)) {
        if (match.range.first > cursor) {
            emitText(html.substring(cursor, match.range.first))
        }
        val isClosing = match.groupValues[1] == "/"
        when (match.groupValues[2].lowercase()) {
            "b", "strong" -> boldDepth = (if (isClosing) boldDepth - 1 else boldDepth + 1).coerceAtLeast(0)
            "i", "em", "cite" -> italicDepth = (if (isClosing) italicDepth - 1 else italicDepth + 1).coerceAtLeast(0)
            "br" -> append('\n')
            "p", "div", "li" -> {
                if (isClosing && length > 0 && !toString().endsWith('\n')) {
                    append("\n\n")
                }
            }
        }
        cursor = match.range.last + 1
    }
    if (cursor < html.length) {
        emitText(html.substring(cursor))
    }
}

private fun decodeHtmlEntities(input: String): String {
    if (!input.contains('&')) return input
    return HTML_ENTITY_REGEX.replace(input) { m ->
        val token = m.groupValues[1]
        when {
            token == "amp" -> "&"
            token == "lt" -> "<"
            token == "gt" -> ">"
            token == "quot" -> "\""
            token == "apos" -> "'"
            token == "nbsp" -> "\u00A0"
            token == "mdash" -> "\u2014"
            token == "ndash" -> "\u2013"
            token.startsWith("#x", ignoreCase = true) ->
                token.substring(2).toIntOrNull(16)?.let { codePointToString(it) } ?: m.value
            token.startsWith("#") ->
                token.substring(1).toIntOrNull()?.let { codePointToString(it) } ?: m.value
            else -> m.value
        }
    }
}

private fun codePointToString(cp: Int): String = if (cp < 0x10000) {
    cp.toChar().toString()
} else {
    val offset = cp - 0x10000
    charArrayOf((0xD800 + (offset ushr 10)).toChar(), (0xDC00 + (offset and 0x3FF)).toChar()).concatToString()
}

/** Pure Compose Multiplatform dictionary entry HTML renderer. */
@Composable
fun SharedDictionaryHtmlText(
    html: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 16.sp,
) {
    val accent = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val formatted = remember(html, accent, muted) {
        formatDictionaryHtml(html, accentColor = accent, mutedColor = muted)
    }
    Text(
        text = formatted,
        style = MaterialTheme.typography.bodyLarge.copy(
            fontSize = fontSize,
            lineHeight = (fontSize.value * 1.5f).sp,
        ),
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    )
}
