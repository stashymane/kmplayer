package dev.stashy.kmplayer.audio.loader.resources

import dev.stashy.kmplayer.audio.core.AudioLoader
import dev.stashy.kmplayer.audio.core.CompositeAudioLoader
import dev.stashy.kmplayer.audio.core.UnsupportedAudioSourceException
import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.stream.AudioStream
import dev.stashy.kmplayer.audio.core.stream.ByteArrayAudioStream
import dev.stashy.kmplayer.audio.core.stream.readAllBytes
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class ResourceAudioLoaderTest {
    private val bytes = "hello resource loader\n".encodeToByteArray()
    private val loader = resourceAudioLoader("loader-test/", javaClass.classLoader)

    @Test
    fun `handles only existing resource scheme uris`() {
        assertTrue(loader.isSupported(AudioSource.of("resource://sample.txt")))
        assertFalse(loader.isSupported(AudioSource.of("resource://missing.txt")))
        assertFalse(loader.isSupported(AudioSource.of("https://example.com/sample.txt")))
        assertFalse(loader.isSupported(AudioSource.of("sample.txt")))
    }

    @Test
    fun `loads from the classpath root without a prefix`() {
        val root = resourceAudioLoader("", javaClass.classLoader)
        assertTrue(root.isSupported(AudioSource.of("resource://loader-test/sample.txt")))
    }

    @Test
    fun `opens the resource and honors the offset`() = runTest {
        assertEquals(
            bytes.toList(),
            loader.open(AudioSource.of("resource://sample.txt")).use { it.readAllBytes() }.toList(),
        )
        assertEquals(
            bytes.drop(6).toList(),
            loader.open(AudioSource.of("resource://sample.txt"), offset = 6).use { it.readAllBytes() }.toList(),
        )
    }

    @Test
    fun `metadata reports the content length`() = runTest {
        val metadata = loader.metadata(AudioSource.of("resource://sample.txt"))
        assertEquals(bytes.size.toLong(), metadata.contentLength)
        assertTrue(metadata.supportsRanges)
    }

    @Test
    fun `url points at the classpath resource`() {
        assertNotNull(loader.url(AudioSource.of("resource://sample.txt")))
    }

    @Test
    fun `missing resource fails immediately`() = runTest {
        assertFailsWith<UnsupportedAudioSourceException> {
            loader.open(AudioSource.of("resource://missing.txt"))
        }
    }

    @Test
    fun `composes in declaration order and skips itself for foreign schemes`() = runTest {
        val fallback = object : AudioLoader {
            override fun isSupported(source: AudioSource): Boolean = true

            override suspend fun open(source: AudioSource, offset: Long): AudioStream =
                ByteArrayAudioStream("fallback".encodeToByteArray(), offset)
        }
        val composite = AudioLoader(loader, fallback)

        assertIs<CompositeAudioLoader>(composite)
        assertEquals(
            bytes.toList(),
            composite.open(AudioSource.of("resource://sample.txt")).use { it.readAllBytes() }.toList(),
        )
        assertEquals(
            "fallback",
            composite.open(AudioSource.of("https://example.com/x.mp3")).use { it.readAllBytes() }.decodeToString(),
        )
    }
}
