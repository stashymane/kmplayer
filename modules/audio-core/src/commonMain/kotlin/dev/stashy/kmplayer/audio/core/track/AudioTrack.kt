package dev.stashy.kmplayer.audio.core.track

import dev.stashy.kmplayer.audio.core.data.AudioMimeType
import kotlin.time.Duration

/**
 * A handle to audio data.
 * Playing this track involves turning it into an [AudioStream][dev.stashy.kmplayer.audio.core.stream.AudioStream].
 */
public sealed interface AudioTrack {
    public val mimeType: AudioMimeType

    /** Total size in bytes, if known. */
    public val contentLength: Long?

    /** Total playback duration, if known up-front. */
    public val duration: Duration?
}
