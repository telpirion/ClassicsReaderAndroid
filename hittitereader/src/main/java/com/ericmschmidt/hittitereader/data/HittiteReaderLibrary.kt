package com.ericmschmidt.hittitereader.data

import com.ericmschmidt.classicsreader.R as CoreR
import com.ericmschmidt.classicsreader.data.Library
import com.ericmschmidt.classicsreader.data.WorkInfo

/** Resource manifest for the Hittite Reader app (Unicode Cuneiform + transliteration/glosses). */
class HittiteReaderLibrary : Library() {

    override fun getCollection(): ArrayList<WorkInfo> = ArrayList(buildCatalogWorks())

    override fun getCatalogWorks(): List<WorkInfo> = buildCatalogWorks()

    private fun buildCatalogWorks(): List<WorkInfo> = listOf(
        WorkInfo(
            id = "Anitta",
            title = "𒁹𒀀𒉌𒀉𒋫 (Anitta Text, CTH 1)",
            author = "Anitta, King of Kuššara",
            englishTitle = "The Proclamation of Anitta (CTH 1)",
            englishAuthor = "Anitta of Kuššara",
            editor = "Hethitologie-Portal Mainz / TLHdig",
            translator = "Transliteration & Lexical Glosses",
            epubAsset = "books/Anitta_hit.epub",
            englishEpubAsset = "books/Anitta_en.epub",
            format = WorkInfo.ContentFormat.EPUB,
            workType = WorkInfo.WorkType.PROSE,
            image = CoreR.drawable.work_default_1,
            description = "The oldest known prose text in any Indo-European language (c. 17th century BCE). King Anitta recounts his father Pithana's conquest of Neša (Kaneš), his own Anatolian campaigns, and the cursing of Ḫattuša.",
        ),
        WorkInfo(
            id = "Telipinu",
            title = "𒁹𒋼𒇷𒁉𒉡 (Telipinu Proclamation, CTH 19)",
            author = "Telipinu, Great King of Ḫatti",
            englishTitle = "The Proclamation of Telipinu (CTH 19)",
            englishAuthor = "King Telipinu",
            editor = "Hethitologie-Portal Mainz / TLHdig",
            translator = "Transliteration & Lexical Glosses",
            epubAsset = "books/Telipinu_hit.epub",
            englishEpubAsset = "books/Telipinu_en.epub",
            format = WorkInfo.ContentFormat.EPUB,
            workType = WorkInfo.WorkType.PROSE,
            image = CoreR.drawable.work_default_2,
            description = "A constitutional edict of Old Kingdom Ḫatti (c. 1525 BCE) surveying the early kings Labarna, Ḫattušili I, and Muršili I before establishing legal rules of royal succession.",
        ),
        WorkInfo(
            id = "HattusiliApology",
            title = "𒁹𒄩𒀜𒌅𒅆𒇷 (Apology of Ḫattušili III, CTH 81)",
            author = "Ḫattušili III, Great King of Ḫatti",
            englishTitle = "The Apology of Ḫattušili III (CTH 81)",
            englishAuthor = "Ḫattušili III",
            editor = "Hethitologie-Portal Mainz / TLHdig",
            translator = "Transliteration & Lexical Glosses",
            epubAsset = "books/HattusiliApology_hit.epub",
            englishEpubAsset = "books/HattusiliApology_en.epub",
            format = WorkInfo.ContentFormat.EPUB,
            workType = WorkInfo.WorkType.PROSE,
            image = CoreR.drawable.work_default_3,
            description = "The autobiographical defense of Great King Ḫattušili III (c. 1265 BCE), crediting the goddess Šauška (Ištar) of Šamuḫa for his ascent to the Hittite throne.",
        ),
        WorkInfo(
            id = "HittiteLaws",
            title = "𒋺𒆪 𒇽𒀸 (Hittite Laws, CTH 291)",
            author = "Royal Chancery of Ḫattuša",
            englishTitle = "The Hittite Laws — Tablet I (CTH 291)",
            englishAuthor = "Royal Chancery of Ḫattuša",
            editor = "Hethitologie-Portal Mainz / TLHdig",
            translator = "Transliteration & Lexical Glosses",
            epubAsset = "books/HittiteLaws_hit.epub",
            englishEpubAsset = "books/HittiteLaws_en.epub",
            format = WorkInfo.ContentFormat.EPUB,
            workType = WorkInfo.WorkType.PROSE,
            image = CoreR.drawable.work_default_1,
            description = "The Old Hittite legal compilation ('If a man...'), covering homicide, assault, property restitution, marriage, and agricultural obligations.",
        ),
        WorkInfo(
            id = "Illuyanka",
            title = "𒈲𒅋𒇻𒅀𒀭𒅗 (Myth of Illuyanka, CTH 321)",
            author = "Kella, Priest of the Storm God of Nerik",
            englishTitle = "The Myth of Illuyanka (CTH 321)",
            englishAuthor = "Kella of Nerik",
            editor = "Hethitologie-Portal Mainz / TLHdig",
            translator = "Transliteration & Lexical Glosses",
            epubAsset = "books/Illuyanka_hit.epub",
            englishEpubAsset = "books/Illuyanka_en.epub",
            format = WorkInfo.ContentFormat.EPUB,
            workType = WorkInfo.WorkType.PROSE,
            image = CoreR.drawable.work_default_2,
            description = "Two versions of the Anatolian Purulli festival myth recounting the battle between the Storm God Tarḫunna and the primordial serpent Illuyanka.",
        ),
    )

    override fun getDictionaryInfo(): WorkInfo = WorkInfo(
        id = "dictionary",
        title = "Hittite–English Cuneiform Lexicon",
        author = "Wiktionary / Kaikki.org Contributors",
        englishTitle = "Hittite–English Cuneiform Lexicon",
        englishAuthor = "Wiktionary / Kaikki.org Contributors",
        description = "Hittite–English lexicon with Unicode Cuneiform headwords, Sumerograms, Akkadograms, and Latin transliteration lookup (CC BY-SA 4.0).",
        workType = WorkInfo.WorkType.DICTIONARY,
        image = CoreR.drawable.work_default_1,
    )

    override fun getDictionaryAssetName(): String = "hittite.db.gz"

    override fun getCatalogAssetName(): String = "catalog.json"

    override fun getRemoteCatalogUrl(): String =
        "https://github.com/telpirion/ClassicsReaderAndroid/releases/download/catalog-v1/hittite-catalog.json"

    override fun getEpubGrammar(): WorkInfo = WorkInfo(
        id = "grammar",
        title = "Hittite Reference Grammar",
        author = "Classics Reader Project",
        englishTitle = "Hittite Reference Grammar",
        englishAuthor = "Classics Reader Project",
        epubAsset = "hittite_grammar.epub",
        format = WorkInfo.ContentFormat.EPUB,
        workType = WorkInfo.WorkType.GRAMMAR,
    )

    override fun getGrammar(): WorkInfo = getEpubGrammar()
}
