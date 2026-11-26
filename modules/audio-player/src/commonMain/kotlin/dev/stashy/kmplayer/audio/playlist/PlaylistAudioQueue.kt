package dev.stashy.kmplayer.audio.playlist

import dev.stashy.kmplayer.audio.core.AudioLoader
import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.track.AudioTrack
import dev.stashy.kmplayer.audio.player.AudioPlayer
import dev.stashy.kmplayer.audio.player.AudioQueue
import dev.stashy.standard.coroutine.runCatchingSuspend
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.CoroutineContext
import kotlin.math.min

/**
 * Adapts this [AudioPlaylist] to an [AudioQueue] for the given [player], preloading
 * [player]'s [dev.stashy.kmplayer.audio.player.config.BufferingConfig.tracksAhead] tracks ahead.
 */
public fun AudioPlaylist.asQueue(
    player: AudioPlayer,
    loader: AudioLoader,
): AudioQueue = PlaylistAudioQueue(this, player, loader, player.config.buffering.tracksAhead)

internal class PlaylistAudioQueue(
    val playlist: AudioPlaylist,
    scope: CoroutineScope,
    private val loader: AudioLoader,
    preloadAhead: Int = 0,
) : AudioQueue, CoroutineScope, AutoCloseable {
    private val job = SupervisorJob(scope.coroutineContext[Job])
    override val coroutineContext: CoroutineContext = scope.coroutineContext + job

    override val currentIndex: StateFlow<Int?> = playlist.currentIndex
    override val hasNext: StateFlow<Boolean> = playlist.hasNext
    override val size: StateFlow<Int?> = playlist.size

    override val currentTrack: StateFlow<AudioTrack?>
        field = MutableStateFlow<AudioTrack?>(null)

    private val preloadAhead: Int = preloadAhead.coerceAtLeast(0)

    private val mutex = Mutex()
    
    private val loaded = mutableMapOf<AudioSource, AudioTrack>()
    private var preloadJob: Job? = null

    init {
        launch {
            playlist.items.collect { items ->
                mutex.withLock { loaded.keys.retainAll { it in items } }
                syncCurrentFile()
                schedulePreload()
            }
        }
        launch { playlist.currentIndex.collect { syncCurrentFile() } }
    }

    override suspend fun peek(): AudioTrack? = mutex.withLock { peekLocked() }

    override suspend fun next(): AudioTrack? = mutex.withLock {
        val index = playlist.currentIndex.value?.plus(1) ?: return@withLock null
        if (index !in playlist.items.value.indices) return@withLock null
        playlist.select(index)
        peekLocked()
    }

    override suspend fun previous(): AudioTrack? = mutex.withLock {
        val index = playlist.currentIndex.value?.minus(1) ?: return@withLock null
        if (index < 0) return@withLock null
        playlist.select(index)
        peekLocked()
    }

    override fun close() {
        preloadJob?.cancel()
        job.cancel()
    }

    /** Callers must hold [mutex]. */
    private suspend fun peekLocked(): AudioTrack? {
        val source = playlist.currentSource.value
        if (source == null) {
            currentTrack.value = null
            return null
        }
        val file = loaded[source] ?: loader.load(source).also { loaded[source] = it }
        currentTrack.value = file
        schedulePreload()
        return file
    }

    private suspend fun syncCurrentFile() {
        mutex.withLock { currentTrack.value = playlist.currentSource.value?.let { loaded[it] } }
    }

    private fun schedulePreload() {
        preloadJob?.cancel()
        val count = preloadAhead
        if (count <= 0) return
        preloadJob = launch {
            val start = playlist.currentIndex.value ?: return@launch
            val items = playlist.items.value
            val end = min(start + count, items.lastIndex)
            for (index in start + 1..end) {
                if (!isActive) return@launch
                val source = items[index]
                val alreadyLoaded = mutex.withLock { loaded.containsKey(source) }
                if (alreadyLoaded) continue
                // pre-load failures are ignored; the track is loaded on demand when played
                runCatchingSuspend { loader.load(source) }
                    .getOrNull()
                    ?.let { file -> mutex.withLock { loaded[source] = file } }
            }
        }
    }
}
