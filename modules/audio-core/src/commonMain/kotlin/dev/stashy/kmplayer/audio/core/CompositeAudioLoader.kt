package dev.stashy.kmplayer.audio.core

import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.stream.AudioStream

/**
 * An [AudioLoader] that routes each [AudioSource] to the first entry in [loaders] whose
 * [AudioLoader.isSupported] accepts it.
 */
public class CompositeAudioLoader(
    public val loaders: List<AudioLoader>,
) : AudioLoader {
    init {
        require(loaders.isNotEmpty()) { "CompositeAudioLoader requires at least one loader" }
    }

    override fun isSupported(source: AudioSource): Boolean = loaders.any { it.isSupported(source) }

    override suspend fun open(source: AudioSource, offset: Long): AudioStream =
        select(source).open(source, offset)

    override suspend fun metadata(source: AudioSource): AudioLoader.Metadata =
        select(source).metadata(source)

    override fun url(source: AudioSource): String? = select(source).url(source)

    private fun select(source: AudioSource): AudioLoader =
        loaders.firstOrNull { it.isSupported(source) }
            ?: throw UnsupportedAudioSourceException(source)
}
