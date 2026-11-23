package dev.stashy.kmplayer.audio.player.internal

import dev.stashy.kmplayer.audio.core.data.AudioMimeType
import dev.stashy.kmplayer.audio.core.data.peekMimeType
import dev.stashy.kmplayer.audio.core.track.AudioTrack
import dev.stashy.kmplayer.audio.core.track.BufferedAudioTrack
import dev.stashy.kmplayer.audio.core.track.SegmentedAudioTrack
import dev.stashy.kmplayer.audio.core.track.StreamingAudioTrack
import dev.stashy.kmplayer.audio.player.UnsupportedAudioFormatException
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.ByteArrayInputStream
import java.io.PushbackInputStream
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.FloatControl
import javax.sound.sampled.SourceDataLine
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.log10
import kotlin.math.min
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** How often the writer checks a paused line before continuing. */
private val WRITER_PAUSE_POLL = 5.milliseconds

/**
 * @param lineFactory creates and opens a [SourceDataLine] for [AudioFormat] with the given buffer size.
 */
internal class JvmAudioEngine(
    private val lineFactory: (AudioFormat, Int) -> SourceDataLine = { format, bufferSize ->
        AudioSystem.getSourceDataLine(format).apply { open(format, bufferSize) }
    },
) : AudioEngine {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val mutex = Mutex()
    private val sync = Any()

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
            val coerced = value.coerceIn(0f, 1f)
            volumeState.value = coerced
            synchronized(sync) { line?.let { applyGain(it, coerced) } }
        }

    private var decoder: PcmDecoder? = null
    private var line: SourceDataLine? = null
    private var writerJob: Job? = null
    private var softwareGain = false
    private var bytesWritten = 0L

    /** Bumped whenever the writer is (re)started or playback intent changes, so a stale writer cannot report [EngineState.Ended]. */
    @Volatile
    private var generation = 0L

    /**
     * Pauses the writer explicitly: [SourceDataLine.isRunning] is unreliable for this (a line
     * with no queued data reports false even while playing).
     */
    @Volatile
    private var paused = false

    override suspend fun load(file: AudioTrack) = mutex.withLock {
        withContext(Dispatchers.IO) {
            stopWriterAndJoin()
            releaseLocked()
            val open: StreamOpener = when (file) {
                is BufferedAudioTrack -> { offset ->
                    val from = offset.coerceIn(0L, file.bytes.size.toLong()).toInt()
                    ByteArrayInputStream(file.bytes, from, file.bytes.size - from)
                }

                is StreamingAudioTrack -> { offset -> file.openStream(offset).asInputStream() }
            }

            val probe = PushbackInputStream(open(0L), 16)
            val magic = ByteArray(12)
            var sniffed = 0
            while (sniffed < magic.size) {
                val read = probe.read(magic, sniffed, magic.size - sniffed)
                if (read < 0) break
                sniffed += read
            }
            if (sniffed > 0) probe.unread(magic, 0, sniffed)
            val detected = if (sniffed > 0) magic.copyOf(sniffed).peekMimeType() else AudioMimeType.UNKNOWN
            val mime = if (detected != UNKNOWN) detected else file.mimeType

            val ranges = (file as? StreamingAudioTrack)?.supportsRanges == true
            val newDecoder = when (mime) {
                WAV -> WavDecoder(open, probe)
                MP3 -> Mp3Decoder(
                    open = open,
                    initial = probe,
                    contentLength = file.contentLength,
                    supportsRanges = ranges,
                    declaredDuration = file.duration,
                    byteRate = (file as? SegmentedAudioTrack)?.byteRate,
                )

                else -> throw UnsupportedAudioFormatException(mime)
            }

            val bufferBytes = min(
                (newDecoder.format.frameRate * newDecoder.format.frameSize / 5).toInt(),
                1 shl 20,
            ).coerceAtLeast(4096)
            val newLine = lineFactory(newDecoder.format, bufferBytes)
            applyGain(newLine, volume)

            decoder = newDecoder
            line = newLine
            bytesWritten = 0L
            paused = false
            position.value = Duration.ZERO
            duration.value = newDecoder.duration ?: file.duration
            state.value = EngineState.Buffering
        }
    }

    override fun play() {
        synchronized(sync) {
            val currentLine = line ?: return
            val writerActive = writerJob?.isActive == true
            paused = false
            currentLine.start()
            // a paused writer is still active and just waits on [paused]; only start a new one
            // when there is none (e.g. right after load()) — otherwise nothing is ever written
            if (!writerActive) startWriterLocked()
            state.value = EngineState.Playing
        }
    }

    override fun pause() = synchronized(sync) {
        paused = true
        line?.stop()
        if (decoder != null) state.value = EngineState.Paused
    }

    override fun stop() = synchronized(sync) {
        // keep the reference so the next load can join it before replacing the decoder
        generation++
        // unblock any in-flight write() before cancelling, so the writer can observe cancellation
        line?.stop()
        line?.flush()
        writerJob?.cancel()
        paused = false
        bytesWritten = 0L
        position.value = Duration.ZERO
        state.value = EngineState.Idle
    }

    override suspend fun seekTo(position: Duration) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val currentDecoder = decoder ?: return@withContext
            val currentLine = line ?: return@withContext
            val shouldPlay = !paused
            currentLine.stop()
            currentLine.flush()
            stopWriterAndJoin()
            val actual = currentDecoder.seekTo(position)
            bytesWritten = durationToBytes(actual, currentDecoder.format)
            this@JvmAudioEngine.position.value = actual
            if (shouldPlay) {
                paused = false
                currentLine.start()
                startWriterLocked()
                state.value = EngineState.Playing
            } else {
                state.value = EngineState.Paused
            }
        }
    }

    override fun release() {
        synchronized(sync) { releaseLocked() }
        scope.cancel()
    }

    /**
     * Cancels the writer and waits for it to finish, so it is safe to reset the decoder
     * (JLayer is not thread-safe).
     */
    private suspend fun stopWriterAndJoin() {
        val writer = writerJob ?: return
        generation++
        writer.cancel()
        writer.join()
        writerJob = null
    }

    private fun startWriterLocked() {
        writerJob?.cancel()
        val currentDecoder = decoder ?: return
        val currentLine = line ?: return
        val format = currentDecoder.format
        val currentGeneration = ++generation
        writerJob = scope.launch {
            val buffer = ByteArray(16 * 1024)
            var pending: ByteArray? = null
            var pendingOffset = 0
            try {
                while (true) {
                    ensureActive() // the loop body is blocking, so check cancellation explicitly
                    // A stopped line lets write() return early instead of blocking, so do not
                    // decode or advance while paused — wait for playback to resume.
                    if (paused) {
                        delay(WRITER_PAUSE_POLL)
                        continue
                    }
                    if (pending == null) {
                        val read = currentDecoder.read(buffer)
                        if (read < 0) break
                        if (read <= 0) continue
                        val data = if (read == buffer.size) buffer else buffer.copyOf(read)
                        if (softwareGain && volume < 1f) applySoftwareGain(data, read, format)
                        pending = data
                        pendingOffset = 0
                    }
                    val data = pending
                    val written = currentLine.write(data, pendingOffset, data.size - pendingOffset)
                    if (written > 0) {
                        pendingOffset += written
                        bytesWritten += written
                        position.value = bytesToDuration(bytesWritten, format)
                    }
                    if (pendingOffset >= data.size) {
                        pending = null
                        pendingOffset = 0
                    } else if (written <= 0) {
                        // paused or closing mid-write; the next iteration waits on [paused]
                        delay(WRITER_PAUSE_POLL)
                    }
                }
                currentLine.drain()
                if (generation == currentGeneration) state.value = EngineState.Ended
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (generation == currentGeneration) state.value = EngineState.Error(e)
            }
        }
    }

    private fun releaseLocked() {
        writerJob?.cancel()
        writerJob = null
        val _ = runCatching { line?.close() }
        val _ = runCatching { decoder?.close() }
        line = null
        decoder = null
        state.value = EngineState.Idle
    }

    private fun applyGain(targetLine: SourceDataLine, value: Float) {
        val control = targetLine.controls
            .filterIsInstance<FloatControl>()
            .firstOrNull { it.type == FloatControl.Type.MASTER_GAIN }
        softwareGain = control == null
        if (control != null) {
            val db = if (value <= 0.001f) control.minimum else (20.0 * log10(value.toDouble())).toFloat()
            control.value = db.coerceIn(control.minimum, control.maximum)
        }
    }

    private fun applySoftwareGain(buffer: ByteArray, length: Int, format: AudioFormat) {
        if (format.sampleSizeInBits != 16) return
        for (i in 0 until length / 2) {
            val sample = (buffer[2 * i].toInt() and 0xFF) or (buffer[2 * i + 1].toInt() shl 8)
            val scaled = (sample * volume).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            buffer[2 * i] = scaled.toByte()
            buffer[2 * i + 1] = (scaled shr 8).toByte()
        }
    }

    private fun bytesToDuration(bytes: Long, format: AudioFormat): Duration =
        (bytes.toDouble() / (format.frameSize * format.frameRate)).seconds

    private fun durationToBytes(duration: Duration, format: AudioFormat): Long =
        (duration.inWholeMilliseconds * format.frameSize * format.frameRate / 1000).toLong()
}

internal actual fun createAudioEngine(): AudioEngine = JvmAudioEngine()
