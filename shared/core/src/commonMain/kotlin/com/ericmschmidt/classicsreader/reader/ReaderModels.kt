package com.ericmschmidt.classicsreader.reader

/** Engine-agnostic source reference for an EPUB publication (bundled asset or local downloaded file). */
sealed interface ReaderSource {
    val cacheKey: String

    data class BundledAsset(val assetPath: String) : ReaderSource {
        override val cacheKey: String = "asset:$assetPath"
    }

    data class LocalFile(val absolutePath: String) : ReaderSource {
        override val cacheKey: String = "file:$absolutePath"
    }
}

/** Platform-agnostic reading location (serializes cleanly to DataStore via [rawJson]). */
data class ReaderLocation(
    val href: String,
    val title: String? = null,
    val progression: Double? = null,
    val totalProgression: Double? = null,
    val position: Int? = null,
    val fragment: String? = null,
    val rawJson: String? = null,
) {
    val chapterFilename: String get() = href.substringBefore('#').substringAfterLast('/')
}

/** Hierarchical table-of-contents node extracted from the publication's `nav.xhtml`. */
data class ReaderTocItem(
    val title: String,
    val href: String,
    val depth: Int,
    val children: List<ReaderTocItem> = emptyList(),
)

/** Theme options forwarded from the host app's Material 3 theme into the reader engine. */
enum class ReaderThemeMode {
    LIGHT,
    DARK,
    SEPIA,
}

/** Engine-agnostic display settings mapped into the active reader renderer. */
data class ReaderDisplayPreferences(
    val textSizeSp: Int,
    val theme: ReaderThemeMode,
    val showPageControls: Boolean,
)

/** Resolved jump target inside a publication (href filename + optional anchor or progression). */
data class CompanionTarget(
    val chapterFilename: String = "",
    val anchorId: String? = null,
    val progression: Double? = null,
    val position: Int? = null,
)

/** Engine-agnostic navigation contract exposed by the active reader view across Android, Desktop, and iOS. */
interface ReaderController {
    fun goForward(animated: Boolean = true): Boolean
    fun goBackward(animated: Boolean = true): Boolean
    fun goToHref(href: String, animated: Boolean = false): Boolean
    fun goToAnchor(chapterFilename: String, anchorId: String?, progression: Double? = null): Boolean
    fun goToPosition(position: Int, animated: Boolean = false): Boolean
    fun goToTotalProgression(progression: Double, animated: Boolean = false): Boolean
    suspend fun firstVisibleAnchorId(): String?
}

/** Loaded publication handle hiding Readium / Desktop EPUB details behind a common interface. */
interface OpenedPublication : AutoCloseable {
    val title: String
    val author: String
    val chapterFilenames: List<String>
    val tableOfContents: List<ReaderTocItem>
    val totalPositions: Int
    val sections: Map<String, String>
}

/** Repository loading bundled or downloaded EPUB publications and lazy anchor/section indexes. */
interface PublicationRepository {
    suspend fun open(source: ReaderSource, loadSections: Boolean = false): OpenedPublication
    suspend fun loadAnchorIndex(source: ReaderSource): AnchorIndex
}

/** Map of canonical anchor IDs (`b1-c2-s3`) -> `chNNN.xhtml` and each chapter's root `b{n}` anchor. */
data class AnchorIndex(
    val anchorToChapter: Map<String, String>,
    val chapterRootAnchor: Map<String, String>,
) {
    companion object {
        val EMPTY = AnchorIndex(emptyMap(), emptyMap())
    }
}
