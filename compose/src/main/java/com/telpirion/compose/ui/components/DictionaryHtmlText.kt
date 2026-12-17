package com.telpirion.compose.ui.components

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em

private val TAG_REGEX = Regex("<(/?)([a-zA-Z0-9]+)(?:\\s+class=\"([^\"]*)\")?[^>]*/?>")
private val ENTITY_REGEX = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|amp|lt|gt|quot|apos|nbsp);")

/**
 * Lightweight, pure-Compose formatter for the sanitized `body_html` produced by
 * `tools/content-pipeline/build_dictionaries.py` (`b.orth`, `b.sn`, `i`, `span.tr`,
 * `span.usg`, `span.etym`, `span.grc`, `div.sense`).
 */
internal fun formatDictionaryHtml(
    html: String,
    colors: ColorScheme,
): AnnotatedString = formatDictionaryHtml(
    html = html,
    primaryColor = colors.primary.value,
    secondaryColor = colors.secondary.value,
    mutedColor = colors.onSurfaceVariant.value,
)

internal fun formatDictionaryHtml(
    html: String,
    primaryColor: ULong,
    secondaryColor: ULong,
    mutedColor: ULong,
): AnnotatedString {
    val primary = androidx.compose.ui.graphics.Color(primaryColor)
    val secondary = androidx.compose.ui.graphics.Color(secondaryColor)
    val muted = androidx.compose.ui.graphics.Color(mutedColor)

    return buildAnnotatedString {
        val styleStack = ArrayDeque<Boolean>() // true if a SpanStyle was pushed for this tag
        var cursor = 0
        var hasContent = false
        var endsWithNewline = false

        fun appendNewline() {
            append('\n')
            endsWithNewline = true
        }

        fun appendDecoded(raw: String) {
            if (raw.isEmpty()) return
            val decoded = decodeHtmlEntities(raw)
            if (decoded.isEmpty()) return
            // Avoid leading whitespace right after an inserted sense newline.
            val cleaned = if (!hasContent || endsWithNewline) {
                decoded.trimStart()
            } else {
                decoded
            }
            if (cleaned.isNotEmpty()) {
                append(cleaned)
                hasContent = true
                endsWithNewline = cleaned.last() == '\n'
            }
        }

        for (match in TAG_REGEX.findAll(html)) {
            if (match.range.first > cursor) {
                appendDecoded(html.substring(cursor, match.range.first))
            }
            val isClosing = match.groupValues[1] == "/"
            val isSelfClosing = match.value.endsWith("/>")
            val tag = match.groupValues[2].lowercase()
            val cssClass = match.groupValues[3]

            if (isSelfClosing) {
                if (tag == "br") appendNewline()
            } else if (isClosing) {
                if (styleStack.isNotEmpty() && styleStack.removeLast()) {
                    pop()
                }
                if (tag == "div" && hasContent && !endsWithNewline) {
                    appendNewline()
                }
            } else {
                if (tag == "div" && cssClass == "sense" && hasContent) {
                    if (!endsWithNewline) appendNewline()
                    appendNewline()
                }
                val spanStyle: SpanStyle? = when {
                    tag == "b" && cssClass == "orth" -> SpanStyle(
                        fontWeight = FontWeight.Bold,
                        color = primary,
                    )
                    tag == "b" && cssClass == "sn" -> SpanStyle(
                        fontWeight = FontWeight.Bold,
                        color = secondary,
                    )
                    tag == "b" -> SpanStyle(fontWeight = FontWeight.Bold)
                    tag == "i" -> SpanStyle(fontStyle = FontStyle.Italic)
                    tag == "span" && cssClass == "tr" -> SpanStyle(
                        fontWeight = FontWeight.Medium,
                    )
                    tag == "span" && cssClass == "usg" -> SpanStyle(
                        fontStyle = FontStyle.Italic,
                        fontSize = 0.92.em,
                        color = muted,
                    )
                    tag == "span" && cssClass == "etym" -> SpanStyle(
                        fontSize = 0.94.em,
                        color = muted,
                    )
                    tag == "span" && cssClass == "grc" -> SpanStyle(
                        fontStyle = FontStyle.Normal,
                    )
                    else -> null
                }
                if (spanStyle != null) {
                    pushStyle(spanStyle)
                    styleStack.addLast(true)
                } else {
                    styleStack.addLast(false)
                }
            }
            cursor = match.range.last + 1
        }
        if (cursor < html.length) {
            appendDecoded(html.substring(cursor))
        }
        while (styleStack.isNotEmpty()) {
            if (styleStack.removeLast()) pop()
        }
    }
}

internal fun decodeHtmlEntities(text: String): String {
    if ('&' !in text) return text
    return ENTITY_REGEX.replace(text) { m ->
        val token = m.groupValues[1]
        when {
            token == "amp" -> "&"
            token == "lt" -> "<"
            token == "gt" -> ">"
            token == "quot" -> "\""
            token == "apos" -> "'"
            token == "nbsp" -> " "
            token.startsWith("#x") || token.startsWith("#X") -> {
                val cp = token.substring(2).toIntOrNull(16)
                if (cp != null && Character.isValidCodePoint(cp)) String(Character.toChars(cp)) else m.value
            }
            token.startsWith("#") -> {
                val cp = token.substring(1).toIntOrNull(10)
                if (cp != null && Character.isValidCodePoint(cp)) String(Character.toChars(cp)) else m.value
            }
            else -> m.value
        }
    }
}
