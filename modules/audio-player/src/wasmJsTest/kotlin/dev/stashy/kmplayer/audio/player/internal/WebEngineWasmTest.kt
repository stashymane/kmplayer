package dev.stashy.kmplayer.audio.player.internal

import dev.stashy.kmplayer.audio.core.AudioLoader
import dev.stashy.kmplayer.audio.core.data.AudioMimeType.Companion.MP3
import dev.stashy.kmplayer.audio.core.data.AudioSegment
import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.stream.AudioStream
import dev.stashy.kmplayer.audio.core.track.SegmentedAudioTrack
import dev.stashy.kmplayer.audio.core.track.StreamingAudioTrack
import dev.stashy.kmplayer.audio.player.AudioPlayer
import dev.stashy.kmplayer.audio.playlist.AudioPlaylist
import dev.stashy.kmplayer.audio.loader.asAudioLoader
import dev.stashy.kmplayer.audio.playlist.asQueue
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.test.runTest
import kotlin.coroutines.resume
import kotlin.test.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Replicates the wasm sample's play flow (AudioPlayer + playlist queue + network-like suspending
 * source) to catch main-thread freezes on wasmJs that the FakeEngine-based common tests cannot reach.
 */
class WebEngineWasmTest {
    /** 80 MPEG-1 Layer III frames at 128 kbps / 44.1 kHz (417 bytes each, zero payload) ≈ 2.09s. */
    private fun synthMp3(frames: Int = 80): ByteArray {
        val frame = ByteArray(417)
        frame[0] = 0xFF.toByte()
        frame[1] = 0xFB.toByte()
        frame[2] = 0x90.toByte()
        frame[3] = 0x00.toByte()
        return ByteArray(frames * frame.size) { frame[it % frame.size] }
    }

    /** Serves [data] in small chunks with a delay between reads, like a network stream. */
    private class SlowSource(private val data: ByteArray, private var offset: Long) : AudioStream {
        override suspend fun readAtMostTo(dst: ByteArray, startIndex: Int, endIndex: Int): Int {
            if (offset >= data.size) return -1
            delay(5.milliseconds)
            val count = minOf(endIndex - startIndex, 4096, (data.size - offset).toInt())
            data.copyInto(dst, startIndex, offset.toInt(), offset.toInt() + count)
            offset += count
            return count
        }

        override fun close() {}
    }

    /** Real-time wait: a raw setTimeout is not virtualized by runTest, so browser events get turns. */
    private suspend fun tick(ms: Int) = suspendCancellableCoroutine<Unit> { cont ->
        window.setTimeout({ cont.resume(Unit); null }, ms)
    }

    @Test
    fun samplePlayFlowDoesNotFreeze() = runTest {
        val bytes = synthMp3()
        val loader = object : AudioLoader {
            override suspend fun open(source: AudioSource, offset: Long): AudioStream = SlowSource(bytes, offset)
            override suspend fun metadata(source: AudioSource): AudioLoader.Metadata =
                AudioLoader.Metadata(mimeType = MP3, contentLength = bytes.size.toLong(), supportsRanges = true)
        }
        val player = AudioPlayer(this) {
            buffering { tracksAhead = 1 }
        }
        try {
            val playlist = AudioPlaylist(listOf(AudioSource.of("fake://track.mp3")))
            val queue = playlist.asQueue(player, loader)
            player.play(queue)
            tick(3000)
            println("state after play: ${player.state.value}")
        } finally {
            player.close()
        }
    }

    @Test
    fun realHttpPlayFlowDoesNotFreeze() = runTest {
        // requests issued in the first seconds after page load can be dropped by the browser, so
        // let the initial loads settle before the player starts fetching
        tick(5000)
        val loader = io.ktor.client.HttpClient().asAudioLoader()
        val player = AudioPlayer(this)
        try {
            val playlist = AudioPlaylist(listOf(AudioSource.of("http://localhost:9876/base/test-resources/sample.mp3")))
            val queue = playlist.asQueue(player, loader)
            player.play(queue)
            tick(4000)
            println("http state after play: ${player.state.value}")
        } finally {
            player.close()
        }
    }

    @Test
    fun realHlsPlayFlowDoesNotFreeze() = runTest {
        tick(5000)
        val loader = io.ktor.client.HttpClient().asAudioLoader()
        val player = AudioPlayer(this)
        var wd = 0
        val watchdog = window.setInterval({ wd++; println("wd $wd"); null }, 500)
        try {
            val playlist = AudioPlaylist(
                listOf(AudioSource.of("http://localhost:9876/base/test-resources/cyberworld-2/segments/playlist.m3u8"))
            )
            val queue = playlist.asQueue(player, loader)
            player.play(queue)
            tick(6000)
            println("hls state after play: ${player.state.value}, position: ${player.position.value}, duration: ${player.duration.value}")
            player.seekTo(100.seconds)
            tick(4000)
            println("hls state after seek: ${player.state.value}, position: ${player.position.value}")
            player.seekTo(20.seconds)
            tick(4000)
            println("hls state after back-seek: ${player.state.value}, position: ${player.position.value}")
            tick(4000)
            println("hls state later: ${player.state.value}, position: ${player.position.value}")
        } finally {
            player.close()
            println("closed")
            tick(1000)
            println("still alive after close")
            window.clearInterval(watchdog)
        }
    }

    @Test
    fun segmentedPlayFlowDoesNotFreeze() = runTest {
        val bytes = synthMp3(frames = 3800) // ≈ 100s of audio, ~1.6 MB
        val segmentCount = 100
        val chunk = bytes.size / segmentCount
        val parts = (0 until segmentCount).map { index ->
            val from = index * chunk
            val to = if (index == segmentCount - 1) bytes.size else (index + 1) * chunk
            bytes.copyOfRange(from, to)
        }
        val track = SegmentedAudioTrack(
            mimeType = MP3,
            duration = 100.seconds,
            segments = parts.indices.map { AudioSegment(AudioSource.Url("seg-$it.mp3"), 1.seconds) },
            contentLength = bytes.size.toLong(),
            openSegment = { index -> SlowSource(parts[index], 0) },
        )
        val player = AudioPlayer(this)
        var wd = 0
        val watchdog = window.setInterval({ wd++; println("wd $wd"); null }, 500)
        try {
            val playlist = AudioPlaylist(listOf(AudioSource.of("fake://playlist.m3u8")))
            val queue = playlist.asQueue(player, object : AudioLoader {
                override suspend fun load(source: AudioSource) = track
                override suspend fun open(source: AudioSource, offset: Long): AudioStream = SlowSource(bytes, offset)
            })
            player.play(queue)
            tick(5000)
            println("segmented state after play: ${player.state.value}, position: ${player.position.value}")
            player.seekTo(50.seconds)
            tick(3000)
            println("segmented state after seek: ${player.state.value}, position: ${player.position.value}")
            player.seekTo(10.seconds)
            tick(3000)
            println("segmented state after back-seek: ${player.state.value}, position: ${player.position.value}")
            tick(5000)
            println("segmented state later: ${player.state.value}, position: ${player.position.value}")
            println("closing")
        } finally {
            player.close()
            println("closed")
            tick(1000)
            println("still alive after close")
            window.clearInterval(watchdog)
        }
    }
}
