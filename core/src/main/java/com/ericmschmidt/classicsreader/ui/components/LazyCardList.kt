package com.ericmschmidt.classicsreader.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import com.ericmschmidt.classicsreader.data.Library
import com.ericmschmidt.classicsreader.data.WorkInfo
import com.ericmschmidt.classicsreader.data.placeholders.PseudoLibrary

data class WorkSection(
    val key: String,
    val title: String,
    val works: List<WorkInfo>,
)

@Composable
internal fun WorkSectionHeader(
    title: String,
    showTopDivider: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (showTopDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

class LibraryPreviewProvider : PreviewParameterProvider<Library> {
    val pseudoLibrary = PseudoLibrary()
    override val values = sequenceOf(
        pseudoLibrary
    )
}

@Preview
@Composable
fun PrettyCardLazyListPreview(
    @PreviewParameter(LibraryPreviewProvider::class) library: Library
)  {
    PrettyCardLazyList(library = library)
}


@Composable
fun PrettyCardLazyList(
    library: Library,
    modifier: Modifier = Modifier,
    selectedWork: WorkInfo? = null,
    isTranslation: Boolean = false,
    onRowClick: (WorkInfo) -> Unit = {},
    works: Array<WorkInfo> = library.getCatalogWorks().toTypedArray(),
    badgeForWork: (WorkInfo) -> String? = { null },
    sections: List<WorkSection>? = null,
) {
    LazyColumn(
        modifier = modifier.fillMaxWidth()
            .background(Color.White)
    ) {
        if (sections != null) {
            val visibleSections = sections.filter { it.works.isNotEmpty() }
            visibleSections.forEachIndexed { sectionIndex, section ->
                item(key = "section_header_${section.key}") {
                    WorkSectionHeader(
                        title = section.title,
                        showTopDivider = sectionIndex > 0,
                    )
                }
                items(
                    items = section.works,
                    key = { work -> work.id },
                ) {
                    PrettyRow(
                        workInfo = it,
                        onClick = onRowClick,
                        isSelected = selectedWork?.id == it.id,
                        isTranslation = isTranslation,
                        badgeText = badgeForWork(it),
                    )
                }
            }
        } else {
            items(
                items = works,
                key = { work -> work.id },
            ) {
                PrettyRow(
                    workInfo = it,
                    onClick = onRowClick,
                    isSelected = selectedWork?.id == it.id,
                    isTranslation = isTranslation,
                    badgeText = badgeForWork(it),
                )
            }
        }
    }
}
