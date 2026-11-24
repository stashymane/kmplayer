package dev.stashy.kmplayer.samples.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.stashy.kmplayer.audio.player.AudioPlayer
import dev.stashy.kmplayer.audio.player.PlayerState
import dev.stashy.kmplayer.samples.app.ui.animation.iconSwap
import dev.stashy.kmplayer.samples.app.ui.icons.Icons
import dev.stashy.kmplayer.samples.app.ui.icons.filled.Pause24Dp
import dev.stashy.kmplayer.samples.app.ui.icons.filled.PlayArrow24Dp
import dev.stashy.kmplayer.samples.app.ui.icons.filled.Stop24Dp
import dev.stashy.kmplayer.samples.app.ui.icons.filled.VolumeDown24Dp
import dev.stashy.kmplayer.samples.app.ui.icons.filled.VolumeMute24Dp
import dev.stashy.kmplayer.samples.app.ui.icons.filled.VolumeOff24Dp
import dev.stashy.kmplayer.samples.app.ui.icons.filled.VolumeUp24Dp
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun PlayerBar(
    player: AudioPlayer,
    state: PlayerState,
    position: Duration,
    duration: Duration?,
    volume: Float,
    enabled: Boolean,
    onPlayPause: () -> Unit,
    onStop: () -> Unit,
) {
    val durationMillis = duration?.inWholeMilliseconds ?: 0L
    var dragging by remember { mutableStateOf(false) }
    var dragRatio by remember { mutableFloatStateOf(0f) }

    val seekRequests = remember {
        MutableSharedFlow<Duration>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    }

    LaunchedEffect(player) {
        seekRequests.collect { target -> player.seekTo(target) }
    }

    val ratio = if (durationMillis > 0) {
        position.inWholeMilliseconds.toFloat() / durationMillis
    } else {
        0f
    }
    val shownPosition = if (dragging && durationMillis > 0) {
        (durationMillis * dragRatio).toLong().milliseconds
    } else {
        position
    }

    val seekState = rememberSliderState()
    seekState.value = if (dragging) dragRatio else ratio.coerceIn(0f, 1f)
    val volumeState = rememberSliderState()
    volumeState.value = volume

    Surface(tonalElevation = 3.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(onClick = onPlayPause, enabled = enabled) {
                AnimatedContent(
                    targetState = state == PlayerState.Playing,
                    transitionSpec = { iconSwap() },
                    contentAlignment = Alignment.Center,
                    label = "playPauseIcon",
                ) { playing ->
                    Icon(
                        imageVector = if (playing) {
                            Icons.Filled.Pause24Dp
                        } else {
                            Icons.Filled.PlayArrow24Dp
                        },
                        contentDescription = if (playing) "Pause" else "Play",
                    )
                }
            }
            IconButton(onClick = onStop, enabled = enabled) {
                Icon(Icons.Filled.Stop24Dp, contentDescription = "Stop")
            }

            Text(
                text = shownPosition.clockString(),
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.End,
                modifier = Modifier.widthIn(min = 40.dp),
            )
            Slider(
                state = seekState,
                onValueChange = { value ->
                    dragging = true
                    dragRatio = value
                    if (durationMillis > 0) {
                        seekRequests.tryEmit((durationMillis * value).toLong().milliseconds)
                    }
                },
                onValueChangeFinished = { dragging = false },
                enabled = durationMillis > 0 && enabled,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = duration?.clockString() ?: "--:--",
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.widthIn(min = 40.dp),
            )

            AnimatedContent(
                targetState = volumeIcon(volume),
                transitionSpec = { iconSwap() },
                contentAlignment = Alignment.Center,
                label = "volumeIcon",
            ) { icon ->
                Icon(icon, contentDescription = "Volume", modifier = Modifier.size(24.dp))
            }
            Slider(
                state = volumeState,
                onValueChange = { player.volume = it },
                modifier = Modifier.width(96.dp),
            )
        }
    }
}

private fun volumeIcon(volume: Float): ImageVector = when {
    volume <= 0f -> Icons.Filled.VolumeOff24Dp
    volume < 0.33f -> Icons.Filled.VolumeMute24Dp
    volume < 0.66f -> Icons.Filled.VolumeDown24Dp
    else -> Icons.Filled.VolumeUp24Dp
}

/** Formats a duration as M:S (or H:MM:SS past an hour), without fractional seconds. */
private fun Duration.clockString(): String {
    val totalSeconds = inWholeSeconds.coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = (totalSeconds % 60).toString().padStart(2, '0')
    return if (hours > 0) {
        "$hours:${minutes.toString().padStart(2, '0')}:$seconds"
    } else {
        "$minutes:$seconds"
    }
}
