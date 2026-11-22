package dev.stashy.kmplayer.audio.loader.file

import dev.stashy.kmplayer.audio.core.AudioLoader
import dev.stashy.kmplayer.audio.core.NoOpAudioLoader

internal actual fun fileAudioLoader(relativePaths: Boolean): AudioLoader = NoOpAudioLoader
