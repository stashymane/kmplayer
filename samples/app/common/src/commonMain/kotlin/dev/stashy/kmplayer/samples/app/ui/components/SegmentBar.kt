package dev.stashy.kmplayer.samples.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import dev.stashy.kmplayer.audio.core.data.AudioSegment
import kotlin.time.Duration

@Composable
fun SegmentBar(segments: List<AudioSegment>, position: Duration) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (segments.isEmpty()) {
            Row(modifier = Modifier.fillMaxWidth().height(14.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
            }
            Text(
                "No track loaded",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return
        }

        var start = Duration.ZERO
        var current = 0
        segments.forEachIndexed { index, segment ->
            if (position >= start) current = index
            start += segment.duration
        }

        Row(
            modifier = Modifier.fillMaxWidth().height(14.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            segments.forEachIndexed { index, segment ->
                Box(
                    Modifier
                        .weight(segment.duration.inWholeMilliseconds.coerceAtLeast(1).toFloat())
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(4.dp))
                        .background(
                            if (index == current) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            }
                        ),
                )
            }
        }
        Text(
            "Segment ${current + 1} / ${segments.size} · ${segments[current].url.value.substringAfterLast('/')} · ${segments[current].duration}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
