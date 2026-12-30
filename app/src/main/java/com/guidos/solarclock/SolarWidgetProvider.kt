package com.guidos.solarclock

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle

/** The day as a slim bar, for a single row of the home screen. */
class StripWidgetProvider : SolarWidgetProvider()

/** Home screen widget: the same solar dial, sized to the widget. Tap opens the settings screen. */
open class SolarWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) WidgetUpdater.render(context, appWidgetManager, id)
        WidgetUpdater.scheduleNext(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        WidgetUpdater.render(context, appWidgetManager, appWidgetId)
    }

    override fun onEnabled(context: Context) {
        WidgetUpdater.scheduleNext(context)
    }

    override fun onDisabled(context: Context) {
        WidgetUpdater.scheduleNext(context)   // stops by itself once no widget of either kind is left
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            WidgetUpdater.ACTION_TICK,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                WidgetUpdater.updateAll(context)
                WidgetUpdater.scheduleNext(context)
                if (intent.action != WidgetUpdater.ACTION_TICK) Reminders.schedule(context)
            }
        }
    }
}
