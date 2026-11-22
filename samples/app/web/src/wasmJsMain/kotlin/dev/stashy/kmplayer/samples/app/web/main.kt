package dev.stashy.kmplayer.samples.app.web

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import dev.stashy.kmplayer.samples.app.App
import dev.stashy.kmplayer.samples.loader.sampleResourceLoader
import org.jetbrains.compose.resources.configureWebResources

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    configureWebResources {
        resourcePathMapping { path -> "/$path" }
    }
    ComposeViewport {
        App(createLoader = ::sampleResourceLoader)
    }
}
