package com.bekti.sift.ui.settings

import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.bekti.sift.R
import com.bekti.sift.data.Settings
import kotlin.math.roundToInt

/** How long each photo shows in a slideshow, and whether it picks photos at random. */
@Composable
fun SlideshowScreen(settings: Settings, onSettings: ((Settings) -> Settings) -> Unit, onBack: (() -> Unit)?) {
    val choices = Settings.SLIDE_SECONDS
    val step = remember(settings.slideSeconds) {
        SliderState(
            choices.indexOf(settings.slideSeconds).coerceAtLeast(0).toFloat(),
            choices.size - 2,
            0f..choices.lastIndex.toFloat()
        )
    }
    val seconds = choices[step.value.roundToInt()]

    SettingsPage(stringResource(R.string.slideshow), onBack) {
        SectionTitle(stringResource(R.string.slide_time))
        HelpText(stringResource(R.string.slide_time_summary))
        LabeledSlider(step, pluralStringResource(R.plurals.seconds, seconds, seconds)) {
            onSettings { it.copy(slideSeconds = seconds) }
        }
        SwitchRow(stringResource(R.string.shuffle), stringResource(R.string.shuffle_summary), settings.shuffle) { on ->
            onSettings { it.copy(shuffle = on) }
        }
    }
}
