package dev.stashy.kmplayer.audio.cache

import dev.stashy.kmplayer.audio.core.AudioLoader
import dev.stashy.kmplayer.audio.core.data.AudioSource

/**
 * Stores complete audio content, either a segment or a full track, identified by the
 * [AudioSource.Key] of the source it was loaded from.
 */
public interface AudioCache {
    /** Returns the complete cached content for [key], or null on a miss. */
    public suspend fun get(key: AudioSource.Key): ByteArray?

    public suspend fun put(key: AudioSource.Key, data: ByteArray)

    /**
     * Drops all entries of the source identified by [sourceKey], including any entries of content
     * derived from it (e.g. HLS segments, which key themselves as `<sourceKey>#<url>`).
     */
    public suspend fun invalidate(sourceKey: AudioSource.Key)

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
