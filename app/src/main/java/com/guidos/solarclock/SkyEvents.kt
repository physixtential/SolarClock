package com.guidos.solarclock

import com.guidos.solarclock.SolarMath.DAY_MS
import com.guidos.solarclock.SolarMath.RAD
import kotlin.math.PI
import kotlin.math.asin

/** Heights of the Sun's centre, in degrees, that mark parts of the day. */
enum class SunLevel(val deg: Double) {
    /** Top edge on the horizon, with the usual 34' of bending by the air. */
    HORIZON(-0.8333),
    /** Golden hour runs between these two: low warm light, then the glow just after sunset. */
    GOLDEN_HIGH(6.0),
    GOLDEN_LOW(-4.0),
    CIVIL(-6.0),
    NAUTICAL(-12.0),
    ASTRO(-18.0)
}

/** One day at one place, from solar midnight to solar midnight. */
class SolarDay(
    val lat: Double, val lon: Double,
    val start: Long, val noon: Long, val end: Long,
    /** Height of the Sun at solar noon and at its lowest, degrees. */
    val noonAlt: Double, val lowAlt: Double,
    private val ups: Array<Long?>, private val downs: Array<Long?>
) {
    /** When the Sun climbs past a level before noon; null if it doesn't. */
    fun up(l: SunLevel): Long? = ups[l.ordinal]
    /** When the Sun sinks past a level after noon; null if it doesn't. */
    fun down(l: SunLevel): Long? = downs[l.ordinal]
    val rise get() = up(SunLevel.HORIZON)
    val set get() = down(SunLevel.HORIZON)
    /** Milliseconds between sunrise and sunset, 0 or the whole day near the poles. */
    val daylight: Long
        get() {
            val r = rise
            val s = set
            if (r == null && s == null) return if (noonAlt > SunLevel.HORIZON.deg) end - start else 0L
            return (s ?: end) - (r ?: start)
        }
}

/** A named moment: a moon phase, an equinox or a solstice. */
class Moment(val name: String, val ms: Long)

/** When things happen in the sky. Everything here is found by searching SolarMath's positions. */
object SkyEvents {
    private const val STEP = 15 * 60_000L
    /** Bending of light at the horizon, 34'; the Moon's own radius is added per day because its distance varies. */
    private const val REFRACTION_DEG = 34.0 / 60.0
    private const val MOON_KM = 1737.4

    /** The day around the solar noon nearest to ms. */
    fun day(ms: Long, lat: Double, lon: Double): SolarDay {
        val phi = lat * RAD
        fun sunAlt(t: Long) = SolarMath.altitudeSeen(SolarMath.sun(t, lon), phi) / RAD
        val noon = transit(ms - (SolarMath.sun(ms, lon).ha / (2 * PI) * DAY_MS).toLong(), 0.0, lon)
        val start = transit(noon - (DAY_MS / 2).toLong(), -PI, lon)
        val end = transit(noon + (DAY_MS / 2).toLong(), PI, lon)

        // Near the poles the lowest point is not quite at solar midnight, hence the half hour either side.
        val from = start - 30 * 60_000L
        val ts = LongArray(((end - from) / STEP + 3).toInt()) { from + it * STEP }
        val alts = DoubleArray(ts.size) { sunAlt(ts[it]) }
        val ups = arrayOfNulls<Long>(SunLevel.entries.size)
        val downs = arrayOfNulls<Long>(SunLevel.entries.size)
        val noonAlt = sunAlt(noon)
        for (l in SunLevel.entries) {
            if (noonAlt < l.deg) continue
            crossings(ts, alts, l.deg, ::sunAlt) { t, rising ->
                if (rising && t <= noon) ups[l.ordinal] = t
                if (!rising && t >= noon && downs[l.ordinal] == null) downs[l.ordinal] = t
            }
        }
        return SolarDay(lat, lon, start, noon, end, noonAlt, minOf(sunAlt(start), sunAlt(end)), ups, downs)
    }

