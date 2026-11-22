package dev.stashy.kmplayer.audio.cache

import dev.stashy.kmplayer.audio.core.AudioLoader
import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.track.AudioTrack
import dev.stashy.kmplayer.audio.core.track.BufferedAudioTrack
import dev.stashy.kmplayer.audio.core.track.SegmentedAudioTrack
import dev.stashy.kmplayer.audio.core.track.StreamingAudioTrack
import dev.stashy.kmplayer.audio.core.stream.AudioStream
import dev.stashy.kmplayer.audio.core.stream.ByteArrayAudioStream
import dev.stashy.kmplayer.audio.core.stream.readAllBytes

/**
 * Decorates another [AudioLoader] so loaded content is kept in [cache].
 */
public class CachingAudioLoader(
    private val delegate: AudioLoader,
    private val cache: AudioCache,
) : AudioLoader by delegate {
    override suspend fun load(source: AudioSource): AudioTrack {
        return when (val track = delegate.load(source)) {
            is SegmentedAudioTrack -> cachedSegments(source, track)
            is StreamingAudioTrack -> cachedTrack(source, track)
            is BufferedAudioTrack -> track
        }
    }

    private fun cachedSegments(source: AudioSource, track: SegmentedAudioTrack): AudioTrack =
        SegmentedAudioTrack(
            mimeType = track.mimeType,
            duration = track.duration,
            segments = track.segments,
            byteRate = track.byteRate,
            contentLength = track.contentLength,
            url = track.url,
            openSegment = { index ->
                val key = AudioCache.Key.segment(source.uri, track.segments[index].uri)
                val cached = cache.get(key)
                if (cached != null) {
                    ByteArrayAudioStream(cached)
                } else {
                    val bytes = track.openSegment(index).use { it.readAllBytes() }
                    cache.put(key, bytes)
                    ByteArrayAudioStream(bytes)
                }
            },
        )

    private fun cachedTrack(source: AudioSource, track: StreamingAudioTrack): AudioTrack {
        val key = AudioCache.Key.track(source.uri)
        return StreamingAudioTrack(
            mimeType = track.mimeType,
            contentLength = track.contentLength,
            duration = track.duration,
            url = track.url,
            supportsRanges = track.supportsRanges,
            openStream = { offset ->
                val cached = cache.get(key)
                when {
                    cached != null -> ByteArrayAudioStream(cached, offset)
                    offset > 0L -> track.openStream(offset)
                    else -> TeeAudioStream(track.openStream(0)) { bytes -> cache.put(key, bytes) }
                }
            },
        )
    }
}

/**
 * Passes reads through to [upstream] while collecting them, handing the complete content to
 * [onComplete] at end of stream. A stream abandoned before EOF is not cached.
 */
private class TeeAudioStream(
    private val upstream: AudioStream,
    private val onComplete: suspend (ByteArray) -> Unit,
) : AudioStream {
    private val chunks = mutableListOf<ByteArray>()
    private var total = 0
    private var finished = false

    override suspend fun readAtMostTo(dst: ByteArray, startIndex: Int, endIndex: Int): Int {
        if (finished) return -1
        val read = upstream.readAtMostTo(dst, startIndex, endIndex)
        if (read < 0) {
            finished = true
            onComplete(collected())
            return -1
        }
        if (read > 0) {
            chunks += dst.copyOfRange(startIndex, startIndex + read)
            total += read
        }
        return read
    }

    override fun close() {
        upstream.close()
    }

    private fun collected(): ByteArray {
        val bytes = ByteArray(total)
        var position = 0
        for (chunk in chunks) {
            chunk.copyInto(bytes, position)
            position += chunk.size
        }
        return bytes
    }
}
