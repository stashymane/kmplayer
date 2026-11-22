package dev.stashy.kmplayer.audio.player

import dev.stashy.kmplayer.audio.core.data.AudioMimeType

/** Thrown when an audio file's format is not supported by the platform player. */
public class UnsupportedAudioFormatException(public val mimeType: AudioMimeType) :
    Exception("Unsupported audio format: $mimeType")
