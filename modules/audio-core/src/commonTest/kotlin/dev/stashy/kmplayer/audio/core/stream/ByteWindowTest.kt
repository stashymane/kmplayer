package dev.stashy.kmplayer.audio.core.stream

import kotlin.math.min
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ByteWindowTest {
    private fun data(size: Int, seed: Int = 0): ByteArray = ByteArray(size) { ((it + seed) % 251).toByte() }

    @Test
    fun serveAcrossExactChunkBoundaryMakesProgress() {
        val window = ByteWindow(maxCacheBytes = 1L shl 20)
        val a = data(8, 1)
        val b = data(8, 100)
        window.append(a)
        window.append(b)
        val dst = ByteArray(8)
        assertEquals(8, window.serve(dst, 0, 8))
        assertTrue(dst.contentEquals(a))
        assertEquals(8, window.serve(dst, 0, 8))
        assertTrue(dst.contentEquals(b))
        assertEquals(16L, window.readPos)
    }

    @Test
    fun serveSpanningMultipleChunksInOneCall() {
        val window = ByteWindow(maxCacheBytes = 1L shl 20)
        window.append(data(4, 1))
        window.append(data(4, 50))
        window.append(data(4, 100))
        val dst = ByteArray(12)
        assertEquals(12, window.serve(dst, 0, 12))
        assertEquals(12L, window.readPos)
        assertTrue(dst.contentEquals(data(4, 1) + data(4, 50) + data(4, 100)))
    }

    @Test
    fun servePartialChunkKeepsWindowStart() {
        val window = ByteWindow(maxCacheBytes = 1L shl 20)
        window.append(data(10, 7))
        val dst = ByteArray(4)
        assertEquals(4, window.serve(dst, 0, 4))
        assertEquals(4L, window.readPos)
        assertEquals(0L, window.windowStart)
        assertEquals(10L, window.bufferedBytes)
        assertTrue(dst.contentEquals(data(10, 7).copyOfRange(0, 4)))
    }

    @Test
    fun serveWithNoDataReturnsZero() {
        val window = ByteWindow(maxCacheBytes = 1L shl 20)
        assertEquals(0, window.serve(ByteArray(4), 0, 4))
    }

    @Test
    fun appendEmptyIsIgnored() {
        val window = ByteWindow(maxCacheBytes = 1L shl 20)
        window.append(ByteArray(0))
        assertEquals(0L, window.windowEnd)
        assertEquals(0L, window.bufferedBytes)
    }

    @Test
    fun evictDropsOnlyFullyReadChunks() {
        val window = ByteWindow(maxCacheBytes = 10)
        window.append(data(8, 1)) // A
        window.append(data(8, 50)) // B: total 16 > 10, but A contains readPos
        assertEquals(0L, window.windowStart)
        assertEquals(16L, window.bufferedBytes)
        assertEquals(8, window.serve(ByteArray(8), 0, 8)) // readPos = 8 = end of A
        window.append(data(8, 100)) // C: A is fully read, so evict drops it
        assertEquals(8L, window.windowStart)
        assertEquals(16L, window.bufferedBytes) // B + C
    }

    @Test
    fun evictNeverDropsTheChunkContainingReadPos() {
        val window = ByteWindow(maxCacheBytes = 4)
        window.append(data(8, 1))
        window.append(data(8, 50))
        assertEquals(2, window.serve(ByteArray(2), 0, 2)) // readPos mid-chunk A
        window.append(data(8, 100))
        assertEquals(0L, window.windowStart)
        assertEquals(24L, window.bufferedBytes)
    }

    @Test
    fun containsAndSeekWithin() {
        val window = ByteWindow(maxCacheBytes = 1L shl 20)
        val all = data(10, 3)
        window.append(all)
        assertFalse(window.contains(-1))
        assertTrue(window.contains(0))
        assertTrue(window.contains(10))
        assertFalse(window.contains(11))
        window.seekWithin(5)
        assertEquals(5L, window.readPos)
        val dst = ByteArray(2)
        assertEquals(2, window.serve(dst, 0, 2))
        assertTrue(dst.contentEquals(all.copyOfRange(5, 7)))
    }

    @Test
    fun resetClearsEverything() {
        val window = ByteWindow(maxCacheBytes = 1L shl 20)
        window.append(data(10, 3))
        window.serve(ByteArray(4), 0, 4)
        window.reset(500)
        assertEquals(500L, window.windowStart)
        assertEquals(500L, window.windowEnd)
        assertEquals(500L, window.readPos)
        assertEquals(0L, window.bufferedBytes)
        assertFalse(window.contains(499))
        assertTrue(window.contains(500))
    }

    @Test
    fun matchesModelUnderRandomOps() {
        val model = data(10_000, 11)
        val window = ByteWindow(maxCacheBytes = 8192)
        val rnd = Random(42)
        var fed = 0
        repeat(600) {
            when (rnd.nextInt(10)) {
                in 0..4 -> if (fed < model.size) {
                    val end = min(fed + 1 + rnd.nextInt(300), model.size)
                    window.append(model.copyOfRange(fed, end))
                    fed = end
                }
                in 5..8 -> {
                    if (window.readPos < window.windowEnd) {
                        val dst = ByteArray(1 + rnd.nextInt(200))
                        val got = window.serve(dst, 0, dst.size)
                        assertTrue(got > 0, "serve made no progress with data buffered at iter $it")
                        val from = window.readPos - got
                        assertTrue(dst.copyOfRange(0, got).contentEquals(model.copyOfRange(from.toInt(), window.readPos.toInt())))
                    }
                }
                else -> {
                    val span = (window.windowEnd - window.windowStart).toInt()
                    val off = window.windowStart + rnd.nextInt(span + 1)
                    if (window.contains(off)) window.seekWithin(off)
                }
            }
            assertEquals(fed.toLong(), window.windowEnd)
            assertTrue(window.windowStart <= window.readPos, "windowStart > readPos at iter $it")
            assertTrue(window.readPos <= window.windowEnd, "readPos > windowEnd at iter $it")
            if (window.readPos < window.windowEnd) {
                assertEquals(1, window.serve(ByteArray(1), 0, 1), "one-byte serve must always progress at iter $it")
            }
        }
    }
}
