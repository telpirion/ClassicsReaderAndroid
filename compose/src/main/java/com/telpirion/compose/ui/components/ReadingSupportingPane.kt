package com.telpirion.compose.ui.components

import androidx.compose.runtime.Composable
import com.ericmschmidt.classicsreader.data.TOCEntry
import com.telpirion.compose.ui.screens.SupportingPaneContent

@Composable
fun ReadingSupportingPane(
    supportingPaneContent: SupportingPaneContent,
    currentWorkId: String,
    toc: List<TOCEntry>,
    translationContent: String,
    translationInfo: String,
    onClose: () -> Unit,
    onTocEntryClick: (TOCEntry) -> Unit,
) {
    when (supportingPaneContent) {
        SupportingPaneContent.Translation -> {
            if (currentWorkId.isNotEmpty()) {
                TranslationPane(
                    onClose = onClose,
                    translationContent = translationContent,
                    translationInfo = translationInfo,
                )
            }
        }

        SupportingPaneContent.TableOfContents -> {
            TableOfContentsPane(
                toc = toc,
                onTocEntryClick = onTocEntryClick,
                onClose = onClose,
            )
        }
    }
}
