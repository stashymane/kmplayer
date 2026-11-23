package dev.stashy.kmplayer.audio.loader

import dev.stashy.kmplayer.audio.core.AudioLoader
import dev.stashy.kmplayer.audio.core.data.AudioMimeType
import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.stream.AudioStream
import dev.stashy.kmplayer.audio.core.stream.readAllBytes
import dev.stashy.kmplayer.audio.core.track.SegmentedAudioTrack
import io.ktor.client.*
import io.ktor.client.engine.mock.*
import io.ktor.client.request.*
import io.ktor.http.*
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class HlsAudioLoaderTest {
    private val segmentA = byteArrayOf(1, 2, 3, 4)
    private val segmentB = byteArrayOf(5, 6, 7, 8)

    private fun clientWith(manifest: String): HttpClient =
        HttpClient(MockEngine { request ->
            val path = request.url.encodedPath
            when {
                path.endsWith("/variant.m3u8") -> respond(
                    mediaPlaylist,
                    HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentType to listOf("application/vnd.apple.mpegurl")),
                )

                path.endsWith(".m3u8") -> respond(
                    manifest,
                    HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentType to listOf("application/vnd.apple.mpegurl")),
                )

                path.endsWith("/seg0.mp3") -> respondSegment(segmentA)
                path.endsWith("/seg1.mp3") -> respondSegment(segmentB)

                else -> respondError(HttpStatusCode.NotFound)
            }
        })

    private val mediaPlaylist = """
        #EXTM3U
        #EXT-X-VERSION:3
        #EXT-X-TARGETDURATION:1
        #EXT-X-PLAYLIST-TYPE:VOD
        #EXTINF:1.0,
        seg0.mp3
        #EXTINF:1.0,
        seg1.mp3
        #EXT-X-ENDLIST
    """.trimIndent()

    private fun MockRequestHandleScope.respondSegment(data: ByteArray): HttpResponseData = respond(
        data,
        HttpStatusCode.OK,
        headersOf(
            HttpHeaders.ContentType to listOf("audio/mpeg"),
            HttpHeaders.ContentRange to listOf("bytes 0-${data.size - 1}/${data.size}"),
        ),
    )

    @Test
    fun mediaPlaylistBecomesSegmentedTrack() = runTest {
        val loader = clientWith(mediaPlaylist).asAudioLoader()
        val track = assertIs<SegmentedAudioTrack>(loader.load(AudioSource.of("https://example.com/media/track.m3u8")))

        assertEquals(AudioMimeType.MP3, track.mimeType)
        assertEquals(2.seconds, track.duration)
        assertEquals(
            listOf("https://example.com/media/seg0.mp3", "https://example.com/media/seg1.mp3"),
            track.segments.map { it.url.value },
        )
        assertEquals(4.0, track.byteRate) // 4 bytes per 1s segment
        assertTrue(track.supportsRanges)

        val bytes = track.openStream(0).use { it.readAllBytes() }
        assertEquals((segmentA + segmentB).toList(), bytes.toList())
    }

    @Test
    fun segmentsDeriveTheirKeysFromTheSourceKey() = runTest {
        val loader = clientWith(mediaPlaylist).asAudioLoader()
        val source = AudioSource.of("https://example.com/media/track.m3u8?token=abc", "episode-42")

        // the default load() uses this wrapper's open(), so each opened source's key is captured
        val keys = mutableListOf<AudioSource.Key>()
        val recording = object : AudioLoader {
            override suspend fun open(source: AudioSource, offset: Long): AudioStream {
                keys += source.key
                return loader.open(source, offset)
            }
        }
        assertIs<SegmentedAudioTrack>(recording.load(source)).openStream(0).use { it.readAllBytes() }

        assertEquals(
            listOf(
                source.key, // the manifest itself
                source.key.derived("https://example.com/media/seg0.mp3"),
                source.key.derived("https://example.com/media/seg1.mp3"),
            ),
            keys,
        )
    }

    @Test
    fun masterPlaylistFollowsFirstVariant() = runTest {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=32000,AVERAGE-BANDWIDTH=16000
            variant.m3u8
        """.trimIndent()
        val loader = clientWith(master).asAudioLoader()
        val track = assertIs<SegmentedAudioTrack>(loader.load(AudioSource.of("https://example.com/media/master.m3u8")))

        assertEquals(2, track.segments.size)
        assertEquals(16000.0 / 8, track.byteRate) // AVERAGE-BANDWIDTH wins
        assertEquals("https://example.com/media/seg0.mp3", track.segments.first().url.value)
    }

    @Test
    fun seekingUsesSegmentMapping() = runTest {
        val loader = clientWith(mediaPlaylist).asAudioLoader()
        val track = assertIs<SegmentedAudioTrack>(loader.load(AudioSource.of("https://example.com/media/track.m3u8")))

        // byteRate 4 B/s: offset 6 is 2 bytes into the second segment
        val bytes = track.openStream(6).use { it.readAllBytes() }
        assertEquals(listOf<Byte>(7, 8), bytes.toList())
    }

    @Test
    fun relativeSegmentsResolveAgainstManifestDirectory() = runTest {
        val manifest = """
            #EXTM3U
            #EXTINF:1.0,
            seg0.mp3
            #EXT-X-ENDLIST
        """.trimIndent()
        val loader = clientWith(manifest).asAudioLoader()
        val track = assertIs<SegmentedAudioTrack>(
            loader.load(AudioSource.of("https://example.com/media/track.m3u8?token=abc"))
        )
        assertEquals("https://example.com/media/seg0.mp3", track.segments.single().url.value)
    }
}
