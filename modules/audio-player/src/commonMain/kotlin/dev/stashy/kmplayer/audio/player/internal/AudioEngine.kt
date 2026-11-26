package dev.stashy.kmplayer.audio.player.internal

import dev.stashy.kmplayer.audio.core.track.AudioTrack
import dev.stashy.kmplayer.audio.player.AudioPlayerState
import dev.stashy.kmplayer.audio.player.config.AudioPlayerConfig
import kotlinx.coroutines.flow.StateFlow
import kotlin.time.Duration

/** Platform playback primitive backing an [AudioPlayer][dev.stashy.kmplayer.audio.player.AudioPlayer]. */
internal interface AudioEngine : AudioPlayerState {
    override val position: StateFlow<Duration>
    override val duration: StateFlow<Duration?>
    override val volumeState: StateFlow<Float>
    override var volume: Float

    /** The current state of the AudioEngine. */
    val state: StateFlow<EngineState>

    /** Prepares [file] for playback. Suspends while metadata/decoder setup happens. */
    suspend fun load(file: AudioTrack)

    /** Starts or resumes playback. */
    suspend fun play()

    /** Pauses playback. */
    suspend fun pause()

    /** Stops playback and resets position. */
    suspend fun stop()

    /** Seeks to the specified [position] in the track. */
    suspend fun seekTo(position: Duration)

    /**
     * Tears down the engine.
     */
    fun release()
}

internal expect fun createAudioEngine(config: AudioPlayerConfig): AudioEngine
