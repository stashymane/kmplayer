package dev.stashy.kmplayer.audio.player.internal

import dev.stashy.kmplayer.audio.core.data.AudioMimeType
import dev.stashy.kmplayer.audio.core.data.peekMimeType
import dev.stashy.kmplayer.audio.core.stream.BufferingAudioStream
import dev.stashy.kmplayer.audio.core.stream.bufferedStream
import dev.stashy.kmplayer.audio.core.track.AudioTrack
import dev.stashy.kmplayer.audio.core.track.BufferedAudioTrack
import dev.stashy.kmplayer.audio.core.track.SegmentedAudioTrack
import dev.stashy.kmplayer.audio.core.track.StreamingAudioTrack
import dev.stashy.kmplayer.audio.player.UnsupportedAudioFormatException
import dev.stashy.kmplayer.audio.player.config.AudioPlayerConfig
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
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** How often the writer checks a paused line before continuing. */
private val WRITER_PAUSE_POLL = 5.milliseconds

/** Size of the sound line buffer; the buffered-ahead amount is managed by the [BufferingAudioStream]. */
internal const val LINE_BUFFER_BYTES = 512 * 1024

/**
 * @param lineFactory creates and opens a [SourceDataLine] for [AudioFormat] with the given buffer size.
 */
internal class JvmAudioEngine(
    private val config: AudioPlayerConfig = AudioPlayerConfig(),
    private val lineFactory: (AudioFormat, Int) -> SourceDataLine = { format, bufferSize ->
        AudioSystem.getSourceDataLine(format).apply { open(format, bufferSize) }
    },
) : AudioEngine {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val mutex = Mutex()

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
            line?.let { applyGain(it, coerced) }
        }

    private var decoder: PcmDecoder? = null
    private var line: SourceDataLine? = null
    private var writerJob: Job? = null
    private var bufferingStream: BufferingAudioStream? = null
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
            line?.stop()
            line?.flush()
            stopWriterAndJoin()
            releaseLocked()
            val open: StreamOpener = when (file) {
                is BufferedAudioTrack -> { offset ->
                    val from = offset.coerceIn(0L, file.bytes.size.toLong()).toInt()
                    ByteArrayInputStream(file.bytes, from, file.bytes.size - from)
                }

                is StreamingAudioTrack -> {
                    val stream = file.bufferedStream(
                        scope,
                        prefetch = config.buffering.whilePlaying,
                    )
                    bufferingStream = stream
                    { offset ->
                        stream.seekTo(offset)
                        stream.asNonClosingInputStream()
                    }
                }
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

            val newLine = lineFactory(newDecoder.format, LINE_BUFFER_BYTES)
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

    override suspend fun play() = mutex.withLock {
        val currentLine = line ?: return@withLock
        val writerActive = writerJob?.isActive == true
        paused = false
        bufferingStream?.prefetchAhead = config.buffering.whilePlaying
        currentLine.start()
        if (!writerActive) startWriterLocked()
        state.value = EngineState.Playing
    }

    override suspend fun pause() = mutex.withLock {
        paused = true
        bufferingStream?.prefetchAhead = config.buffering.whilePaused
        line?.stop()
        if (decoder != null) state.value = EngineState.Paused
    }

    override suspend fun stop() = mutex.withLock {
        generation++
        line?.stop()
        line?.flush()
        stopWriterAndJoin()
        paused = false
        bufferingStream?.prefetchAhead = config.buffering.whilePlaying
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
        generation++
        releaseLocked()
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
                        if (generation == currentGeneration) {
                            bytesWritten += written
                            position.value = bytesToDuration(bytesWritten, format)
                        }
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
        bufferingStream?.close()
        line = null
        decoder = null
        bufferingStream = null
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

internal actual fun createAudioEngine(config: AudioPlayerConfig): AudioEngine = JvmAudioEngine(config = config)
