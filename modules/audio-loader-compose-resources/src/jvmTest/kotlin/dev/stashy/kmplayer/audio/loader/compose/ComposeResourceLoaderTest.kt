package dev.stashy.kmplayer.audio.loader.compose

import dev.stashy.kmplayer.audio.core.AudioLoader
import dev.stashy.kmplayer.audio.core.CompositeAudioLoader
import dev.stashy.kmplayer.audio.core.NoOpAudioLoader
import dev.stashy.kmplayer.audio.core.UnsupportedAudioSourceException
import dev.stashy.kmplayer.audio.core.data.AudioSource
import dev.stashy.kmplayer.audio.core.stream.AudioStream
import dev.stashy.kmplayer.audio.core.stream.ByteArrayAudioStream
import dev.stashy.kmplayer.audio.core.stream.readAllBytes
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Exercises routing with an injected delegate and URI mapping; generated Compose resources only
 * exist in consuming modules, so this module cannot address real resources from its own tests.
 */
class ComposeResourceLoaderTest {
    private val content = ByteArray(1000) { (it % 251).toByte() }

    /** Handles one scheme and serves [bytes] from memory, recording opened URIs. */
    private class FakeLoader(
        private val name: String,
        private val scheme: String,
        private val bytes: ByteArray = ByteArray(0),
    ) : AudioLoader {
        val opened = mutableListOf<String>()

        override fun isSupported(source: AudioSource): Boolean = source.scheme == scheme

        override suspend fun open(source: AudioSource, offset: Long): AudioStream {
            opened += source.uri
            return ByteArrayAudioStream(bytes, offset)
        }

        override suspend fun metadata(source: AudioSource): AudioLoader.Metadata =
            AudioLoader.Metadata(mimeType = null, contentLength = bytes.size.toLong(), supportsRanges = true)
    }

    private fun loader(
        delegate: AudioLoader = NoOpAudioLoader,
        uri: (String) -> String = { "file:///$it" },
    ) = ComposeResourceLoader(prefix = "composeResources/x/", delegate = delegate, resolveUri = uri)

    @Test
    fun `only compose-resource uris are supported`() {
        val loader = loader()

        assertTrue(loader.isSupported(AudioSource("compose-resource://files/a.mp3")))
        assertFalse(loader.isSupported(AudioSource("file:///files/a.mp3")))
        assertFalse(loader.isSupported(AudioSource("resource://files/a.mp3")))
        assertFalse(loader.isSupported(AudioSource("https://example.com/a.mp3")))
        assertFalse(loader.isSupported(AudioSource("files/a.mp3")))
    }

    @Test
    fun `resource uris the platform cannot map are unsupported`() = runTest {
        val loader = loader(uri = { error("missing") })

        assertFalse(loader.isSupported(AudioSource("compose-resource://missing.mp3")))
        assertFailsWith<IllegalStateException> { loader.open(AudioSource("compose-resource://missing.mp3")) }
    }

    @Test
    fun `foreign schemes fail immediately`() = runTest {
        val loader = loader(FakeLoader("file", "file"))

        assertFailsWith<UnsupportedAudioSourceException> { loader.open(AudioSource("resource://files/a.mp3")) }
        assertFailsWith<UnsupportedAudioSourceException> { loader.metadata(AudioSource("https://x/a.mp3")) }
    }

    @Test
    fun `the prefix is applied and the scheme stripped before resolving`() {
        val seen = mutableListOf<String>()
        val loader = loader(uri = { seen += it; "file:///$it" })

        loader.isSupported(AudioSource("compose-resource://files/a.mp3"))

        assertEquals(listOf("composeResources/x/files/a.mp3"), seen)
    }

    @Test
    fun `supported platform uris stream through the delegate`() = runTest {
        val files = FakeLoader("file", "file", content)
        val loader = loader(files)

        val metadata = loader.metadata(AudioSource("compose-resource://files/a.mp3"))
        assertEquals(content.size.toLong(), metadata.contentLength)
        assertTrue(metadata.supportsRanges)

        assertEquals(
            content.drop(100).toList(),
            loader.open(AudioSource("compose-resource://files/a.mp3"), offset = 100).use { it.readAllBytes() }.toList(),
        )
        assertEquals("file:///composeResources/x/files/a.mp3", loader.url(AudioSource("compose-resource://files/a.mp3")))
        assertEquals(listOf("file:///composeResources/x/files/a.mp3"), files.opened)
    }

    @Test
    fun `delegate selection is by the resolved platform uri`() = runTest {
        val files = FakeLoader("file", "file", content)
        val http = FakeLoader("http", "https", byteArrayOf(7))
        val loader = loader(AudioLoader(files, http))

        assertEquals(content.toList(), loader.open(AudioSource("compose-resource://a.mp3")).use { it.readAllBytes() }.toList())
        assertTrue(http.opened.isEmpty())

        val web = loader(http, uri = { "https://example.com/$it" })
        assertEquals(listOf<Byte>(7), web.open(AudioSource("compose-resource://a.mp3")).use { it.readAllBytes() }.toList())
        assertEquals(listOf("https://example.com/composeResources/x/a.mp3"), http.opened)
    }

    @Test
    fun `unroutable platform uris fall back to memory and expose no url`() = runTest {
        val loader = loader(uri = { "android_asset://files/a.mp3" })

        assertTrue(loader.isSupported(AudioSource("compose-resource://files/a.mp3")))
        assertEquals(null, loader.url(AudioSource("compose-resource://files/a.mp3")))
        // falling back reads the resource through Compose; a nonexistent path must surface as an error
        assertFailsWith<Exception> { loader.open(AudioSource("compose-resource://definitely/missing.bin")) }
    }

    @Test
    fun `composes with other loaders without stealing their sources`() = runTest {
        val files = FakeLoader("file", "file", content)
        val compose = loader(files)
        val composite = AudioLoader(compose, files)

        assertIs<CompositeAudioLoader>(composite)
        assertEquals(content.toList(), composite.open(AudioSource("file:///x.mp3")).use { it.readAllBytes() }.toList())
        assertTrue(composite.isSupported(AudioSource("compose-resource://files/a.mp3")))
        assertFalse(composite.isSupported(AudioSource("resource://files/a.mp3")))
    }

    @Test
    fun `scheme and path helpers`() {
        assertEquals("compose-resource", ComposeResourceAudioLoader.SCHEME)
        assertEquals("files/a.mp3", ComposeResourceAudioLoader.resourcePath("compose-resource://files/a.mp3"))
        assertEquals("", ComposeResourceAudioLoader.resourcePath("compose-resource://"))
        assertEquals("files/a.mp3", ComposeResourceAudioLoader.resourcePath("compose-resource:files/a.mp3"))
    }
}
