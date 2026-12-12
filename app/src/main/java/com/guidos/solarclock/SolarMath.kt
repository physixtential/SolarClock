package com.guidos.solarclock

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * Low precision sun and moon positions (SunCalc / Meeus style).
 * Sun: about 1 arcminute, rise/set within about a minute. Moon: a fraction of a degree.
 * All angles in radians. Hour angle ha is 0 at the local meridian (solar noon for the sun),
 * negative before transit (east), positive after (west), wrapped to [-PI, PI).
 */
object SolarMath {
    const val RAD = PI / 180.0
    private const val OBL = RAD * 23.4397
    const val DAY_MS = 86_400_000.0

    data class Body(val ha: Double, val dec: Double, val ra: Double)
    data class Moon(val ha: Double, val dec: Double, val fraction: Double, val phase: Double)
    data class DayEvents(val noon: Long, val rise: Long?, val set: Long?)
    private data class Equatorial(val ra: Double, val dec: Double, val dist: Double = 0.0)

    private fun toDays(ms: Long): Double = ms / DAY_MS - 0.5 + 2440588.0 - 2451545.0

    private fun sunCoords(d: Double): Equatorial {
        val m = RAD * (357.5291 + 0.98560028 * d)
        val c = RAD * (1.9148 * sin(m) + 0.02 * sin(2 * m) + 0.0003 * sin(3 * m))
        val l = m + c + RAD * 102.9372 + PI
        return Equatorial(atan2(sin(l) * cos(OBL), cos(l)), asin(sin(OBL) * sin(l)))
    }

    private fun moonCoords(d: Double): Equatorial {
        val l0 = RAD * (218.316 + 13.176396 * d)
        val m = RAD * (134.963 + 13.064993 * d)
        val f = RAD * (93.272 + 13.229350 * d)
        val l = l0 + RAD * 6.289 * sin(m)
        val b = RAD * 5.128 * sin(f)
        val ra = atan2(sin(l) * cos(OBL) - tan(b) * sin(OBL), cos(l))
        val dec = asin(sin(b) * cos(OBL) + cos(b) * sin(OBL) * sin(l))
        return Equatorial(ra, dec, 385001.0 - 20905.0 * cos(m))
    }

    private fun sidereal(d: Double, lonDeg: Double): Double = RAD * (280.16 + 360.9856235 * d) + RAD * lonDeg

    fun wrap(a: Double): Double {
        var x = (a + PI) % (2 * PI)
        if (x < 0) x += 2 * PI
        return x - PI
    }

    fun altitude(ha: Double, dec: Double, phi: Double): Double =
        asin(sin(phi) * sin(dec) + cos(phi) * cos(dec) * cos(ha))

    /** Azimuth measured from south, positive toward west. Add 180 deg for compass bearing. */
    fun azimuth(ha: Double, dec: Double, phi: Double): Double =
        atan2(sin(ha), cos(ha) * sin(phi) - tan(dec) * cos(phi))

    fun sun(ms: Long, lonDeg: Double): Body {
        val d = toDays(ms)
        val s = sunCoords(d)
        return Body(wrap(sidereal(d, lonDeg) - s.ra), s.dec, s.ra)
    }

    fun moon(ms: Long, lonDeg: Double): Moon {
        val d = toDays(ms)
        val s = sunCoords(d)
        val m = moonCoords(d)
        val sunDist = 149598000.0
        val phi = acos(sin(s.dec) * sin(m.dec) + cos(s.dec) * cos(m.dec) * cos(s.ra - m.ra))
        val inc = atan2(sunDist * sin(phi), m.dist - sunDist * cos(phi))
        val angle = atan2(
            cos(s.dec) * sin(s.ra - m.ra),
            sin(s.dec) * cos(m.dec) - cos(s.dec) * sin(m.dec) * cos(s.ra - m.ra)
        )
        val fraction = (1 + cos(inc)) / 2
        val phase = 0.5 + 0.5 * inc * (if (angle < 0) -1.0 else 1.0) / PI
        return Moon(wrap(sidereal(d, lonDeg) - m.ra), m.dec, fraction, phase)
    }

    /** Hour angle at which a body of declination dec reaches altitude h, or null if it never does. */
    fun hourAngleAt(h: Double, dec: Double, phi: Double): Double? {
        val c = (sin(h) - sin(phi) * sin(dec)) / (cos(phi) * cos(dec))
        return if (abs(c) > 1) null else acos(c)
    }

    /** Solar noon nearest to ms, and the sunrise / sunset around it (null during polar day or night). */
    fun dayEvents(ms: Long, latDeg: Double, lonDeg: Double): DayEvents {
        var noonD = ms - sun(ms, lonDeg).ha / (2 * PI) * DAY_MS
        noonD -= sun(noonD.toLong(), lonDeg).ha / (2 * PI) * DAY_MS
        val noon = noonD
        val phi = latDeg * RAD
        val h0 = -0.833 * RAD
        fun event(sign: Int): Long? {
            var ha = hourAngleAt(h0, sun(noon.toLong(), lonDeg).dec, phi) ?: return null
            val first = noon + sign * ha / (2 * PI) * DAY_MS
            ha = hourAngleAt(h0, sun(first.toLong(), lonDeg).dec, phi) ?: return null
            return (noon + sign * ha / (2 * PI) * DAY_MS).toLong()
        }
        return DayEvents(noon.toLong(), event(-1), event(1))
    }
}
