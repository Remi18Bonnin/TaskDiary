package fr.taskdiary

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

object Reminders {
    const val ACTION = "fr.taskdiary.REMIND"
    private const val CHANNEL = "rappels"

    private fun tasks(ctx: Context): JSONArray = try {
        JSONArray(ctx.getSharedPreferences("td", Context.MODE_PRIVATE).getString("tasks", "[]"))
    } catch (e: Exception) { JSONArray() }

    private fun doneOn(t: JSONObject, key: String): Boolean = t.optJSONObject("done")?.has(key) == true

    private fun due(t: JSONObject, d: LocalDate): Boolean {
        val start = LocalDate.parse(t.getString("date"))
        val days = t.optJSONArray("days") ?: JSONArray()
        return when (t.getString("repeat")) {
            "once" -> start == d
            "daily" -> !d.isBefore(start)
            "weekly" -> !d.isBefore(start) && (0 until days.length()).any { days.getInt(it) == d.dayOfWeek.value % 7 }
            "monthly" -> !d.isBefore(start) && start.dayOfMonth == d.dayOfMonth
            else -> false
        }
    }

    private fun doneFor(t: JSONObject, d: LocalDate): Boolean {
        val once = t.getString("repeat") == "once"
        return doneOn(t, if (once) t.getString("date") else d.toString())
    }

    private fun pending(ctx: Context, at: Long): PendingIntent {
        val i = Intent(ctx, ReminderReceiver::class.java).setAction(ACTION).putExtra("at", at)
        return PendingIntent.getBroadcast(ctx, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** Programme une seule alarme : le prochain rappel à venir (dans les 8 prochains jours). */
    fun scheduleNext(ctx: Context) {
        try {
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val now = LocalDateTime.now()
            val arr = tasks(ctx)
            var best: LocalDateTime? = null
            for (k in 0..7) {
                val d = now.toLocalDate().plusDays(k.toLong())
                for (i in 0 until arr.length()) {
                    val t = arr.optJSONObject(i) ?: continue
                    try {
                        val time = t.optString("time")
                        if (time.isEmpty() || !due(t, d)) continue
                        val at = LocalDateTime.of(d, LocalTime.parse(time))
                        if (!at.isAfter(now) || doneFor(t, d)) continue
                        val cur = best
                        if (cur == null || at.isBefore(cur)) best = at
                    } catch (e: Exception) { }
                }
                if (best != null) break
            }
            val b = best
            if (b == null) {
                am.cancel(pending(ctx, 0))
                return
            }
            val millis = b.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val pi = pending(ctx, millis)
            val canExact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
            try {
                if (canExact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
                else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
            } catch (e: SecurityException) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
            }
        } catch (e: Exception) { }
    }

    /** Affiche les rappels des tâches prévues à l'heure `at`. */
    fun fire(ctx: Context, at: Long) {
        if (at <= 0L) return
        val dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(at), ZoneId.systemDefault())
        val d = dt.toLocalDate()
        val hm = "%02d:%02d".format(dt.hour, dt.minute)
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Rappels de tâches", NotificationManager.IMPORTANCE_HIGH))
        val arr = tasks(ctx)
        for (i in 0 until arr.length()) {
            val t = arr.optJSONObject(i) ?: continue
            try {
                if (t.optString("time") != hm || !due(t, d) || doneFor(t, d)) continue
                val open = PendingIntent.getActivity(
                    ctx, 10 + i, Intent(ctx, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                val n = Notification.Builder(ctx, CHANNEL)
                    .setSmallIcon(R.drawable.ic_notif)
                    .setContentTitle(t.getString("title"))
                    .setContentText("Prévu à $hm")
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build()
                nm.notify(t.optString("id").hashCode(), n)
            } catch (e: Exception) { }
        }
    }
}
