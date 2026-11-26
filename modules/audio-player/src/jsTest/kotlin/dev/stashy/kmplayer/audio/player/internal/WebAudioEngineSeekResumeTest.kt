package dev.stashy.kmplayer.audio.player.internal

import dev.stashy.kmplayer.audio.core.data.AudioMimeType.Companion.MP3
import dev.stashy.kmplayer.audio.core.data.AudioSegment
import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.stream.ByteArrayAudioStream
import dev.stashy.kmplayer.audio.core.track.SegmentedAudioTrack
import dev.stashy.kmplayer.audio.player.config.AudioPlayerConfig
import kotlinx.browser.window
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.test.runTest
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.js.Promise
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Reproduces the reported web regression: seeking a segmented (MSE) track to an unbuffered
 * position stalls playback and pressing play does not resume it.
 */
class WebAudioEngineSeekResumeTest {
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

    private suspend fun tick(ms: Int) = suspendCancellableCoroutine<Unit> { cont ->
        window.setTimeout({ cont.resume(Unit); null }, ms)
    }

    private suspend fun await(predicate: () -> Boolean, description: String = "", timeoutMs: Int = 15_000) {
        repeat(timeoutMs / 25) {
            if (predicate()) return
            tick(25)
        }
        if (!predicate()) fail("timed out after ${timeoutMs}ms waiting for $description")
    }

    private suspend fun segmentedTrack(bytes: ByteArray, segments: Int = 4): SegmentedAudioTrack {
        val total = (bytes.size * 8 / 128_000.0).seconds
        return SegmentedAudioTrack(
            mimeType = MP3,
            duration = total,
            segments = (0 until segments).map { AudioSegment(AudioSource.Url("seg-$it.mp3"), total / segments) },
            contentLength = bytes.size.toLong(),
            openSegment = { index ->
                val chunk = bytes.size / segments
                val from = index * chunk
                val to = if (index == segments - 1) bytes.size else (index + 1) * chunk
                ByteArrayAudioStream(bytes.copyOfRange(from, to))
            },
        )
    }

    @Test
    fun seekToUnbufferedPositionResumesPlayback() = runTest {
        val bytes = loadMp3()
        val engine = WebAudioEngine(AudioPlayerConfig().apply {
            buffering.whilePlaying = 500.milliseconds
            buffering.whilePaused = 250.milliseconds
        })
        try {
            engine.load(segmentedTrack(bytes))
            engine.play()
            await({ engine.state.value == EngineState.Playing }, "initial Playing")
            await({ engine.position.value > 300.milliseconds }, "position advancing")

            // 1.5s is beyond the ~0.5s buffered window, so the seek takes the reopen path
            engine.seekTo(1500.milliseconds)
            await(
                { engine.state.value == EngineState.Playing && engine.position.value > 1500.milliseconds },
                "resume after seek (state=${engine.state.value}, position=${engine.position.value})",
            )

            engine.pause()
            await({ engine.state.value == EngineState.Paused }, "Paused")
            engine.play()
            await({ engine.state.value == EngineState.Playing }, "resume after pause")
        } finally {
            engine.release()
        }
    }
}
