package com.ericmschmidt.classicsreader.desktop.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.ericmschmidt.classicsreader.reader.BookDownloadState
import com.ericmschmidt.classicsreader.reader.BookSizeFormatter
import com.ericmschmidt.classicsreader.reader.GenericWorkPartitioner
import com.ericmschmidt.classicsreader.reader.SharedWorkItem
import java.io.InputStream

/** Desktop Library & Translations browse view with On-Device / Available-to-Download sections and Details pane. */
@Composable
fun DesktopLibraryView(
    works: List<SharedWorkItem>,
    downloadStates: Map<String, BookDownloadState>,
    displayType: String,
    isRefreshing: Boolean,
    openResource: (String) -> InputStream?,
    onOpenWork: (workId: String, isTranslation: Boolean) -> Unit,
    onDownloadWork: (String) -> Unit,
    onCancelDownload: (String) -> Unit,
    onDeleteDownload: (String) -> Unit,
    onRefreshCatalog: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedTabIndex by remember { mutableStateOf(0) }
    var selectedWorkId by remember { mutableStateOf<String?>(works.firstOrNull()?.id) }
    val isTranslation = selectedTabIndex == 1

    val partitioned = remember(works, downloadStates) {
        GenericWorkPartitioner.partition(
            works = works,
            downloadStates = downloadStates,
            idOf = { it.id },
            isBundledOf = { it.isBundled },
        )
    }
    val selectedWork = remember(works, selectedWorkId) {
        works.firstOrNull { it.id == selectedWorkId } ?: works.firstOrNull()
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PrimaryTabRow(
                selectedTabIndex = selectedTabIndex,
                modifier = Modifier.weight(1f),
            ) {
                Tab(
                    selected = selectedTabIndex == 0,
                    onClick = { selectedTabIndex = 0 },
                    text = { Text("Library") },
                )
                Tab(
                    selected = selectedTabIndex == 1,
                    onClick = { selectedTabIndex = 1 },
                    text = { Text("Translations") },
                )
            }
            TextButton(
                onClick = onRefreshCatalog,
                enabled = !isRefreshing,
                modifier = Modifier.padding(horizontal = 12.dp),
            ) {
                if (isRefreshing) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Refreshing…")
                } else {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Refresh catalog")
                }
            }
        }

        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
            // Left list / grid pane
            Box(modifier = Modifier.weight(1.15f).fillMaxHeight()) {
                if (displayType == "Grid") {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 220.dp),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        if (partitioned.availableToDownload.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                SectionHeader("On this device")
                            }
                        }
                        items(partitioned.onDevice, key = { it.id }) { work ->
                            WorkCardItem(
                                work = work,
                                isTranslation = isTranslation,
                                isSelected = work.id == selectedWork?.id,
                                badge = badgeFor(work, downloadStates[work.id]),
                                openResource = openResource,
                                onClick = { selectedWorkId = work.id },
                            )
                        }
                        if (partitioned.availableToDownload.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                SectionHeader("Available to download")
                            }
                            items(partitioned.availableToDownload, key = { it.id }) { work ->
                                WorkCardItem(
                                    work = work,
                                    isTranslation = isTranslation,
                                    isSelected = work.id == selectedWork?.id,
                                    badge = badgeFor(work, downloadStates[work.id]),
                                    openResource = openResource,
                                    onClick = { selectedWorkId = work.id },
                                )
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        if (partitioned.availableToDownload.isNotEmpty()) {
                            item(key = "hdr_on_device") { SectionHeader("On this device") }
                        }
                        items(partitioned.onDevice, key = { it.id }) { work ->
                            WorkRowItem(
                                work = work,
                                isTranslation = isTranslation,
                                isSelected = work.id == selectedWork?.id,
                                badge = badgeFor(work, downloadStates[work.id]),
                                openResource = openResource,
                                onClick = { selectedWorkId = work.id },
                            )
                        }
                        if (partitioned.availableToDownload.isNotEmpty()) {
                            item(key = "hdr_available") { SectionHeader("Available to download") }
                            items(partitioned.availableToDownload, key = { it.id }) { work ->
                                WorkRowItem(
                                    work = work,
                                    isTranslation = isTranslation,
                                    isSelected = work.id == selectedWork?.id,
                                    badge = badgeFor(work, downloadStates[work.id]),
                                    openResource = openResource,
                                    onClick = { selectedWorkId = work.id },
                                )
                            }
                        }
                    }
                }
            }

            VerticalDivider()

            // Right details pane
            Box(
                modifier = Modifier
                    .weight(0.85f)
                    .fillMaxHeight()
                    .padding(16.dp),
            ) {
                if (selectedWork != null) {
                    DesktopDetailsPane(
                        work = selectedWork,
                        isTranslation = isTranslation,
                        downloadState = downloadStates[selectedWork.id]
                            ?: if (selectedWork.isBundled) BookDownloadState.Bundled else BookDownloadState.Available(0L),
                        openResource = openResource,
                        onRead = { onOpenWork(selectedWork.id, isTranslation) },
                        onDownload = { onDownloadWork(selectedWork.id) },
                        onCancel = { onCancelDownload(selectedWork.id) },
                        onDelete = { onDeleteDownload(selectedWork.id) },
                        onClose = { selectedWorkId = null },
                    )
                } else {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Select a work from the library.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp, start = 4.dp),
    )
}

