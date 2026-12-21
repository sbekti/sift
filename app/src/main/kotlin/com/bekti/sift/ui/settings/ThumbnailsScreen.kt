package com.bekti.sift.ui.settings

import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.bekti.sift.R
import com.bekti.sift.SiftApplication
import com.bekti.sift.data.Settings
import com.bekti.sift.ui.components.ConfirmDialog
import kotlinx.coroutines.launch

/** Sharpening of network thumbnails, and the size and contents of the cache of network photos. */
@Composable
fun ThumbnailsScreen(settings: Settings, onSettings: ((Settings) -> Settings) -> Unit, onBack: (() -> Unit)?) {
    val app = LocalContext.current.applicationContext as SiftApplication
    val scope = rememberCoroutineScope()
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    // Read when the page opens and after clearing.
    var used by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(Unit) { used = app.cacheUsage() }

    SettingsPage(stringResource(R.string.thumbnails), onBack) {
        SwitchRow(stringResource(R.string.sharpen), stringResource(R.string.sharpen_summary), settings.sharpen) { on ->
            onSettings { it.copy(sharpen = on) }
        }

        SectionTitle(stringResource(R.string.cache_size))
        HelpText(stringResource(R.string.cache_size_summary))
        ChoiceSlider(Settings.CACHE_SIZES_MB, settings.cacheMb, label = { megabytes(it * MB) }) { mb ->
            onSettings { it.copy(cacheMb = mb) }
        }
        ListItem(
            supportingContent = { used?.let { Text(megabytes(it)) } },
            trailingContent = {
                OutlinedButton(onClick = { confirmClear = true }) { Text(stringResource(R.string.clear_cache)) }
            }
        ) {
            Text(stringResource(R.string.cache_used))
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
