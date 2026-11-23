package dev.stashy.kmplayer.audio.loader.file

import dev.stashy.kmplayer.audio.core.AudioLoader
import dev.stashy.kmplayer.audio.core.UnsupportedAudioSourceException
import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.stream.AudioStream
import kotlinx.io.Source
import kotlinx.io.buffered
import kotlinx.io.files.FileSystem
import kotlinx.io.files.Path

/**
 * An [AudioLoader] that streams `file://` URIs from a [fileSystem].
 *
 * When [relativePaths] is true, scheme-less URIs are treated as filesystem paths too (relative
 * ones resolve against the working directory).
 *
 * Content is read on demand: [open] returns a live stream over the file and skips ahead to the
 * requested offset, so nothing is loaded into memory up front. Only sources that point to an
 * existing regular file are [supported][AudioLoader.isSupported]; everything else is skipped.
 *
 * @param fileSystem the filesystem to read from
 * @param relativePaths whether to treat scheme-less URIs as filesystem paths
 */
public class FileSystemAudioLoader(
    public val fileSystem: FileSystem,
    public val relativePaths: Boolean = true,
) : AudioLoader {
    private fun path(source: AudioSource): Path = Path(FileAudioLoader.path(source.url.value))

    private fun fileMetadata(source: AudioSource) =
        fileSystem.metadataOrNull(path(source))
            ?.takeIf { it.isRegularFile }
            ?: throw UnsupportedAudioSourceException(source)

    override fun isSupported(source: AudioSource): Boolean =
        isHandledScheme(source.url.scheme) && runCatching {
            fileSystem.metadataOrNull(path(source))?.isRegularFile == true
        }.getOrDefault(false)

    override suspend fun open(source: AudioSource, offset: Long): AudioStream {
        if (!isHandledScheme(source.url.scheme)) throw UnsupportedAudioSourceException(source)
        fileMetadata(source) // fail fast for missing or non-file sources
        val stream = fileSystem.source(path(source)).buffered()
        if (offset > 0) stream.skip(offset)
        return FileAudioStream(stream)
    }

    override suspend fun metadata(source: AudioSource): AudioLoader.Metadata {
        if (!isHandledScheme(source.url.scheme)) throw UnsupportedAudioSourceException(source)
        return AudioLoader.Metadata(
            contentLength = fileMetadata(source).size,
            supportsRanges = true,
        )
    }

    private fun isHandledScheme(scheme: String): Boolean =
        scheme == FileAudioLoader.SCHEME || relativePaths && scheme.isEmpty()

    private class FileAudioStream(
        private val source: Source,
    ) : AudioStream {
        override suspend fun readAtMostTo(dst: ByteArray, startIndex: Int, endIndex: Int): Int =
            source.readAtMostTo(dst, startIndex, endIndex)

        override fun close() {
            source.close()
        }
    }
}
