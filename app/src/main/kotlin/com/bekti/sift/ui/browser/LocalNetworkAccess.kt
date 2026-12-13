package com.bekti.sift.ui.browser

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext

// Asked at most once per run, so a refusal doesn't bring the dialog back on every folder.
private var askedThisRun = false

/**
 * On Android 17 and later, asks for local network access, which a share on the home network needs,
 * then calls [onResult] either way. A share reached through a VPN works without it.
 */
@Composable
fun RequestLocalNetworkAccess(onResult: () -> Unit) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN) return
    val context = LocalContext.current
    val result by rememberUpdatedState(onResult)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { result() }
    LaunchedEffect(Unit) {
        val granted = context.checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted && !askedThisRun) {
            askedThisRun = true
            launcher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        }
    }
}
