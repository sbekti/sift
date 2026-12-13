package com.bekti.sift.ui.viewer

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.bekti.sift.R
import com.bekti.sift.source.Media
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The file's name, size, and dates, and the camera settings when the photo records them. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InfoSheet(media: Media, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val details by produceState(MediaDetails(), media) {
        value = withContext(Dispatchers.IO) { readDetails(context, media) }
    }
    val focus = remember { FocusRequester() }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        // The sheet is its own window, so it handles Escape itself, as a keyboard user expects.
        LaunchedEffect(Unit) { focus.requestFocus() }
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .focusRequester(focus)
                .focusable()
                .onKeyEvent { event ->
                    (event.type == KeyEventType.KeyDown && event.key == Key.Escape).also { if (it) onDismiss() }
                }
        ) {
            Row(stringResource(R.string.info_name), media.name)
            Row(
                stringResource(R.string.info_size),
                listOfNotNull(
                    Formatter.formatShortFileSize(context, media.size),
                    details.width?.let { width -> details.height?.let { "$width × $it" } }
                ).joinToString("  ")
            )
            Row(
                stringResource(R.string.info_modified),
                DateUtils.formatDateTime(
                    context,
                    media.modified * 1000,
                    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_YEAR
                )
            )
            details.taken?.let { Row(stringResource(R.string.info_taken), it) }
            details.camera?.let { Row(stringResource(R.string.info_camera), it) }
            details.exposure?.let { Row(stringResource(R.string.info_exposure), it) }
        }
    }
}

@Composable
private fun Row(label: String, value: String) {
    ListItem(overlineContent = { Text(label) }) { Text(value) }
}
