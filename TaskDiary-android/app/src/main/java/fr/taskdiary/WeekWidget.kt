package fr.taskdiary

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.text.Spannable
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.widget.RemoteViews
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

class WeekWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        for (id in ids) mgr.updateAppWidget(id, build(ctx))
    }

    companion object {
        private val ROWS = intArrayOf(R.id.wk0, R.id.wk1, R.id.wk2, R.id.wk3, R.id.wk4, R.id.wk5, R.id.wk6)

        fun refresh(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            for (id in mgr.getAppWidgetIds(ComponentName(ctx, WeekWidget::class.java))) {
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
            val fr = Locale.FRENCH
            val today = LocalDate.now()
            val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
            val sunday = monday.plusDays(6)
            val arr = try {
                JSONArray(ctx.getSharedPreferences("td", Context.MODE_PRIVATE).getString("tasks", "[]"))
            } catch (e: Exception) { JSONArray() }

            val rv = RemoteViews(ctx.packageName, R.layout.widget_week)
            val m1 = monday.month.getDisplayName(TextStyle.SHORT, fr)
            val m2 = sunday.month.getDisplayName(TextStyle.SHORT, fr)
            rv.setTextViewText(R.id.wkTitle, "Semaine du ${monday.dayOfMonth} $m1 au ${sunday.dayOfMonth} $m2")

            for (i in 0..6) {
                val d = monday.plusDays(i.toLong())
                val s = d.toString()
                val items = ArrayList<Pair<String, String>>()
                for (j in 0 until arr.length()) {
                    val t = arr.optJSONObject(j) ?: continue
                    try {
                        if (!due(t, d)) continue
                        val once = t.getString("repeat") == "once"
                        val done = doneOn(t, if (once) t.getString("date") else s)
                        val time = t.optString("time")
                        items.add(Pair(if (time.isEmpty()) "99:99" else time, (if (done) "✓ " else "") + t.getString("title")))
                    } catch (e: Exception) { }
                }
                items.sortBy { it.first }
                val name = d.dayOfWeek.getDisplayName(TextStyle.SHORT, fr).replaceFirstChar { it.uppercase() }.trimEnd('.')
                val label = "$name ${d.dayOfMonth}"
                val body = if (items.isEmpty()) "—" else items.joinToString(" · ") { it.second }
                val sp = SpannableString("$label   $body")
                sp.setSpan(StyleSpan(Typeface.BOLD), 0, label.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                if (d == today) sp.setSpan(ForegroundColorSpan(0xFF2F5BFF.toInt()), 0, sp.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                rv.setTextViewText(ROWS[i], sp)
            }
            val pi = PendingIntent.getActivity(
                ctx, 1, Intent(ctx, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            rv.setOnClickPendingIntent(R.id.wkRoot, pi)
            return rv
        }
    }
}