@Composable
private fun WorkRowItem(
    work: SharedWorkItem,
    isTranslation: Boolean,
    isSelected: Boolean,
    badge: String?,
    openResource: (String) -> InputStream?,
    onClick: () -> Unit,
) {
    val cover = rememberCoverBitmap(work.coverKey, openResource)
    val title = if (isTranslation) work.englishTitle else work.title
    val author = if (isTranslation) work.englishAuthor else work.author

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (cover != null) {
                Image(
                    bitmap = cover,
                    contentDescription = "$title cover",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = author,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (badge != null) {
                StatusPill(badge)
            }
        }
    }
}

@Composable
private fun WorkCardItem(
    work: SharedWorkItem,
    isTranslation: Boolean,
    isSelected: Boolean,
    badge: String?,
    openResource: (String) -> InputStream?,
    onClick: () -> Unit,
) {
    val cover = rememberCoverBitmap(work.coverKey, openResource)
    val title = if (isTranslation) work.englishTitle else work.title
    val author = if (isTranslation) work.englishAuthor else work.author

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            if (cover != null) {
                Image(
                    bitmap = cover,
                    contentDescription = "$title cover",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
                Spacer(Modifier.height(10.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = author,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (badge != null) {
                Spacer(Modifier.height(8.dp))
                StatusPill(badge)
            }
        }
    }
}

@Composable
private fun StatusPill(label: String) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DesktopDetailsPane(
    work: SharedWorkItem,
    isTranslation: Boolean,
    downloadState: BookDownloadState,
    openResource: (String) -> InputStream?,
    onRead: () -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
) {
    val cover = rememberCoverBitmap(work.coverKey, openResource)
    val displayTitle = if (isTranslation) work.englishTitle else work.title
    val displayAuthor = if (isTranslation) work.englishAuthor else work.author

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(end = 36.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    if (cover != null) {
                        Image(
                            bitmap = cover,
                            contentDescription = "$displayTitle cover art",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(110.dp).clip(RoundedCornerShape(12.dp)),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(displayTitle, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        Text(displayAuthor, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                Spacer(Modifier.height(20.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    when (downloadState) {
                        BookDownloadState.Bundled -> {
                            Button(onClick = onRead) { Text("Read") }
                        }
                        is BookDownloadState.Available -> {
                            val size = BookSizeFormatter.format(downloadState.sizeBytes)
                            Button(onClick = onDownload) {
                                Text(if (size.isNotEmpty()) "Download ($size)" else "Download")
                            }
                        }
                        is BookDownloadState.Downloading -> {
                            OutlinedButton(onClick = onCancel) { Text("Cancel") }
                        }
                        is BookDownloadState.Downloaded -> {
                            Button(onClick = onRead) { Text("Read") }
                            TextButton(onClick = onDelete) { Text("Delete local copy") }
                        }
                        is BookDownloadState.UpdateAvailable -> {
                            val size = BookSizeFormatter.format(downloadState.sizeBytes)
                            Button(onClick = onRead) { Text("Read") }
                            OutlinedButton(onClick = onDownload) {
                                Text(if (size.isNotEmpty()) "Update ($size)" else "Update")
                            }
                            TextButton(onClick = onDelete) { Text("Delete local copy") }
                        }
                        is BookDownloadState.Failed -> {
                            Button(onClick = onDownload) { Text("Retry download") }
                        }
                    }
                }

                when (downloadState) {
                    is BookDownloadState.Downloading -> {
                        Spacer(Modifier.height(10.dp))
                        val p = downloadState.progress
                        if (p != null && p > 0f) {
                            LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                            Text(
                                text = "Downloading… ${(p * 100).toInt()}%",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(
                                text = "Downloading…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                    is BookDownloadState.Failed -> {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = downloadState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    else -> Unit
                }

                Spacer(Modifier.height(20.dp))
                HorizontalDivider()
                Spacer(Modifier.height(16.dp))

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (work.translator.isNotBlank()) MetaLine("Translator", work.translator)
                    if (work.editor.isNotBlank()) MetaLine("Editor", work.editor)
                    if (work.description.isNotBlank()) MetaLine("Description", work.description)
                }
            }

            IconButton(
                onClick = onClose,
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
            ) {
                Icon(Icons.Default.Close, contentDescription = "Close details")
            }
        }
    }
}

@Composable
private fun MetaLine(label: String, value: String) {
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(label) }
            append(": ")
            append(value)
        },
        style = MaterialTheme.typography.bodyMedium,
    )
}

private fun badgeFor(work: SharedWorkItem, state: BookDownloadState?): String? = when (state) {
    BookDownloadState.Bundled -> null
    is BookDownloadState.Available -> "Download"
    is BookDownloadState.Downloading -> "Downloading…"
    is BookDownloadState.Downloaded -> "Downloaded"
    is BookDownloadState.UpdateAvailable -> "Update"
    is BookDownloadState.Failed -> "Retry"
    null -> if (work.isBundled) null else "Download"
}
