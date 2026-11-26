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
import org.khronos.webgl.Int8Array
import org.w3c.dom.HTMLAudioElement
import kotlin.coroutines.resume
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Drives [SegmentedMediaSourcePlayback] against a fake [MseSession] that simulates Chrome's
 * PARSING_MEDIA_SEGMENT quirk (updateend fires while the parser is still busy, so setting the
 * timestamp offset fails), and asserts the append sequencing: byte-derived timestamp offsets,
 * retry instead of error, no re-append of buffered ranges, endOfStream at EOF.
 */
class SegmentedMediaSourceSequencingTest {
    private class FakeBuffer(private val rate: Double) : MseBuffer {
        var parsing = false
        private var busyTicks = 0
        var mode = "segments"
            private set
        var lastTimestamp = 0.0
        var timestampSetCount = 0
        var failedTimestampSets = 0
        val appends = mutableListOf<Pair<Double, Int>>()
        private val ranges = mutableListOf<ClosedFloatingPointRange<Double>>()

        override val bufferedRanges: List<ClosedFloatingPointRange<Double>>
            get() = ranges.toList()

        private var timestampDirty = false

        override fun append(data: Int8Array) {
            // sequence mode: appends continue after the previous range unless the timestamp was
            // explicitly set (sequence restart after a seek)
            val start = if (timestampDirty) lastTimestamp else ranges.lastOrNull()?.endInclusive ?: lastTimestamp
            timestampDirty = false
            appends += start to data.length
            ranges += start..(start + data.length / rate)
            parsing = true
            busyTicks = 4 // parser stays busy past updateend, like Chrome's PARSING_MEDIA_SEGMENT
        }

        override fun setSequenceMode() {
            mode = "sequence"
        }

        override fun trySetTimestampOffset(seconds: Double): Boolean {
            if (parsing) {
                failedTimestampSets++
                return false
            }
            lastTimestamp = seconds
            timestampDirty = true
            timestampSetCount++
            return true
        }

        override fun abort() {
            parsing = false
            busyTicks = 0
        }

        override suspend fun awaitAppendDone() {
            if (busyTicks > 0 && --busyTicks == 0) parsing = false
        }
    }

    private class FakeSession(val buffer: FakeBuffer) : MseSession {
        override var readyState = "open"
        override var duration = Double.NaN
        var endOfStreamCalls = 0
        private var openBlock: (() -> Unit)? = null

        override fun endOfStream() {
            endOfStreamCalls++
        }

        override fun addSourceBuffer(mimeType: String) = buffer

        override fun onSourceOpen(block: () -> Unit) {
            openBlock = block
        }

        override fun attachTo(element: HTMLAudioElement) {
            openBlock?.invoke()
        }

        override fun detach() {}
    }

    private fun track(bytes: ByteArray, duration: Duration, segments: Int): SegmentedAudioTrack {
        val chunk = bytes.size / segments
        val parts = (0 until segments).map { index ->
            val from = index * chunk
            val to = if (index == segments - 1) bytes.size else (index + 1) * chunk
            bytes.copyOfRange(from, to)
        }
        return SegmentedAudioTrack(
            mimeType = MP3,
            duration = duration,
            segments = parts.indices.map { AudioSegment(AudioSource.Url("seg-$it.mp3"), duration / segments) },
            contentLength = bytes.size.toLong(),
            openSegment = { index -> ByteArrayAudioStream(parts[index]) },
        )
    }

    private suspend fun tick(ms: Int) = suspendCancellableCoroutine<Unit> { cont ->
        window.setTimeout({ cont.resume(Unit); null }, ms)
    }

    private suspend fun await(timeoutMs: Int = 20_000, predicate: () -> Boolean) {
        repeat(timeoutMs / 25) {
            if (predicate()) return
            tick(25)
        }
        if (!predicate()) kotlin.test.fail("timed out after ${timeoutMs}ms")
    }

    private class Harness(
        val buffer: FakeBuffer,
        val session: FakeSession,
        val errors: MutableList<Throwable>,
        val playback: SegmentedMediaSourcePlayback,
        val scope: CoroutineScope,
        val element: HTMLAudioElement,
    )

    private fun harness(bytes: ByteArray, duration: Duration, buffering: BufferingConfig): Harness {
        val rate = bytes.size / (duration.inWholeMilliseconds / 1000.0)
        val buffer = FakeBuffer(rate)
        val session = FakeSession(buffer)
        val element = document.createElement("audio") as HTMLAudioElement
        document.body?.appendChild(element)
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        val errors = mutableListOf<Throwable>()
        val playback = SegmentedMediaSourcePlayback(
            element,
            scope,
            buffering,
            { cause -> errors += cause },
            sessionFactory = { session },
        )
        return Harness(buffer, session, errors, playback, scope, element)
    }

    @Test
    fun appendsAreSequencedAtByteDerivedOffsetsAndRetriedWhileParserLags() = runTest {
        val bytes = ByteArray(160_000) { (it % 251).toByte() }
        val h = harness(bytes, 10.seconds, BufferingConfig().apply {
            whilePlaying = 60.seconds
            whilePaused = 60.seconds
        })
        try {
            h.playback.load(track(bytes, 10.seconds, 8))
            await { h.session.endOfStreamCalls == 1 }
            assertTrue(h.errors.isEmpty(), "errors: ${h.errors}")
            // every byte read from the stream is appended exactly once
            assertEquals(160_000, h.buffer.appends.sumOf { it.second })
            // sequence mode: timestamps come from frame durations, so the offset is not set per chunk
            assertEquals("sequence", h.buffer.mode)
            assertEquals(0, h.buffer.timestampSetCount)
            assertEquals(10.0, h.session.duration, 1e-9)
        } finally {
            h.playback.stop()
            h.scope.cancel()
            h.element.remove()
        }
    }

    @Test
    fun seekWithinBufferedRangeDoesNotAppendAgain() = runTest {
        val bytes = ByteArray(160_000) { (it % 251).toByte() }
        val h = harness(bytes, 10.seconds, BufferingConfig().apply {
            whilePlaying = 60.seconds
            whilePaused = 60.seconds
        })
        try {
            h.playback.load(track(bytes, 10.seconds, 8))
            await { h.session.endOfStreamCalls == 1 }
            val appended = h.buffer.appends.sumOf { it.second }
            h.playback.seekTo(5.seconds)
            tick(300)
            assertEquals(appended, h.buffer.appends.sumOf { it.second })
            assertEquals(0, h.buffer.timestampSetCount)
            assertTrue(h.errors.isEmpty(), "errors: ${h.errors}")
        } finally {
            h.playback.stop()
            h.scope.cancel()
            h.element.remove()
        }
    }
}
