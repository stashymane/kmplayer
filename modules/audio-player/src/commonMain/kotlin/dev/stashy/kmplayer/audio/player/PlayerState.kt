package dev.stashy.kmplayer.audio.player

/** Playback state of an [AudioPlayer]. */
public sealed interface PlayerState {
    /** No audio loaded. */
    public data object Idle : PlayerState

    /**
     * Not enough content to play (yet) — either a file is being prepared or playback is
     * temporarily suspended while more data is buffered.
     */
    public data object Buffering : PlayerState

    public data object Playing : PlayerState

    public data object Paused : PlayerState

    /** Playback reached the end of the audio. */
    public data object Completed : PlayerState

    /** Playback failed. [cause] describes the failure. */
    public data class Failed(public val cause: Throwable) : PlayerState
}
