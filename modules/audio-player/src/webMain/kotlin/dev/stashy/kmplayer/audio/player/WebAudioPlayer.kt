package dev.stashy.kmplayer.audio.player

import dev.stashy.kmplayer.audio.player.config.AudioPlayerConfig
import dev.stashy.kmplayer.audio.player.internal.AudioPlayerImpl
import dev.stashy.kmplayer.audio.player.internal.createAudioEngine
import kotlinx.coroutines.CoroutineScope

internal actual fun createAudioPlayer(scope: CoroutineScope, config: AudioPlayerConfig): AudioPlayer =
    AudioPlayerImpl(scope, createAudioEngine(config), config)
