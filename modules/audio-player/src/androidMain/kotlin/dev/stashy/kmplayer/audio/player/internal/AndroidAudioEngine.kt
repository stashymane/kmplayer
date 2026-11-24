@file:OptIn(UnstableApi::class)

package dev.stashy.kmplayer.audio.player.internal

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import dev.stashy.kmplayer.audio.core.track.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

internal class AndroidAudioEngine(context: Context) : AudioEngine {
    private val player = ExoPlayer.Builder(context.applicationContext).build()
    private val handler = Handler(Looper.getMainLooper())

    override val state: StateFlow<EngineState>
        field = MutableStateFlow<EngineState>(EngineState.Idle)

    override val position: StateFlow<Duration>
        field = MutableStateFlow(Duration.ZERO)

    override val duration: StateFlow<Duration?>
        field = MutableStateFlow<Duration?>(null)


    override val volumeState: StateFlow<Float>
        field = MutableStateFlow(1f)

    override var volume: Float
        get() = volumeState.value
        set(value) {
            val coerced = value.coerceIn(0f, 1f)
            volumeState.value = coerced
            handler.post { player.volume = coerced }
        }

    private val ticker = object : Runnable {
        override fun run() {
            updatePositionAndDuration()
            handler.postDelayed(this, POSITION_TICK_MS)
        }
    }

    init {
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                state.value = when (playbackState) {
                    Player.STATE_IDLE -> EngineState.Idle
                    Player.STATE_BUFFERING -> EngineState.Buffering
                    Player.STATE_READY ->
                        if (player.playWhenReady) EngineState.Playing else EngineState.Paused

                    Player.STATE_ENDED -> EngineState.Ended
                    else -> state.value
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    state.value = EngineState.Playing
                } else if (player.playbackState == Player.STATE_READY) {
                    state.value = EngineState.Paused
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                state.value = EngineState.Error(error)
            }

            override fun onVolumeChanged(volume: Float) {
                volumeState.value = volume
            }
        })
        handler.post(ticker)
    }

    override suspend fun load(file: AudioTrack) {
        withContext(Dispatchers.IO) {
            val mediaSource = ProgressiveMediaSource.Factory(AudioFileDataSourceFactory(file))
                .createMediaSource(
                    MediaItem.Builder()
                        .setUri("kmplayer://audio")
                        .setMimeType(file.mimeType.value)
                        .build()
                )
            player.setMediaSource(mediaSource)
            player.prepare()
            duration.value = file.duration
            position.value = Duration.ZERO
        }
    }

    override suspend fun play() {
        player.volume = volume
        player.playWhenReady = true
        player.play()
    }

    override suspend fun pause() {
        player.playWhenReady = false
        player.pause()
    }

    override suspend fun stop() {
        player.stop()
        player.clearMediaItems()
        position.value = Duration.ZERO
        state.value = EngineState.Idle
    }

    override suspend fun seekTo(position: Duration) {
        player.seekTo(position.inWholeMilliseconds)
        this.position.value = position
    }

    override fun release() {
        handler.removeCallbacks(ticker)
        player.release()
    }

    private fun updatePositionAndDuration() {
        val positionMs = player.currentPosition
        if (positionMs >= 0) position.value = positionMs.milliseconds
        val durationMs = player.duration
        if (durationMs != C.TIME_UNSET && durationMs >= 0) {
            duration.value = durationMs.milliseconds
        }
    }

    private companion object {
        const val POSITION_TICK_MS = 100L
    }
}

internal actual fun createAudioEngine(): AudioEngine {
    val context = AndroidEnvironment.context
    return AndroidAudioEngine(context)
}
