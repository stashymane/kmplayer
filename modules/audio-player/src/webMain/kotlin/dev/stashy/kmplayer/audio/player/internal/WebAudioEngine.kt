@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.stashy.kmplayer.audio.player.internal

import dev.stashy.kmplayer.audio.core.stream.byteRate
import dev.stashy.kmplayer.audio.core.stream.readAllBytes
import dev.stashy.kmplayer.audio.core.track.AudioTrack
import dev.stashy.kmplayer.audio.core.track.BufferedAudioTrack
import dev.stashy.kmplayer.audio.core.track.SegmentedAudioTrack
import dev.stashy.kmplayer.audio.core.track.StreamingAudioTrack
import dev.stashy.kmplayer.audio.player.config.AudioPlayerConfig
import kotlinx.browser.document
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.w3c.dom.HTMLAudioElement
import org.w3c.dom.mediasource.MediaSource
import org.w3c.dom.url.URL
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * Plays audio through an [HTMLAudioElement]. URL-backed [StreamingAudioTrack]s are handed
 * to the browser directly (native progressive streaming, instant playback); other files
 * are served from a blob object URL.
 */
internal class WebAudioEngine(
    private val config: AudioPlayerConfig = AudioPlayerConfig(),
) : AudioEngine {
    private val element = document.createElement("audio") as HTMLAudioElement
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    override val state: StateFlow<EngineState>
        field = MutableStateFlow<EngineState>(EngineState.Idle)

    override val position: StateFlow<Duration>
        field = MutableStateFlow(Duration.ZERO)

    override val duration: StateFlow<Duration?>
        field = MutableStateFlow<Duration?>(null)

    override val volumeState: StateFlow<Float>
        field = MutableStateFlow(1f)

    override var volume: Float
        get() = volumeState.value
        set(value) {
            val coerced = value.coerceIn(0f, 1f)
            volumeState.value = coerced
            element.volume = coerced.toDouble()
        }

    private var objectUrl: String? = null
    private var loaded = false
    private var loadGeneration = 0L
    private var playRequest = 0L
    private var waitingJob: Job? = null
    private var segmentedPlayback: SegmentedMediaSourcePlayback? = null

    init {
        element.preload =
            if (config.buffering.whilePlaying > Duration.ZERO || config.buffering.whilePaused > Duration.ZERO) {
                "auto"
            } else {
                "none"
            }
        element.addEventListener("volumechange") {
            // external volume changes (element.volume set from outside) are reported back
            volumeState.value = element.volume.toFloat()
        }
        element.addEventListener("playing") {
            if (!loaded) return@addEventListener
            cancelWaiting()
            state.value = EngineState.Playing
            updateDuration()
        }
        element.addEventListener("pause") {
            if (loaded && !element.ended) state.value = EngineState.Paused
        }
        element.addEventListener("ended") {
            if (!loaded) return@addEventListener
            cancelWaiting()
            state.value = EngineState.Ended
        }
        element.addEventListener("waiting") {
            if (!loaded || state.value != EngineState.Playing) return@addEventListener
            // Browsers fire `waiting` briefly on seeks even when the target position is
            // already buffered. Only report Buffering when playback is actually starved —
            // and give a fast resume a chance first, so instant seeks stay "Playing".
            if (hasBufferedData()) return@addEventListener
            cancelWaiting()
            waitingJob = scope.launch {
                delay(BUFFERING_GRACE)
                if (loaded && state.value == EngineState.Playing && !hasBufferedData()) {
                    state.value = EngineState.Buffering
                }
            }
        }
        element.addEventListener("canplay") { cancelWaiting() }
        element.addEventListener("durationchange") { if (loaded) updateDuration() }
        element.addEventListener("timeupdate") {
            if (!loaded) return@addEventListener
            cancelWaiting()
            updatePosition()
        }
        element.addEventListener("error") {
            if (!loaded) return@addEventListener
            cancelWaiting()
            val code = element.error?.code ?: -1
            state.value = EngineState.Error(PlaybackException("Media error (code $code)"))
        }
        scope.launch {
            while (isActive) {
                delay(POSITION_TICK)
                if (state.value == EngineState.Playing) updatePosition()
            }
        }
    }

    override suspend fun load(file: AudioTrack) {
        val generation = ++loadGeneration
        playRequest++
        loaded = false
        cancelWaiting()
        segmentedPlayback?.stop()
        segmentedPlayback = null
        releaseUrl()

        if (startSegmentedStreaming(file, generation)) {
            // the MediaSource owns element.load() and appends data as it arrives
        } else {
            when (file) {
                is BufferedAudioTrack -> {
                    objectUrl = file.bytes.toBlobUrl(file.mimeType)
                    element.src = objectUrl!!
                }

                // fallback when the browser cannot stream this format through MediaSource
                is SegmentedAudioTrack -> {
                    val bytes = file.openStream(0).use { it.readAllBytes() }
                    objectUrl = bytes.toBlobUrl(file.mimeType)
                    element.src = objectUrl!!
                }

                is StreamingAudioTrack -> {
                    if (file.url != null) {
                        element.src = file.url!!
                    } else {
                        val bytes = file.openStream(0).use { it.readAllBytes() }
                        objectUrl = bytes.toBlobUrl(file.mimeType)
                        element.src = objectUrl!!
                    }
                }
            }
            if (generation != loadGeneration) return
            element.load()
        }
        if (generation != loadGeneration) return
        loaded = true
        position.value = Duration.ZERO
        duration.value = file.duration
        state.value = EngineState.Buffering
    }

    private suspend fun startSegmentedStreaming(file: AudioTrack, generation: Long): Boolean {
        if (file !is StreamingAudioTrack) return false
        if (!MediaSource.isTypeSupported(file.mimeType.value)) return false
        // MSE playback maps byte offsets to the timeline, which needs a known byte rate
        val rate = (file as? SegmentedAudioTrack)?.byteRate ?: file.byteRate()
        if (rate == null || rate <= 0) return false
        val playback = SegmentedMediaSourcePlayback(element, scope, config.buffering, onError = { cause ->
            if (loaded && generation == loadGeneration) state.value = EngineState.Error(cause)
        })
        playback.load(file)
        segmentedPlayback = playback
        return true
    }

    override suspend fun play() = startPlayback()

    private fun startPlayback() {
        if (!loaded) return
        val generation = loadGeneration
        val request = ++playRequest
        element.volume = volume.toDouble()
        // play() returns a promise that rejects when the browser blocks autoplay; surface it
        // instead of leaving an unhandled rejection
        val _ = element.play().catch {
            if (loaded && generation == loadGeneration && request == playRequest) {
                state.value = EngineState.Error(
                    IllegalStateException("Playback was blocked by the browser (user interaction required)")
                )
            }
            null
        }
    }

    override suspend fun pause() {
        if (!loaded) return
        playRequest++
        cancelWaiting()
        element.pause()
    }

    override suspend fun stop() = stopPlayback()

    private fun stopPlayback() {
        loadGeneration++
        playRequest++
        loaded = false
        cancelWaiting()
        segmentedPlayback?.stop()
        segmentedPlayback = null
        element.pause()
        val _ = runCatching { element.currentTime = 0.0 }
        element.removeAttribute("src")
        element.load()
        releaseUrl()
        position.value = Duration.ZERO
        state.value = EngineState.Idle
    }

    override suspend fun seekTo(position: Duration) {
        val segmented = segmentedPlayback
        if (segmented != null) {
            segmented.seekTo(position)
        } else {
            element.currentTime = position.inWholeMilliseconds / 1000.0
        }
        updatePosition()
    }

    override fun release() {
        stopPlayback()
        scope.cancel()
    }

    private fun updatePosition() {
        position.value = (element.currentTime * 1000).toLong().milliseconds
    }

    /** Whether the element's current position falls inside a buffered range. */
    private fun hasBufferedData(): Boolean {
        val ranges = element.buffered
        val time = element.currentTime
        for (index in 0 until ranges.length) {
            if (time >= ranges.start(index) && time < ranges.end(index)) return true
        }
        return false
    }

    private fun cancelWaiting() {
        waitingJob?.cancel()
        waitingJob = null
    }

    private fun updateDuration() {
        val seconds = element.duration
        if (!seconds.isNaN() && seconds.isFinite() && seconds > 0) {
            duration.value = (seconds * 1000).toLong().milliseconds
        }
    }

    private fun releaseUrl() {
        objectUrl?.let { runCatching { URL.revokeObjectURL(it) } }
        objectUrl = null
    }

    private class PlaybackException(message: String) : Exception(message)

    private companion object {
        val POSITION_TICK: Duration = 200.milliseconds

        /** How long playback may stall before [EngineState.Buffering] is reported. */
        val BUFFERING_GRACE: Duration = 200.milliseconds
    }
}

internal actual fun createAudioEngine(config: AudioPlayerConfig): AudioEngine = WebAudioEngine(config)
