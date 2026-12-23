package com.ericmschmidt.classicsreader.reader

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ericmschmidt.classicsreader.MyApplication
import com.ericmschmidt.classicsreader.data.PreferencesDataStore
import com.ericmschmidt.classicsreader.data.WorkInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One-shot navigation command sent to the attached [ReaderController]. */
data class ReaderJumpCommand(
    val id: Int,
    val href: String? = null,
    val chapterFilename: String? = null,
    val anchorId: String? = null,
    val progression: Double? = null,
    val position: Int? = null,
)

data class EpubReaderUiState(
    val workId: String = "",
    val title: String = "",
    val author: String = "",
    val isTranslation: Boolean = false,
    val isGrammar: Boolean = false,
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val publication: OpenedPublication? = null,
    val initialLocation: ReaderLocation? = null,
    val currentLocation: ReaderLocation? = null,
    val totalPositions: Int = 0,
    val tocItems: List<ReaderTocItem> = emptyList(),
    val tocFilter: String = "",
    val filteredTocItems: List<ReaderTocItem> = emptyList(),
    val hasSectionIndex: Boolean = false,
    val sectionQuery: String = "",
    val sectionJumpNotFound: Boolean = false,
    val pendingJump: ReaderJumpCommand? = null,
    val hasCompanion: Boolean = false,
    val companionTitle: String = "",
    val isCompanionLoading: Boolean = false,
    val companionError: String? = null,
    val companionPublication: OpenedPublication? = null,
    val companionInitialTarget: CompanionTarget? = null,
    val pendingCompanionJump: ReaderJumpCommand? = null,
) {
    val positionLabel: String get() = ReaderFormatting.formatPosition(currentLocation, totalPositions)
}

/**
 * ViewModel for EPUB 3 books and integrated grammars (Smyth, Allen & Greenough).
 *
 * Loads publications asynchronously (never calling `runBlocking` in `init`), restores and persists
 * reading positions in DataStore (migrating legacy `SharedPreferences` `"bookIndex,lineIndex"` on
 * first open), supports grammar `§` section-number jumps via `OEBPS/sections.json`, and opens the
 * companion translation EPUB **lazily** with canonical anchor sync.
 */
