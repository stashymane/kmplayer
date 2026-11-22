package dev.stashy.kmplayer.audio.loader.file

import dev.stashy.kmplayer.audio.core.AudioLoader
import kotlinx.io.files.SystemFileSystem

internal actual fun fileAudioLoader(relativePaths: Boolean): AudioLoader =
    FileSystemAudioLoader(SystemFileSystem, relativePaths)
