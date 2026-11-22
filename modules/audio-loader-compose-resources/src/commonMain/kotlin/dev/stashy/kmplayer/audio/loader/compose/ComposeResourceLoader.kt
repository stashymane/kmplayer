@file:OptIn(InternalResourceApi::class)

package dev.stashy.kmplayer.audio.loader.compose

import dev.stashy.kmplayer.audio.core.AudioLoader
import dev.stashy.kmplayer.audio.core.NoOpAudioLoader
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
        prefix + ComposeResourceAudioLoader.resourcePath(source.uri)

    private fun uri(source: AudioSource): String = resolveUri(path(source))

    override fun isSupported(source: AudioSource): Boolean = source.isComposeResource() &&
        runCatching { uri(source) }.isSuccess

    override suspend fun open(source: AudioSource, offset: Long): AudioStream {
        val delegate = delegateFor(source)
        return if (delegate != null) {
            delegate.open(AudioSource(uri(source)), offset)
        } else {
            ByteArrayAudioStream(readResourceBytes(path(source)), offset)
        }
    }

    override suspend fun metadata(source: AudioSource): AudioLoader.Metadata {
        val delegate = delegateFor(source)
        return if (delegate != null) {
            delegate.metadata(AudioSource(uri(source)))
        } else {
            AudioLoader.Metadata(
                contentLength = readResourceBytes(path(source)).size.toLong(),
                supportsRanges = true,
            )
        }
    }

    override fun url(source: AudioSource): String? = runCatching { uri(source) }
        .getOrNull()
        ?.takeIf { delegate.isSupported(AudioSource(it)) }

    private fun delegateFor(source: AudioSource): AudioLoader? {
        if (!source.isComposeResource()) throw UnsupportedAudioSourceException(source)
        val uri = AudioSource(uri(source))
        return delegate.takeIf { it.isSupported(uri) }
    }

    private fun AudioSource.isComposeResource(): Boolean =
        scheme == ComposeResourceAudioLoader.SCHEME
}

/** The loader Compose resource files are streamed through on this platform. */
internal expect fun composeResourceDelegate(): AudioLoader
