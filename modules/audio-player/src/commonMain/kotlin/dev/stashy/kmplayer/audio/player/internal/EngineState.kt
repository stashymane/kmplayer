package dev.stashy.kmplayer.audio.player.internal

/** Raw playback state reported by a platform [AudioEngine]. */
internal sealed interface EngineState {
    data object Idle : EngineState
    data object Buffering : EngineState
    data object Playing : EngineState
    data object Paused : EngineState
    data object Ended : EngineState
    data class Error(val cause: Throwable) : EngineState
}
