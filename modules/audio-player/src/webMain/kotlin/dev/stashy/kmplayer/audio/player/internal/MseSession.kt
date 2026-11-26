@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.stashy.kmplayer.audio.player.internal

import kotlinx.coroutines.delay
import org.khronos.webgl.Int8Array
import org.w3c.dom.HTMLAudioElement
import org.w3c.dom.mediasource.MediaSource
import org.w3c.dom.mediasource.SourceBuffer
import org.w3c.dom.url.URL
import kotlin.time.Duration.Companion.milliseconds

/**
 * Narrow seam over a [MediaSource] so the append sequencing in [SegmentedMediaSourcePlayback] can
 * be unit-tested with a fake that simulates browser quirks.
 */
internal interface MseSession {
    val readyState: String
    var duration: Double
    fun endOfStream()
    fun addSourceBuffer(mimeType: String): MseBuffer
    fun onSourceOpen(block: () -> Unit)
    fun attachTo(element: HTMLAudioElement)
    fun detach()
}

/** Narrow seam over a [SourceBuffer]. */
internal interface MseBuffer {
    val bufferedRanges: List<ClosedFloatingPointRange<Double>>

    /** Submits [data] for parsing; throws synchronously on quota/closed errors. */
    fun append(data: Int8Array)

    /**
     * Switches to `sequence` append mode: frames are placed continuously after the previous ones,
     * so presentation timestamps come from actual frame durations instead of an estimated byte
     * rate (which drifts on VBR content and causes gaps/overlaps at every append boundary).
     */
    fun setSequenceMode()

    /** Sets the timestamp offset; returns false (instead of throwing) while the parser is busy. */
    fun trySetTimestampOffset(seconds: Double): Boolean

    /** Resets the append state machine out of PARSING_MEDIA_SEGMENT; keeps committed ranges. */
    fun abort()

    /** Resolves once no append/abort is in flight. */
    suspend fun awaitAppendDone()
}

internal class RealMseSession : MseSession {
    private val media = MediaSource()
    private var objectUrl: String? = null

    override val readyState: String
        get() = mediaState(media)

    override var duration: Double
        get() = runCatching { media.duration }.getOrDefault(Double.NaN)
        set(value) {
            if (readyState == "open") {
                val _ = runCatching { media.duration = value }
            }
        }

    override fun endOfStream() {
        if (readyState == "open")
            domEndOfStream(media)
    }

    override fun addSourceBuffer(mimeType: String): MseBuffer = RealMseBuffer(media.addSourceBuffer(mimeType))

    override fun onSourceOpen(block: () -> Unit) {
        media.addEventListener("sourceopen") { block() }
    }

    override fun attachTo(element: HTMLAudioElement) {
        objectUrl = URL.createObjectURL(media)
        element.src = objectUrl!!
        element.load()
    }

    override fun detach() {
        objectUrl?.let { runCatching { URL.revokeObjectURL(it) } }
        objectUrl = null
    }
}

internal class RealMseBuffer(private val delegate: SourceBuffer) : MseBuffer {
    /**
     * True while an append is in flight; cleared on updateend/error. The `updating` property can
     * read false while the parser is still busy, so this flag is the reliable signal.
     */
    private var appendInFlight = false

    init {
        delegate.run { addEventListener("updateend", { appendInFlight = false }) }
        delegate.addEventListener("error") { appendInFlight = false }
    }

    override val bufferedRanges: List<ClosedFloatingPointRange<Double>>
        get() {
            val ranges = delegate.buffered
            return (0 until ranges.length).map { ranges.start(it)..ranges.end(it) }
        }

    override fun append(data: Int8Array) {
        delegate.appendBuffer(data)
        appendInFlight = true
    }

    override fun setSequenceMode() {
        setMode(delegate, "sequence")
    }

    override fun trySetTimestampOffset(seconds: Double): Boolean =
        runCatching { delegate.timestampOffset = seconds }.isSuccess

    override fun abort() {
        delegate.abort()
    }

    override suspend fun awaitAppendDone() {
        while (appendInFlight) delay(AWAIT_POLL)
    }

    private companion object {
        val AWAIT_POLL = 10.milliseconds
    }
}

@JsFun("(media) => media.endOfStream()")
private external fun domEndOfStream(media: MediaSource)

@JsFun("(media) => media.readyState")
private external fun mediaState(media: MediaSource): String

@JsFun("(buffer, mode) => { buffer.mode = mode; }")
private external fun setMode(buffer: SourceBuffer, mode: String)
