package dev.stashy.kmplayer.samples.app.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import dev.stashy.kmplayer.samples.app.App
import dev.stashy.kmplayer.samples.loader.sampleResourceLoader

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            App(createLoader = ::sampleResourceLoader)
        }
    }
}
