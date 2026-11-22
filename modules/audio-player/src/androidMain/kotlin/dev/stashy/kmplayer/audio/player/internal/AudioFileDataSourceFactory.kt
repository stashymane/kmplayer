package dev.stashy.kmplayer.audio.player.internal

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import dev.stashy.kmplayer.audio.core.track.AudioTrack
import dev.stashy.kmplayer.audio.core.track.BufferedAudioTrack
import dev.stashy.kmplayer.audio.core.track.StreamingAudioTrack

@UnstableApi
internal class AudioFileDataSourceFactory(
    private val file: AudioTrack,
) : DataSource.Factory {
    override fun createDataSource(): DataSource = when (file) {
        is BufferedAudioTrack -> ByteArrayDataSource(file.bytes)
        is StreamingAudioTrack -> StreamingFileDataSource(file)
    }
}
