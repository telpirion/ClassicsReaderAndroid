@file:Suppress("KDocUnresolvedReference", "unused", "SpellCheckingInspection")

package com.ericmschmidt.latin.data

import com.ericmschmidt.classicsreader.data.Library
import com.ericmschmidt.classicsreader.data.TOCEntry
import com.ericmschmidt.classicsreader.data.WorkInfo
import com.ericmschmidt.latinreader.R

/**
 * Contains the resource manifest for the Latin Reader app.
 *
 * @author Eric Schmidt
 * @author [Telpirion](https://telpirion.com)
 * @version 2.0
 * @since 1.1
 */
class LatinReaderLibrary : Library() {

    /**
     * Gets the collection of works for legacy XML readers (`:views`).
     */
    override fun getCollection(): ArrayList<WorkInfo> = ArrayList(
        buildCatalogWorks().map { work ->
            val raw = legacyRawLocations(work.id)
            if (raw != null) {
                work.copy(
                    location = raw.first,
                    englishLocation = raw.second,
                    format = WorkInfo.ContentFormat.XML,
                    isBundled = true,
                )
            } else {
                work
            }
        },
    )

    /**
     * EPUB-backed catalog for Compose, intentionally free of `R.raw.*` XML references so R8
     * resource shrinking strips legacy XML texts from the Compose release APK.
     */
    override fun getCatalogWorks(): List<WorkInfo> = buildCatalogWorks()

