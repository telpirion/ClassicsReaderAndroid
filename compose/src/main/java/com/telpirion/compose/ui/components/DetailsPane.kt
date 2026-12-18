package com.telpirion.compose.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults.buttonColors
import androidx.compose.material3.Card
import androidx.compose.material3.CardColors
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import com.ericmschmidt.classicsreader.data.Library
import com.ericmschmidt.classicsreader.data.WorkInfo
import com.ericmschmidt.classicsreader.reader.BookDownloadState
import com.ericmschmidt.classicsreader.reader.BookSizeFormatter
import com.ericmschmidt.classicsreader.ui.components.LibraryPreviewProvider
import com.telpirion.compose.R
import com.telpirion.compose.ui.DevicePreviews
import com.telpirion.compose.ui.theme.TelpirionGray

const val DETAILS_READ_BUTTON_TAG = "DetailsReadButton"
const val DETAILS_DOWNLOAD_BUTTON_TAG = "DetailsDownloadButton"
const val DETAILS_CANCEL_BUTTON_TAG = "DetailsCancelButton"
const val DETAILS_DELETE_BUTTON_TAG = "DetailsDeleteButton"
const val DETAILS_STATUS_TAG = "DetailsDownloadStatus"

@DevicePreviews
@Composable
fun DetailsPanePreview(
    @PreviewParameter(LibraryPreviewProvider::class) library: Library,
) {
    val works = library.getCatalogWorks().toTypedArray()
    val selectedItem = SelectedItem(0)
    DetailsPane(item = selectedItem, works = works, onReadClick = {}, onDismiss = {})
}

@Composable
fun BoldedText(boldText: String, normalText: String) {
    Text(
        buildAnnotatedString {
            withStyle(style = SpanStyle(fontWeight = FontWeight.Bold)) {
                append(boldText)
            }
            append(": ")
            append(normalText)
        },
    )
}

