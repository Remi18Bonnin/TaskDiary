package fr.taskdiary

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

class TodayWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        for (id in ids) mgr.updateAppWidget(id, build(ctx))
    }

    companion object {
        fun refresh(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            for (id in mgr.getAppWidgetIds(ComponentName(ctx, TodayWidget::class.java))) {
                mgr.updateAppWidget(id, build(ctx))
            }
        }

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

        private fun build(ctx: Context): RemoteViews {
            val today = LocalDate.now()
            val s = today.toString()
            val arr = try {
                JSONArray(ctx.getSharedPreferences("td", Context.MODE_PRIVATE).getString("tasks", "[]"))
            } catch (e: Exception) { JSONArray() }
            val rows = ArrayList<Triple<Boolean, String, String>>()
            for (i in 0 until arr.length()) {
                val t = arr.optJSONObject(i) ?: continue
                try {
                    val once = t.getString("repeat") == "once"
                    val late = once && t.getString("date") < s && !doneOn(t, t.getString("date"))
                    if (!late && !due(t, today)) continue
                    val done = doneOn(t, if (once) t.getString("date") else s)
                    val time = t.optString("time")
                    val text = (if (late) "⚠ " else "") + (if (time.isEmpty()) "" else "$time  ") + t.getString("title")
                    rows.add(Triple(done, if (time.isEmpty()) "99:99" else time, text))
                } catch (e: Exception) { }
            }
            rows.sortWith(compareBy({ it.first }, { it.second }))
            val done = rows.count { it.first }
            val day = today.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.FRENCH).replaceFirstChar { it.uppercase() }
            var body = rows.take(8).joinToString("\n") { (if (it.first) "☑  " else "☐  ") + it.third }
            if (rows.size > 8) body += "\n+${rows.size - 8} autres"
            if (rows.isEmpty()) body = "Rien de prévu aujourd’hui."

            val rv = RemoteViews(ctx.packageName, R.layout.widget)
            rv.setTextViewText(R.id.wTitle, "$day ${today.dayOfMonth}  ·  $done/${rows.size}")
            rv.setTextViewText(R.id.wBody, body)
            val pi = PendingIntent.getActivity(
                ctx, 0, Intent(ctx, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            rv.setOnClickPendingIntent(R.id.wRoot, pi)
            return rv
        }
    }
}
