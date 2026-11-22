package dev.stashy.kmplayer.audio.core.data

import kotlin.jvm.JvmInline

/** A URI to audio content, e.g. `https://example.com/song.mp3`. */
@JvmInline
public value class AudioSource(public val uri: String) {
    /** The lowercased URI scheme of this source, or an empty string for scheme-less URIs. */
    public val scheme: String
        get() = uri.substringBefore(':', "").lowercase()
}
