package dev.stashy.kmplayer.audio.cache

import dev.stashy.kmplayer.audio.core.data.AudioSource
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class InMemoryAudioCacheTest {
    private fun key(sourceId: String) = AudioSource.Key(sourceId)
    private fun segment(sourceId: String, index: Int) =
        key(sourceId).derived("https://example.com/s$index.mp3")

    @Test
    fun putAndGet() = runTest {
        val cache = InMemoryAudioCache()
        assertNull(cache.get(key("a")))
        cache.put(key("a"), byteArrayOf(1, 2, 3))
        assertContentEquals(byteArrayOf(1, 2, 3), cache.get(key("a")))
        assertEquals(3L, cache.sizeBytes)
    }

    @Test
    fun evictsLeastRecentlyUsedWhenOverLimit() = runTest {
        val cache = InMemoryAudioCache(maxBytes = 12)
        cache.put(segment("a", 0), ByteArray(6) { 1 })
        cache.put(segment("a", 1), ByteArray(6) { 2 })
        // accessing entry 0 makes entry 1 the eldest
        cache.get(segment("a", 0))
        cache.put(segment("a", 2), ByteArray(6) { 3 })
        assertContentEquals(ByteArray(6) { 1 }, cache.get(segment("a", 0)))
        assertNull(cache.get(segment("a", 1)))
        assertContentEquals(ByteArray(6) { 3 }, cache.get(segment("a", 2)))
        assertEquals(12L, cache.sizeBytes)
    }

    @Test
    fun putReplacesExistingEntry() = runTest {
        val cache = InMemoryAudioCache(maxBytes = 10)
        cache.put(segment("a", 0), ByteArray(8) { 1 })
        cache.put(segment("a", 0), ByteArray(4) { 2 })
        assertContentEquals(ByteArray(4) { 2 }, cache.get(segment("a", 0)))
        assertEquals(4L, cache.sizeBytes)
    }

    @Test
    fun invalidateDropsOnlyThatSource() = runTest {
        val cache = InMemoryAudioCache()
        cache.put(segment("a", 0), byteArrayOf(1))
        cache.put(segment("b", 0), byteArrayOf(2))
        cache.invalidate(key("a"))
        assertNull(cache.get(segment("a", 0)))
        assertContentEquals(byteArrayOf(2), cache.get(segment("b", 0)))
        assertEquals(1L, cache.sizeBytes)
    }

    @Test
    fun invalidateDropsDerivedEntries() = runTest {
        val cache = InMemoryAudioCache()
        cache.put(key("episode"), byteArrayOf(1))
        cache.put(key("episode").derived("seg-0"), byteArrayOf(2))
        cache.put(key("episode").derived("seg-1"), byteArrayOf(3))
        cache.invalidate(key("episode"))
        assertNull(cache.get(key("episode")))
        assertNull(cache.get(key("episode").derived("seg-0")))
        assertNull(cache.get(key("episode").derived("seg-1")))
        assertEquals(0L, cache.sizeBytes)
    }

    @Test
    fun invalidateUsesTheKeyAsIs() = runTest {
        val cache = InMemoryAudioCache()
        cache.put(key("https://example.com/a.mp3?token=1"), byteArrayOf(1))
        cache.put(key("https://example.com/a.mp3?token=2"), byteArrayOf(2))
        cache.invalidate(key("https://example.com/a.mp3?token=1"))
        assertNull(cache.get(key("https://example.com/a.mp3?token=1")))
        assertContentEquals(byteArrayOf(2), cache.get(key("https://example.com/a.mp3?token=2")))
    }

    @Test
    fun clearDropsEverything() = runTest {
        val cache = InMemoryAudioCache()
        cache.put(segment("a", 0), byteArrayOf(1))
        cache.put(key("b"), byteArrayOf(2, 3))
        cache.clear()
        assertNull(cache.get(segment("a", 0)))
        assertNull(cache.get(key("b")))
        assertEquals(0L, cache.sizeBytes)
    }
}
