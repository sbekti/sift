package com.bekti.sift.ui.browser

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect

/** How much of this device's photos and videos Sift may read. */
enum class MediaAccess { All, Selected, None }

/** What to ask for: on Android 14 and later, people may also grant only the photos they pick. */
private val mediaPermissions = when {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
    )

    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO
    )

    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

private fun Context.granted(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

private fun Context.mediaAccess(): MediaAccess = when {
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ->
        if (granted(Manifest.permission.READ_EXTERNAL_STORAGE)) MediaAccess.All else MediaAccess.None

    granted(Manifest.permission.READ_MEDIA_IMAGES) || granted(Manifest.permission.READ_MEDIA_VIDEO) -> MediaAccess.All

    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
        granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> MediaAccess.Selected

    else -> MediaAccess.None
}

/**
 * The current access, checked again whenever the screen resumes, and a way to ask for more. [reselections]
 * counts the times the selected photos may have changed while the access stayed [MediaAccess.Selected].
 */
class MediaAccessState(
    val access: MediaAccess,
    val deniedForGood: Boolean,
    val reselections: Int,
    val request: () -> Unit
)

@Composable
fun rememberMediaAccess(): MediaAccessState {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var access by remember { mutableStateOf(context.mediaAccess()) }
    // Android stops showing its dialog after repeated denials. Then only the app's settings page can grant access.
    var deniedForGood by rememberSaveable { mutableStateOf(false) }
    var reselections by remember { mutableIntStateOf(0) }
    var resumedBefore by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        access = context.mediaAccess()
        deniedForGood = access == MediaAccess.None &&
            mediaPermissions.none { activity?.shouldShowRequestPermissionRationale(it) == true }
        if (access == MediaAccess.Selected) reselections++
    }
    LifecycleResumeEffect(Unit) {
        access = context.mediaAccess()
        if (access != MediaAccess.None) deniedForGood = false
        // The selection may have changed in the system settings meanwhile.
        if (resumedBefore && access == MediaAccess.Selected) reselections++
        resumedBefore = true
        onPauseOrDispose {}
    }
    return MediaAccessState(access, deniedForGood, reselections) {
        if (deniedForGood) {
            openAppSettings(context)
        } else {
            launcher.launch(mediaPermissions)
        }
    }
}
