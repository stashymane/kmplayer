package dev.stashy.kmplayer.audio.core.track

import dev.stashy.kmplayer.audio.core.data.AudioMimeType
import dev.stashy.kmplayer.audio.core.stream.AudioStream
import kotlin.time.Duration

/**
 * A handle to audio data.
 * Playing this track involves turning it into an [AudioStream].
 */
public sealed interface AudioTrack {
    public val mimeType: AudioMimeType

    /** Total size in bytes, if known. */
    public val contentLength: Long?

    /** Total playback duration, if known up-front. */
    public val duration: Duration?

    /** Opens a stream of this track's content positioned at the given byte [offset] (0 for the beginning). */
    public val openStream: suspend (offset: Long) -> AudioStream
}
