package dev.stashy.kmplayer.audio.core.stream

import dev.stashy.kmplayer.audio.core.track.SegmentedAudioTrack
import dev.stashy.kmplayer.audio.core.track.StreamingAudioTrack
import kotlinx.atomicfu.atomic
import kotlinx.coroutines.*
import kotlin.coroutines.ContinuationInterceptor
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * An [AudioStream] that keeps a configurable amount of audio buffered ahead of the play head,
 * refilling from the source in the background.
 */
public class BufferingAudioStream(
    private val reopen: suspend (offset: Long) -> AudioStream,
    private val byteRate: Double?,
    private val contentLength: Long?,
    prefetch: Duration,
    scope: CoroutineScope,
    source: AudioStream,
    startOffset: Long = 0,
    private val maxCacheBytes: Long = DEFAULT_MAX_CACHE_BYTES,
) : AudioStream {
    // Mutable state is confined to [stateDispatcher]; cross-thread reads go through atomics.
    private val stateDispatcher =
        (scope.coroutineContext[ContinuationInterceptor] as? CoroutineDispatcher ?: Dispatchers.Default)
            .limitedParallelism(1, "buffering-audio-stream")

    private val window = ByteWindow(maxCacheBytes, startOffset)

    private val sourceRef = atomic(source)
    private val eofRef = atomic(false)
    private val closedRef = atomic(false)
    private val errorRef = atomic<Throwable?>(null)
    private val explicitPlayheadRef = atomic<Long?>(null)
    private val prefetchAheadRef = atomic(prefetch)

    private var source: AudioStream
        get() = sourceRef.value
        set(value) { sourceRef.value = value }

    private var eof: Boolean
        get() = eofRef.value
        set(value) { eofRef.value = value }

    private var closed: Boolean
        get() = closedRef.value
        set(value) { closedRef.value = value }

    private var error: Throwable?
        get() = errorRef.value
        set(value) { errorRef.value = value }

    private var explicitPlayhead: Long?
        get() = explicitPlayheadRef.value
        set(value) { explicitPlayheadRef.value = value }

    /** How much audio to keep buffered ahead of the [playhead]. */
    public var prefetchAhead: Duration
        get() = prefetchAheadRef.value
        set(value) { prefetchAheadRef.value = value }

    /**
     * Absolute byte offset currently being played. The prefetch target is measured from here;
     * defaults to the read position.
     */
    public var playhead: Long
        get() = explicitPlayhead ?: window.readPos
        set(value) {
            explicitPlayhead = value
        }

    /** Absolute offset of the next byte [readAtMostTo] will serve. */
    public val position: Long
        get() = window.readPos

    /** Total bytes currently held in the window. */
    public val bufferedBytes: Long
        get() = window.bufferedBytes

    /** Bytes currently buffered ahead of the [playhead]. */
    public val bufferedAheadBytes: Long
        get() = (window.windowEnd - playhead).coerceAtLeast(0)

    /** Duration currently buffered ahead of the [playhead], or [Duration.ZERO] if the byte rate is unknown. */
    public val bufferedAhead: Duration
        get() = byteRate?.let { (bufferedAheadBytes / it).seconds } ?: Duration.ZERO

    private val prefetchJob: Job = scope.launch(stateDispatcher) {
        while (isActive) {
            val need = prefetchNeed()
            if (closed || eof) {
                delay(POLL)
                continue
            }
            val filled = when {
                closed -> false

                need > 0L -> {
                    fill(need)
                    true
                }
                // the whole content is already buffered, so the stream is at its end
                contentLength != null && window.windowEnd >= contentLength -> {
                    eof = true
                    true
                }
                // unknown length: probe past the target so end-of-stream is detected
                contentLength == null && need == 0L -> {
                    fill(1L)
                    true
                }

                else -> false
            }
            if (!filled) delay(POLL)
        }
    }

    override suspend fun readAtMostTo(dst: ByteArray, startIndex: Int, endIndex: Int): Int {
        require(startIndex <= endIndex) { "startIndex > endIndex" }
        if (startIndex == endIndex) return 0
        var total = 0
        while (true) {
            val done = withContext(stateDispatcher) {
                error?.let { throw it }
                when {
                    closed -> total.takeIf { it > 0 } ?: -1
                    window.readPos < window.windowEnd -> {
                        total += window.serve(dst, startIndex + total, endIndex)
                        total
                    }
                    eof -> total.takeIf { it > 0 } ?: -1
                    else -> null
                }
            }
            if (done != null) return done
            if (total > 0) return total
            delay(READ_POLL)
        }
    }

    /**
     * Repositions the read position to [offset]. Served from the buffered window when possible;
     * otherwise the source is reopened at [offset].
     */
    public suspend fun seekTo(offset: Long) {
        withContext(stateDispatcher) {
            if (window.contains(offset)) {
                window.seekWithin(offset)
                return@withContext
            }
            source.close()
            source = reopen(offset)
            window.reset(offset)
            eof = false
        }
    }

    override fun close() {
        closed = true
        prefetchJob.cancel()
        val _ = runCatching { source.close() }
    }

    /** Reads up to [need] bytes from the source into the window. Runs on [stateDispatcher]. */
    private suspend fun fill(need: Long) {
        var remaining = need
        while (remaining > 0 && !eof && !closed) {
            val size = min(PREFETCH_CHUNK.toLong(), remaining).toInt()
            val chunk = ByteArray(size)
            val read = try {
                source.readAtMostTo(chunk, 0, size)
            } catch (e: Throwable) {
                error = e
                eof = true
                return
            }
            if (read <= 0) {
                eof = true
                return
            }
            window.append(if (read == size) chunk else chunk.copyOf(read))
            remaining -= read
        }
    }

    private fun prefetchNeed(): Long {
        val target = targetBytes()
        val limit = contentLength?.let { min(playhead + target, it) } ?: (playhead + target)
        return limit - window.windowEnd
    }

    private fun targetBytes(): Long {
        val seconds = prefetchAhead.inWholeMilliseconds / 1000.0
        val rate = byteRate ?: return maxCacheBytes
        return (seconds * rate).roundToLong()
    }

    public companion object {
        /** Default cap for buffered data: 32 MiB. */
        public const val DEFAULT_MAX_CACHE_BYTES: Long = 32L shl 20

        private const val PREFETCH_CHUNK = 64 * 1024
        private val POLL = 10.milliseconds
        private val READ_POLL = 5.milliseconds
    }
}

