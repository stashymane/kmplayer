package dev.stashy.kmplayer.audio.core

import dev.stashy.kmplayer.audio.core.data.AudioMimeType
import dev.stashy.kmplayer.audio.core.data.peekMimeType
import kotlin.test.Test
import kotlin.test.assertEquals

class AudioMimeTypeTest {
    @Test
    fun detectsWav() {
        val wav = ByteArray(12).apply {
            putAscii(0, "RIFF")
            putAscii(8, "WAVE")
        }
        assertEquals(AudioMimeType.WAV, wav.peekMimeType())
    }

    @Test
    fun detectsMp3Id3() {
        val mp3 = ByteArray(3).apply { putAscii(0, "ID3") }
        assertEquals(AudioMimeType.MP3, mp3.peekMimeType())
    }

    @Test
    fun detectsMp3FrameSync() {
        val mp3 = byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0x00)
        assertEquals(AudioMimeType.MP3, mp3.peekMimeType())
    }

    @Test
    fun unknownForGarbage() {
        assertEquals(AudioMimeType.UNKNOWN, byteArrayOf(1, 2, 3, 4).peekMimeType())
        assertEquals(AudioMimeType.UNKNOWN, ByteArray(0).peekMimeType())
    }

    private fun ByteArray.putAscii(offset: Int, value: String) {
        for (i in value.indices) this[offset + i] = value[i].code.toByte()
    }
}
