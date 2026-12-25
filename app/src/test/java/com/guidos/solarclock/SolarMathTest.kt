package com.guidos.solarclock

import com.guidos.solarclock.SolarMath.RAD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos

/** Positions and times against astropy. The reference files come from tools/make_fixtures.py. */
class SolarMathTest {
    private fun rows(name: String): List<Map<String, String>> {
        val lines = javaClass.getResource("/$name")!!.readText().trim().lines()
        val head = lines[0].split(",")
        return lines.drop(1).map { head.zip(it.split(",")).toMap() }
    }

    private fun Map<String, String>.d(k: String) = getValue(k).toDouble()
    private fun Map<String, String>.ms(k: String) = getValue(k).toLong()

    private class Worst(val unit: String) {
        var max = 0.0
        var sum = 0.0
        var n = 0
        fun add(e: Double) { max = maxOf(max, abs(e)); sum += abs(e); n++ }
        override fun toString() = "mean %.4f, worst %.4f %s (%d)".format(sum / n, max, unit, n)
    }

    @Test fun positions() {
        val sunAlt = Worst("deg")
        val sunAz = Worst("deg")
        val moonAlt = Worst("deg")
        val moonAz = Worst("deg")
        val moonDec = Worst("deg")
        val lit = Worst("of the disc")
        for (r in rows("positions.csv")) {
            val t = r.ms("ms")
            val lon = r.d("lon")
            val phi = r.d("lat") * RAD
            val s = SolarMath.sun(t, lon)
            val m = SolarMath.moon(t, lon)
            fun bearing(b: SolarMath.Body) = SolarMath.azimuth(b.ha, b.dec, phi) / RAD + 180
            // Azimuth error shrinks to nothing overhead, so weigh it by the width of the circle at that height.
            fun azGap(got: Double, want: Double, alt: Double) = SolarMath.wrap((got - want) * RAD) / RAD * cos(alt * RAD)
            sunAlt.add(SolarMath.altitudeSeen(s, phi) / RAD - r.d("sun_alt"))
            sunAz.add(azGap(bearing(s), r.d("sun_az"), r.d("sun_alt")))
            moonAlt.add(SolarMath.altitudeSeen(m, phi) / RAD - r.d("moon_alt"))
            moonAz.add(azGap(bearing(m), r.d("moon_az"), r.d("moon_alt")))
            moonDec.add(m.dec / RAD - r.d("moon_dec"))
            lit.add(SolarMath.moonFace(s, m, phi).lit - r.d("moon_lit"))
        }
        println("Sun altitude $sunAlt\nSun azimuth $sunAz\nMoon altitude $moonAlt\nMoon azimuth $moonAz\nMoon declination $moonDec\nMoon lit $lit")
        assertTrue(sunAlt.toString(), sunAlt.max < 0.01)
        assertTrue(sunAz.toString(), sunAz.max < 0.01)
        assertTrue(moonAlt.toString(), moonAlt.max < 0.03)
        assertTrue(moonAz.toString(), moonAz.max < 0.03)
        assertTrue(moonDec.toString(), moonDec.max < 0.03)
        assertTrue(lit.toString(), lit.max < 0.001)
    }

    @Test fun sunEvents() {
        val names = mapOf(
            "rise_set" to SunLevel.HORIZON, "golden_high" to SunLevel.GOLDEN_HIGH, "golden_low" to SunLevel.GOLDEN_LOW,
            "civil" to SunLevel.CIVIL, "nautical" to SunLevel.NAUTICAL, "astro" to SunLevel.ASTRO
        )
        val worst = HashMap<String, Worst>()
        val seen = HashSet<Triple<String, String, SunLevel>>()
        for (r in rows("events.csv")) {
            val level = names[r["event"]] ?: continue
            val mid = (r.ms("from_ms") + r.ms("to_ms")) / 2
            val day = SkyEvents.day(mid, r.d("lat"), r.d("lon"))
            val want = r.ms("ms")
            // The fixtures' day edges are only roughly solar midnight, so an event may belong to the next day over.
            if (want < day.start || want > day.end) continue
            val got = if (r["direction"] == "1") day.up(level) else day.down(level)
            assertNotNull("$r", got)
            worst.getOrPut(if (r.d("lat") > 60) "Tromso" else "elsewhere") { Worst("s") }.add((got!! - want) / 1000.0)
            seen.add(Triple(r.getValue("place"), r.getValue("from_ms"), level))
        }
        println("Sun events $worst")
        assertTrue("$worst", worst.getValue("elsewhere").max < 3)
        assertTrue("$worst", worst.getValue("Tromso").max < 20)

        // And nothing is reported that astropy doesn't have.
        for (key in rows("events.csv").map { it.getValue("place") to it.getValue("from_ms") }.distinct()) {
            val r = rows("events.csv").first { it["place"] == key.first && it["from_ms"] == key.second }
            val day = SkyEvents.day((r.ms("from_ms") + r.ms("to_ms")) / 2, r.d("lat"), r.d("lon"))
            for (l in SunLevel.entries) if (Triple(key.first, key.second, l) !in seen) {
                assertNull("$key $l", day.up(l))
                assertNull("$key $l", day.down(l))
            }
        }
    }

