@file:OptIn(UnstableApi::class)

package dev.stashy.kmplayer.audio.player.internal

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import dev.stashy.kmplayer.audio.core.stream.BufferingAudioStream
import dev.stashy.kmplayer.audio.core.track.StreamingAudioTrack
import kotlinx.coroutines.runBlocking
import kotlin.math.min

/**
 * Serves a [StreamingAudioTrack] from a shared [BufferingAudioStream], which owns the
 * buffered-ahead policy; seeks within the buffered window are served from memory.
 *
 * ExoPlayer's [DataSource] API is synchronous and invoked on its dedicated loader
 * thread, so suspending code is called with [runBlocking]. The stream itself is owned
 * by the engine, so [close] does not close it.
 */
internal class StreamingFileDataSource(
    private val file: StreamingAudioTrack,
    private val stream: BufferingAudioStream,
) : BaseDataSource(true) {
    private var bytesRemaining: Long = -1

    override fun getUri(): Uri? = file.url?.let { Uri.parse(it) }

    override fun open(dataSpec: DataSpec): Long {
        runBlocking { stream.seekTo(dataSpec.position) }
        val length = file.contentLength
        bytesRemaining = if (length != null) length - dataSpec.position else -1
        transferInitializing(dataSpec)
        transferStarted(dataSpec)
        return if (bytesRemaining >= 0) bytesRemaining else C.LENGTH_UNSET.toLong()
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val toRead = if (bytesRemaining > 0) min(length.toLong(), bytesRemaining).toInt() else length
        val read = runBlocking { stream.readAtMostTo(buffer, offset, offset + toRead) }
        if (read <= 0) {
            if (bytesRemaining > 0) bytesRemaining = 0
            return C.RESULT_END_OF_INPUT
        }
        if (bytesRemaining > 0) bytesRemaining -= read
        bytesTransferred(read)
        return read
    }

    override fun close() {
        transferEnded()
    }
}
