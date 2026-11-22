package dev.stashy.kmplayer.audio.player

import dev.stashy.kmplayer.audio.player.internal.WavDecoder
import java.io.ByteArrayInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.runBlocking

class WavDecoderTest {
    private fun opener(wav: ByteArray): suspend (Long) -> java.io.InputStream = { offset ->
        val from = offset.coerceIn(0L, wav.size.toLong()).toInt()
        ByteArrayInputStream(wav, from, wav.size - from)
    }

    @Test
    fun parsesHeaderAndReportsDuration() = runBlocking {
        val wav = synthesizeWav(sampleRate = 8000, durationMs = 200)
        val decoder = WavDecoder(opener(wav), ByteArrayInputStream(wav))
        assertEquals(200.milliseconds, decoder.duration)
        assertEquals(8000f, decoder.format.sampleRate)
        assertEquals(1, decoder.format.channels)
        assertEquals(16, decoder.format.sampleSizeInBits)
        decoder.close()
    }

    @Test
    fun readsAllPcmDataThenEof() = runBlocking {
        val wav = synthesizeWav(sampleRate = 8000, durationMs = 100)
        val decoder = WavDecoder(opener(wav), ByteArrayInputStream(wav))
        val chunks = mutableListOf<ByteArray>()
        val buffer = ByteArray(512)
        while (true) {
            val read = decoder.read(buffer)
            if (read < 0) break
            chunks += buffer.copyOf(read)
        }
        val all = chunks.fold(ByteArray(0)) { acc, chunk -> acc + chunk }
        assertEquals(wav.size - 44, all.size)
        assertEquals(wav.copyOfRange(44, wav.size).toList(), all.toList())
        assertEquals(-1, decoder.read(buffer))
        decoder.close()
    }

    @Test
    fun seekAlignsToFrameAndReadsRemainder() = runBlocking {
        val wav = synthesizeWav(sampleRate = 8000, durationMs = 200)
        val decoder = WavDecoder(opener(wav), ByteArrayInputStream(wav))
        val reached = decoder.seekTo(100.milliseconds)
        assertEquals(100.milliseconds, reached)

        val buffer = ByteArray(4096)
        var total = 0
        while (true) {
            val read = decoder.read(buffer)
            if (read < 0) break
            total += read
        }
        // half of the 400-byte... data chunk: 200ms * 16000 B/s = 3200 bytes, half = 1600
        assertEquals(1600, total)
        decoder.close()
    }

    @Test
    fun rejectsNonWavData() = runBlocking {
        val garbage = ByteArray(64) { it.toByte() }
        try {
            WavDecoder(opener(garbage), ByteArrayInputStream(garbage))
            assertTrue(false, "expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }
}
