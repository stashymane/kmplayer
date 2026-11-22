package dev.stashy.kmplayer.audio.player

import android.content.Context
import dev.stashy.kmplayer.audio.player.internal.AndroidAudioEngine
import dev.stashy.kmplayer.audio.player.internal.AudioPlayerImpl
import dev.stashy.kmplayer.audio.player.internal.createAudioEngine
import kotlinx.coroutines.CoroutineScope

/**
 * Creates an [AudioPlayer] with a specific [context].
 *
 * A context is provided automatically when using the default constructor.
 * Only use this function when a specific context needs to be provided.
 */
public fun AudioPlayer.Companion.invoke(scope: CoroutineScope, context: Context): AudioPlayer =
    AudioPlayerImpl(scope, AndroidAudioEngine(context))

internal actual fun createAudioPlayer(scope: CoroutineScope): AudioPlayer =
    AudioPlayerImpl(scope, createAudioEngine())
