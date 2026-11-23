package dev.stashy.kmplayer.audio.core.data

import kotlin.jvm.JvmInline

/**
 * A source of audio content at [url], identified by [key].
 */
public data class AudioSource(
    public val url: Url,
    public val key: Key = Key(url.value),
) {
    public companion object {
        public fun of(uri: String, key: String? = null): AudioSource =
            AudioSource(Url(uri), key?.let(::Key) ?: Key(uri))
    }

    /** A URI to audio content, e.g. `https://example.com/song.mp3`. */
    @JvmInline
    public value class Url(public val value: String) {
        override fun toString(): String = value

        /** The lowercased URI scheme of this URL, or an empty string for scheme-less URIs. */
        public val scheme: String
            get() = value.substringBefore(':', "").lowercase()
    }

    /**
     * A unique key identifying the content at a source's [Url], as opposed to the requests made for it.
     */
    @JvmInline
    public value class Key(public val value: String) {
        /**
         * A key of content derived from this one, such as an HLS segment, distinguished by [suffix].
         */
        public fun derived(suffix: String): Key = Key("$value$DERIVED_PREFIX$suffix")

        /** Whether this key is [key] itself or one [derived][derived] from it. */
        public fun belongsTo(key: Key): Boolean = this == key || value.startsWith(key.value + DERIVED_PREFIX)

        override fun toString(): String = value

        private companion object {
            private const val DERIVED_PREFIX = "#"
        }
    }

    override fun toString(): String = "$url"
}
