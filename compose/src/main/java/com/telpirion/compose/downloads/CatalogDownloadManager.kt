package com.telpirion.compose.downloads

import android.app.Application
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.ericmschmidt.classicsreader.MyApplication
import com.ericmschmidt.classicsreader.data.Library
import com.ericmschmidt.classicsreader.data.WorkInfo
import com.ericmschmidt.classicsreader.data.defaultImages
import com.ericmschmidt.classicsreader.reader.BookDownloadManager
import com.ericmschmidt.classicsreader.reader.BookDownloadState
import com.ericmschmidt.classicsreader.reader.BookStateResolver
import com.ericmschmidt.classicsreader.reader.CatalogManifest
import com.ericmschmidt.classicsreader.reader.CatalogParser
import com.ericmschmidt.classicsreader.reader.CatalogRefreshPolicy
import com.ericmschmidt.classicsreader.reader.CatalogSecurity
import com.ericmschmidt.classicsreader.reader.CatalogWork
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import androidx.work.WorkInfo as WmWorkInfo

/**
 * Android implementation of [BookDownloadManager] backed by [BookStorage] and [WorkManager].
 *
 * Loads the bundled `assets/catalog.json` offline baseline (merged with any cached refresh) and
 * scans `filesDir/books/` immediately on startup, then checks the remote catalog manifest once in
 * the foreground if at least [CatalogRefreshPolicy.DEFAULT_COOLDOWN_MS] (6 hours) has elapsed
 * since the last successful refresh. Never refreshes in the background.
 */
