@file:OptIn(InternalResourceApi::class)

package dev.stashy.kmplayer.audio.loader.compose

import dev.stashy.kmplayer.audio.core.AudioLoader
import dev.stashy.kmplayer.audio.core.UnsupportedAudioSourceException
import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.stream.AudioStream
import dev.stashy.kmplayer.audio.core.stream.ByteArrayAudioStream
import org.jetbrains.compose.resources.InternalResourceApi
import org.jetbrains.compose.resources.getResourceUri
import org.jetbrains.compose.resources.readResourceBytes

/**
 * An [AudioLoader] for Compose resources under [prefix], handling `compose-resource://` URIs.
 *
 * Content is streamed through [delegate] when it supports the resource's platform URI (a file on
 * JVM/Android, an HTTP URL on web) and served from memory otherwise.
 */
internal class ComposeResourceLoader(
    private val prefix: String = "",
    private val delegate: AudioLoader = composeResourceDelegate(),
    private val resolveUri: (path: String) -> String = ::getResourceUri,
) : AudioLoader {
    private fun path(source: AudioSource): String =
        prefix + ComposeResourceAudioLoader.resourcePath(source.url.value)

    private fun uri(source: AudioSource): String = resolveUri(path(source))

    override fun isSupported(source: AudioSource): Boolean = source.isComposeResource() &&
            runCatching { uri(source) }.isSuccess

    override suspend fun open(source: AudioSource, offset: Long): AudioStream {
        val delegate = delegateFor(source)
        return delegate?.open(resolve(source), offset) ?: ByteArrayAudioStream(readResourceBytes(path(source)), offset)
    }

    override suspend fun metadata(source: AudioSource): AudioLoader.Metadata {
        val delegate = delegateFor(source)
        return delegate?.metadata(resolve(source))
            ?: AudioLoader.Metadata(
                contentLength = readResourceBytes(path(source)).size.toLong(),
                supportsRanges = true,
            )
    }

    /** [source] with its URL resolved to the platform resource, keeping its [AudioSource.key]. */
    private fun resolve(source: AudioSource): AudioSource =
        source.copy(url = AudioSource.Url(uri(source)))

    override fun url(source: AudioSource): String? = runCatching { uri(source) }
        .getOrNull()
        ?.takeIf { delegate.isSupported(resolve(source)) }

    private fun delegateFor(source: AudioSource): AudioLoader? {
        if (!source.isComposeResource()) throw UnsupportedAudioSourceException(source)
        val resolved = resolve(source)
        return delegate.takeIf { it.isSupported(resolved) }
    }

    private fun AudioSource.isComposeResource(): Boolean =
        url.scheme == ComposeResourceAudioLoader.SCHEME
}

/** The loader Compose resource files are streamed through on this platform. */
internal expect fun composeResourceDelegate(): AudioLoader
