package dev.stashy.kmplayer.audio.loader

import dev.stashy.kmplayer.audio.core.UnsupportedAudioSourceException
import dev.stashy.kmplayer.audio.core.data.AudioMimeType
import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.stream.readAllBytes
import dev.stashy.kmplayer.audio.core.track.SegmentedAudioTrack
import dev.stashy.kmplayer.audio.core.track.StreamingAudioTrack
import io.ktor.client.*
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class HttpClientAudioLoaderTest {
    private val content = ByteArray(1000) { (it % 251).toByte() }

    private fun rangeAwareClient(): HttpClient = HttpClient(MockEngine { request ->
        val range = request.headers[HttpHeaders.Range]
        if (range != null) {
            val (start, end) = range.removePrefix("bytes=").split("-")
            val from = start.toLong()
            val to = if (end.isEmpty()) content.size - 1L else end.toLong()
            respond(
                content.copyOfRange(from.toInt(), (to + 1).toInt()),
                HttpStatusCode.PartialContent,
                headersOf(
                    HttpHeaders.ContentRange to listOf("bytes $from-$to/${content.size}"),
                    HttpHeaders.ContentType to listOf("audio/wav"),
                    HttpHeaders.AcceptRanges to listOf("bytes"),
                ),
            )
        } else {
            respond(
                content,
                HttpStatusCode.OK,
                headersOf(
                    HttpHeaders.ContentType to listOf("audio/wav"),
                    HttpHeaders.AcceptRanges to listOf("bytes"),
                ),
            )
        }
    })

    private fun plainClient(): HttpClient = HttpClient(MockEngine {
        respond(
            content,
            HttpStatusCode.OK,
            headersOf(
                HttpHeaders.ContentType to listOf("audio/wav"),
                HttpHeaders.ContentLength to listOf(content.size.toString()),
            ),
        )
    })

    @Test
    fun urlBecomesStreamingFileWithProbedMetadata() = runTest {
        val loader = rangeAwareClient().asAudioLoader()
        val file = assertIs<StreamingAudioTrack>(loader.load(AudioSource.of("https://example.com/a.wav")))

        assertEquals(AudioMimeType.WAV, file.mimeType)
        assertEquals(1000L, file.contentLength)
        assertEquals("https://example.com/a.wav", file.url)
        assertTrue(file.supportsRanges)
    }

    @Test
    fun openStreamReadsFromOffsetViaRangeRequest() = runTest {
        val loader = rangeAwareClient().asAudioLoader()
        val file = assertIs<StreamingAudioTrack>(loader.load(AudioSource.of("https://example.com/a.wav")))

        val bytes = file.openStream(400).use { it.readAllBytes() }
        assertEquals(content.copyOfRange(400, content.size).toList(), bytes.toList())
    }

    @Test
    fun openAudioStreamReadsFromOffsetViaRangeRequest() = runTest {
        val bytes = rangeAwareClient()
            .openAudioStream(AudioSource.Url("https://example.com/a.wav"), 400)
            .use { it.readAllBytes() }
        assertEquals(content.copyOfRange(400, content.size).toList(), bytes.toList())
    }

    @Test
    fun openStreamFromStartReadsWholeContent() = runTest {
        val loader = rangeAwareClient().asAudioLoader()
        val file = assertIs<StreamingAudioTrack>(loader.load(AudioSource.of("https://example.com/a.wav")))

        val bytes = file.openStream(0).use { it.readAllBytes() }
        assertEquals(content.toList(), bytes.toList())
    }

    @Test
    fun serverWithoutRangeSupportYieldsNonSeekableFile() = runTest {
        val loader = plainClient().asAudioLoader()
        val file = assertIs<StreamingAudioTrack>(loader.load(AudioSource.of("https://example.com/a.wav")))

        assertFalse(file.supportsRanges)
        assertEquals(1000L, file.contentLength) // Content-Length of the full-body response
        assertEquals(AudioMimeType.WAV, file.mimeType)
    }

    @Test
    fun mimeTypeFallsBackToExtension() = runTest {
        val client = HttpClient(MockEngine {
            respond(content, HttpStatusCode.OK, headersOf(HttpHeaders.AcceptRanges to listOf("bytes")))
        })
        val loader = client.asAudioLoader()
        val file = assertIs<StreamingAudioTrack>(loader.load(AudioSource.of("https://example.com/song.mp3")))
        assertEquals(AudioMimeType.MP3, file.mimeType)
    }

    @Test
    fun `a base url without a file component is treated as a directory`() {
        fun url(relative: String) = HttpAudioLoader(plainClient(), baseUrl = "http://example.com/app")
            .url(AudioSource.of(relative))

        assertEquals("http://example.com/app/media/a.wav", url("media/a.wav"))
        assertEquals("http://example.com/app/media/a.wav", url("./media/a.wav"))
        assertEquals("http://example.com/media/a.wav", url("../media/a.wav"))
        assertEquals("http://example.com/abs.wav", url("/abs.wav"))
        assertEquals(
            "http://example.com/app/media/a.wav",
            HttpAudioLoader(plainClient(), baseUrl = "http://example.com/app?x=1").url(AudioSource.of("media/a.wav")),
        )
    }

    @Test
    fun `scheme-less sources resolve against the base url like on the web`() = runTest {
        val requested = mutableListOf<String>()
        val client = HttpClient(MockEngine { request ->
            requested += request.url.toString()
            respond(
                content,
                HttpStatusCode.OK,
                headersOf(
                    HttpHeaders.ContentType to listOf("audio/wav"),
                    HttpHeaders.ContentLength to listOf(content.size.toString()),
                ),
            )
        })
        val loader = HttpAudioLoader(client, baseUrl = "https://example.com/app/index.html")

        assertTrue(loader.isSupported(AudioSource.of("media/a.wav")))
        assertEquals("https://example.com/app/media/a.wav", loader.url(AudioSource.of("media/a.wav")))
        assertEquals("https://example.com/seg.mp3", loader.url(AudioSource.of("../seg.mp3")))
        assertEquals("https://example.com/abs.mp3", loader.url(AudioSource.of("/abs.mp3")))
        assertEquals("https://cdn.example.com/a.mp3", loader.url(AudioSource.of("//cdn.example.com/a.mp3")))

        assertEquals(1000L, loader.metadata(AudioSource.of("media/a.wav")).contentLength)
        assertEquals(
            content.toList(),
            loader.open(AudioSource.of("media/a.wav")).use { it.readAllBytes() }.toList(),
        )
        assertTrue(requested.all { it.startsWith("https://example.com/app/media/a.wav") })
    }

    @Test
    fun `relative sources can be disabled`() = runTest {
        val loader = HttpAudioLoader(plainClient(), baseUrl = "https://example.com/app/", relativePaths = false)

        assertTrue(loader.isSupported(AudioSource.of("https://example.com/a.wav")))
        assertTrue(loader.isSupported(AudioSource.of("http://example.com/a.wav")))
        assertFalse(loader.isSupported(AudioSource.of("media/a.wav")))
        assertNull(loader.url(AudioSource.of("media/a.wav")))
        assertFailsWith<UnsupportedAudioSourceException> { loader.open(AudioSource.of("media/a.wav")) }
        assertFailsWith<UnsupportedAudioSourceException> { loader.metadata(AudioSource.of("media/a.wav")) }
    }

    @Test
    fun `scheme-less sources resolve against the current page on web and need an explicit base elsewhere`() = runTest {
        val loader = plainClient().asAudioLoader()
        val page = currentPageUrl()

        if (page != null) {
            // in a browser window, relative sources resolve against the current page
            assertTrue(loader.isSupported(AudioSource.of("media/a.wav")))
            assertEquals(resolveUrl(page, "media/a.wav"), loader.url(AudioSource.of("media/a.wav")))
        } else {
            assertFalse(loader.isSupported(AudioSource.of("media/a.wav")))
            assertNull(loader.url(AudioSource.of("media/a.wav")))
            assertFailsWith<UnsupportedAudioSourceException> { loader.open(AudioSource.of("media/a.wav")) }
            assertFailsWith<UnsupportedAudioSourceException> { loader.load(AudioSource.of("media/a.wav")) }
        }

        // explicit schemes keep working everywhere
        assertTrue(loader.isSupported(AudioSource.of("https://example.com/a.wav")))
        assertTrue(loader.isSupported(AudioSource.of("http://example.com/a.wav")))
        assertFalse(loader.isSupported(AudioSource.of("file:///a.wav")))
    }

    @Test
    fun `scheme-less hls manifest resolves its segments against the base url`() = runTest {
        val playlist = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-TARGETDURATION:1
            #EXT-X-PLAYLIST-TYPE:VOD
            #EXTINF:1.0,
            seg0.wav
            #EXT-X-ENDLIST
        """.trimIndent()
        val client = HttpClient(MockEngine { request ->
            when (request.url.encodedPath) {
                "/app/list.m3u8" -> respond(
                    playlist,
                    HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentType to listOf("application/vnd.apple.mpegurl")),
                )

                "/app/seg0.wav" -> respond(
                    content,
                    HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentType to listOf("audio/wav")),
                )

                else -> respondError(HttpStatusCode.NotFound)
            }
        })
        val loader = HttpAudioLoader(client, baseUrl = "https://example.com/app/index.html")

        val track = assertIs<SegmentedAudioTrack>(loader.load(AudioSource.of("list.m3u8")))

        assertEquals(listOf("seg0.wav"), track.segments.map { it.url.value })
        assertEquals(
            content.toList(),
            track.openSegment(0).use { it.readAllBytes() }.toList(),
        )
    }
}
