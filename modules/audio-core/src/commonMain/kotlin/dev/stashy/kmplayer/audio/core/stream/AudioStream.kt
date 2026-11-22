package dev.stashy.kmplayer.audio.core.stream

/**
 * A suspending byte stream of audio data.
 * Usually the content of an [AudioTrack][dev.stashy.kmplayer.audio.core.track.AudioTrack] or its segments.
 */
public interface AudioStream : AutoCloseable {
    /**
     * Reads up to `endIndex - startIndex` bytes into [dst], returning the number of bytes
     * read, or -1 at the end of the stream.
     */
    public suspend fun readAtMostTo(dst: ByteArray, startIndex: Int, endIndex: Int): Int

    override fun close()
}

private const val READ_BUFFER_SIZE: Int = 64 * 1024

/** Reads the rest of this stream into a byte array. */
public suspend fun AudioStream.readAllBytes(): ByteArray {
    val chunks = mutableListOf<ByteArray>()
    var total = 0
    val buffer = ByteArray(READ_BUFFER_SIZE)
    while (true) {
        val read = readAtMostTo(buffer, 0, buffer.size)
        if (read < 0) break
        if (read > 0) {
            chunks += buffer.copyOf(read)
            total += read
        }
    }
    val bytes = ByteArray(total)
    var position = 0
    for (chunk in chunks) {
        chunk.copyInto(bytes, position)
        position += chunk.size
    }
    return bytes
}
