package dev.stashy.kmplayer.audio.player.config

import dev.stashy.kmplayer.audio.player.AudioPlayer

/** Configuration an [AudioPlayer] is created with. */
public class AudioPlayerConfig {
    public val buffering: BufferingConfig = BufferingConfig()

    public fun buffering(block: BufferingConfig.() -> Unit) {
        block(buffering)
    }
}
