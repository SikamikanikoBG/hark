package io.github.sikamikanikobg.hark.audio

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

const val RATE = 16_000
/** One YAMNet input: 0.975 s. */
const val WINDOW = 15_600
const val HOP = WINDOW / 2
const val HOP_MS = HOP * 1000L / RATE // 487 ms

/**
 * Android asks phone makers to map 90 dB SPL to an RMS of 2500 on the VOICE_RECOGNITION source
 * (CDD 5.4), so full scale is about 112 dB. Close enough to compare nights, not a sound meter.
 */
const val FULL_SCALE_DB = 112.35f

class Scores(val snore: Float, val breath: Float, val gasp: Float, val cough: Float, val talk: Float = 0f)

fun interface SoundModel {
    /** [window] holds [WINDOW] samples in -1..1. */
    fun score(window: FloatArray): Scores
}

enum class Loudness { LIGHT, LOUD, VERY_LOUD;
    companion object { fun of(db: Float) = if (db < 50f) LIGHT else if (db < 60f) LOUD else VERY_LOUD }
}

class Minute(var noiseDb: Float = 0f, var peakDb: Float = 0f, var snoreMs: Long = 0, var snoreDb: Float = 0f)

data class Totals(
    val recordedMs: Long = 0, val lostMs: Long = 0,
    val lightMs: Long = 0, val loudMs: Long = 0, val veryLoudMs: Long = 0,
    val peakDb: Float = 0f, val avgSnoreDb: Float = 0f, val noiseDb: Float = 0f,
    val pauses: Int = 0, val longestPauseMs: Long = 0, val coughs: Int = 0,
    val talks: Int = 0, val talkMs: Long = 0,
) {
    val snoreMs get() = lightMs + loudMs + veryLoudMs
    val snoreShare get() = if (recordedMs <= 0) 0f else min(1f, snoreMs.toFloat() / recordedMs)
    /** 0..100: the snoring share of the night, weighted by how loud it was. Documented in docs/HOW-IT-WORKS.md. */
    val score: Int get() = if (recordedMs <= 0) 0 else
        min(100f, 100f * (0.5f * lightMs + 1.0f * loudMs + 1.5f * veryLoudMs) / recordedMs).let { Math.round(it) }
}

enum class MomentKind { SNORE, PAUSE, TALK }

fun interface NightSink {
    fun moment(kind: MomentKind, atMs: Long, durationMs: Long, db: Float, clipFromMs: Long, pcm: ShortArray)
}

/**
 * The night's sound in, a journal out. All times are milliseconds since the start, counted in
 * samples. Pure Kotlin: no Android here, so it is tested on the JVM.
 *
 * Battery: the model runs only on a window that stands out from the room. A quiet room costs a sum
 * of squares per half second.
 */
class NightEngine(private val model: SoundModel, private val hearTalk: Boolean = true, private val sink: NightSink) {
    companion object {
        const val GATE_DB = 4f
        const val SNORE_AT = 0.4f
        /** Within a stretch of sure snores the model may be less sure of one. */
        const val SNORE_MORE_AT = 0.15f
        /** A pause is silent: anything this far above the room is somebody breathing, snoring or moving. */
        const val QUIET_DB = 3f
        const val COUGH_AT = 0.5f
        /** Sounds are lifted towards this level before the model: it misses quiet snoring otherwise. */
        const val MODEL_LEVEL = 0.03f
        const val MAX_GAIN = 20f
        /** Breaths closer than this are one stretch of snoring; a lone one is taken for a noise. */
        const val RHYTHM_MS = 8_000L
        const val NEIGHBOUR_MS = 15_000L
        const val PAUSE_MIN_MS = 10_000L
        const val PAUSE_MAX_MS = 90_000L
        const val BLOCK_MS = 15 * 60_000L
        const val MAX_PAUSE_CLIPS = 40
        const val TALK_AT = 0.5f
        /** One window alone marks two hops, and the model at times takes the start of a snore for a word, never
         *  for long nor with much confidence. Words hold for two windows in a row, and it is sure of one. */
        const val WORDS_HOPS = 3
        const val WORDS_SURE = 0.8f
        /** Words closer than this are one episode; a longer episode is people or a television. */
        const val TALK_GAP_MS = 10_000L
        const val TALK_MAX_MS = 60_000L
        /** Nobody talks in their sleep before they fall asleep, nor in the minutes before they get up. */
        const val AWAKE_FIRST_MS = 15 * 60_000L
        const val AWAKE_LAST_MS = 5 * 60_000L
        const val MAX_TALK_CLIPS = 40
        private const val RING = RATE * 120
        private const val FLOOR_HOPS = 120
    }

