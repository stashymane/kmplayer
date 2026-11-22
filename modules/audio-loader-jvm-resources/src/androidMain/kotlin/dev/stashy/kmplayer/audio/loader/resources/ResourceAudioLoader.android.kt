package dev.stashy.kmplayer.audio.loader.resources

import dev.stashy.kmplayer.audio.core.AudioLoader
import dev.stashy.kmplayer.audio.core.NoOpAudioLoader

public actual fun resourceAudioLoader(prefix: String): AudioLoader = NoOpAudioLoader
