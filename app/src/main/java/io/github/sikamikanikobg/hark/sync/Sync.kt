package io.github.sikamikanikobg.hark.sync

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import io.github.sikamikanikobg.hark.App
import io.github.sikamikanikobg.hark.BuildConfig
import io.github.sikamikanikobg.hark.data.MinuteRow
import io.github.sikamikanikobg.hark.data.Moment
import io.github.sikamikanikobg.hark.data.Night
import io.github.sikamikanikobg.hark.hark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** docs/API.md. Numbers and marks only: sound never leaves the phone. */
@Serializable
data class NightJson(
    val schema: Int, val app: String, val id: String, val day: String, val start: String, val end: String, val timezone: String,
    val recorded_s: Long, val lost_s: Long, val cut_off: Boolean,
    val snore_s: Long, val light_s: Long, val loud_s: Long, val very_loud_s: Long, val snore_pct: Double, val score: Int,
    val peak_db: Double, val avg_snore_db: Double, val noise_db: Double,
    val pauses: Int, val longest_pause_s: Double, val coughs: Int, val talks: Int, val talk_s: Double,
    val factors: List<String>, val feeling: Int?, val note: String, val battery_used_pct: Int?,
    val moments: List<MomentJson>, val minutes: MinutesJson,
)
@Serializable data class MomentJson(val kind: String, val at: String, val duration_s: Double, val db: Double)
@Serializable data class MinutesJson(val snore_s: List<Int>, val peak_db: List<Int>, val noise_db: List<Int>)

private fun r1(f: Number) = Math.round(f.toDouble() * 10) / 10.0

fun nightJson(n: Night, minutes: List<MinuteRow>, moments: List<Moment>): NightJson {
    val zone = ZoneId.of(n.zone)
    fun iso(ms: Long) = DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(Instant.ofEpochMilli(ms / 1000 * 1000).atZone(zone))
    return NightJson(
        1, "hark/${BuildConfig.VERSION_NAME}", n.id, n.day.toString(), iso(n.startMs), iso(n.endMs ?: n.startMs), n.zone,
        n.recordedMs / 1000, n.lostMs / 1000, n.cutOff,
        n.snoreMs / 1000, n.lightMs / 1000, n.loudMs / 1000, n.veryLoudMs / 1000, r1(n.share * 100), n.score,
        r1(n.peakDb), r1(n.avgSnoreDb), r1(n.noiseDb), n.pauses, r1(n.longestPauseMs / 1000.0), n.coughs, n.talks, r1(n.talkMs / 1000.0),
        n.factorList, n.feeling, n.note, n.batteryUsed,
        moments.map { MomentJson(it.kind.name.lowercase(), iso(n.startMs + it.atMs), r1(it.durationMs / 1000.0), r1(it.db)) },
        MinutesJson(minutes.map { (it.snoreMs / 1000).toInt() }, minutes.map { Math.round(it.peakDb) }, minutes.map { Math.round(it.noiseDb) }),
    )
}

object Sync {
    val json = Json { encodeDefaults = true; explicitNulls = true }

    /** Plain http only inside one's own network: at home, or over Tailscale, which encrypts by itself. */
    fun allowed(url: String): Boolean {
        val u = runCatching { java.net.URI(url) }.getOrNull() ?: return false
        val host = u.host ?: return false
        if (u.scheme == "https") return true
        if (u.scheme != "http") return false
        val p = host.split('.').map { it.toIntOrNull() ?: -1 }
        if (p.size == 4 && p.all { it in 0..255 })
            return p[0] == 10 || p[0] == 127 || (p[0] == 192 && p[1] == 168) || (p[0] == 172 && p[1] in 16..31) || (p[0] == 100 && p[1] in 64..127)
        return host == "localhost" || host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".ts.net") || '.' !in host
    }

    /** All that is new or changed. Null when done, a reason otherwise. */
    suspend fun run(app: App): String? = withContext(Dispatchers.IO) {
        val s = app.prefs.now
        if (s.serverUrl.isEmpty()) return@withContext null
        val dao = app.db.nights()
        val error = runCatching {
            for (n in dao.dirty()) {
                post(s.serverUrl, s.serverToken, json.encodeToString(nightJson(n, dao.minutesOf(n.id), dao.momentsOf(n.id))))
                // Only if he did not touch it meanwhile.
                if (dao.get(n.id) == n) dao.update(n.copy(dirty = false))
            }
        }.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName }
        app.prefs.set { if (error == null) it.copy(lastSync = System.currentTimeMillis(), syncError = "") else it.copy(syncError = error) }
        error
    }

    private fun post(url: String, token: String, body: String) {
        require(allowed(url)) { "http is only for a home network; use https" }
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"; c.connectTimeout = 15_000; c.readTimeout = 30_000; c.doOutput = true
            c.instanceFollowRedirects = false // the token goes to the address he gave and nowhere else
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (token.isNotEmpty()) c.setRequestProperty("Authorization", "Bearer $token")
            c.outputStream.use { it.write(body.toByteArray()) }
            check(c.responseCode in 200..299) { "HTTP ${c.responseCode}" }
        } finally { c.disconnect() }
    }

    /** hark://connect?url=…&token=… : a button on the owner's own server fills both fields. */
    fun fromLink(uri: Uri): Pair<String, String>? {
        if (uri.scheme != "hark" || uri.host != "connect") return null
        val url = uri.getQueryParameter("url")?.trim() ?: return null
        return if (allowed(url)) url to (uri.getQueryParameter("token") ?: "") else null
    }
}

/** Waits for a network, tries again by itself, survives a reboot. */
class SyncJob : JobService() {
    private var work: Job? = null
    override fun onStartJob(params: JobParameters): Boolean {
        work = hark.scope.launch { jobFinished(params, Sync.run(hark) != null) }
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean { work?.cancel(); return true }

    companion object {
        fun now(ctx: Context) {
            if (ctx.hark.prefs.now.serverUrl.isEmpty()) return
            ctx.getSystemService(JobScheduler::class.java).schedule(
                JobInfo.Builder(10, ComponentName(ctx, SyncJob::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setMinimumLatency(5_000) // a few edits in a row are one upload
                    .setBackoffCriteria(60_000, JobInfo.BACKOFF_POLICY_EXPONENTIAL).setPersisted(true).build(),
            )
        }
    }
}
