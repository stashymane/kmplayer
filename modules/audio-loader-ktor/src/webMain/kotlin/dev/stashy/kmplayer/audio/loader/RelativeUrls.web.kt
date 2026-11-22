@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.stashy.kmplayer.audio.loader

import kotlinx.browser.window
import org.w3c.dom.url.URL

internal actual fun currentPageUrl(): String? =
    runCatching { window.location.href }.getOrNull()?.takeIf { it.isNotBlank() }

internal actual fun resolveUrl(base: String, relative: String): String =
    URL(relative, base).href
