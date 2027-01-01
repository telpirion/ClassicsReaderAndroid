package com.ericmschmidt.classicsreader.desktop

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.ericmschmidt.classicsreader.data.DictionaryDataSource
import com.ericmschmidt.classicsreader.data.SQLiteDriverDictionaryDataSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream

/**
 * Extracts a bundled gzipped SQLite dictionary (`lewis.db.gz`, `ml.db.gz`, etc.) atomically
 * into [DesktopAppPaths.dictionaryDir] and returns a cross-platform [SQLiteDriverDictionaryDataSource]
 * backed by `BundledSQLiteDriver`.
 */
object DesktopDictionaryOpener {
    private const val COPY_BUFFER_BYTES = 16 * 1024

    fun createDataSource(
        paths: DesktopAppPaths,
        assetName: String,
        isGreek: Boolean,
        assetStamp: String,
        openAssetStream: () -> InputStream,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): DictionaryDataSource {
        return SQLiteDriverDictionaryDataSource(
            driver = BundledSQLiteDriver(),
            openDbPath = {
                ensureExtracted(
                    dictionaryDir = paths.dictionaryDir,
                    assetName = assetName,
                    assetStamp = assetStamp,
                    openAssetStream = openAssetStream,
                ).absolutePath
            },
            isGreek = isGreek,
            ioDispatcher = ioDispatcher,
        )
    }

    internal fun ensureExtracted(
        dictionaryDir: File,
        assetName: String,
        assetStamp: String,
        openAssetStream: () -> InputStream,
    ): File {
        dictionaryDir.mkdirs()
        val dbFileName = assetName.removeSuffix(".gz").ifBlank { "dictionary.db" }
        val dbFile = File(dictionaryDir, dbFileName)
        val stampFile = File(dictionaryDir, "$dbFileName.stamp")

        if (dbFile.exists() && stampFile.exists() && runCatching { stampFile.readText() }.getOrNull() == assetStamp) {
            return dbFile
        }

        val tmpFile = File(dictionaryDir, "$dbFileName.tmp")
        if (tmpFile.exists()) tmpFile.delete()
        try {
            BufferedInputStream(openAssetStream()).use { buffered ->
                buffered.mark(2)
                val b0 = buffered.read()
                val b1 = buffered.read()
                buffered.reset()
                val stream: InputStream = if (b0 == 0x1F && b1 == 0x8B) {
                    GZIPInputStream(buffered)
                } else {
                    buffered
                }
                stream.use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        val buf = ByteArray(COPY_BUFFER_BYTES)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                        }
                        output.fd.sync()
                    }
                }
            }
            if (dbFile.exists() && !dbFile.delete()) {
                error("Could not replace existing dictionary database ${dbFile.absolutePath}")
            }
            if (!tmpFile.renameTo(dbFile)) {
                error("Could not move extracted dictionary database into place: ${dbFile.absolutePath}")
            }
            stampFile.writeText(assetStamp)
        } finally {
            if (tmpFile.exists()) tmpFile.delete()
        }
        return dbFile
    }
}
