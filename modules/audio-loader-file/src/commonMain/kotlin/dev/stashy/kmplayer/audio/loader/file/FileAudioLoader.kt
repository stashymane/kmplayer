package dev.stashy.kmplayer.audio.loader.file

import dev.stashy.kmplayer.audio.core.AudioLoader
import kotlinx.io.files.FileSystem

public object FileAudioLoader {
    /** URI scheme handled by [fileAudioLoader]: `file://<path>`. */
    public const val SCHEME: String = "file"

    /** The filesystem path of a [SCHEME] URI or a scheme-less (relative) URI, e.g. `file:///music/a.mp3` → `/music/a.mp3`. */
    public fun path(uri: String): String =
        if (uri.startsWith("$SCHEME:")) uri.removePrefix("$SCHEME:").removePrefix("//") else uri

    /**
     * Returns an [AudioLoader] that streams `file://` URIs from [fileSystem].
     *
     * @param relativePaths whether to treat scheme-less URIs as filesystem paths
     */
    public operator fun invoke(
        fileSystem: FileSystem,
        relativePaths: Boolean = true,
    ): AudioLoader = FileSystemAudioLoader(fileSystem, relativePaths)

    /**
     * Returns an [AudioLoader] that streams `file://` URIs from the system filesystem.
     *
     * No-op on platforms without a filesystem (JS/Wasm in the browser).
     *
     * @param relativePaths whether to treat scheme-less URIs as filesystem paths
     */
    public operator fun invoke(relativePaths: Boolean = true): AudioLoader = fileAudioLoader(relativePaths)
}

internal expect fun fileAudioLoader(relativePaths: Boolean): AudioLoader
