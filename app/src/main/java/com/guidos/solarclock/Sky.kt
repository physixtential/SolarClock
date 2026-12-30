package com.guidos.solarclock

import android.content.Context
import android.graphics.Color
import android.text.format.DateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Sky color by the Sun's height: night, the three twilights, golden hour, day. */
object SkyColors {
    private val stops = arrayOf(
        floatArrayOf(-90f, 5f, 7f, 16f),
        floatArrayOf(-18f, 9f, 13f, 32f),
        floatArrayOf(-12f, 22f, 26f, 68f),
        floatArrayOf(-6f, 66f, 48f, 118f),
        floatArrayOf(-2f, 178f, 84f, 96f),
        floatArrayOf(0f, 240f, 140f, 78f),
        floatArrayOf(4f, 250f, 188f, 110f),
        floatArrayOf(12f, 160f, 200f, 236f),
        floatArrayOf(35f, 104f, 170f, 246f),
        floatArrayOf(90f, 84f, 150f, 246f)
    )

    fun at(altDeg: Double, alpha: Float = 1f): Int {
        val i = (1 until stops.size - 1).firstOrNull { altDeg <= stops[it][0] } ?: (stops.size - 1)
        val p = stops[i - 1]
        val q = stops[i]
        val t = ((altDeg - p[0]) / (q[0] - p[0])).toFloat().coerceIn(0f, 1f)
        fun mix(k: Int) = (p[k] + (q[k] - p[k]) * t).roundToInt()
        return Color.argb((alpha * 255).roundToInt(), mix(1), mix(2), mix(3))
    }
}

/** Words and times, the same wherever they are shown. */
object SkyText {
    fun zone(s: DialSettings): TimeZone = if (s.zone.isEmpty()) TimeZone.getDefault() else TimeZone.getTimeZone(s.zone)

    /** Clock time in the phone's 12 or 24 hour style, at the place's own time. */
    fun time(ctx: Context, ms: Long?, s: DialSettings): String {
        if (ms == null) return "none"
        // Rounded like a printed table: 7:42:40 is 7:43.
        return DateFormat.getTimeFormat(ctx).apply { timeZone = zone(s) }.format(Date((ms / 60_000.0).roundToLong() * 60_000L))
    }

    /** "2h 05m" */
    fun length(ms: Long): String {
        val m = (ms / 60_000.0).roundToInt()
        return String.format(Locale.US, "%dh %02dm", m / 60, m % 60)
    }

    /** "45 min" or "2h 05m", never less than a minute. */
    fun wait(ms: Long): String {
        val m = (ms / 60_000.0).roundToInt().coerceAtLeast(1)
        return if (m < 60) "$m min" else length(m * 60_000L)
    }

    /** "sunset in 45 min"; near the poles, that the Sun won't rise or set today. */
    fun next(t: Long, today: SolarDay, tomorrow: SolarDay): String {
        val rise = listOf(today.rise, tomorrow.rise).firstOrNull { it != null && it > t }
        val set = listOf(today.set, tomorrow.set).firstOrNull { it != null && it > t }
        return when {
            rise == null && set == null -> if (today.noonAlt > SunLevel.HORIZON.deg) "the sun stays up today" else "the sun stays down today"
            rise == null || (set != null && set < rise) -> "sunset in ${wait(set!! - t)}"
            else -> "sunrise in ${wait(rise - t)}"
        }
    }

    /** "2m 10s longer than the day before" */
    fun change(day: SolarDay, before: SolarDay): String {
        val s = ((day.daylight - before.daylight) / 1000.0).roundToInt()
        if (abs(s) < 5) return "same length as the day before"
        val size = if (abs(s) >= 60) "${abs(s) / 60}m ${"%02d".format(Locale.US, abs(s) % 60)}s" else "${abs(s)}s"
        return "$size ${if (s > 0) "longer" else "shorter"} than the day before"
    }
}

/** Keeps the last answers, so a redraw every minute doesn't search the sky again. */
class SkyCache {
    private var today: SolarDay? = null
    private var tomorrow: SolarDay? = null
    private var moonFrom = 0L
    private var moonUntil = 0L
    private var moonLat = 0.0
    private var moonLon = 0.0
    private var moon: Pair<Long?, Long?> = null to null

    fun today(t: Long, s: DialSettings): SolarDay {
        today?.let { if (it.lat == s.lat && it.lon == s.lon && t >= it.start && t < it.end) return it }
        tomorrow = null
        return SkyEvents.day(t, s.lat, s.lon).also { today = it }
    }

    fun tomorrow(t: Long, s: DialSettings): SolarDay {
        val d = today(t, s)
        return tomorrow ?: SkyEvents.day(d.noon + SolarMath.DAY_MS.toLong(), s.lat, s.lon).also { tomorrow = it }
    }

    /** Next moonrise and moonset. */
    fun moon(t: Long, s: DialSettings): Pair<Long?, Long?> {
        if (t < moonFrom || t >= moonUntil || s.lat != moonLat || s.lon != moonLon) {
            moon = SkyEvents.moonNext(t, s.lat, s.lon)
            moonFrom = t
            moonUntil = listOfNotNull(moon.first, moon.second).minOrNull() ?: (t + 6 * 3_600_000L)
            moonLat = s.lat
            moonLon = s.lon
        }
        return moon
    }
}
