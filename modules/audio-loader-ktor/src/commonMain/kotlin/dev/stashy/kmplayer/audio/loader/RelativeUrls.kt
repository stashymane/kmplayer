package dev.stashy.kmplayer.audio.loader

/** The URL of the current page, when running in a browser window. */
internal expect fun currentPageUrl(): String?

/**
 * Resolves [relative] against [base] with the same semantics a browser uses to resolve a
 * relative URL against the current page (RFC 3986: `../`, `/abs`, `//host/...`, query-only).
 */
internal expect fun resolveUrl(base: String, relative: String): String
