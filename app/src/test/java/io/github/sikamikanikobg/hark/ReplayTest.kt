package io.github.sikamikanikobg.hark

import io.github.sikamikanikobg.hark.audio.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Real recordings through the real engine, with the model's answers worked out beforehand: HARK_REPLAY=folder of name.pcm + name.f32. */
class ReplayTest {
    @Test fun replay() {
        val dir = System.getenv("HARK_REPLAY"); assumeTrue(dir != null)
        for (f in File(dir!!).listFiles()!!.filter { it.extension == "pcm" }.sortedBy { it.name }) {
            val s = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer(); val pcm = ShortArray(s.remaining()).also { s.get(it) }
            val b = ByteBuffer.wrap(File(f.path.removeSuffix("pcm") + "f32").readBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer(); val p = FloatArray(b.remaining()).also { b.get(it) }
            val found = ArrayList<String>()
            // Asleep for 20 quiet minutes before, so that talk counts; five after.
            val quiet = java.util.Random(1); val lead = 2400 * HOP
            fun room(n: Int) = ShortArray(n) { (quiet.nextGaussian() * 6.3).toInt().toShort() }
            lateinit var e: NightEngine
            e = NightEngine({ _ ->
                val h = (e.elapsedMs / 1000.0 * RATE / HOP).let { Math.round(it).toInt() } - 1 - 2400
                if (h < 0 || h * 5 + 4 >= p.size) Scores(0f, 0f, 0f, 0f) else Scores(p[h * 5], p[h * 5 + 1], p[h * 5 + 2], p[h * 5 + 3], p[h * 5 + 4])
            }) { k, at, d, db, _, _ -> if (k != MomentKind.SNORE) found.add("$k@${(at - 2400 * 7800L * 1000 / RATE) / 1000}+${d / 1000}") }
            e.feed(room(lead)); e.feed(pcm); e.feed(room(800 * HOP)); e.finish()
            val t = e.totals()
            println("REPLAY %-14s %4ds snore %4d pauses %2d talks %2d  %s".format(f.nameWithoutExtension, pcm.size / RATE, t.snoreMs / 1000, t.pauses, t.talks, found.joinToString(" ").take(330)))
        }
    }
}
