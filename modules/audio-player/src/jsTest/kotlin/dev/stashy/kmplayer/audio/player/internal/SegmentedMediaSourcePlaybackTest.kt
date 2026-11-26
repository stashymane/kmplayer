package dev.stashy.kmplayer.audio.player.internal

import dev.stashy.kmplayer.audio.core.data.AudioMimeType.Companion.MP3
import dev.stashy.kmplayer.audio.core.data.AudioSegment
import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.stream.ByteArrayAudioStream
import dev.stashy.kmplayer.audio.core.track.SegmentedAudioTrack
import dev.stashy.kmplayer.audio.player.config.BufferingConfig
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.test.runTest
import org.w3c.dom.HTMLAudioElement
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.js.Promise
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Runs the MSE playback path in a real browser (Karma + Chromium). Guards the regressions that
 * only surface at runtime: endOfStream/duration state errors, the reported duration shrinking to
 * the buffered window while scrubbing, and segments being requested more than once.
 */
class SegmentedMediaSourcePlaybackTest {
    private var cachedMp3: ByteArray? = null

    private suspend fun loadMp3(): ByteArray {
        cachedMp3?.let { return it }
        // requests issued in the first seconds after page load can be dropped by the browser, so
        // let the initial loads settle before fetching the resource
        tick(5000)
        repeat(3) {
            try {
                val response = window.fetch("/base/test-resources/sample.mp3", js("{}")).await()
                assertTrue(response.ok, "failed to load sample.mp3 resource: HTTP ${response.status}")
                val buffer = response.arrayBuffer().await()
                val bytes: dynamic = js("new Uint8Array(buffer)")
                val data = ByteArray(bytes.length as Int) { bytes[it] as Byte }
                cachedMp3 = data
                return data
            } catch (e: Throwable) {
                tick(1000)
            }
        }
        fail("failed to load sample.mp3 resource")
    }

    private suspend fun <T> Promise<T>.await(): T = suspendCancellableCoroutine { cont ->
        then(
            { value -> cont.resume(value) },
            { error -> cont.resumeWithException(error as Throwable) },
        )
    }

    private suspend fun segmentedTrack(
        segmentCount: Int,
        totalDuration: Duration,
        openCounts: MutableMap<Int, Int>,
    ): SegmentedAudioTrack {
        val bytes = loadMp3()
        val chunk = bytes.size / segmentCount
        val parts = (0 until segmentCount).map { index ->
            val from = index * chunk
            val to = if (index == segmentCount - 1) bytes.size else (index + 1) * chunk
            bytes.copyOfRange(from, to)
        }
        val segmentDuration = totalDuration / segmentCount
        return SegmentedAudioTrack(
            mimeType = MP3,
            duration = totalDuration,
            segments = parts.indices.map { AudioSegment(AudioSource.Url("segment-$it.mp3"), segmentDuration) },
            contentLength = bytes.size.toLong(),
            openSegment = { index ->
                openCounts[index] = (openCounts[index] ?: 0) + 1
                ByteArrayAudioStream(parts[index])
            },
        )
    }

    /** Real-time wait: a raw setTimeout is not virtualized by runTest, so browser events get turns. */
    private suspend fun tick(ms: Int) = suspendCancellableCoroutine<Unit> { cont ->
        window.setTimeout({ cont.resume(Unit) }, ms)
    }

    private suspend fun await(timeoutMs: Int = 20_000, predicate: () -> Boolean) {
        repeat(timeoutMs / 25) {
            if (predicate()) return
            tick(25)
        }
        if (!predicate()) fail("timed out after ${timeoutMs}ms")
    }

    private class Harness(
        val element: HTMLAudioElement,
        val scope: CoroutineScope,
        val errors: MutableList<Throwable>,
        val openCounts: MutableMap<Int, Int>,
        val playback: SegmentedMediaSourcePlayback,
    )

    private suspend fun harness(buffering: BufferingConfig, totalDuration: Duration = 2.seconds, segments: Int = 8): Harness {
        val element = document.createElement("audio") as HTMLAudioElement
        document.body?.appendChild(element)
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        val errors = mutableListOf<Throwable>()
        val openCounts = mutableMapOf<Int, Int>()
        val track = segmentedTrack(segments, totalDuration, openCounts)
        val playback = SegmentedMediaSourcePlayback(element, scope, buffering, onError = { cause -> errors += cause })
        playback.load(track)
        return Harness(element, scope, errors, openCounts, playback)
    }

    @Test
    fun fullAppendKeepsFullDurationAndEndsWithoutErrors() = runTest {
        val h = harness(BufferingConfig().apply {
            whilePlaying = 60.seconds
            whilePaused = 60.seconds
        })
        try {
            await { h.openCounts.size == 8 } // every segment fetched
            await { !h.element.duration.isNaN() && h.element.duration > 0 }
            assertEquals(2.0, h.element.duration, 0.5)
            assertTrue(h.errors.isEmpty(), "errors: ${h.errors}")

            // everything is buffered now, so seeking must not fetch anything again
            h.playback.seekTo(1.seconds)
            tick(300)
            assertEquals(2.0, h.element.duration, 0.5)
            assertEquals(8, h.openCounts.size)
            assertTrue(h.errors.isEmpty(), "errors: ${h.errors}")
        } finally {
            h.playback.stop()
            h.scope.cancel()
            h.element.remove()
        }
    }

    @Test
    fun sequenceModeKeepsBufferedContiguousWhenByteRateIsOnlyAnEstimate() = runTest {
        // declare double the real duration (~2.06s), so the byte rate derived from
        // contentLength/duration is half the real bitrate; per-chunk estimated timestamp offsets
        // would then leave a gap after every 64 KiB chunk
        val h = harness(
            BufferingConfig().apply {
                whilePlaying = 60.seconds
                whilePaused = 60.seconds
            },
            totalDuration = 4.seconds,
        )
        try {
            await { h.openCounts.size == 8 } // every segment fetched
            tick(3000) // let the appends finish
            val ranges = h.element.buffered
            assertTrue(ranges.length > 0, "nothing buffered")
            for (index in 1 until ranges.length) {
                val gap = ranges.start(index) - ranges.end(index - 1)
                assertTrue(gap < 0.05, "gap of ${gap}s between buffered ranges (fragmented at chunk boundary)")
            }
            assertTrue(h.errors.isEmpty(), "errors: ${h.errors}")
        } finally {
            h.playback.stop()
            h.scope.cancel()
            h.element.remove()
        }
    }

    @Test
    fun scrubbingDoesNotShrinkDurationRefetchSegmentsOrThrow() = runTest {
        val h = harness(BufferingConfig().apply {
            whilePlaying = 1.seconds
            whilePaused = 500.milliseconds
        })
        try {
            await { h.element.buffered.length > 0 }
            await { !h.element.duration.isNaN() && h.element.duration > 0 }
            assertEquals(2.0, h.element.duration, 0.5)

            // scrub back and forth; each seek supersedes the previous append job
            for (position in listOf(300.milliseconds, 1500.milliseconds, 600.milliseconds, 1800.milliseconds, 200.milliseconds)) {
                h.playback.seekTo(position)
                tick(30)
            }
            tick(700) // let the current append job settle

            assertTrue(h.errors.isEmpty(), "errors: ${h.errors.joinToString()}")
            assertEquals(2.0, h.element.duration, 0.5)
            assertTrue(
                h.openCounts.values.all { it <= 1 },
                "segments requested more than once: " + h.openCounts.entries.joinToString { "seg${it.key}=${it.value}" },
            )
        } finally {
            h.playback.stop()
            h.scope.cancel()
            h.element.remove()
        }
    }
}
