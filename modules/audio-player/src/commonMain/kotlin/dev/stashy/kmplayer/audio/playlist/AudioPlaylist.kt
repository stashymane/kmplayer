package dev.stashy.kmplayer.audio.playlist

import dev.stashy.kmplayer.audio.core.data.AudioSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.min

/**
 * Ordered list of [AudioSource]s.
 *
 * Mutation is not thread-safe. Only mutate from a single thread or context.
 *
 * @see AudioPlaylist.asQueue
 */
public class AudioPlaylist(sources: List<AudioSource> = emptyList()) {
    /** The queued sources, in play order. */
    public val items: StateFlow<List<AudioSource>>
        field = MutableStateFlow<List<AudioSource>>(emptyList())

    /** Index of the current track, or null when nothing is selected. */
    public val currentIndex: StateFlow<Int?>
        field = MutableStateFlow<Int?>(null)

    /** The selected [AudioSource], or null when the playlist is empty. */
    public val currentSource: StateFlow<AudioSource?>
        field = MutableStateFlow<AudioSource?>(null)

    /** Whether [select] can move to a later track. */
    public val hasNext: StateFlow<Boolean>
        field = MutableStateFlow(false)

    /** Number of tracks in the playlist. */
    public val size: StateFlow<Int>
        field = MutableStateFlow(0)

    init {
        if (sources.isNotEmpty()) {
            items.value = sources.toList()
            setIndex(0)
        }
    }

    /**
     * Adds [source] at [index].
     *
     * If the playlist is empty, the [source] will become the current.
     */
    public fun add(source: AudioSource, index: Int = items.value.size) {
        val currentItems = items.value
        require(index in 0..currentItems.size) { "index $index out of range 0..${currentItems.size}" }
        val wasEmpty = currentItems.isEmpty()
        items.value = currentItems.toMutableList().apply { add(index, source) }
        val current = currentIndex.value
        setIndex(
            when {
                wasEmpty || current == null -> 0
                index <= current -> current + 1
                else -> current
            }
        )
    }

    /** Removes the track at [index]. */
    public fun removeAt(index: Int) {
        val currentItems = items.value
        require(index in currentItems.indices) { "index $index out of range 0..${currentItems.lastIndex}" }
        val current = currentIndex.value
        items.value = currentItems.toMutableList().apply { removeAt(index) }
        val newItems = items.value
        setIndex(
            when {
                newItems.isEmpty() -> null
                current == null -> 0
                index < current -> current - 1
                index == current -> min(current, newItems.lastIndex)
                else -> current
            }
        )
    }

    /** Moves the track at [from] to [to]. */
    public fun move(from: Int, to: Int) {
        val currentItems = items.value
        require(from in currentItems.indices) { "from $from out of range 0..${currentItems.lastIndex}" }
        require(to in currentItems.indices) { "to $to out of range 0..${currentItems.lastIndex}" }
        val current = currentIndex.value ?: 0
        items.value = currentItems.toMutableList().apply { add(to, removeAt(from)) }
        setIndex(
            when (current) {
                from -> to
                in (from + 1)..to -> current - 1
                in to..<from -> current + 1
                else -> current
            }
        )
    }

    /** Removes all tracks and resets the current index. */
    public fun clear() {
        items.value = emptyList()
        setIndex(null)
    }

    /** Selects the track at [index] as current. */
    public fun select(index: Int) {
        require(index in items.value.indices) { "index $index out of range 0..${items.value.lastIndex}" }
        setIndex(index)
    }

    private fun setIndex(index: Int?) {
        val currentItems = items.value
        currentIndex.value = index
        currentSource.value = index?.let(currentItems::getOrNull)
        hasNext.value = index != null && index in currentItems.indices && index < currentItems.lastIndex
        size.value = currentItems.size
    }
}
