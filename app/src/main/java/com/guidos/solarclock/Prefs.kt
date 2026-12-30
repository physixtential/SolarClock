package com.guidos.solarclock

import android.content.Context
import android.content.SharedPreferences

data class DialSettings(
    val name: String,
    val lat: Double,
    val lon: Double,
    val showFooter: Boolean,
    val dialSize: Float,
    val dialY: Float,
    /** Time zone id for the clock hours, or empty for the phone's own. */
    val zone: String = "",
    val showNext: Boolean = true,
    val showDiff: Boolean = true,
    val showNumbers: Boolean = true,
    val showRange: Boolean = true,
    val showMoonRow: Boolean = false
)

object Prefs {
    private const val FILE = "solar_clock"
    const val K_NAME = "name"
    const val K_LAT = "lat"
    const val K_LON = "lon"
    const val K_FOOTER = "show_footer"
    const val K_SIZE = "dial_size"
    const val K_Y = "dial_y"
    const val K_WIDGET_FAST = "widget_every_minute"
    const val K_ZONE = "zone"
    const val K_NEXT = "show_next"
    const val K_DIFF = "show_clock_gap"
    const val K_NUMBERS = "show_numbers"
    const val K_RANGE = "show_year_range"
    const val K_MOON_ROW = "show_moon_row"
    const val K_REMIND_SUNSET = "remind_sunset"
    const val K_REMIND_LEAD = "remind_lead_min"
    const val K_REMIND_FULL = "remind_full_moon"

    const val DEF_NAME = "Roseburg, OR"
    const val DEF_LAT = 43.2165
    const val DEF_LON = -123.3417
    const val DEF_FOOTER = true
    const val DEF_SIZE = 0.86f    // dial diameter as a fraction of screen width
    const val DEF_Y = 0.56f       // dial center as a fraction of screen height
    const val DEF_WIDGET_FAST = true  // widget refresh every minute when possible
    const val DEF_REMIND_LEAD = 45    // minutes before sunset

    fun get(ctx: Context): SharedPreferences = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(ctx: Context): DialSettings {
        val p = get(ctx)
        return DialSettings(
            name = p.getString(K_NAME, DEF_NAME) ?: DEF_NAME,
            lat = p.getFloat(K_LAT, DEF_LAT.toFloat()).toDouble(),
            lon = p.getFloat(K_LON, DEF_LON.toFloat()).toDouble(),
            showFooter = p.getBoolean(K_FOOTER, DEF_FOOTER),
            dialSize = p.getFloat(K_SIZE, DEF_SIZE),
            dialY = p.getFloat(K_Y, DEF_Y),
            zone = p.getString(K_ZONE, "") ?: "",
            showNext = p.getBoolean(K_NEXT, true),
            showDiff = p.getBoolean(K_DIFF, true),
            showNumbers = p.getBoolean(K_NUMBERS, true),
            showRange = p.getBoolean(K_RANGE, true),
            showMoonRow = p.getBoolean(K_MOON_ROW, false)
        )
    }
}
