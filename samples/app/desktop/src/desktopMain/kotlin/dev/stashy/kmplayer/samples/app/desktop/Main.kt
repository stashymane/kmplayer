package dev.stashy.kmplayer.samples.app.desktop

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import dev.stashy.kmplayer.samples.app.App
import dev.stashy.kmplayer.samples.loader.sampleResourceLoader

fun main() = application {
    Window(onCloseRequest = ::exitApplication, title = "kmplayer sample") {
        App(createLoader = ::sampleResourceLoader)
    }
}
