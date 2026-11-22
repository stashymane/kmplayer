package dev.stashy.kmplayer.audio.player

import kotlinx.coroutines.flow.StateFlow
import kotlin.time.Duration

public interface AudioPlayerState {
    /** The current position in the current track. */
    public val position: StateFlow<Duration>

    /** The duration of the current track. */
    public val duration: StateFlow<Duration?>

    /** The current volume as an observable [StateFlow].*/
    public val volumeState: StateFlow<Float>

    /** The volume of the player.*/
    public var volume: Float
}
