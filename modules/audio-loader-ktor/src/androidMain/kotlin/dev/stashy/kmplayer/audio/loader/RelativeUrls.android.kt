package dev.stashy.kmplayer.audio.loader

import java.net.URI

internal actual fun currentPageUrl(): String? = null

internal actual fun resolveUrl(base: String, relative: String): String =
    URI(base).resolve(relative).toString()
