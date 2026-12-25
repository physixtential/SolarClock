package com.guidos.solarclock

import android.content.Context
import android.text.format.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** The day's times in words, for the app screen. */
object DayTable {
    fun rows(ctx: Context, t: Long, s: DialSettings): List<Pair<String, String>> {
        val day = SkyEvents.day(t, s.lat, s.lon)
        val dayMs = SolarMath.DAY_MS.toLong()
        val before = SkyEvents.day(day.noon - dayMs, s.lat, s.lon)
        val after = SkyEvents.day(day.noon + dayMs, s.lat, s.lon)
        val date = DateFormat.getMediumDateFormat(ctx).apply { timeZone = SkyText.zone(s) }
        fun at(ms: Long?) = SkyText.time(ctx, ms, s)
        fun span(from: Long?, to: Long?, none: String) = when {
            from == null && to == null -> none
            from == null -> "until ${at(to)}"
            to == null -> "from ${at(from)}"
            else -> "${at(from)} to ${at(to)}"
        }

        val out = ArrayList<Pair<String, String>>()
        val stays = if (day.noonAlt > SunLevel.HORIZON.deg) "up all day" else "down all day"
        out += "Sun up" to span(day.rise, day.set, stays)
        out += "Daylight" to "${SkyText.length(day.daylight)}, ${SkyText.change(day, before)}"
        out += "Sun highest" to "${at(day.noon)}, ${day.noonAlt.roundToInt()}° up"
        if (day.noonAlt > SunLevel.GOLDEN_LOW.deg) {
            // Where the Sun never gets above 6 degrees, golden hour runs through the middle of the day.
            val whole = day.noonAlt < SunLevel.GOLDEN_HIGH.deg
            if (whole) out += "Golden hour" to span(day.up(SunLevel.GOLDEN_LOW), day.down(SunLevel.GOLDEN_LOW), "all day")
            else {
                out += "Morning golden hour" to span(day.up(SunLevel.GOLDEN_LOW), day.up(SunLevel.GOLDEN_HIGH), "none")
                out += "Evening golden hour" to span(day.down(SunLevel.GOLDEN_HIGH), day.down(SunLevel.GOLDEN_LOW), "none")
            }
        }
        out += "First and last light" to span(day.up(SunLevel.CIVIL), day.down(SunLevel.CIVIL), if (day.noonAlt > SunLevel.CIVIL.deg) "light all night" else "none")
        out += "Dark sky tonight" to when {
            day.down(SunLevel.ASTRO) != null && after.up(SunLevel.ASTRO) != null -> span(day.down(SunLevel.ASTRO), after.up(SunLevel.ASTRO), "")
            day.noonAlt < SunLevel.ASTRO.deg -> "all day"
            else -> "never fully dark"
        }
        val sun = SolarMath.sun(t, s.lon)
        val moon = SolarMath.moon(t, s.lon)
        val lit = (SolarMath.moonFace(sun, moon, s.lat * SolarMath.RAD).lit * 100).roundToInt()
        out += "Moon" to "${SkyEvents.phaseName(t).lowercase(Locale.US)}, $lit% lit"
        val (rise, set) = SkyEvents.moonNext(day.noon, s.lat, s.lon)
        out += "Moonrise and set" to when {
            rise == null && set == null -> if (SkyEvents.moonUp(moon, s.lat)) "stays up" else "stays down"
            set == null || (rise != null && rise < set) -> "rises ${at(rise)}" + if (set == null) "" else ", sets ${at(set)}"
            else -> "sets ${at(set)}" + if (rise == null) "" else ", rises ${at(rise)}"
        }
        val next = SkyEvents.phases(t, 4)
        out += "Next full moon" to date.format(Date(next.first { it.name == "Full moon" }.ms))
        out += "Next new moon" to date.format(Date(next.first { it.name == "New moon" }.ms))
        val season = SkyEvents.season(t)
        out += "Next ${season.name.substringAfter(" ")}" to "${date.format(Date(season.ms))} (${season.name.substringBefore(" ")})"
        return out
    }
}
