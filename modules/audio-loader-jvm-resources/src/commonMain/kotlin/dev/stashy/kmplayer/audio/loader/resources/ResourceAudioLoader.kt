package dev.stashy.kmplayer.audio.loader.resources

import dev.stashy.kmplayer.audio.core.AudioLoader

public object ResourceAudioLoader {
    /** URI scheme handled by [resourceAudioLoader]: `resource://<classpath-path>`. */
    public const val SCHEME: String = "resource"

    /** The classpath path of a [SCHEME] URI, e.g. `resource://files/a.mp3` → `files/a.mp3`. */
    public fun resourcePath(uri: String): String =
        uri.removePrefix("$SCHEME:").removePrefix("//")

    /**
     * Returns an [AudioLoader] backed by JVM classpath resources, handling `resource://` URIs.
     *
     * Only implemented for the JVM. Other platforms are no-op.
     */
    public operator fun invoke(prefix: String = ""): AudioLoader = resourceAudioLoader(prefix)
}

internal expect fun resourceAudioLoader(prefix: String): AudioLoader
