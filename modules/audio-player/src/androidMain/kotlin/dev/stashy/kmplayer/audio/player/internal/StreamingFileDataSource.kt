@file:OptIn(UnstableApi::class)

package dev.stashy.kmplayer.audio.player.internal

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import dev.stashy.kmplayer.audio.core.stream.AudioStream
import dev.stashy.kmplayer.audio.core.track.StreamingAudioTrack
import kotlinx.coroutines.runBlocking
import kotlin.math.min

/**
 * Reads a [StreamingAudioTrack] through its `openStream(offset)`, which allows the player
 * to issue range reads when [StreamingAudioTrack.supportsRanges] is true (seekable streams).
 *
 * ExoPlayer's [DataSource] API is synchronous and invoked on its dedicated loader
 * thread, so suspending code is called with [runBlocking].
 */
internal class StreamingFileDataSource(
    private val file: StreamingAudioTrack,
) : BaseDataSource(true) {
    private var source: AudioStream? = null
    private var bytesRemaining: Long = -1

    override fun getUri(): Uri? = file.url?.let { Uri.parse(it) }

    override fun open(dataSpec: DataSpec): Long {
        closeSource()
        source = openStreamAt(dataSpec.position)
        val length = file.contentLength
        bytesRemaining = if (length != null) length - dataSpec.position else -1
        transferInitializing(dataSpec)
        transferStarted(dataSpec)
        return if (bytesRemaining >= 0) bytesRemaining else C.LENGTH_UNSET.toLong()
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val current = source ?: return C.RESULT_END_OF_INPUT
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val toRead = if (bytesRemaining > 0) min(length.toLong(), bytesRemaining).toInt() else length
        val read = runBlocking { current.readAtMostTo(buffer, offset, offset + toRead) }
        if (read <= 0) {
            if (bytesRemaining > 0) bytesRemaining = 0
            return C.RESULT_END_OF_INPUT
        }
        if (bytesRemaining > 0) bytesRemaining -= read
        bytesTransferred(read)
        return read
    }

    override fun close() {
        closeSource()
        transferEnded()
    }

    private fun closeSource() {
        source?.close()
        source = null
    }

    private fun openStreamAt(offset: Long): AudioStream = runBlocking { file.openStream(offset) }
}
