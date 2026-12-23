package com.telpirion.compose.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.telpirion.compose.R

const val READER_WAVY_SLIDER_TAG = "ReaderWavyProgressSlider"

/**
 * Interactive reading progress slider whose track is rendered with Material 3's
 * [LinearWavyProgressIndicator]. Dragging or tapping previews the target page and seeks Readium
 * on release.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WavyReadingProgressSlider(
    progress: Float,
    onSeekToProgression: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onScrubPreviewChange: (Float?) -> Unit = {},
    enabled: Boolean = true,
) {
    val clampedProgress = progress.coerceIn(0f, 1f)
    val sliderState = remember {
        SliderState(value = clampedProgress)
    }
    var isScrubbing by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val contentDesc = stringResource(R.string.cd_reading_progress_slider)

    LaunchedEffect(clampedProgress, isScrubbing) {
        if (!isScrubbing && !sliderState.isDragging) {
            sliderState.value = clampedProgress
        }
    }

    Slider(
        state = sliderState,
        enabled = enabled,
        onValueChange = { newValue ->
            isScrubbing = true
            val clamped = newValue.coerceIn(0f, 1f)
            sliderState.value = clamped
            onScrubPreviewChange(clamped)
        },
        onValueChangeFinished = {
            val target = sliderState.value.coerceIn(0f, 1f)
            isScrubbing = false
            onScrubPreviewChange(null)
            onSeekToProgression(target)
        },
        interactionSource = interactionSource,
        thumb = {
            SliderDefaults.Thumb(
                interactionSource = interactionSource,
                enabled = enabled,
            )
        },
        track = { state ->
            LinearWavyProgressIndicator(
                progress = { state.coercedValueAsFraction },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                waveSpeed = if (isScrubbing || state.isDragging) 10.dp else 0.dp,
            )
        },
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .semantics { contentDescription = contentDesc }
            .testTag(READER_WAVY_SLIDER_TAG),
    )
}
