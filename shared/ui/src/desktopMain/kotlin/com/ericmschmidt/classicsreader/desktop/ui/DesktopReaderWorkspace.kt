package com.ericmschmidt.classicsreader.desktop.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.NoteAlt
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ericmschmidt.classicsreader.desktop.DesktopFileNotesRepository
import com.ericmschmidt.classicsreader.desktop.DesktopOpenedPublication
import com.ericmschmidt.classicsreader.desktop.DesktopPublicationRepository
import com.ericmschmidt.classicsreader.desktop.DesktopReadingProgressStore
import com.ericmschmidt.classicsreader.reader.AnchorIndex
import com.ericmschmidt.classicsreader.reader.AnchorSyncHelper
import com.ericmschmidt.classicsreader.reader.EpubChapterDocument
import com.ericmschmidt.classicsreader.reader.GrammarSectionIndex
import com.ericmschmidt.classicsreader.reader.NotesFilter
import com.ericmschmidt.classicsreader.reader.ReaderFormatting
import com.ericmschmidt.classicsreader.reader.ReaderLocation
import com.ericmschmidt.classicsreader.reader.ReaderNote
import com.ericmschmidt.classicsreader.reader.ReaderSource
import com.ericmschmidt.classicsreader.reader.ReaderWorkspaceState
import com.ericmschmidt.classicsreader.reader.SharedWorkItem
import com.ericmschmidt.classicsreader.reader.WorkspacePanel
import com.ericmschmidt.classicsreader.ui.EpubChapterView
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.UUID

