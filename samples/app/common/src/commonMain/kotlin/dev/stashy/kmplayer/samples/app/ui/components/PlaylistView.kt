package dev.stashy.kmplayer.samples.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.stashy.kmplayer.audio.playlist.AudioPlaylist
import dev.stashy.kmplayer.samples.app.ui.icons.Icons
import dev.stashy.kmplayer.samples.app.ui.icons.filled.Close24Dp
import dev.stashy.kmplayer.samples.loader.SampleSources

@Composable
fun PlaylistView(
    playlist: AudioPlaylist,
    onPlay: (index: Int) -> Unit,
    onRemove: (index: Int) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val items by playlist.items.collectAsState()
    val currentIndex by playlist.currentIndex.collectAsState()

    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Playlist (${items.size})",
                style = MaterialTheme.typography.titleMedium,
            )
            TextButton(onClick = onClear, enabled = items.isNotEmpty()) {
                Text("Clear")
            }
        }
        if (items.isEmpty()) {
            Text(
                text = "Queue a track to get started",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        } else {
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                itemsIndexed(items) { index, source ->
                    val track = SampleSources.trackOf(source)
                    val name = track?.let { (t, version) -> "${t.name} · ${version.label}" }
                        ?: source.url.value.substringAfterLast('/')
                    ListItem(
                        headlineContent = { Text(name) },
                        supportingContent = track?.let { (t, _) -> ({ Text(t.folder) }) },
                        leadingContent = {
                            Text(
                                text = "${index + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (index == currentIndex) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        },
                        trailingContent = {
                            IconButton(onClick = { onRemove(index) }) {
                                Icon(Icons.Filled.Close24Dp, contentDescription = "Remove")
                            }
                        },
                        colors = ListItemDefaults.colors(
                            containerColor = if (index == currentIndex) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                        ),
                        modifier = Modifier.clickable { onPlay(index) },
                    )
                }
            }
        }
    }
}
