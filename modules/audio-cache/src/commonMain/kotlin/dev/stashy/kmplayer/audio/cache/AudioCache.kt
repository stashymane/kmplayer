package dev.stashy.kmplayer.audio.cache

import dev.stashy.kmplayer.audio.core.AudioLoader

/**
 * Stores complete audio content, either a segment or a full track, identified by a [Key].
 */
public interface AudioCache {
    /**
     * Identifies one cached piece of content: the source it belongs to plus an id for the
     * content itself (a segment URI, or [TRACK_CONTENT_ID] for a whole track).
     */
    public data class Key(
        public val sourceId: String,
        public val contentId: String,
    ) {
        public companion object {
            /** The whole-track entry of [sourceId]. */
            public fun track(sourceId: String): Key =
                Key(sourceId.normalized(), TRACK_CONTENT_ID)

            /** The entry of the segment at [segmentUri] belonging to [sourceId]. */
            public fun segment(sourceId: String, segmentUri: String): Key =
                Key(sourceId.normalized(), segmentUri.normalized())

            public const val TRACK_CONTENT_ID: String = "track"
        }
    }

    /** Returns the complete cached content for [key], or null on a miss. */
    public suspend fun get(key: Key): ByteArray?

    public suspend fun put(key: Key, data: ByteArray)

    /** Drops all entries belonging to [sourceId]. */
    public suspend fun invalidate(sourceId: String)

    public suspend fun clear()
}

/**
 * Decorates this loader with content caching, e.g. `HttpClient().asAudioLoader().cached()`.
 *
 * @param cache the cache to store content in; defaults to a new [InMemoryAudioCache]
 */
public fun AudioLoader.cached(
    cache: AudioCache = InMemoryAudioCache(),
): AudioLoader = CachingAudioLoader(delegate = this, cache = cache)

internal fun String.normalized(): String = substringBefore('?')