    val minutes = ArrayList<Minute>()
    private val ring = ShortArray(RING)
    private val hopBuf = ShortArray(HOP)
    private var hopFill = 0
    private var hops = 0L // whole hops taken in
    private val window = FloatArray(WINDOW)

    // The room: the quietest fifth of the last minute.
    private val recent = FloatArray(FLOOR_HOPS)
    private var recentN = 0
    private val sorted = FloatArray(FLOOR_HOPS)

    private var prevDb = 0f
    private var prevLost = true
    private var prev = Scores(0f, 0f, 0f, 0f)

    private class Breath(val start: Long, var end: Long, var peak: Float, var gapBefore: Long, var counted: Boolean = false)
    private var breath: Breath? = null
    private var last: Breath? = null
    private val starts = ArrayDeque<Long>()
    private var soundEnd = 0L // where the last thing that could be heard ended, snore or not
    private var silence: LongRange? = null // the last long silence, until the breath after it is known

    private var light = 0L; private var loud = 0L; private var veryLoud = 0L
    private var lost = 0L
    private var peak = 0f
    private var dbSum = 0.0; private var dbN = 0
    private var noiseSum = 0.0; private var noiseN = 0
    private var pauses = 0; private var longestPause = 0L
    private var coughs = 0; private var lastCough = -10_000L

    private class Talk(val start: Long, var end: Long, var peak: Float, var spokenMs: Long)
    private class Words(val start: Long, var hops: Int = 0, var peak: Float = 0f, var sure: Float = 0f)
    private var words: Words? = null
    private var talk: Talk? = null
    private val heardTalk = ArrayDeque<Triple<Clip, Long, ShortArray>>() // until it is sure that he slept on
    private var talks = 0; private var talkMs = 0L

    private class Clip(val kind: MomentKind, val at: Long, val duration: Long, val db: Float, val from: Long, val to: Long)
    private var wanted: Clip? = null
    private val wantedPauses = ArrayDeque<Clip>()
    private var best: Pair<Clip, ShortArray>? = null
    private var block = 0L

    val elapsedMs get() = hops * HOP * 1000L / RATE
    /** The last level heard, for the screen. */
    var levelDb = 0f; private set
    var snoringNow = false; private set

    fun totals() = Totals(
        recordedMs = elapsedMs - lost, lostMs = lost, lightMs = light, loudMs = loud, veryLoudMs = veryLoud,
        peakDb = peak, avgSnoreDb = if (dbN == 0) 0f else (dbSum / dbN).toFloat(),
        noiseDb = if (noiseN == 0) 0f else (noiseSum / noiseN).toFloat(),
        pauses = pauses, longestPauseMs = longestPause, coughs = coughs,
        talks = talks, talkMs = talkMs,
    )

    fun feed(pcm: ShortArray, n: Int = pcm.size) {
        var i = 0
        while (i < n) {
            val k = min(HOP - hopFill, n - i)
            System.arraycopy(pcm, i, hopBuf, hopFill, k)
            hopFill += k; i += k
            if (hopFill == HOP) { hopFill = 0; hop() }
        }
    }

    /** Time the microphone was not ours (a call, a restart): kept as time, not as silence. */
    fun gap(ms: Long) {
        val zeros = ShortArray(HOP)
        repeat((ms / HOP_MS).toInt()) { feed(zeros) }
    }

