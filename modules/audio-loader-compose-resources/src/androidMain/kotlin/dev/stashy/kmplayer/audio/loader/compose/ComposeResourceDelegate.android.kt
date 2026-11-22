package dev.stashy.kmplayer.audio.loader.compose

import dev.stashy.kmplayer.audio.core.AudioLoader
import dev.stashy.kmplayer.audio.loader.file.FileAudioLoader

/** Compose resources are packaged as Android assets (`file:///android_asset/...`). */
internal actual fun composeResourceDelegate(): AudioLoader = FileAudioLoader()
