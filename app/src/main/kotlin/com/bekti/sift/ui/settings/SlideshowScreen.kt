package com.bekti.sift.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.bekti.sift.R
import com.bekti.sift.data.Settings

/** How long each photo shows in a slideshow, and whether it picks photos at random. */
@Composable
fun SlideshowScreen(settings: Settings, onSettings: ((Settings) -> Settings) -> Unit, onBack: (() -> Unit)?) {
    SettingsPage(stringResource(R.string.slideshow), onBack) {
        SectionTitle(stringResource(R.string.slide_time))
        HelpText(stringResource(R.string.slide_time_summary))
        ChoiceSlider(
            Settings.SLIDE_SECONDS,
            settings.slideSeconds,
            label = { pluralStringResource(R.plurals.seconds, it, it) }
        ) { seconds -> onSettings { it.copy(slideSeconds = seconds) } }
        SwitchRow(stringResource(R.string.shuffle), stringResource(R.string.shuffle_summary), settings.shuffle) { on ->
            onSettings { it.copy(shuffle = on) }
        }
    }
}
