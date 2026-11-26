package dev.stashy.kmplayer.audio.player.internal

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Volume state shared by [AudioEngine]s. */
internal class VolumeControl(
    initial: Float = 1f,
    private val apply: (Float) -> Unit,
) {
    val state: StateFlow<Float>
        field = MutableStateFlow(initial)

    var volume: Float
        get() = state.value
        set(value) {
            val coerced = value.coerceIn(0f, 1f)
            state.value = coerced
            apply(coerced)
        }

    /** Reports a platform-side volume change without re-applying it. */
    fun reportExternal(value: Float) {
        state.value = value.coerceIn(0f, 1f)
    }
}
