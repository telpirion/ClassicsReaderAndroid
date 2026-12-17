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

    open fun getCollection(): ArrayList<WorkInfo>? = null

    open fun getDictionaryInfo(): WorkInfo? = null

    open fun getDictionaryEntryResource(): Int = 0

    open fun getDictionaryAssetName(): String? = null

    private val cachedCollection: ArrayList<WorkInfo>? by lazy { getCollection() }

    /**
     * Gets the WorkInfo for the specified work ID.
     */
    fun getWorkInfoByID(id: String?): WorkInfo? {
        return cachedCollection?.find { it.id == id }
    }

    /**
     * Gets information about all of the texts in the work.
     */
    fun getWorks(): Array<WorkInfo> {
        return cachedCollection?.toTypedArray() ?: emptyArray()
    }

    @Composable
    open fun GetHeaderIcon() {}
}
