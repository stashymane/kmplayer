package dev.stashy.kmplayer.samples.app.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.stashy.kmplayer.audio.core.AudioLoader
import dev.stashy.kmplayer.audio.core.data.AudioSegment
import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.track.AudioTrack
import dev.stashy.kmplayer.audio.core.track.SegmentedAudioTrack
import dev.stashy.kmplayer.audio.core.track.StreamingAudioTrack
import dev.stashy.kmplayer.audio.player.AudioPlayer
import dev.stashy.kmplayer.audio.player.PlayerState
import dev.stashy.kmplayer.audio.playlist.AudioPlaylist
import dev.stashy.kmplayer.audio.playlist.asQueue
import dev.stashy.kmplayer.samples.loader.SampleTrack
import dev.stashy.kmplayer.samples.loader.SampleTrackVersion
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.time.Duration

class PlayerViewModel(
    createLoader: () -> AudioLoader,
) : ViewModel() {
    val player: AudioPlayer = AudioPlayer(viewModelScope) {
        buffering { tracksAhead = 1 }
    }
    private val loader: AudioLoader = createLoader()
    val playlist: AudioPlaylist = AudioPlaylist()

    private val queue = playlist.asQueue(player, loader)

    val state: StateFlow<PlayerState> = player.state
    val position: StateFlow<Duration> = player.position
    val duration: StateFlow<Duration?> = player.duration
    val volume: StateFlow<Float> = player.volumeState
    val items: StateFlow<List<AudioSource>> = playlist.items
    val currentTrack: StateFlow<AudioTrack?> = queue.currentTrack

    val status: StateFlow<StatusContent> = combine(
        player.state,
        queue.currentTrack,
        player.duration,
        ::statusContentOf,
    ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(), StatusContent.Empty)

    init {
        viewModelScope.launch {
            player.state.collect { state ->
                if (state is PlayerState.Failed) println(state.cause.stackTraceToString())
            }
        }
    }

    fun enqueue(track: SampleTrack, version: SampleTrackVersion) {
        val idle = state.value == PlayerState.Idle ||
                state.value == PlayerState.Completed ||
                state.value is PlayerState.Failed
        playlist.add(track.source(version))
        if (idle) {
            playlist.select(playlist.items.value.lastIndex)
            viewModelScope.launch { player.play(queue) }
        }
    }

    fun playAt(index: Int) {
        playlist.select(index)
        viewModelScope.launch { player.play(queue) }
    }

    fun removeAt(index: Int) {
        val wasCurrent = index == playlist.currentIndex.value
        playlist.removeAt(index)
        when {
            playlist.items.value.isEmpty() -> viewModelScope.launch { player.stop() }
            wasCurrent -> viewModelScope.launch { player.play(queue) }
        }
    }

    fun clearPlaylist() {
        playlist.clear()
        viewModelScope.launch { player.stop() }
    }

    fun togglePlayPause() {
        viewModelScope.launch {
            when (state.value) {
                PlayerState.Playing -> player.pause()
                PlayerState.Paused, PlayerState.Buffering -> player.resume()
                else -> {
                    if (playlist.currentIndex.value == null && items.value.isNotEmpty()) {
                        playlist.select(0)
                    }
                    player.play(queue)
                }
            }
        }
    }

    fun stop() {
        viewModelScope.launch { player.stop() }
    }

    override fun onCleared() {
        player.close()
    }
}

sealed interface StatusContent {
    /** Nothing queued or playing; the segment display shows an empty placeholder. */
    data object Empty : StatusContent
    data object Loading : StatusContent
    data class Failed(val cause: Throwable) : StatusContent

    /**
     * The segment display for the current track: its HLS segments when it is segmented, or a
     * single segment spanning the whole track when it is not.
     */
    data class Segments(val segments: List<AudioSegment>) : StatusContent
}

private fun statusContentOf(
    state: PlayerState,
    currentTrack: AudioTrack?,
    duration: Duration?,
): StatusContent = when {
    state is PlayerState.Failed -> StatusContent.Failed(state.cause)
    state == PlayerState.Buffering && currentTrack == null -> StatusContent.Loading
    currentTrack is SegmentedAudioTrack -> StatusContent.Segments(currentTrack.segments)
    currentTrack != null -> StatusContent.Segments(
        listOf(
            AudioSegment(
                url = AudioSource.Url((currentTrack as? StreamingAudioTrack)?.url ?: ""),
                duration = duration ?: currentTrack.duration ?: Duration.ZERO,
            ),
        ),
    )
    else -> StatusContent.Empty
}
