package dev.stashy.kmplayer.audio.player

import java.io.ByteArrayOutputStream
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.Control
import javax.sound.sampled.FloatControl
import javax.sound.sampled.Line
import javax.sound.sampled.LineListener
import javax.sound.sampled.SourceDataLine
import kotlin.math.min

/**
 * In-memory [SourceDataLine] for tests: consumes written PCM at (simulated) real-time pace
 * while running, blocks while stopped, and records everything written so tests can assert
 * on the decoded output without any audio device.
 */
internal class FakeSourceDataLine(
    private val withGainControl: Boolean = false,
) : SourceDataLine {
    private val lock = Any()
    private var running = false
    private var isOpen = false
    private var closed = false
    private var format: AudioFormat? = null
    private val gainControl = if (withGainControl) FakeGainControl() else null

    var totalWritten = 0L
        private set
    val written = ByteArrayOutputStream()

    override fun open() {}

    override fun open(format: AudioFormat) = open(format, 4096)

    override fun open(format: AudioFormat, bufferSize: Int) {
        synchronized(lock) {
            this.format = format
            isOpen = true
        }
    }

    override fun write(b: ByteArray, off: Int, len: Int): Int {
        val currentFormat = format ?: return 0
        // simulate real-time consumption in 5 ms slices; like a real SourceDataLine, a stopped
        // line makes write() return the bytes written so far instead of blocking
        val bytesPerMs = (currentFormat.frameSize * currentFormat.frameRate / 1000).toLong().coerceAtLeast(1)
        val slice = (bytesPerMs * 5).toInt()
        var done = 0
        while (done < len) {
            synchronized(lock) {
                if (closed || !running) return done
            }
            val count = min(slice, len - done)
            Thread.sleep(5)
            synchronized(lock) {
                written.write(b, off + done, count)
                totalWritten += count
                done += count
            }
        }
        return len
    }

    override fun drain() {}
    override fun flush() {}
    override fun start() = synchronized(lock) { running = true }
    override fun stop() = synchronized(lock) { running = false }
    override fun close() = synchronized(lock) { closed = true; isOpen = false }
    override fun isOpen() = isOpen
    override fun isRunning(): Boolean = synchronized(lock) { running }
    override fun isActive() = isRunning()
    override fun available() = Int.MAX_VALUE
    override fun getBufferSize() = 4096
    override fun getFormat() = format!!
    override fun getFramePosition() = 0
    override fun getLongFramePosition() = 0L
    override fun getMicrosecondPosition() = 0L
    override fun getLevel(): Float = 0f
    override fun getLineInfo(): Line.Info = Line.Info(SourceDataLine::class.java)
    override fun getControls(): Array<Control> = listOfNotNull(gainControl).toTypedArray()
    override fun isControlSupported(type: Control.Type): Boolean =
        type == FloatControl.Type.MASTER_GAIN && gainControl != null

    override fun getControl(type: Control.Type): Control =
        if (isControlSupported(type)) gainControl!! else throw IllegalArgumentException("unsupported: $type")

    override fun addLineListener(listener: LineListener) {}
    override fun removeLineListener(listener: LineListener) {}

    private class FakeGainControl : FloatControl(
        Type.MASTER_GAIN,
        -80f,
        6f,
        0.1f,
        0,
        0f,
        "Master gain",
    )
}
