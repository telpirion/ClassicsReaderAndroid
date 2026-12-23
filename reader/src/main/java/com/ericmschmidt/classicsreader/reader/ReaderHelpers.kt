package com.ericmschmidt.classicsreader.reader

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/** Parses legacy `SharedPreferences` `"bookIndex,lineIndex"` positions written by the XML reader. */
object LegacyProgressParser {
    fun parse(raw: String?): Pair<Int, Int>? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed == "0,0") return null
        val parts = trimmed.split(',')
        if (parts.size != 2) return null
        val bookIndex = parts[0].trim().toIntOrNull() ?: return null
        val lineIndex = parts[1].trim().toIntOrNull() ?: return null
        if (bookIndex < 0 || lineIndex < 0) return null
        if (bookIndex == 0 && lineIndex == 0) return null
        return bookIndex to lineIndex
    }
}

/** Parses `OEBPS/sections.json` and resolves user queries like `"§ 145 a"` or `"832"`. */
object GrammarSectionIndex {
    private val wsRegex = Regex("\\s+")
    private val leadingDigitsRegex = Regex("^(\\d+)")
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(rawJson: String): Map<String, String> {
        if (rawJson.isBlank()) return emptyMap()
        val obj = runCatching { json.parseToJsonElement(rawJson) as? JsonObject }.getOrNull()
            ?: return emptyMap()
        val out = LinkedHashMap<String, String>(obj.size)
        for ((k, v) in obj) {
            val href = v.jsonPrimitive.contentOrNull
            if (!href.isNullOrBlank()) {
                out[normalizeKey(k)] = href
            }
        }
        return out
    }

    fun normalizeKey(raw: String): String =
        wsRegex.replace(raw.trim().removePrefix("§").removePrefix("s").removePrefix("S"), "")
            .trimEnd('.')
            .lowercase()

    /**
     * Resolves [query] against [sections]. Returns the exact section/subsection href (e.g. `"1a"`),
     * falling back to the leading numeric section (e.g. `"19a"` -> `"19"` in Smyth) when absent.
     */
    fun lookup(sections: Map<String, String>, query: String): String? {
        if (sections.isEmpty()) return null
        val key = normalizeKey(query)
        if (key.isEmpty()) return null
        sections[key]?.let { return it }
        val digits = leadingDigitsRegex.find(key)?.groupValues?.get(1) ?: return null
        return sections[digits]
    }
}

