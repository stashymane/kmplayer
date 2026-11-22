package dev.stashy.kmplayer.audio.loader

import dev.stashy.kmplayer.audio.core.AudioLoader
import dev.stashy.kmplayer.audio.core.UnsupportedAudioSourceException
import dev.stashy.kmplayer.audio.core.data.AudioMimeType
import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.stream.AudioStream
import dev.stashy.kmplayer.audio.loader.internal.ChannelAudioStream
import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.coroutines.cancel

/**
 * Ktor-backed [AudioLoader] that fetches streams via HTTP.
 *
 * Scheme-less (relative) sources are resolved against [baseUrl] like a browser resolves a
 * relative link against the current page; without [baseUrl] the current page URL is used on web.
 *
 * @param baseUrl base URL for resolving scheme-less (relative) sources
 * @param relativePaths whether to handle scheme-less (relative) sources at all
 *
 * @see asAudioLoader
 */
public class HttpAudioLoader(
    private val client: HttpClient,
    private val baseUrl: String? = null,
    private val relativePaths: Boolean = true,
) : AudioLoader {
    private fun absoluteUrl(source: AudioSource): String? = when {
        source.scheme.isNotEmpty() -> source.uri
        relativePaths -> (baseUrl ?: currentPageUrl())?.let { resolveUrl(it.asDocumentUrl(), source.uri) }
        else -> null
    }

    override fun isSupported(source: AudioSource): Boolean = when (source.scheme) {
        "http", "https" -> true
        "" -> absoluteUrl(source) != null
        else -> false
    }

    override suspend fun open(source: AudioSource, offset: Long): AudioStream =
        client.openAudioStream(
            absoluteUrl(source) ?: throw UnsupportedAudioSourceException(source),
            offset,
        )

    override suspend fun metadata(source: AudioSource): AudioLoader.Metadata {
        val url = absoluteUrl(source) ?: throw UnsupportedAudioSourceException(source)
        val probe = client.get(url) { header(HttpHeaders.Range, "bytes=0-0") }
        try {
            val partial = probe.status == HttpStatusCode.PartialContent
            return AudioLoader.Metadata(
                mimeType = probe.contentType()?.toAudioMimeType(),
                contentLength = probe.rangeContentLength()
                    ?: if (partial) null else probe.contentLength(),
                supportsRanges = partial || probe.headers[HttpHeaders.AcceptRanges]
                    ?.equals("bytes", ignoreCase = true) == true,
            )
        } finally {
            releaseQuietly(probe)
        }
    }

    override fun url(source: AudioSource): String? = absoluteUrl(source)
}

/**
 * Creates an [AudioLoader] that streams [AudioSource]s over HTTP with this client.
 *
 * @param baseUrl base URL for resolving scheme-less (relative) sources, like a browser resolves
 * them against the current page. Defaults to the current page URL on web platforms.
 * @param relativePaths whether to handle scheme-less (relative) sources at all
 */
public fun HttpClient.asAudioLoader(
    baseUrl: String? = null,
    relativePaths: Boolean = true,
): AudioLoader = HttpAudioLoader(this, baseUrl, relativePaths)

/**
 * Treats a document URL as a directory when it has no file component: a page served at
 * `http://host/app` (no trailing slash) resolves `media/a.mp3` to `http://host/app/media/a.mp3`,
 * not to `http://host/media/a.mp3`.
 */
/**
 * Treats a document URL without a file component as a directory: a page served at
 * `http://host/app` (no trailing slash) resolves `media/a.mp3` to `http://host/app/media/a.mp3`,
 * not to `http://host/media/a.mp3`.
 */
private fun String.asDocumentUrl(): String {
    val authorityEnd = indexOf("://").takeIf { it >= 0 }?.let { scheme ->
        (scheme + 3 until length).firstOrNull { this[it] == '/' }
    } ?: return this
    val fileEnd = indexOfAny(charArrayOf('?', '#')).takeIf { it > authorityEnd } ?: length
    val hasFileComponent = lastIndexOf('/', fileEnd - 1) > authorityEnd
    return if (hasFileComponent) this else substring(0, fileEnd) + "/" + substring(fileEnd)
}

/**
 * Opens [uri] as an [AudioStream], starting at byte [offset].
 */
public suspend fun HttpClient.openAudioStream(uri: String, offset: Long = 0): AudioStream {
    val response = get(uri) {
        if (offset > 0) header(HttpHeaders.Range, "bytes=$offset-")
    }
    return response.toAudioStream()
}

private suspend fun HttpResponse.toAudioStream(): AudioStream =
    ChannelAudioStream(bodyAsChannel()) { val _ = runCatching { cancel(null) } }

private suspend fun releaseQuietly(response: HttpResponse) {
    val _ = runCatching { response.bodyAsChannel().cancel(null) }
    val _ = runCatching { response.cancel(null) }
}

private fun HttpResponse.rangeContentLength(): Long? = headers[HttpHeaders.ContentRange]
    ?.substringAfterLast('/')
    ?.takeIf { it != "*" }
    ?.toLongOrNull()

private fun ContentType.toAudioMimeType(): AudioMimeType =
    AudioMimeType(toString().substringBefore(';'))
