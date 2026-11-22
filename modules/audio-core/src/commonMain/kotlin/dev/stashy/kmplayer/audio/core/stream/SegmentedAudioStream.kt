package dev.stashy.kmplayer.audio.core.stream

import dev.stashy.kmplayer.audio.core.data.AudioSegment
import kotlin.math.roundToLong

/** Reads a segmented track as one continuous byte stream, opening segments on demand. */
internal class SegmentedAudioStream(
    private val segments: List<AudioSegment>,
    private val byteRate: Double?,
    private val openSegment: suspend (Int) -> AudioStream,
    startOffset: Long,
) : AudioStream {
    private var index: Int
    private var skip: Long
    private var current: AudioStream? = null
    private var exhausted = false

    init {
        val (startIndex, startSkip) = locate(startOffset)
        index = startIndex
        skip = startSkip
    }

    override suspend fun readAtMostTo(dst: ByteArray, startIndex: Int, endIndex: Int): Int {
        require(startIndex <= endIndex) { "startIndex > endIndex" }
        if (exhausted) return -1
        if (startIndex == endIndex) return 0

        var total = 0
        while (startIndex + total < endIndex) {
            val stream = current ?: openNext() ?: break
            val read = stream.readAtMostTo(dst, startIndex + total, endIndex)
            if (read <= 0) {
                stream.close()
                current = null
                index++
            } else {
                total += read
            }
        }
        if (total == 0) {
            exhausted = true
            return -1
        }
        return total
    }

    override fun close() {
        current?.close()
        current = null
        exhausted = true
    }

    private suspend fun openNext(): AudioStream? {
        while (index < segments.size) {
            val stream = openSegment(index)
            if (skip > 0) {
                val skipped = skipBytes(stream, skip)
                skip = 0
                if (!skipped) {
                    stream.close()
                    index++
                    continue
                }
            }
            current = stream
            return stream
        }
        exhausted = true
        return null
    }

    private suspend fun skipBytes(stream: AudioStream, count: Long): Boolean {
        val buffer = ByteArray(SKIP_BUFFER)
        var remaining = count
        while (remaining > 0) {
            val read = stream.readAtMostTo(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (read < 0) return false
            remaining -= read
        }
        return true
    }

    /** Maps a byte offset to a segment index and skip within it, using the estimated bitrate. */
    private fun locate(offset: Long): Pair<Int, Long> {
        if (offset <= 0 || byteRate == null || segments.isEmpty()) return 0 to 0L
        val targetSeconds = offset / byteRate
        var accumulated = 0.0
        for ((i, segment) in segments.withIndex()) {
            val seconds = segment.duration.inWholeMilliseconds / 1000.0
            if (i == segments.lastIndex || targetSeconds < accumulated + seconds) {
                val startByte = (accumulated * byteRate).roundToLong()
                return i to (offset - startByte).coerceAtLeast(0)
            }
            accumulated += seconds
        }
        return segments.lastIndex to 0L
    }

    private companion object {
        const val SKIP_BUFFER = 8192
    }
}
