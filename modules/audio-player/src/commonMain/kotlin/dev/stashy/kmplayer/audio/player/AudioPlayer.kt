package dev.stashy.kmplayer.audio.player

import dev.stashy.kmplayer.audio.core.track.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration

/**
 * Player for [AudioTrack]s and [AudioQueue]s.
 */
public interface AudioPlayer : AudioPlayerState, CoroutineScope, AutoCloseable {
    override val position: StateFlow<Duration>
    override val duration: StateFlow<Duration?>
    override val volumeState: StateFlow<Float>
    override var volume: Float

    public val state: StateFlow<PlayerState>

    /** The queue currently being played. */
    public val queue: StateFlow<AudioQueue?>

    /** Loads and starts playing [file], replacing anything currently playing. Equivalent to `play(file.asQueue())`. */
    public suspend fun play(file: AudioTrack)

    /** Plays [queue] from its current track.*/
    public suspend fun play(queue: AudioQueue)

    public suspend fun pause()

    public suspend fun resume()

    /** Stops playback and unloads the current audio. */
    public suspend fun stop()

    public suspend fun seekTo(position: Duration)

    override val coroutineContext: CoroutineContext

    public companion object {
        /** Creates an [AudioPlayer] running in [scope]. */
        public operator fun invoke(scope: CoroutineScope): AudioPlayer = createAudioPlayer(scope)
    }
}

/** Platform factory behind [AudioPlayer.invoke]. */
internal expect fun createAudioPlayer(scope: CoroutineScope): AudioPlayer
