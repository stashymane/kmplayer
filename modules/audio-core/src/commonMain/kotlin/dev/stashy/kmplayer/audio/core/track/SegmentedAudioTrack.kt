package dev.stashy.kmplayer.audio.core.track

import dev.stashy.kmplayer.audio.core.data.AudioMimeType
import dev.stashy.kmplayer.audio.core.data.AudioSegment
import dev.stashy.kmplayer.audio.core.stream.AudioStream
import dev.stashy.kmplayer.audio.core.stream.SegmentedAudioStream
import kotlin.time.Duration

/**
 * An HLS-style segmented track: a manifest-ordered list of [segments] played back as one
 * continuous byte stream. Applies to formats whose segments byte-concatenate into a valid
 * stream (MP3, ADTS AAC).
 */
public class SegmentedAudioTrack(
    override val mimeType: AudioMimeType,
    override val duration: Duration,
    public val segments: List<AudioSegment>,
    override val contentLength: Long? = null,
    url: String? = null,
    public val byteRate: Double? = contentLength
        ?.takeIf { duration.inWholeMilliseconds > 0 }
        ?.let { length -> length / (duration.inWholeMilliseconds / 1000.0) },
    public val openSegment: suspend (index: Int) -> AudioStream,
) : StreamingAudioTrack(
    mimeType = mimeType,
    contentLength = contentLength,
    duration = duration,
    url = url,
    supportsRanges = byteRate != null,
    openStream = { offset -> SegmentedAudioStream(segments, byteRate, openSegment, offset) },
) {
    override fun toString(): String =
        "SegmentedAudioTrack($mimeType, ${segments.size} segments, $duration)"
}
