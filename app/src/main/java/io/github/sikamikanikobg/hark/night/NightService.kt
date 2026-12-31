package io.github.sikamikanikobg.hark.night

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.BatteryManager
import android.os.IBinder
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.sikamikanikobg.hark.App
import io.github.sikamikanikobg.hark.MainActivity
import io.github.sikamikanikobg.hark.R
import io.github.sikamikanikobg.hark.audio.RATE
import io.github.sikamikanikobg.hark.audio.YamNet
import io.github.sikamikanikobg.hark.hark
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** What the screen shows while it listens. */
data class Listening(val startMs: Long, val levelDb: Float = 0f, val snoring: Boolean = false, val snoreMs: Long = 0, val problem: Boolean = false)

/**
 * The microphone through the night. The phone's audio chip fills a large buffer by itself; this
 * thread wakes every eight seconds, works through it in a few milliseconds and sleeps again. That,
 * and running the model only on sounds that stand out, is what keeps the battery.
 */
class NightService : Service() {
    companion object {
        private val _state = MutableStateFlow<Listening?>(null)
        /** Non-null while a night is being recorded. */
        val state: StateFlow<Listening?> = _state
        /** The night that just ended, for the morning screen; "" when it was too short. */
        val finished = MutableStateFlow<String?>(null)

        private const val STOP = "stop"
        private const val ID = 1
        private const val WAKE_MS = 8_000L
        private const val WAKE_VISIBLE_MS = 500L
        private const val MAX_MS = 14 * 3_600_000L

        fun start(ctx: Context) = ContextCompat.startForegroundService(ctx, Intent(ctx, NightService::class.java))
        fun stop(ctx: Context) { ctx.startService(Intent(ctx, NightService::class.java).setAction(STOP)) }
    }

    @Volatile private var stopping = CountDownLatch(1)
    private var worker: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            if (worker == null) stopSelf() else stopping.countDown()
            return START_NOT_STICKY
        }
        if (worker != null) return START_NOT_STICKY
        try {
            ServiceCompat.startForeground(this, ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } catch (e: Exception) {
            Log.w("Hark", "cannot start", e)
            stopSelf()
            return START_NOT_STICKY
        }
        stopping = CountDownLatch(1)
        _state.value = Listening(System.currentTimeMillis())
        worker = Thread({ listen() }, "night").apply { start() }
        return START_NOT_STICKY
    }

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, NightService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, App.NIGHT).setSmallIcon(R.drawable.ic_notice)
            .setContentTitle(getString(R.string.listening_title)).setContentText(getString(R.string.listening_text))
            .setOngoing(true).setUsesChronometer(true).setWhen(System.currentTimeMillis()).setContentIntent(open)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(R.drawable.ic_notice, getString(R.string.wake_up), stop).build()
    }

    @SuppressLint("MissingPermission") // asked for before the start button works
    private fun open(): AudioRecord? {
        // VOICE_RECOGNITION: no automatic gain, and the level is calibrated by Android's rules.
        for (seconds in intArrayOf(24, 12)) {
            val r = runCatching {
                AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, RATE * 2 * seconds)
            }.getOrNull() ?: continue
            if (r.state == AudioRecord.STATE_INITIALIZED) {
                runCatching { r.startRecording() }
                if (r.recordingState == AudioRecord.RECORDSTATE_RECORDING) return r
            }
            r.release()
        }
        return null
    }

    private fun battery() = getSystemService(BatteryManager::class.java)

    private fun listen() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
        val app = hark
        val wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "hark:night")
        @SuppressLint("WakelockTimeout") // released below; the night itself is capped
        wake.acquire(MAX_MS + 600_000L)
        val batteryBefore = battery().getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        var charged = battery().isCharging
        var model: YamNet? = null
        var mic: AudioRecord? = null
        var done = ""
        try {
            model = YamNet(this)
            val run = NightRun(app, model)
            val t0 = SystemClock.elapsedRealtime()
            val buf = ShortArray(RATE * 2)
            var problem = false
            while (true) {
                val end = stopping.await(if (app.visible) WAKE_VISIBLE_MS else WAKE_MS, TimeUnit.MILLISECONDS)
                if (mic == null) mic = open()
                var broken = mic == null
                while (mic != null) {
                    val n = mic.read(buf, 0, buf.size, AudioRecord.READ_NON_BLOCKING)
                    if (n < 0) { mic.release(); mic = null; broken = true; break }
                    if (n == 0) break
                    run.feed(buf, n)
                }
                // Time the microphone did not deliver is put in as a gap, so the clock stays right.
                val behind = SystemClock.elapsedRealtime() - t0 - run.engine.elapsedMs
                if (behind > 4_000L) run.engine.gap(behind)
                problem = broken || (problem && run.engine.levelDb == 0f)
                charged = charged || battery().isCharging
                _state.value = Listening(run.night.startMs, run.engine.levelDb, run.engine.snoringNow, run.engine.totals().snoreMs, problem)
                val empty = !battery().isCharging && battery().getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) in 1..3
                if (end || empty || SystemClock.elapsedRealtime() - t0 > MAX_MS) {
                    mic?.stop()
                    val used = batteryBefore - battery().getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                    done = run.finish(if (charged) null else used.coerceAtLeast(0))?.id ?: ""
                    if (done.isNotEmpty()) app.prefs.set { it.copy(tonight = emptySet()) }
                    Log.i("Hark", "night done: ${run.engine.totals()}, model runs ${model.runs}")
                    break
                }
            }
        } catch (e: Exception) {
            Log.e("Hark", "the night was cut off", e)
        } finally {
            mic?.release()
            model?.close()
            if (wake.isHeld) wake.release()
            worker = null
            _state.value = null
            finished.value = done
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() { stopping.countDown(); super.onDestroy() }
}