    private fun buildCatalogWorks(): List<WorkInfo> = listOf(
        WorkInfo(
            id = "CaesarBG",
            author = "C. Julius Caesar",
            title = "De Bello Gallico",
            englishAuthor = "Caesar",
            englishTitle = "The Gallic War",
            epubAsset = "books/CaesarBG_la.epub",
            englishEpubAsset = "books/CaesarBG_en.epub",
            format = WorkInfo.ContentFormat.EPUB,
            workType = WorkInfo.WorkType.PROSE,
            tocEntries = arrayListOf(
                TOCEntry("COMMENTARIUS PRIMUS", 0, 0),
                TOCEntry("COMMENTARIUS SECUNDUS", 1, 0),
                TOCEntry("COMMENTARIUS TERTIUS", 2, 0),
                TOCEntry("COMMENTARIUS QUARTUS", 3, 0),
                TOCEntry("COMMENTARIUS QUINTUS", 4, 0),
                TOCEntry("COMMENTARIUS SEXTUS", 5, 0),
                TOCEntry("COMMENTARIUS SEPTIMUS", 6, 0),
                TOCEntry("COMMENTARIUS OCTAVUS", 7, 0),
            ),
            image = R.drawable.work_de_bello_gallico,
            description = caesarDescription,
            editor = "T. Rice Holmes",
            translator = "W. A. McDevitte, W. S. Bohn"),
        WorkInfo(
            id = "Horace",
            title = "Carmina",
            author = "Q. Horatius Flaccus",
            englishTitle = "The Odes and Carmen Saeculare of Horace",
            englishAuthor = "Horace",
            epubAsset = "",
            englishEpubAsset = "",
            format = WorkInfo.ContentFormat.EPUB,
            isBundled = false,
            workType = WorkInfo.WorkType.POEM,
            tocEntries = arrayListOf(
                TOCEntry("Book 1", 0, 0),
                TOCEntry("Book 2", 1, 0),
                TOCEntry("Book 3", 2, 0),
                TOCEntry("Book 4", 3, 0)),
            image = R.drawable.work_carmina,
            description = horaceDescription,
            editor = "Paul Shorey and Gordon J. Laing",
            translator = "John Conington"),
        WorkInfo(
            id = "Lucretius",
            title = "De Rerum Natura",
            author = "T. Lucretius Caro",
            englishTitle = "On the Nature of Things",
            englishAuthor = "Lucretius",
            epubAsset = "books/Lucretius_la.epub",
            englishEpubAsset = "books/Lucretius_en.epub",
            format = WorkInfo.ContentFormat.EPUB,
            workType = WorkInfo.WorkType.POEM,
            tocEntries = arrayListOf(
                TOCEntry("Liber Primus", 0, 0),
                TOCEntry("Liber Secundus", 1, 0),
                TOCEntry("Liber Tertius", 2, 0),
                TOCEntry("Liber Quartus", 3, 0),
                TOCEntry("Liber Quintus", 4, 0),
                TOCEntry("Liber Sextus", 5, 0)),
            image = R.drawable.work_de_rerum_natura,
            description = lucretiusDescription,
            editor = "William Ellery Leonard",
            translator = "William Ellery Leonard"
        ),
        WorkInfo(
            id = "OvidM",
            title = "Metamorphoses",
            author = "P. Ovidius Naso",
            englishTitle = "Metamorphoses",
            englishAuthor = "Ovid",
            epubAsset = "books/OvidM_la.epub",
            englishEpubAsset = "books/OvidM_en.epub",
            format = WorkInfo.ContentFormat.EPUB,
            workType = WorkInfo.WorkType.POEM,
            tocEntries = arrayListOf(
                TOCEntry("Book 1", 0, 0),
                TOCEntry("Book 2", 1, 0),
                TOCEntry("Book 3", 2, 0),
                TOCEntry("Book 4", 3, 0),
                TOCEntry("Book 5", 4, 0),
                TOCEntry("Book 6", 5, 0),
                TOCEntry("Book 7", 6, 0),
                TOCEntry("Book 8", 7, 0),
                TOCEntry("Book 9", 8, 0),
                TOCEntry("Book 10", 9, 0),
                TOCEntry("Book 11", 10, 0),
                TOCEntry("Book 12", 11, 0),
                TOCEntry("Book 13", 12, 0),
                TOCEntry("Book 14", 13, 0),
                TOCEntry("Book 15", 14, 0)),
            image = R.drawable.work_metamorphoses,
            description = ovidDescription,
            editor = "Hugo Magnus",
            translator = "Brookes More",),
        WorkInfo(
            id = "Petronius",
            title = "Satyricon, Fragmenta, and Poems",
            author = "G. Petronius Arbiter",
            englishTitle = "Satyricon, Fragmenta, and Poems",
            englishAuthor = "Petronius",
            epubAsset = "",
            englishEpubAsset = "",
            format = WorkInfo.ContentFormat.EPUB,
            isBundled = false,
            workType = WorkInfo.WorkType.PROSE,
            tocEntries = arrayListOf(
                TOCEntry("Satyricon", 0, 0),
                TOCEntry("Fragments", 1, 0),
                TOCEntry("Poems", 2, 0)),
            image = R.drawable.work_satyricon,
            description = petroniusDescription,
            editor = "Michael Heseltine",
            translator = "Michael Heseltine",),
        WorkInfo(
            id = "SalJug",
            title = "Bellum Jugurthinum",
            author = "C. Sallusti Crispi",
            englishTitle = "The Jugurthine War",
            englishAuthor = "Sallust",
            epubAsset = "",
            englishEpubAsset = "",
            format = WorkInfo.ContentFormat.EPUB,
            isBundled = false,
            workType = WorkInfo.WorkType.PROSE,
            tocEntries = arrayListOf(
                TOCEntry("Chapter 1", 0, 0),
                TOCEntry("Chapter 2", 1, 0),
                TOCEntry("Chapter 3", 2, 0),
                TOCEntry("Chapter 4", 3, 0),
                TOCEntry("Chapter 5", 4, 0),
                TOCEntry("Chapter 6", 5, 0),
                TOCEntry("Chapter 7", 6, 0),
                TOCEntry("Chapter 8", 7, 0),
                TOCEntry("Chapter 9", 8, 0),
                TOCEntry("Chapter 10", 9, 0),
                TOCEntry("Chapter 11", 10, 0),
                TOCEntry("Chapter 12", 11, 0),
                TOCEntry("Chapter 13", 12, 0),
                TOCEntry("Chapter 14", 13, 0),
                TOCEntry("Chapter 15", 14, 0),
                TOCEntry("Chapter 16", 15, 0),
                TOCEntry("Chapter 17", 16, 0),
                TOCEntry("Chapter 18", 17, 0),
                TOCEntry("Chapter 19", 18, 0),
                TOCEntry("Chapter 20", 19, 0),
                TOCEntry("Chapter 21", 20, 0),
                TOCEntry("Chapter 22", 21, 0),
                TOCEntry("Chapter 23", 22, 0),
                TOCEntry("Chapter 24", 23, 0),
                TOCEntry("Chapter 25", 24, 0),
                TOCEntry("Chapter 26", 25, 0),
                TOCEntry("Chapter 27", 26, 0),
                TOCEntry("Chapter 28", 27, 0),
                TOCEntry("Chapter 29", 28, 0),
                TOCEntry("Chapter 30", 29, 0),
                TOCEntry("Chapter 31", 30, 0),
                TOCEntry("Chapter 32", 31, 0),
                TOCEntry("Chapter 33", 32, 0),
                TOCEntry("Chapter 34", 33, 0),
                TOCEntry("Chapter 35", 34, 0),
                TOCEntry("Chapter 36", 35, 0),
                TOCEntry("Chapter 37", 36, 0),
                TOCEntry("Chapter 38", 37, 0),
                TOCEntry("Chapter 39", 38, 0),
                TOCEntry("Chapter 40", 39, 0),
                TOCEntry("Chapter 41", 40, 0),
                TOCEntry("Chapter 42", 41, 0),
                TOCEntry("Chapter 43", 42, 0),
                TOCEntry("Chapter 44", 43, 0),
                TOCEntry("Chapter 45", 44, 0),
                TOCEntry("Chapter 46", 45, 0),
                TOCEntry("Chapter 47", 46, 0),
                TOCEntry("Chapter 48", 47, 0),
                TOCEntry("Chapter 49", 48, 0),
                TOCEntry("Chapter 50", 49, 0),
                TOCEntry("Chapter 51", 50, 0),
                TOCEntry("Chapter 52", 51, 0),
                TOCEntry("Chapter 53", 52, 0),
                TOCEntry("Chapter 54", 53, 0),
                TOCEntry("Chapter 55", 54, 0),
                TOCEntry("Chapter 56", 55, 0),
                TOCEntry("Chapter 57", 56, 0),
                TOCEntry("Chapter 58", 57, 0),
                TOCEntry("Chapter 59", 58, 0),
                TOCEntry("Chapter 60", 59, 0),
                TOCEntry("Chapter 61", 60, 0),
                TOCEntry("Chapter 62", 61, 0),
                TOCEntry("Chapter 63", 62, 0),
                TOCEntry("Chapter 64", 63, 0),
                TOCEntry("Chapter 65", 64, 0),
                TOCEntry("Chapter 66", 65, 0),
                TOCEntry("Chapter 67", 66, 0),
                TOCEntry("Chapter 68", 67, 0),
                TOCEntry("Chapter 69", 68, 0),
                TOCEntry("Chapter 70", 69, 0),
                TOCEntry("Chapter 71", 70, 0),
                TOCEntry("Chapter 72", 71, 0),
                TOCEntry("Chapter 73", 72, 0),
                TOCEntry("Chapter 74", 73, 0),
                TOCEntry("Chapter 75", 74, 0),
                TOCEntry("Chapter 76", 75, 0),
                TOCEntry("Chapter 77", 76, 0),
                TOCEntry("Chapter 78", 77, 0),
                TOCEntry("Chapter 79", 78, 0),
                TOCEntry("Chapter 80", 79, 0),
                TOCEntry("Chapter 81", 80, 0),
                TOCEntry("Chapter 82", 81, 0),
                TOCEntry("Chapter 83", 82, 0),
                TOCEntry("Chapter 84", 83, 0),
                TOCEntry("Chapter 85", 84, 0),
                TOCEntry("Chapter 86", 85, 0),
                TOCEntry("Chapter 87", 86, 0),
                TOCEntry("Chapter 88", 87, 0),
                TOCEntry("Chapter 89", 88, 0),
                TOCEntry("Chapter 90", 89, 0),
                TOCEntry("Chapter 91", 90, 0),
                TOCEntry("Chapter 92", 91, 0),
                TOCEntry("Chapter 93", 92, 0),
                TOCEntry("Chapter 94", 93, 0),
                TOCEntry("Chapter 95", 94, 0),
                TOCEntry("Chapter 96", 95, 0),
                TOCEntry("Chapter 97", 96, 0),
                TOCEntry("Chapter 98", 97, 0),
                TOCEntry("Chapter 99", 98, 0),
                TOCEntry("Chapter 100", 99, 0),
                TOCEntry("Chapter 101", 100, 0),
                TOCEntry("Chapter 102", 101, 0),
                TOCEntry("Chapter 103", 102, 0),
                TOCEntry("Chapter 104", 103, 0),
                TOCEntry("Chapter 105", 104, 0),
                TOCEntry("Chapter 106", 105, 0),
                TOCEntry("Chapter 107", 106, 0),
                TOCEntry("Chapter 108", 107, 0),
                TOCEntry("Chapter 109", 108, 0),
                TOCEntry("Chapter 110", 109, 0),
                TOCEntry("Chapter 111", 110, 0),
                TOCEntry("Chapter 112", 111, 0),
                TOCEntry("Chapter 113", 112, 0),
                TOCEntry("Chapter 114", 113, 0)),
            image = R.drawable.work_de_bellum_jugurthinum,
            description = sallustDescription,
            editor = "John Selby Watson",
            translator = "John Selby Watson"),
        WorkInfo(
            id = "SenApoc",
            title = "Apocolocyntosis",
            author = "L. Annaeus Seneca",
            englishTitle = "Apocolocyntosis",
            englishAuthor = "Seneca",
            epubAsset = "",
            englishEpubAsset = "",
            format = WorkInfo.ContentFormat.EPUB,
            isBundled = false,
            workType = WorkInfo.WorkType.PROSE,
            tocEntries = arrayListOf(
                TOCEntry("Section 1", 0, 0),
                TOCEntry("Section 2", 1, 0),
                TOCEntry("Section 3", 2, 0),
                TOCEntry("Section 4", 3, 0),
                TOCEntry("Section 5", 4, 0),
                TOCEntry("Section 6", 5, 0),
                TOCEntry("Section 7", 6, 0),
                TOCEntry("Section 8", 7, 0),
                TOCEntry("Section 9", 8, 0),
                TOCEntry("Section 10", 9, 0),
                TOCEntry("Section 11", 10, 0),
                TOCEntry("Section 12", 11, 0),
                TOCEntry("Section 13", 12, 0),
                TOCEntry("Section 14", 13, 0),
                TOCEntry("Section 15", 14, 0)),
            image = R.drawable.work_apocolocyntosis,
            description = senecaDescription,
            editor = "W.H.D. Rouse,  M.A. Litt. D.",
            translator = "W.H.D. Rouse"
        ),
        WorkInfo(
            id = "VirgA",
            title = "Aeneid",
            author = "P. Vergilius Maro",
            englishTitle = "The Aeneid",
            englishAuthor = "Vergil",
            epubAsset = "books/VirgA_la.epub",
            englishEpubAsset = "books/VirgA_en.epub",
            format = WorkInfo.ContentFormat.EPUB,
            workType = WorkInfo.WorkType.POEM,
            tocEntries = arrayListOf(
                TOCEntry("Book 1", 0, 0),
                TOCEntry("Book 2", 1, 0),
                TOCEntry("Book 3", 2, 0),
                TOCEntry("Book 4", 3, 0),
                TOCEntry("Book 5", 4, 0),
                TOCEntry("Book 6", 5, 0),
                TOCEntry("Book 7", 6, 0),
                TOCEntry("Book 8", 7, 0),
                TOCEntry("Book 9", 8, 0),
                TOCEntry("Book 10", 9, 0),
                TOCEntry("Book 11", 10, 0),
                TOCEntry("Book 12", 11, 0)),
            image = R.drawable.work_aeneid,
            description = vergilDescription,
            editor = "J. B. Greenough",
            translator = "Theodore C. Williams"
        ),
        WorkInfo(
            id = "Livy1",
            author = "Titus Livius",
            title = "Ab Urbe Condita, liber I-II",
            englishAuthor = "Livy",
            englishTitle = "The History of Rome, books 1-2",
            epubAsset = "books/Livy1_la.epub",
            englishEpubAsset = "books/Livy1_en.epub",
            format = WorkInfo.ContentFormat.EPUB,
            workType = WorkInfo.WorkType.PROSE,
            tocEntries = arrayListOf(
                TOCEntry("Book 1", 0, 0),
                TOCEntry("Book 2", 1, 0)),
            image = R.drawable.work_ab_urbe_condita,
            description = livyDescription,
            editor = "Benjamin Oliver Foster, Ph.D.",
            translator = "Benjamin Oliver Foster, Ph.D."
        )
    )

