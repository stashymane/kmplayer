package dev.stashy.kmplayer.audio.player.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.seconds

class AudioPlayerConfigTest {
    @Test
    fun defaults() {
        val config = AudioPlayerConfig()
        assertEquals(30.seconds, config.buffering.whilePlaying)
        assertEquals(10.seconds, config.buffering.whilePaused)
        assertEquals(1, config.buffering.tracksAhead)
    }

    @Test
    fun bufferingDslAppliesValues() {
        val config = AudioPlayerConfig().apply {
            buffering {
                whilePlaying = 5.seconds
                whilePaused = 500.seconds / 1000
                tracksAhead = 3
            }
        }
        assertEquals(5.seconds, config.buffering.whilePlaying)
        assertEquals(0.5.seconds, config.buffering.whilePaused)
        assertEquals(3, config.buffering.tracksAhead)
    }

    @Test
    fun negativeDurationsAreRejected() {
        val config = AudioPlayerConfig()
        assertFailsWith<IllegalArgumentException> { config.buffering { whilePlaying = (-1).seconds } }
        assertFailsWith<IllegalArgumentException> { config.buffering { whilePaused = (-1).seconds } }
    }

    @Test
    fun negativeTracksAheadIsRejected() {
        val config = AudioPlayerConfig()
        assertFailsWith<IllegalArgumentException> { config.buffering { tracksAhead = -1 } }
    }
}
