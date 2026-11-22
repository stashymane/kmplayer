package dev.stashy.kmplayer.audio.player.internal

import java.io.InputStream
import javax.sound.sampled.AudioFormat
import kotlin.math.min
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Decodes PCM/IEEE-float WAV (RIFF) data, parsed manually so that duration and
 * frame-aligned seeking work while streaming.
 */
internal class WavDecoder(
    private val open: StreamOpener,
    initial: InputStream,
) : PcmDecoder {
    private var stream: InputStream = initial
    private var dataOffset: Long = -1
    private var dataSize: Long = 0
    private var remaining: Long = 0
    private var byteRate: Int = 0

    override val format: AudioFormat

    override val duration: Duration
        get() = if (byteRate > 0) (dataSize.toDouble() / byteRate).seconds else Duration.ZERO

    init {
        format = parseHeader(initial)
    }

    override fun read(buffer: ByteArray): Int {
        if (remaining <= 0) return -1
        val frameSize = format.frameSize
        val toRead = min(buffer.size - buffer.size % frameSize, remaining.toInt())
        var total = 0
        while (total < toRead) {
            val read = stream.read(buffer, total, toRead - total)
            if (read < 0) break
            total += read
        }
        remaining -= total
        return if (total <= 0) -1 else total
    }

    @Suppress("BlockingMethodInNonBlockingContext") // called from the engine on Dispatchers.IO
    override suspend fun seekTo(position: Duration): Duration {
        if (dataOffset < 0) return position
        val target = position.coerceAtLeast(Duration.ZERO)
        val fraction = target.inWholeMilliseconds / duration.inWholeMilliseconds.toDouble()
        var byteOffset = dataOffset + (fraction.coerceIn(0.0, 1.0) * dataSize).toLong()
        val frameSize = format.frameSize.toLong()
        byteOffset -= byteOffset % frameSize
        stream.close()
        stream = open(byteOffset)
        remaining = dataSize - (byteOffset - dataOffset)
        return ((byteOffset - dataOffset).toDouble() / byteRate).seconds
    }

    override fun close() {
        val _ = runCatching { stream.close() }
    }

    private fun parseHeader(stream: InputStream): AudioFormat {
        val riff = readFully(stream, 12)
        require(
            riff.size >= 12 && String(riff, 0, 4, Charsets.ISO_8859_1) == "RIFF" &&
                    String(riff, 8, 4, Charsets.ISO_8859_1) == "WAVE"
        ) { "Not a RIFF/WAVE file" }

        var bytesRead = 12L
        var parsedFormat: AudioFormat? = null
        while (true) {
            val chunkHeader = readFully(stream, 8)
            if (chunkHeader.size < 8) throw java.io.IOException("Truncated WAV: missing data chunk")
            bytesRead += 8
            val id = String(chunkHeader, 0, 4, Charsets.ISO_8859_1)
            val size = u32(chunkHeader, 4)
            when (id) {
                "fmt " -> {
                    val fmt = readFully(stream, min(size, 40L).toInt())
                    bytesRead += fmt.size
                    parsedFormat = parseFormat(fmt)
                    skipFully(stream, size - fmt.size)
                    bytesRead += size - fmt.size
                }

                "data" -> {
                    dataOffset = bytesRead
                    dataSize = size
                    remaining = size
                    return parsedFormat ?: throw java.io.IOException("WAV: missing fmt chunk")
                }

                else -> {
                    skipFully(stream, size + (size and 1))
                    bytesRead += size + (size and 1)
                }
            }
        }
    }

    private fun parseFormat(fmt: ByteArray): AudioFormat {
        require(fmt.size >= 16) { "Truncated WAV fmt chunk" }
        var codec = u16(fmt, 0)
        val channels = u16(fmt, 2)
        val sampleRate = u32(fmt, 4).toInt()
        byteRate = u32(fmt, 8).toInt()
        val bits = u16(fmt, 14)
        if (codec == 0xFFFE && fmt.size >= 26) {
            // WAVE_FORMAT_EXTENSIBLE: the real codec is the first 2 bytes of the SubFormat GUID
            codec = u16(fmt, 24)
        }
        require(codec == 1 || codec == 3) { "Unsupported WAV codec $codec (only PCM and IEEE float)" }
        val signed = codec == 3 || bits > 8
        return AudioFormat(sampleRate.toFloat(), bits, channels, signed, false)
    }
}
