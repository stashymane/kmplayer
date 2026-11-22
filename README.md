# kmplayer

Kotlin Multiplatform audio player library (JVM, Android, JS, WASM) with a small,
coroutine-based, composable API.

## Usage

```kotlin
val scope = CoroutineScope(Dispatchers.Default + Job())
val player = AudioPlayer(scope)

val loader = HttpClient().asAudioLoader().cached() // Uses a Ktor HttpClient as a loader (with track/segment cache)

val track = loader.load(AudioSource("https://example.com/song.mp3"))
player.play(track)

player.state.collect { println(it) }        // Idle, Buffering, Playing, Paused, Completed, Failed
player.position.collect { println(it) }     // playback position
player.duration.value                       // total duration when known

player.pause()
player.resume()
player.seekTo(30.toDuration(DurationUnit.SECONDS))
player.volume = 0.5f
player.stop()
player.close()
```
