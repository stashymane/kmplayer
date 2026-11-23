package dev.stashy.kmplayer.audio.player

import dev.stashy.kmplayer.audio.player.internal.Mp3Decoder
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayInputStream
import kotlin.test.Test
import kotlin.test.assertTrue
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
}
