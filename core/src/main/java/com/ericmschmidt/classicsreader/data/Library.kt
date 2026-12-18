package com.ericmschmidt.classicsreader.data

import androidx.compose.runtime.Composable
import java.util.ArrayList

/** Contains information about the texts included in the reader.
 * @author Eric Schmidt
 * @author <a href="https://telpirion.com">...</a>
 * @version 2.0
 * @since 1.0
 */
open class Library {

    open fun getGrammar(): WorkInfo? = null

    /** EPUB-backed grammar for Compose (free of legacy `R.raw` XML references for R8 shrinking). */
    open fun getEpubGrammar(): WorkInfo? = null

    open fun getCollection(): ArrayList<WorkInfo>? = null

    /** EPUB-backed catalog for Compose (free of legacy `R.raw` XML references for R8 shrinking). */
    open fun getCatalogWorks(): List<WorkInfo> = emptyList()

    open fun getDictionaryInfo(): WorkInfo? = null

    open fun getDictionaryEntryResource(): Int = 0

    open fun getDictionaryAssetName(): String? = null

    /** Bundled offline baseline `catalog.json` asset path for Compose (e.g. `"catalog.json"`). */
    open fun getCatalogAssetName(): String? = null

    /** HTTPS URL for optional cached refresh of `catalog.json` (used for downloadable EPUBs). */
    open fun getRemoteCatalogUrl(): String? = null

    // Avoid `by lazy` on `cachedCollection` so `Library.<init>` never captures `getCollection()`
    // and R8 can strip legacy `R.raw` book XMLs from Compose release builds.
    @Volatile
    private var cachedCollection: ArrayList<WorkInfo>? = null
    private val cachedCatalog: List<WorkInfo> by lazy { getCatalogWorks() }

    private fun resolveCollection(): ArrayList<WorkInfo>? =
        cachedCollection ?: synchronized(this) {
            cachedCollection ?: getCollection()?.also { cachedCollection = it }
        }

    /**
     * Gets the WorkInfo for the specified work ID (legacy XML-backed catalog for `:views`).
     */
    fun getWorkInfoByID(id: String?): WorkInfo? {
        return resolveCollection()?.find { it.id == id }
    }

    /**
     * Gets the WorkInfo for the specified work ID from the EPUB-backed Compose catalog.
     */
    fun getCatalogWorkById(id: String?): WorkInfo? {
        return cachedCatalog.find { it.id == id }
    }

    /**
     * Gets information about all of the texts in the work.
     */
    fun getWorks(): Array<WorkInfo> {
        return resolveCollection()?.toTypedArray() ?: emptyArray()
    }

    @Composable
    open fun GetHeaderIcon() {}
}
