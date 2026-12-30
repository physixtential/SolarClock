package com.guidos.solarclock

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Where the Sun and Moon are. Formulas from Meeus, "Astronomical Algorithms", 2nd edition:
 * chapter 25 for the Sun and the largest terms of chapter 47 for the Moon.
 * SolarMathTest checks them against astropy for 2025 to 2029.
 *
 * All angles in radians unless a name says Deg. Hour angle ha is 0 on the local meridian
 * (solar noon for the Sun), negative before it (east), positive after (west), in [-PI, PI).
 */
object SolarMath {
    const val RAD = PI / 180.0
    const val DAY_MS = 86_400_000.0
    private const val J2000_MS = 946_728_000_000L          // 2000-01-01 12:00 UTC
    private const val EARTH_KM = 6371.0
    private const val AU_KM = 149_597_870.7
    /** Clock time to the even time orbits run on: 69 s in the 2020s, a second or two off by 2035. */
    private const val DELTA_T_DAYS = 69.2 / 86_400.0

    /** lon is the ecliptic longitude, dist is km from the Earth's centre. */
    class Body(val ha: Double, val dec: Double, val ra: Double, val lon: Double, val dist: Double)

    /** lit: fraction of the disc in sunlight. tilt: clockwise turn, from lit on the right, of the disc as it looks in the sky. */
    class MoonFace(val lit: Double, val waxing: Boolean, val tilt: Double)

    fun wrap(a: Double): Double {
        var x = (a + PI) % (2 * PI)
        if (x < 0) x += 2 * PI
        return x - PI
    }

    fun sun(ms: Long, lonDeg: Double): Body {
        val t = centuries(ms)
        val m = RAD * (357.52911 + 35999.05029 * t - 0.0001537 * t * t)
        val e = 0.016708634 - 0.000042037 * t
        val c = RAD * ((1.914602 - 0.004817 * t) * sin(m) + (0.019993 - 0.000101 * t) * sin(2 * m) + 0.000289 * sin(3 * m))
        val r = 1.000001018 * (1 - e * e) / (1 + e * cos(m + c))
        val lon = RAD * (280.46646 + 36000.76983 * t + 0.0003032 * t * t - 0.00569) + c + wobble(t)
        return body(ms, lonDeg, t, lon, 0.0, r * AU_KM)
    }

    fun moon(ms: Long, lonDeg: Double): Body {
        val t = centuries(ms)
        val l = 218.3164477 + 481267.88123421 * t - 0.0015786 * t * t
        val d = RAD * (297.8501921 + 445267.1114034 * t - 0.0018819 * t * t)
        val m = RAD * (357.5291092 + 35999.0502909 * t - 0.0001536 * t * t)
        val mp = RAD * (134.9633964 + 477198.8675055 * t + 0.0087414 * t * t)
        val f = RAD * (93.2720950 + 483202.0175233 * t - 0.0036539 * t * t)
        val e = 1 - 0.002516 * t                            // the Earth's orbit is slowly getting rounder
        var sl = 0.0
        var sr = 0.0
        var sb = 0.0
        for (i in LON_DIST.indices step 6) {
            val a = LON_DIST[i] * d + LON_DIST[i + 1] * m + LON_DIST[i + 2] * mp + LON_DIST[i + 3] * f
            val k = if (LON_DIST[i + 1] == 0) 1.0 else if (abs(LON_DIST[i + 1]) == 1) e else e * e
            sl += k * LON_DIST[i + 4] * sin(a)
            sr += k * LON_DIST[i + 5] * cos(a)
        }
        for (i in LAT.indices step 5) {
            val a = LAT[i] * d + LAT[i + 1] * m + LAT[i + 2] * mp + LAT[i + 3] * f
            sb += (if (LAT[i + 1] == 0) 1.0 else e) * LAT[i + 4] * sin(a)
        }
        // Venus, Jupiter and the Earth's flattening
        val lr = RAD * l
        val a1 = RAD * (119.75 + 131.849 * t)
        sl += 3958 * sin(a1) + 1962 * sin(lr - f) + 318 * sin(RAD * (53.09 + 479264.290 * t))
        sb += -2235 * sin(lr) + 382 * sin(RAD * (313.45 + 481266.484 * t)) + 175 * (sin(a1 - f) + sin(a1 + f)) +
            127 * sin(lr - mp) - 115 * sin(lr + mp)
        return body(ms, lonDeg, t, RAD * (l + sl * 1e-6) + wobble(t), RAD * sb * 1e-6, 385000.56 + sr * 1e-3)
    }

    fun altitude(ha: Double, dec: Double, phi: Double): Double =
        asin((sin(phi) * sin(dec) + cos(phi) * cos(dec) * cos(ha)).coerceIn(-1.0, 1.0))

    /** Altitude from where you stand rather than from the Earth's centre: up to a degree lower for the Moon. No refraction. */
    fun altitudeSeen(b: Body, phi: Double): Double {
        val a = altitude(b.ha, b.dec, phi)
        return atan2(sin(a) - EARTH_KM / b.dist, cos(a))
    }

    /** Azimuth measured from south, positive toward west. Add 180 deg for a compass bearing. */
    fun azimuth(ha: Double, dec: Double, phi: Double): Double =
        atan2(sin(ha), cos(ha) * sin(phi) - tan(dec) * cos(phi))

    /** Hour angle at which a body of declination dec reaches altitude h, or null if it never does. */
    fun hourAngleAt(h: Double, dec: Double, phi: Double): Double? {
        val c = (sin(h) - sin(phi) * sin(dec)) / (cos(phi) * cos(dec))
        return if (abs(c) > 1) null else acos(c)
    }