class EpubReaderViewModel(
    private val workInfo: WorkInfo,
    private val isTranslation: Boolean,
    private val repository: PublicationRepository,
    private val progressStore: ReadingProgressStore,
    private val onRecordRecentlyRead: suspend (String) -> Unit,
    private val saveDebounceMs: Long = SAVE_DEBOUNCE_MS,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val externalScope: CoroutineScope? = null,
) : ViewModel() {

    private val scope: CoroutineScope get() = externalScope ?: viewModelScope
    private val isGrammar: Boolean = workInfo.workType == WorkInfo.WorkType.GRAMMAR

    private val primarySource: ReaderSource? = resolveSource(workInfo, isTranslation)
    private val companionSource: ReaderSource? =
        if (isGrammar) null else resolveSource(workInfo, !isTranslation)

    private val displayTitle: String = if (isTranslation && workInfo.englishTitle.isNotBlank()) {
        workInfo.englishTitle
    } else {
        workInfo.title
    }
    private val companionDisplayTitle: String = if (isTranslation) {
        workInfo.title
    } else {
        workInfo.englishTitle.ifBlank { workInfo.title }
    }

    private var sectionsMap: Map<String, String> = emptyMap()
    private var primaryAnchorIndex: AnchorIndex? = null
    private var companionAnchorIndex: AnchorIndex? = null
    private var saveJob: Job? = null
    private var companionJob: Job? = null
    private var jumpCounter = 0

    private val _uiState = MutableStateFlow(
        EpubReaderUiState(
            workId = workInfo.id,
            title = displayTitle,
            author = if (isTranslation && workInfo.englishAuthor.isNotBlank()) workInfo.englishAuthor else workInfo.author,
            isTranslation = isTranslation,
            isGrammar = isGrammar,
            hasCompanion = companionSource != null,
            companionTitle = companionDisplayTitle,
        ),
    )
    val uiState: StateFlow<EpubReaderUiState> = _uiState.asStateFlow()

    init {
        loadPrimary()
    }

    fun retryLoad() {
        if (_uiState.value.publication == null) {
            loadPrimary()
        }
    }

    private fun loadPrimary() {
        val source = primarySource
        if (source == null) {
            _uiState.update { it.copy(isLoading = false, errorMessage = "No EPUB file configured for ${workInfo.title}.") }
            return
        }
        scope.launch(mainDispatcher) {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                if (!isGrammar && workInfo.id.isNotBlank()) {
                    onRecordRecentlyRead(workInfo.id)
                }
                val opened = repository.open(source, loadSections = isGrammar)
                sectionsMap = opened.sections

                val savedJson = progressStore.loadLocatorJson(workInfo.id, isTranslation)
                val initialLocation = if (!savedJson.isNullOrBlank()) {
                    ReaderLocation(href = "", rawJson = savedJson)
                } else {
                    val legacy = progressStore.loadLegacyPosition(workInfo.id)
                    if (legacy != null && opened.chapterFilenames.isNotEmpty()) {
                        val chapterIdx = legacy.first.coerceIn(0, opened.chapterFilenames.lastIndex)
                        ReaderLocation(href = opened.chapterFilenames[chapterIdx])
                    } else {
                        null
                    }
                }

                val flatToc = ReaderFormatting.flattenToc(opened.tableOfContents)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = null,
                        publication = opened,
                        initialLocation = initialLocation,
                        currentLocation = initialLocation ?: opened.chapterFilenames.firstOrNull()
                            ?.let { ch -> ReaderLocation(href = ch, position = if (opened.totalPositions > 0) 1 else null, totalProgression = 0.0) },
                        totalPositions = opened.totalPositions,
                        tocItems = opened.tableOfContents,
                        filteredTocItems = flatToc,
                        hasSectionIndex = sectionsMap.isNotEmpty(),
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(isLoading = false, errorMessage = t.message ?: "Unable to open publication.")
                }
            }
        }
    }

    fun onLocationChanged(location: ReaderLocation) {
        _uiState.update { it.copy(currentLocation = location) }
        val json = location.rawJson ?: return
        saveJob?.cancel()
        saveJob = scope.launch(mainDispatcher) {
            if (saveDebounceMs > 0) delay(saveDebounceMs)
            progressStore.saveLocatorJson(workInfo.id, isTranslation, json)
        }
    }

    fun onTocFilterChange(filter: String) {
        _uiState.update { state ->
            state.copy(
                tocFilter = filter,
                filteredTocItems = ReaderFormatting.flattenToc(state.tocItems, filter),
            )
        }
    }

    fun jumpToHref(href: String) {
        if (href.isBlank()) return
        val cmd = ReaderJumpCommand(id = ++jumpCounter, href = href)
        _uiState.update { it.copy(pendingJump = cmd) }
    }

    fun jumpToAnchor(
        chapterFilename: String,
        anchorId: String? = null,
        progression: Double? = null,
        position: Int? = null,
    ) {
        if (position == null && chapterFilename.isBlank()) return
        val cmd = ReaderJumpCommand(
            id = ++jumpCounter,
            chapterFilename = chapterFilename.ifBlank { null },
            anchorId = anchorId,
            progression = progression,
            position = position,
        )
        _uiState.update { it.copy(pendingJump = cmd) }
    }

    fun consumePendingJump(id: Int) {
        _uiState.update { if (it.pendingJump?.id == id) it.copy(pendingJump = null) else it }
    }

    fun onSectionQueryChange(query: String) {
        _uiState.update { it.copy(sectionQuery = query, sectionJumpNotFound = false) }
    }

    fun jumpToSection(query: String = _uiState.value.sectionQuery): Boolean {
        val targetHref = GrammarSectionIndex.lookup(sectionsMap, query)
        if (targetHref == null) {
            _uiState.update { it.copy(sectionJumpNotFound = query.isNotBlank()) }
            return false
        }
        val chapter = targetHref.substringBefore('#').substringAfterLast('/')
        val anchor = targetHref.substringAfter('#', missingDelimiterValue = "").ifBlank { null }
        val cmd = ReaderJumpCommand(
            id = ++jumpCounter,
            chapterFilename = chapter,
            anchorId = anchor,
        )
        _uiState.update {
            it.copy(
                sectionJumpNotFound = false,
                pendingJump = cmd,
            )
        }
        return true
    }

    /** Lazily loads the companion translation EPUB and jumps to the nearest synced anchor. */
    fun openOrSyncCompanion(visibleAnchorId: String? = null) {
        val compSource = companionSource ?: return
        val primSource = primarySource ?: return
        val state = _uiState.value
        val primaryPub = state.publication ?: return
        val currentLoc = state.currentLocation

        companionJob?.cancel()
        companionJob = scope.launch(mainDispatcher) {
            val alreadyOpen = _uiState.value.companionPublication
            if (alreadyOpen == null) {
                _uiState.update { it.copy(isCompanionLoading = true, companionError = null) }
            }
            try {
                val companionPub = alreadyOpen ?: repository.open(compSource, loadSections = false)
                val primIdx = primaryAnchorIndex ?: repository.loadAnchorIndex(primSource).also { primaryAnchorIndex = it }
                val compIdx = companionAnchorIndex ?: repository.loadAnchorIndex(compSource).also { companionAnchorIndex = it }

                val chapterFile = currentLoc?.chapterFilename.orEmpty()
                val chapterIdx = primaryPub.chapterFilenames.indexOf(chapterFile)
                val target = AnchorSyncHelper.resolveCompanionTarget(
                    sourceChapterFilename = chapterFile,
                    sourceChapterIndex = chapterIdx,
                    sourceAnchorId = visibleAnchorId ?: currentLoc?.fragment,
                    sourceProgression = currentLoc?.progression,
                    sourceRootAnchor = primIdx.chapterRootAnchor[chapterFile],
                    companionIndex = compIdx,
                    companionChapters = companionPub.chapterFilenames,
                )

                val jumpCmd = if (alreadyOpen != null && target != null) {
                    ReaderJumpCommand(
                        id = ++jumpCounter,
                        chapterFilename = target.chapterFilename,
                        anchorId = target.anchorId,
                        progression = target.progression,
                    )
                } else {
                    null
                }

                _uiState.update {
                    it.copy(
                        isCompanionLoading = false,
                        companionError = null,
                        companionPublication = companionPub,
                        companionInitialTarget = target ?: it.companionInitialTarget,
                        pendingCompanionJump = jumpCmd,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isCompanionLoading = false,
                        companionError = t.message ?: "Unable to load companion translation.",
                    )
                }
            }
        }
    }

    fun consumePendingCompanionJump(id: Int) {
        _uiState.update { if (it.pendingCompanionJump?.id == id) it.copy(pendingCompanionJump = null) else it }
    }

    override fun onCleared() {
        super.onCleared()
        saveJob?.cancel()
        companionJob?.cancel()
        _uiState.value.publication?.close()
        _uiState.value.companionPublication?.close()
    }

    companion object {
        private const val SAVE_DEBOUNCE_MS = 300L

        internal fun resolveSource(workInfo: WorkInfo, isTranslation: Boolean): ReaderSource? {
            val asset = if (isTranslation) workInfo.englishEpubAsset else workInfo.epubAsset
            if (asset.isBlank()) return null
            return if (asset.startsWith("/")) {
                ReaderSource.LocalFile(asset)
            } else {
                ReaderSource.BundledAsset(asset)
            }
        }

        fun factory(
            application: Application,
            workInfo: WorkInfo,
            isTranslation: Boolean,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                val appContext = application.applicationContext
                val prefs = PreferencesDataStore(appContext)
                return EpubReaderViewModel(
                    workInfo = workInfo,
                    isTranslation = isTranslation,
                    repository = ReadiumPublicationRepository(appContext),
                    progressStore = ReadingProgressStore(appContext),
                    onRecordRecentlyRead = { id -> prefs.updateRecentlyRead(id) },
                ) as T
            }
        }

        fun resolveWorkInfo(workId: String?, isGrammar: Boolean): WorkInfo? {
            val library = MyApplication.applicationInstance().library
            return if (isGrammar) library.getEpubGrammar() else library.getCatalogWorkById(workId)
        }
    }
}
