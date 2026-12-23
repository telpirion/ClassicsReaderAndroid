package com.telpirion.compose.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ericmschmidt.classicsreader.reader.ReaderNote
import com.telpirion.compose.R

const val NOTE_EDITOR_EXCERPT_TAG = "NoteEditorExcerpt"
const val NOTE_EDITOR_BODY_TAG = "NoteEditorBody"
const val NOTE_EDITOR_SAVE_TAG = "NoteEditorSave"

@Composable
fun NoteEditorDialog(
    title: String,
    initialExcerpt: String,
    initialBody: String,
    locationLabel: String,
    onDismiss: () -> Unit,
    onSave: (excerpt: String, body: String) -> Unit,
) {
    var excerpt by rememberSaveable(initialExcerpt) { mutableStateOf(initialExcerpt) }
    var body by rememberSaveable(initialBody) { mutableStateOf(initialBody) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (locationLabel.isNotBlank()) {
                    Text(
                        text = locationLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                OutlinedTextField(
                    value = excerpt,
                    onValueChange = { excerpt = it },
                    label = { Text(stringResource(R.string.notes_excerpt_label)) },
                    minLines = 1,
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(NOTE_EDITOR_EXCERPT_TAG),
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text(stringResource(R.string.notes_body_label)) },
                    placeholder = { Text(stringResource(R.string.notes_body_placeholder)) },
                    minLines = 3,
                    maxLines = 8,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(NOTE_EDITOR_BODY_TAG),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(excerpt, body) },
                enabled = body.isNotBlank(),
                modifier = Modifier.testTag(NOTE_EDITOR_SAVE_TAG),
            ) {
                Text(stringResource(R.string.notes_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
fun ReaderNoteCard(
    note: ReaderNote,
    showWorkTitle: Boolean,
    jumpActionLabel: String,
    onJumpToNote: (() -> Unit)?,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ElevatedCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    if (showWorkTitle) {
                        Text(
                            text = note.workTitle.ifBlank { stringResource(R.string.screen_notes) },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (note.locationLabel.isNotBlank()) {
                        Text(
                            text = note.locationLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onEdit) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = stringResource(R.string.notes_edit),
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = stringResource(R.string.notes_delete),
                        )
                    }
                }
            }

            if (note.excerpt.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "“${note.excerpt}”",
                        style = MaterialTheme.typography.bodySmall,
                        fontStyle = FontStyle.Italic,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = note.body,
                style = MaterialTheme.typography.bodyMedium,
            )

            if (onJumpToNote != null) {
                Spacer(Modifier.height(8.dp))
                AssistChip(
                    onClick = onJumpToNote,
                    label = { Text(jumpActionLabel) },
                )
            }
        }
    }
}
