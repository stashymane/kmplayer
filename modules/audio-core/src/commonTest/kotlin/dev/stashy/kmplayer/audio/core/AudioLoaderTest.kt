package dev.stashy.kmplayer.audio.core

import dev.stashy.kmplayer.audio.core.data.AudioMimeType
import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.stream.AudioStream
import dev.stashy.kmplayer.audio.core.stream.ByteArrayAudioStream
import dev.stashy.kmplayer.audio.core.stream.readAllBytes
import dev.stashy.kmplayer.audio.core.track.SegmentedAudioTrack
import dev.stashy.kmplayer.audio.core.track.StreamingAudioTrack
import kotlinx.coroutines.test.runTest
import kotlin.test.*
import kotlin.time.Duration.Companion.seconds

class AudioLoaderTest {
    private val mediaPlaylist = """
        #EXTM3U
        #EXT-X-VERSION:3
        #EXT-X-TARGETDURATION:1
        #EXT-X-PLAYLIST-TYPE:VOD
        #EXTINF:1.0,
        sample_00.mp3
        #EXTINF:1.0,
        sample_01.mp3
        #EXT-X-ENDLIST
    """.trimIndent()

    @Test
    fun `progressive source uses metadata and opens lazily`() = runTest {
        val bytes = ByteArray(100) { it.toByte() }
        val streams = FakeLoader(
            content = mapOf("tracks/test.mp3" to bytes),
            urls = mapOf("tracks/test.mp3" to "native://tracks/test.mp3"),
        )

        val track = assertIs<StreamingAudioTrack>(
            streams.load(AudioSource.of("tracks/test.mp3")),
        )

        assertEquals(AudioMimeType.MP3, track.mimeType)
        assertEquals(bytes.size.toLong(), track.contentLength)
        assertEquals("native://tracks/test.mp3", track.url)
        assertTrue(track.supportsRanges)
        assertTrue(streams.opened.isEmpty())
        assertEquals(
            bytes.copyOfRange(25, bytes.size).toList(),
            track.openStream(25).use { it.readAllBytes() }.toList()
        )
        assertEquals(listOf("tracks/test.mp3" to 25L), streams.opened)
    }

    @Test
    fun `local media playlist resolves and reads segments through the loader`() = runTest {
        val first = byteArrayOf(1, 2, 3, 4)
        val second = byteArrayOf(5, 6, 7, 8)
        val streams = FakeLoader(
            content = mapOf(
                "segments/playlist.m3u8" to mediaPlaylist.encodeToByteArray(),
                "segments/sample_00.mp3" to first,
                "segments/sample_01.mp3" to second,
            ),
        )

        val track = assertIs<SegmentedAudioTrack>(
            streams.load(AudioSource.of("segments/playlist.m3u8")),
        )

        assertEquals(AudioMimeType.MP3, track.mimeType)
        assertEquals(2.seconds, track.duration)
        assertEquals(listOf("segments/sample_00.mp3", "segments/sample_01.mp3"), track.segments.map { it.url.value })
        assertEquals(4.0, track.byteRate)
        assertNull(track.contentLength)
        assertEquals(listOf("segments/playlist.m3u8" to 0L), streams.opened)
        assertEquals(listOf("segments/sample_00.mp3"), streams.metadataRequests)

        assertEquals((first + second).toList(), track.openStream(0).use { it.readAllBytes() }.toList())
        assertEquals(listOf<Byte>(7, 8), track.openStream(6).use { it.readAllBytes() }.toList())
    }

    @Test
    fun `master playlist follows its preferred variant and bitrate`() = runTest {
        val streams = FakeLoader(
            content = mapOf(
                "media/master.m3u8" to """
                    #EXTM3U
                    #EXT-X-STREAM-INF:BANDWIDTH=32000,AVERAGE-BANDWIDTH=16000
                    variant.m3u8
                """.trimIndent().encodeToByteArray(),
                "media/variant.m3u8" to mediaPlaylist.encodeToByteArray(),
                "media/sample_00.mp3" to byteArrayOf(1, 2, 3, 4),
                "media/sample_01.mp3" to byteArrayOf(5, 6, 7, 8),
            ),
            urls = mapOf("media/variant.m3u8" to "native://variant"),
        )

        val track = assertIs<SegmentedAudioTrack>(
            streams.load(AudioSource.of("media/master.m3u8")),
        )

        assertEquals(16000.0 / 8, track.byteRate)
        assertEquals("media/sample_00.mp3", track.segments.first().url.value)
        assertEquals("native://variant", track.url)
    }

    @Test
    fun `hls content type is detected without a manifest extension`() = runTest {
        val streams = FakeLoader(
            content = mapOf(
                "media/stream" to mediaPlaylist.encodeToByteArray(),
                "media/sample_00.mp3" to byteArrayOf(1, 2, 3, 4),
                "media/sample_01.mp3" to byteArrayOf(5, 6, 7, 8),
            ),
            metadata = mapOf(
                "media/stream" to AudioLoader.Metadata(
                    mimeType = AudioMimeType("application/vnd.apple.mpegurl"),
                ),
            ),
        )

        val track = assertIs<SegmentedAudioTrack>(
            streams.load(AudioSource.of("media/stream")),
        )

        assertEquals(2, track.segments.size)
        assertEquals("media/stream", streams.metadataRequests.first())
    }

    private class FakeLoader(
        private val content: Map<String, ByteArray>,
        private val metadata: Map<String, AudioLoader.Metadata> = emptyMap(),
        private val urls: Map<String, String> = emptyMap(),
    ) : AudioLoader {
        val opened = mutableListOf<Pair<String, Long>>()
        val metadataRequests = mutableListOf<String>()

        override suspend fun open(source: AudioSource, offset: Long): AudioStream {
            opened += source.url.value to offset
            return ByteArrayAudioStream(content.getValue(source.url.value), offset)
        }

        override suspend fun metadata(source: AudioSource): AudioLoader.Metadata {
            metadataRequests += source.url.value
            return metadata[source.url.value] ?: AudioLoader.Metadata(
                contentLength = content[source.url.value]?.size?.toLong(),
                supportsRanges = true,
            )
        }

        override fun url(source: AudioSource): String? = urls[source.url.value]
    }
}
