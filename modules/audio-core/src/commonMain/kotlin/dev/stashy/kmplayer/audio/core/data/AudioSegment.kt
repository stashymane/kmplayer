package dev.stashy.kmplayer.audio.core.data

import kotlin.time.Duration

/** One unit of a segmented track, e.g. an HLS media segment. */
public data class AudioSegment(
    /** Absolute URI of the segment content. */
    public val uri: String,
    /** Playback duration of the segment. */
    public val duration: Duration,
)
