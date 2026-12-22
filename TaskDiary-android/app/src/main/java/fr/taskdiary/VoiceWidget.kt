package fr.taskdiary

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

class VoiceWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        val i = Intent(ctx, MainActivity::class.java).setAction("fr.taskdiary.VOICE")
        val pi = PendingIntent.getActivity(ctx, 2, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        for (id in ids) {
            val rv = RemoteViews(ctx.packageName, R.layout.widget_voice)
            rv.setOnClickPendingIntent(R.id.vRoot, pi)
            mgr.updateAppWidget(id, rv)
        }
    }
}
