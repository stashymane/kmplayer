package dev.stashy.kmplayer.audio.player

import android.content.Context
import dev.stashy.kmplayer.audio.player.config.AudioPlayerConfig
import dev.stashy.kmplayer.audio.player.internal.AndroidAudioEngine
import dev.stashy.kmplayer.audio.player.internal.AudioPlayerImpl
import dev.stashy.kmplayer.audio.player.internal.createAudioEngine
import kotlinx.coroutines.CoroutineScope

/**
 * Creates an [AudioPlayer] with a specific [context], configured by [config].
 *
 * A context is provided automatically when using the default constructor.
 * Only use this function when a specific context needs to be provided.
 */
public fun AudioPlayer.Companion.invoke(
    scope: CoroutineScope,
    context: Context,
    config: AudioPlayerConfig.() -> Unit = {},
): AudioPlayer {
    val playerConfig = AudioPlayerConfig().apply(config)
    return AudioPlayerImpl(scope, AndroidAudioEngine(context, playerConfig), playerConfig)
}

internal actual fun createAudioPlayer(scope: CoroutineScope, config: AudioPlayerConfig): AudioPlayer =
    AudioPlayerImpl(scope, createAudioEngine(config), config)
