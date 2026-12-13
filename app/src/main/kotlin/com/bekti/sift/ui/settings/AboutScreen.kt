package com.bekti.sift.ui.settings

import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.bekti.sift.R

@Composable
fun AboutScreen(onBack: (() -> Unit)?) {
    val context = LocalContext.current
    val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    SettingsPage(stringResource(R.string.about), onBack) {
        ListItem(supportingContent = { Text(version) }) { Text(stringResource(R.string.version)) }
        ListItem(supportingContent = { Text(stringResource(R.string.license_body)) }) {
            Text(stringResource(R.string.license))
        }
    }
}
