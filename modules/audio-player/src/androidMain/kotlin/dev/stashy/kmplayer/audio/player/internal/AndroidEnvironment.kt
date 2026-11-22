package dev.stashy.kmplayer.audio.player.internal

import android.annotation.SuppressLint
import android.content.Context
import androidx.startup.Initializer

/**
 * The application context captured by [AudioPlayerInitializer] at process start, so the
 * player and engine can be created without having to pass it explicitly.
 *
 * Only `applicationContext` is stored, which has the same lifetime as the process, therefore the `StaticFieldLeak`
 * lint warning is not relevant.
 */
@SuppressLint("StaticFieldLeak")
internal object AndroidEnvironment {
    @Volatile
    internal lateinit var context: Context
        private set

    fun initialize(value: Context) {
        context = value.applicationContext
    }
}

/** Captures the application context before any app component is created. */
internal class AudioPlayerInitializer : Initializer<Unit> {
    override fun create(context: Context) {
        AndroidEnvironment.initialize(context)
    }

    override fun dependencies(): List<Class<out Initializer<*>>> = emptyList()
}
