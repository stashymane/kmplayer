package dev.stashy.kmplayer.audio.core

import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.stream.AudioStream
import dev.stashy.kmplayer.audio.core.stream.ByteArrayAudioStream
import dev.stashy.kmplayer.audio.core.stream.readAllBytes
import dev.stashy.kmplayer.audio.core.track.SegmentedAudioTrack
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class CompositeAudioLoaderTest {
    private class FakeLoader(
        val name: String,
        private val schemes: Set<String>,
        private val content: Map<String, ByteArray> = emptyMap(),
    ) : AudioLoader {
        val opened = mutableListOf<String>()

        override fun isSupported(source: AudioSource): Boolean = source.url.scheme in schemes

        override suspend fun open(source: AudioSource, offset: Long): AudioStream {
            opened += source.url.value
            return ByteArrayAudioStream(content.getValue(source.url.value), offset)
        }

        override suspend fun metadata(source: AudioSource): AudioLoader.Metadata = AudioLoader.Metadata(
            contentLength = content[source.url.value]?.size?.toLong(),
            supportsRanges = true,
        )

        override fun url(source: AudioSource): String? = "native://$name/${source.url.value}"
    }

    @Test
    fun `each source is routed to the loader that supports it`() = runTest {
        val a = FakeLoader("a", setOf("aaa"), mapOf("aaa://x" to byteArrayOf(1)))
        val b = FakeLoader("b", setOf("bbb"), mapOf("bbb://x" to byteArrayOf(2)))
        val composite = AudioLoader(a, b)

        assertTrue(composite.isSupported(AudioSource.of("bbb://x")))
        val stream = composite.open(AudioSource.of("bbb://x"))
        assertEquals(listOf<Byte>(2), stream.use { it.readAllBytes() }.toList())
        assertEquals(listOf("bbb://x"), b.opened)
        assertTrue(a.opened.isEmpty())
    }

    @Test
    fun `when several loaders match the first defined one wins`() = runTest {
        val first = FakeLoader("first", setOf("s"), mapOf("s://x" to byteArrayOf(1)))
        val second = FakeLoader("second", setOf("s"), mapOf("s://x" to byteArrayOf(2)))
        val composite = AudioLoader(first, second)

        assertEquals(listOf<Byte>(1), composite.open(AudioSource.of("s://x")).use { it.readAllBytes() }.toList())
        assertEquals(listOf("s://x"), first.opened)
        assertTrue(second.opened.isEmpty())
    }

    @Test
    fun `open metadata and url are routed to the handling loader`() = runTest {
        val http = FakeLoader("http", setOf("http", "https"), mapOf("https://x/song.mp3" to byteArrayOf(1, 2, 3)))
        val res = FakeLoader("res", setOf("resource"), mapOf("resource://a.mp3" to byteArrayOf(4, 5)))
        val composite = AudioLoader(http, res)

        assertEquals("native://res/resource://a.mp3", composite.url(AudioSource.of("resource://a.mp3")))
        assertEquals("native://http/https://x/song.mp3", composite.url(AudioSource.of("https://x/song.mp3")))
        assertEquals(3L, composite.metadata(AudioSource.of("https://x/song.mp3")).contentLength)
        assertEquals(
            listOf<Byte>(4, 5),
            composite.open(AudioSource.of("resource://a.mp3")).use { it.readAllBytes() }.toList(),
        )
        assertEquals(listOf("resource://a.mp3"), res.opened)
        assertTrue(http.opened.isEmpty())
    }

    @Test
    fun `hls manifest and segments are routed per uri through the composite`() = runTest {
        val playlist = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-TARGETDURATION:1
            #EXT-X-PLAYLIST-TYPE:VOD
            #EXTINF:1.0,
            seg_00.mp3
            #EXT-X-ENDLIST
        """.trimIndent()
        val res = FakeLoader(
            "res",
            setOf("resource"),
            mapOf(
                "resource://list.m3u8" to playlist.encodeToByteArray(),
                "resource://seg_00.mp3" to byteArrayOf(9, 9, 9),
            ),
        )
        val http = FakeLoader("http", setOf("http", "https"))
        val composite = AudioLoader(http, res)

        val track = assertIs<SegmentedAudioTrack>(composite.load(AudioSource.of("resource://list.m3u8")))
        assertEquals(listOf("resource://seg_00.mp3"), track.segments.map { it.url.value })
        assertEquals(listOf<Byte>(9, 9, 9), track.openStream(0).use { it.readAllBytes() }.toList())
        assertEquals(listOf("resource://list.m3u8", "resource://seg_00.mp3"), res.opened)
        assertTrue(http.opened.isEmpty())
    }

    @Test
    fun `no matching loader fails immediately`() = runTest {
        val composite = AudioLoader(
            FakeLoader("http", setOf("http", "https")),
            FakeLoader("res", setOf("resource")),
        )

        assertFalse(composite.isSupported(AudioSource.of("ftp://x")))
        assertFailsWith<UnsupportedAudioSourceException> { composite.open(AudioSource.of("ftp://x")) }
        assertFailsWith<UnsupportedAudioSourceException> { composite.load(AudioSource.of("ftp://x")) }
    }

    @Test
    fun `loaders are queried in the order they are defined`() = runTest {
        val a = FakeLoader("a", setOf("s"), mapOf("s://x" to byteArrayOf(1)))
        val b = FakeLoader("b", setOf("s"), mapOf("s://x" to byteArrayOf(2)))
        val c = FakeLoader("c", setOf("s"), mapOf("s://x" to byteArrayOf(3)))
        val composite = AudioLoader(a, b, c)

        assertIs<CompositeAudioLoader>(composite)
        assertEquals(listOf("a", "b", "c"), composite.loaders.map { (it as FakeLoader).name })
        assertEquals(listOf<Byte>(1), composite.open(AudioSource.of("s://x")).use { it.readAllBytes() }.toList())
        assertEquals(listOf("s://x"), a.opened)
        assertTrue(b.opened.isEmpty())
        assertTrue(c.opened.isEmpty())
    }

    @Test
    fun `a single loader is returned as is`() {
        val loader = FakeLoader("only", setOf("s"))

        assertSame(loader, AudioLoader(loader))
        assertFailsWith<IllegalArgumentException> { AudioLoader() }
    }
}
