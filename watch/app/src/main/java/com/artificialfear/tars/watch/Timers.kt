package com.artificialfear.tars.watch

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator

/**
 * Timers TARS set from the watch ring on the watch: an exact alarm, then a long buzz and a
 * notification with the alarm sound. (The uplink keeps a copy only so TARS knows how long is left.)
 */
object Timers {
    private const val CHANNEL = "timers"

    private fun intent(context: Context, id: String, label: String) =
        PendingIntent.getBroadcast(
            context, id.hashCode(),
            Intent(context, TimerReceiver::class.java).putExtra("id", id).putExtra("label", label),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    fun set(context: Context, t: WatchTimer) {
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = intent(context, t.id, t.label)
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.at, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.at, pi)
    }

    fun cancel(context: Context, id: String) {
        context.getSystemService(AlarmManager::class.java).cancel(intent(context, id, ""))
    }

    fun ring(context: Context, label: String) {
        val v = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        val pattern = LongArray(16) { if (it % 2 == 0) 250L else 500L }   // about 6 seconds of buzzing
        runCatching { v.vibrate(VibrationEffect.createWaveform(pattern, -1)) }
        val nm = context.getSystemService(NotificationManager::class.java)
        val ch = NotificationChannel(CHANNEL, "Timers", NotificationManager.IMPORTANCE_HIGH)
        ch.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        ch.enableVibration(true)
        nm.createNotificationChannel(ch)
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_tars)
            .setContentTitle(if (label.isBlank()) "Timer" else label.replaceFirstChar { it.uppercase() })
            .setContentText("Time's up.")
            .setCategory(Notification.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        runCatching { nm.notify(label.hashCode(), n) }
    }
}

class TimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Timers.ring(context, intent.getStringExtra("label") ?: "")
    }
}
