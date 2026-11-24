package dev.stashy.kmplayer.audio.player

import dev.stashy.kmplayer.audio.player.internal.Mp3Decoder
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayInputStream
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class Mp3DecoderTest {
    /**
     * Regression: seeking lands at a byte-estimated offset, and resync then scans garbage that
     * can contain a false frame sync whose computed frame length exceeds the pushback buffer
     * (FF E4 E8 00 parses as MPEG 2.5 Layer II, 160 kbps @ 8 kHz → a 2880-byte "frame"), making
     * `PushbackInputStream.unread` throw "Push back buffer is full" and fail the seek.
     */
    @Test
    fun seekResyncSurvivesFalseSyncWithHugeFrameLength() = runBlocking {
        val sample = javaClass.getResourceAsStream("/sample.mp3")!!.use { it.readBytes() }
        // false sync claiming a 2880-byte frame, followed by filler
        val garbage = byteArrayOf(0xFF.toByte(), 0xE4.toByte(), 0xE8.toByte(), 0x00) + ByteArray(6000)
        val decoder = Mp3Decoder(
            open = { ByteArrayInputStream(garbage) },
            initial = ByteArrayInputStream(sample.copyOfRange(0, 4096)),
            contentLength = 160_000L,
            supportsRanges = true,
            declaredDuration = 10.seconds,
            byteRate = 16_000.0,
        )

        // byteRate puts the byte-estimated seek start at 5s * 16000 B/s - 4096 > 0, so resync runs
        val actual = decoder.seekTo(5.seconds)

        assertTrue(actual > 4.seconds && actual < 5.seconds, "unexpected seek result: $actual")
        decoder.close()
    }

    /**
     * Regression: a byte-estimated seek can land next to a false frame sync inside MP3 payload
     * data. The false header claims Layer I, and decoding its garbage allocation (15) crashes
     * JLayer with "Index 15 out of bounds for length 15". Resync must reject it because it does
     * not match the stream's real frame format, and playback must continue with real frames.
     */
    @Test
    fun seekPastFalseLayerSyncSkipsItAndKeepsDecoding() = runBlocking {
        val sample = javaClass.getResourceAsStream("/sample.mp3")!!.use { it.readBytes() }
        // false sync: MPEG 1 Layer I header whose payload repeats a valid frame header, so both
        // the resync lookahead and JLayer's next-frame check see a sync; the first payload bits
        // read as Layer I allocation 15, which is out of JLayer's table range
        val falseFrame = byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x10, 0x00) +
            ByteArray(44) { byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0x64.toByte())[it % 4] }
        val insertAt = 8192
        val crafted = sample.copyOfRange(0, insertAt) + falseFrame + sample.copyOfRange(insertAt, sample.size)
        val decoder = Mp3Decoder(
            open = { offset -> ByteArrayInputStream(crafted, offset.toInt(), crafted.size - offset.toInt()) },
            initial = java.io.ByteArrayInputStream(crafted),
            contentLength = null,
            supportsRanges = true,
            declaredDuration = 20.seconds,
            byteRate = 1000.0,
        )

        // byteRate 1000 B/s -> seek target 12288 ms lands the byte-estimated start exactly on the false sync
        decoder.seekTo(12288.milliseconds)

        val buffer = ByteArray(8192)
        val read = decoder.read(buffer)
        assertTrue(read > 0, "decoder stopped after seeking past a false sync")
        decoder.close()
    }
}
