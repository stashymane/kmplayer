package dev.stashy.kmplayer.audio.cache

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.concurrent.Volatile

/**
 * In-memory LRU [AudioCache] bounded by [maxBytes]; the least recently used entries are
 * evicted first.
 */
public class InMemoryAudioCache(
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
) : AudioCache {
    private val mutex = Mutex()
    private val entries = LinkedHashMap<AudioCache.Key, ByteArray>()

    @Volatile
    private var storedBytes = 0L

    override suspend fun get(key: AudioCache.Key): ByteArray? = mutex.withLock {
        val value = entries.remove(key) ?: return@withLock null
        entries[key] = value // move to the most-recently-used end
        value
    }

    override suspend fun put(key: AudioCache.Key, data: ByteArray): Unit = mutex.withLock {
        entries.remove(key)?.let { storedBytes -= it.size }
        entries[key] = data
        storedBytes += data.size
        while (storedBytes > maxBytes && entries.isNotEmpty()) {
            val eldest = entries.entries.first()
            entries.remove(eldest.key)
            storedBytes -= eldest.value.size
        }
    }

    override suspend fun invalidate(sourceId: String): Unit = mutex.withLock {
        val normalized = sourceId.normalized()
        val iterator = entries.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.key.sourceId == normalized) {
                storedBytes -= entry.value.size
                iterator.remove()
            }
        }
    }

    override suspend fun clear(): Unit = mutex.withLock {
        entries.clear()
        storedBytes = 0L
    }

    /** Total size of cached content in bytes. */
    public val sizeBytes: Long
        get() = storedBytes

    public companion object {
        public const val DEFAULT_MAX_BYTES: Long = 32L * 1024 * 1024
    }
}
