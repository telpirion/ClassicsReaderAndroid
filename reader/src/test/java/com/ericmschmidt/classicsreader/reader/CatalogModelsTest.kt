package com.ericmschmidt.classicsreader.reader

import com.ericmschmidt.classicsreader.data.WorkInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogModelsTest {

    private val shaA = "a".repeat(64)
    private val shaB = "b".repeat(64)

    @Test
    fun catalogParser_parsesValidManifestAndSkipsUnsafeWorks() {
        val raw = """
            {
              "catalogVersion": 1,
              "app": "latin",
              "baseUrl": "https://github.com/telpirion/ClassicsReaderAndroid/releases/download/catalog-v1",
              "flatAssets": true,
              "works": [
                {
                  "id": "Horace",
                  "version": 1,
                  "bundled": false,
                  "workType": "poem",
                  "title": "Carmina",
                  "author": "Horace",
                  "englishTitle": "Odes",
                  "englishAuthor": "Horace",
                  "description": "Four books of lyric poetry.",
                  "original": {
                    "file": "books/Horace_la.epub",
                    "sizeBytes": 148996,
                    "sha256": "$shaA",
                    "url": "https://github.com/telpirion/ClassicsReaderAndroid/releases/download/catalog-v1/Horace_la.epub"
                  },
                  "translation": {
                    "file": "books/Horace_en.epub",
                    "sizeBytes": 155774,
                    "sha256": "$shaB"
                  }
                },
                {
                  "id": "../evil",
                  "version": 1,
                  "bundled": false,
                  "title": "Evil",
                  "original": {"file": "books/e.epub", "sizeBytes": 1, "sha256": "$shaA"},
                  "translation": {"file": "books/e2.epub", "sizeBytes": 1, "sha256": "$shaB"}
                }
              ]
            }
        """.trimIndent()

        val manifest = CatalogParser.parseManifest(raw)
        assertNotNull(manifest)
        assertEquals(1, manifest!!.catalogVersion)
        assertEquals("latin", manifest.app)
        assertEquals(1, manifest.works.size)
        val horace = manifest.worksById["Horace"]!!
        assertEquals("Four books of lyric poetry.", horace.description)
        assertEquals(304_770L, horace.totalSizeBytes)
        assertEquals(
            "https://github.com/telpirion/ClassicsReaderAndroid/releases/download/catalog-v1/Horace_la.epub",
            CatalogSecurity.resolveDownloadUrl(manifest, horace.original),
        )
        assertEquals(
            "https://github.com/telpirion/ClassicsReaderAndroid/releases/download/catalog-v1/Horace_en.epub",
            CatalogSecurity.resolveDownloadUrl(manifest, horace.translation),
        )
    }

    @Test
    fun catalogParser_roundTripsInstalledBookRecord() {
        val record = InstalledBookRecord(
            workId = "Herodotus",
            version = 2,
            originalFile = "Herodotus_grc.epub",
            translationFile = "Herodotus_en.epub",
            originalSha256 = shaA,
            translationSha256 = shaB,
        )
        val encoded = CatalogParser.serializeInstalled(record)
        assertEquals(record, CatalogParser.parseInstalled(encoded))
    }

    @Test
    fun catalogSecurity_rejectsTraversalNonHttpsAndBadSha() {
        assertTrue(CatalogSecurity.isSafeWorkId("CaesarBG"))
        assertTrue(CatalogSecurity.isSafeWorkId("Plato_Rep-1"))
        assertFalse(CatalogSecurity.isSafeWorkId("../foo"))
        assertFalse(CatalogSecurity.isSafeWorkId("a/b"))
        assertFalse(CatalogSecurity.isSafeWorkId(""))

        assertTrue(CatalogSecurity.isSafeEpubFilename("Horace_la.epub"))
        assertFalse(CatalogSecurity.isSafeEpubFilename("../Horace_la.epub"))
        assertFalse(CatalogSecurity.isSafeEpubFilename(".hidden.epub"))
        assertFalse(CatalogSecurity.isSafeEpubFilename("Horace_la.zip"))

        assertTrue(CatalogSecurity.isSafeHttpsUrl("https://github.com/telpirion/repo/file.epub"))
        assertFalse(CatalogSecurity.isSafeHttpsUrl("http://github.com/telpirion/repo/file.epub"))
        assertFalse(CatalogSecurity.isSafeHttpsUrl("file:///etc/passwd"))
        assertFalse(CatalogSecurity.isSafeHttpsUrl("https://user@github.com/file.epub"))
        assertFalse(CatalogSecurity.isSafeHttpsUrl("https://"))

        assertTrue(CatalogSecurity.isValidSha256(shaA))
        assertFalse(CatalogSecurity.isValidSha256("abcd"))
        assertFalse(CatalogSecurity.isValidSha256("z".repeat(64)))

        val httpFile = CatalogFile("books/x.epub", 10, shaA, url = "http://example.com/x.epub")
        val manifest = CatalogManifest(1, "latin", baseUrl = "https://example.com/rel", flatAssets = true)
        assertNull(CatalogSecurity.resolveDownloadUrl(manifest, httpFile))

        val nestedManifest = CatalogManifest(1, "latin", baseUrl = "https://cdn.example.com/latin", flatAssets = false)
        assertEquals(
            "https://cdn.example.com/latin/books/Horace_la.epub",
            CatalogSecurity.resolveDownloadUrl(nestedManifest, CatalogFile("books/Horace_la.epub", 10, shaA)),
        )
    }

    @Test
    fun bookStateResolver_mapsAllLifecycleStates() {
        val catWork = CatalogWork(
            id = "Horace",
            version = 2,
            bundled = false,
            workType = "poem",
            title = "Carmina",
            author = "Horace",
            englishTitle = "Odes",
            englishAuthor = "Horace",
            original = CatalogFile("books/Horace_la.epub", 100, shaA),
            translation = CatalogFile("books/Horace_en.epub", 200, shaB),
        )
        val installedV1 = InstalledBookRecord("Horace", 1, "Horace_la.epub", "Horace_en.epub", shaA, shaB)
        val installedV2 = installedV1.copy(version = 2)
        val paths = "/files/Horace_la.epub" to "/files/Horace_en.epub"

        assertEquals(
            BookDownloadState.Bundled,
            BookStateResolver.resolve(true, catWork, null, null, false, null, null),
        )
        assertEquals(
            BookDownloadState.Available(300L),
            BookStateResolver.resolve(false, catWork, null, null, false, null, null),
        )
        assertEquals(
            BookDownloadState.Downloading(0.5f),
            BookStateResolver.resolve(false, catWork, null, null, true, 0.5f, "old err"),
        )
        assertEquals(
            BookDownloadState.Failed("offline", 300L),
            BookStateResolver.resolve(false, catWork, null, null, false, null, "offline"),
        )
        assertEquals(
            BookDownloadState.Downloaded(2, paths.first, paths.second),
            BookStateResolver.resolve(false, catWork, installedV2, paths, false, null, null),
        )
        assertEquals(
            BookDownloadState.UpdateAvailable(1, 2, 300L, paths.first, paths.second),
            BookStateResolver.resolve(false, catWork, installedV1, paths, false, null, "old err"),
        )
    }

    @Test
    fun bookSizeFormatter_formatsReadableSizes() {
        assertEquals("", BookSizeFormatter.format(0L))
        assertEquals("512 B", BookSizeFormatter.format(512L))
        assertEquals("305 KB", BookSizeFormatter.format(304_770L))
        assertEquals("1.2 MB", BookSizeFormatter.format(1_240_686L))
        assertEquals("2 MB", BookSizeFormatter.format(2_000_000L))
    }

    @Test
    fun catalogRefreshPolicy_enforcesSixHourCooldown() {
        val sixHours = CatalogRefreshPolicy.DEFAULT_COOLDOWN_MS
        assertEquals(6L * 60L * 60L * 1000L, sixHours)
        assertTrue(CatalogRefreshPolicy.shouldAutoRefresh(lastRefreshedAtMs = 0L, nowMs = 1_000L))
        assertFalse(CatalogRefreshPolicy.shouldAutoRefresh(lastRefreshedAtMs = 1_000_000L, nowMs = 1_000_000L + sixHours - 1L))
        assertTrue(CatalogRefreshPolicy.shouldAutoRefresh(lastRefreshedAtMs = 1_000_000L, nowMs = 1_000_000L + sixHours))
        assertTrue(CatalogRefreshPolicy.shouldAutoRefresh(lastRefreshedAtMs = 1_000_000L, nowMs = 1_000_000L + sixHours + 60_000L))
        // Backwards wall-clock jump should not lock out refreshes indefinitely.
        assertTrue(CatalogRefreshPolicy.shouldAutoRefresh(lastRefreshedAtMs = 5_000_000L, nowMs = 4_000_000L))
    }

    @Test
    fun librarySectionPartitioner_separatesOnDeviceFromAvailableToDownload() {
        val bundled = WorkInfo(id = "CaesarBG", title = "De Bello Gallico", isBundled = true)
        val downloaded = WorkInfo(id = "Horace", title = "Carmina", isBundled = false)
        val updatable = WorkInfo(id = "Petronius", title = "Satyricon", isBundled = false)
        val available = WorkInfo(id = "VergEcl", title = "Eclogues", isBundled = false)
        val downloading = WorkInfo(id = "CicCatil", title = "In Catilinam", isBundled = false)
        val failed = WorkInfo(id = "SalJug", title = "Bellum Jugurthinum", isBundled = false)

        val states = mapOf(
            "CaesarBG" to BookDownloadState.Bundled,
            "Horace" to BookDownloadState.Downloaded(1, "/a.epub", "/b.epub"),
            "Petronius" to BookDownloadState.UpdateAvailable(1, 2, 100L, "/c.epub", "/d.epub"),
            "VergEcl" to BookDownloadState.Available(120_000L),
            "CicCatil" to BookDownloadState.Downloading(0.4f),
            "SalJug" to BookDownloadState.Failed("offline", 200_000L),
        )

        val sections = LibrarySectionPartitioner.partition(
            works = listOf(bundled, available, downloaded, downloading, updatable, failed),
            downloadStates = states,
        )
        assertEquals(listOf("CaesarBG", "Horace", "Petronius"), sections.onDevice.map { it.id })
        assertEquals(listOf("VergEcl", "CicCatil", "SalJug"), sections.availableToDownload.map { it.id })
    }
}
