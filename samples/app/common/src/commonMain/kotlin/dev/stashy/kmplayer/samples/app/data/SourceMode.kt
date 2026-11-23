package dev.stashy.kmplayer.samples.app.data

import androidx.navigation3.runtime.NavKey
import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.samples.loader.SampleSources

enum class SourceMode(val label: String, val route: Route, val source: AudioSource) {
    Full("Full track", Route.Full, AudioSource.of(SampleSources.FULL_TRACK)),
    Segmented("Segmented", Route.Segmented, AudioSource.of(SampleSources.PLAYLIST));

    companion object {
        val topLevelRoutes: Set<Route> = entries.mapTo(linkedSetOf()) { it.route }

        fun of(route: NavKey): SourceMode = entries.first { it.route == route }
    }
}
