package com.telpirion.compose.downloads

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.ericmschmidt.classicsreader.reader.CatalogSecurity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * `WorkManager` worker that downloads an original + translation EPUB pair over HTTPS into `.tmp`
 * files, verifies byte sizes and SHA-256 checksums, and atomically commits them with `manifest.json`.
 */
class BookDownloadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val workId = inputData.getString(KEY_WORK_ID).orEmpty()
        val version = inputData.getInt(KEY_VERSION, 1)
        val origFilename = inputData.getString(KEY_ORIG_FILE).orEmpty()
        val origUrl = inputData.getString(KEY_ORIG_URL).orEmpty()
        val origSize = inputData.getLong(KEY_ORIG_SIZE, 0L)
        val origSha = inputData.getString(KEY_ORIG_SHA).orEmpty()
        val transFilename = inputData.getString(KEY_TRANS_FILE).orEmpty()
        val transUrl = inputData.getString(KEY_TRANS_URL).orEmpty()
        val transSize = inputData.getLong(KEY_TRANS_SIZE, 0L)
        val transSha = inputData.getString(KEY_TRANS_SHA).orEmpty()

        if (!CatalogSecurity.isSafeWorkId(workId) ||
            !CatalogSecurity.isSafeEpubFilename(origFilename) ||
            !CatalogSecurity.isSafeEpubFilename(transFilename) ||
            !CatalogSecurity.isSafeHttpsUrl(origUrl) ||
            !CatalogSecurity.isSafeHttpsUrl(transUrl) ||
            !CatalogSecurity.isValidSha256(origSha) ||
            !CatalogSecurity.isValidSha256(transSha)
        ) {
            return@withContext Result.failure(workDataOf(KEY_ERROR to "Invalid download metadata."))
        }

        val storage = BookStorage(applicationContext)
        val dir = storage.bookDir(workId)
        val origTmp = File(dir, "$origFilename.tmp")
        val transTmp = File(dir, "$transFilename.tmp")
        val totalExpected = (origSize.coerceAtLeast(0L)) + (transSize.coerceAtLeast(0L))
        var downloadedSoFar = 0L
        var lastReportedPct = -1

        try {
            setProgress(workDataOf(KEY_PROGRESS to 0f))

            suspend fun reportDelta(delta: Long) {
                downloadedSoFar += delta
                if (totalExpected > 0L) {
                    val pct = ((downloadedSoFar * 100L) / totalExpected).toInt().coerceIn(0, 99)
                    if (pct >= lastReportedPct + 5) {
                        lastReportedPct = pct
                        setProgress(workDataOf(KEY_PROGRESS to pct / 100f))
                    }
                }
            }

            HttpsFetcher.downloadVerifiedFile(
                urlString = origUrl,
                destTmp = origTmp,
                expectedSizeBytes = origSize,
                expectedSha256 = origSha,
                isCancelled = { isStopped },
                onBytesRead = ::reportDelta,
            )
            HttpsFetcher.downloadVerifiedFile(
                urlString = transUrl,
                destTmp = transTmp,
                expectedSizeBytes = transSize,
                expectedSha256 = transSha,
                isCancelled = { isStopped },
                onBytesRead = ::reportDelta,
            )

            storage.commitDownloadedPair(
                workId = workId,
                version = version,
                originalFilename = origFilename,
                originalTmp = origTmp,
                originalSha256 = origSha,
                translationFilename = transFilename,
                translationTmp = transTmp,
                translationSha256 = transSha,
            )
            setProgress(workDataOf(KEY_PROGRESS to 1f))
            Result.success()
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(workDataOf(KEY_ERROR to (t.message ?: "Download failed.")))
        } finally {
            origTmp.delete()
            transTmp.delete()
        }
    }

    companion object {
        const val WORK_TAG = "classics_book_download"
        const val WORK_ID_TAG_PREFIX = "book_id:"
        const val KEY_WORK_ID = "work_id"
        const val KEY_VERSION = "version"
        const val KEY_ORIG_FILE = "orig_file"
        const val KEY_ORIG_URL = "orig_url"
        const val KEY_ORIG_SIZE = "orig_size"
        const val KEY_ORIG_SHA = "orig_sha"
        const val KEY_TRANS_FILE = "trans_file"
        const val KEY_TRANS_URL = "trans_url"
        const val KEY_TRANS_SIZE = "trans_size"
        const val KEY_TRANS_SHA = "trans_sha"
        const val KEY_PROGRESS = "progress"
        const val KEY_ERROR = "error"

        fun uniqueWorkName(workId: String): String = "book_download_$workId"
    }
}