    /**
     * Gets the resource information of the dictionary file.
     * @return WorkInfo
     */
    override fun getDictionaryInfo(): WorkInfo =
        WorkInfo(
            id = "dictionary",
            title = "An Elementary Latin Dictionary",
            author = "Charles Lewis",
            location = R.raw.lewis,
            englishLocation = R.raw.lewis,
            workType = WorkInfo.WorkType.DICTIONARY,
            image = com.ericmschmidt.classicsreader.R.drawable.work_default_1)


    /**
     * Gets the resource ID of the dictionary entry file.
     * @return int the dictionary entry file's ID.
     */
    override fun getDictionaryEntryResource(): Int = R.raw.dictionary_entries

    override fun getDictionaryAssetName(): String = "lewis.db.gz"

    override fun getCatalogAssetName(): String = "catalog.json"

    override fun getRemoteCatalogUrl(): String =
        "https://github.com/telpirion/ClassicsReaderAndroid/releases/download/catalog-v1/latin-catalog.json"

    override fun getEpubGrammar(): WorkInfo = WorkInfo(
        id = "grammar",
        title = "Allen and Greenough's New Latin Grammar",
        author = "J. B. Greenough and J. H. Allen",
        englishTitle = "Allen and Greenough's New Latin Grammar",
        englishAuthor = "J. B. Greenough and J. H. Allen",
        editor = "J. B. Greenough, G. L. Kittredge, A. A. Howard, B. L. D'Ooge",
        epubAsset = "allen_and_greenough.epub",
        format = WorkInfo.ContentFormat.EPUB,
        workType = WorkInfo.WorkType.GRAMMAR,
    )

    override fun getGrammar(): WorkInfo = getEpubGrammar().copy(
        location = R.raw.allenandgreenough,
        englishLocation = R.raw.allenandgreenough,
        format = WorkInfo.ContentFormat.XML,
    )

    private fun legacyRawLocations(id: String): Pair<Int, Int>? = when (id) {
        "CaesarBG" -> R.raw.caes_bg_lat to R.raw.caes_bg_eng
        "Horace" -> R.raw.hor_carm_lat to R.raw.hor_carm_eng
        "Lucretius" -> R.raw.lucretius_lat to R.raw.lucretius_eng
        "OvidM" -> R.raw.ovid_met_lat to R.raw.ovid_met_eng
        "Petronius" -> R.raw.petr_lat to R.raw.petr_eng
        "SalJug" -> R.raw.sallust_jugur_lat to R.raw.sallust_jugur_eng
        "SenApoc" -> R.raw.sen_apoc_lat to R.raw.sen_apoc_eng
        "VirgA" -> R.raw.verg_a_lat to R.raw.verg_a_eng
        "Livy1" -> R.raw.livy_01_02_lat to R.raw.livy_01_02_eng
        else -> null
    }
}