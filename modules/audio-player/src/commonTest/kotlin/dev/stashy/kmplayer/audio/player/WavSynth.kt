package dev.stashy.kmplayer.audio.player

import kotlin.math.PI
import kotlin.math.sin

/** Synthesizes a 16-bit PCM mono WAV file (no binary assets needed in tests). */
fun synthesizeWav(sampleRate: Int = 8000, durationMs: Int = 200, frequency: Double = 440.0): ByteArray {
    val samples = sampleRate * durationMs / 1000
    val dataSize = samples * 2
    val wav = ByteArray(44 + dataSize)

    fun putAscii(offset: Int, value: String) {
        for (i in value.indices) wav[offset + i] = value[i].code.toByte()
    }
    fun putInt(offset: Int, value: Int) {
        wav[offset] = value.toByte()
        wav[offset + 1] = (value shr 8).toByte()
        wav[offset + 2] = (value shr 16).toByte()
        wav[offset + 3] = (value shr 24).toByte()
    }
    fun putShort(offset: Int, value: Int) {
        wav[offset] = value.toByte()
        wav[offset + 1] = (value shr 8).toByte()
    }

    putAscii(0, "RIFF")
    putInt(4, 36 + dataSize)
    putAscii(8, "WAVE")
    putAscii(12, "fmt ")
    putInt(16, 16) // fmt chunk size
    putShort(20, 1) // PCM
    putShort(22, 1) // mono
    putInt(24, sampleRate)
    putInt(28, sampleRate * 2) // byte rate
    putShort(32, 2) // block align
    putShort(34, 16) // bits per sample
    putAscii(36, "data")
    putInt(40, dataSize)

    for (i in 0 until samples) {
        val t = i.toDouble() / sampleRate
        val sample = (sin(2 * PI * frequency * t) * Short.MAX_VALUE * 0.5).toInt()
        putShort(44 + 2 * i, sample)
    }
    return wav
}
