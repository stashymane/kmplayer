package dev.stashy.kmplayer.samples.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import dev.stashy.kmplayer.audio.core.AudioLoader
import dev.stashy.kmplayer.audio.core.track.AudioTrack
import dev.stashy.kmplayer.audio.core.track.SegmentedAudioTrack
import dev.stashy.kmplayer.audio.player.AudioPlayer
import dev.stashy.kmplayer.audio.player.PlayerState
import dev.stashy.kmplayer.samples.app.data.Route
import dev.stashy.kmplayer.samples.app.data.SourceMode
import dev.stashy.kmplayer.samples.app.ui.components.PlayerBar
import dev.stashy.kmplayer.samples.app.ui.components.SegmentBar
import dev.stashy.navigation.compose.rememberEntryStateNavEntryDecorator
import dev.stashy.navigation.compose.rememberNavigationState
import dev.stashy.navigation.compose.rememberNavigator
import dev.stashy.navigation.ui.rememberNavigatorSceneDecorator
import dev.stashy.standard.ui.responsive.ContainerSize
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration

@Composable
fun App(createLoader: () -> AudioLoader) {
    val scope = rememberCoroutineScope()
    val player = remember { AudioPlayer(scope) }
    val loader = remember { createLoader() }
    DisposableEffect(Unit) {
        onDispose {
            player.close()
        }
    }

    val state by player.state.collectAsState()
    val position by player.position.collectAsState()
    val duration by player.duration.collectAsState()
    val volume by player.volumeState.collectAsState()

    val navigation = rememberNavigationState(
        startRoute = Route.Full,
        topLevelRoutes = SourceMode.topLevelRoutes,
    )
    val navigator = rememberNavigator<Route>(navigation)
    val mode = SourceMode.of(navigation.topLevelRoute)

    var track by remember { mutableStateOf<AudioTrack?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var initialLoad by remember { mutableStateOf(true) }

    LaunchedEffect(mode) {
        loading = true
        error = null
        player.stop()
        try {
            val loaded = loader.load(mode.source)
            track = loaded
            // the initial load waits for the user to press Play; later source switches
            // follow a click, so they may start playback directly
            val firstLoad = initialLoad
            initialLoad = false
            if (!firstLoad) player.play(loaded)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (throwable: Throwable) {
            track = null
            error = throwable.message ?: throwable.toString()
        } finally {
            if (currentCoroutineContext().isActive) loading = false
        }
    }

    MaterialTheme {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(
                        modifier = Modifier.widthIn(max = ContainerSize.Desktop.width).fillMaxWidth(),
                    ) {
                        TopAppBar(title = { Text("kmplayer sample") })
                        PrimaryTabRow(selectedTabIndex = SourceMode.entries.indexOf(mode)) {
                            SourceMode.entries.forEach { candidate ->
                                Tab(
                                    selected = candidate == mode,
                                    onClick = { navigator.navigate(candidate.route) },
                                    text = { Text(candidate.label) },
                                    enabled = !loading,
                                )
                            }
                        }
                    }
                }
            },
        ) { padding ->
            Column(
                modifier = Modifier.padding(padding).fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    modifier = Modifier.widthIn(max = ContainerSize.Desktop.width).fillMaxWidth().weight(1f),
                ) {
                    PlayerBar(
                        player = player,
                        state = state,
                        position = position,
                        duration = duration,
                        volume = volume,
                        enabled = track != null && !loading,
                        onPlayPause = {
                            when (state) {
                                PlayerState.Playing -> player.pause()
                                PlayerState.Paused, PlayerState.Buffering -> player.resume()
                                else -> scope.launch { track?.let { player.play(it) } }
                            }
                        },
                        onStop = { player.stop() },
                    )

                    NavDisplay(
                        backStack = navigation.backStack,
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        entryDecorators = listOf(
                            rememberSaveableStateHolderNavEntryDecorator(),
                            rememberEntryStateNavEntryDecorator(navigation),
                        ),
                        sceneDecoratorStrategies = listOf(rememberNavigatorSceneDecorator(navigator)),
                        entryProvider = entryProvider {
                            entry<Route.Full> {
                                SourceScreen(SourceMode.Full, track, position, loading, error)
                            }
                            entry<Route.Segmented> {
                                SourceScreen(SourceMode.Segmented, track, position, loading, error)
                            }
                        },
                        onBack = { navigator.goBack() },
                    )
                }
            }
        }
    }
}

@Composable
private fun SourceScreen(
    mode: SourceMode,
    track: AudioTrack?,
    position: Duration,
    loading: Boolean,
    error: String?,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        when {
            loading -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text("Loading…")
            }

            error != null -> Text("Error: $error", color = MaterialTheme.colorScheme.error)

            mode == SourceMode.Segmented -> (track as? SegmentedAudioTrack)?.let {
                SegmentBar(it.segments, position)
            }
        }
    }
}
