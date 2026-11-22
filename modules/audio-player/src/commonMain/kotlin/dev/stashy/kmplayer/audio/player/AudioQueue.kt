package dev.stashy.kmplayer.audio.player

import dev.stashy.kmplayer.audio.core.AudioLoader
import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.track.AudioTrack
import dev.stashy.kmplayer.audio.player.internal.SingleAudioQueue
import kotlinx.coroutines.flow.StateFlow

/**
 * A sequence of audio that an [AudioPlayer] can play through, be it a single track, a playlist,
 * or any custom queue.
 *
 * @see AudioSource.asQueue
 * @see AudioTrack.asQueue
 */
public interface AudioQueue {
    /** Index of the current track, or null when nothing is selected. */
    public val currentIndex: StateFlow<Int?>

    /** The current loaded track. */
    public val currentTrack: StateFlow<AudioTrack?>

    /** Whether [next] can return another track. */
    public val hasNext: StateFlow<Boolean>

    /** Number of tracks in the queue, or null when unknown (e.g. an endless queue). */
    public val size: StateFlow<Int?>

    /** Returns the current track, loading it first if needed. `null` when the queue is empty or exhausted. */
    public suspend fun peek(): AudioTrack?

    /** Advances to the next track and returns it loaded, or `null` when the queue is complete. */
    public suspend fun next(): AudioTrack?

    /** Goes back to the previous track and returns it loaded, or `null` if the queue is at its beginning. */
    public suspend fun previous(): AudioTrack?
}

/** A queue of a single preloaded track. */
public fun AudioTrack.asQueue(): AudioQueue = SingleAudioQueue { this }

/** A queue of a single [AudioSource] loaded with the provided [loader]. */
public fun AudioSource.asQueue(loader: AudioLoader): AudioQueue = SingleAudioQueue { loader.load(this) }
