@file:OptIn(ExperimentalCoroutinesApi::class)

package dev.stashy.kmplayer.audio.playlist

import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.track.AudioTrack
import dev.stashy.kmplayer.audio.player.AudioPlayer
import dev.stashy.kmplayer.audio.player.config.AudioPlayerConfig
import dev.stashy.kmplayer.audio.player.internal.AudioEngine
import dev.stashy.kmplayer.audio.player.internal.AudioPlayerImpl
import dev.stashy.kmplayer.audio.player.internal.EngineState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.*
import kotlin.time.Duration

/** [PlaylistAudioQueue] behavior: navigation loads on demand, preload-ahead windows, source-keyed cache. */
class PlaylistAudioQueueTest {
    private fun url(n: Int) = AudioSource.of("https://example.com/$n.mp3")

    private fun queueOf(
        scope: CoroutineScope,
        loader: FakeLoader,
        vararg trackNumbers: Int,
        preloadAhead: Int = 0,
    ) = PlaylistAudioQueue(
        playlist = AudioPlaylist(trackNumbers.map(::url)),
        scope = scope,
        loader = loader,
        preloadAhead = preloadAhead,
    )

    @Test
    fun constructionSelectsFirstTrackWithoutLoading() = runTest {
        val loader = FakeLoader()
        val queue = queueOf(this, loader, 1, 2, 3, preloadAhead = 2)

        assertEquals(0, queue.currentIndex.value)
        assertEquals(3, queue.size.value)
        assertTrue(queue.hasNext.value)
        assertNull(queue.currentTrack.value)
        assertTrue(loader.loaded.isEmpty()) // nothing is loaded until playback starts

        queue.peek() // playback starts: only the current track and the preload window load
        advanceUntilIdle()
        assertEquals(listOf<AudioSource>(url(1), url(2), url(3)), loader.loaded)
        queue.close()
    }

    @Test
    fun peekLoadsOnlyTheCurrentTrack() = runTest {
        val loader = FakeLoader()
        val queue = queueOf(this, loader, 1, 2, 3)

        val track = queue.peek()
        assertNotNull(track)
        assertEquals(listOf<AudioSource>(url(1)), loader.loaded) // not the whole playlist
        assertEquals(0, queue.currentIndex.value)
        assertEquals(track, queue.currentTrack.value)
        assertEquals(3, queue.size.value)
        assertTrue(queue.hasNext.value)
        queue.close()
    }

    @Test
    fun emptyPlaylistPeekReturnsNull() = runTest {
        val queue = PlaylistAudioQueue(AudioPlaylist(), this, FakeLoader())
        assertNull(queue.peek())
        assertNull(queue.currentIndex.value)
        queue.close()
    }

    @Test
    fun nextAdvancesAndLoadsOnDemand() = runTest {
        val loader = FakeLoader()
        val queue = queueOf(this, loader, 1, 2, 3)

        queue.peek()
        val second = queue.next()
        assertNotNull(second)
        assertEquals(1, queue.currentIndex.value)
        assertEquals(second, queue.currentTrack.value)
        assertEquals(listOf<AudioSource>(url(1), url(2)), loader.loaded)

        queue.next()
        assertEquals(2, queue.currentIndex.value)
        assertTrue(queue.hasNext.value.not())

        assertNull(queue.next()) // end of the queue
        assertEquals(2, queue.currentIndex.value)
        queue.close()
    }

    @Test
    fun previousGoesBackToCachedTrack() = runTest {
        val loader = FakeLoader()
        val queue = queueOf(this, loader, 1, 2, 3)

        val first = queue.peek()
        queue.next()
        val back = queue.previous()
        assertEquals(0, queue.currentIndex.value)
        assertEquals(first, back) // served from the loaded cache, not loaded again
        assertEquals(listOf<AudioSource>(url(1), url(2)), loader.loaded)
        assertNull(queue.previous()) // start of the queue
        queue.close()
    }

    @Test
    fun preloadAheadLoadsOnlyTheNextNTracks() = runTest {
        val loader = FakeLoader()
        val queue = queueOf(this, loader, 1, 2, 3, 4, 5, preloadAhead = 2)

        queue.peek()
        advanceUntilIdle()

        // current track + next 2, but not the whole playlist
        assertEquals(listOf<AudioSource>(url(1), url(2), url(3)), loader.loaded)
        queue.close()
    }

