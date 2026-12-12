package com.guidos.solarclock

import android.content.Context
import android.content.SharedPreferences

data class DialSettings(
    val name: String,
    val lat: Double,
    val lon: Double,
    val showClock: Boolean,
    val showFooter: Boolean,
    val dialSize: Float,
    val dialY: Float
)

object Prefs {
    private const val FILE = "solar_clock"
    const val K_NAME = "name"
    const val K_LAT = "lat"
    const val K_LON = "lon"
    const val K_CLOCK = "show_clock"
    const val K_FOOTER = "show_footer"
    const val K_SIZE = "dial_size"
    const val K_Y = "dial_y"
    const val K_WIDGET_FAST = "widget_every_minute"

    const val DEF_NAME = "Roseburg, OR"
    const val DEF_LAT = 43.2165
    const val DEF_LON = -123.3417
    const val DEF_CLOCK = false   // the lock screen already shows its own clock
    const val DEF_FOOTER = true
    const val DEF_SIZE = 0.86f    // dial diameter as a fraction of screen width
    const val DEF_Y = 0.56f       // dial center as a fraction of screen height
    const val DEF_WIDGET_FAST = true  // widget refresh every minute when possible

    fun get(ctx: Context): SharedPreferences = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(ctx: Context): DialSettings {
        val p = get(ctx)
        return DialSettings(
            name = p.getString(K_NAME, DEF_NAME) ?: DEF_NAME,
            lat = p.getFloat(K_LAT, DEF_LAT.toFloat()).toDouble(),
            lon = p.getFloat(K_LON, DEF_LON.toFloat()).toDouble(),
            showClock = p.getBoolean(K_CLOCK, DEF_CLOCK),
            showFooter = p.getBoolean(K_FOOTER, DEF_FOOTER),
            dialSize = p.getFloat(K_SIZE, DEF_SIZE),
            dialY = p.getFloat(K_Y, DEF_Y)
        )
    }
}
