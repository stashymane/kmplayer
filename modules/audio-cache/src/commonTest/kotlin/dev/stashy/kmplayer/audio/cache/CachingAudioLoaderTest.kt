package dev.stashy.kmplayer.audio.cache

import dev.stashy.kmplayer.audio.core.AudioLoader
import dev.stashy.kmplayer.audio.core.data.AudioMimeType
import dev.stashy.kmplayer.audio.core.data.AudioSegment
import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.track.*
import dev.stashy.kmplayer.audio.core.stream.AudioStream
import dev.stashy.kmplayer.audio.core.stream.ByteArrayAudioStream
import dev.stashy.kmplayer.audio.core.stream.readAllBytes
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.time.Duration.Companion.seconds

class CachingAudioLoaderTest {
    private fun bufferOf(bytes: ByteArray): AudioStream = ByteArrayAudioStream(bytes)

    private fun trackLoader(loadTrack: () -> AudioTrack): AudioLoader = object : AudioLoader {
        override suspend fun load(source: AudioSource): AudioTrack = loadTrack()

        override suspend fun open(source: AudioSource, offset: Long): AudioStream =
            when (val track = loadTrack()) {
                is BufferedAudioTrack -> ByteArrayAudioStream(track.bytes, offset)
                is StreamingAudioTrack -> track.openStream(offset)
            }
    }

    private class Counter {
        var opens = 0
        val opened = mutableListOf<Int>()
    }

    private fun segmentedTrack(segments: List<ByteArray>, counter: Counter): SegmentedAudioTrack =
        SegmentedAudioTrack(
            mimeType = AudioMimeType.MP3,
            duration = segments.size.seconds,
            segments = segments.indices.map { AudioSegment(AudioSource.Url("https://example.com/s$it.mp3"), 1.seconds) },
            byteRate = segments.first().size.toDouble(),
            url = "https://example.com/track.m3u8",
            openSegment = { index ->
                counter.opens++
                counter.opened += index
                bufferOf(segments[index])
            },
        )

    @Test
    fun segmentsAreCachedIndividually() = runTest {
        val counter = Counter()
        val segments = listOf(byteArrayOf(1, 2, 3, 4), byteArrayOf(5, 6, 7, 8))
        val loader = trackLoader { segmentedTrack(segments, counter) }.cached()
        val track = assertIs<SegmentedAudioTrack>(loader.load(AudioSource.of("https://example.com/track.m3u8")))

        val all = segments[0] + segments[1]
        assertEquals(all.toList(), track.openStream(0).use { it.readAllBytes() }.toList())
        assertEquals(2, counter.opens)

        // second open serves both segments from the cache
        assertEquals(all.toList(), track.openStream(0).use { it.readAllBytes() }.toList())
        assertEquals(2, counter.opens)
    }

    @Test
    fun seekingMapsAcrossCachedSegments() = runTest {
        val counter = Counter()
        val segments = listOf(byteArrayOf(1, 2, 3, 4), byteArrayOf(5, 6, 7, 8))
        val loader = trackLoader { segmentedTrack(segments, counter) }.cached()
        val track = assertIs<SegmentedAudioTrack>(loader.load(AudioSource.of("https://example.com/track.m3u8")))

        // byteRate is 4 B/s, so offset 6 is 2 bytes into the second segment
        assertEquals(listOf<Byte>(7, 8), track.openStream(6).use { it.readAllBytes() }.toList())
        assertEquals(listOf(1), counter.opened)
    }

    @Test
    fun progressiveTrackIsRetainedAfterFullRead() = runTest {
        val data = byteArrayOf(1, 2, 3, 4, 5)
        val counter = Counter()
        val upstream = StreamingAudioTrack(
            mimeType = MP3,
            contentLength = data.size.toLong(),
            duration = 1.seconds,
            url = "https://example.com/a.mp3",
            supportsRanges = true,
            openStream = { offset ->
                counter.opens++
                bufferOf(data.copyOfRange(offset.toInt(), data.size))
            },
        )
        val loader = trackLoader { upstream }.cached()
        val track = assertIs<StreamingAudioTrack>(loader.load(AudioSource.of("https://example.com/a.mp3")))

        assertEquals(data.toList(), track.openStream(0).use { it.readAllBytes() }.toList())
        assertEquals(1, counter.opens)

        // replay is served from the cached whole track
        assertEquals(data.toList(), track.openStream(0).use { it.readAllBytes() }.toList())
        assertEquals(1, counter.opens)

        // and the cached content still honours offsets
        assertEquals(data.drop(2), track.openStream(2).use { it.readAllBytes() }.toList())
        assertEquals(1, counter.opens)
    }

