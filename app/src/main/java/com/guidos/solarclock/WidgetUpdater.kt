package com.guidos.solarclock

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.widget.RemoteViews
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Renders the dial into every home screen widget and schedules the next refresh.
 *
 * When the user turns "Update widget every minute" off, only the inexact alarm is used.
 *
 * Refresh sources, best first:
 *  1. The live wallpaper calls onWallpaperTick() every minute while it is visible
 *     (the home screen is showing), so widgets stay minute-accurate when Solar Clock is the wallpaper.
 *  2. An exact alarm every minute, if the user allowed "Alarms & reminders" (Android 12+).
 *  3. Otherwise an inexact alarm, which Android 12+ batches to roughly every 10 minutes.
 * All alarms are RTC (non-wakeup): nothing runs while the screen is off.
 */
object WidgetUpdater {
    const val ACTION_TICK = "com.guidos.solarclock.WIDGET_TICK"
    private const val MAX_PIXELS = 420_000f   // keeps the RemoteViews bitmap well under binder limits
    private const val SMALL_DP = 170          // below this the smaller lines of words can't be read
    private var renderer: DialRenderer? = null
    private var lastUpdate = 0L

    private fun renderer(app: Context): DialRenderer = renderer ?: DialRenderer(app).also { renderer = it }

    private fun ids(ctx: Context, kind: Class<*>): IntArray =
        AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, kind))

    fun widgetIds(ctx: Context): IntArray = ids(ctx, SolarWidgetProvider::class.java) + ids(ctx, StripWidgetProvider::class.java)

    fun updateAll(ctx: Context) {
        val app = ctx.applicationContext
        val mgr = AppWidgetManager.getInstance(app)
        for (id in widgetIds(app)) render(app, mgr, id)
        lastUpdate = System.currentTimeMillis()
    }

    /** Called by the wallpaper engine on each of its minute ticks. */
    fun onWallpaperTick(ctx: Context) {
        if (!fastWanted(ctx)) return
        if (System.currentTimeMillis() - lastUpdate < 45_000L) return
        if (widgetIds(ctx).isEmpty()) return
        updateAll(ctx)
    }

    fun render(ctx: Context, mgr: AppWidgetManager, id: Int) {
        val app = ctx.applicationContext
        val opts = mgr.getAppWidgetOptions(id)
        val portrait = app.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        var wDp = opts.getInt(if (portrait) AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0)
        var hDp = opts.getInt(if (portrait) AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
        if (wDp <= 0) wDp = 200
        if (hDp <= 0) hDp = 200
        val d = app.resources.displayMetrics.density
        val wPx = wDp * d
        val hPx = hDp * d
        val scale = if (wPx * hPx > MAX_PIXELS) sqrt(MAX_PIXELS / (wPx * hPx)) else 1f
        val look = when {
            id in ids(app, StripWidgetProvider::class.java) -> Look.STRIP
            minOf(wDp, hDp) < SMALL_DP -> Look.SMALL
            else -> Look.DIAL
        }
        push(app, mgr, id, look, (wPx * scale).toInt(), (hPx * scale).toInt(), 0)
    }

    private enum class Look { DIAL, SMALL, STRIP }

    private fun push(app: Context, mgr: AppWidgetManager, id: Int, look: Look, w: Int, h: Int, attempt: Int) {
        val bw = max(1, w)
        val bh = max(1, h)
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val now = System.currentTimeMillis()
        val s = Prefs.load(app)
        val r = renderer(app)
        if (look == Look.STRIP) r.drawStrip(Canvas(bmp), bw.toFloat(), bh.toFloat(), now, s)
        else r.drawWidget(Canvas(bmp), bw.toFloat(), bh.toFloat(), now, s, look == Look.SMALL)

        val views = RemoteViews(app.packageName, R.layout.widget_solar)
        views.setImageViewBitmap(R.id.dial, bmp)
        views.setContentDescription(R.id.dial, r.describe(now, s))
        val open = PendingIntent.getActivity(
            app, 0,
            Intent(app, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        views.setOnClickPendingIntent(R.id.dial, open)
        try {
            mgr.updateAppWidget(id, views)
        } catch (e: Exception) {
            // Bitmap too large for this launcher: retry smaller
            if (attempt < 2) push(app, mgr, id, look, bw * 7 / 10, bh * 7 / 10, attempt + 1)
        }
    }

    private fun tickIntent(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 1,
        Intent(ctx, SolarWidgetProvider::class.java).setAction(ACTION_TICK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    /** The user's in-app choice (independent of the system permission). */
    fun fastWanted(ctx: Context): Boolean = Prefs.get(ctx).getBoolean(Prefs.K_WIDGET_FAST, Prefs.DEF_WIDGET_FAST)

    /** True when the app wants minute updates and Android allows exact alarms. */
    fun everyMinute(ctx: Context): Boolean = fastWanted(ctx) && exactAllowed(ctx)

    /** Whether Android allows this app to set exact alarms ("Alarms & reminders"). */
    fun exactAllowed(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return false
        return am.canScheduleExactAlarms()
    }

    fun scheduleNext(ctx: Context) {
        val app = ctx.applicationContext
        val am = app.getSystemService(AlarmManager::class.java) ?: return
        val pi = tickIntent(app)
        if (widgetIds(app).isEmpty()) {
            am.cancel(pi)
            return
        }
        val now = System.currentTimeMillis()
        val next = now - now % 60_000L + 60_000L + 300L   // just after the next minute turns over
        try {
            if (everyMinute(app)) am.setExact(AlarmManager.RTC, next, pi)
            else am.setWindow(AlarmManager.RTC, next, 60_000L, pi)
        } catch (e: SecurityException) {
            am.setWindow(AlarmManager.RTC, next, 60_000L, pi)
        }
    }
}