    fun finish() {
        closeBreath()
        wanted?.let { take(it) }; wanted = null
        while (wantedPauses.isNotEmpty()) emit(wantedPauses.removeFirst())
        flushBlock()
        endWords(); closeTalk()
        settleTalk() // the last minutes are dropped: he was getting up
    }

    private fun ms(hop: Long) = hop * HOP * 1000L / RATE

    private fun hop() {
        val at = ((hops * HOP) % RING).toInt()
        var sum = 0.0
        var top = 0
        for (i in 0 until HOP) {
            val s = hopBuf[i].toInt()
            ring[(at + i) % RING] = hopBuf[i]
            sum += (s * s).toDouble()
            top = max(top, abs(s))
        }
        hops++
        val isLost = top == 0
        val db = if (isLost) 0f else (10 * log10(sum / HOP / (32768.0 * 32768.0)) + FULL_SCALE_DB).toFloat()
        if (isLost) lost += HOP_MS
        else { recent[(recentN++) % FLOOR_HOPS] = db; levelDb = db }
        val floor = floor()

        var now = Scores(0f, 0f, 0f, 0f)
        val stands = max(db, prevDb) > floor + GATE_DB
        if (!isLost && !prevLost && stands) now = model.score(loadWindow())

        // The previous hop has now been heard in both of its windows.
        if (hops >= 2) settle(hops - 2, prevDb, prevLost, floor, prev, now)
        prev = now; prevDb = db; prevLost = isLost
        clips()
    }

    private fun floor(): Float {
        val n = min(recentN, FLOOR_HOPS)
        if (n == 0) return 0f
        System.arraycopy(recent, 0, sorted, 0, n)
        java.util.Arrays.sort(sorted, 0, n)
        return sorted[n / 5]
    }

    private fun loadWindow(): FloatArray {
        val from = ((hops - 2) * HOP)
        for (i in 0 until WINDOW) window[i] = ring[((from + i) % RING).toInt()] / 32768f
        toModelLevel(window)
        return window
    }

    private fun settle(hop: Long, db: Float, isLost: Boolean, floor: Float, a: Scores, b: Scores) {
        val t = ms(hop)
        val minute = minute(t)
        if (!isLost) {
            minute.peakDb = max(minute.peakDb, db)
            minute.noiseDb = floor
            noiseSum += floor; noiseN++
        }
        val snore = max(a.snore, b.snore)
        val cough = max(a.cough, b.cough)
        val said = max(a.talk, b.talk)
        val sure = last?.let { it.counted && t - it.end < RHYTHM_MS } ?: false
        val isSnore = !isLost && snore >= (if (sure) SNORE_MORE_AT else SNORE_AT) && cough < snore && said < snore && db > floor + GATE_DB - 1
        snoringNow = isSnore || (last?.let { t - it.end < RHYTHM_MS } ?: false)

        if (hearTalk) {
            if (!isLost && said >= TALK_AT && said >= snore && db > floor + GATE_DB - 1) {
                val w = words ?: Words(t).also { words = it }
                w.hops++; w.peak = max(w.peak, db); w.sure = max(w.sure, said)
            } else endWords()
            if (words == null && talk?.let { t - it.end > TALK_GAP_MS } == true) closeTalk()
            settleTalk()
        }

        if (isLost) { soundEnd = t + HOP_MS; silence = null }
        else if (db > floor + QUIET_DB) {
            if (t - soundEnd in PAUSE_MIN_MS..PAUSE_MAX_MS) silence = soundEnd..t
            soundEnd = t + HOP_MS
        }
        if (isSnore) {
            val open = breath
            if (open != null && t - open.end <= HOP_MS + 50) {
                open.end = t + HOP_MS; open.peak = max(open.peak, db)
            } else {
                closeBreath()
                startBreath(t, db)
            }
            return
        }
        if (isLost) return
        if (cough >= COUGH_AT && db > floor + GATE_DB) {
            if (t - lastCough > 2_000) coughs++
            lastCough = t
        }
    }

