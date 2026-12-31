package com.ericmschmidt.classicsreader.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import com.ericmschmidt.classicsreader.data.Library
import com.ericmschmidt.classicsreader.data.WorkInfo


@Preview(showBackground = true)
@Composable
fun PrettyCardLazyGridPreview(
    @PreviewParameter(LibraryPreviewProvider::class) library: Library
) {
    PrettyCardLazyVerticalGrid(
        library = library
    )
}

@Composable
fun PrettyCardLazyVerticalGrid(
    library: Library,
    modifier: Modifier = Modifier,
    selectedWork: WorkInfo? = null,
    isTranslation: Boolean = false,
    onCardClick : (WorkInfo) -> Unit = {},
    works: Array<WorkInfo> = library.getCatalogWorks().toTypedArray(),
    badgeForWork: (WorkInfo) -> String? = { null },
    sections: List<WorkSection>? = null,
) {
    LazyVerticalGrid(
        modifier = modifier.padding(8.dp),
        columns = GridCells.Adaptive(minSize = 150.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (sections != null) {
            val visibleSections = sections.filter { it.works.isNotEmpty() }
            visibleSections.forEachIndexed { sectionIndex, section ->
                item(
                    key = "section_header_${section.key}",
                    span = { GridItemSpan(maxLineSpan) },
                ) {
                    WorkSectionHeader(
                        title = section.title,
                        showTopDivider = sectionIndex > 0,
                    )
                }
                items(
                    items = section.works,
                    key = { work -> work.id },
                ) {
                    PrettyCard(
                        modifier = Modifier,
                        workInfo = it,
                        isSelected = selectedWork?.id == it.id,
                        onCardClick = onCardClick,
                        isTranslation = isTranslation,
                        badgeText = badgeForWork(it),
                    )
                }
            }
        } else {
            items(
                items = works,
                key = { work -> work.id }
            ) {
                PrettyCard(
                    modifier = Modifier,
                    workInfo = it,
                    isSelected = selectedWork?.id == it.id,
                    onCardClick = onCardClick,
                    isTranslation = isTranslation,
                    badgeText = badgeForWork(it),
                )
            }
        }
    }
}