class CatalogDownloadManager(
    context: Context,
    private val library: Library,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
    private val autoRefreshOnInit: Boolean = true,
) : BookDownloadManager {

    private val appContext = context.applicationContext
    private val storage = BookStorage(appContext)
    private val workManager: WorkManager by lazy { WorkManager.getInstance(appContext) }

    private val _manifest = MutableStateFlow<CatalogManifest?>(null)
    private val _installed = MutableStateFlow<Map<String, InstalledBook>>(emptyMap())
    private val _workerSnapshots = MutableStateFlow<Map<String, WorkerSnapshot>>(emptyMap())
    private val _localFailures = MutableStateFlow<Map<String, String>>(emptyMap())

    private val _works = MutableStateFlow<List<WorkInfo>>(library.getCatalogWorks())
    val works: StateFlow<List<WorkInfo>> = _works.asStateFlow()

    private val _downloadStates = MutableStateFlow<Map<String, BookDownloadState>>(
        library.getCatalogWorks().associate { w ->
            w.id to if (w.isBundled) BookDownloadState.Bundled else BookDownloadState.Available(0L)
        },
    )
    override val downloadStates: StateFlow<Map<String, BookDownloadState>> = _downloadStates.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    init {
        scope.launch {
            val (manifest, installed, lastRefreshMs) = withContext(ioDispatcher) {
                val bundled = library.getCatalogAssetName()?.let { storage.readBundledCatalog(it) }
                val cached = storage.readCachedCatalog()
                val chosen = chooseManifest(bundled, cached)
                Triple(chosen, storage.scanInstalled(), storage.readLastCatalogRefreshTimeMs())
            }
            _manifest.value = manifest
            _installed.value = installed
            recompute()

            if (autoRefreshOnInit && CatalogRefreshPolicy.shouldAutoRefresh(lastRefreshMs, clock())) {
                refreshCatalog()
            }
        }

        scope.launch {
            workManager.getWorkInfosByTagFlow(BookDownloadWorker.WORK_TAG)
                .catch { /* Keep local state intact if WorkManager cannot be queried. */ }
                .collect { infos ->
                    val next = HashMap<String, WorkerSnapshot>()
                    var sawSuccess = false
                    for (info in infos) {
                        val workId = info.tags
                            .firstOrNull { it.startsWith(BookDownloadWorker.WORK_ID_TAG_PREFIX) }
                            ?.removePrefix(BookDownloadWorker.WORK_ID_TAG_PREFIX)
                            ?: continue
                        val prev = next[workId]
                        if (info.state == WmWorkInfo.State.SUCCEEDED) {
                            sawSuccess = true
                        }
                        if (prev == null || isHigherPriority(info.state, prev.state)) {
                            next[workId] = WorkerSnapshot(
                                state = info.state,
                                progress = info.progress.getFloat(BookDownloadWorker.KEY_PROGRESS, -1f)
                                    .takeIf { it in 0f..1f },
                                error = info.outputData.getString(BookDownloadWorker.KEY_ERROR),
                            )
                        }
                    }
                    _workerSnapshots.value = next
                    if (sawSuccess) {
                        _installed.value = withContext(ioDispatcher) { storage.scanInstalled() }
                    }
                    recompute()
                }
        }
    }

    override fun enqueueDownload(workId: String) {
        val manifest = _manifest.value ?: return
        val entry = manifest.worksById[workId] ?: return
        val origUrl = CatalogSecurity.resolveDownloadUrl(manifest, entry.original)
        val transUrl = CatalogSecurity.resolveDownloadUrl(manifest, entry.translation)
        if (origUrl == null || transUrl == null) {
            _localFailures.value = _localFailures.value + (workId to "No valid HTTPS URL configured.")
            recompute()
            return
        }
        _localFailures.value = _localFailures.value - workId
        val data = workDataOf(
            BookDownloadWorker.KEY_WORK_ID to workId,
            BookDownloadWorker.KEY_VERSION to entry.version,
            BookDownloadWorker.KEY_ORIG_FILE to entry.original.filename,
            BookDownloadWorker.KEY_ORIG_URL to origUrl,
            BookDownloadWorker.KEY_ORIG_SIZE to entry.original.sizeBytes,
            BookDownloadWorker.KEY_ORIG_SHA to entry.original.sha256,
            BookDownloadWorker.KEY_TRANS_FILE to entry.translation.filename,
            BookDownloadWorker.KEY_TRANS_URL to transUrl,
            BookDownloadWorker.KEY_TRANS_SIZE to entry.translation.sizeBytes,
            BookDownloadWorker.KEY_TRANS_SHA to entry.translation.sha256,
        )
        val request = OneTimeWorkRequestBuilder<BookDownloadWorker>()
            .setInputData(data)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .addTag(BookDownloadWorker.WORK_TAG)
            .addTag("${BookDownloadWorker.WORK_ID_TAG_PREFIX}$workId")
            .build()
        workManager.enqueueUniqueWork(
            BookDownloadWorker.uniqueWorkName(workId),
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    override fun cancelDownload(workId: String) {
        if (!CatalogSecurity.isSafeWorkId(workId)) return
        workManager.cancelUniqueWork(BookDownloadWorker.uniqueWorkName(workId))
    }

    override fun deleteDownload(workId: String) {
        if (!CatalogSecurity.isSafeWorkId(workId)) return
        workManager.cancelUniqueWork(BookDownloadWorker.uniqueWorkName(workId))
        scope.launch {
            withContext(ioDispatcher) { storage.deleteBook(workId) }
            _installed.value = withContext(ioDispatcher) { storage.scanInstalled() }
            _localFailures.value = _localFailures.value - workId
            recompute()
        }
    }

    override suspend fun refreshCatalog(): Result<Unit> {
        val remoteUrl = library.getRemoteCatalogUrl()
            ?: return Result.failure(IOException("No remote catalog URL configured."))
        if (_isRefreshing.value) return Result.success(Unit)
        _isRefreshing.value = true
        return try {
            val parsed = withContext(ioDispatcher) {
                val raw = HttpsFetcher.fetchText(remoteUrl)
                val manifest = CatalogParser.parseManifest(raw)
                    ?: throw IOException("Remote catalog could not be parsed.")
                val bundled = library.getCatalogAssetName()?.let { storage.readBundledCatalog(it) }
                if (bundled != null && manifest.app != bundled.app) {
                    throw IOException("Remote catalog app mismatch.")
                }
                storage.writeCachedCatalog(raw)
                storage.writeLastCatalogRefreshTimeMs(clock())
                chooseManifest(bundled, manifest) ?: manifest
            }
            _manifest.value = parsed
            recompute()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            _isRefreshing.value = false
        }
    }

    fun resolveWork(workId: String?, isGrammar: Boolean): WorkInfo? {
        if (isGrammar) return library.getEpubGrammar()
        if (workId.isNullOrBlank()) return null
        return _works.value.firstOrNull { it.id == workId } ?: library.getCatalogWorkById(workId)
    }

    private fun recompute() {
        val manifest = _manifest.value
        val installed = _installed.value
        val workers = _workerSnapshots.value
        val localFailures = _localFailures.value

        val baseWorks = library.getCatalogWorks()
        val knownIds = baseWorks.mapTo(HashSet()) { it.id }
        val merged = ArrayList<WorkInfo>(baseWorks.size + (manifest?.works?.size ?: 0))
        val states = LinkedHashMap<String, BookDownloadState>()

        for (work in baseWorks) {
            val catWork = manifest?.worksById?.get(work.id)
            val state = computeState(work.isBundled, work.id, catWork, installed[work.id], workers[work.id], localFailures[work.id])
            states[work.id] = state
            val enriched = if (work.description.isBlank() && !catWork?.description.isNullOrBlank()) {
                work.copy(description = catWork.description)
            } else {
                work
            }
            merged.add(applyStatePaths(enriched, state))
        }

        // Surface any newly published works added to a refreshed catalog.json without requiring an app update.
        if (manifest != null) {
            for (catWork in manifest.works) {
                if (catWork.id in knownIds || catWork.bundled) continue
                val synthetic = catWork.toWorkInfo(merged.size)
                val state = computeState(false, catWork.id, catWork, installed[catWork.id], workers[catWork.id], localFailures[catWork.id])
                states[catWork.id] = state
                merged.add(applyStatePaths(synthetic, state))
            }
        }

        _works.value = merged
        _downloadStates.value = states
    }

    private fun computeState(
        isBundled: Boolean,
        workId: String,
        catWork: CatalogWork?,
        installed: InstalledBook?,
        worker: WorkerSnapshot?,
        localFailure: String?,
    ): BookDownloadState {
        val isDownloading = worker != null &&
            (worker.state == WmWorkInfo.State.ENQUEUED || worker.state == WmWorkInfo.State.RUNNING || worker.state == WmWorkInfo.State.BLOCKED)
        val workerFailure = if (worker?.state == WmWorkInfo.State.FAILED) worker.error ?: "Download failed." else null
        return BookStateResolver.resolve(
            isBundled = isBundled,
            catalogWork = catWork,
            installed = installed?.record,
            installedPaths = installed?.let { it.originalPath to it.translationPath },
            isDownloading = isDownloading,
            downloadProgress = worker?.progress,
            failureMessage = localFailure ?: workerFailure,
        )
    }

    private fun applyStatePaths(work: WorkInfo, state: BookDownloadState): WorkInfo = when (state) {
        is BookDownloadState.Downloaded -> work.copy(
            epubAsset = state.originalPath,
            englishEpubAsset = state.translationPath,
        )
        is BookDownloadState.UpdateAvailable -> work.copy(
            epubAsset = state.originalPath,
            englishEpubAsset = state.translationPath,
        )
        is BookDownloadState.Bundled -> work
        else -> if (work.isBundled) work else work.copy(epubAsset = "", englishEpubAsset = "")
    }

    private fun CatalogWork.toWorkInfo(index: Int): WorkInfo = WorkInfo(
        id = id,
        title = title,
        author = author,
        englishTitle = englishTitle,
        englishAuthor = englishAuthor,
        editor = editor,
        translator = translator,
        description = description,
        workType = if (workType.equals("poem", ignoreCase = true)) WorkInfo.WorkType.POEM else WorkInfo.WorkType.PROSE,
        image = defaultImages[index.mod(defaultImages.size)],
        format = WorkInfo.ContentFormat.EPUB,
        epubAsset = "",
        englishEpubAsset = "",
        isBundled = false,
    )

    private fun chooseManifest(bundled: CatalogManifest?, cached: CatalogManifest?): CatalogManifest? {
        if (bundled == null) return cached
        if (cached == null || cached.app != bundled.app || cached.catalogVersion < bundled.catalogVersion) {
            return bundled
        }
        // Keep the bundled app's `bundled` flags authoritative even if a newer remote catalog loads.
        val bundledIds = bundled.works.filter { it.bundled }.mapTo(HashSet()) { it.id }
        val mergedWorks = cached.works.map { w ->
            if (w.id in bundledIds) w.copy(bundled = true) else w.copy(bundled = false)
        }
        val cachedIds = mergedWorks.mapTo(HashSet()) { it.id }
        val missingBundled = bundled.works.filter { it.bundled && it.id !in cachedIds }
        return cached.copy(works = mergedWorks + missingBundled)
    }

    private fun isHigherPriority(candidate: WmWorkInfo.State, existing: WmWorkInfo.State): Boolean =
        statePriority(candidate) > statePriority(existing)

    private fun statePriority(state: WmWorkInfo.State): Int = when (state) {
        WmWorkInfo.State.RUNNING -> 4
        WmWorkInfo.State.ENQUEUED, WmWorkInfo.State.BLOCKED -> 3
        WmWorkInfo.State.FAILED -> 2
        WmWorkInfo.State.SUCCEEDED -> 1
        WmWorkInfo.State.CANCELLED -> 0
    }

    private data class WorkerSnapshot(
        val state: WmWorkInfo.State,
        val progress: Float?,
        val error: String?,
    )
}

/** Activity-scoped ViewModel exposing the merged EPUB catalog and per-work download states. */
class CatalogViewModel(
    application: Application,
    library: Library,
) : ViewModel() {

    private val manager = CatalogDownloadManager(
        context = application.applicationContext,
        library = library,
        scope = viewModelScope,
    )

    val works: StateFlow<List<WorkInfo>> = manager.works
    val downloadStates: StateFlow<Map<String, BookDownloadState>> = manager.downloadStates
    val isRefreshing: StateFlow<Boolean> = manager.isRefreshing

    fun download(workId: String) = manager.enqueueDownload(workId)
    fun cancel(workId: String) = manager.cancelDownload(workId)
    fun delete(workId: String) = manager.deleteDownload(workId)
    fun resolveWork(workId: String?, isGrammar: Boolean): WorkInfo? = manager.resolveWork(workId, isGrammar)

    fun refreshCatalog() {
        viewModelScope.launch { manager.refreshCatalog() }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = this[APPLICATION_KEY] as Application
                val library = MyApplication.applicationInstance().library
                CatalogViewModel(application, library)
            }
        }
    }
}
