package dev.stashy.kmplayer.samples.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.stashy.kmplayer.audio.core.AudioLoader
import dev.stashy.kmplayer.samples.app.player.PlayerViewModel
import dev.stashy.kmplayer.samples.app.player.StatusContent
import dev.stashy.kmplayer.samples.app.ui.animation.contentSwap
import dev.stashy.kmplayer.samples.app.ui.animation.verticalExpand
import dev.stashy.kmplayer.samples.app.ui.components.PlayerBar
import dev.stashy.kmplayer.samples.app.ui.components.PlaylistView
import dev.stashy.kmplayer.samples.app.ui.components.SegmentBar
import dev.stashy.kmplayer.samples.app.ui.components.TrackList
import dev.stashy.kmplayer.samples.loader.SampleSources
import dev.stashy.standard.ui.responsive.ContainerSize

@Composable
fun App(createLoader: () -> AudioLoader) {
    val viewModel: PlayerViewModel = viewModel { PlayerViewModel(createLoader) }

    val state by viewModel.state.collectAsState()
    val position by viewModel.position.collectAsState()
    val duration by viewModel.duration.collectAsState()
    val volume by viewModel.volume.collectAsState()
    val items by viewModel.items.collectAsState()
    val status by viewModel.status.collectAsState()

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
                        player = viewModel.player,
                        state = state,
                        position = position,
                        duration = duration,
                        volume = volume,
                        enabled = items.isNotEmpty(),
                        onPlayPause = viewModel::togglePlayPause,
                        onStop = viewModel::stop,
                    )

                    val segmentDisplayModifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)

                    AnimatedContent(
                        targetState = status,
                        transitionSpec = {
                            fun StatusContent.isSegmentDisplay() =
                                this is StatusContent.Segments || this is StatusContent.Empty
                            if (targetState.isSegmentDisplay() || initialState.isSegmentDisplay()) {
                                verticalExpand()
                            } else {
                                contentSwap()
                            }
                        },
                        contentAlignment = Alignment.TopCenter,
                        label = "statusContent",
                        modifier = Modifier.fillMaxWidth(),
                    ) { content ->
                        when (content) {
                            StatusContent.Empty -> Box(modifier = segmentDisplayModifier) {
                                SegmentBar(emptyList(), position)
                            }

                            StatusContent.Loading -> Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                Text("Loading…")
                            }

                            is StatusContent.Failed -> Text(
                                text = "Error: ${content.cause.message ?: content.cause}",
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )

                            is StatusContent.Segments -> Box(modifier = segmentDisplayModifier) {
                                SegmentBar(content.segments, position)
                            }
                        }
                    }

                    BoxWithConstraints(modifier = Modifier.fillMaxWidth().weight(1f)) {
                        if (maxWidth >= 720.dp) {
                            Row(modifier = Modifier.fillMaxSize()) {
                                TrackList(
                                    tracks = SampleSources.TRACKS,
                                    onQueue = viewModel::enqueue,
                                    modifier = Modifier.weight(1f),
                                )
                                PlaylistView(
                                    playlist = viewModel.playlist,
                                    onPlay = viewModel::playAt,
                                    onRemove = viewModel::removeAt,
                                    onClear = viewModel::clearPlaylist,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        } else {
                            Column(modifier = Modifier.fillMaxSize()) {
                                TrackList(
                                    tracks = SampleSources.TRACKS,
                                    onQueue = viewModel::enqueue,
                                    modifier = Modifier.weight(1f),
                                )
                                PlaylistView(
                                    playlist = viewModel.playlist,
                                    onPlay = viewModel::playAt,
                                    onRemove = viewModel::removeAt,
                                    onClear = viewModel::clearPlaylist,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
