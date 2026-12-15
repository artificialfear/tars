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

    // The countdown's list (prefs): timers set here, plus the phone's when the uplink says so.
    fun active(context: Context): List<WatchTimer> {
        val now = System.currentTimeMillis()
        val a = runCatching { org.json.JSONArray(Prefs(context).timersJson) }.getOrNull() ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it) }
            .map { WatchTimer(it.optString("id"), it.optLong("at"), it.optString("label"), it.optLong("from")) }
            .filter { it.at > now - 10_000 }.sortedBy { it.at }
    }
    fun save(context: Context, list: List<WatchTimer>) {
        // Keep the first known start time of each timer (the tile's ring drains from it).
        val known = runCatching { org.json.JSONArray(Prefs(context).timersJson) }.getOrNull()
            ?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }.associate { it.optString("id") to it.optLong("from") } } ?: emptyMap()
        val now = System.currentTimeMillis()
        val a = org.json.JSONArray()
        for (t in list.distinctBy { it.id }.sortedBy { it.at }) {
            val from = listOf(known[t.id] ?: 0L, t.from).filter { it in 1 until t.at }.minOrNull() ?: now
            a.put(org.json.JSONObject().put("id", t.id).put("at", t.at).put("label", t.label).put("from", from))
        }
        val p = Prefs(context)
        if (p.timersJson != a.toString()) {
            p.timersJson = a.toString()
            // The TARS tile shows a running timer as a countdown ring: redraw it.
            runCatching { androidx.wear.tiles.TileService.getUpdater(context).requestUpdate(TarsTileService::class.java) }
        }
    }
    private fun forget(context: Context, id: String) = save(context, active(context).filter { it.id != id })

    fun set(context: Context, t: WatchTimer) {
        save(context, active(context) + t)
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = intent(context, t.id, t.label)
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.at, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.at, pi)
    }

    fun cancel(context: Context, id: String) {
        forget(context, id)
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
        intent.getStringExtra("id")?.let { id -> Timers.save(context, Timers.active(context).filter { it.id != id }) }
        Timers.ring(context, intent.getStringExtra("label") ?: "")
    }
}
