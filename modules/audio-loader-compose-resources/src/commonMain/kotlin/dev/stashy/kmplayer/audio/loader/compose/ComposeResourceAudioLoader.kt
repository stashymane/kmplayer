package dev.stashy.kmplayer.audio.loader.compose

import dev.stashy.kmplayer.audio.core.AudioLoader

public object ComposeResourceAudioLoader {
    /** URI scheme handled by [composeResourceLoader]: `compose-resource://<resource-path>`. */
    public const val SCHEME: String = "compose-resource"

    /** The Compose resource path of a [SCHEME] URI, e.g. `compose-resource://files/a.mp3` → `files/a.mp3`. */
    public fun resourcePath(uri: String): String =
        uri.removePrefix("$SCHEME:").removePrefix("//")

    /**
     * Returns an [AudioLoader] for Compose resources of the current module, handling
     * `compose-resource://` URIs.
     *
     * Content is streamed through the platform's preferred access: files on JVM/Android,
     * HTTP on web.
     */
    public operator fun invoke(): AudioLoader = ComposeResourceLoader()

    /**
     * Returns an [AudioLoader] for resources under [prefix] (as passed to
     * `readResourceBytes`/`getResourceUri`, e.g. `composeResources/<package>/`), handling
     * `compose-resource://` URIs.
     *
     * Content is streamed through the platform's preferred access: files on JVM/Android,
     * HTTP on web.
     */
    public operator fun invoke(prefix: String): AudioLoader = ComposeResourceLoader(prefix)
}

/**
 * Returns an [AudioLoader] for resources under [prefix], handling `compose-resource://` URIs.
 *
 * Content is streamed through the platform's preferred access: files on JVM/Android,
 * HTTP on web.
 */
public fun composeResourceLoader(prefix: String): AudioLoader = ComposeResourceAudioLoader(prefix)
