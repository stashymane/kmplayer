package dev.stashy.kmplayer.audio.core.track

import dev.stashy.kmplayer.audio.core.data.AudioMimeType
import dev.stashy.kmplayer.audio.core.stream.AudioStream
import kotlin.time.Duration

/**
 * An [AudioTrack] that is streamed on demand.
 *
 * @param openStream opens a stream positioned at the given byte `offset` (0 for the beginning).
 */
public open class StreamingAudioTrack(
    override val mimeType: AudioMimeType,
    override val contentLength: Long? = null,
    override val duration: Duration? = null,
    public val url: String? = null,
    public val supportsRanges: Boolean = false,
    public override val openStream: suspend (offset: Long) -> AudioStream,
) : AudioTrack {
    override fun toString(): String =
        "StreamingAudioFile($mimeType, length=$contentLength, ranges=$supportsRanges, url=$url)"
}