    fun moonFace(sun: Body, moon: Body, phi: Double): MoonFace {
        val dra = sun.ra - moon.ra
        val x = sin(sun.dec) * sin(moon.dec) + cos(sun.dec) * cos(moon.dec) * cos(dra)      // cos of the angle between them
        val s = sqrt((1 - x * x).coerceAtLeast(0.0))
        val i = atan2(sun.dist * s, moon.dist - sun.dist * x)                               // Sun, Moon, Earth angle
        val limb = atan2(cos(sun.dec) * sin(dra), sin(sun.dec) * cos(moon.dec) - cos(sun.dec) * sin(moon.dec) * cos(dra))
        val zenith = atan2(sin(moon.ha), tan(phi) * cos(moon.dec) - sin(moon.dec) * cos(moon.ha))
        return MoonFace((1 + cos(i)) / 2, wrap(moon.lon - sun.lon) >= 0, wrap(-(limb - zenith) - PI / 2))
    }

    /** Obliquity of the ecliptic, i.e. how far north and south the Sun goes over a year. */
    fun obliquity(ms: Long): Double = obliquityAt(centuries(ms))

    private fun centuries(ms: Long) = ((ms - J2000_MS) / DAY_MS + DELTA_T_DAYS) / 36_525.0
    private fun node(t: Double) = RAD * (125.04 - 1934.136 * t)
    /** Main part of nutation: the 18.6 year wobble of the Earth's axis, as a shift in longitude. */
    private fun wobble(t: Double) = RAD * -0.00478 * sin(node(t))
    private fun obliquityAt(t: Double) = RAD * (23.4392911 - 0.0130042 * t + 0.00256 * cos(node(t)))

    private fun body(ms: Long, lonDeg: Double, t: Double, lon: Double, lat: Double, dist: Double): Body {
        val eps = obliquityAt(t)
        val ra = atan2(sin(lon) * cos(eps) - tan(lat) * sin(eps), cos(lon))
        val dec = asin(sin(lat) * cos(eps) + cos(lat) * sin(eps) * sin(lon))
        val d = (ms - J2000_MS) / DAY_MS
        val sidereal = RAD * ((280.46061837 + 360.98564736629 * d) % 360.0) + wobble(t) * cos(eps)
        return Body(wrap(sidereal + RAD * lonDeg - ra), dec, ra, lon, dist)
    }

    // Multiples of the Moon's elongation, the Sun's anomaly, the Moon's anomaly and its distance from
    // the node, then the size of the longitude (millionths of a degree) and distance (metres) terms.
    private val LON_DIST = intArrayOf(
        0, 0, 1, 0, 6288774, -20905355,   2, 0, -1, 0, 1274027, -3699111,   2, 0, 0, 0, 658314, -2955968,
        0, 0, 2, 0, 213618, -569925,      0, 1, 0, 0, -185116, 48888,       0, 0, 0, 2, -114332, -3149,
        2, 0, -2, 0, 58793, 246158,       2, -1, -1, 0, 57066, -152138,     2, 0, 1, 0, 53322, -170733,
        2, -1, 0, 0, 45758, -204586,      0, 1, -1, 0, -40923, -129620,     1, 0, 0, 0, -34720, 108743,
        0, 1, 1, 0, -30383, 104755,       2, 0, 0, -2, 15327, 10321,        0, 0, 1, 2, -12528, 0,
        0, 0, 1, -2, 10980, 79661,        4, 0, -1, 0, 10675, -34782,       0, 0, 3, 0, 10034, -23210,
        4, 0, -2, 0, 8548, -21636,        2, 1, -1, 0, -7888, 24208,        2, 1, 0, 0, -6766, 30824,
        1, 0, -1, 0, -5163, -8379,        1, 1, 0, 0, 4987, -16675,         2, -1, 1, 0, 4036, -12831,
        2, 0, 2, 0, 3994, -10445,         4, 0, 0, 0, 3861, -11650,         2, 0, -3, 0, 3665, 14403,
        0, 1, -2, 0, -2689, -7003,        2, 0, -1, 2, -2602, 0,            2, -1, -2, 0, 2390, 10056,
        1, 0, 1, 0, -2348, 6322,          2, -2, 0, 0, 2236, -9884
    )

    // The same four multiples, then the size of the latitude term.
    private val LAT = intArrayOf(
        0, 0, 0, 1, 5128122,   0, 0, 1, 1, 280602,    0, 0, 1, -1, 277693,   2, 0, 0, -1, 173237,
        2, 0, -1, 1, 55413,    2, 0, -1, -1, 46271,   2, 0, 0, 1, 32573,     0, 0, 2, 1, 17198,
        2, 0, 1, -1, 9266,     0, 0, 2, -1, 8822,     2, -1, 0, -1, 8216,    2, 0, -2, -1, 4324,
        2, 0, 1, 1, 4200,      2, 1, 0, -1, -3359,    2, -1, -1, 1, 2463,    2, -1, 0, 1, 2211,
        2, -1, -1, -1, 2065,   0, 1, -1, -1, -1870,   4, 0, -1, -1, 1828,    0, 1, 0, 1, -1794,
        0, 0, 0, 3, -1749,     0, 1, -1, 1, -1565,    1, 0, 0, 1, -1491,     0, 1, 1, 1, -1475,
        0, 1, 1, -1, -1410,    0, 1, 0, -1, -1344,    1, 0, 0, -1, -1335
    )
}
