package com.guidos.solarclock

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.TextView
import android.view.ViewGroup
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.TimeZone

/** The app's screen, reminders and widgets on a simulated phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class AppTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val zone = ZoneId.of("America/Los_Angeles")

    @Before fun setZone() = TimeZone.setDefault(TimeZone.getTimeZone(zone))

    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int) = ZonedDateTime.of(y, m, d, h, min, 0, 0, zone).toInstant().toEpochMilli()

    private fun words(v: View): List<String> = when (v) {
        is TextView -> listOf(v.text.toString())
        is ViewGroup -> (0 until v.childCount).flatMap { words(v.getChildAt(it)) }
        else -> emptyList()
    }

    @Test fun screen() {
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        val scroll = (a.findViewById<ViewGroup>(android.R.id.content)).getChildAt(0) as ViewGroup
        val col = scroll.getChildAt(0)
        val all = words(col)
        for (w in listOf("Today", "Sun up", "Next full moon", "Play one year", "The year here", "Before sunset"))
            assertTrue("$w missing from $all", w in all)
        val b = Bitmap.createBitmap(col.width, col.height, Bitmap.Config.ARGB_8888)
        col.draw(Canvas(b).apply { drawColor(android.graphics.Color.BLACK) })
        File("build/renders").mkdirs()
        File("build/renders/app.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun table() {
        val s = Prefs.load(app)
        val r = DayTable.rows(app, at(2026, 12, 25, 12, 0), s).toMap()
        println(r)
        // astropy gives 7:43:57 AM and 4:43:16 PM.
        assertEquals("7:44 AM to 4:43 PM", r["Sun up"])
        assertEquals("Mar 20, 2027 (March)", r["Next equinox"])
        assertEquals("Jan 22, 2027", r["Next full moon"])
        val june = DayTable.rows(app, at(2027, 6, 21, 12, 0), s.copy(lat = 69.65, lon = 18.96, zone = "Europe/Oslo")).toMap()
        println(june)
        assertEquals("up all day", june["Sun up"])
        assertEquals("never fully dark", june["Dark sky tonight"])
    }

    @Test fun reminders() {
        val s = Prefs.load(app)
        val noon = at(2027, 1, 20, 12, 0)
        assertNull(Reminders.plan(app, noon, s))
        Prefs.get(app).edit().putBoolean(Prefs.K_REMIND_SUNSET, true).putInt(Prefs.K_REMIND_LEAD, 30).commit()
        val p = Reminders.plan(app, noon, s)!!
        val set = SkyEvents.day(noon, s.lat, s.lon).set!!
        assertEquals(set - 30 * 60_000L, p.at)
        println("${p.title} | ${p.text}")
        // Past today's: tomorrow's comes next
        val q = Reminders.plan(app, p.at + 1, s)!!
        assertTrue(q.at - p.at in 86_000_000L..86_800_000L)

        // Full moon is on 22 January 2027 at 04:17 Pacific, so the nearest evening is the 21st.
        Prefs.get(app).edit().putBoolean(Prefs.K_REMIND_SUNSET, false).putBoolean(Prefs.K_REMIND_FULL, true).commit()
        val f = Reminders.plan(app, noon, s)!!
        println("${f.title} | ${f.text}")
        assertEquals(SkyEvents.day(at(2027, 1, 21, 12, 0), s.lat, s.lon).set, f.at)
        val g = Reminders.plan(app, f.at, s)!!
        assertTrue("a month apart", (g.at - f.at) / 86_400_000L in 28..31)
    }

    @Test fun reminderIsShownAndTheNextOneSet() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        Prefs.get(app).edit().putBoolean(Prefs.K_REMIND_SUNSET, true).commit()
        val p = Reminders.plan(app, at(2027, 1, 20, 12, 0), Prefs.load(app))!!
        Reminders.schedule(app, at(2027, 1, 20, 12, 0))
        val am = shadowOf(app.getSystemService(AlarmManager::class.java))
        assertEquals(p.at, am.peekNextScheduledAlarm()!!.triggerAtMs)
        Reminders.fire(app, p.at + 240_000L)     // four minutes late, as Android may be
        val nm = shadowOf(app.getSystemService(NotificationManager::class.java))
        assertNotNull(nm.getNotification(1))
        assertTrue(am.peekNextScheduledAlarm()!!.triggerAtMs - p.at in 86_000_000L..86_800_000L)
    }

    @Test fun widgetsOfBothKinds() {
        val mgr = AppWidgetManager.getInstance(app)
        val shadow = shadowOf(mgr)
        for (kind in listOf(SolarWidgetProvider::class.java, StripWidgetProvider::class.java)) {
            val id = shadow.createWidget(kind, R.layout.widget_solar)
            assertTrue(mgr.getAppWidgetIds(ComponentName(app, kind)).contains(id))
            val v = shadow.getViewFor(id).findViewById<View>(R.id.dial)
            assertTrue(v.contentDescription.toString(), v.contentDescription.contains("Sunrise"))
        }
        assertEquals(2, WidgetUpdater.widgetIds(app).size)
        // The minute tick reaches both and sets the next one.
        SolarWidgetProvider().onReceive(app, Intent(WidgetUpdater.ACTION_TICK))
        assertNotNull(shadowOf(app.getSystemService(Context.ALARM_SERVICE) as AlarmManager).peekNextScheduledAlarm())
    }
}
