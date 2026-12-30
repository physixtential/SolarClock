package com.guidos.solarclock

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import kotlin.math.abs

/** Optional notifications: some minutes before sunset, and at sunset on the evening of a full moon. */
object Reminders {
    const val ACTION = "com.guidos.solarclock.REMIND"
    private const val CHANNEL = "sky"
    private const val MIN = 60_000L
    private const val DAY = 86_400_000L

    class Plan(val at: Long, val id: Int, val title: String, val text: String)

    /** The first reminder due after `after`, or null when none is switched on. */
    fun plan(ctx: Context, after: Long, s: DialSettings): Plan? {
        val p = Prefs.get(ctx)
        val found = ArrayList<Plan>()
        if (p.getBoolean(Prefs.K_REMIND_SUNSET, false)) {
            val lead = p.getInt(Prefs.K_REMIND_LEAD, Prefs.DEF_REMIND_LEAD)
            for (k in 0..2) {
                val d = SkyEvents.day(after + k * DAY, s.lat, s.lon)
                val set = d.set ?: continue
                val at = set - lead * MIN
                if (at <= after) continue
                val glow = d.down(SunLevel.GOLDEN_LOW)
                found.add(Plan(at, 1, "Sunset at ${SkyText.time(ctx, set, s)}",
                    if (glow != null) "Golden light until about ${SkyText.time(ctx, glow, s)}." else "The glow lasts all night."))
                break
            }
        }
        if (p.getBoolean(Prefs.K_REMIND_FULL, false)) {
            var from = after - DAY
            for (k in 0..1) {
                val full = SkyEvents.phases(from, 4).first { it.name == "Full moon" }.ms
                val set = listOf(full - DAY / 2, full + DAY / 2).mapNotNull { SkyEvents.day(it, s.lat, s.lon).set }.minByOrNull { abs(it - full) }
                if (set != null && set > after) {
                    val rise = SkyEvents.moonNext(set - 4 * 60 * MIN, s.lat, s.lon).first
                    found.add(Plan(set, 2, "Full moon tonight", if (rise == null) "It is up all night." else "Moonrise at ${SkyText.time(ctx, rise, s)}."))
                    break
                }
                from = full + 3 * DAY
            }
        }
        return found.minByOrNull { it.at }
    }

    private fun intent(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 2, Intent(ctx, ReminderReceiver::class.java).setAction(ACTION),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    /** Sets the alarm for the next reminder, or clears it. Call after any change to settings, clock or zone. */
    fun schedule(ctx: Context, after: Long = System.currentTimeMillis()) {
        val app = ctx.applicationContext
        val am = app.getSystemService(AlarmManager::class.java) ?: return
        val pi = intent(app)
        val next = plan(app, after, Prefs.load(app))
        if (next == null) {
            am.cancel(pi)
            return
        }
        try {
            if (WidgetUpdater.exactAllowed(app)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.at, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.at, pi)   // may come a few minutes late
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.at, pi)
        }
    }

    fun allowed(ctx: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Shows the reminder that just came due, then sets the next one. */
    fun fire(ctx: Context, now: Long) {
        val app = ctx.applicationContext
        val due = plan(app, now - 30 * MIN, Prefs.load(app))
        if (due != null && due.at <= now + MIN && allowed(app)) {
            val nm = app.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Sunset and full moon", NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(app, 3, Intent(app, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            nm.notify(due.id, Notification.Builder(app, CHANNEL)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle(due.title)
                .setContentText(due.text)
                .setContentIntent(open)
                .setAutoCancel(true)
                .setTimeoutAfter(6 * 60 * MIN)
                .build())
        }
        schedule(app, now + MIN)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Reminders.ACTION) Reminders.fire(context, System.currentTimeMillis())
    }
}
