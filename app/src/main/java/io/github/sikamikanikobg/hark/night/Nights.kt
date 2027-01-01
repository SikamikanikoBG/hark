package io.github.sikamikanikobg.hark.night

import io.github.sikamikanikobg.hark.App
import io.github.sikamikanikobg.hark.audio.Aac
import io.github.sikamikanikobg.hark.audio.MomentKind
import io.github.sikamikanikobg.hark.audio.NightEngine
import io.github.sikamikanikobg.hark.audio.NightSink
import io.github.sikamikanikobg.hark.audio.SoundModel
import io.github.sikamikanikobg.hark.audio.YamNet
import io.github.sikamikanikobg.hark.audio.envelope
import io.github.sikamikanikobg.hark.audio.judgeAgain
import io.github.sikamikanikobg.hark.data.MinuteRow
import io.github.sikamikanikobg.hark.data.Moment
import io.github.sikamikanikobg.hark.data.Night
import io.github.sikamikanikobg.hark.sync.SyncJob
import kotlinx.coroutines.runBlocking
import java.io.File
import java.time.ZoneId
import java.util.UUID

/** The journal's own upkeep: closing a night that was cut off, cleaning old clips, edits. */
class Nights(private val app: App) {
    private val dao get() = app.db.nights()
    val clips: File get() = File(app.filesDir, "clips").apply { mkdirs() }

    /** A night left open by a dead process ends where its last saved minute ends. */
    suspend fun recover() {
        if (NightService.state.value != null) return
        dao.open().forEach { n ->
            val minutes = dao.minutesOf(n.id)
            if (n.recordedMs < NightRun.MIN_MS || minutes.isEmpty()) delete(n)
            else dao.update(n.copy(endMs = n.startMs + n.recordedMs + n.lostMs, cutOff = true, dirty = true))
        }
    }

    suspend fun cleanUp() {
        val days = app.prefs.now.keepClips
        if (days <= 0) return
        dao.oldClips(System.currentTimeMillis() - days * 86_400_000L).forEach { m ->
            m.clip?.let { File(clips, it).delete() }
            dao.update(m.copy(clip = null))
        }
    }

    /** His own additions: they go to the server again. */
    suspend fun edit(id: String, change: (Night) -> Night) {
        val n = dao.get(id) ?: return
        dao.update(change(n).copy(dirty = true))
        SyncJob.now(app)
    }

    /** His word against the phone's: this pause or talk is snoring. */
    suspend fun itIsSnoring(m: Moment) {
        if (m.kind == MomentKind.SNORE) return
        dao.update(m.copy(kind = MomentKind.SNORE))
        edit(m.nightId) { n ->
            if (m.kind == MomentKind.TALK) n.copy(talks = maxOf(0, n.talks - 1), talkMs = maxOf(0, n.talkMs - m.durationMs))
            else n.copy(pauses = maxOf(0, n.pauses - 1))
        }
        longestPause(m.nightId)
    }

    private suspend fun longestPause(id: String) {
        val longest = dao.momentsOf(id).filter { it.kind == MomentKind.PAUSE }.maxOfOrNull { it.durationMs } ?: 0
        edit(id) { it.copy(longestPauseMs = longest) }
    }

