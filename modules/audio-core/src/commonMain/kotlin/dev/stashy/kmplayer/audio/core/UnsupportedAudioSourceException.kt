package dev.stashy.kmplayer.audio.core

import dev.stashy.kmplayer.audio.core.data.AudioSource

/** Thrown when no [AudioLoader] can handle [source]. */
public class UnsupportedAudioSourceException(
    public val source: AudioSource,
) : Exception("No AudioLoader can handle ${source.uri}")
