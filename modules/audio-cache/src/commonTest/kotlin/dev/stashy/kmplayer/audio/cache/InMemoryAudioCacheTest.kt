package dev.stashy.kmplayer.audio.cache

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class InMemoryAudioCacheTest {
    private fun track(sourceId: String) = AudioCache.Key.track(sourceId)
    private fun segment(sourceId: String, index: Int) =
        AudioCache.Key.segment(sourceId, "https://example.com/s$index.mp3")

    @Test
    fun putAndGet() = runTest {
        val cache = InMemoryAudioCache()
        assertNull(cache.get(track("a")))
        cache.put(track("a"), byteArrayOf(1, 2, 3))
        assertContentEquals(byteArrayOf(1, 2, 3), cache.get(track("a")))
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
        cache.invalidate("a")
        assertNull(cache.get(segment("a", 0)))
        assertContentEquals(byteArrayOf(2), cache.get(segment("b", 0)))
        assertEquals(1L, cache.sizeBytes)
    }

    @Test
    fun invalidateIgnoresQueryStrings() = runTest {
        val cache = InMemoryAudioCache()
        cache.put(AudioCache.Key.track("https://example.com/a.mp3?token=1"), byteArrayOf(1))
        cache.invalidate("https://example.com/a.mp3?token=2")
        assertNull(cache.get(AudioCache.Key.track("https://example.com/a.mp3")))
    }

    @Test
    fun clearDropsEverything() = runTest {
        val cache = InMemoryAudioCache()
        cache.put(segment("a", 0), byteArrayOf(1))
        cache.put(track("b"), byteArrayOf(2, 3))
        cache.clear()
        assertNull(cache.get(segment("a", 0)))
        assertNull(cache.get(track("b")))
        assertEquals(0L, cache.sizeBytes)
    }
}
