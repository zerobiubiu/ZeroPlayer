package com.privateplayer.feature.player

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.util.Rational
import com.privateplayer.core.design.R as DesignR
import com.privateplayer.core.playback.PlaybackStatus

/** 画中画远程动作使用显式服务 Intent，与播放服务同一进程。 */
object PlayerPipCommands {
    const val SERVICE_CLASS = "com.privateplayer.media.playback.PlayerMediaSessionService"
    const val ACTION_PLAY_PAUSE = "com.privateplayer.media.playback.PIP_PLAY_PAUSE"
    const val ACTION_REWIND = "com.privateplayer.media.playback.PIP_REWIND"
    const val ACTION_FORWARD = "com.privateplayer.media.playback.PIP_FORWARD"
}

fun supportsPictureInPicture(context: Context): Boolean =
    context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

/** 以视频真实宽高比构建 PiP 参数，夹在系统支持的 0.42–2.39 区间内。 */
fun buildPlayerPipParams(context: Context, state: PlayerUiState): PictureInPictureParams {
    val width = state.mediaInfo?.width?.takeIf { it > 0 }
    val height = state.mediaInfo?.height?.takeIf { it > 0 }
    val rawRatio = if (width != null && height != null) width.toDouble() / height else 16.0 / 9.0
    val ratio = rawRatio.coerceIn(0.42, 2.39)
    val aspect = if (width != null && height != null && rawRatio in 0.42..2.39) {
        Rational(width, height)
    } else {
        Rational((ratio * 1000).toInt(), 1000)
    }
    val stepSeconds = state.playbackPrefs.seekStepSeconds
    val playing = state.playback.status == PlaybackStatus.PLAYING ||
        (state.playback.playWhenReady && state.playback.status == PlaybackStatus.LOADING)
    val rewindTitle = context.getString(R.string.player_rewind_seconds, stepSeconds)
    val forwardTitle = context.getString(R.string.player_forward_seconds, stepSeconds)
    val playPauseTitle = context.getString(if (playing) R.string.player_pause else R.string.player_play)
    val actions = listOf(
        RemoteAction(
            Icon.createWithResource(context, R.drawable.ic_pip_rewind),
            rewindTitle,
            rewindTitle,
            pipPendingIntent(context, PlayerPipCommands.ACTION_REWIND),
        ),
        RemoteAction(
            Icon.createWithResource(context, if (playing) R.drawable.ic_pip_pause else R.drawable.ic_pip_play),
            playPauseTitle,
            playPauseTitle,
            pipPendingIntent(context, PlayerPipCommands.ACTION_PLAY_PAUSE),
        ),
        RemoteAction(
            Icon.createWithResource(context, R.drawable.ic_pip_forward),
            forwardTitle,
            forwardTitle,
            pipPendingIntent(context, PlayerPipCommands.ACTION_FORWARD),
        ),
    )
    return PictureInPictureParams.Builder()
        .setAspectRatio(aspect)
        .setActions(actions)
        .build()
}

private fun pipPendingIntent(context: Context, action: String): PendingIntent {
    val intent = Intent()
        .setClassName(context.packageName, PlayerPipCommands.SERVICE_CLASS)
        .setAction(action)
    return PendingIntent.getService(
        context,
        action.hashCode(),
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
