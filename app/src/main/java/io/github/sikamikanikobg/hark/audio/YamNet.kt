package io.github.sikamikanikobg.hark.audio

import android.content.Context
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max

/** Google's YAMNet (AudioSet, 521 sounds), on the phone's CPU. Nothing leaves the device. */
class YamNet(ctx: Context) : SoundModel, AutoCloseable {
    private val input = ByteBuffer.allocateDirect(WINDOW * 4).order(ByteOrder.nativeOrder())
    private val output = Array(1) { FloatArray(521) }
    private val net: Interpreter
    var runs = 0; private set

    init {
        val bytes = ctx.assets.open("yamnet.tflite").use { it.readBytes() }
        val model = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes)
        model.rewind()
        net = Interpreter(model, Interpreter.Options().setNumThreads(1))
    }

    override fun score(window: FloatArray): Scores {
        input.rewind()
        input.asFloatBuffer().put(window)
        net.run(input, output)
        runs++
        val o = output[0]
        return Scores(snore = o[38], breath = max(o[36], o[37]), gasp = max(o[39], o[41]), cough = max(o[42], o[43]), talk = maxOf(o[0], o[1], o[2], maxOf(o[3], o[12])))
    }

    override fun close() = net.close()
}
