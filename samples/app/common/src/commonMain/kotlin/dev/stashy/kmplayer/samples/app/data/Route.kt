package dev.stashy.kmplayer.samples.app.data

import androidx.navigation3.runtime.NavKey
import io.ktor.resources.Resource
import kotlinx.serialization.Serializable

@Serializable
sealed class Route : NavKey {
    @Resource("/")
    @Serializable
    data object Full : Route()

    @Resource("/segmented")
    @Serializable
    data object Segmented : Route()
}