    private fun endWords() {
        val w = words ?: return
        words = null
        if (w.hops < WORDS_HOPS || w.sure < WORDS_SURE) return
        val end = w.start + w.hops * HOP_MS
        if (talk?.let { w.start - it.end > TALK_GAP_MS } == true) closeTalk()
        val open = talk
        if (open == null) talk = Talk(w.start, end, w.peak, w.hops * HOP_MS)
        else { open.end = end; open.peak = max(open.peak, w.peak); open.spokenMs += w.hops * HOP_MS }
    }

    private fun closeTalk() {
        val w = talk ?: return
        talk = null
        if (w.end - w.start > TALK_MAX_MS || w.start < AWAKE_FIRST_MS) return
        val c = Clip(MomentKind.TALK, w.start, w.end - w.start, w.peak, max(0, w.start - 2_000), min(w.end + 2_000, w.start + 60_000))
        heardTalk.addLast(Triple(c, w.spokenMs, if (talks + heardTalk.size < MAX_TALK_CLIPS) cut(c) else ShortArray(0)))
    }

    private fun settleTalk() {
        while (heardTalk.isNotEmpty() && elapsedMs - (heardTalk.first().first.at + heardTalk.first().first.duration) >= AWAKE_LAST_MS) {
            val (c, spoken, pcm) = heardTalk.removeFirst()
            talks++; talkMs += spoken
            sink.moment(c.kind, c.at, c.duration, c.db, c.from, pcm)
        }
    }

    private fun startBreath(t: Long, db: Float) {
        val before = last
        val gap = if (before == null) Long.MAX_VALUE else t - before.end
        val quiet = silence
        silence = null
        // The breath that ends a pause often begins as a gasp the model does not know for a snore.
        if (before != null && quiet != null && quiet.first - before.end in -HOP_MS..RHYTHM_MS && t - quiet.last <= RHYTHM_MS) {
            // A silence only means something when it breaks a steady rhythm.
            while (starts.isNotEmpty() && starts.first() < before.end - 40_000L) starts.removeFirst()
            if (starts.size >= 4 && before.counted) {
                pauses++; longestPause = max(longestPause, quiet.last - quiet.first)
                if (pauses <= MAX_PAUSE_CLIPS) wantedPauses.addLast(
                    Clip(MomentKind.PAUSE, quiet.first, quiet.last - quiet.first, db, max(0, quiet.first - 8_000), quiet.last + 6_000),
                )
            }
        }
        starts.addLast(t)
        if (starts.size > 40) starts.removeFirst()
        breath = Breath(t, t + HOP_MS, db, gap)
    }

    private fun closeBreath() {
        val b = breath ?: return
        val before = last
        breath = null; last = b
        if (before == null || b.gapBefore > NEIGHBOUR_MS) return
        if (!before.counted) count(before)
        count(b)
    }

    private fun count(b: Breath) {
        b.counted = true
        val dur = (b.end - b.start) + if (b.gapBefore <= RHYTHM_MS) b.gapBefore else 0
        when (Loudness.of(b.peak)) {
            Loudness.LIGHT -> light += dur
            Loudness.LOUD -> loud += dur
            Loudness.VERY_LOUD -> veryLoud += dur
        }
        peak = max(peak, b.peak); dbSum += b.peak; dbN++
        val m = minute(b.start)
        m.snoreMs = min(60_000L, m.snoreMs + dur); m.snoreDb = max(m.snoreDb, b.peak)
        if (b.start / BLOCK_MS != block) { wanted?.let { take(it) }; wanted = null; flushBlock(); block = b.start / BLOCK_MS }
        val beat = max(best?.first?.db ?: 0f, wanted?.db ?: 0f)
        if (b.peak > beat + 1.5f && elapsedMs - b.start < 60_000)
            wanted = Clip(MomentKind.SNORE, b.start, b.end - b.start, b.peak, max(0, b.start - 6_000), b.start + 14_000)
    }

    private fun minute(t: Long): Minute {
        val i = (t / 60_000).toInt()
        while (minutes.size <= i) minutes.add(Minute())
        return minutes[i]
    }

    // --- clips -------------------------------------------------------------------------------