/**
 * Wraps this track's stream in a [BufferingAudioStream] that keeps [prefetch] of audio
 * buffered ahead of the playhead.
 */
public suspend fun StreamingAudioTrack.bufferedStream(
    scope: CoroutineScope,
    prefetch: Duration,
    startOffset: Long = 0,
    maxCacheBytes: Long = BufferingAudioStream.DEFAULT_MAX_CACHE_BYTES,
): BufferingAudioStream {
    val rate = (this as? SegmentedAudioTrack)?.byteRate ?: byteRate()
    // hoisted to a local: a suspend lambda passed inline as a constructor argument miscompiles to
    // invalid wasm (Kotlin 2.4.x)
    val reopen: suspend (Long) -> AudioStream = { offset -> openStream(offset) }
    return BufferingAudioStream(
        reopen = reopen,
        byteRate = rate,
        contentLength = contentLength,
        prefetch = prefetch,
        scope = scope,
        source = openStream(startOffset),
        startOffset = startOffset,
        maxCacheBytes = maxCacheBytes,
    )
}

/** Bytes per second derived from [StreamingAudioTrack.contentLength] and [StreamingAudioTrack.duration], if both are known. */
public fun StreamingAudioTrack.byteRate(): Double? {
    val length = contentLength ?: return null
    val duration = duration ?: return null
    if (duration <= Duration.ZERO) return null
    return length / (duration.inWholeMilliseconds / 1000.0)
}
