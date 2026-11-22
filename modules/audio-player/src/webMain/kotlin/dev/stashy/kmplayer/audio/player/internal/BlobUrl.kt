package dev.stashy.kmplayer.audio.player.internal

import dev.stashy.kmplayer.audio.core.data.AudioMimeType

/** Creates a blob: object URL for [this] data, implemented per web target. */
internal expect fun ByteArray.toBlobUrl(mimeType: AudioMimeType): String
