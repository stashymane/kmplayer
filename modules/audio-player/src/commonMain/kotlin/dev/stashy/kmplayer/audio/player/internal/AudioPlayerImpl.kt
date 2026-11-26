package dev.stashy.kmplayer.audio.player.internal

import dev.stashy.kmplayer.audio.core.track.AudioTrack
import dev.stashy.kmplayer.audio.player.*
import dev.stashy.kmplayer.audio.player.config.AudioPlayerConfig
import dev.stashy.standard.coroutine.runCatchingSuspend
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration

internal class AudioPlayerImpl(
    parentScope: CoroutineScope,
    private val engine: AudioEngine,
    override val config: AudioPlayerConfig = AudioPlayerConfig(),
) : AudioPlayer, AudioPlayerState by engine {
    private val job = SupervisorJob(parentScope.coroutineContext.job)
    override val coroutineContext: CoroutineContext = parentScope.coroutineContext + job

    override val state: StateFlow<PlayerState>
        field = MutableStateFlow<PlayerState>(PlayerState.Idle)

    override val queue: StateFlow<AudioQueue?>
        field = MutableStateFlow<AudioQueue?>(null)

    private var loaded = false
    private var queueJob: Job? = null

    init {
        launch {
            engine.state.collect { engineState ->
                when (engineState) {
                    // don't let a stale Idle event (e.g. from the stop at the start of play())
                    // clobber a Buffering/Failed state set by play()
                    EngineState.Idle ->
                        if (state.value !is PlayerState.Failed && state.value != PlayerState.Buffering) {
                            state.value = PlayerState.Idle
                        }

                    EngineState.Buffering -> state.value = PlayerState.Buffering
                    EngineState.Playing -> state.value = PlayerState.Playing
                    EngineState.Paused -> state.value = PlayerState.Paused
                    EngineState.Ended -> state.value = PlayerState.Completed
                    is EngineState.Error -> if (state.value != PlayerState.Idle) fail(engineState.cause)
                }
            }
        }
    }

    override suspend fun play(file: AudioTrack): Unit = play(file.asQueue())

    override suspend fun play(queue: AudioQueue) {
        stopEngine()
        loaded = false
        queueJob?.cancel()
        this.queue.value = queue

        state.value = PlayerState.Buffering

        runCatchingSuspend { queue.peek() }
            .onSuccess { first ->
                if (first == null) {
                    state.value = PlayerState.Idle
                } else {
                    loadAndPlay(first)
                    queueJob = launch { advanceLoop(queue) }
                }
            }
            .onFailure { cause ->
                fail(cause)
            }
    }

    private suspend fun loadAndPlay(file: AudioTrack) {
        runCatchingSuspend { engine.load(file) }
            .onSuccess {
                loaded = true
                engine.play()
            }
            .onFailure { cause ->
                fail(cause)
            }
    }

    private suspend fun advanceLoop(queue: AudioQueue) {
        while (true) {
            // subscribed only after the state moved past Buffering, so this observes the end
            // of the current track, not a stale Completed from a previous one
            val end = state.first {
                it == PlayerState.Completed || it == PlayerState.Idle || it is PlayerState.Failed
            }
            if (end != PlayerState.Completed) return
            val next = runCatchingSuspend { queue.next() }
                .getOrElse { cause ->
                    fail(cause)
                    return
                }
            if (next == null) return // queue exhausted, stay Completed
            loadAndPlay(next)
        }
    }

    override suspend fun pause() {
        if (loaded) engine.pause()
    }

    override suspend fun resume() {
        if (loaded) engine.play()
    }

    override suspend fun stop() {
        queueJob?.cancel()
        queue.value = null
        stopEngine()
        loaded = false
        state.value = PlayerState.Idle
    }

    override suspend fun seekTo(position: Duration) {
        if (!loaded) return
        runCatchingSuspend { engine.seekTo(position) }
            .onFailure { fail(it) }
    }

    override fun close() {
        // AutoCloseable: non-suspending teardown — cancel the queue and release the engine
        // (which only cancels jobs and closes resources)
        queueJob?.cancel()
        queue.value = null
        loaded = false
        state.value = PlayerState.Idle
        engine.release()
        job.cancel()
    }

    private suspend fun fail(cause: Throwable) {
        loaded = false
        stopEngine()
        state.value = PlayerState.Failed(cause)
    }

    private suspend fun stopEngine(): Result<Unit> = runCatchingSuspend {
        engine.stop()
    }
}
