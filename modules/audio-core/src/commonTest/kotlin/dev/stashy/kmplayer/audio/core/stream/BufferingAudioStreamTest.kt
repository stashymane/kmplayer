package dev.stashy.kmplayer.audio.core.stream

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest

import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class BufferingAudioStreamTest {
    private class SourceException : Exception("boom")

    private class FakeSource(
        private val data: ByteArray,
        private var offset: Long = 0,
        private val failAfter: Long? = null,
    ) : AudioStream {
        override suspend fun readAtMostTo(dst: ByteArray, startIndex: Int, endIndex: Int): Int {
            failAfter?.let { if (offset >= it) throw SourceException() }
            val avail = data.size - offset
            if (avail <= 0) return -1
            val count = min((endIndex - startIndex).toLong(), avail).toInt()
            data.copyInto(dst, startIndex, offset.toInt(), offset.toInt() + count)
            offset += count
            return count
        }

        override fun close() {}
    }

    private fun data(size: Int): ByteArray = ByteArray(size) { (it % 251).toByte() }

    private fun stream(
        data: ByteArray,
        scope: CoroutineScope,
        byteRate: Double? = 1000.0,
        prefetch: kotlin.time.Duration = 2.seconds,
        maxCacheBytes: Long = BufferingAudioStream.DEFAULT_MAX_CACHE_BYTES,
        failAfter: Long? = null,
        reopens: () -> Unit = {},
    ): BufferingAudioStream = BufferingAudioStream(
        reopen = { offset -> reopens(); FakeSource(data, offset) },
        byteRate = byteRate,
        contentLength = data.size.toLong(),
        prefetch = prefetch,
        scope = scope,
        source = FakeSource(data, failAfter = failAfter),
        maxCacheBytes = maxCacheBytes,
    )

    /** Advances virtual time until [condition] holds or the iteration budget runs out. */
    private fun CoroutineScope.settle(condition: () -> Boolean) {
        val scheduler = coroutineContext[kotlinx.coroutines.test.TestCoroutineScheduler]!!
        repeat(2000) {
            if (condition()) return
            scheduler.advanceTimeBy(20.milliseconds)
        }
        assertTrue(condition(), "condition not reached in virtual time")
    }

    @Test
    fun prefetchesUpToWhilePlayingAheadOfPlayhead() = runTest {
        val bytes = data(100_000)
        val stream = stream(bytes, backgroundScope, prefetch = 2.seconds)
        try {
            backgroundScope.settle { stream.bufferedAheadBytes >= 2000 }
            assertEquals(2000L, stream.bufferedAheadBytes)
            assertEquals(0L, stream.position)
        } finally {
            stream.close()
        }
    }

    @Test
    fun readsReturnSourceBytesInOrder() = runTest {
        val bytes = data(10_000)
        val stream = stream(bytes, backgroundScope, prefetch = 60.seconds)
        try {
            val read = backgroundScope.async { stream.readAllBytes() }
            backgroundScope.settle { read.isCompleted }
            assertTrue(read.await().contentEquals(bytes))
        } finally {
            stream.close()
        }
    }

    @Test
    fun readsSpanningMultiplePrefetchChunks() = runTest {
        val chunk = 64 * 1024
        val bytes = data(3 * chunk)
        val stream = stream(bytes, backgroundScope, prefetch = 300.seconds)
        try {
            backgroundScope.settle { stream.bufferedBytes >= 3 * chunk }
            val buffer = ByteArray(chunk)
            assertEquals(chunk, stream.readAtMostTo(buffer, 0, chunk))
            assertTrue(buffer.contentEquals(bytes.copyOfRange(0, chunk)))
            assertEquals(chunk, stream.readAtMostTo(buffer, 0, chunk))
            assertTrue(buffer.contentEquals(bytes.copyOfRange(chunk, 2 * chunk)))
            assertEquals(chunk, stream.readAtMostTo(buffer, 0, chunk))
            assertTrue(buffer.contentEquals(bytes.copyOfRange(2 * chunk, 3 * chunk)))
        } finally {
            stream.close()
        }
    }

    @Test
    fun returnsMinusOneAtEndOfStream() = runTest {
        val bytes = data(100)
        val stream = stream(bytes, backgroundScope, prefetch = 60.seconds)
        try {
            backgroundScope.settle { stream.bufferedBytes >= 100 }
            val buffer = ByteArray(50)
            assertEquals(50, stream.readAtMostTo(buffer, 0, 50))
            assertEquals(50, stream.readAtMostTo(buffer, 0, 50))
            val eof = backgroundScope.async { stream.readAtMostTo(buffer, 0, 50) }
            backgroundScope.settle { eof.isCompleted }
            assertEquals(-1, eof.await())
        } finally {
            stream.close()
        }
    }

    @Test
    fun loweringPrefetchLowersTheBufferedAheadTarget() = runTest {
        val bytes = data(100_000)
        val stream = stream(bytes, backgroundScope, prefetch = 2.seconds)
        try {
            backgroundScope.settle { stream.bufferedAheadBytes >= 2000 }
            stream.prefetchAhead = 1.seconds
            val buffer = ByteArray(1500)
            assertEquals(1500, stream.readAtMostTo(buffer, 0, 1500))
            backgroundScope.settle { stream.bufferedAheadBytes >= 1000 && stream.bufferedAheadBytes <= 1000 + 64 * 1024 }
            assertTrue(stream.bufferedAheadBytes <= 1000 + 64 * 1024, "paused target exceeded: ${stream.bufferedAheadBytes}")
            assertEquals(1000L, stream.bufferedAheadBytes)
        } finally {
            stream.close()
        }
    }

    @Test
    fun seekWithinWindowIsServedFromCache() = runTest {
        val bytes = data(100_000)
        var reopenCount = 0
        val stream = stream(bytes, backgroundScope, prefetch = 2.seconds, reopens = { reopenCount++ })
        try {
            backgroundScope.settle { stream.bufferedAheadBytes >= 2000 }
            stream.seekTo(500)
            assertEquals(0, reopenCount)
            assertEquals(500L, stream.position)
            val buffer = ByteArray(10)
            assertEquals(10, stream.readAtMostTo(buffer, 0, 10))
            assertTrue(buffer.toList() == bytes.toList().subList(500, 510))
        } finally {
            stream.close()
        }
    }

    @Test
    fun seekOutsideWindowReopensSourceAtOffset() = runTest {
        val bytes = data(100_000)
        var reopenCount = 0
        val stream = stream(bytes, backgroundScope, prefetch = 2.seconds, reopens = { reopenCount++ })
        try {
            backgroundScope.settle { stream.bufferedAheadBytes >= 2000 }
            stream.seekTo(50_000)
            assertEquals(1, reopenCount)
            assertEquals(50_000L, stream.position)
            val buffer = ByteArray(10)
            backgroundScope.settle { stream.bufferedBytes >= 10 }
            assertEquals(10, stream.readAtMostTo(buffer, 0, 10))
            assertTrue(buffer.toList() == bytes.toList().subList(50_000, 50_010))
        } finally {
            stream.close()
        }
    }

    @Test
    fun windowIsCappedByMaxCacheBytes() = runTest {
        val bytes = data(100_000)
        val stream = stream(bytes, backgroundScope, prefetch = 10.seconds, maxCacheBytes = 4096)
        try {
            backgroundScope.settle { stream.bufferedAheadBytes >= 10_000 }
            val buffer = ByteArray(9000)
            assertEquals(9000, stream.readAtMostTo(buffer, 0, 9000))
            backgroundScope.settle { stream.bufferedBytes > 4096 }
            assertTrue(
                stream.bufferedBytes <= 4096 + 64 * 1024,
                "window not capped: ${stream.bufferedBytes}",
            )
        } finally {
            stream.close()
        }
    }

    @Test
    fun sourceErrorsPropagateToReaders() = runTest {
        val bytes = data(100)
        val stream = stream(bytes, backgroundScope, prefetch = 60.seconds, failAfter = 0)
        try {
            backgroundScope.settle { stream.bufferedBytes >= 0 }
            backgroundScope.coroutineContext[kotlinx.coroutines.test.TestCoroutineScheduler]!!.advanceTimeBy(100.milliseconds)
            assertFailsWith<SourceException> {
                stream.readAtMostTo(ByteArray(10), 0, 10)
            }
        } finally {
            stream.close()
        }
    }
}
