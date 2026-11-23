package dev.stashy.kmplayer.audio.core

import dev.stashy.kmplayer.audio.core.data.AudioMimeType
import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.data.HlsPlaylist
import dev.stashy.kmplayer.audio.core.stream.AudioStream
import dev.stashy.kmplayer.audio.core.track.AudioTrack
import dev.stashy.kmplayer.audio.core.track.StreamingAudioTrack

/**
 * Loads [AudioSource]s into [AudioTrack]s.
 */
public interface AudioLoader {
    /**
     * Whether this loader handles a given [source].
     */
    public fun isSupported(source: AudioSource): Boolean = true

    /**
     * Loads an audio source.
     *
     * Supports progressive and HLS sources.
     */
    public suspend fun load(source: AudioSource): AudioTrack {
        if (HlsPlaylist.isManifestUrl(source.url)) return loadHls(source)

        val metadata = metadata(source)
        if (metadata.mimeType?.isHls() == true) return loadHls(source)

        return StreamingAudioTrack(
            mimeType = metadata.mimeType ?: source.url.value.guessMimeType(),
            contentLength = metadata.contentLength,
            url = url(source),
            supportsRanges = metadata.supportsRanges,
            openStream = { offset -> open(source, offset) },
        )
    }

    /** Opens [source] as a stream starting at byte [offset]. */
    public suspend fun open(source: AudioSource, offset: Long = 0): AudioStream

    /** Returns metadata for [source], or defaults when it cannot be determined without reading content. */
    public suspend fun metadata(source: AudioSource): Metadata = Metadata()

    /** A URL that can play [source] natively, when one is available. */
    public fun url(source: AudioSource): String? = null

    /** Metadata that can be obtained without reading the complete source. */
    public data class Metadata(
        public val mimeType: AudioMimeType? = null,
        public val contentLength: Long? = null,
        public val supportsRanges: Boolean = false,
    )

    public companion object {
        /**
         * Combines [loaders] into a loader that queries them in the order they are defined: the
         * first loader that [supports][isSupported] a source handles it.
         *
         * A single loader is returned as-is.
         */
        public operator fun invoke(vararg loaders: AudioLoader): AudioLoader = when (loaders.size) {
            0 -> throw IllegalArgumentException("At least one loader is required")
            1 -> loaders[0]
            else -> CompositeAudioLoader(loaders.toList())
        }
    }
}

public object NoOpAudioLoader : AudioLoader {
    override fun isSupported(source: AudioSource): Boolean = false

    override suspend fun open(source: AudioSource, offset: Long): AudioStream =
        throw UnsupportedAudioSourceException(source)
}

private fun String.guessMimeType(): AudioMimeType =
    AudioMimeType.fromExtension(
        substringBefore('?').substringBefore('#').substringAfterLast('.')
    )
