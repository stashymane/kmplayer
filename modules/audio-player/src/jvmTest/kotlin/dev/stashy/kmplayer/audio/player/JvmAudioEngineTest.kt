package dev.stashy.kmplayer.audio.player

import dev.stashy.kmplayer.audio.core.data.AudioMimeType
import dev.stashy.kmplayer.audio.core.data.AudioSegment
import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.stream.ByteArrayAudioStream
import dev.stashy.kmplayer.audio.core.track.BufferedAudioTrack
import dev.stashy.kmplayer.audio.core.track.SegmentedAudioTrack
import dev.stashy.kmplayer.audio.core.track.StreamingAudioTrack
import dev.stashy.kmplayer.audio.player.config.AudioPlayerConfig
import dev.stashy.kmplayer.audio.player.internal.EngineState
import dev.stashy.kmplayer.audio.player.internal.JvmAudioEngine
import dev.stashy.kmplayer.audio.player.internal.LINE_BUFFER_BYTES
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.FloatControl
import javax.sound.sampled.SourceDataLine
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Runs the JVM engine fully virtually: a [FakeSourceDataLine] consumes the decoded PCM
 * in memory, so no audio device is needed and the written bytes can be asserted on.
 */
class JvmAudioEngineTest {
    private fun engineWith(
        line: SourceDataLine,
        config: AudioPlayerConfig = AudioPlayerConfig(),
    ): JvmAudioEngine = JvmAudioEngine(
        config = config,
        lineFactory = { format: AudioFormat, bufferSize: Int ->
            line.open(format, bufferSize)
            line
        }
    )

    private fun bufferSizeCapturingEngine(config: AudioPlayerConfig): Pair<JvmAudioEngine, () -> Int> {
        var captured = -1
        val engine = JvmAudioEngine(
            config = config,
            lineFactory = { format: AudioFormat, bufferSize: Int ->
                captured = bufferSize
                FakeSourceDataLine().apply { open(format, bufferSize) }
            },
        )
        return engine to { captured }
    }

    private fun wavFile(durationMs: Int = 200, sampleRate: Int = 8000) =
        BufferedAudioTrack(synthesizeWav(sampleRate = sampleRate, durationMs = durationMs))

    private suspend fun awaitState(
        engine: JvmAudioEngine,
        timeoutMs: Long = 10_000,
        predicate: (EngineState) -> Boolean
    ) {
        withTimeout(timeoutMs.milliseconds) {
            while (!predicate(engine.state.value)) delay(10.milliseconds)
        }
    }

    @Test
    fun loadDetectsWavAndReportsDuration() = runBlocking {
        val engine = engineWith(FakeSourceDataLine())
        engine.load(wavFile(durationMs = 200))
        assertEquals(200.milliseconds, engine.duration.value)
        assertEquals(EngineState.Buffering, engine.state.value)
        engine.release()
    }

    @Test
    fun loadRejectsUnsupportedFormat() = runBlocking {
        val engine = engineWith(FakeSourceDataLine())
        try {
            engine.load(BufferedAudioTrack(ByteArray(64) { it.toByte() }, UNKNOWN))
            fail("expected UnsupportedAudioFormatException")
        } catch (_: UnsupportedAudioFormatException) {
            // expected
        } finally {
            engine.release()
        }
    }

    @Test
    fun playbackWritesExactPcmAndCompletes() = runBlocking {
        val line = FakeSourceDataLine()
        val engine = engineWith(line)
        val wav = synthesizeWav(sampleRate = 8000, durationMs = 200)
        engine.load(BufferedAudioTrack(wav))
        engine.play()

        awaitState(engine) { it == EngineState.Ended }
        assertEquals(EngineState.Ended, engine.state.value)
        // the exact PCM data chunk of the WAV was written to the line
        assertEquals((wav.size - 44).toLong(), line.totalWritten)
        assertEquals(wav.copyOfRange(44, wav.size).toList(), line.written.toByteArray().toList())
        assertEquals(200.milliseconds, engine.position.value)
        engine.release()
    }

    @Test
    fun pauseBlocksPlaybackAndResumeContinues() = runBlocking {
        val line = FakeSourceDataLine()
        val engine = engineWith(line)
        engine.load(wavFile(durationMs = 2000))
        engine.play()

        // wait until some PCM has been written
        withTimeout(5.seconds) { while (line.totalWritten == 0L) delay(10.milliseconds) }
        engine.pause()
        assertEquals(EngineState.Paused, engine.state.value)
        delay(50.milliseconds) // let any in-flight write slice settle
        val writtenAtPause = line.totalWritten
        val positionAtPause = engine.position.value
        delay(300.milliseconds)
        assertEquals(writtenAtPause, line.totalWritten) // no audio is written while paused
        assertEquals(positionAtPause, engine.position.value) // position must not race to the end

        engine.play() // resume
        awaitState(engine) { it == EngineState.Ended }
        assertEquals(32_000L, line.totalWritten) // 2s * 8000 Hz * 2 bytes
        engine.release()
    }

