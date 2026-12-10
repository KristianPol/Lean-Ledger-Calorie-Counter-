package local.caloriecounter

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.TimePickerDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.LinearLayout
import androidx.core.app.NotificationCompat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Daily reminders. Each one is a single alarm for the next time of day, set again every time it fires. */
object Reminders {
    private const val CHANNEL = "reminders"

    /** Key, settings label, notification text. */
    val KINDS = listOf(
        Triple("water", "Drink water", "Time for a glass of water."),
        Triple("log", "Log your food", "Nothing logged today yet. Add what you ate."),
        Triple("backup", "Back up your data", "No backup for a week. Save one in More."),
    )
    private const val BACKUP_DAYS = 7L

    fun schedule(context: Context) {
        val store = Store(context)
        val alarms = context.getSystemService(AlarmManager::class.java)
        KINDS.forEachIndexed { index, (kind, _, _) ->
            val intent = PendingIntent.getBroadcast(
                context, index, Intent(context, ReminderReceiver::class.java).putExtra("kind", kind),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val time = store.reminder(kind)
            if (time == null) { alarms.cancel(intent); return@forEachIndexed }
            var next = LocalDate.now().atTime(time.first, time.second)
            if (!next.isAfter(LocalDateTime.now())) next = next.plusDays(1)
            // Inexact on purpose: no extra permission is needed and a few minutes of drift do not matter.
            alarms.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP, next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), intent,
            )
        }
    }

    fun notify(context: Context, kind: String) {
        val store = Store(context)
        val today = LocalDate.now().toString()
        val send = when (kind) {
            "water" -> store.water(today) < store.waterGoal
            "log" -> store.entries(today).isEmpty()
            "backup" -> store.allEntries().isNotEmpty() &&
                (store.lastBackup?.let { LocalDate.parse(it).plusDays(BACKUP_DAYS) <= LocalDate.now() } ?: true)
            else -> false
        }
        val text = KINDS.firstOrNull { it.first == kind }?.third ?: return
        if (!send || !canNotify(context)) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        manager.notify(
            kind.hashCode(),
            NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_diary)
                .setContentTitle("LeanLedger").setContentText(text).setContentIntent(open).setAutoCancel(true).build(),
        )
    }

    fun canNotify(context: Context) = Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Set the next day first, so one failure does not end the reminders.
        Reminders.schedule(context)
        intent.getStringExtra("kind")?.let { Reminders.notify(context, it) }
    }
}

/** Alarms are cleared by a restart, so set them again. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) Reminders.schedule(context)
    }
}

fun MainActivity.remindersCard(box: LinearLayout, showHeading: Boolean = true) {
    if (showHeading) box.addView(heading("Reminders"))
    box.addView(muted("A daily notification. Water stops once the goal is reached, the food reminder only appears if nothing is logged, and the backup reminder only after a week without a backup."),
        spaced(top = R.dimen.space_xs))
    for ((kind, label, _) in Reminders.KINDS) {
        val time = store.reminder(kind)
        box.addView(divider())
        box.addView(listRow(label, null, time?.let { "%02d:%02d".format(it.first, it.second) } ?: "Off") {
            if (!Reminders.canNotify(this)) { askForNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS); return@listRow }
            val current = time ?: (9 to 0)
            val dialog = TimePickerDialog(this, { _, h, m ->
                store.setReminder(kind, h to m); Reminders.schedule(this); render()
            }, current.first, current.second, true)
            if (time != null) dialog.setButton(android.content.DialogInterface.BUTTON_NEUTRAL, "Turn off") { _, _ ->
                store.setReminder(kind, null); Reminders.schedule(this); render()
            }
            dialog.show()
        }, spaced())
    }
}
