package dev.stashy.kmplayer.samples.loader

import dev.stashy.kmplayer.audio.core.AudioLoader
import dev.stashy.kmplayer.audio.loader.compose.ComposeResourceAudioLoader

/** An [AudioLoader] for the bundled sample assets (`compose-resource://` URIs). */
public fun sampleResourceLoader(): AudioLoader =
    ComposeResourceAudioLoader(prefix = "composeResources/dev.stashy.kmplayer.samples.loader/")
