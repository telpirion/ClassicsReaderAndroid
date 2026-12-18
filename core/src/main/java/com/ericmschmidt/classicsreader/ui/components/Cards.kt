package com.ericmschmidt.classicsreader.ui.components


import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ericmschmidt.classicsreader.data.WorkInfo
import com.ericmschmidt.classicsreader.data.placeholders.PseudoLibrary
import kotlin.collections.asSequence

// Use this class for previewing WorkInfo & Card objects
class WorkInfoPreviewProvider : PreviewParameterProvider<WorkInfo> {
    val pseudoLibrary = PseudoLibrary()

    override val values: Sequence<WorkInfo> =
        pseudoLibrary.getCollection().asSequence()
}

@Composable
fun PrettyCard(
    workInfo: WorkInfo,
    modifier: Modifier = Modifier,
    isTranslation: Boolean = false,
    isSelected: Boolean = false,
    onCardClick: (WorkInfo) -> Unit = {},
    badgeText: String? = null,
) {

    val cardColors = if (isSelected) {
        CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface
        )
    } else {
        CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface
        )
    }

    Card(
        modifier = modifier.size(150.dp, 300.dp)
            .padding(4.dp)
            .clickable(onClick = { onCardClick(workInfo) }),
        colors = cardColors,
    ) {
        Row(
            modifier = Modifier.padding(8.dp)
        ) {
            Box {
                Image(
                    modifier = Modifier.requiredSize(width = 130.dp, height = 130.dp),
                    painter = painterResource(workInfo.image),
                    contentDescription = "test image",
                )
            }
        }
        Column(
            modifier = Modifier.padding(8.dp)
        ) {
            Text(
                fontWeight = FontWeight.Bold,
                text = if (!isTranslation) workInfo.title else workInfo.englishTitle,
                textAlign = TextAlign.Left
            )
            Text(
                text = if (!isTranslation) workInfo.author  else workInfo.englishAuthor,
                textAlign = TextAlign.Left
            )
            if (!badgeText.isNullOrBlank()) {
                WorkStatusBadge(
                    text = badgeText,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

@Composable
fun PrettyRow(
    workInfo: WorkInfo,
    modifier: Modifier = Modifier,
    isTranslation: Boolean = false,
    isSelected: Boolean = false,
    onClick: (WorkInfo) -> Unit = {},
    badgeText: String? = null,
) {
    val cardColors = if (isSelected) {
        CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface
        )
    } else {
        CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface
        )
    }

    Card(
        modifier = modifier.fillMaxWidth()
            .padding(4.dp)
            .clickable { onClick(workInfo) },
        colors = cardColors,
    ) {
        Row(
            modifier = Modifier.padding(8.dp)
        ) {

            Box {
                Image(
                    modifier = Modifier.requiredSize(width = 100.dp, height = 100.dp),
                    painter = painterResource(workInfo.image),
                    contentDescription = workInfo.title,
                )
            }
            Column(
                modifier = Modifier.padding(8.dp)
            ) {
                Text(
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    text = if (!isTranslation) workInfo.title else workInfo.englishTitle,
                    textAlign = TextAlign.Left
                )
                Text(
                    fontSize = 16.sp,
                    text = if(!isTranslation) workInfo.author else workInfo.englishAuthor,
                    textAlign = TextAlign.Left
                )
                if (!badgeText.isNullOrBlank()) {
                    WorkStatusBadge(
                        text = badgeText,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun WorkStatusBadge(
    text: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

@Preview(showBackground = true)
@Composable
fun PrettyRowPreview(
    @PreviewParameter(WorkInfoPreviewProvider::class) workInfo : WorkInfo
) {
    PrettyRow(workInfo)
}

@Preview(showBackground = true)
@Composable
fun PrettyRowSelectedPreview(
    @PreviewParameter(WorkInfoPreviewProvider::class) workInfo : WorkInfo
) {
    PrettyRow(workInfo, isSelected = true)
}

@Preview(showBackground = true)
@Composable
fun PrettyCardPreview(
    @PreviewParameter(WorkInfoPreviewProvider::class) workInfo : WorkInfo
) {
    PrettyCard(workInfo)
}

@Preview(showBackground = true)
@Composable
fun PrettyCardSelectedPreview(
    @PreviewParameter(WorkInfoPreviewProvider::class) workInfo : WorkInfo
) {
    PrettyCard(workInfo, isSelected = true)
}