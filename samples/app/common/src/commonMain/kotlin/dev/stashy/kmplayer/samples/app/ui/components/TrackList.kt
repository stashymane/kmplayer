package dev.stashy.kmplayer.samples.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.stashy.kmplayer.samples.app.ui.icons.Icons
import dev.stashy.kmplayer.samples.app.ui.icons.filled.PlaylistAdd24Dp
import dev.stashy.kmplayer.samples.loader.SampleTrack
import dev.stashy.kmplayer.samples.loader.SampleTrackVersion

@Composable
fun TrackList(
    tracks: List<SampleTrack>,
    onQueue: (track: SampleTrack, version: SampleTrackVersion) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = "Tracks",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
            items(tracks, key = { track -> track.folder }) { track ->
                ListItem(
                    headlineContent = { Text(track.name) },
                    supportingContent = { Text(track.folder) },
                    trailingContent = {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            track.versions.forEach { (version, _) ->
                                TextButton(onClick = { onQueue(track, version) }) {
                                    Icon(
                                        imageVector = Icons.Filled.PlaylistAdd24Dp,
                                        contentDescription = null,
                                    )
                                    Text(version.label, modifier = Modifier.padding(start = 4.dp))
                                }
                            }
                        }
                    },
                )
            }
        }
    }
}
