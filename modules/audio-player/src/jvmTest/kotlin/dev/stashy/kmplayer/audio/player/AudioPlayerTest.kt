@file:OptIn(ExperimentalCoroutinesApi::class)

package dev.stashy.kmplayer.audio.player

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

class AudioPlayerTest {
    @Test
    fun invokeAppliesConfigDsl() = runTest {
        val player = AudioPlayer(this) {
            buffering {
                whilePlaying = 7.seconds
                whilePaused = 2.seconds
                tracksAhead = 4
            }
        }
        assertEquals(7.seconds, player.config.buffering.whilePlaying)
        assertEquals(2.seconds, player.config.buffering.whilePaused)
        assertEquals(4, player.config.buffering.tracksAhead)
        player.close()
    }

    @Test
    fun invokeWithoutConfigUsesDefaults() = runTest {
        val player = AudioPlayer(this)
        assertEquals(30.seconds, player.config.buffering.whilePlaying)
        assertEquals(10.seconds, player.config.buffering.whilePaused)
        assertEquals(1, player.config.buffering.tracksAhead)
        player.close()
    }
}