/**
 * Desktop multi-panel EPUB 3.3 Reader Workspace driven by shared [ReaderWorkspaceState].
 *
 * Allows Source text, synced English Translation, filterable TOC, docked Dictionary (with
 * single-click word lookup), Grammar (`§` jump bar), and study Notes to be opened simultaneously.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DesktopReaderWorkspace(
    work: SharedWorkItem?,
    isTranslation: Boolean,
    isGrammar: Boolean,
    grammarWork: SharedWorkItem,
    publicationRepository: DesktopPublicationRepository,
    progressStore: DesktopReadingProgressStore,
    notesRepository: DesktopFileNotesRepository,
    dictionaryController: DesktopDictionaryController,
    textSizeSp: Int,
    showPageControls: Boolean,
    useWavyProgressSlider: Boolean,
    onRecordRecentlyRead: (String) -> Unit,
    initialPanels: Set<WorkspacePanel> = setOf(WorkspacePanel.SOURCE),
    initialChapterIndex: Int = 0,
    modifier: Modifier = Modifier,
) {
    if (work == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Open a work from the Library to start reading.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    val primarySource = remember(work, isTranslation) { work.resolveSource(isTranslation) }
    val companionSource = remember(work, isTranslation, isGrammar) {
        if (isGrammar) null else work.resolveSource(!isTranslation)
    }

    if (primarySource == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "Download \"${work.title}\" from the Library before opening it.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    val scope = rememberCoroutineScope()
    var workspace by remember(work.id, isTranslation, isGrammar) {
        mutableStateOf(
            ReaderWorkspaceState(
                activeWorkId = work.id,
                activeIsTranslation = isTranslation,
                visiblePanels = initialPanels,
            ),
        )
    }

    // Primary publication state
    var primaryPub by remember(primarySource.cacheKey) { mutableStateOf<DesktopOpenedPublication?>(null) }
    var primaryError by remember(primarySource.cacheKey) { mutableStateOf<String?>(null) }
    var primaryChapterIndex by remember(primarySource.cacheKey) { mutableStateOf(initialChapterIndex) }
    var primaryChapter by remember(primarySource.cacheKey) { mutableStateOf<EpubChapterDocument?>(null) }
    var primaryHighlightAnchor by remember(primarySource.cacheKey) { mutableStateOf<String?>(null) }
    var primaryAnchorIndex by remember(primarySource.cacheKey) { mutableStateOf<AnchorIndex?>(null) }
    val primaryListState = rememberLazyListState()

    // Companion translation state (lazy)
    var companionPub by remember(companionSource?.cacheKey) { mutableStateOf<DesktopOpenedPublication?>(null) }
    var companionChapterIndex by remember(companionSource?.cacheKey) { mutableStateOf(0) }
    var companionChapter by remember(companionSource?.cacheKey) { mutableStateOf<EpubChapterDocument?>(null) }
    var companionHighlightAnchor by remember(companionSource?.cacheKey) { mutableStateOf<String?>(null) }
    var companionAnchorIndex by remember(companionSource?.cacheKey) { mutableStateOf<AnchorIndex?>(null) }
    val companionListState = rememberLazyListState()

    // Docked Grammar panel state (when opened alongside a text)
    var dockedGrammarPub by remember { mutableStateOf<DesktopOpenedPublication?>(null) }
    var dockedGrammarChapterIdx by remember { mutableStateOf(0) }
    var dockedGrammarChapter by remember { mutableStateOf<EpubChapterDocument?>(null) }
    var dockedGrammarHighlight by remember { mutableStateOf<String?>(null) }
    val dockedGrammarListState = rememberLazyListState()

    // TOC filter & Grammar section jump
    var tocFilter by remember(primarySource.cacheKey) { mutableStateOf("") }
    var sectionQuery by remember(primarySource.cacheKey) { mutableStateOf("") }
    var sectionNotFound by remember(primarySource.cacheKey) { mutableStateOf(false) }

    // Notes state
    val allNotes by notesRepository.notes.collectAsState()
    val workNotes = remember(allNotes, work.id) { NotesFilter.forWork(allNotes, work.id) }
    var editingNote by remember { mutableStateOf<ReaderNote?>(null) }
    var pendingNoteDraft by remember { mutableStateOf<Pair<String, String?>?>(null) }

    // Open primary publication & restore last saved chapter/block
    LaunchedEffect(primarySource.cacheKey) {
        primaryError = null
        try {
            if (!isGrammar) onRecordRecentlyRead(work.id)
            val opened = publicationRepository.open(primarySource, loadSections = isGrammar)
            primaryPub = opened
            val savedJson = progressStore.loadLocatorJson(work.id, isTranslation)
            val saved = parseSavedDesktopLocator(savedJson)
            val startIdx = saved?.first?.let { ch -> opened.chapterIndexFor(ch).takeIf { it >= 0 } }
                ?: initialChapterIndex.coerceIn(0, (opened.chapterFilenames.size - 1).coerceAtLeast(0))
            primaryChapterIndex = startIdx
            val doc = opened.loadChapter(startIdx)
            primaryChapter = doc
            val block = saved?.second?.coerceIn(0, (doc.blocks.size - 1).coerceAtLeast(0)) ?: 0
            primaryListState.scrollToItem(block)
        } catch (t: Throwable) {
            primaryError = t.message ?: "Unable to open publication."
        }
    }

    DisposableEffect(primarySource.cacheKey) {
        onDispose {
            primaryPub?.close()
            companionPub?.close()
        }
    }

    // Load chapter whenever primaryChapterIndex changes
    LaunchedEffect(primaryPub, primaryChapterIndex) {
        val pub = primaryPub ?: return@LaunchedEffect
        val doc = pub.loadChapter(primaryChapterIndex)
        primaryChapter = doc
        val anchor = primaryHighlightAnchor
        if (anchor != null) {
            val idx = doc.anchorToBlockIndex[anchor] ?: 0
            primaryListState.scrollToItem(idx)
        } else {
            primaryListState.scrollToItem(0)
        }
        val filename = pub.chapterFilenames.getOrNull(primaryChapterIndex).orEmpty()
        if (filename.isNotBlank()) {
            progressStore.saveLocatorJson(
                work.id,
                isTranslation,
                encodeDesktopLocator(filename, primaryListState.firstVisibleItemIndex),
            )
        }
    }

    // Sync companion translation helper
    fun syncCompanion() {
        val compSrc = companionSource ?: return
        val pub = primaryPub ?: return
        scope.launch {
            val comp = companionPub ?: publicationRepository.open(compSrc, loadSections = false).also { companionPub = it }
            val pIdx = primaryAnchorIndex ?: publicationRepository.loadAnchorIndex(primarySource).also { primaryAnchorIndex = it }
            val cIdx = companionAnchorIndex ?: publicationRepository.loadAnchorIndex(compSrc).also { companionAnchorIndex = it }
            val currentFilename = pub.chapterFilenames.getOrNull(primaryChapterIndex).orEmpty()
            val visibleAnchor = primaryChapter?.firstAnchorAtOrAfter(primaryListState.firstVisibleItemIndex)
            val totalBlocks = (primaryChapter?.blocks?.size ?: 1).coerceAtLeast(1)
            val progression = (primaryListState.firstVisibleItemIndex.toDouble() / totalBlocks).coerceIn(0.0, 1.0)
            val target = AnchorSyncHelper.resolveCompanionTarget(
                sourceChapterFilename = currentFilename,
                sourceChapterIndex = primaryChapterIndex,
                sourceAnchorId = visibleAnchor,
                sourceProgression = progression,
                sourceRootAnchor = pIdx.chapterRootAnchor[currentFilename],
                companionIndex = cIdx,
                companionChapters = comp.chapterFilenames,
            ) ?: return@launch
            val targetChapterIdx = comp.chapterIndexFor(target.chapterFilename).coerceAtLeast(0)
            companionChapterIndex = targetChapterIdx
            companionHighlightAnchor = target.anchorId
            val doc = comp.loadChapter(targetChapterIdx)
            companionChapter = doc
            val targetBlock = target.anchorId?.let { doc.anchorToBlockIndex[it] }
                ?: ((target.progression ?: 0.0) * doc.blocks.size).toInt().coerceIn(0, (doc.blocks.size - 1).coerceAtLeast(0))
            companionListState.scrollToItem(targetBlock)
        }
    }

    LaunchedEffect(workspace.isVisible(WorkspacePanel.TRANSLATION), primaryPub) {
        if (workspace.isVisible(WorkspacePanel.TRANSLATION) && primaryPub != null && companionPub == null) {
            syncCompanion()
        }
    }

    // Load docked grammar when toggled on
    LaunchedEffect(workspace.isVisible(WorkspacePanel.GRAMMAR)) {
        if (workspace.isVisible(WorkspacePanel.GRAMMAR) && dockedGrammarPub == null) {
            val gSrc = grammarWork.resolveSource(false) ?: return@LaunchedEffect
            val opened = publicationRepository.open(gSrc, loadSections = true)
            dockedGrammarPub = opened
            dockedGrammarChapter = opened.loadChapter(0)
        }
    }

    fun jumpInPublication(
        pub: DesktopOpenedPublication?,
        href: String,
        setChapterIndex: (Int) -> Unit,
        setHighlight: (String?) -> Unit,
    ) {
        val opened = pub ?: return
        val filePart = href.substringBefore('#').substringAfterLast('/')
        val anchorPart = href.substringAfter('#', missingDelimiterValue = "").ifBlank { null }
        val idx = if (filePart.isNotBlank()) opened.chapterIndexFor(filePart) else primaryChapterIndex
        if (idx >= 0) {
            setHighlight(anchorPart)
            setChapterIndex(idx)
            scope.launch {
                val doc = opened.loadChapter(idx)
                val blockIdx = anchorPart?.let { doc.anchorToBlockIndex[it] } ?: 0
                if (opened === primaryPub) {
                    primaryChapter = doc
                    primaryListState.scrollToItem(blockIdx)
                } else if (opened === dockedGrammarPub) {
                    dockedGrammarChapter = doc
                    dockedGrammarListState.scrollToItem(blockIdx)
                }
            }
        }
    }

    val title = if (isTranslation) work.englishTitle else work.title

    Column(modifier = modifier.fillMaxSize()) {
        // Workspace multi-panel toolbar
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    primaryChapter?.title?.let { chTitle ->
                        Text(
                            text = chTitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FilterChip(
                        selected = workspace.isVisible(WorkspacePanel.TOC),
                        onClick = { workspace = workspace.togglePanel(WorkspacePanel.TOC) },
                        label = { Text("TOC") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    )
                    if (!isGrammar && companionSource != null) {
                        FilterChip(
                            selected = workspace.isVisible(WorkspacePanel.TRANSLATION),
                            onClick = { workspace = workspace.togglePanel(WorkspacePanel.TRANSLATION) },
                            label = { Text(if (isTranslation) "Source" else "Translation") },
                            leadingIcon = { Icon(Icons.Default.Translate, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        )
                    }
                    FilterChip(
                        selected = workspace.isVisible(WorkspacePanel.DICTIONARY),
                        onClick = { workspace = workspace.togglePanel(WorkspacePanel.DICTIONARY) },
                        label = { Text("Dictionary") },
                        leadingIcon = { Icon(Icons.Default.Book, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    )
                    if (!isGrammar) {
                        FilterChip(
                            selected = workspace.isVisible(WorkspacePanel.GRAMMAR),
                            onClick = { workspace = workspace.togglePanel(WorkspacePanel.GRAMMAR) },
                            label = { Text("Grammar") },
                            leadingIcon = { Icon(Icons.Default.School, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        )
                    }
                    FilterChip(
                        selected = workspace.isVisible(WorkspacePanel.NOTES),
                        onClick = { workspace = workspace.togglePanel(WorkspacePanel.NOTES) },
                        label = {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Notes")
                                if (workNotes.isNotEmpty()) {
                                    Badge { Text("${workNotes.size}") }
                                }
                            }
                        },
                        leadingIcon = { Icon(Icons.Default.NoteAlt, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    )
                }
            }
        }
        HorizontalDivider()

        // Multi-panel body
        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
            // Optional Left Panel: TOC
            if (workspace.isVisible(WorkspacePanel.TOC)) {
                val tocItems = remember(primaryPub?.tableOfContents, tocFilter) {
                    ReaderFormatting.flattenToc(primaryPub?.tableOfContents.orEmpty(), tocFilter)
                }
                Column(modifier = Modifier.width(260.dp).fillMaxHeight().padding(12.dp)) {
                    OutlinedTextField(
                        value = tocFilter,
                        onValueChange = { tocFilter = it },
                        placeholder = { Text("Filter contents…") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(tocItems) { item ->
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        jumpInPublication(
                                            pub = primaryPub,
                                            href = item.href,
                                            setChapterIndex = { primaryChapterIndex = it },
                                            setHighlight = { primaryHighlightAnchor = it },
                                        )
                                    }
                                    .padding(start = (8 + item.depth * 14).dp, top = 6.dp, bottom = 6.dp, end = 8.dp),
                            )
                        }
                    }
                }
                VerticalDivider()
            }

            // Center Primary Reading Panel
            Column(modifier = Modifier.weight(1.2f).fillMaxHeight()) {
                if (isGrammar && primaryPub?.sections?.isNotEmpty() == true) {
                    GrammarSectionJumpRow(
                        query = sectionQuery,
                        notFound = sectionNotFound,
                        onQueryChange = { sectionQuery = it; sectionNotFound = false },
                        onJump = {
                            val href = GrammarSectionIndex.lookup(primaryPub!!.sections, sectionQuery)
                            if (href != null) {
                                sectionNotFound = false
                                jumpInPublication(primaryPub, href, { primaryChapterIndex = it }, { primaryHighlightAnchor = it })
                            } else {
                                sectionNotFound = sectionQuery.isNotBlank()
                            }
                        },
                    )
                    HorizontalDivider()
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        primaryError != null -> {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(primaryError!!, color = MaterialTheme.colorScheme.error)
                            }
                        }
                        primaryChapter == null -> {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        }
                        else -> {
                            EpubChapterView(
                                chapter = primaryChapter!!,
                                listState = primaryListState,
                                textSizeSp = textSizeSp,
                                highlightedAnchorId = primaryHighlightAnchor,
                                onLinkClick = { href ->
                                    jumpInPublication(primaryPub, href, { primaryChapterIndex = it }, { primaryHighlightAnchor = it })
                                },
                                onLookupWord = { word ->
                                    dictionaryController.search(word)
                                    workspace = workspace.openPanel(WorkspacePanel.DICTIONARY)
                                },
                                onAddNoteForBlock = { excerpt, anchorId ->
                                    pendingNoteDraft = excerpt to anchorId
                                    editingNote = null
                                },
                            )
                        }
                    }
                }

                // Bottom chapter controls / progress slider
                val totalChapters = (primaryPub?.chapterFilenames?.size ?: 1).coerceAtLeast(1)
                if (showPageControls || totalChapters > 1) {
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (!useWavyProgressSlider || showPageControls) {
                            OutlinedButton(
                                onClick = {
                                    primaryHighlightAnchor = null
                                    primaryChapterIndex = (primaryChapterIndex - 1).coerceAtLeast(0)
                                },
                                enabled = primaryChapterIndex > 0,
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Prev")
                            }
                        }
                        if (useWavyProgressSlider && totalChapters > 1) {
                            Slider(
                                value = primaryChapterIndex.toFloat(),
                                onValueChange = {
                                    primaryHighlightAnchor = null
                                    primaryChapterIndex = it.toInt().coerceIn(0, totalChapters - 1)
                                },
                                valueRange = 0f..(totalChapters - 1).toFloat(),
                                steps = (totalChapters - 2).coerceAtLeast(0),
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        Text(
                            text = "Section ${primaryChapterIndex + 1} of $totalChapters",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!useWavyProgressSlider || showPageControls) {
                            OutlinedButton(
                                onClick = {
                                    primaryHighlightAnchor = null
                                    primaryChapterIndex = (primaryChapterIndex + 1).coerceAtMost(totalChapters - 1)
                                },
                                enabled = primaryChapterIndex < totalChapters - 1,
                            ) {
                                Text("Next")
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            // Optional Companion Translation Panel
            if (workspace.isVisible(WorkspacePanel.TRANSLATION) && companionSource != null) {
                VerticalDivider()
                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (isTranslation) work.title else work.englishTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { syncCompanion() }) {
                            Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Sync")
                        }
                    }
                    HorizontalDivider()
                    val compDoc = companionChapter
                    if (compDoc == null) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    } else {
                        EpubChapterView(
                            chapter = compDoc,
                            listState = companionListState,
                            textSizeSp = textSizeSp,
                            highlightedAnchorId = companionHighlightAnchor,
                            onLinkClick = { href ->
                                jumpInPublication(companionPub, href, { companionChapterIndex = it }, { companionHighlightAnchor = it })
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Optional Docked Dictionary Panel
            if (workspace.isVisible(WorkspacePanel.DICTIONARY)) {
                VerticalDivider()
                DesktopDictionaryView(
                    controller = dictionaryController,
                    compactDocked = true,
                    modifier = Modifier.width(360.dp).fillMaxHeight(),
                )
            }

            // Optional Docked Grammar Panel
            if (workspace.isVisible(WorkspacePanel.GRAMMAR) && !isGrammar) {
                VerticalDivider()
                var gQuery by remember { mutableStateOf("") }
                var gNotFound by remember { mutableStateOf(false) }
                Column(modifier = Modifier.width(400.dp).fillMaxHeight()) {
                    Text(
                        text = grammarWork.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                    if (dockedGrammarPub?.sections?.isNotEmpty() == true) {
                        GrammarSectionJumpRow(
                            query = gQuery,
                            notFound = gNotFound,
                            onQueryChange = { gQuery = it; gNotFound = false },
                            onJump = {
                                val href = GrammarSectionIndex.lookup(dockedGrammarPub!!.sections, gQuery)
                                if (href != null) {
                                    gNotFound = false
                                    jumpInPublication(dockedGrammarPub, href, { dockedGrammarChapterIdx = it }, { dockedGrammarHighlight = it })
                                } else {
                                    gNotFound = gQuery.isNotBlank()
                                }
                            },
                        )
                    }
                    HorizontalDivider()
                    val gDoc = dockedGrammarChapter
                    if (gDoc == null) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    } else {
                        EpubChapterView(
                            chapter = gDoc,
                            listState = dockedGrammarListState,
                            textSizeSp = (textSizeSp - 2).coerceAtLeast(14),
                            highlightedAnchorId = dockedGrammarHighlight,
                            onLinkClick = { href ->
                                jumpInPublication(dockedGrammarPub, href, { dockedGrammarChapterIdx = it }, { dockedGrammarHighlight = it })
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Optional Notes Panel
            if (workspace.isVisible(WorkspacePanel.NOTES)) {
                VerticalDivider()
                Column(modifier = Modifier.width(320.dp).fillMaxHeight().padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Notes (${workNotes.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Button(
                            onClick = {
                                val anchor = primaryChapter?.firstAnchorAtOrAfter(primaryListState.firstVisibleItemIndex)
                                pendingNoteDraft = "" to anchor
                                editingNote = null
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add note")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(8.dp))
                    if (workNotes.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("No notes for this work yet.\nClick '+' beside any paragraph to add one.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(workNotes, key = { it.id }) { note ->
                                Card(
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        val ch = note.chapterFilename
                                        if (!ch.isNullOrBlank()) {
                                            val href = if (!note.anchorId.isNullOrBlank()) "$ch#${note.anchorId}" else ch
                                            jumpInPublication(primaryPub, href, { primaryChapterIndex = it }, { primaryHighlightAnchor = it })
                                        }
                                    },
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        if (note.locationLabel.isNotBlank()) {
                                            Text(note.locationLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                        }
                                        if (note.excerpt.isNotBlank()) {
                                            Text(
                                                text = "\"${note.excerpt}\"",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontStyle = FontStyle.Italic,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Spacer(Modifier.height(4.dp))
                                        }
                                        Text(note.body, style = MaterialTheme.typography.bodyMedium)
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                            IconButton(onClick = { editingNote = note; pendingNoteDraft = null }) {
                                                Icon(Icons.Default.Edit, contentDescription = "Edit note", modifier = Modifier.size(16.dp))
                                            }
                                            IconButton(onClick = { scope.launch { notesRepository.deleteNote(note.id) } }) {
                                                Icon(Icons.Default.Delete, contentDescription = "Delete note", modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Add / Edit Note Dialog
    val draft = pendingNoteDraft
    val existing = editingNote
    if (draft != null || existing != null) {
        var excerptText by remember(draft, existing) { mutableStateOf(existing?.excerpt ?: draft?.first.orEmpty()) }
        var bodyText by remember(draft, existing) { mutableStateOf(existing?.body.orEmpty()) }
        AlertDialog(
            onDismissRequest = { pendingNoteDraft = null; editingNote = null },
            title = { Text(if (existing != null) "Edit Note" else "Add Note") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = excerptText,
                        onValueChange = { excerptText = it },
                        label = { Text("Quoted passage (optional)") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = bodyText,
                        onValueChange = { bodyText = it },
                        label = { Text("Note") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = bodyText.isNotBlank(),
                    onClick = {
                        val now = System.currentTimeMillis()
                        val chFile = primaryPub?.chapterFilenames?.getOrNull(primaryChapterIndex)
                        val note = ReaderNote(
                            id = existing?.id ?: UUID.randomUUID().toString(),
                            workId = work.id,
                            workTitle = title,
                            isTranslation = isTranslation,
                            locationLabel = primaryChapter?.title.orEmpty(),
                            chapterFilename = existing?.chapterFilename ?: chFile,
                            anchorId = existing?.anchorId ?: draft?.second,
                            excerpt = excerptText.trim(),
                            body = bodyText.trim(),
                            createdAtEpochMs = existing?.createdAtEpochMs ?: now,
                            updatedAtEpochMs = now,
                        )
                        scope.launch { notesRepository.saveNote(note) }
                        pendingNoteDraft = null
                        editingNote = null
                        workspace = workspace.openPanel(WorkspacePanel.NOTES)
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { pendingNoteDraft = null; editingNote = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun GrammarSectionJumpRow(
    query: String,
    notFound: Boolean,
    onQueryChange: (String) -> Unit,
    onJump: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text("Jump to § section (e.g. 145, 245a)") },
            singleLine = true,
            isError = notFound,
            modifier = Modifier.weight(1f),
        )
        Button(onClick = onJump) { Text("Go") }
    }
}

private fun encodeDesktopLocator(chapter: String, block: Int): String = buildJsonObject {
    put("chapter", chapter)
    put("block", block)
}.toString()

private fun parseSavedDesktopLocator(raw: String?): Pair<String, Int>? {
    if (raw.isNullOrBlank()) return null
    val obj = runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return null
    val ch = obj["chapter"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
    val block = obj["block"]?.jsonPrimitive?.intOrNull ?: 0
    return ch to block
}
