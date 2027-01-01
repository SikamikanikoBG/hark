package io.github.sikamikanikobg.hark

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import io.github.sikamikanikobg.hark.data.Db
import io.github.sikamikanikobg.hark.data.Prefs
import io.github.sikamikanikobg.hark.night.Nights
import io.github.sikamikanikobg.hark.night.Reminder
import io.github.sikamikanikobg.hark.sync.SyncJob
import io.github.sikamikanikobg.hark.update.UpdateJob
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class App : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val db by lazy { Db.open(this) }
    val prefs by lazy { Prefs(this) }
    val nights by lazy { Nights(this) }
    /** The app is on the screen. */
    @Volatile var visible = false

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(NIGHT, getString(R.string.channel_night), NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(NOTICES, getString(R.string.channel_notices), NotificationManager.IMPORTANCE_DEFAULT))
        UpdateJob.schedule(this)
        Reminder.set(this)
        scope.launch {
            nights.recover()
            nights.cleanUp()
            runCatching { nights.judgeOldNights() }.onFailure { android.util.Log.w("Hark", "old nights not judged", it) }
            if (db.nights().dirty().isNotEmpty()) SyncJob.now(this@App)
        }
    }

    companion object {
        const val NIGHT = "night"
        const val NOTICES = "notices"
    }
}

val Context.hark get() = applicationContext as App