    private fun clips() {
        val now = elapsedMs
        wanted?.let { if (now >= it.to) { take(it); wanted = null } }
        while (wantedPauses.isNotEmpty() && now >= wantedPauses.first().to) emit(wantedPauses.removeFirst())
    }

    private fun take(c: Clip) { best = c to cut(c) }
    private fun flushBlock() {
        best?.let { (c, pcm) -> sink.moment(c.kind, c.at, c.duration, c.db, c.from, pcm) }
        best = null
    }
    private fun emit(c: Clip) = sink.moment(c.kind, c.at, c.duration, c.db, c.from, cut(c))

    private fun cut(c: Clip): ShortArray {
        val have = hops * HOP
        val from = max(max(0L, have - RING), c.from * RATE / 1000)
        val to = min(have, c.to * RATE / 1000)
        return ShortArray(max(0L, to - from).toInt()) { ring[((from + it) % RING).toInt()] }
    }
}

/** 48 bars of 0..1 for drawing a clip. */
fun envelope(pcm: ShortArray, bars: Int = 48): List<Float> {
    if (pcm.size < bars) return List(bars) { 0f }
    val step = pcm.size / bars
    val db = List(bars) { b ->
        var s = 0.0
        for (i in b * step until (b + 1) * step) s += pcm[i].toDouble().pow(2)
        (10 * log10(max(1e-12, s / step / (32768.0 * 32768.0))) + FULL_SCALE_DB).toFloat()
    }
    val lo = db.min(); val hi = max(db.max(), lo + 12f)
    return db.map { ((it - lo) / (hi - lo)).coerceIn(0f, 1f) }
}

/** A kept clip judged again by today's rules: where in it the silence or the words are, or null when there are none. */
fun judgeAgain(kind: MomentKind, pcm: ShortArray, model: SoundModel): LongRange? {
    val n = pcm.size / HOP
    fun longest(ok: (Int) -> Boolean): IntRange? {
        var best: IntRange? = null; var from = -1
        for (h in 0..n) {
            if (h < n && ok(h)) { if (from < 0) from = h }
            else if (from >= 0) { if (best == null || h - from > best.last - best.first) best = from..h; from = -1 }
        }
        return best
    }
    fun ms(r: IntRange) = r.first * HOP_MS..r.last * HOP_MS
    if (kind == MomentKind.PAUSE) {
        // A clip is made louder when it is written, so its own quietest fifth stands for the room.
        val db = FloatArray(n) { h -> var s = 0.0; for (i in h * HOP until (h + 1) * HOP) s += pcm[i].toDouble() * pcm[i]; (10 * log10(max(s / HOP, 1e-3))).toFloat() }
        val floor = db.sortedArray().getOrNull(n / 5) ?: return null
        return longest { db[it] <= floor + NightEngine.QUIET_DB }?.let(::ms)?.takeIf { it.last - it.first >= NightEngine.PAUSE_MIN_MS }
    }
    val said = FloatArray(n)
    val w = FloatArray(WINDOW)
    for (h in 0 until n - 1) {
        for (i in 0 until WINDOW) w[i] = pcm[h * HOP + i] / 32768f
        toModelLevel(w)
        val s = model.score(w)
        if (s.talk >= s.snore) { said[h] = max(said[h], s.talk); said[h + 1] = max(said[h + 1], s.talk) }
    }
    return longest { said[it] >= NightEngine.TALK_AT }
        ?.takeIf { r -> r.last - r.first >= NightEngine.WORDS_HOPS && (r.first until r.last).any { said[it] >= NightEngine.WORDS_SURE } }?.let(::ms)
}

/** Quiet sounds are lifted before the model hears them. */
internal fun toModelLevel(w: FloatArray) {
    var sum = 0.0; var top = 0f
    for (v in w) { sum += v * v; top = max(top, abs(v)) }
    val rms = sqrt(sum / w.size).toFloat()
    val gain = min(min(NightEngine.MAX_GAIN, NightEngine.MODEL_LEVEL / max(rms, 1e-6f)), 0.99f / max(top, 1e-6f))
    if (gain > 1f) for (i in w.indices) w[i] *= gain
}
