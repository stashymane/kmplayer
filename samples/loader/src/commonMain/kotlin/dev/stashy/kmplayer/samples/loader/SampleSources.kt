package dev.stashy.kmplayer.samples.loader

import dev.stashy.kmplayer.audio.loader.compose.ComposeResourceAudioLoader

object SampleSources {
    const val FULL_TRACK: String = "${ComposeResourceAudioLoader.SCHEME}://files/sample.mp3"
    const val PLAYLIST: String = "${ComposeResourceAudioLoader.SCHEME}://files/segments/playlist.m3u8"
}
