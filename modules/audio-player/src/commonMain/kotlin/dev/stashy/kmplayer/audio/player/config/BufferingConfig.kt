package dev.stashy.kmplayer.audio.player.config

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** How much audio an [AudioPlayer][dev.stashy.kmplayer.audio.player.AudioPlayer] keeps buffered. */
public class BufferingConfig {
    /** How much of the current track to keep buffered ahead of the play position while playing. */
    public var whilePlaying: Duration = 30.seconds
        set(value) {
            require(value >= Duration.ZERO) { "whilePlaying must not be negative" }
            field = value
        }

    /** How much of the current track to keep buffered ahead of the play position while paused. */
    public var whilePaused: Duration = 10.seconds
        set(value) {
            require(value >= Duration.ZERO) { "whilePaused must not be negative" }
            field = value
        }

    /** How many upcoming tracks of the queue to buffer in advance. */
    public var tracksAhead: Int = 1
        set(value) {
            require(value >= 0) { "tracksAhead must not be negative" }
            field = value
        }
}