    /** Next moonrise and moonset after ms. Null when there is none within 30 hours, which happens near the poles. */
    fun moonNext(ms: Long, lat: Double, lon: Double): Pair<Long?, Long?> {
        val phi = lat * RAD
        fun height(t: Long): Double {
            val m = SolarMath.moon(t, lon)
            return SolarMath.altitudeSeen(m, phi) / RAD + REFRACTION_DEG + asin(MOON_KM / m.dist) / RAD
        }
        val ts = LongArray(121) { ms + it * STEP }
        var rise: Long? = null
        var set: Long? = null
        crossings(ts, DoubleArray(ts.size) { height(ts[it]) }, 0.0, ::height) { t, rising ->
            if (rising) { if (rise == null) rise = t } else if (set == null) set = t
        }
        return rise to set
    }

    fun moonUp(m: SolarMath.Body, lat: Double): Boolean =
        SolarMath.altitudeSeen(m, lat * RAD) / RAD + REFRACTION_DEG + asin(MOON_KM / m.dist) / RAD > 0

    private val PHASES = arrayOf("New moon", "First quarter", "Full moon", "Last quarter")
    private val SEASONS = arrayOf("March equinox", "June solstice", "September equinox", "December solstice")

    /** The next `count` new, quarter and full moons. */
    fun phases(ms: Long, count: Int): List<Moment> {
        val out = ArrayList<Moment>()
        var t = ms
        while (out.size < count) {
            val (q, at) = nextQuarter(t, 29.530589) { SolarMath.moon(it, 0.0).lon - SolarMath.sun(it, 0.0).lon }
            out.add(Moment(PHASES[q], at))
            t = at + 3 * 86_400_000L
        }
        return out
    }

    /** The next equinox or solstice. */
    fun season(ms: Long): Moment {
        val (q, at) = nextQuarter(ms, 365.2422) { SolarMath.sun(it, 0.0).lon }
        return Moment(SEASONS[q], at)
    }

    /** Name for how the Moon looks at the moment ms. */
    fun phaseName(ms: Long): String {
        val e = turn(SolarMath.moon(ms, 0.0).lon - SolarMath.sun(ms, 0.0).lon) * 360
        // A named phase lasts about a day either side of the exact moment.
        for (q in 0..4) if (kotlin.math.abs(e - q * 90) < 6.1) return PHASES[q % 4]
        return when {
            e < 90 -> "Waxing crescent"
            e < 180 -> "Waxing gibbous"
            e < 270 -> "Waning gibbous"
            else -> "Waning crescent"
        }
    }

    private fun turn(a: Double): Double {
        val x = a / (2 * PI) % 1.0
        return if (x < 0) x + 1 else x
    }

    /** Next time an angle that goes round once in `period` days reaches a quarter turn, and which one. */
    private fun nextQuarter(ms: Long, period: Double, angle: (Long) -> Double): Pair<Int, Long> {
        val now = turn(angle(ms))
        val q = (now * 4).toInt() + 1
        var t = ms + ((q / 4.0 - now) * period * DAY_MS).toLong()
        repeat(8) {
            // Signed gap to the target, so an overshoot steps back
            val gap = SolarMath.wrap(q * PI / 2 - angle(t)) / (2 * PI)
            t += (gap * period * DAY_MS).toLong()
        }
        return q % 4 to t
    }

    /** Refines a guess for when the Sun crosses the meridian (ha = 0) or its opposite (PI or -PI). */
    private fun transit(guess: Long, ha: Double, lon: Double): Long {
        var t = guess
        repeat(3) { t -= (SolarMath.wrap(SolarMath.sun(t, lon).ha - ha) / (2 * PI) * DAY_MS).toLong() }
        return t
    }

    private inline fun crossings(
        ts: LongArray, ys: DoubleArray, level: Double, f: (Long) -> Double, found: (Long, Boolean) -> Unit
    ) {
        for (i in 1 until ts.size) {
            val rising = ys[i - 1] < level
            if ((ys[i] < level) == rising) continue
            var lo = ts[i - 1]
            var hi = ts[i]
            while (hi - lo > 200) {
                val mid = (lo + hi) / 2
                if ((f(mid) < level) == rising) lo = mid else hi = mid
            }
            found((lo + hi) / 2, rising)
        }
    }
}
