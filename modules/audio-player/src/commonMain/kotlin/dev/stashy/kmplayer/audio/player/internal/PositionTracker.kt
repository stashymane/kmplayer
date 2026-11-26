package dev.stashy.kmplayer.audio.player.internal

import kotlinx.coroutines.*
import kotlin.time.Duration

/** Calls [onTick] every [interval] while [enabled]. The returned job is canceled with the scope. */
internal fun CoroutineScope.startPositionTracker(
    interval: Duration,
    enabled: () -> Boolean = { true },
    onTick: () -> Unit,
): Job = launch {
    while (isActive) {
        delay(interval)
        if (enabled()) onTick()
    }
}
