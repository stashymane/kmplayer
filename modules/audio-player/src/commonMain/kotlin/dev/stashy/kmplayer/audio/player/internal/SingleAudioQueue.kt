package dev.stashy.kmplayer.audio.player.internal

import dev.stashy.kmplayer.audio.core.track.AudioTrack
import dev.stashy.kmplayer.audio.player.AudioQueue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** A queue of a single track, produced on the first [AudioQueue.peek]. */
internal class SingleAudioQueue(private val produce: suspend () -> AudioTrack) : AudioQueue {
    override val currentIndex: StateFlow<Int?>
        field = MutableStateFlow(0)

    override val currentTrack: StateFlow<AudioTrack?>
        field = MutableStateFlow<AudioTrack?>(null)

    override val hasNext: StateFlow<Boolean>
        field = MutableStateFlow(false)

    override val size: StateFlow<Int?>
        field = MutableStateFlow(1)

    private var file: AudioTrack? = null

    override suspend fun peek(): AudioTrack {
        file?.let { return it }
        val loaded = produce()
        file = loaded
        currentTrack.value = loaded
        return loaded
    }

    override suspend fun next(): AudioTrack? = null

    override suspend fun previous(): AudioTrack? = null
}