    @Test fun moonEvents() {
        val worst = Worst("s")
        for (r in rows("events.csv")) {
            if (r["event"] != "moon") continue
            val (rise, set) = SkyEvents.moonNext(r.ms("ms") - 3_600_000L, r.d("lat"), r.d("lon"))
            val got = if (r["direction"] == "1") rise else set
            assertNotNull("$r", got)
            worst.add((got!! - r.ms("ms")) / 1000.0)
        }
        println("Moonrise and moonset $worst")
        assertTrue(worst.toString(), worst.max < 20)
    }

    @Test fun phasesAndSeasons() {
        val moons = Worst("s")
        val seasons = Worst("s")
        val names = mapOf("new" to "New moon", "first" to "First quarter", "full" to "Full moon", "last" to "Last quarter",
            "march" to "March equinox", "june" to "June solstice", "september" to "September equinox", "december" to "December solstice")
        for (r in rows("phases.csv")) {
            val want = names.getValue(r.getValue("what"))
            val before = r.ms("ms") - 86_400_000L
            val got = if (want.contains("moon") || want.contains("quarter")) SkyEvents.phases(before, 1)[0] else SkyEvents.season(before)
            assertEquals(want, got.name)
            (if (got.name.contains("moon") || got.name.contains("quarter")) moons else seasons).add((got.ms - r.ms("ms")) / 1000.0)
        }
        println("Moon phases $moons\nEquinoxes and solstices $seasons")
        assertTrue(moons.toString(), moons.max < 120)
        assertTrue(seasons.toString(), seasons.max < 900)
    }

    @Test fun phaseNames() {
        val full = SkyEvents.phases(1767225600000L, 4)
        for (m in full) assertEquals(m.name, SkyEvents.phaseName(m.ms))
        val new = SkyEvents.phases(1767225600000L, 8).first { it.name == "New moon" }.ms
        val day = 86_400_000L
        assertEquals("Waxing crescent", SkyEvents.phaseName(new + 3 * day))
        assertEquals("Waxing gibbous", SkyEvents.phaseName(new + 11 * day))
        assertEquals("Waning gibbous", SkyEvents.phaseName(new + 18 * day))
        assertEquals("Waning crescent", SkyEvents.phaseName(new + 26 * day))
    }

    /** Every minute of a day belongs to a day that contains it, at any longitude and at both poles. */
    @Test fun everyMomentHasItsDay() {
        for ((lat, lon) in listOf(43.2 to -123.3, 0.0 to 179.9, -89.9 to 0.0, 89.9 to -180.0, 69.6 to 18.9)) {
            var t = 1_766_620_800_000L
            repeat(100) {
                val d = SkyEvents.day(t, lat, lon)
                assertTrue("$lat $lon $t", t >= d.start - 1000 && t <= d.end + 1000)
                assertTrue(d.end - d.start in 86_300_000L..86_500_000L)
                assertTrue(d.daylight in 0L..(d.end - d.start))
                t += 4 * 86_400_000L + 3_333_333L
            }
        }
    }

    @Test fun midnightSunAndPolarNight() {
        val june = SkyEvents.day(1_782_043_200_000L, 69.6492, 18.9553)     // 2026-06-21 12:00 UTC
        assertNull(june.rise)
        assertEquals(june.end - june.start, june.daylight)
        val december = SkyEvents.day(1_797_854_400_000L, 69.6492, 18.9553) // 2026-12-21 12:00 UTC
        assertNull(december.set)
        assertEquals(0L, december.daylight)
        assertNotNull(december.up(SunLevel.CIVIL))
    }
}
