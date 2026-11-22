package dev.stashy.kmplayer.audio.loader.compose

import dev.stashy.kmplayer.audio.core.AudioLoader
import dev.stashy.kmplayer.audio.loader.asAudioLoader
import io.ktor.client.*

/** Compose resources are served over HTTP by the web resource server. */
internal actual fun composeResourceDelegate(): AudioLoader = HttpClient().asAudioLoader()
