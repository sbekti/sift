package com.bekti.sift.ui.browser

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri

// Asked at most once per run, so a refusal doesn't bring the dialog back on every folder.
private var askedThisRun = false

/**
 * On Android 17 and later, asks for local network access, which a share on the home network needs, and calls
 * [onResult] once it is granted. A share reached through a VPN works without it.
 */
@Composable
fun RequestLocalNetworkAccess(onResult: () -> Unit) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN) return
    val context = LocalContext.current
    val result by rememberUpdatedState(onResult)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) result()
    }
    LaunchedEffect(Unit) {
        if (lacksLocalNetworkAccess(context) && !askedThisRun) {
            askedThisRun = true
            launcher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        }
    }
}

/** Whether this Android needs local network access for shares on the home network, and it isn't granted. */
fun lacksLocalNetworkAccess(context: Context) = Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN &&
    context.checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED

/** Opens Sift's page in the system settings, where a refused permission can be allowed after all. */
fun openAppSettings(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
    )
}
