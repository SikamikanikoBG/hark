package io.github.sikamikanikobg.hark.update

import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.sikamikanikobg.hark.App
import io.github.sikamikanikobg.hark.BuildConfig
import io.github.sikamikanikobg.hark.MainActivity
import io.github.sikamikanikobg.hark.R
import io.github.sikamikanikobg.hark.hark
import io.github.sikamikanikobg.hark.night.NightService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

@Serializable
data class Release(val version_code: Int, val version_name: String, val apk: String, val sha256: String, val notes: String = "")

/**
 * New versions come from GitHub releases: `latest.json` names the APK and its SHA-256. On Wi-Fi,
 * with the app closed and no night running, a new one is installed by itself. Android accepts it
 * only with the same signing key.
 */
object Updater {
    private val json = Json { ignoreUnknownKeys = true }
    val available = MutableStateFlow<Release?>(null)
    val progress = MutableStateFlow<Float?>(null)
    val error = MutableStateFlow<String?>(null)

    suspend fun check(): Boolean = withContext(Dispatchers.IO) {
        if (BuildConfig.DEBUG) return@withContext true
        runCatching {
            val r = get(BuildConfig.FEED + "latest.json") { json.decodeFromString(Release.serializer(), it.inputStream.bufferedReader().readText()) }
            available.value = r.takeIf { it.version_code > BuildConfig.VERSION_CODE }
        }.isSuccess
    }

    private fun <T> get(url: String, read: (HttpURLConnection) -> T): T {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 30_000
        try { check(c.responseCode == 200) { "HTTP ${c.responseCode}" }; return read(c) } finally { c.disconnect() }
    }

    fun canInstall(ctx: Context) = ctx.packageManager.canRequestPackageInstalls()
    fun askToInstall(ctx: Context) = ctx.startActivity(
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    private fun onWifi(ctx: Context): Boolean {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION") // a VPN on top may count as metered, so the networks under it are looked at
        return cm.allNetworks.any { n ->
            val c = cm.getNetworkCapabilities(n) ?: return@any false
            !c.hasTransport(NetworkCapabilities.TRANSPORT_VPN) && c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) &&
                c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }
    }

    /** Installing ends the process: never during a night or in front of his eyes. */
    private fun idle(app: App) = !app.visible && NightService.state.value == null

    suspend fun auto(app: App) {
        if (NightService.state.value != null) return
        check()
        val r = available.value ?: return
        if (!idle(app)) return
        if (canInstall(app) && onWifi(app)) install(app, byItself = true)
        else if (app.prefs.now.updateTold < r.version_code) {
            app.prefs.set { it.copy(updateTold = r.version_code) }
            notice(app, app.getString(R.string.update_ready, r.version_name), r.notes, PendingIntent.getActivity(app, 5, Intent(app, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        }
    }

    suspend fun install(app: App, byItself: Boolean = false) {
        val r = available.value ?: return
        if (progress.value != null || NightService.state.value != null) return
        error.value = null
        progress.value = 0f
        try {
            withContext(Dispatchers.IO) {
                val file = File(app.cacheDir, "update-${r.version_code}.apk")
                if (!file.exists() || sha(file) != r.sha256.lowercase()) {
                    app.cacheDir.listFiles { f -> f.name.startsWith("update-") }?.forEach { it.delete() }
                    get(BuildConfig.FEED + r.apk) { c ->
                        val total = c.contentLengthLong
                        file.outputStream().use { out ->
                            val buf = ByteArray(65_536); var done = 0L
                            while (true) { val n = c.inputStream.read(buf); if (n < 0) break; out.write(buf, 0, n); done += n; if (total > 0) progress.value = done.toFloat() / total }
                        }
                    }
                    if (sha(file) != r.sha256.lowercase()) { file.delete(); error("checksum") }
                }
                if (byItself && !idle(app)) return@withContext
                val pi = app.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(app.packageName)
                    if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
                pi.openSession(pi.createSession(params)).use { s ->
                    s.openWrite("hark.apk", 0, file.length()).use { out -> file.inputStream().use { it.copyTo(out) }; s.fsync(out) }
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                    s.commit(PendingIntent.getBroadcast(app, 41, Intent(app, UpdateReceiver::class.java), flags).intentSender)
                }
            }
        } catch (e: CancellationException) { throw e
        } catch (e: Exception) { Log.w("Hark", "update failed", e); error.value = e.message ?: "error"
        } finally { progress.value = null }
    }

    private fun sha(file: File): String {
        val d = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { i -> val b = ByteArray(65_536); while (true) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n) } }
        return d.digest().joinToString("") { "%02x".format(it) }
    }

    internal fun notice(ctx: Context, title: String, text: String, tap: PendingIntent) {
        val nm = NotificationManagerCompat.from(ctx)
        if (!nm.areNotificationsEnabled()) return
        @Suppress("MissingPermission")
        nm.notify(5, NotificationCompat.Builder(ctx, App.NOTICES).setSmallIcon(R.drawable.ic_notice).setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setSilent(true).setAutoCancel(true).setContentIntent(tap).build())
    }
}

/** A few times a day, also when the app is not opened. */
class UpdateJob : JobService() {
    private var work: Job? = null
    override fun onStartJob(params: JobParameters): Boolean {
        work = hark.scope.launch { try { Updater.auto(hark) } finally { jobFinished(params, false) } }
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean { work?.cancel(); return true }

    companion object {
        fun schedule(ctx: Context) {
            val js = ctx.getSystemService(JobScheduler::class.java)
            if (BuildConfig.DEBUG || js.getPendingJob(61) != null) return
            js.schedule(JobInfo.Builder(61, ComponentName(ctx, UpdateJob::class.java)).setPeriodic(6 * 3_600_000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build())
        }
        /** He has left the app and a newer one waits. */
        fun now(ctx: Context) {
            if (Updater.available.value == null) return
            ctx.getSystemService(JobScheduler::class.java).schedule(JobInfo.Builder(62, ComponentName(ctx, UpdateJob::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build())
        }
    }
}

/** The installer's answer: when Android wants a yes, its question is shown. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)
        if (status == PackageInstaller.STATUS_SUCCESS || status == PackageInstaller.STATUS_FAILURE_ABORTED) return
        if (status != PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Updater.error.value = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "$status"
            return
        }
        @Suppress("DEPRECATION")
        val ask = (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) else intent.getParcelableExtra(Intent.EXTRA_INTENT)) ?: return
        if (ctx.hark.visible) ctx.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        else Updater.notice(ctx, ctx.getString(R.string.update_ready, ""), ctx.getString(R.string.update_tap), PendingIntent.getActivity(ctx, 42, ask, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
    }
}