    @Test
    fun preloadedTrackIsNotLoadedAgainOnNext() = runTest {
        val loader = FakeLoader()
        val queue = queueOf(this, loader, 1, 2, 3, 4, preloadAhead = 2)

        queue.peek()
        advanceUntilIdle()
        assertEquals(listOf<AudioSource>(url(1), url(2), url(3)), loader.loaded)

        queue.next() // returns the pre-loaded url(2) without loading it again
        advanceUntilIdle()
        assertEquals(1, loader.loaded.count { it == url(2) })
        assertEquals(url(4), loader.loaded.last()) // the window shifted: url(4) is now pre-loaded
        queue.close()
    }

    @Test
    fun duplicateSourcesShareOneLoad() = runTest {
        val loader = FakeLoader()
        val queue = queueOf(this, loader, 1, 1)

        queue.peek()
        queue.next()
        assertEquals(1, loader.loaded.count { it == url(1) })
        queue.close()
    }

    @Test
    fun editingPlaylistKeepsLoadedCache() = runTest {
        val loader = FakeLoader()
        val queue = queueOf(this, loader, 1, 2, 3)

        val first = queue.peek()
        queue.playlist.move(0, 2) // the loaded source moves but stays in the playlist
        advanceUntilIdle()
        assertEquals(2, queue.currentIndex.value)
        assertEquals(first, queue.peek()) // still cached, not loaded again
        assertEquals(1, loader.loaded.count { it == url(1) })
        queue.close()
    }

    @Test
    fun removingCurrentTrackClearsCurrentFile() = runTest {
        val loader = FakeLoader()
        val queue = queueOf(this, loader, 1, 2)

        assertNotNull(queue.peek())
        queue.playlist.removeAt(0) // remove the track that is loaded as current
        advanceUntilIdle()
        assertEquals(0, queue.currentIndex.value) // now points at url(2)
        assertNull(queue.currentTrack.value)
        assertEquals(1, loader.loaded.size) // url(2) is only loaded when playback asks for it

        queue.peek()
        assertTrue(loader.loaded.contains(url(2)))
        queue.close()
    }

    @Test
    fun sourceLeavingPlaylistEvictsItsCache() = runTest {
        val loader = FakeLoader()
        val playlist = AudioPlaylist(listOf(url(1)))
        val queue = PlaylistAudioQueue(playlist, this, loader)

        queue.peek()
        playlist.removeAt(0) // url(1) leaves the playlist, dropping its cached track
        advanceUntilIdle()
        playlist.add(url(1))
        advanceUntilIdle()
        queue.peek()

        assertEquals(2, loader.loaded.count { it == url(1) })
        queue.close()
    }

    private class FakeEngine : AudioEngine {
        override val state: StateFlow<EngineState> = MutableStateFlow(EngineState.Idle)
        override val position: StateFlow<Duration> = MutableStateFlow(Duration.ZERO)
        override val duration: StateFlow<Duration?> = MutableStateFlow(null)
        override val volumeState: StateFlow<Float> = MutableStateFlow(1f)
        override var volume: Float = 1f
        override suspend fun load(file: AudioTrack) {}
        override suspend fun play() {}
        override suspend fun pause() {}
        override suspend fun stop() {}
        override suspend fun seekTo(position: Duration) {}
        override fun release() {}
    }

    private fun playerWithTracksAhead(scope: CoroutineScope, tracksAhead: Int): AudioPlayer {
        val config = AudioPlayerConfig().apply { buffering { this.tracksAhead = tracksAhead } }
        return AudioPlayerImpl(scope, FakeEngine(), config)
    }

    @Test
    fun asQueueUsesPlayerConfiguredTracksAhead() = runTest {
        val loader = FakeLoader()
        val player = playerWithTracksAhead(this, tracksAhead = 2)
        val queue = AudioPlaylist(listOf(url(1), url(2), url(3), url(4))).asQueue(player, loader)

        queue.peek()
        advanceUntilIdle()
        assertEquals(listOf(url(1), url(2), url(3)), loader.loaded)
        player.close()
    }
}
