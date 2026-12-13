package com.bekti.sift.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.material3.ListItem
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.bekti.sift.R
import com.bekti.sift.SiftApplication
import com.bekti.sift.data.Settings
import com.bekti.sift.ui.components.ConfirmDialog
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Sharpening of network thumbnails, and the size and contents of the cache they live in. */
@Composable
fun ThumbnailsScreen(settings: Settings, onSettings: ((Settings) -> Settings) -> Unit, onBack: (() -> Unit)?) {
    val app = LocalContext.current.applicationContext as SiftApplication
    val scope = rememberCoroutineScope()
    val sizes = Settings.THUMBNAIL_CACHE_SIZES_MB
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    // Thumbnails and full photos, read when the page opens and after clearing.
    var used by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    LaunchedEffect(Unit) { used = app.cacheUsage() }
    val step = remember(settings.thumbnailCacheMb) {
        SliderState(
            sizes.indexOf(settings.thumbnailCacheMb).coerceAtLeast(0).toFloat(),
            sizes.size - 2,
            0f..sizes.lastIndex.toFloat()
        )
    }

    SettingsPage(stringResource(R.string.thumbnails), onBack) {
        SwitchRow(stringResource(R.string.sharpen), stringResource(R.string.sharpen_summary), settings.sharpen) { on ->
            onSettings { it.copy(sharpen = on) }
        }

        SectionTitle(stringResource(R.string.cache_size))
        HelpText(stringResource(R.string.cache_size_summary))
        LabeledSlider(step, megabytes(sizes[step.value.roundToInt()].toLong() * MB)) {
            val mb = sizes[step.value.roundToInt()]
            onSettings { it.copy(thumbnailCacheMb = mb) }
        }
        ListItem(
            supportingContent = {
                used?.let { (thumbnails, photos) ->
                    Text(stringResource(R.string.cache_used, megabytes(thumbnails), megabytes(photos)))
                }
            },
            modifier = Modifier.clickable { confirmClear = true }
        ) {
            Text(stringResource(R.string.clear_cache))
        }
    }

    if (confirmClear) {
        ConfirmDialog(
            title = stringResource(R.string.clear_cache_title),
            text = stringResource(R.string.clear_cache_text),
            confirmLabel = stringResource(R.string.clear_cache),
            onConfirm = {
                scope.launch {
                    app.clearCaches()
                    used = app.cacheUsage()
                }
            },
            onDismiss = { confirmClear = false }
        )
    }
}

/** In the same 1024-based units as the size choices, so 512 MB reads as 512 MB. */
internal fun megabytes(bytes: Long): String = when {
    bytes >= 1024 * MB -> "%.1f GB".format(bytes.toDouble() / (1024 * MB)).replace(".0 ", " ")
    else -> "${(bytes + MB / 2) / MB} MB"
}

private const val MB = 1024L * 1024
