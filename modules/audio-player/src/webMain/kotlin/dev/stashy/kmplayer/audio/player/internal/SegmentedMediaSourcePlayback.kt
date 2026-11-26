package dev.stashy.kmplayer.audio.player.internal

import dev.stashy.kmplayer.audio.core.stream.BufferingAudioStream
import dev.stashy.kmplayer.audio.core.stream.bufferedStream
import dev.stashy.kmplayer.audio.core.stream.byteRate
import dev.stashy.kmplayer.audio.core.track.SegmentedAudioTrack
import dev.stashy.kmplayer.audio.core.track.StreamingAudioTrack
import dev.stashy.kmplayer.audio.player.config.BufferingConfig
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.khronos.webgl.Int8Array
import org.khronos.webgl.toInt8Array
import org.w3c.dom.HTMLAudioElement
import kotlin.math.roundToLong
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * Streams a [StreamingAudioTrack] into a [MseSession] through a [BufferingAudioStream], which
 * buffers ahead of the playhead.
 */
internal class SegmentedMediaSourcePlayback(
    private val element: HTMLAudioElement,
    private val scope: CoroutineScope,
    private val buffering: BufferingConfig,
    private val onError: (Throwable) -> Unit,
    private val sessionFactory: () -> MseSession = { RealMseSession() },
) {
    private var session: MseSession? = null
    private var buffer: MseBuffer? = null
    private var appendJob: Job? = null
    private var track: StreamingAudioTrack? = null
    private var stream: BufferingAudioStream? = null
    private var pendingStart: Duration? = null

    private val appendMutex = Mutex()

    private var appendGeneration = 0L

    /**
     * Timestamp for the next append sequence, set on seeks.
     */
    private var pendingTimestampOffset: Double? = null

    private var rate = 0.0

    private var fullDuration = 0.0

    suspend fun load(track: StreamingAudioTrack) {
        stop()
        this.track = track
        pendingStart = Duration.ZERO
        rate = (track as? SegmentedAudioTrack)?.byteRate ?: track.byteRate()
                ?: throw IllegalArgumentException("MSE playback needs a known byte rate (contentLength + duration)")
        fullDuration = track.duration?.inWholeMilliseconds?.div(1000.0)
            ?: track.contentLength?.div(rate)
                    ?: 0.0
        stream = track.bufferedStream(
            scope,
            prefetch = buffering.whilePlaying,
        )
        createSource()
    }

    suspend fun seekTo(position: Duration) {
        val sourceBuffer = buffer
        if (sourceBuffer == null) {
            pendingStart = position
            element.currentTime = position.seconds()
            return
        }
        val offset = (position.seconds() * rate).roundToLong()
        if (isBuffered(sourceBuffer, position)) {
            element.currentTime = position.seconds()
            stream?.playhead = offset
            return
        }
        appendGeneration++
        appendJob?.cancel()
        pendingTimestampOffset = position.seconds()
        appendMutex.withLock {
            val currentStream = stream ?: return@withLock
            currentStream.seekTo(offset)
            currentStream.playhead = offset
            sourceBuffer.awaitAppendDone()
            // clear a possibly stuck PARSING_MEDIA_SEGMENT before the new append job starts
            sourceBuffer.abort()
            session?.let { reopenIfEnded(it, sourceBuffer) }
        }
        element.currentTime = position.seconds()
        launchAppend { generation -> appendLoop(generation) }
    }

    fun stop() {
        appendGeneration++
        appendJob?.cancel()
        appendJob = null
        stream?.close()
        session?.detach()
        buffer = null
        session = null
        track = null
        stream = null
        pendingStart = null
        pendingTimestampOffset = null
    }

    private fun createSource() {
        val media = sessionFactory()
        session = media
        media.onSourceOpen {
            if (buffer != null) return@onSourceOpen
            val current = session ?: return@onSourceOpen
            val sourceBuffer = runCatching { current.addSourceBuffer(track?.mimeType?.value ?: "audio/mpeg") }
                .getOrElse { cause ->
                    onError(cause)
                    return@onSourceOpen
                }
            buffer = sourceBuffer
            sourceBuffer.setSequenceMode()
            setDuration(current, fullDuration)
            launchAppend { generation -> appendLoop(generation) }
        }
        media.attachTo(element)
    }

    private suspend fun appendLoop(generation: Long) {
        val currentStream = stream ?: return
        val media = session ?: return
        val sourceBuffer = buffer ?: return
        val start = pendingStart
        pendingStart = null
        if (start != null && start > Duration.ZERO) {
            val offset = (start.seconds() * rate).roundToLong()
            currentStream.seekTo(offset)
            currentStream.playhead = offset
            pendingTimestampOffset = start.seconds()
            element.currentTime = start.seconds()
        }
        while (currentCoroutineContext().isActive && isCurrent(generation)) {
            val paused = element.paused
            currentStream.prefetchAhead = if (paused) buffering.whilePaused else buffering.whilePlaying
            currentStream.playhead = (element.currentTime * rate).roundToLong()
            val target = currentStream.prefetchAhead.inWholeMilliseconds / 1000.0
            if (currentStream.position / rate - currentStream.playhead / rate > target) {
                delay(APPEND_POLL)
                continue
            }
            val chunk = ByteArray(APPEND_CHUNK)
            val read = currentStream.readAtMostTo(chunk, 0, chunk.size)
            if (!isCurrent(generation)) return
            if (read < 0) {
                appendMutex.withLock {
                    if (isCurrent(generation)) endSource(media)
                }
                return
            }
            if (read == 0) {
                delay(APPEND_POLL)
                continue
            }
            appendMutex.withLock {
                if (!isCurrent(generation)) return@withLock
                sourceBuffer.awaitAppendDone()
                reopenIfEnded(media, sourceBuffer)
                val sequenceStart = pendingTimestampOffset
                if (sequenceStart != null) {
                    pendingTimestampOffset = null
                    setTimestampOffset(media, sourceBuffer, sequenceStart)
                }
                // sequence mode places every append continuously after the previous one; skipping
                // an append would leave a permanent hole, so never skip
                sourceBuffer.append(chunk.copyOfRange(0, read).toInt8Array())
                sourceBuffer.awaitAppendDone()
            }
        }
    }

    /** An empty append reopens a MediaSource that was ended. */
    private suspend fun reopenIfEnded(media: MseSession, sourceBuffer: MseBuffer) {
        if (media.readyState != "ended") return
        sourceBuffer.append(Int8Array(0))
        sourceBuffer.awaitAppendDone()
        setDuration(media, fullDuration)
    }

    /**
     * Sets the timestamp offset, retrying while the parser is still busy: Chrome can fire updateend
     * (and read `updating == false`) before the append state leaves PARSING_MEDIA_SEGMENT, and the
     * setter throws in that state.
     */
    private suspend fun setTimestampOffset(media: MseSession, sourceBuffer: MseBuffer, seconds: Double) {
        while (media.readyState != "closed") {
            sourceBuffer.awaitAppendDone()
            if (sourceBuffer.trySetTimestampOffset(seconds)) return
            // Chrome can leave the append state in PARSING_MEDIA_SEGMENT (with updating == false)
            // even after updateend; abort() is what actually resets it
            sourceBuffer.abort()
            delay(APPEND_POLL)
        }
    }

    private fun endSource(media: MseSession) {
        if (media.readyState != "open") return
        setDuration(media, fullDuration)
        media.endOfStream()
    }

    private fun setDuration(media: MseSession, seconds: Double) {
        media.duration = seconds
    }

    private fun isBuffered(sourceBuffer: MseBuffer, position: Duration): Boolean {
        val seconds = position.seconds()
        return sourceBuffer.bufferedRanges.any { seconds >= it.start && seconds < it.endInclusive }
    }

    private fun launchAppend(block: suspend (Long) -> Unit) {
        val generation = ++appendGeneration
        appendJob = scope.launch {
            try {
                block(generation)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                onError(e)
            }
        }
    }

    private fun isCurrent(generation: Long): Boolean = generation == appendGeneration

    private fun Duration.seconds(): Double = inWholeMilliseconds / 1000.0

    private companion object {
        val APPEND_POLL = 10.milliseconds

        const val APPEND_CHUNK = 64 * 1024
    }
}
