package dev.stashy.kmplayer.samples.player

import dev.stashy.kmplayer.audio.cache.cached
import dev.stashy.kmplayer.audio.core.AudioLoader
import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.loader.asAudioLoader
import dev.stashy.kmplayer.audio.loader.file.FileAudioLoader
import dev.stashy.kmplayer.audio.player.AudioPlayer
import dev.stashy.kmplayer.audio.player.AudioQueue
import dev.stashy.kmplayer.audio.player.PlayerState
import dev.stashy.kmplayer.audio.playlist.AudioPlaylist
import dev.stashy.kmplayer.audio.playlist.asQueue
import dev.stashy.kmplayer.samples.loader.SampleSources
import dev.stashy.kmplayer.samples.loader.sampleResourceLoader
import io.ktor.client.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val PREVIEW = 5.seconds
private val POSITION_POLL_INTERVAL = 250.milliseconds

/**
 * Previews the bundled sample, or the paths passed as arguments, [PREVIEW] from a random
 * position each:
 *
 *     ./gradlew :samples:player-sample:run --args="file:///music/a.mp3 https://example.com/b.mp3"
 *
 * Bundled resources use `compose-resource://` URIs, local files `file://` URIs (or plain paths),
 * and anything else is fetched over HTTP, in that order.
 */
fun main(args: Array<String>) = runBlocking {
    val scope = CoroutineScope(Dispatchers.Default + Job())
    val player = AudioPlayer(scope) {
        buffering { tracksAhead = 1 }
    }

    val loader = AudioLoader(
        sampleResourceLoader(),
        FileAudioLoader(),
        HttpClient().asAudioLoader().cached(),
    )

    val sources = args.map { AudioSource.of(it) }.ifEmpty {
        SampleSources.TRACKS.flatMap { track -> track.versions.map { (_, source) -> source } }
    }
    val playlist = AudioPlaylist(sources)
    val queue = playlist.asQueue(player, loader)

    scope.launch {
        playlist.currentIndex.collect { index ->
            index?.let { current ->
                println("track: ${current + 1}/${playlist.size.value} ${playlist.items.value.getOrNull(current)}")
            }
        }
    }
    scope.launch {
        var lastSecond = -1L
        while (isActive) {
            delay(POSITION_POLL_INTERVAL)
            if (player.state.value == PlayerState.Playing) {
                val second = player.position.value.inWholeSeconds
                if (second != lastSecond) {
                    lastSecond = second
                    println("position: ${player.position.value} / ${player.duration.value ?: "?"}")
                }
            }
        }
    }

    player.play(queue)
    previewTracks(player, queue)
    println("Final state: ${player.state.value}")

    player.close()
    scope.coroutineContext[Job]!!.cancelAndJoin()
}

/** Plays each queued track for [PREVIEW], starting at a random position within it. */
private suspend fun previewTracks(player: AudioPlayer, queue: AudioQueue) {
    while (true) {
        val state = player.state.first {
            it == PlayerState.Playing || it is PlayerState.Failed || it == PlayerState.Idle
        }
        if (state != PlayerState.Playing) return

        val duration = player.duration.value
        if (duration != null && duration > PREVIEW) {
            val latestStart = (duration - PREVIEW).inWholeMilliseconds.coerceAtLeast(0)
            player.seekTo(Random.nextLong(latestStart).milliseconds)
        }
        delay(PREVIEW)

        if (!queue.hasNext.value) {
            player.stop()
            return
        }
        queue.next()
        player.play(queue)
    }
}
