package dev.stashy.kmplayer.audio.loader.file

import dev.stashy.kmplayer.audio.core.AudioLoader
import dev.stashy.kmplayer.audio.core.CompositeAudioLoader
import dev.stashy.kmplayer.audio.core.UnsupportedAudioSourceException
import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.stream.AudioStream
import dev.stashy.kmplayer.audio.core.stream.ByteArrayAudioStream
import dev.stashy.kmplayer.audio.core.stream.readAllBytes
import dev.stashy.kmplayer.audio.core.track.SegmentedAudioTrack
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.SystemFileSystem
import java.nio.file.Files
import kotlin.io.path.Path
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeBytes
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class FileAudioLoaderTest {
    private val dir = createTempDirectory("file-audio-loader-test")
    private val bytes = ByteArray(1000) { (it % 251).toByte() }
    private val file = dir.resolve("sample.bin").apply { writeBytes(bytes) }
    private val fileUri = "file://$file"

    private val loader = FileAudioLoader(SystemFileSystem)

    @AfterTest
    fun tearDown() {
        Files.walk(dir).sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
    }

    @Test
    fun `supports only existing regular files with the file scheme or no scheme`() {
        assertTrue(loader.isSupported(AudioSource(fileUri)))
        assertTrue(loader.isSupported(AudioSource("$file"))) // scheme-less absolute path
        assertFalse(loader.isSupported(AudioSource("file://$dir/missing.bin")))
        assertFalse(loader.isSupported(AudioSource("$dir/missing.bin")))
        assertFalse(loader.isSupported(AudioSource("file://$dir"))) // a directory
        assertFalse(loader.isSupported(AudioSource("https://example.com/sample.bin")))
    }

    @Test
    fun `relative paths can be disabled`() = runTest {
        val strict = FileAudioLoader(SystemFileSystem, relativePaths = false)
        val relative = Path("").toAbsolutePath().relativize(file).toString()

        assertTrue(strict.isSupported(AudioSource(fileUri)))
        assertFalse(strict.isSupported(AudioSource(relative)))
        assertFalse(strict.isSupported(AudioSource("$file")))
        assertFailsWith<UnsupportedAudioSourceException> { strict.open(AudioSource(relative)) }
        assertFailsWith<UnsupportedAudioSourceException> { strict.metadata(AudioSource(relative)) }
    }

    @Test
    fun `scheme-less paths resolve against the working directory`() = runTest {
        val relative = Path("").toAbsolutePath().relativize(file).toString()

        assertTrue(loader.isSupported(AudioSource(relative)))
        assertEquals(
            bytes.drop(100).toList(),
            loader.open(AudioSource(relative), offset = 100).use { it.readAllBytes() }.toList(),
        )
        assertEquals(bytes.size.toLong(), loader.metadata(AudioSource(relative)).contentLength)
    }

    @Test
    fun `streams content on demand in requested chunks`() = runTest {
        val chunk = ByteArray(7)
        val read = mutableListOf<Byte>()
        var reads = 0

        loader.open(AudioSource(fileUri)).use { stream ->
            while (true) {
                val n = stream.readAtMostTo(chunk, 0, chunk.size)
                if (n < 0) break
                assertTrue(n in 1..chunk.size) // never more than requested: no up-front full read
                read += chunk.take(n)
                reads++
            }
        }

        assertEquals(bytes.toList(), read)
        assertEquals(bytes.size / chunk.size + 1, reads) // 143 full chunks + 1 partial + EOF
    }

    @Test
    fun `stops reading when the stream is closed early`() = runTest {
        loader.open(AudioSource(fileUri)).use { stream ->
            val head = ByteArray(10)
            assertEquals(10, stream.readAtMostTo(head, 0, head.size))
            assertEquals(bytes.take(10).toList(), head.toList())
        } // closed here without reading the remaining 990 bytes
    }

    @Test
    fun `open honors the offset for random access`() = runTest {
        assertEquals(
            bytes.toList(),
            loader.open(AudioSource(fileUri)).use { it.readAllBytes() }.toList(),
        )
        assertEquals(
            bytes.drop(400).toList(),
            loader.open(AudioSource(fileUri), offset = 400).use { it.readAllBytes() }.toList(),
        )
    }

    @Test
    fun `metadata reports size and range support`() = runTest {
        val metadata = loader.metadata(AudioSource(fileUri))
        assertEquals(bytes.size.toLong(), metadata.contentLength)
        assertTrue(metadata.supportsRanges)
    }

    @Test
    fun `missing file is not supported and fails immediately`() = runTest {
        val source = AudioSource("file://$dir/missing.bin")
        assertFalse(loader.isSupported(source))
        assertFailsWith<UnsupportedAudioSourceException> { loader.open(source) }
        assertFailsWith<UnsupportedAudioSourceException> { loader.metadata(source) }
    }

    @Test
    fun `hls manifest and segments keep the file scheme and stream on demand`() = runTest {
        dir.resolve("seg_00.bin").writeBytes(bytes.take(100).toByteArray())
        dir.resolve("seg_01.bin").writeBytes(bytes.drop(100).take(50).toByteArray())
        val playlist = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-TARGETDURATION:1
            #EXT-X-PLAYLIST-TYPE:VOD
            #EXTINF:1.0,
            seg_00.bin
            #EXTINF:1.0,
            seg_01.bin
            #EXT-X-ENDLIST
        """.trimIndent()
        dir.resolve("playlist.m3u8").writeBytes(playlist.toByteArray())

        val track = assertIs<SegmentedAudioTrack>(loader.load(AudioSource("file://$dir/playlist.m3u8")))

        assertEquals(
            listOf("file://$dir/seg_00.bin", "file://$dir/seg_01.bin"),
            track.segments.map { it.uri },
        )
        assertEquals(
            bytes.take(100).toList(),
            track.openSegment(0).use { it.readAllBytes() }.toList(),
        )
        assertEquals(
            bytes.drop(100).take(50).toList(),
            track.openSegment(1).use { it.readAllBytes() }.toList(),
        )
        assertEquals(
            bytes.take(150).toList(),
            track.openStream(0).use { it.readAllBytes() }.toList(),
        )
    }

    @Test
    fun `scheme-less hls manifest resolves segments as relative paths`() = runTest {
        dir.resolve("rel_00.bin").writeBytes(bytes.take(64).toByteArray())
        val playlist = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-TARGETDURATION:1
            #EXT-X-PLAYLIST-TYPE:VOD
            #EXTINF:1.0,
            rel_00.bin
            #EXT-X-ENDLIST
        """.trimIndent()
        dir.resolve("rel.m3u8").writeBytes(playlist.toByteArray())

        val track = assertIs<SegmentedAudioTrack>(loader.load(AudioSource("$dir/rel.m3u8")))

        assertEquals(listOf("$dir/rel_00.bin"), track.segments.map { it.uri })
        assertEquals(
            bytes.take(64).toList(),
            track.openSegment(0).use { it.readAllBytes() }.toList(),
        )
    }

    @Test
    fun `composes in declaration order and skips foreign schemes`() = runTest {
        val http = object : AudioLoader {
            override fun isSupported(source: AudioSource): Boolean =
                source.scheme == "http" || source.scheme == "https"

            override suspend fun open(source: AudioSource, offset: Long): AudioStream =
                ByteArrayAudioStream("fallback".encodeToByteArray(), offset)
        }
        val composite = AudioLoader(fileAudioLoader(relativePaths = true), http)

        assertIs<CompositeAudioLoader>(composite)
        // the file loader is declared first and wins for file:// and scheme-less paths
        assertEquals(
            bytes.toList(),
            composite.open(AudioSource(fileUri)).use { it.readAllBytes() }.toList(),
        )
        assertEquals(
            bytes.toList(),
            composite.open(AudioSource("$file")).use { it.readAllBytes() }.toList(),
        )
        // https is not supported by the file loader, so it falls through to the http one
        assertEquals(
            "fallback",
            composite.open(AudioSource("https://example.com/x.mp3")).use { it.readAllBytes() }.decodeToString(),
        )
        // no loader supports a missing file: fails immediately
        assertFailsWith<UnsupportedAudioSourceException> {
            composite.open(AudioSource("file://$dir/missing.bin"))
        }
    }
}
