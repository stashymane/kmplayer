package dev.stashy.kmplayer.audio.core.stream

import kotlinx.atomicfu.atomic

/**
 * Sliding window of buffered bytes.
 *
 * Mutation is not thread-safe.
 */
internal class ByteWindow(
    private val maxCacheBytes: Long,
    startOffset: Long = 0,
) {
    private val chunks = ArrayDeque<ByteArray>()

    var windowStart: Long by atomic(startOffset)
        private set
    var windowEnd: Long by atomic(startOffset)
        private set
    var readPos: Long by atomic(startOffset)
        private set

    /** Total bytes currently held in the window. */
    val bufferedBytes: Long
        get() = windowEnd - windowStart

    /** Appends [data] at the end of the window, evicting consumed chunks beyond [maxCacheBytes]. */
    fun append(data: ByteArray) {
        if (data.isEmpty()) return
        chunks.addLast(data)
        windowEnd += data.size
        evict()
    }

    /**
     * Copies buffered bytes at [readPos] into [dst] and advances [readPos].
     * Call only when [readPos] < [windowEnd] and [dstFrom] < [dstTo]
     *
     * @return the number of bytes copied.
     */
    fun serve(dst: ByteArray, dstFrom: Int, dstTo: Int): Int {
        var copied = 0
        while (chunks.isNotEmpty() && readPos < windowEnd && dstFrom + copied < dstTo) {
            val chunk = chunks.first()
            val chunkOffset = (readPos - windowStart).toInt()
            if (chunkOffset >= chunk.size) {
                chunks.removeFirst()
                windowStart += chunk.size
                continue
            }
            val want = minOf(chunk.size - chunkOffset, dstTo - dstFrom - copied)
            chunk.copyInto(dst, dstFrom + copied, chunkOffset, chunkOffset + want)
            copied += want
            readPos += want
        }
        return copied
    }

    /** If [offset] lies inside the window and can be served without reopening the source. */
    fun contains(offset: Long): Boolean = offset in windowStart..windowEnd

    /** Moves [readPos] to [offset]. */
    fun seekWithin(offset: Long) {
        readPos = offset
    }

    /** Drops all buffered data and restarts the window at [offset] (the caller reopens the source). */
    fun reset(offset: Long) {
        chunks.clear()
        windowStart = offset
        windowEnd = offset
        readPos = offset
    }

    /** Drops fully-read chunks once the window exceeds [maxCacheBytes]. */
    private fun evict() {
        var total = windowEnd - windowStart
        while (total > maxCacheBytes && chunks.size > 1) {
            val first = chunks.first()
            if (windowStart + first.size > readPos) break
            chunks.removeFirst()
            windowStart += first.size
            total -= first.size
        }
    }
}
