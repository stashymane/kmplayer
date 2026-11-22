@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.stashy.kmplayer.audio.player.internal

import dev.stashy.kmplayer.audio.core.track.SegmentedAudioTrack
import kotlinx.coroutines.*
import org.khronos.webgl.Int8Array
import org.khronos.webgl.toInt8Array
import org.w3c.dom.HTMLAudioElement
import org.w3c.dom.mediasource.MediaSource
import org.w3c.dom.mediasource.SourceBuffer
import org.w3c.dom.url.URL
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * Streams a [SegmentedAudioTrack] into a [MediaSource], appending chunks as they arrive so
 * playback can start after the first part of the first segment instead of the whole track.
 */
internal class SegmentedMediaSourcePlayback(
    private val element: HTMLAudioElement,
    private val scope: CoroutineScope,
    private val onError: (Throwable) -> Unit,
) {
    private var source: MediaSource? = null
    private var buffer: SourceBuffer? = null
    private var appendJob: Job? = null
    private var objectUrl: String? = null
    private var track: SegmentedAudioTrack? = null
    private var pendingStart: Duration? = null

    fun load(track: SegmentedAudioTrack) {
        stop()
        this.track = track
        pendingStart = Duration.ZERO
        createSource(track)
    }

    fun seekTo(position: Duration) {
        val current = track ?: return
        val sourceBuffer = buffer
        if (sourceBuffer == null) {
            pendingStart = position
            element.currentTime = position.seconds()
            return
        }
        if (isBuffered(sourceBuffer, position)) {
            element.currentTime = position.seconds()
            return
        }
        launchAppend { restart(current, position) }
    }

    fun stop() {
        appendJob?.cancel()
        appendJob = null
        buffer = null
        source = null
        track = null
        pendingStart = null
        objectUrl?.let { runCatching { URL.revokeObjectURL(it) } }
        objectUrl = null
    }

    private fun createSource(track: SegmentedAudioTrack) {
        val media = MediaSource()
        source = media
        media.addEventListener("sourceopen", {
            // appending to an ended MediaSource reopens it, which also fires sourceopen
            if (buffer != null) return@addEventListener
            val current = source ?: return@addEventListener
            val sourceBuffer = runCatching { current.addSourceBuffer(track.mimeType.value) }
                .getOrElse { cause ->
                    onError(cause)
                    return@addEventListener
                }
            buffer = sourceBuffer
            current.duration = track.duration.seconds()
            launchAppend { appendFromStart(track, current) }
        })
        objectUrl = URL.createObjectURL(media)
        element.src = objectUrl!!
        element.load()
    }

    private suspend fun appendFromStart(track: SegmentedAudioTrack, media: MediaSource) {
        val start = pendingStart ?: Duration.ZERO
        pendingStart = null
        val sourceBuffer = buffer ?: return
        element.currentTime = start.seconds()
        appendFrom(track, locate(track, start).first, sourceBuffer)
        endSource(media)
    }

    private suspend fun restart(track: SegmentedAudioTrack, position: Duration) {
        val media = source ?: return
        val sourceBuffer = buffer ?: return
        element.currentTime = position.seconds()
        appendFrom(track, locate(track, position).first, sourceBuffer)
        endSource(media)
    }

    /**
     * Appends [from] onwards, leaving already buffered ranges untouched and skipping segments
     * that are still buffered, so seeking back keeps existing audio instead of refetching it.
     */
    private suspend fun appendFrom(track: SegmentedAudioTrack, from: Int, sourceBuffer: SourceBuffer) {
        val chunk = ByteArray(APPEND_CHUNK)
        var start = track.segments.take(from).fold(Duration.ZERO) { total, segment -> total + segment.duration }
        for (index in from until track.segments.size) {
            currentCoroutineContext().ensureActive()
            val end = start + track.segments[index].duration
            if (!isBuffered(sourceBuffer, start, end)) {
                prepareOffset(sourceBuffer, start)
                track.openSegment(index).use { stream ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = stream.readAtMostTo(chunk, 0, chunk.size)
                        if (read < 0) break
                        if (read > 0) append(sourceBuffer, if (read == chunk.size) chunk else chunk.copyOf(read))
                    }
                }
            }
            start = end
        }
    }

    /**
     * Resets the parser and aligns the next append with [start]. An empty append first reopens
     * an ended MediaSource, since [SourceBuffer.abort] requires the "open" state.
     */
    private suspend fun prepareOffset(sourceBuffer: SourceBuffer, start: Duration) {
        while (sourceBuffer.updating) delay(APPEND_POLL)
        if (source?.let(::mediaState) == "ended") {
            sourceBuffer.appendBuffer(Int8Array(0))
            while (sourceBuffer.updating) delay(APPEND_POLL)
        }
        val _ = runCatching { sourceBuffer.abort() }
        sourceBuffer.timestampOffset = start.seconds()
    }

    private suspend fun append(sourceBuffer: SourceBuffer, bytes: ByteArray) {
        while (sourceBuffer.updating) delay(APPEND_POLL)
        sourceBuffer.appendBuffer(bytes.toInt8Array())
        while (sourceBuffer.updating) delay(APPEND_POLL)
    }

    private fun endSource(media: MediaSource) {
        if (mediaState(media) == "open") endOfStream(media)
    }

    private fun isBuffered(sourceBuffer: SourceBuffer, start: Duration, end: Duration): Boolean {
        val from = start.seconds()
        val to = end.seconds()
        val ranges = sourceBuffer.buffered
        for (index in 0 until ranges.length) {
            if (ranges.start(index) <= from + BUFFER_EPSILON && ranges.end(index) >= to - BUFFER_EPSILON) {
                return true
            }
        }
        return false
    }

    private fun isBuffered(sourceBuffer: SourceBuffer, position: Duration): Boolean {
        val seconds = position.seconds()
        val ranges = sourceBuffer.buffered
        for (index in 0 until ranges.length) {
            if (seconds >= ranges.start(index) && seconds < ranges.end(index)) return true
        }
        return false
    }

    private fun locate(track: SegmentedAudioTrack, position: Duration): Pair<Int, Duration> {
        var start = Duration.ZERO
        track.segments.forEachIndexed { index, segment ->
            val end = start + segment.duration
            if (position < end) return index to start
            start = end
        }
        return (track.segments.size - 1).coerceAtLeast(0) to start
    }

    private fun launchAppend(block: suspend () -> Unit) {
        appendJob?.cancel()
        appendJob = scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                onError(e)
            }
        }
    }

    private fun Duration.seconds(): Double = inWholeMilliseconds / 1000.0

    private companion object {
        val APPEND_POLL = 10.milliseconds

        /** Tolerance when deciding whether a segment's whole time range is already buffered. */
        const val BUFFER_EPSILON = 0.01
        const val APPEND_CHUNK = 64 * 1024
    }
}

@JsFun("(media) => media.endOfStream()")
private external fun endOfStream(media: MediaSource)

@JsFun("(media) => media.readyState")
private external fun mediaState(media: MediaSource): String
