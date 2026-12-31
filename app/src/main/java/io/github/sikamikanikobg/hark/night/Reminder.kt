package io.github.sikamikanikobg.hark.night

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.sikamikanikobg.hark.App
import io.github.sikamikanikobg.hark.MainActivity
import io.github.sikamikanikobg.hark.R
import io.github.sikamikanikobg.hark.hark
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** "Time for bed": one quiet notification an evening. Set again after a reboot or an update by the app's own start. */
class Reminder : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != ACTION) return // boot or update: App.onCreate has just set it
        set(ctx)
        if (NightService.state.value != null || !NotificationManagerCompat.from(ctx).areNotificationsEnabled()) return
        val open = PendingIntent.getActivity(ctx, 2, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(ctx).notify(
            2,
            NotificationCompat.Builder(ctx, App.NOTICES).setSmallIcon(R.drawable.ic_notice).setContentTitle(ctx.getString(R.string.reminder_title))
                .setContentText(ctx.getString(R.string.reminder_text)).setAutoCancel(true).setContentIntent(open).build(),
        )
    }

    companion object {
        private const val ACTION = "io.github.sikamikanikobg.hark.BEDTIME"

        fun set(ctx: Context) {
            val am = ctx.getSystemService(AlarmManager::class.java)
            val pi = PendingIntent.getBroadcast(ctx, 3, Intent(ctx, Reminder::class.java).setAction(ACTION), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val at = ctx.hark.prefs.now.reminder
            if (at < 0) { am.cancel(pi); return }
            var next = LocalDateTime.now().with(LocalTime.of(at / 60, at % 60)).withSecond(0).withNano(0)
            if (!next.isAfter(LocalDateTime.now())) next = next.plusDays(1)
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), pi)
        }
    }
}
