package dev.stashy.kmplayer.audio.player.internal

import java.io.InputStream
import javax.sound.sampled.AudioFormat
import kotlin.time.Duration

/** Decodes an encoded audio stream into PCM bytes. */
internal interface PcmDecoder : AutoCloseable {
    val format: AudioFormat

    /** Total duration, exactly when the container provides it. */
    val duration: Duration?

    /**
     * Reads up to [buffer].size PCM bytes into it.
     * Returns the number of bytes read, or -1 when the stream is exhausted.
     */
    fun read(buffer: ByteArray): Int

    /** Seeks to [position]; returns the position actually reached. */
    suspend fun seekTo(position: Duration): Duration

    override fun close()
}

/** Opens the underlying stream at the given `offset`; used for seeking. */
internal typealias StreamOpener = suspend (offset: Long) -> InputStream

internal fun readFully(stream: InputStream, length: Int): ByteArray {
    val result = ByteArray(length)
    var total = 0
    while (total < length) {
        val read = stream.read(result, total, length - total)
        if (read < 0) break
        total += read
    }
    return result.copyOf(total)
}

internal fun skipFully(stream: InputStream, length: Long) {
    var remaining = length
    while (remaining > 0) {
        val skipped = stream.skip(remaining)
        if (skipped <= 0) {
            if (stream.read() < 0) return
            remaining--
        } else {
            remaining -= skipped
        }
    }
}

internal fun u16(data: ByteArray, offset: Int): Int =
    (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)

internal fun u32(data: ByteArray, offset: Int): Long =
    (u16(data, offset).toLong() and 0xFFFF) or (u16(data, offset + 2).toLong() shl 16)
