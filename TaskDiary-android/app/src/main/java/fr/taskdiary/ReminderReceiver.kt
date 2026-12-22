package fr.taskdiary

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Reminders.ACTION) {
            Reminders.fire(context, intent.getLongExtra("at", 0L))
        }
        Reminders.scheduleNext(context)
    }
}
