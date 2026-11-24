package dev.stashy.kmplayer.audio.player.internal

import javazoom.jl.decoder.*
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.io.InputStream
import java.io.PushbackInputStream
import javax.sound.sampled.AudioFormat
import kotlin.math.min
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Decodes MP3 via JLayer.
 * Seeking is approximate: the stream is re-opened at a byte offset estimated from the bitrate,
 * then re-synchronized to the next frame header.
 */
internal class Mp3Decoder(
    private val open: StreamOpener,
    initial: InputStream,
    private val contentLength: Long?,
    private val supportsRanges: Boolean,
    declaredDuration: Duration? = null,
    private val byteRate: Double? = null,
) : PcmDecoder {
    private var decoder = Decoder()
    private lateinit var bitstream: Bitstream
    private var pending = ByteArray(0)
    private var source: CountingInputStream? = null
    private var streamBase = 0L
    private var expectedFormat: FrameHeader? = null

    override val format: AudioFormat

    override var duration: Duration? = declaredDuration
        private set

    init {
        val probe = PushbackInputStream(initial, 4)
        val firstBytes = ByteArray(4)
        val sniffed = readUpTo(probe, firstBytes, 0, firstBytes.size)
        if (sniffed > 0) {
            expectedFormat = if (sniffed == firstBytes.size) parseHeader(firstBytes) else null
            probe.unread(firstBytes, 0, sniffed)
        }
        reopen(probe, 0L)
        val header = readFrameOrNull() ?: throw IOException("No MP3 frames found")
        format = AudioFormat(
            header.frequency().toFloat(),
            16,
            if (header.mode() == 3) 1 else 2,
            true,
            false,
        )
        pending = decodeFrame(header)
        val bitrate = header.bitrate()
        if (contentLength != null && bitrate > 0) {
            duration = (contentLength * 8.0 / bitrate).seconds
        }
    }

    override fun read(buffer: ByteArray): Int {
        var written = 0
        while (written < buffer.size) {
            if (pending.isEmpty()) {
                pending = nextFrame() ?: break
            }
            val count = min(pending.size, buffer.size - written)
            pending.copyInto(buffer, written, 0, count)
            pending = if (count == pending.size) ByteArray(0) else pending.copyOfRange(count, pending.size)
            written += count
        }
        return if (written <= 0) -1 else written
    }

    override suspend fun seekTo(position: Duration): Duration {
        val total = duration
        val length = contentLength
        val rate = byteRate ?: if (total != null && length != null && total > Duration.ZERO) {
            length / (total.inWholeMilliseconds / 1000.0)
        } else {
            null
        }
        val start: Long = if (total != null && total > Duration.ZERO && rate != null && rate > 0) {
            val targetMillis = position.inWholeMilliseconds.coerceIn(0, total.inWholeMilliseconds)
            (targetMillis / 1000.0 * rate).toLong() - 4096
        } else {
            0L
        }.coerceAtLeast(0L)

        val _ = runCatching { bitstream.close() }
        val raw = when {
            start <= 0L -> open(0L)
            supportsRanges -> open(start)
            else -> open(0L).also { skipFully(it, start) }
        }
        reopen(raw, start)

        return if (rate != null && rate > 0) {
            (start / rate).seconds
        } else {
            position
        }
    }

    override fun close() {
        val _ = runCatching { bitstream.close() }
    }

    /**
     * Reads and decodes the next frame.
     */
    private fun nextFrame(): ByteArray? {
        var failures = 0
        while (true) {
            val header = try {
                readFrameOrNull()
            } catch (_: Exception) {
                if (++failures > MAX_FRAME_FAILURES || !resyncFromCurrentPosition()) return null
                continue
            } ?: return null
            try {
                return decodeFrame(header)
            } catch (_: Exception) {
                if (++failures > MAX_FRAME_FAILURES || !resyncFromCurrentPosition()) return null
            }
        }
    }

    private fun readFrameOrNull(): Header? = try {
        bitstream.readFrame()
    } catch (e: BitstreamException) {
        if (e.errorCode == BitstreamErrors.STREAM_EOF) null else throw e
    }

    private fun decodeFrame(header: Header): ByteArray {
        val samples = decoder.decodeFrame(header, bitstream) as SampleBuffer
        bitstream.closeFrame()
        val buffer = samples.buffer
        val length = samples.bufferLength
        val pcm = ByteArray(length * 2)
        for (i in 0 until length) {
            pcm[2 * i] = buffer[i].toByte()
            pcm[2 * i + 1] = (buffer[i].toInt() shr 8).toByte()
        }
        return pcm
    }

    /** Re-opens the stream at [offset] and resyncs, replacing the current bitstream. */
    private fun reopen(raw: InputStream, offset: Long) {
        val counting = CountingInputStream(raw)
        source = counting
        streamBase = offset
        bitstream = Bitstream(if (offset > 0) resync(counting) else counting)
        decoder = Decoder()
        pending = ByteArray(0)
    }

    private fun resyncFromCurrentPosition(): Boolean {
        val counting = source ?: return false
        val offset = (streamBase + counting.count - MAX_BUFFERED_BYTES).coerceAtLeast(streamBase)
        val _ = runCatching { bitstream.close() }
        return try {
            reopen(runBlocking { open(offset) }, offset)
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Skips bytes until a frame header matching the stream's real format is found, leaving the
     * frame unread. A candidate is accepted only if the whole frame is readable and followed by
     * another frame of the same format (or EOF), which rejects false syncs inside frame data
     * (a common cause of decoder crashes after a byte-estimated seek).
     */
    private fun resync(stream: InputStream): InputStream {
        val pushback = PushbackInputStream(stream, MAX_FRAME_SIZE + 8)
        val header = ByteArray(4)
        while (true) {
            val first = pushback.read()
            if (first < 0) return pushback
            if (first != 0xFF) continue

            header[0] = first.toByte()
            if (readUpTo(pushback, header, 1, header.size) < header.size - 1) return pushback
            val candidate = parseHeader(header)
            if (candidate == null || candidate.frameLength <= header.size || candidate.frameLength > MAX_FRAME_SIZE ||
                (expectedFormat != null && !candidate.sameFormat(expectedFormat!!))
            ) {
                // false sync: continue scanning from the byte after 0xFF
                pushback.unread(header, 1, header.size - 1)
                continue
            }

            val frame = ByteArray(candidate.frameLength)
            header.copyInto(frame, 0, 0, header.size)
            val frameRead = readUpTo(pushback, frame, header.size, candidate.frameLength)
            val nextHeader = ByteArray(4)
            val nextRead = readUpTo(pushback, nextHeader, 0, nextHeader.size)

            val complete = frameRead == candidate.frameLength - header.size
            val next = if (nextRead == nextHeader.size) parseHeader(nextHeader) else null
            if (complete && (next == null || next.sameFormat(candidate))) {
                if (nextRead > 0) pushback.unread(nextHeader, 0, nextRead)
                pushback.unread(frame, 0, candidate.frameLength)
                return pushback
            }

            // false candidate: resume scanning right after its initial 0xFF
            if (nextRead > 0) pushback.unread(nextHeader, 0, nextRead)
            pushback.unread(frame, 1, header.size - 1 + frameRead)
        }
    }

    private fun readUpTo(stream: InputStream, buffer: ByteArray, offset: Int, end: Int): Int {
        var read = 0
        while (offset + read < end) {
            val count = stream.read(buffer, offset + read, end - offset - read)
            if (count < 0) break
            read += count
        }
        return read
    }

    /** A parsed MPEG audio frame header. */
    private class FrameHeader(
        val version: Int, // 0 = MPEG 2.5, 2 = MPEG 2, 3 = MPEG 1
        val layer: Int, // 1 = III, 2 = II, 3 = I
        val sampleRateIndex: Int,
        val frameLength: Int,
    ) {
        fun sameFormat(other: FrameHeader): Boolean =
            version == other.version && layer == other.layer && sampleRateIndex == other.sampleRateIndex
    }

    /** Parses a 4-byte MPEG audio frame header, or null if it is not a valid sync. */
    private fun parseHeader(header: ByteArray): FrameHeader? {
        if ((header[0].toInt() and 0xFF) != 0xFF || (header[1].toInt() and 0xE0) != 0xE0) return null
        val b1 = header[1].toInt() and 0xFF
        val b2 = header[2].toInt() and 0xFF
        val version = (b1 shr 3) and 0x03
        val layer = (b1 shr 1) and 0x03
        val bitrateIndex = (b2 shr 4) and 0x0F
        val sampleRateIndex = (b2 shr 2) and 0x03
        val padding = (b2 shr 1) and 0x01
        if (version == 1 || layer == 0 || bitrateIndex == 0 || bitrateIndex == 15 || sampleRateIndex == 3) {
            return null
        }

        val mpeg1 = version == 3
        val bitrate = bitrateKbps(mpeg1, layer, bitrateIndex) * 1000
        val sampleRate = sampleRate(version, sampleRateIndex)
        val frameLength = when {
            layer == 3 -> (12 * bitrate / sampleRate + padding) * 4 // Layer I
            layer == 1 && !mpeg1 -> 72 * bitrate / sampleRate + padding // MPEG 2/2.5 Layer III
            else -> 144 * bitrate / sampleRate + padding
        }
        return FrameHeader(version, layer, sampleRateIndex, frameLength)
    }

    private fun bitrateKbps(mpeg1: Boolean, layer: Int, index: Int): Int = when {
        mpeg1 && layer == 3 -> MPEG1_LAYER1[index - 1]
        mpeg1 && layer == 2 -> MPEG1_LAYER2[index - 1]
        mpeg1 -> MPEG1_LAYER3[index - 1]
        layer == 3 -> MPEG2_LAYER1[index - 1]
        else -> MPEG2_LAYER23[index - 1]
    }

    private fun sampleRate(version: Int, index: Int): Int = when (version) {
        3 -> MPEG1_RATES[index]
        2 -> MPEG2_RATES[index]
        else -> MPEG25_RATES[index]
    }

    /** Counts the bytes pulled from the underlying stream, to locate a byte offset for resyncing. */
    private class CountingInputStream(private val delegate: InputStream) : InputStream() {
        var count = 0L
            private set

        override fun read(): Int = delegate.read().also { if (it >= 0) count++ }

        override fun read(b: ByteArray, off: Int, len: Int): Int =
            delegate.read(b, off, len).also { if (it > 0) count += it }

        override fun close() = delegate.close()
    }

    private companion object {
        /**
         * Largest possible MPEG audio frame, including padding: 144 * 160 kbps / 8 kHz
         * (MPEG 2/2.5 Layer II/III) = 2880 bytes + padding. The resync pushback buffer must hold
         * a whole candidate frame plus the lookahead bytes, or unread() throws
         * "Push back buffer is full" on false syncs found after a byte-estimated seek.
         */
        const val MAX_FRAME_SIZE = 2881

        /** Bytes the resync and JLayer pushback/buffered streams can hold ahead of the decoder. */
        const val MAX_BUFFERED_BYTES = 16384

        const val MAX_FRAME_FAILURES = 4

        val MPEG1_LAYER1 = intArrayOf(32, 64, 96, 128, 160, 192, 224, 256, 288, 320, 352, 384, 416, 448)
        val MPEG1_LAYER2 = intArrayOf(32, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 384)
        val MPEG1_LAYER3 = intArrayOf(32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)
        val MPEG2_LAYER1 = intArrayOf(32, 48, 56, 64, 80, 96, 112, 128, 144, 160, 176, 192, 224, 256)
        val MPEG2_LAYER23 = intArrayOf(8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160)
        val MPEG1_RATES = intArrayOf(44100, 48000, 32000)
        val MPEG2_RATES = intArrayOf(22050, 24000, 16000)
        val MPEG25_RATES = intArrayOf(11025, 12000, 8000)
    }
}