    @Test
    fun seekSkipsPcmAndUpdatesPosition() = runBlocking {
        val line = FakeSourceDataLine()
        val engine = engineWith(line)
        engine.load(wavFile(durationMs = 200))
        engine.seekTo(100.milliseconds)
        assertEquals(100.milliseconds, engine.position.value)

        engine.play()
        awaitState(engine) { it == EngineState.Ended }
        // only the second half of the data chunk was written
        assertEquals(1_600L, line.totalWritten)
        engine.release()
    }

    @Test
    fun mp3SeekRestartsPlaybackWithoutCorruptingTheDecoder() = runBlocking {
        val line = FakeSourceDataLine()
        val engine = engineWith(line)
        val bytes = javaClass.getResourceAsStream("/sample.mp3")!!.use { it.readBytes() }
        engine.load(BufferedAudioTrack(bytes))
        engine.play()

        withTimeout(5.seconds) { while (line.totalWritten == 0L) delay(10.milliseconds) }
        val writtenBeforeSeek = line.totalWritten
        engine.seekTo(1_000.milliseconds)

        awaitState(engine) { it == EngineState.Ended }
        assertEquals(EngineState.Ended, engine.state.value)
        assertTrue(line.totalWritten > writtenBeforeSeek)
        engine.release()
    }

    @Test
    fun segmentedMp3SeekUsesByteRateWithoutContentLength() = runBlocking {
        val engine = engineWith(FakeSourceDataLine())
        val bytes = javaClass.getResourceAsStream("/sample.mp3")!!.use { it.readBytes() }
        val midpoint = bytes.size / 2
        val parts = listOf(bytes.copyOfRange(0, midpoint), bytes.copyOfRange(midpoint, bytes.size))
        val opened = mutableListOf<Int>()
        val track = SegmentedAudioTrack(
            mimeType = AudioMimeType.MP3,
            duration = 2.seconds,
            segments = parts.indices.map { AudioSegment(AudioSource.Url("segment-$it.mp3"), 1.seconds) },
            byteRate = bytes.size / 2.0,
            openSegment = { index ->
                opened += index
                ByteArrayAudioStream(parts[index])
            },
        )
        engine.load(track)

        engine.seekTo(1_500.milliseconds)

        assertEquals(1, opened.last())
        assertTrue(engine.position.value > 1.seconds)
        engine.release()
    }

    @Test
    fun lineBufferHasAFixedSize() = runBlocking {
        val config = AudioPlayerConfig().apply {
            buffering {
                whilePlaying = 2.seconds
                whilePaused = 3.seconds
            }
        }
        val (engine, captured) = bufferSizeCapturingEngine(config)
        engine.load(wavFile(durationMs = 200, sampleRate = 8000))
        assertEquals(LINE_BUFFER_BYTES, captured())
        engine.release()
    }

    @Test
    fun stopResetsToIdle() = runBlocking {
        val engine = engineWith(FakeSourceDataLine())
        engine.load(wavFile(durationMs = 200))
        engine.play()
        engine.stop()
        assertEquals(EngineState.Idle, engine.state.value)
        assertEquals(0.milliseconds, engine.position.value)
        engine.release()
    }

    /**
     * Regression: stop() must reset the position even when a write was in flight — a stale
     * writer woken by line.stop() used to overwrite the reset position with its byte count.
     */
    @Test
    fun stopResetsPositionDespiteInFlightWrite() = runBlocking {
        val line = FakeSourceDataLine()
        val engine = engineWith(line)
        engine.load(wavFile(durationMs = 2000))
        engine.play()
        // the engine's position advances per completed write() chunk, not per line byte
        withTimeout(5.seconds) { while (engine.position.value <= 0.milliseconds) delay(10.milliseconds) }
        assertTrue(engine.position.value > 0.milliseconds)

        engine.stop()
        assertEquals(EngineState.Idle, engine.state.value)
        // give the stale in-flight writer a chance to clobber the reset position
        delay(200.milliseconds)
        assertEquals(0.milliseconds, engine.position.value)
        engine.release()
    }

    /**
     * Fast scratching emits overlapping seeks; none may leave playback stopped or the track reset.
     * Regression: joining the writer before stopping the line could stall a seek until the UI gave
     * up, which looked like playback stopping at 0:00.
     */
    @Test
    fun concurrentSeeksDoNotStopPlayback() = runBlocking {
        val line = FakeSourceDataLine()
        val engine = engineWith(line)
        val wav = synthesizeWav(sampleRate = 8000, durationMs = 2000)
        engine.load(BufferedAudioTrack(wav))
        engine.play()
        withTimeout(5.seconds) { while (line.totalWritten == 0L) delay(10.milliseconds) }

        coroutineScope {
            repeat(40) { i ->
                launch { engine.seekTo(((i * 137) % 2000).milliseconds) }
            }
        }

        val state = engine.state.value
        assertTrue(
            state == EngineState.Playing || state == EngineState.Paused,
            "playback stopped after concurrent seeks: $state",
        )
        assertTrue(engine.position.value > 0.milliseconds, "position was reset: ${engine.position.value}")
        engine.release()
    }

