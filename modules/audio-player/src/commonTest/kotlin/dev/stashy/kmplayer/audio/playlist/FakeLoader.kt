package dev.stashy.kmplayer.audio.playlist

import dev.stashy.kmplayer.audio.core.AudioLoader
import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.stream.AudioStream
import dev.stashy.kmplayer.audio.core.stream.ByteArrayAudioStream
import dev.stashy.kmplayer.audio.core.track.AudioTrack
import dev.stashy.kmplayer.audio.core.track.BufferedAudioTrack
import kotlin.time.Duration.Companion.seconds

internal class FakeLoader : AudioLoader {
    val loaded = mutableListOf<AudioSource>()

    override suspend fun open(source: AudioSource, offset: Long): AudioStream =
        ByteArrayAudioStream(ByteArray(8), offset)

    override suspend fun load(source: AudioSource): AudioTrack {
        loaded += source
        return BufferedAudioTrack(
            bytes = ByteArray(8),
            mimeType = WAV,
            duration = 1.seconds,
        )
    }
}
