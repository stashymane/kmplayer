package dev.stashy.kmplayer.audio.core.stream

/** An in-memory [AudioStream] over [bytes], starting at [offset]. */
public class ByteArrayAudioStream(
    private val bytes: ByteArray,
    offset: Long = 0,
) : AudioStream {
    private var position: Int = offset.coerceIn(0L, bytes.size.toLong()).toInt()

    override suspend fun readAtMostTo(dst: ByteArray, startIndex: Int, endIndex: Int): Int {
        require(startIndex <= endIndex) { "startIndex > endIndex" }
        if (position >= bytes.size) return -1
        val count = minOf(endIndex - startIndex, bytes.size - position)
        if (count <= 0) return 0
        bytes.copyInto(dst, startIndex, position, position + count)
        position += count
        return count
    }

    override fun close() {}
}