    /**
     * Until 1.1 snores the model did not know for snores passed for pauses and talk. The night's sound is not
     * kept, its clips are: each is judged again, and what is snoring joins the snoring. Pauses past the fortieth
     * had no clip and cannot be judged, so they are not counted any more.
     */
    suspend fun judgeOldNights() {
        if (app.prefs.now.judged >= 1 || NightService.state.value != null) return
        YamNet(app).use { net ->
            for (n in dao.all()) {
                val kept = dao.momentsOf(n.id).filter { it.kind != MomentKind.SNORE }
                if (kept.isEmpty() || kept.any { it.clip == null }) continue
                var pauses = 0; var talks = 0; var talkMs = 0L
                for (m in kept) {
                    // A clip that cannot be read stays as it was.
                    val pcm = runCatching { Aac.read(File(clips, m.clip!!)) }.getOrNull()
                    val at = if (pcm == null) 0L..m.durationMs else judgeAgain(m.kind, pcm, net)
                    if (at == null) { dao.update(m.copy(kind = MomentKind.SNORE)); continue }
                    val long = at.last - at.first
                    if (pcm != null) dao.update(m.copy(atMs = m.clipFromMs + at.first, durationMs = long))
                    if (m.kind == MomentKind.PAUSE) pauses++ else { talks++; talkMs += long }
                }
                edit(n.id) { it.copy(pauses = pauses, talks = talks, talkMs = talkMs) }
                longestPause(n.id)
            }
        }
        app.prefs.set { it.copy(judged = 1) }
    }

    suspend fun delete(n: Night) {
        dao.momentsOf(n.id).forEach { m -> m.clip?.let { File(clips, it).delete() } }
        dao.deleteMoments(n.id); dao.deleteMinutes(n.id); dao.delete(n.id)
    }
}

/** One night from sound to journal: the engine, and what it finds written down as it goes. Used from one thread. */
class NightRun(private val app: App, model: SoundModel, startMs: Long = System.currentTimeMillis()) : NightSink {
    companion object { const val MIN_MS = 60_000L; private const val SAVE_EVERY_MS = 10 * 60_000L }

    private val dao = app.db.nights()
    var night = Night(UUID.randomUUID().toString(), startMs, zone = ZoneId.systemDefault().id, factors = app.prefs.now.tonight.joinToString(","))
        private set
    val engine = NightEngine(model, app.prefs.now.talk, this)
    private var savedMinutes = 0
    private var savedAt = 0L

    init { runBlocking { dao.put(night) } }

    fun feed(pcm: ShortArray, n: Int) {
        engine.feed(pcm, n)
        if (engine.elapsedMs - savedAt >= SAVE_EVERY_MS) save()
    }

    /** Every ten minutes, so that a dead battery costs ten minutes and not the night. */
    private fun save() {
        savedAt = engine.elapsedMs
        night = night.with(engine.totals())
        val from = maxOf(0, savedMinutes - 3) // the last ones may still have changed
        val rows = engine.minutes.drop(from).mapIndexed { i, m -> MinuteRow(night.id, from + i, m.noiseDb, m.peakDb, m.snoreMs, m.snoreDb) }
        savedMinutes = engine.minutes.size
        runBlocking { dao.putMinutes(rows); dao.update(night) }
    }

    /** Null when it was too short to be a night. */
    fun finish(batteryUsed: Int?, endMs: Long = System.currentTimeMillis()): Night? {
        engine.finish()
        save()
        if (night.recordedMs + night.lostMs < MIN_MS) { runBlocking { app.nights.delete(night) }; return null }
        night = night.copy(endMs = maxOf(endMs, night.startMs + 1), batteryUsed = batteryUsed)
        runBlocking { dao.update(night) }
        SyncJob.now(app)
        return night
    }

    override fun moment(kind: MomentKind, atMs: Long, durationMs: Long, db: Float, clipFromMs: Long, pcm: ShortArray) {
        val name = "${night.id}-${kind.name.lowercase()}-$atMs.m4a"
        val room = app.filesDir.usableSpace > 100_000_000L
        val ok = room && pcm.isNotEmpty() && runCatching { Aac.write(pcm, File(app.nights.clips, name)) }
            .onFailure { android.util.Log.w("Hark", "clip not written", it) }.isSuccess
        val wave = envelope(pcm).joinToString(",") { "%.2f".format(java.util.Locale.ROOT, it) }
        runBlocking { dao.putMoment(Moment(nightId = night.id, kind = kind, atMs = atMs, durationMs = durationMs, db = db, clipFromMs = clipFromMs, clip = name.takeIf { ok }, wave = wave)) }
    }
}
