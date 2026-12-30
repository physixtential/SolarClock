package com.guidos.solarclock

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime

/** Draws the dial with Android's own graphics code and saves the pictures to app/build/renders. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DialRenderTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val dir = File("build/renders").apply { mkdirs() }

    private fun place(lat: Double, lon: Double, zone: String) =
        DialSettings("", lat, lon, true, Prefs.DEF_SIZE, Prefs.DEF_Y, zone)

    private val roseburg = place(43.2165, -123.3417, "America/Los_Angeles")

    private fun at(s: DialSettings, y: Int, m: Int, d: Int, h: Int, min: Int): Long =
        ZonedDateTime.of(y, m, d, h, min, 0, 0, ZoneId.of(s.zone)).toInstant().toEpochMilli()

    private fun picture(name: String, w: Int, h: Int, draw: (Canvas) -> Unit) {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        draw(Canvas(b))
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        val lit = px.count { Color.alpha(it) > 0 && (Color.red(it) + Color.green(it) + Color.blue(it)) > 60 }
        assertTrue("$name is almost empty: $lit lit pixels", lit > w * h / 100)
    }

    private fun wall(name: String, s: DialSettings, t: Long) =
        picture(name, 540, 1170) { DialRenderer(ctx).draw(it, 540f, 1170f, t, s) }

    @Test fun seasonsAndTimes() {
        wall("winter-noon", roseburg, at(roseburg, 2026, 12, 25, 12, 20))
        wall("winter-evening", roseburg.copy(showMoonRow = true), at(roseburg, 2026, 12, 25, 16, 20))
        wall("equinox-morning", roseburg, at(roseburg, 2027, 3, 20, 8, 5))
        wall("april", roseburg, at(roseburg, 2027, 4, 18, 18, 40))
        wall("october", roseburg, at(roseburg, 2027, 10, 14, 7, 0))
        wall("summer-night", roseburg, at(roseburg, 2027, 6, 21, 23, 30))
        wall("simple", roseburg.copy(showNext = false, showNumbers = false, showRange = false), at(roseburg, 2027, 5, 1, 15, 0))
    }

    @Test fun farPlaces() {
        val tromso = place(69.6492, 18.9553, "Europe/Oslo")
        wall("tromso-june", tromso, at(tromso, 2027, 6, 21, 1, 0))
        wall("tromso-december", tromso, at(tromso, 2026, 12, 21, 11, 0))
        val quito = place(-0.1807, -78.4678, "America/Guayaquil")
        wall("quito", quito, at(quito, 2027, 3, 21, 15, 0))
        val sydney = place(-33.8688, 151.2093, "Australia/Sydney")
        wall("sydney", sydney, at(sydney, 2027, 1, 10, 20, 0))
        // The poles themselves, where every direction is north or south
        wall("south-pole", place(-89.99, 0.0, "UTC"), at(place(0.0, 0.0, "UTC"), 2027, 1, 1, 0, 0))
        wall("north-pole", place(89.99, 0.0, "UTC"), at(place(0.0, 0.0, "UTC"), 2027, 1, 1, 0, 0))
    }

    @Test fun widgets() {
        val t = at(roseburg, 2027, 4, 18, 18, 40)
        val r = DialRenderer(ctx)
        fun onBlack(name: String, w: Int, h: Int, draw: (Canvas) -> Unit) = picture(name, w, h) { it.drawColor(Color.BLACK); draw(it) }
        onBlack("widget-small", 300, 300) { r.drawWidget(it, 300f, 300f, t, roseburg, small = true) }
        onBlack("widget-tall", 480, 640) { r.drawWidget(it, 480f, 640f, t, roseburg) }
        onBlack("strip-wide", 900, 180) { r.drawStrip(it, 900f, 180f, t, roseburg) }
        onBlack("strip-night", 700, 200) { r.drawStrip(it, 700f, 200f, at(roseburg, 2026, 12, 25, 23, 50), roseburg) }
        val tromso = place(69.6492, 18.9553, "Europe/Oslo")
        onBlack("strip-tromso", 700, 200) { r.drawStrip(it, 700f, 200f, at(tromso, 2026, 12, 21, 11, 0), tromso) }
    }

    @Test fun year() {
        picture("year-roseburg", 1000, 620) { YearChart(ctx).draw(it, 1000f, 620f, at(roseburg, 2027, 4, 18, 18, 40), roseburg) }
        val tromso = place(69.6492, 18.9553, "Europe/Oslo")
        picture("year-tromso", 1000, 620) { YearChart(ctx).draw(it, 1000f, 620f, at(tromso, 2027, 11, 18, 9, 0), tromso) }
    }

    /** Pictures for the widget and wallpaper pickers, copied into res by hand when the look changes. */
    @Test fun previews() {
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(roseburg.zone))
        val t = at(roseburg, 2027, 4, 18, 18, 40)
        val r = DialRenderer(ctx)
        picture("preview_dial", 480, 480) { it.drawColor(Color.BLACK); r.drawWidget(it, 480f, 480f, t, roseburg.copy(zone = "")) }
        picture("preview_strip", 800, 160) { it.drawColor(Color.BLACK); r.drawStrip(it, 800f, 160f, t, roseburg) }
    }

    @Test fun saysWhatItShows() {
        val s = DialRenderer(ctx).describe(at(roseburg, 2027, 4, 18, 18, 40), roseburg)
        println(s)
        assertTrue(s, s.startsWith("sunset in 1h 20m.") && s.contains("Waxing gibbous"))
    }
}
