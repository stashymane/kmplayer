package dev.stashy.kmplayer.audio.loader.resources

import dev.stashy.kmplayer.audio.core.AudioLoader
import dev.stashy.kmplayer.audio.core.UnsupportedAudioSourceException
import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.stream.AudioStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream

internal actual fun resourceAudioLoader(prefix: String): AudioLoader = ClasspathAudioLoader(prefix)

/** [resourceAudioLoader] with an explicit [classLoader], e.g. for tests. */
internal fun resourceAudioLoader(prefix: String, classLoader: ClassLoader): AudioLoader =
    ClasspathAudioLoader(prefix, classLoader)

/**
 * Loads `resource://` URIs from the JVM classpath, optionally under [prefix].
 *
 * Only sources whose URI uses the [RESOURCE_SCHEME] scheme and that resolve to an existing
 * classpath resource are [handled][AudioLoader.isSupported]; everything else is skipped.
 */
public class ClasspathAudioLoader(
    private val prefix: String = "",
    private val classLoader: ClassLoader = ClasspathAudioLoader::class.java.classLoader,
) : AudioLoader {
    private fun path(source: AudioSource): String = prefix + ResourceAudioLoader.resourcePath(source.url.value)

    private fun resourceUrl(source: AudioSource) =
        classLoader.getResource(path(source)) ?: throw UnsupportedAudioSourceException(source)

    override fun isSupported(source: AudioSource): Boolean =
        source.url.scheme == ResourceAudioLoader.SCHEME && classLoader.getResource(path(source)) != null

    override suspend fun open(source: AudioSource, offset: Long): AudioStream = withContext(Dispatchers.IO) {
        resourceUrl(source).openConnection().getInputStream()
            .apply { skipNBytes(offset) }
            .asAudioStream()
    }

    override suspend fun metadata(source: AudioSource): AudioLoader.Metadata = withContext(Dispatchers.IO) {
        val connection = resourceUrl(source).openConnection()
        AudioLoader.Metadata(
            contentLength = connection.contentLengthLong.takeIf { it >= 0 },
            supportsRanges = true,
        )
    }

    override fun url(source: AudioSource): String? =
        classLoader.getResource(path(source))?.toString()
}

/** Adapts a blocking [InputStream] to an [AudioStream]; read it from an I/O dispatcher. */
private fun InputStream.asAudioStream(): AudioStream = object : AudioStream {
    override suspend fun readAtMostTo(dst: ByteArray, startIndex: Int, endIndex: Int): Int =
        withContext(Dispatchers.IO) {
            read(dst, startIndex, endIndex - startIndex)
        }

    override fun close() {
        this@asAudioStream.close()
    }
}