    /**
     * Regression: rapid back-and-forth seeks byte-estimate into the middle of frames; resync must
     * survive the false syncs found there instead of failing playback ("Push back buffer is full").
     */
    @Test
    fun rapidBackAndForthSeeksDoNotFailPlayback() = runBlocking {
        val line = FakeSourceDataLine()
        val engine = engineWith(line)
        val bytes = javaClass.getResourceAsStream("/sample.mp3")!!.use { it.readBytes() }
        engine.load(BufferedAudioTrack(bytes))
        engine.play()
        withTimeout(5.seconds) { while (line.totalWritten == 0L) delay(10.milliseconds) }

        repeat(30) { i ->
            val target = if (i % 2 == 0) ((i * 173) % 4000) else (4000 - (i * 211) % 3800)
            engine.seekTo(target.milliseconds)
            val state = engine.state.value
            assertTrue(
                state == EngineState.Playing || state == EngineState.Paused,
                "seek $i to ${target}ms failed playback: $state",
            )
        }
        assertTrue(engine.position.value > 0.milliseconds, "position was reset: ${engine.position.value}")
        engine.release()
    }

    @Test
    fun volumeViaGainControlWhenSupported() = runBlocking {
        val line = FakeSourceDataLine(withGainControl = true)
        val engine = engineWith(line)
        engine.load(wavFile(durationMs = 50))
        engine.volume = 0.5f

        val control = line.getControl(FloatControl.Type.MASTER_GAIN) as FloatControl
        val expectedDb = (20.0 * kotlin.math.log10(0.5)).toFloat()
        assertEquals(expectedDb, control.value, 0.01f)
        assertEquals(0.5f, engine.volumeState.value)

        engine.play()
        awaitState(engine) { it == EngineState.Ended }
        // hardware gain path: PCM written unscaled (sine amplitude ~0.5 * Short.MAX_VALUE)
        assertTrue(maxAbsSample(line.written.toByteArray()) > 15_000)
        engine.release()
    }

    @Test
    fun volumeViaSoftwareGainWhenNoControl() = runBlocking {
        val line = FakeSourceDataLine(withGainControl = false)
        val engine = engineWith(line)
        engine.load(wavFile(durationMs = 50))
        engine.volume = 0.5f
        engine.play()
        awaitState(engine) { it == EngineState.Ended }

        // software gain path: samples scaled by 0.5
        val max = maxAbsSample(line.written.toByteArray())
        assertTrue(max in 7_000..9_500, "expected ~half amplitude, got $max")
        engine.release()
    }

    @Test
    fun streamingFileIsReadThroughOpenStream() = runBlocking {
        val line = FakeSourceDataLine()
        val engine = engineWith(line)
        val wav = synthesizeWav(sampleRate = 8000, durationMs = 100)
        val file = StreamingAudioTrack(
            mimeType = WAV,
            contentLength = wav.size.toLong(),
            supportsRanges = true,
            openStream = { offset -> ByteArrayAudioStream(wav, offset) },
        )
        engine.load(file)
        engine.play()
        awaitState(engine) { it == EngineState.Ended }
        assertEquals((wav.size - 44).toLong(), line.totalWritten)
        engine.release()
    }

    @Test
    fun seekNearTheEndKeepsPlaying() = runBlocking {
        val line = FakeSourceDataLine()
        val engine = engineWith(line)
        val wav = synthesizeWav(sampleRate = 8000, durationMs = 200)
        engine.load(BufferedAudioTrack(wav))
        engine.play()
        withTimeout(5.seconds) { while (line.totalWritten == 0L) delay(10.milliseconds) }

        // seek to just before the end, where a writer reaching EOF races the seek
        engine.seekTo(190.milliseconds)
        assertEquals(EngineState.Playing, engine.state.value)
        // and the restarted writer must still reach the end on its own
        awaitState(engine) { it == EngineState.Ended }
        engine.release()
    }

    @Test
    fun repeatedSeeksDuringPlaybackKeepPlaying() = runBlocking {
        val line = FakeSourceDataLine()
        val engine = engineWith(line)
        engine.load(wavFile(durationMs = 2000))
        engine.play()
        withTimeout(5.seconds) { while (line.totalWritten == 0L) delay(10.milliseconds) }

        repeat(10) { i ->
            engine.seekTo(((i * 150) % 2000).milliseconds)
            // a seek never ends playback; it may only be Playing or Paused
            assertTrue(
                engine.state.value == EngineState.Playing || engine.state.value == EngineState.Paused,
                "state after seek $i: ${engine.state.value}",
            )
        }
        engine.release()
    }

    private fun maxAbsSample(pcm: ByteArray): Int {
        var max = 0
        var i = 0
        while (i + 1 < pcm.size) {
            val sample = (pcm[i].toInt() and 0xFF) or (pcm[i + 1].toInt() shl 8)
            max = maxOf(max, abs(sample.toShort().toInt()))
            i += 2
        }
        return max
    }
}
