package io.github.sikamikanikobg.hark

import io.github.sikamikanikobg.hark.audio.*
import io.github.sikamikanikobg.hark.data.*
import io.github.sikamikanikobg.hark.report.Reports
import io.github.sikamikanikobg.hark.sync.Sync
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** A made night: the "model" here knows a snore by its 100 Hz tone and a movement by its 1500 Hz one. */
class EngineTest {
    private class Found(val kind: MomentKind, val at: Long, val dur: Long, val db: Float, val pcm: Int)
    private val found = ArrayList<Found>()
    private var runs = 0
    private val model = SoundModel { w ->
        runs++
        fun power(f: Double): Double { var a = 0.0; var b = 0.0; for (i in w.indices) { a += w[i] * sin(2 * PI * f * i / RATE); b += w[i] * sin(2 * PI * f * i / RATE + PI / 2) }; return a * a + b * b }
        val low = power(100.0); val high = power(1500.0); val words = power(700.0)
        if (words > low && words > high && words > 100) return@SoundModel Scores(0f, 0f, 0f, 0f, 0.9f)
        if (low > high && low > 100) Scores(0.9f, 0f, 0f, 0f) else Scores(0f, 0f, 0f, 0f)
    }
    private val engine = NightEngine(model) { k, at, d, db, _, pcm -> found.add(Found(k, at, d, db, pcm.size)) }
    private val rnd = Random(1)

    private fun amp(db: Float) = 32768 * 10.0.pow((db - FULL_SCALE_DB) / 20.0)
    private fun play(seconds: Double, db: Float = 0f, hz: Double = 100.0) {
        val room = amp(32f); val a = if (db > 0) amp(db) * 1.414 else 0.0
        engine.feed(ShortArray((seconds * RATE).toInt()) { (a * sin(2 * PI * hz * it / RATE) + room * (rnd.nextDouble() * 2 - 1) * 1.7).toInt().toShort() })
    }
    private fun snore(times: Int, db: Float) = repeat(times) { play(1.5, db); play(2.5) }

    @Test fun `a quiet night costs no model runs`() {
        play(1800.0); engine.finish()
        assertEquals(0, engine.totals().snoreMs)
        assertTrue("$runs", runs < 40)
    }

    @Test fun `snoring is measured in time and loudness`() {
        play(120.0); snore(75, 55f); play(300.0); engine.finish() // five minutes of it
        val t = engine.totals()
        assertEquals(300.0, t.snoreMs / 1000.0, 15.0)
        assertEquals(t.snoreMs, t.loudMs)
        assertEquals(55f, t.peakDb, 1.5f)
        assertEquals(720.0, t.recordedMs / 1000.0, 2.0)
        assertEquals(300f / 720 * 100, t.score.toFloat(), 3f)
        assertEquals(0, t.pauses)
        assertTrue(found.any { it.kind == MomentKind.SNORE && it.pcm > 15 * RATE })
    }

    @Test fun `one lone noise is not snoring`() {
        play(60.0); play(1.0, 60f); play(60.0); engine.finish()
        assertEquals(0, engine.totals().snoreMs); assertTrue(found.isEmpty())
    }

    @Test fun `a silence that breaks the rhythm is a pause, with sound from before to after`() {
        play(60.0); snore(10, 55f); play(18.0); snore(10, 62f); engine.finish()
        val t = engine.totals()
        assertEquals(1, t.pauses)
        assertEquals(20.5, t.longestPauseMs / 1000.0, 1.5) // 18 s and the quiet end of the last breath
        val p = found.single { it.kind == MomentKind.PAUSE }
        assertTrue(p.pcm > 30 * RATE)
    }

    private fun talk(seconds: Double) = play(seconds, 50f, 700.0)
    private fun talkFound() = found.filter { it.kind == MomentKind.TALK }

    @Test fun `words in the night are kept, close ones as one episode`() {
        play(1200.0); talk(3.0); play(5.0); talk(2.0); play(600.0); talk(4.0); play(600.0); engine.finish()
        val t = engine.totals()
        assertEquals(2, t.talks); assertEquals(0, t.snoreMs)
        assertEquals(9.0, t.talkMs / 1000.0, 2.5)
        assertEquals(listOf(10.0, 4.0), talkFound().map { Math.round(it.dur / 1000.0).toDouble() }.map { if (it in 9.0..11.0) 10.0 else if (it in 3.0..5.0) 4.0 else it })
        assertTrue(talkFound().all { it.pcm > 7 * RATE })
    }

    @Test fun `talk before sleep, on getting up, and a television are not sleep talking`() {
        play(300.0); talk(4.0); play(1200.0); repeat(20) { talk(8.0); play(3.0) }; play(600.0); talk(5.0); play(120.0); engine.finish()
        assertEquals(0, engine.totals().talks); assertTrue(talkFound().isEmpty())
    }

