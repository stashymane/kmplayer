package dev.stashy.kmplayer.audio.core.data

import kotlin.jvm.JvmInline
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * An HLS VOD media playlist.
 */
@JvmInline
public value class HlsPlaylist(public val segments: List<AudioSegment>) {
    /** Total duration of all segments. */
    public val duration: Duration
        get() = segments.fold(Duration.ZERO) { total, segment -> total + segment.duration }

    /** Serializes the playlist back to HLS media-playlist text. */
    public fun toText(): String = buildString {
        append("#EXTM3U\n")
        append("#EXT-X-VERSION:3\n")
        append("#EXT-X-TARGETDURATION:").append(targetDurationSeconds()).append('\n')
        append("#EXT-X-PLAYLIST-TYPE:VOD\n")
        for (segment in segments) {
            append("#EXTINF:").append(formatSeconds(segment.duration)).append(",\n")
            append(segment.url.value).append('\n')
        }
        append("#EXT-X-ENDLIST\n")
    }

    override fun toString(): String = "HlsPlaylist(${segments.size} segments, $duration)"

    /** `#EXT-X-TARGETDURATION` must be at least the longest segment, rounded up to a whole second. */
    private fun targetDurationSeconds(): Long {
        val longest = segments.maxOfOrNull { it.duration.inWholeNanoseconds } ?: 0L
        return (longest + NANOS_PER_SECOND - 1) / NANOS_PER_SECOND
    }

    public companion object {
        private const val NANOS_PER_SECOND = 1_000_000_000L

        /**
         * Parses an HLS media playlist (e.g. VOD), resolving relative segment URIs against
         * [baseUrl]. Unknown tags and URIs without a preceding `#EXTINF` are ignored; a master
         * playlist yields no segments.
         */
        public fun parse(text: String, baseUrl: AudioSource.Url): HlsPlaylist {
            var pendingDuration: Duration? = null
            val segments = mutableListOf<AudioSegment>()
            for (rawLine in text.lineSequence()) {
                val line = rawLine.trim()
                when {
                    line.isEmpty() -> Unit
                    line.startsWith("#EXTINF:") ->
                        pendingDuration = line.substringAfter(':').substringBefore(',').toDoubleOrNull()?.seconds

                    line.startsWith("#") -> Unit
                    else -> {
                        val duration = pendingDuration ?: continue
                        segments += AudioSegment(AudioSource.Url(resolve(baseUrl.value, line)), duration)
                        pendingDuration = null
                    }
                }
            }
            return HlsPlaylist(segments)
        }

        /** Whether [url] points at an HLS manifest (by its `.m3u8` path suffix). */
        public fun isManifestUrl(url: AudioSource.Url): Boolean =
            url.value.substringBefore('?').lowercase().endsWith(".m3u8")

        /** Resolves a (possibly relative) playlist entry against the playlist [baseUri]. */
        public fun resolve(baseUri: String, relativeUri: String): String {
            if (relativeUri.contains("://")) return relativeUri
            val path = baseUri.substringBefore('?').substringBefore('#')
            val schemeEnd = baseUri.indexOf("://")
            if (schemeEnd < 0) {
                if (relativeUri.startsWith("/")) return relativeUri
                return path.substring(0, path.lastIndexOf('/') + 1) + relativeUri
            }
            val scheme = baseUri.substring(0, schemeEnd + 1) // includes the colon
            val rest = baseUri.substring(schemeEnd + 3)
            val authority = rest.substringBefore('/')
            return when {
                relativeUri.startsWith("//") -> scheme + relativeUri
                relativeUri.startsWith("/") -> "$scheme//$authority$relativeUri"
                else -> path.substring(0, path.lastIndexOf('/') + 1) + relativeUri
            }
        }

        private fun formatSeconds(duration: Duration): String {
            val totalNanos = duration.inWholeNanoseconds
            val seconds = totalNanos / NANOS_PER_SECOND
            val fraction = (totalNanos % NANOS_PER_SECOND).toString().padStart(9, '0').trimEnd('0')
            return if (fraction.isEmpty()) "$seconds.0" else "$seconds.$fraction"
        }
    }
}