    @Test
    fun abandonedReadIsNotCached() = runTest {
        val data = byteArrayOf(1, 2, 3, 4)
        val counter = Counter()
        val upstream = StreamingAudioTrack(
            mimeType = MP3,
            contentLength = data.size.toLong(),
            duration = 1.seconds,
            url = "https://example.com/a.mp3",
            openStream = {
                counter.opens++
                bufferOf(data)
            },
        )
        val loader = trackLoader { upstream }.cached()
        val track = assertIs<StreamingAudioTrack>(loader.load(AudioSource.of("https://example.com/a.mp3")))

        val source = track.openStream(0)
        val chunk = ByteArray(2)
        val _ = source.readAtMostTo(chunk, 0, 2)
        source.close()
        assertEquals(1, counter.opens)

        // nothing was cached: opening again hits the upstream
        track.openStream(0).close()
        assertEquals(2, counter.opens)
    }

    @Test
    fun bufferedTracksPassThroughUnchanged() = runTest {
        val buffered = BufferedAudioTrack(byteArrayOf(1, 2, 3), WAV)
        val loader = trackLoader { buffered }.cached()
        assertSame(buffered, loader.load(AudioSource.of("https://example.com/a.wav")))
    }

    @Test
    fun userKeysShareContentAcrossDifferingUrls() = runTest {
        val data = byteArrayOf(1, 2, 3, 4)
        val counter = Counter()
        val upstream = StreamingAudioTrack(
            mimeType = MP3,
            contentLength = data.size.toLong(),
            url = "https://example.com/a.mp3",
            openStream = {
                counter.opens++
                bufferOf(data)
            },
        )
        val loader = trackLoader { upstream }.cached()
        val key = "song"

        val first = assertIs<StreamingAudioTrack>(
            loader.load(AudioSource.of("https://example.com/a.mp3?token=1", key)),
        )
        first.openStream(0).use { it.readAllBytes() }
        assertEquals(1, counter.opens)

        // a refreshed token changes the request but not the content
        val second = assertIs<StreamingAudioTrack>(
            loader.load(AudioSource.of("https://example.com/a.mp3?token=2", key)),
        )
        assertEquals(data.toList(), second.openStream(0).use { it.readAllBytes() }.toList())
        assertEquals(1, counter.opens)
    }

    @Test
    fun sourcesWithoutKeysAreDistinctPerUrl() = runTest {
        val data = byteArrayOf(1, 2, 3, 4)
        val counter = Counter()
        val loader = trackLoader {
            StreamingAudioTrack(
                mimeType = MP3,
                openStream = {
                    counter.opens++
                    bufferOf(data)
                },
            )
        }.cached()

        // no key given: each URL is its own source, so the token change is not shared
        val first = assertIs<StreamingAudioTrack>(
            loader.load(AudioSource.of("https://example.com/a.mp3?token=1")),
        )
        first.openStream(0).use { it.readAllBytes() }
        val second = assertIs<StreamingAudioTrack>(
            loader.load(AudioSource.of("https://example.com/a.mp3?token=2")),
        )
        second.openStream(0).use { it.readAllBytes() }
        assertEquals(2, counter.opens)
    }

    @Test
    fun distinctKeysAreCachedSeparately() = runTest {
        val data = byteArrayOf(1, 2, 3, 4)
        val counter = Counter()
        val loader = trackLoader {
            StreamingAudioTrack(
                mimeType = MP3,
                openStream = {
                    counter.opens++
                    bufferOf(data)
                },
            )
        }.cached()

        // same URL, but different content identities
        val first = assertIs<StreamingAudioTrack>(
            loader.load(AudioSource.of("https://example.com/stream", "one")),
        )
        first.openStream(0).use { it.readAllBytes() }
        val second = assertIs<StreamingAudioTrack>(
            loader.load(AudioSource.of("https://example.com/stream", "two")),
        )
        second.openStream(0).use { it.readAllBytes() }
        assertEquals(2, counter.opens)
    }
}