@Composable
fun DetailsPane(
    item: SelectedItem,
    works: Array<WorkInfo>,
    onReadClick: (String) -> Unit,
    onDismiss: () -> Unit,
    downloadState: BookDownloadState? = null,
    onDownloadClick: (String) -> Unit = {},
    onCancelDownloadClick: (String) -> Unit = {},
    onDeleteClick: (String) -> Unit = {},
) {
    val workInfo = works.getOrNull(item.id)
    val effectiveState = downloadState ?: when {
        workInfo == null || workInfo.isBundled -> BookDownloadState.Bundled
        else -> BookDownloadState.Available(0L)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Card(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 32.dp),
            colors = CardColors(
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                disabledContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.12f),
                disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            ),
        ) {
            if (workInfo != null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp),
                    horizontalAlignment = Alignment.Start,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 36.dp),
                        horizontalArrangement = Arrangement.Start,
                    ) {
                        Image(
                            painter = painterResource(id = workInfo.image),
                            contentDescription = "${workInfo.title} cover art",
                            modifier = Modifier.size(120.dp),
                        )
                        Column(
                            modifier = Modifier.padding(start = 16.dp),
                        ) {
                            Text(
                                text = workInfo.title,
                                style = MaterialTheme.typography.headlineSmall,
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = workInfo.author,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Spacer(Modifier.height(24.dp))
                    DetailsActionRow(
                        workId = workInfo.id,
                        state = effectiveState,
                        onReadClick = onReadClick,
                        onDownloadClick = onDownloadClick,
                        onCancelDownloadClick = onCancelDownloadClick,
                        onDeleteClick = onDeleteClick,
                    )
                    Spacer(Modifier.height(24.dp))
                    HorizontalDivider(
                        thickness = 2.dp,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Spacer(Modifier.height(24.dp))
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (workInfo.translator.isNotBlank()) {
                            BoldedText("Translator", workInfo.translator)
                        }
                        if (workInfo.editor.isNotBlank()) {
                            BoldedText("Editor", workInfo.editor)
                        }
                        if (workInfo.description.isNotBlank()) {
                            BoldedText("Description", workInfo.description)
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text("Select a work from the list.")
                }
            }
        }
        IconButton(
            onClick = onDismiss,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(16.dp),
        ) {
            Icon(Icons.Default.Close, contentDescription = "Close")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailsActionRow(
    workId: String,
    state: BookDownloadState,
    onReadClick: (String) -> Unit,
    onDownloadClick: (String) -> Unit,
    onCancelDownloadClick: (String) -> Unit,
    onDeleteClick: (String) -> Unit,
) {
    val primaryColors = buttonColors(
        containerColor = TelpirionGray,
        contentColor = Color.White,
    )
    Column(modifier = Modifier.fillMaxWidth()) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (state) {
                BookDownloadState.Bundled -> {
                    Button(
                        onClick = { onReadClick(workId) },
                        modifier = Modifier
                            .widthIn(min = 120.dp)
                            .testTag(DETAILS_READ_BUTTON_TAG),
                        colors = primaryColors,
                    ) {
                        Text(stringResource(R.string.action_read))
                    }
                }

                is BookDownloadState.Available -> {
                    val size = BookSizeFormatter.format(state.sizeBytes)
                    val label = if (size.isNotEmpty()) {
                        stringResource(R.string.action_download_with_size, size)
                    } else {
                        stringResource(R.string.action_download)
                    }
                    Button(
                        onClick = { onDownloadClick(workId) },
                        modifier = Modifier
                            .widthIn(min = 120.dp)
                            .testTag(DETAILS_DOWNLOAD_BUTTON_TAG),
                        colors = primaryColors,
                    ) {
                        Text(label)
                    }
                }

                is BookDownloadState.Downloading -> {
                    OutlinedButton(
                        onClick = { onCancelDownloadClick(workId) },
                        modifier = Modifier.testTag(DETAILS_CANCEL_BUTTON_TAG),
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }

                is BookDownloadState.Downloaded -> {
                    Button(
                        onClick = { onReadClick(workId) },
                        modifier = Modifier
                            .widthIn(min = 120.dp)
                            .testTag(DETAILS_READ_BUTTON_TAG),
                        colors = primaryColors,
                    ) {
                        Text(stringResource(R.string.action_read))
                    }
                    TextButton(
                        onClick = { onDeleteClick(workId) },
                        modifier = Modifier.testTag(DETAILS_DELETE_BUTTON_TAG),
                    ) {
                        Text(stringResource(R.string.action_delete_local))
                    }
                }

                is BookDownloadState.UpdateAvailable -> {
                    val size = BookSizeFormatter.format(state.sizeBytes)
                    val updateLabel = if (size.isNotEmpty()) {
                        stringResource(R.string.action_update_with_size, size)
                    } else {
                        stringResource(R.string.action_update)
                    }
                    Button(
                        onClick = { onReadClick(workId) },
                        modifier = Modifier
                            .widthIn(min = 120.dp)
                            .testTag(DETAILS_READ_BUTTON_TAG),
                        colors = primaryColors,
                    ) {
                        Text(stringResource(R.string.action_read))
                    }
                    OutlinedButton(
                        onClick = { onDownloadClick(workId) },
                        modifier = Modifier.testTag(DETAILS_DOWNLOAD_BUTTON_TAG),
                    ) {
                        Text(updateLabel)
                    }
                    TextButton(
                        onClick = { onDeleteClick(workId) },
                        modifier = Modifier.testTag(DETAILS_DELETE_BUTTON_TAG),
                    ) {
                        Text(stringResource(R.string.action_delete_local))
                    }
                }

                is BookDownloadState.Failed -> {
                    Button(
                        onClick = { onDownloadClick(workId) },
                        modifier = Modifier
                            .widthIn(min = 120.dp)
                            .testTag(DETAILS_DOWNLOAD_BUTTON_TAG),
                        colors = primaryColors,
                    ) {
                        Text(stringResource(R.string.action_retry_download))
                    }
                }
            }
        }

        when (state) {
            is BookDownloadState.Downloading -> {
                Spacer(Modifier.height(10.dp))
                val progress = state.progress
                if (progress != null && progress > 0f) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = stringResource(R.string.download_progress_pct, (progress * 100).toInt()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .testTag(DETAILS_STATUS_TAG),
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        text = stringResource(R.string.download_in_progress),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .testTag(DETAILS_STATUS_TAG),
                    )
                }
            }

            is BookDownloadState.Failed -> {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = state.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag(DETAILS_STATUS_TAG),
                )
            }

            else -> Unit
        }
    }
}