/** Matches canonical anchor IDs (`b1-c2-s3` -> `b1-c2` -> `b1`) across companion EPUBs. */
object AnchorSyncHelper {
    private val idAttrRegex = Regex("""\bid="([^"]+)"""")
    private val rootBookAnchorRegex = Regex("""^b[0-9]+[a-zA-Z0-9]*$""")
    private val cssIdRegex = Regex("""#([A-Za-z][A-Za-z0-9_:-]*)""")

    /**
     * Extracts a canonical element ID from Readium `Locator.Locations` fragments or a CSS selector
     * returned by `firstVisibleElementLocator()`.
     */
    fun extractAnchorId(fragments: List<String>, cssSelector: String? = null): String? {
        for (raw in fragments) {
            val trimmed = raw.trim().removePrefix("#")
            if (trimmed.isEmpty() || trimmed.startsWith("page=")) continue
            if (trimmed.startsWith("cssSelector=")) {
                val match = cssIdRegex.findAll(trimmed.removePrefix("cssSelector=")).lastOrNull()
                if (match != null) return match.groupValues[1]
            } else if (!trimmed.contains('=')) {
                return trimmed
            }
        }
        if (!cssSelector.isNullOrBlank()) {
            return cssIdRegex.findAll(cssSelector).lastOrNull()?.groupValues?.get(1)
        }
        return null
    }

    /** Extracts `(anchorToChapter, chapterRootAnchor)` from a map of `chNNN.xhtml` -> XHTML text. */
    fun buildIndex(chapters: Map<String, String>): AnchorIndex {
        val anchorToChapter = HashMap<String, String>()
        val chapterRoot = HashMap<String, String>()
        for ((filename, xhtml) in chapters) {
            for (match in idAttrRegex.findAll(xhtml)) {
                val id = match.groupValues[1]
                anchorToChapter.putIfAbsent(id, filename)
                if (filename !in chapterRoot && rootBookAnchorRegex.matches(id)) {
                    chapterRoot[filename] = id
                }
            }
        }
        return AnchorIndex(anchorToChapter, chapterRoot)
    }

    fun resolveCompanionTarget(
        sourceChapterFilename: String,
        sourceChapterIndex: Int,
        sourceAnchorId: String?,
        sourceProgression: Double?,
        sourceRootAnchor: String?,
        companionIndex: AnchorIndex,
        companionChapters: List<String>,
    ): CompanionTarget? {
        if (companionChapters.isEmpty()) return null

        // 1. Walk exact anchor and parent prefixes (e.g. b1-c2-s3 -> b1-c2 -> b1).
        if (!sourceAnchorId.isNullOrBlank()) {
            var candidate = sourceAnchorId.trim()
            while (candidate.isNotEmpty()) {
                val targetChapter = companionIndex.anchorToChapter[candidate]
                if (targetChapter != null) {
                    return CompanionTarget(
                        chapterFilename = targetChapter,
                        anchorId = candidate,
                        progression = if (candidate == sourceAnchorId) null else sourceProgression,
                    )
                }
                val dash = candidate.lastIndexOf('-')
                if (dash <= 0) break
                candidate = candidate.substring(0, dash)
            }
        }

        // 2. Match chapter root book anchor (handles Livy's 4-vs-2 spine with Periochae).
        if (!sourceRootAnchor.isNullOrBlank()) {
            val targetChapter = companionIndex.anchorToChapter[sourceRootAnchor]
            if (targetChapter != null) {
                return CompanionTarget(
                    chapterFilename = targetChapter,
                    anchorId = if ((sourceProgression ?: 0.0) <= 0.02) sourceRootAnchor else null,
                    progression = sourceProgression,
                )
            }
        }

        // 3. Fallback: same chapter filename if present, else clamped chapter index + progression.
        val filename = when {
            sourceChapterFilename in companionChapters -> sourceChapterFilename
            sourceChapterIndex >= 0 -> companionChapters[sourceChapterIndex.coerceIn(0, companionChapters.lastIndex)]
            else -> companionChapters.first()
        }
        return CompanionTarget(chapterFilename = filename, progression = sourceProgression)
    }
}

/** Strips surrounding whitespace and classical punctuation from a selected word before lookup. */
object SelectionWordCleaner {
    private val edgeTrimChars = setOf(
        '.', ',', ';', ':', '·', '\u0387', '’', '\'', '"', '“', '”', '‘',
        '(', ')', '[', ']', '{', '}', '«', '»', '—', '–', '-', '!', '?',
        '§', '†', '*', '/', '\\',
    )

    fun clean(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        // Take the first whitespace-separated token if the user dragged across multiple words.
        val firstToken = trimmed.split(Regex("\\s+")).firstOrNull().orEmpty()
        return firstToken.trim { it in edgeTrimChars }
    }
}

/** Pure formatting/flattening helpers shared by reader UI and JVM unit tests. */
object ReaderFormatting {
    fun fontSizeMultiplier(textSizeSp: Int): Double =
        (textSizeSp.coerceIn(12, 42) / 18.0)

    fun flattenToc(items: List<ReaderTocItem>, query: String = ""): List<ReaderTocItem> {
        val needle = query.trim().lowercase()
        val result = ArrayList<ReaderTocItem>()
        fun walk(list: List<ReaderTocItem>) {
            for (item in list) {
                if (needle.isEmpty() || item.title.lowercase().contains(needle)) {
                    result.add(item)
                }
                if (item.children.isNotEmpty()) walk(item.children)
            }
        }
        walk(items)
        return result
    }

    fun formatPosition(location: ReaderLocation?, totalPositions: Int): String {
        if (location == null) return ""
        val parts = ArrayList<String>(2)
        val pos = location.position
        if (pos != null && totalPositions > 0) {
            parts.add("Page $pos of $totalPositions")
        }
        val totalProg = location.totalProgression
        if (totalProg != null) {
            val pct = (totalProg.coerceIn(0.0, 1.0) * 100.0).toInt()
            parts.add("$pct%")
        }
        return parts.joinToString(" · ")
    }

    fun formatProgressionPreview(progression: Double, totalPositions: Int): String {
        val clamped = progression.coerceIn(0.0, 1.0)
        val pct = (clamped * 100.0).toInt()
        return if (totalPositions > 0) {
            val page = ((totalPositions - 1) * clamped).toInt().coerceIn(0, totalPositions - 1) + 1
            "Page $page of $totalPositions · $pct%"
        } else {
            "$pct%"
        }
    }
}