    @Test fun `sleep talking can be switched off`() {
        val off = NightEngine(model, false) { _, _, _, _, _, _ -> error("nothing to keep") }
        val room = { n: Int -> ShortArray(n * RATE) { ((rnd.nextDouble() - 0.5) * 9).toInt().toShort() } }
        off.feed(room(1000)); off.feed(ShortArray(3 * RATE) { (900 * sin(2 * PI * 700 * it / RATE)).toInt().toShort() }); off.feed(room(400)); off.finish()
        assertEquals(0, off.totals().talks)
    }

    @Test fun `turning over is not a pause, nor is snoring that ends`() {
        play(60.0); snore(10, 55f); play(6.0); play(5.0, 60f, 1500.0); play(6.0); snore(10, 55f); play(200.0); snore(5, 55f); engine.finish()
        assertEquals(0, engine.totals().pauses)
    }

    @Test fun `snores the model misses are not a pause`() {
        play(60.0); snore(10, 55f); play(2.0); repeat(4) { play(1.5, 50f, 1500.0); play(2.5) }; snore(10, 55f); engine.finish()
        assertEquals(0, engine.totals().pauses)
    }

    @Test fun `a pause ends with the first sound, even one that is not known for a snore`() {
        play(60.0); snore(10, 55f); play(18.0); play(1.5, 60f, 1500.0); play(1.0); snore(10, 55f); engine.finish()
        assertEquals(1, engine.totals().pauses)
        assertEquals(20.5, engine.totals().longestPauseMs / 1000.0, 1.5)
    }

    @Test fun `a word at the start of every snore is a snore`() {
        play(1200.0); repeat(20) { play(0.45, 52f, 700.0); play(1.0, 55f); play(2.5) }; play(600.0); engine.finish()
        assertEquals(0, engine.totals().talks)
    }

    @Test fun `a kept clip is judged again`() {
        fun sound(s: Double, db: Float, hz: Double = 100.0) = ShortArray((s * RATE).toInt()) { (amp(db) * 1.414 * sin(2 * PI * hz * it / RATE) + amp(32f) * (rnd.nextDouble() * 2 - 1) * 1.7).toInt().toShort() }
        val rhythm = List(5) { sound(1.5, 55f) + sound(2.5, 10f) }.reduce { a, b -> a + b }
        assertEquals(null, judgeAgain(MomentKind.PAUSE, rhythm + rhythm, model))
        assertEquals(18.0, judgeAgain(MomentKind.PAUSE, rhythm + sound(15.5, 10f) + rhythm, model)!!.let { it.last - it.first } / 1000.0, 1.0)
        assertEquals(null, judgeAgain(MomentKind.TALK, rhythm, model))
        assertTrue(judgeAgain(MomentKind.TALK, sound(2.0, 10f) + sound(3.0, 50f, 700.0) + sound(2.0, 10f), model) != null)
    }

    @Test fun `time without a microphone is lost time, not quiet time`() {
        play(60.0); engine.gap(120_000); play(60.0); engine.finish()
        val t = engine.totals()
        assertEquals(120.0, t.lostMs / 1000.0, 1.0); assertEquals(120.0, t.recordedMs / 1000.0, 2.0)
    }

    @Test fun `it does not matter in what pieces the sound comes`() {
        val pcm = ShortArray(RATE * 60) { (amp(if (it / RATE % 4 == 0) 55f else 32f) * 1.4 * sin(2 * PI * 100 * it / RATE)).toInt().toShort() }
        val a = NightEngine(model) { _, _, _, _, _, _ -> }.apply { feed(pcm); finish() }.totals()
        val b = NightEngine(model) { _, _, _, _, _, _ -> }.apply { pcm.asList().chunked(777).forEach { feed(it.toShortArray()) }; finish() }.totals()
        assertEquals(a, b); assertTrue(a.snoreMs > 0)
    }

    private fun night(day: Int, score: Int, vararg f: String) = Night("n$day", day * 86_400_000L, day * 86_400_000L + 1, "UTC", recordedMs = 8 * 3_600_000L, score = score, factors = f.joinToString(","))

    @Test fun `effects need enough nights on both sides`() {
        val e = effects((1..5).map { night(it, 50, "alcohol") } + (6..12).map { night(it, 20) } + night(13, 90, "cpap"))
        assertEquals(Factor.ALCOHOL, e.first().factor); assertTrue(e.first().enough); assertEquals(50 - 230.0 / 8, e.first().change, 0.01)
        assertFalse(e.single { it.factor == Factor.CPAP }.enough)
    }

    @Test fun `plain http stays at home`() {
        for (ok in listOf("https://x.com/a", "http://192.168.1.2:9020/x", "http://100.97.1.2/x", "http://box.ts.net/x", "http://jarvis:9020/")) assertTrue(ok, Sync.allowed(ok))
        for (no in listOf("http://x.com/a", "http://100.200.1.2/", "http://172.32.0.1/", "ftp://10.0.0.1/", "nonsense", "http://10.0.0.1.evil.com/")) assertFalse(no, Sync.allowed(no))
    }

    @Test fun `a note cannot become a formula in the csv`() {
        assertTrue(Reports.csv(listOf(night(1, 3).copy(note = "=1+1 \"x\""))).contains("\"'=1+1 \"\"x\"\"\""))
    }
}
