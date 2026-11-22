package dev.stashy.kmplayer.audio.loader.internal

import dev.stashy.kmplayer.audio.core.stream.AudioStream
import io.ktor.utils.io.*

/** Adapts a Ktor [ByteReadChannel] to the core [AudioStream] contract. */
internal class ChannelAudioStream(
    private val channel: ByteReadChannel,
    private val onClose: () -> Unit = {},
) : AudioStream {
    override suspend fun readAtMostTo(dst: ByteArray, startIndex: Int, endIndex: Int): Int {
        require(startIndex <= endIndex) { "startIndex > endIndex" }
        if (startIndex == endIndex) return 0
        val read = channel.readAvailable(dst, startIndex, endIndex - startIndex)
        return if (read == 0 && channel.isClosedForRead) -1 else read
    }

    override fun close() {
        val _ = runCatching { channel.cancel(null) }
        val _ = runCatching { onClose() }
    }
}
