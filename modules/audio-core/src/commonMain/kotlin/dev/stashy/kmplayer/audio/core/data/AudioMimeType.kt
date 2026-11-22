package dev.stashy.kmplayer.audio.core.data

import kotlin.jvm.JvmInline

/** A MIME type of audio content. */
@JvmInline
public value class AudioMimeType(public val value: String) {
    public companion object {
        public val WAV: AudioMimeType = AudioMimeType("audio/wav")
        public val MP3: AudioMimeType = AudioMimeType("audio/mpeg")
        public val OGG: AudioMimeType = AudioMimeType("audio/ogg")
        public val FLAC: AudioMimeType = AudioMimeType("audio/flac")
        public val UNKNOWN: AudioMimeType = AudioMimeType("application/octet-stream")

        /**
         * Returns an estimated MIME type based on the file extension. Case-insensitive.
         */
        public fun fromExtension(extension: String): AudioMimeType = when (extension.lowercase()) {
            "mp3" -> MP3
            "wav" -> WAV
            "ogg" -> OGG
            "flac" -> FLAC
            else -> UNKNOWN
        }
    }
}

/**
 * Detects the audio mime type of this data from its leading bytes, or [AudioMimeType.UNKNOWN]
 * if no known signature is found.
 */
public fun ByteArray.peekMimeType(): AudioMimeType = when {
    size >= 12 && stringAt(0, 4) == "RIFF" && stringAt(8, 4) == "WAVE" -> WAV
    size >= 3 && stringAt(0, 3) == "ID3" -> MP3
    size >= 2 && this[0] == 0xFF.toByte() && (this[1].toInt() and 0xE0) == 0xE0 -> MP3
    size >= 4 && stringAt(0, 4) == "OggS" -> OGG
    size >= 4 && stringAt(0, 4) == "fLaC" -> FLAC
    else -> UNKNOWN
}

private fun ByteArray.stringAt(offset: Int, length: Int): String =
    buildString(length) {
        for (i in offset until offset + length) append(this@stringAt[i].toInt().toChar())
    }
