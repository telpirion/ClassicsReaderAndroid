package com.ericmschmidt.sanskritreader.data

import com.ericmschmidt.classicsreader.R as CoreR
import com.ericmschmidt.classicsreader.data.Library
import com.ericmschmidt.classicsreader.data.TOCEntry
import com.ericmschmidt.classicsreader.data.WorkInfo

/** Resource manifest for the Sanskrit Reader app (Devanāgarī texts + English translations). */
class SanskritReaderLibrary : Library() {

    override fun getCollection(): ArrayList<WorkInfo> = ArrayList(buildCatalogWorks())

    override fun getCatalogWorks(): List<WorkInfo> = buildCatalogWorks()

    private fun buildCatalogWorks(): List<WorkInfo> = listOf(
        WorkInfo(
            id = "BhagavadGita",
            title = "भगवद्गीता",
            author = "व्यासः",
            englishTitle = "The Bhagavad Gītā",
            englishAuthor = "Vyāsa",
            editor = "gita/gita",
            translator = "Swami Sivananda",
            epubAsset = "books/BhagavadGita_sa.epub",
            englishEpubAsset = "books/BhagavadGita_en.epub",
            format = WorkInfo.ContentFormat.EPUB,
            workType = WorkInfo.WorkType.POEM,
            image = CoreR.drawable.work_default_1,
            description = "The 700-verse philosophical dialogue from the Mahābhārata between Prince Arjuna and Kṛṣṇa on dharma, selfless action, devotion, and liberation.",
            tocEntries = ArrayList((1..18).map { TOCEntry("Chapter $it", it - 1, 0) }),
        ),
        WorkInfo(
            id = "RamayanaBala",
            title = "रामायणम् — बालकाण्डम्",
            author = "वाल्मीकिः",
            englishTitle = "Rāmāyaṇa: Bālakāṇḍa (Book 1)",
            englishAuthor = "Vālmīki",
            editor = "DharmicData",
            translator = "Traditional English",
            epubAsset = "books/RamayanaBala_sa.epub",
            englishEpubAsset = "books/RamayanaBala_en.epub",
            format = WorkInfo.ContentFormat.EPUB,
            workType = WorkInfo.WorkType.POEM,
            image = CoreR.drawable.work_default_2,
            description = "Book 1 of Vālmīki's Rāmāyaṇa narrating the birth and youth of Rāma, the sage Viśvāmitra's quest, and Rāma's marriage to Sītā.",
        ),
        WorkInfo(
            id = "RamayanaAranya",
            title = "रामायणम् — अरण्यकाण्डम्",
            author = "वाल्मीकिः",
            englishTitle = "Rāmāyaṇa: Araṇyakāṇḍa (Book 3)",
            englishAuthor = "Vālmīki",
            editor = "DharmicData",
            translator = "Traditional English",
            epubAsset = "books/RamayanaAranya_sa.epub",
            englishEpubAsset = "books/RamayanaAranya_en.epub",
            format = WorkInfo.ContentFormat.EPUB,
            workType = WorkInfo.WorkType.POEM,
            image = CoreR.drawable.work_default_3,
            description = "Book 3 of Vālmīki's Rāmāyaṇa chronicling the forest exile of Rāma, Sītā, and Lakṣmaṇa and the abduction of Sītā by Rāvaṇa.",
        ),
        WorkInfo(
            id = "RamayanaSundara",
            title = "रामायणम् — सुन्दरकाण्डम्",
            author = "वाल्मीकिः",
            englishTitle = "Rāmāyaṇa: Sundarakāṇḍa (Book 5)",
            englishAuthor = "Vālmīki",
            editor = "DharmicData",
            translator = "Traditional English",
            epubAsset = "books/RamayanaSundara_sa.epub",
            englishEpubAsset = "books/RamayanaSundara_en.epub",
            format = WorkInfo.ContentFormat.EPUB,
            workType = WorkInfo.WorkType.POEM,
            image = CoreR.drawable.work_default_1,
            description = "Book 5 of Vālmīki's Rāmāyaṇa following Hanumān's leap across the ocean to Laṅkā in search of Sītā.",
        ),
    )

    override fun getDictionaryInfo(): WorkInfo = WorkInfo(
        id = "dictionary",
        title = "A Practical Sanskrit Dictionary",
        author = "Arthur Anthony Macdonell",
        englishTitle = "A Practical Sanskrit Dictionary",
        englishAuthor = "Arthur Anthony Macdonell",
        description = "Arthur Anthony Macdonell's 1893 Practical Sanskrit Dictionary (Cologne Digital Sanskrit Dictionaries, CC BY-SA 4.0) with Devanāgarī headwords and IAST search.",
        workType = WorkInfo.WorkType.DICTIONARY,
        image = CoreR.drawable.work_default_1,
    )

    override fun getDictionaryAssetName(): String = "macdonell.db.gz"

    override fun getCatalogAssetName(): String = "catalog.json"

    override fun getRemoteCatalogUrl(): String =
        "https://github.com/telpirion/ClassicsReaderAndroid/releases/download/catalog-v1/sanskrit-catalog.json"

    override fun getEpubGrammar(): WorkInfo = WorkInfo(
        id = "grammar",
        title = "Sanskrit Reference Grammar",
        author = "After William Dwight Whitney",
        englishTitle = "Sanskrit Reference Grammar",
        englishAuthor = "After William Dwight Whitney",
        epubAsset = "sanskrit_grammar.epub",
        format = WorkInfo.ContentFormat.EPUB,
        workType = WorkInfo.WorkType.GRAMMAR,
    )

    override fun getGrammar(): WorkInfo = getEpubGrammar()
}
