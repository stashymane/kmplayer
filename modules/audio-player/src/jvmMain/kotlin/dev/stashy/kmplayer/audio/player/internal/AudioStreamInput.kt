package dev.stashy.kmplayer.audio.player.internal

import dev.stashy.kmplayer.audio.core.stream.AudioStream
import kotlinx.coroutines.runBlocking
import java.io.InputStream

/**
 * Blocking adapter for the JVM decoders (`JLayer`, WAV), which read from an [InputStream].
 * Does not close the stream: a shared [dev.stashy.kmplayer.audio.core.stream.BufferingAudioStream]
 * is owned by the engine, and decoders only borrow it.
 */
internal fun AudioStream.asNonClosingInputStream(): InputStream = object : InputStream() {
    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) <= 0) -1 else one[0].toInt() and 0xFF
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        return runBlocking { readAtMostTo(b, off, off + len) }
    }

    override fun close() {}
}
