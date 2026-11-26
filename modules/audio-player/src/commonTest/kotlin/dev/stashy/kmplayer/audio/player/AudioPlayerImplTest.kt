@file:OptIn(ExperimentalCoroutinesApi::class)

package dev.stashy.kmplayer.audio.player

import dev.stashy.kmplayer.audio.core.AudioLoader
import dev.stashy.kmplayer.audio.core.data.AudioMimeType
import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.stream.AudioStream
import dev.stashy.kmplayer.audio.core.stream.ByteArrayAudioStream
import dev.stashy.kmplayer.audio.core.track.AudioTrack
import dev.stashy.kmplayer.audio.core.track.BufferedAudioTrack
import dev.stashy.kmplayer.audio.player.config.AudioPlayerConfig
import dev.stashy.kmplayer.audio.player.internal.AudioEngine
import dev.stashy.kmplayer.audio.player.internal.AudioPlayerImpl
import dev.stashy.kmplayer.audio.player.internal.EngineState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.*
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class AudioPlayerImplTest {
    private class FakeEngine : AudioEngine {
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
                volumeState.value = value.coerceIn(0f, 1f)
            }

        var loadedFile: AudioTrack? = null
        var failOnLoad: Throwable? = null
        var released = false
        var playCalls = 0
        var stopCalls = 0

        override suspend fun load(file: AudioTrack) {
            failOnLoad?.let { throw it }
            loadedFile = file
            duration.value = file.duration ?: 10.seconds
            state.value = EngineState.Buffering
        }

        override suspend fun play() {
            playCalls++
            state.value = EngineState.Playing
        }

        override suspend fun pause() {
            state.value = EngineState.Paused
        }

        override suspend fun stop() {
            stopCalls++
            state.value = EngineState.Idle
            position.value = Duration.ZERO
        }

        override suspend fun seekTo(position: Duration) {
            this.position.value = position
        }

        /** The backing field is only mutable inside the class, so tests set state via this. */
        fun setState(value: EngineState) {
            state.value = value
        }

        /** Simulates the backend's volume being changed externally. */
        fun setBackendVolume(value: Float) {
            volumeState.value = value
        }

        override fun release() {
            released = true
        }
    }

    private class FakeQueue(private val files: List<AudioTrack>) : AudioQueue {
        private var index: Int? = if (files.isEmpty()) null else 0

        override val currentIndex: StateFlow<Int?>
            field = MutableStateFlow(index)

        override val currentTrack: StateFlow<AudioTrack?>
            field = MutableStateFlow(files.firstOrNull())

        override val hasNext: StateFlow<Boolean>
            field = MutableStateFlow(files.size > 1)

        override val size: StateFlow<Int?>
            field = MutableStateFlow(files.size)

        override suspend fun peek(): AudioTrack? = index?.let(files::getOrNull)

        override suspend fun next(): AudioTrack? {
            val next = index?.plus(1) ?: 0
            if (next !in files.indices) return null
            index = next
            currentIndex.value = next
            currentTrack.value = files[next]
            hasNext.value = next + 1 < files.size
            return files[next]
        }

        override suspend fun previous(): AudioTrack? {
            val previous = index?.minus(1) ?: return null
            if (previous < 0) return null
            index = previous
            currentIndex.value = previous
            currentTrack.value = files[previous]
            return files[previous]
        }
    }

    private fun wavFile(duration: Duration? = null) = BufferedAudioTrack(
        bytes = byteArrayOf(1, 2, 3),
        mimeType = WAV,
        duration = duration,
    )

    @Test
    fun initialStateIsIdle() = runTest {
        val player = AudioPlayerImpl(this, FakeEngine())
        assertEquals(PlayerState.Idle, player.state.value)
        assertEquals(Duration.ZERO, player.position.value)
        assertEquals(1f, player.volume)
        player.close()
    }

    @Test
    fun playTransitionsThroughBufferingToPlaying() = runTest {
        val engine = FakeEngine()
        val player = AudioPlayerImpl(this, engine)
        player.play(wavFile())
        // the engine-state collector has not run yet: play() reported Buffering, not Loading
        assertEquals(PlayerState.Buffering, player.state.value)
        advanceUntilIdle()
        assertEquals(PlayerState.Playing, player.state.value)
        assertEquals(10.seconds, player.duration.value)
        player.close()
    }

    @Test
    fun pauseAndResume() = runTest {
        val engine = FakeEngine()
        val player = AudioPlayerImpl(this, engine)
        player.play(wavFile())
        advanceUntilIdle()
        player.pause()
        advanceUntilIdle()
        assertEquals(PlayerState.Paused, player.state.value)
        player.resume()
        advanceUntilIdle()
        assertEquals(PlayerState.Playing, player.state.value)
        player.close()
    }

    @Test
    fun stopResetsToIdle() = runTest {
        val engine = FakeEngine()
        val player = AudioPlayerImpl(this, engine)
        player.play(wavFile())
        advanceUntilIdle()
        player.stop()
        advanceUntilIdle()
        assertEquals(PlayerState.Idle, player.state.value)
        assertEquals(Duration.ZERO, player.position.value)
        player.close()
    }

    @Test
    fun engineErrorAfterStopIsIgnored() = runTest {
        val engine = FakeEngine()
        val player = AudioPlayerImpl(this, engine)
        player.play(wavFile())
        advanceUntilIdle()
        player.stop()
        advanceUntilIdle()

        engine.setState(EngineState.Error(IllegalStateException("stale play request")))
        advanceUntilIdle()

        assertEquals(PlayerState.Idle, player.state.value)
        player.close()
    }

    @Test
    fun seekUpdatesPosition() = runTest {
        val engine = FakeEngine()
        val player = AudioPlayerImpl(this, engine)
        player.play(wavFile())
        advanceUntilIdle()
        player.seekTo(3.seconds)
        advanceUntilIdle()
        assertEquals(3.seconds, player.position.value)
        player.close()
    }

    @Test
    fun failedLoadReportsFailedState() = runTest {
        val engine = FakeEngine().apply { failOnLoad = IllegalStateException("boom") }
        val player = AudioPlayerImpl(this, engine)
        player.play(wavFile())
        advanceUntilIdle()
        val state = assertIs<PlayerState.Failed>(player.state.value)
        assertEquals("boom", state.cause.message)
        player.close()
    }

    @Test
    fun engineErrorStopsPlaybackAndPreventsResume() = runTest {
        val engine = FakeEngine()
        val player = AudioPlayerImpl(this, engine)
        player.play(wavFile())
        advanceUntilIdle()
        engine.setState(EngineState.Error(RuntimeException("decode failed")))
        advanceUntilIdle()
        assertIs<PlayerState.Failed>(player.state.value)
        assertEquals(2, engine.stopCalls) // initial replacement stop + failure stop

        player.resume()
        assertEquals(1, engine.playCalls)
        player.close()
    }

    @Test
    fun engineEndedMapsToCompleted() = runTest {
        val engine = FakeEngine()
        val player = AudioPlayerImpl(this, engine)
        player.play(wavFile())
        advanceUntilIdle()
        engine.setState(EngineState.Ended)
        advanceUntilIdle()
        assertEquals(PlayerState.Completed, player.state.value)
        player.close()
    }

    @Test
    fun preloadedFilePlays() = runTest {
        val engine = FakeEngine()
        val player = AudioPlayerImpl(this, engine)
        // tracks are pre-loaded with a loader, then handed to the player
        val loader = object : AudioLoader {
            override suspend fun load(source: AudioSource): AudioTrack {
                assertEquals("https://example.com/a.wav", source.url.value)
                return wavFile()
            }

            override suspend fun open(source: AudioSource, offset: Long): AudioStream =
                ByteArrayAudioStream(wavFile().bytes, offset)
        }
        val file = loader.load(AudioSource.of("https://example.com/a.wav"))
        player.play(file)
        advanceUntilIdle()
        assertEquals(PlayerState.Playing, player.state.value)
        assertEquals(AudioMimeType.WAV, engine.loadedFile?.mimeType)
        player.close()
    }

    @Test
    fun volumeIsCoercedAndWrittenToEngine() = runTest {
        val engine = FakeEngine()
        val player = AudioPlayerImpl(this, engine)
        player.volume = 2f
        assertEquals(1f, player.volume)
        assertEquals(1f, player.volumeState.value)
        assertEquals(1f, engine.volumeState.value)
        player.volume = -1f
        assertEquals(0f, player.volume)
        assertEquals(0f, engine.volumeState.value)
        player.volume = 0.5f
        assertEquals(0.5f, player.volumeState.value)
        player.close()
    }

    @Test
    fun volumeStateReflectsExternalEngineChanges() = runTest {
        val engine = FakeEngine()
        val player = AudioPlayerImpl(this, engine)
        engine.setBackendVolume(0.25f) // e.g. the backend's volume was changed externally
        assertEquals(0.25f, player.volume)
        assertEquals(0.25f, player.volumeState.value)
        player.close()
    }

    @Test
    fun closeReleasesEngine() = runTest {
        val engine = FakeEngine()
        val player = AudioPlayerImpl(this, engine)
        player.play(wavFile())
        advanceUntilIdle()
        player.close()
        advanceUntilIdle()
        assertTrue(engine.released)
        assertEquals(PlayerState.Idle, player.state.value)
    }

    @Test
    fun playFilePlaysAsSingleTrackQueue() = runTest {
        val engine = FakeEngine()
        val player = AudioPlayerImpl(this, engine)
        val file = wavFile()
        player.play(file)
        advanceUntilIdle()
        assertEquals(file, engine.loadedFile)
        assertEquals(PlayerState.Playing, player.state.value)
        val queue = assertIs<AudioQueue>(player.queue.value)
        assertEquals(1, queue.size.value)
        assertEquals(0, queue.currentIndex.value)
        player.close()
    }

    @Test
    fun playQueueAutoAdvancesOnCompleted() = runTest {
        val engine = FakeEngine()
        val player = AudioPlayerImpl(this, engine)
        val first = wavFile(1.seconds)
        val second = wavFile(2.seconds)
        val queue = FakeQueue(listOf(first, second))

        player.play(queue)
        advanceUntilIdle()
        assertEquals(first, engine.loadedFile)
        assertEquals(queue, player.queue.value)

        engine.setState(EngineState.Ended)
        advanceUntilIdle()
        assertEquals(second, engine.loadedFile) // auto-advanced
        assertEquals(PlayerState.Playing, player.state.value)
        player.close()
    }

    @Test
    fun playQueueStaysCompletedAtEnd() = runTest {
        val engine = FakeEngine()
        val player = AudioPlayerImpl(this, engine)
        val first = wavFile()
        player.play(FakeQueue(listOf(first)))
        advanceUntilIdle()

        engine.setState(EngineState.Ended)
        advanceUntilIdle()
        assertEquals(first, engine.loadedFile) // no further track
        assertEquals(PlayerState.Completed, player.state.value)
        player.close()
    }

    @Test
    fun playQueueDoesNotAdvanceOnFailure() = runTest {
        val engine = FakeEngine()
        val player = AudioPlayerImpl(this, engine)
        val first = wavFile(1.seconds)
        val second = wavFile(2.seconds)
        player.play(FakeQueue(listOf(first, second)))
        advanceUntilIdle()

        engine.setState(EngineState.Error(RuntimeException("boom")))
        advanceUntilIdle()
        assertEquals(first, engine.loadedFile)
        assertIs<PlayerState.Failed>(player.state.value)
        player.close()
    }

    @Test
    fun stopCancelsQueueAdvancement() = runTest {
        val engine = FakeEngine()
        val player = AudioPlayerImpl(this, engine)
        val first = wavFile(1.seconds)
        val second = wavFile(2.seconds)
        player.play(FakeQueue(listOf(first, second)))
        advanceUntilIdle()

        player.stop()
        engine.setState(EngineState.Ended) // stale completion after stop must not advance
        advanceUntilIdle()
        assertEquals(first, engine.loadedFile)
        assertNull(player.queue.value)
        player.close()
    }

    @Test
    fun playEmptyQueueGoesIdle() = runTest {
        val engine = FakeEngine()
        val player = AudioPlayerImpl(this, engine)
        player.play(FakeQueue(emptyList()))
        advanceUntilIdle()
        assertEquals(null, engine.loadedFile)
        assertEquals(PlayerState.Idle, player.state.value)
        player.close()
    }

    @Test
    fun exposesCreationConfig() = runTest {
        val config = AudioPlayerConfig().apply {
            buffering {
                whilePlaying = 5.seconds
                tracksAhead = 3
            }
        }
        val player = AudioPlayerImpl(this, FakeEngine(), config)
        assertSame(config, player.config)
        assertEquals(5.seconds, player.config.buffering.whilePlaying)
        assertEquals(3, player.config.buffering.tracksAhead)
        player.close()
    }

    @Test
    fun hasDefaultConfigWhenNoneGiven() = runTest {
        val player = AudioPlayerImpl(this, FakeEngine())
        assertEquals(1, player.config.buffering.tracksAhead)
        player.close()
    }
}
