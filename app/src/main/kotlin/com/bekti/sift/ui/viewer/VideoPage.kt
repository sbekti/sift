package com.bekti.sift.ui.viewer

import androidx.activity.compose.LocalActivity
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import androidx.media3.ui.compose.material3.PlayerDefaults
import androidx.media3.ui.compose.material3.indicator.ProgressSlider
import androidx.media3.ui.compose.state.rememberPresentationState
import coil3.compose.AsyncImage
import com.bekti.sift.R
import com.bekti.sift.SiftApplication
import com.bekti.sift.smb.SmbDataSource
import com.bekti.sift.source.Media
import com.bekti.sift.thumb.DeviceThumbnail
import com.bekti.sift.thumb.SmbThumbnail
import me.saket.telephoto.zoomable.ZoomableContentLocation
import me.saket.telephoto.zoomable.ZoomableState
import me.saket.telephoto.zoomable.zoomable

/**
 * A player for [media], playing at once when [autoplay]. It pauses when the app leaves the screen, is released
 * when it leaves the composition, and carries on where it was when a rotation or resize recreates the activity.
 */
@OptIn(UnstableApi::class)
@Composable
fun rememberVideoPlayer(media: Media, autoplay: Boolean): Player {
    val context = LocalContext.current
    val app = context.applicationContext as SiftApplication
    val activity = LocalActivity.current
    var position by rememberSaveable { mutableLongStateOf(0) }
    var playing by rememberSaveable { mutableStateOf(autoplay) }
    val player = remember(media.uri) {
        val source = if (media.uri.startsWith("smb://")) {
            DataSource.Factory { SmbDataSource(app.smbConnections) }
        } else {
            DefaultDataSource.Factory(context)
        }
        val audio = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build()
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(source))
            .setAudioAttributes(audio, true)
            .setHandleAudioBecomingNoisy(true)
            .setLoadControl(DefaultLoadControl.Builder().setTargetBufferBytes(VIDEO_BUFFER_BYTES).build())
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(media.uri), position)
                playWhenReady = playing
                prepare()
            }
    }
    DisposableEffect(player) {
        onDispose { player.release() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        // Android saves the state after this event.
        position = player.currentPosition
        playing = player.playWhenReady && activity?.isChangingConfigurations == true
        player.pause()
    }
    return player
}

/** Whether this player is playing, as state that changes with it. False without a player. */
@Composable
fun Player?.isPlaying(): Boolean {
    val player = this ?: return false
    var playing by remember(player) { mutableStateOf(player.isPlaying) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    return playing
}

/** Plays or pauses, and plays again from the start after the end. */
@OptIn(UnstableApi::class)
fun Player.togglePlay() {
    Util.handlePlayPauseButtonAction(this)
}

/**
 * A video: its thumbnail, and once there is a [player], the video with the player's controls while
 * [controls] shows. The video zooms and pans with [zoom] as a photo does, and the controls keep their
 * size. A tap elsewhere calls [onTap].
 */
@OptIn(UnstableApi::class)
@Composable
fun VideoPage(media: Media, zoom: ZoomableState, player: Player?, controls: Boolean, onTap: () -> Unit) {
    val poster = @Composable {
        AsyncImage(
            model = if (media.uri.startsWith("smb://")) SmbThumbnail(media, sharp = false) else DeviceThumbnail(media),
            contentDescription = media.name,
            modifier = Modifier.fillMaxSize()
        )
    }
    // In the video's own pixels, despite the name.
    val size = rememberPresentationState(player).videoSizeDp
    LaunchedEffect(zoom, size) {
        zoom.setContentLocation(ZoomableContentLocation.unscaledAndTopLeftAligned(size ?: Size.Unspecified))
    }
    // Only the picture zooms, so the controls keep their size. They sit inside the zoomable box, so a pinch
    // that starts on them still zooms.
    zoom.autoApplyTransformations = false
    val density = LocalDensity.current
    Box(
        Modifier.fillMaxSize().zoomable(zoom, onClick = { onTap() }, onDoubleClick = StepZoomOnDoubleClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                val transformation = zoom.contentTransformation
                scaleX = transformation.scale.scaleX
                scaleY = transformation.scale.scaleY
                rotationZ = transformation.rotationZ
                translationX = transformation.offset.x
                translationY = transformation.offset.y
                transformOrigin = transformation.transformOrigin
            }
        ) {
            if (player == null) {
                poster()
            } else {
                // At the video's own size, which the zoom scales to fit, as it does a photo's. A texture view
                // moves and scales with the zoom and the page.
                val frame = size?.let {
                    Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).size(with(density) { it.toDpSize() })
                }
                Box(frame ?: Modifier.fillMaxSize()) {
                    ContentFrame(player, surfaceType = SURFACE_TYPE_TEXTURE_VIEW, shutter = poster)
                }
            }
        }
        if (player == null) {
            Icon(
                painterResource(R.drawable.ic_play_circle),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(64.dp)
            )
        } else {
            // Laid out as in media3's Player, but not scaled by the zoom. The error sits above the center controls.
            PlayerDefaults.ErrorOverlay(player, Modifier.offset(y = (-80).dp))
            // Previous and next would skip within one video, so the pager moves between items instead.
            PlayerDefaults.CenterControls(
                player,
                controls,
                Modifier.fillMaxWidth(),
                backSecondary = {},
                forwardSecondary = {}
            )
            Box(Modifier.align(Alignment.BottomCenter)) {
                PlayerDefaults.BottomControls(player, controls, progressSlider = { LiveSeekSlider(it) })
            }
        }
    }
}

/** media3's seek bar, with the video following the thumb while it is dragged rather than only on release. */
@OptIn(UnstableApi::class, ExperimentalApi::class)
@Composable
private fun LiveSeekSlider(player: Player?) {
    val exo = player as? ExoPlayer
    ProgressSlider(
        player,
        onValueChange = { fraction ->
            if (exo != null && exo.duration > 0) {
                // Made for many quick seeks; playback waits until the drag ends.
                exo.setScrubbingModeEnabled(true)
                exo.seekTo((fraction * exo.duration).toLong())
            }
        },
        onValueChangeFinished = { exo?.setScrubbingModeEnabled(false) }
    )
}

/**
 * The most video the player reads ahead. Its default, up to 125 MiB, is held in the app's own memory, which
 * Android caps per app. 32 MiB still holds over two seconds of 4K video at 100 Mbit/s.
 */
private const val VIDEO_BUFFER_BYTES = 32 * 1024 * 1024
