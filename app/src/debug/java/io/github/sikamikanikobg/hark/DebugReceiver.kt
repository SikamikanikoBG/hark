package io.github.sikamikanikobg.hark

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import io.github.sikamikanikobg.hark.audio.MomentKind
import io.github.sikamikanikobg.hark.audio.YamNet
import io.github.sikamikanikobg.hark.data.MinuteRow
import io.github.sikamikanikobg.hark.data.Moment
import io.github.sikamikanikobg.hark.data.Night
import io.github.sikamikanikobg.hark.night.NightRun
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.LocalDate
import java.time.ZoneId
import kotlin.concurrent.thread
import kotlin.random.Random

/**
 * Debug builds only. SEED: made-up nights for screenshots.
 * FEED: files/feed.pcm (16 kHz mono s16le) goes through the real pipeline, faster than time.
 */
class DebugReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val app = ctx.hark
        val pending = goAsync()
        thread {
            try { if (intent.action == "hark.SEED") seed(app) else feed(app) } catch (e: Throwable) { Log.e("Hark", "debug", e) } finally { pending.finish() }
        }
    }

    private fun feed(app: App) {
        val file = File(app.filesDir, "feed.pcm")
        val t0 = System.currentTimeMillis()
        YamNet(app).use { net ->
            val length = file.length() / 32
            val run = NightRun(app, net, t0 - length)
            val bytes = ByteArray(64_000); val pcm = ShortArray(32_000)
            file.inputStream().use { input ->
                while (true) {
                    val n = generateSequence(0) { have -> input.read(bytes, have, bytes.size - have).takeIf { it > 0 }?.plus(have) }.last() / 2
                    if (n == 0) break
                    ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm, 0, n)
                    run.feed(pcm, n)
                }
            }
            val n = run.finish(3)
            Log.i("Hark", "FEED ${length / 1000} s in ${System.currentTimeMillis() - t0} ms, model runs ${net.runs}: ${run.engine.totals()} score ${n?.score}")
        }
    }

    private fun seed(app: App) = runBlocking {
        val zone = ZoneId.systemDefault()
        for (d in 0 until 45) {
            val r = Random(d + 7)
            if (d % 11 == 5) continue
            val start = LocalDate.now().minusDays(d + 1L).atTime(23, r.nextInt(5, 50)).atZone(zone).toInstant().toEpochMilli()
            val len = r.nextInt(380, 500)
            val alcohol = r.nextInt(4) == 0; val side = !alcohol && r.nextInt(3) == 0
            val heavy = if (alcohol) 1.7 else if (side) 0.45 else 1.0
            val id = "seed-$d"
            val centres = List(4) { r.nextInt(20, len - 20) to r.nextInt(12, 45) }
            val rows = List(len) { i ->
                val near = centres.maxOf { (c, w) -> 1.0 - Math.abs(i - c).toDouble() / w }.coerceAtLeast(0.0)
                val on = r.nextDouble() < near * heavy * 0.8 + 0.01
                val db = if (on) (43 + near * 20 * Math.sqrt(heavy) + r.nextDouble(-5.0, 7.0)).toFloat() else 0f
                MinuteRow(id, i, 31f + r.nextFloat() * 2, maxOf(db, 35f), if (on) r.nextLong(20_000, 55_000) else 0, db)
            }
            fun ms(lo: Float, hi: Float) = rows.filter { it.snoreDb > 0 && it.snoreDb >= lo && it.snoreDb < hi }.sumOf { it.snoreMs }
            val light = ms(0f, 50f); val loud = ms(50f, 60f); val very = ms(60f, 200f); val rec = len * 60_000L
            val pauses = rows.filter { it.snoreDb > 57 && r.nextInt(9) == 0 }.take(7)
            app.db.nights().deleteMoments(id)
            app.db.nights().put(Night(id, start, start + rec, zone.id, rec, 0, light, loud, very, Math.min(100.0, 100.0 * (light * .5 + loud + very * 1.5) / rec).toInt(), rows.maxOf { it.snoreDb }, 54f, 32f, pauses.size, if (pauses.isEmpty()) 0 else 24_000, r.nextInt(6), if (d % 3 == 0) 2 else 0, if (d % 3 == 0) 7_000 else 0, r.nextInt(3, 7), factors = listOfNotNull("alcohol".takeIf { alcohol }, "on_side".takeIf { side }, "late_meal".takeIf { r.nextInt(5) == 0 }).joinToString(","), feeling = if (d == 0) null else r.nextInt(2, 6), dirty = false))
            app.db.nights().putMinutes(rows)
            fun wave(p: Boolean) = List(48) { if (p && it in 14..36) 0.04f else if (it % 8 < 4) r.nextDouble(.4, 1.0).toFloat() else .1f }.joinToString(",")
            pauses.forEach { app.db.nights().putMoment(Moment(nightId = id, kind = MomentKind.PAUSE, atMs = it.idx * 60_000L, durationMs = r.nextLong(10_000, 24_000), db = it.snoreDb, clipFromMs = 0, clip = "none", wave = wave(true))) }
            if (d % 3 == 0) listOf(95, 262).forEach { app.db.nights().putMoment(Moment(nightId = id, kind = MomentKind.TALK, atMs = it * 60_000L, durationMs = r.nextLong(1_500, 6_000), db = 47f, clipFromMs = 0, clip = "none", wave = wave(false))) }
            rows.sortedByDescending { it.snoreDb }.distinctBy { it.idx / 15 }.take(9).forEach { app.db.nights().putMoment(Moment(nightId = id, kind = MomentKind.SNORE, atMs = it.idx * 60_000L, durationMs = 2_000, db = it.snoreDb, clipFromMs = 0, clip = "none", wave = wave(false))) }
        }
        Log.i("Hark", "SEEDED")
    }
}
