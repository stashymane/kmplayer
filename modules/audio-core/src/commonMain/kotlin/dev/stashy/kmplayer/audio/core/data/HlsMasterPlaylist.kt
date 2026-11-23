package dev.stashy.kmplayer.audio.core.data

import kotlin.jvm.JvmInline

/**
 * An HLS master playlist: the available variant streams and their advertised bitrates.
 */
@JvmInline
public value class HlsMasterPlaylist(public val variants: List<Variant>) {
    /** One variant stream of a master playlist. */
    public data class Variant(
        public val url: AudioSource.Url,
        public val bandwidth: Long? = null,
        public val averageBandwidth: Long? = null,
    ) {
        /** Advertised bitrate in bits per second (average preferred over peak). */
        public val bitrate: Long? get() = averageBandwidth ?: bandwidth
    }

    /** The first variant, as advertised by the playlist. */
    public fun preferred(): Variant? = variants.firstOrNull()

    override fun toString(): String = "HlsMasterPlaylist(${variants.size} variants)"

    public companion object {
        /** Parses an HLS master playlist, resolving variant URIs against [baseUrl]. */
        public fun parse(text: String, baseUrl: AudioSource.Url): HlsMasterPlaylist {
            var pendingAttributes: Map<String, String>? = null
            val variants = mutableListOf<Variant>()
            for (rawLine in text.lineSequence()) {
                val line = rawLine.trim()
                when {
                    line.isEmpty() -> Unit
                    line.startsWith("#EXT-X-STREAM-INF:") ->
                        pendingAttributes = parseAttributes(line.substringAfter(':'))

                    line.startsWith("#") -> Unit
                    else -> {
                        val attributes = pendingAttributes ?: continue
                        variants += Variant(
                            url = AudioSource.Url(HlsPlaylist.resolve(baseUrl.value, line)),
                            bandwidth = attributes["BANDWIDTH"]?.toLongOrNull(),
                            averageBandwidth = attributes["AVERAGE-BANDWIDTH"]?.toLongOrNull(),
                        )
                        pendingAttributes = null
                    }
                }
            }
            return HlsMasterPlaylist(variants)
        }

        private val ATTRIBUTE = Regex("([A-Z0-9-]+)=\"([^\"]*)\"|([A-Z0-9-]+)=([^,]*)")

        private fun parseAttributes(text: String): Map<String, String> =
            ATTRIBUTE.findAll(text).associate { match ->
                val name = match.groupValues[1].ifEmpty { match.groupValues[3] }
                val value = match.groupValues[2].ifEmpty { match.groupValues[4] }
                name to value
            }
    }
}
