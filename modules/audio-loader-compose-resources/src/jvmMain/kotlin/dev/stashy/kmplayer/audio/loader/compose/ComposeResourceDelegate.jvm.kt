package dev.stashy.kmplayer.audio.loader.compose

import dev.stashy.kmplayer.audio.core.AudioLoader
import dev.stashy.kmplayer.audio.loader.file.FileAudioLoader

/** Compose resources are packaged as files (or classpath entries) on the JVM. */
internal actual fun composeResourceDelegate(): AudioLoader = FileAudioLoader()
