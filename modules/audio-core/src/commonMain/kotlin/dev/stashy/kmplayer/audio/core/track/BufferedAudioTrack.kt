package dev.stashy.kmplayer.audio.core.track

import dev.stashy.kmplayer.audio.core.data.AudioMimeType
import dev.stashy.kmplayer.audio.core.data.peekMimeType
import kotlin.time.Duration

/**
 * An [AudioTrack] fully loaded in memory.
 */
public data class BufferedAudioTrack(
    public val bytes: ByteArray,
    override val mimeType: AudioMimeType = bytes.peekMimeType(),
    override val duration: Duration? = null,
) : AudioTrack {
    override val contentLength: Long get() = bytes.size.toLong()

    override fun equals(other: Any?): Boolean =
        this === other || (other is BufferedAudioTrack && other.bytes.contentEquals(bytes))

    override fun hashCode(): Int = bytes.contentHashCode()

    override fun toString(): String = "BufferedAudioFile(${bytes.size} bytes, $mimeType)"
}
