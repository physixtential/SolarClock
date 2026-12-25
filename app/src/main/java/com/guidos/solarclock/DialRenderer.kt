package com.guidos.solarclock

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import java.util.Calendar
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Draws the solar dial, and the day as a strip. Used by the wallpaper, the widgets and the app.
 * Dial angle = solar hour angle, clockwise from the top: top = solar noon, bottom = solar midnight.
 */
class DialRenderer(private val context: Context) {

    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.BUTT }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val light: Typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
    private val thin: Typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
    private val oval = RectF()
    private val path = Path()
    private val cache = SkyCache()

    private val ink = Color.rgb(242, 239, 232)
    private val dim = Color.argb(140, 242, 239, 232)
    private val warm = Color.rgb(255, 213, 138)

    private fun px(cx: Float, r: Float, th: Double) = cx + r * sin(th).toFloat()
    private fun py(cy: Float, r: Float, th: Double) = cy - r * cos(th).toFloat()
    private fun fade(c: Int, a: Int) = Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))

    private fun shade(s: Shader?) {
        fill.color = Color.WHITE   // paint alpha multiplies the shader, so keep it opaque
        fill.shader = s
    }

    private fun dashed(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, dash: Float, gap: Float) {
        val len = hypot(x2 - x1, y2 - y1)
        if (len <= 0f) return
        val dx = (x2 - x1) / len
        val dy = (y2 - y1) / len
        var s = 0f
        while (s < len) {
            val e = min(s + dash, len)
            c.drawLine(x1 + dx * s, y1 + dy * s, x1 + dx * e, y1 + dy * e, line)
            s += dash + gap
        }
    }

    /** Text centered on y as well as x, shrunk if it would be wider than room. */
    private fun say(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, face: Typeface = light, room: Float = 0f) {
        text.typeface = face
        text.textSize = size
        text.color = color
        val wide = if (room > 0f) text.measureText(s) else 0f
        if (wide > room && room > 0f) text.textSize = size * room / wide
        c.drawText(s, x, y + text.textSize * 0.35f, text)
    }

    /** The Moon as it looks in the sky: the right part lit, turned the way you would see it. */
    private fun drawMoon(c: Canvas, x: Float, y: Float, rr: Float, face: SolarMath.MoonFace, alpha: Float) {
        val a = (alpha * 255).roundToInt()
        c.save()
        c.translate(x, y)
        c.rotate(Math.toDegrees(face.tilt).toFloat())
        fill.shader = null
        fill.color = Color.argb(a, 27, 31, 43)
        c.drawCircle(0f, 0f, rr, fill)
        val k = (1 - 2 * face.lit).toFloat()        // +1 new, -1 full
        path.reset()
        oval.set(-rr, -rr, rr, rr)
        path.arcTo(oval, -90f, 180f, false)          // lit limb, top to bottom along the right
        val rx = max(0.01f, rr * abs(k))
        oval.set(-rx, -rr, rx, rr)
        path.arcTo(oval, 90f, if (k > 0) -180f else 180f, false)  // edge of the shadow, back to the top
        path.close()
        fill.color = Color.argb(a, 236, 230, 214)
        c.drawPath(path, fill)
        c.restore()
    }

    /** Full-screen layout for the live wallpaper (lock screen / home screen). */
    fun draw(c: Canvas, w: Float, h: Float, t: Long, s: DialSettings) {
        c.drawColor(Color.BLACK)
        val u = w / 100f
        val labelPad = 9f * u
        val cx = w / 2f
        val cy = h * s.dialY
        val r = max(15f * u, s.dialSize * w / 2f - labelPad)
        drawDial(c, cx, cy, r, u, 1f, t, s)
        val top = min(cy + r + labelPad + 7f * u, h - (if (s.showMoonRow) 22f else 10f) * u)
        if (s.showFooter) drawFooter(c, w, top, u, t, s)
        if (s.showMoonRow) drawMoonRow(c, w, if (s.showFooter) top + 12f * u else top, u, t, s)
    }

    /**
     * Home screen widget layout: dial fitted to the box on a transparent bitmap
     * (the widget's rounded black background shows through). Larger text for small sizes.
     * The sunrise/sunset row is added when the widget is taller than it is wide.
     */
    fun drawWidget(c: Canvas, w: Float, h: Float, t: Long, settings: DialSettings, small: Boolean = false) {
        // A small widget has room for the time and the countdown, in larger words.
        val scale = if (small) 1.7f else 1.3f
        val s = if (small) settings.copy(showNumbers = false, showDiff = false) else settings
        val showFoot = s.showFooter && h >= w * 1.12f
        val footH = if (showFoot) min(w, h) * 0.18f else 0f
        val boxH = h - footH
        val side = min(w, boxH)
        val u = side / 100f
        val labelPad = 9f * u * scale
        val r = max(10f * u, side / 2f - labelPad)
        drawDial(c, w / 2f, boxH / 2f, r, u, if (small) 1.45f else scale, t, s)
        if (showFoot) {
            val uf = min(w / 100f, footH / 11f)
            drawFooter(c, w, boxH + 3.6f * uf, uf, t, s)
        }
    }

    /** The dial itself. u = layout unit (1% of the reference width), ts = text scale. */
    private fun drawDial(c: Canvas, cx: Float, cy: Float, r: Float, u: Float, ts: Float, t: Long, s: DialSettings) {
        val phi = s.lat * SolarMath.RAD
        val sun = SolarMath.sun(t, s.lon)
        val moon = SolarMath.moon(t, s.lon)
        val sunAlt = SolarMath.altitude(sun.ha, sun.dec, phi) / SolarMath.RAD
        val th = max(1.5f * u, r * 0.075f)
        val hair = max(1f, 0.25f * u)
        line.strokeWidth = hair

        // Interior wash tinted by the current sky
        shade(LinearGradient(0f, cy - r, 0f, cy + r, SkyColors.at(sunAlt, if (sunAlt > 0) 0.30f else 0.22f), Color.TRANSPARENT, Shader.TileMode.CLAMP))
        c.drawCircle(cx, cy, r - th / 2f, fill)
        shade(null)

        // Ring: sky color at every hour angle for today's declination
        ring.strokeWidth = th
        ring.shader = SweepGradient(cx, cy, skyRound(sun.dec, phi, 0.0), null).apply {
            setLocalMatrix(Matrix().apply { setRotate(-90f, cx, cy) })   // sweeps start at three o'clock
        }
        c.drawCircle(cx, cy, r, ring)

        // Meridian stubs and solar noon caret
        line.color = Color.argb(46, 255, 255, 255)
        dashed(c, cx, cy - r + th / 2f, cx, cy - r * 0.62f, 0.8f * u, 1.3f * u)
        dashed(c, cx, cy + r - th / 2f, cx, cy + r * 0.62f, 0.8f * u, 1.3f * u)
        val ty = cy - r + th / 2f + 0.8f * u
        path.reset()
        path.moveTo(cx, ty)
        path.lineTo(cx - 1.3f * u, ty + 2f * u)
        path.lineTo(cx + 1.3f * u, ty + 2f * u)
        path.close()
        fill.color = Color.argb(180, 255, 255, 255)
        c.drawPath(path, fill)

        val horizon = SunLevel.HORIZON.deg * SolarMath.RAD
        val h0 = SolarMath.hourAngleAt(horizon, sun.dec, phi)
        if (s.showRange) drawYearRange(c, cx, cy, r - th / 2f, u, t, phi, h0)
        if (h0 != null) drawHorizon(c, cx, cy, r, r - th / 2f, u, ts, h0, s)

        // Civil clock hours placed where the sun actually is at that time today
        val tick = Calendar.getInstance(SkyText.zone(s)).apply { timeInMillis = t }
        val hourSize = max(2.6f * u, r * 0.06f) * ts
        for (hr in 0 until 24) {
            tick.set(Calendar.HOUR_OF_DAY, hr)
            tick.set(Calendar.MINUTE, 0)
            tick.set(Calendar.SECOND, 0)
            tick.set(Calendar.MILLISECOND, 0)
            val ha = SolarMath.sun(tick.timeInMillis, s.lon).ha
            val major = hr % 3 == 0
            val r1 = r + th / 2f + 0.5f * u
            val r2 = r + th / 2f + (if (major) 2.2f else 1.2f) * u
            line.color = if (major) Color.argb(153, 255, 255, 255) else Color.argb(72, 255, 255, 255)
            c.drawLine(px(cx, r1, ha), py(cy, r1, ha), px(cx, r2, ha), py(cy, r2, ha), line)
            if (major) {
                val rl = r + th / 2f + 2.6f * u + hourSize * 0.75f
                say(c, hr.toString(), px(cx, rl, ha), py(cy, rl, ha), hourSize, Color.argb(153, 242, 239, 232))
            }
        }

        // Moon on the inner track, dimmed when below the horizon. The track is brighter where the Moon is up.
        val mr = r * 0.80f
        line.color = Color.argb(18, 255, 255, 255)
        c.drawCircle(cx, cy, mr, line)
        val moonUp = SkyEvents.moonUp(moon, s.lat)
        drawMoonArc(c, cx, cy, mr, u, t, moon.ha, moonUp, s)
        drawMoon(c, px(cx, mr, moon.ha), py(cy, mr, moon.ha), max(1.2f * u, r * 0.05f), SolarMath.moonFace(sun, moon, phi), if (moonUp) 1f else 0.35f)

        drawSun(c, px(cx, r, sun.ha), py(cy, r, sun.ha), r, u, sunAlt)
        drawCentre(c, cx, cy, r, u, ts, t, sun, moon, sunAlt, phi, s)
    }

    /** Sky color all the way round, one hour angle per step, starting from the hour angle `from`. */
    private fun skyRound(dec: Double, phi: Double, from: Double) = IntArray(361) { i ->
        SkyColors.at(SolarMath.altitude(from + i * SolarMath.RAD, dec, phi) / SolarMath.RAD)
    }

    /** How far sunrise and sunset travel between the solstices, with a dot at today's. */
    private fun drawYearRange(c: Canvas, cx: Float, cy: Float, ri: Float, u: Float, t: Long, phi: Double, h0: Double?) {
        val horizon = SunLevel.HORIZON.deg * SolarMath.RAD
        val tilt = SolarMath.obliquity(t)
        // Where the Sun never sets or never rises on a solstice, the range runs to the bottom or the top.
        fun reach(dec: Double) = SolarMath.hourAngleAt(horizon, dec, phi)
            ?: if (SolarMath.altitude(0.0, dec, phi) > horizon) PI else 0.0
        val a = reach(-tilt)
        val b = reach(tilt)
        val lo = min(a, b)
        val hi = max(a, b)
        val rr = ri - 1.1f * u
        line.color = fade(Color.rgb(255, 210, 150), 95)
        oval.set(cx - rr, cy - rr, cx + rr, cy + rr)
        val sweep = Math.toDegrees(hi - lo).toFloat()
        c.drawArc(oval, Math.toDegrees(lo).toFloat() - 90f, sweep, false, line)
        c.drawArc(oval, -Math.toDegrees(hi).toFloat() - 90f, sweep, false, line)
        for (e in doubleArrayOf(lo, hi, -lo, -hi)) {
            c.drawLine(px(cx, rr - 0.7f * u, e), py(cy, rr - 0.7f * u, e), px(cx, rr + 0.7f * u, e), py(cy, rr + 0.7f * u, e), line)
        }
        if (h0 == null) return
        fill.shader = null
        fill.color = Color.rgb(255, 210, 150)
        c.drawCircle(px(cx, rr, h0), py(cy, rr, h0), 0.65f * u, fill)
        c.drawCircle(px(cx, rr, -h0), py(cy, rr, -h0), 0.65f * u, fill)
    }

    /** Dashed line between today's sunrise and sunset. It stops short of the words in the middle. */
    private fun drawHorizon(c: Canvas, cx: Float, cy: Float, r: Float, ri: Float, u: Float, ts: Float, h0: Double, s: DialSettings) {
        val x = px(0f, ri, h0)
        val y = py(cy, ri, h0)
        line.color = Color.argb(90, 255, 210, 150)
        val (top, bottom) = centreSpan(r, ts, s)
        val hidden = y > cy + top && y < cy + bottom
        val gap = if (hidden) r * 0.66f else 0f
        if (x > gap) {
            dashed(c, cx - x, y, cx - gap, y, 1.5f * u, 1.5f * u)
            dashed(c, cx + x, y, cx + gap, y, 1.5f * u, 1.5f * u)
        }
        val size = max(2.6f * u, r * 0.055f) * ts
        if (!hidden && x > size * 3) {
            // Above the line, unless that would run into the words
            val above = y - size * 0.8f
            val at = if (above > cy + top - size && above < cy + bottom + size * 0.6f) y + size * 0.8f else above
            say(c, "horizon", cx, at, size, Color.argb(140, 255, 210, 150))
        }
    }

    private fun drawMoonArc(c: Canvas, cx: Float, cy: Float, mr: Float, u: Float, t: Long, ha: Double, up: Boolean, s: DialSettings) {
        val (rise, set) = cache.moon(t, s)
        // Turn the times into angles on the track: the Moon moves about 14.5 degrees an hour.
        fun at(ms: Long) = ha + (ms - t) / SolarMath.DAY_MS * 2 * PI * 0.966
        line.color = Color.argb(70, 236, 230, 214)
        oval.set(cx - mr, cy - mr, cx + mr, cy + mr)
        val from: Double
        val to: Double
        if (up) {
            if (set == null) { c.drawCircle(cx, cy, mr, line); return }
            from = ha
            to = at(set)
        } else {
            if (rise == null) return
            from = at(rise)
            // The time it stays up, from the set that follows this rise
            to = at(if (set != null && set > rise) set else rise + 12 * 3_600_000L)
        }
        c.drawArc(oval, Math.toDegrees(from).toFloat() - 90f, Math.toDegrees(to - from).toFloat().coerceIn(0f, 359f), false, line)
        val ends = if (up) doubleArrayOf(to) else doubleArrayOf(from, to)
        for (e in ends) c.drawLine(px(cx, mr - 1f * u, e), py(cy, mr - 1f * u, e), px(cx, mr + 1f * u, e), py(cy, mr + 1f * u, e), line)
    }

    /** Solid when up, hollow when below the horizon. */
    private fun drawSun(c: Canvas, sx: Float, sy: Float, r: Float, u: Float, sunAlt: Double) {
        val up = sunAlt > SunLevel.HORIZON.deg
        val k = max(0.0, sin(sunAlt * SolarMath.RAD)).toFloat()
        val gr = r * (if (up) 0.42f else 0.25f)
        val glow = if (up) Color.argb(((0.45f + 0.4f * k) * 255).roundToInt(), 255, 214, 140) else Color.argb(51, 255, 120, 80)
        shade(RadialGradient(sx, sy, gr, glow, Color.TRANSPARENT, Shader.TileMode.CLAMP))
        c.drawCircle(sx, sy, gr, fill)
        val sr = max(1.6f * u, r * 0.06f)
        if (up) {
            shade(RadialGradient(sx, sy, sr, Color.rgb(255, 250, 240), Color.rgb(255, 198, 107), Shader.TileMode.CLAMP))
            c.drawCircle(sx, sy, sr, fill)
            shade(null)
        } else {
            shade(null)
            fill.color = Color.BLACK
            c.drawCircle(sx, sy, sr, fill)
            val old = line.strokeWidth
            line.strokeWidth = max(1.5f, 0.5f * u)
            line.color = Color.rgb(255, 154, 106)
            c.drawCircle(sx, sy, sr, line)
            line.strokeWidth = old
        }
    }

    // Lines of words in the middle, as fractions of the radius from the center. Rows left out close up.
    private class Row(val y: Float, val size: Float)

    private fun rows(ts: Float, s: DialSettings): Map<String, Row> {
        val out = LinkedHashMap<String, Row>()
        out["label"] = Row(-0.18f * ts, 0.065f * ts)
        out["time"] = Row(0f, 0.25f)
        var y = 0.195f * ts
        if (s.showNext) { out["next"] = Row(y, 0.085f * ts); y += 0.125f * ts }
        if (s.showDiff) { out["diff"] = Row(y, 0.06f * ts); y += 0.095f * ts }
        if (s.showNumbers) out["sky"] = Row(y, 0.06f * ts)
        return out
    }

    private fun centreSpan(r: Float, ts: Float, s: DialSettings): Pair<Float, Float> {
        val rows = rows(ts, s).values
        return r * (rows.first().y - 0.06f * ts) to r * (rows.last().y + 0.06f * ts)
    }

    private fun drawCentre(
        c: Canvas, cx: Float, cy: Float, r: Float, u: Float, ts: Float, t: Long,
        sun: SolarMath.Body, moon: SolarMath.Body, sunAlt: Double, phi: Double, s: DialSettings
    ) {
        val now = Calendar.getInstance(SkyText.zone(s)).apply { timeInMillis = t }
        val solarH = ((sun.ha / (2 * PI)) * 24 + 12 + 24) % 24
        val sm = floor(solarH * 60 + 1e-9).toInt() % 1440
        val civ = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE) + now.get(Calendar.SECOND) / 60.0
        var diff = (solarH * 60 - civ).roundToInt()
        if (diff > 720) diff -= 1440
        if (diff < -720) diff += 1440
        val az = (Math.toDegrees(SolarMath.azimuth(sun.ha, sun.dec, phi)) + 180 + 360) % 360
        val up = sunAlt > SunLevel.HORIZON.deg
        val accent = if (up) warm else Color.rgb(255, 154, 106)
        val clock = if (s.zone.isEmpty()) "your clock" else "the clock there"
        val room = r * 1.36f

        for ((what, row) in rows(ts, s)) {
            val y = cy + row.y * r
            val size = max(2.6f * u * ts, row.size * r)
            when (what) {
                "label" -> say(c, "solar time", cx, y, size, dim)
                "time" -> say(c, String.format(Locale.US, "%02d:%02d", sm / 60, sm % 60), cx, y, max(6f * u, row.size * r), ink, thin)
                "next" -> say(c, SkyText.next(t, cache.today(t, s), cache.tomorrow(t, s)), cx, y, size, accent, light, room)
                "diff" -> say(c, when {
                    diff == 0 -> "matches $clock"
                    diff < 0 -> "${-diff} min behind $clock"
                    else -> "$diff min ahead of $clock"
                }, cx, y, size, dim, light, room)
                "sky" -> say(c, String.format(Locale.US, "sun %s%.1f°  ·  az %.0f°  ·  moon %d%%", if (sunAlt >= 0) "+" else "−", abs(sunAlt), az,
                    (SolarMath.moonFace(sun, moon, phi).lit * 100).roundToInt()), cx, y, size, fade(accent, 190), light, room)
            }
        }
    }

    private fun drawColumns(c: Canvas, w: Float, top: Float, u: Float, labels: Array<String>, values: Array<String>) {
        for (i in labels.indices) {
            val x = w * (i + 0.5f) / labels.size
            say(c, labels[i], x, top - 1.1f * u, 3.1f * u, dim, light, w * 0.24f)
            say(c, values[i], x, top + 4f * u, 4.3f * u, ink, light, w * 0.24f)
        }
    }

    /** Sunrise / solar noon / sunset / daylight row. */
    private fun drawFooter(c: Canvas, w: Float, top: Float, u: Float, t: Long, s: DialSettings) {
        val d = cache.today(t, s)
        drawColumns(c, w, top, u, arrayOf("Sunrise", "Solar noon", "Sunset", "Daylight"),
            arrayOf(SkyText.time(context, d.rise, s), SkyText.time(context, d.noon, s), SkyText.time(context, d.set, s), SkyText.length(d.daylight)))
    }

    /** Moonrise / moonset / phase row: whichever rise and set come next. */
    private fun drawMoonRow(c: Canvas, w: Float, top: Float, u: Float, t: Long, s: DialSettings) {
        val (rise, set) = cache.moon(t, s)
        drawColumns(c, w, top, u, arrayOf("Moonrise", "Moonset", "Moon"),
            arrayOf(SkyText.time(context, rise, s), SkyText.time(context, set, s), SkyEvents.phaseName(t).lowercase(Locale.US)))
    }

    /** The day as a bar from solar midnight to solar midnight, for the slim widget. */
    fun drawStrip(c: Canvas, w: Float, h: Float, t: Long, s: DialSettings) {
        val d = cache.today(t, s)
        val phi = s.lat * SolarMath.RAD
        val u = h / 100f
        val pad = max(12f * u, w * 0.035f)
        val left = pad
        val right = w - pad
        fun x(ms: Long) = left + (right - left) * ((ms - d.start).toFloat() / (d.end - d.start))

        val size = min(21f * u, w * 0.05f)
        text.textAlign = Paint.Align.LEFT
        val sun = SolarMath.sun(t, s.lon)
        val sunAlt = SolarMath.altitude(sun.ha, sun.dec, phi) / SolarMath.RAD
        val up = sunAlt > SunLevel.HORIZON.deg
        say(c, SkyText.next(t, d, cache.tomorrow(t, s)), left, 21f * u, size * 1.15f, if (up) warm else Color.rgb(255, 154, 106), light, (right - left) * 0.62f)
        text.textAlign = Paint.Align.RIGHT
        say(c, "daylight ${SkyText.length(d.daylight)}", right, 21f * u, size * 0.9f, dim, light, (right - left) * 0.36f)
        text.textAlign = Paint.Align.CENTER

        val y0 = 42f * u
        val y1 = 64f * u
        val round = 5f * u
        path.reset()
        oval.set(left, y0, right, y1)
        path.addRoundRect(oval, round, round, Path.Direction.CW)
        shade(LinearGradient(left, 0f, right, 0f, skyRound(sun.dec, phi, -PI), null, Shader.TileMode.CLAMP))
        c.drawPath(path, fill)
        shade(null)

        // Sunrise and sunset times under their place on the bar, or noon when there are none
        val marks = listOfNotNull(d.rise, d.set).ifEmpty { listOf(d.noon) }
        for (m in marks) {
            line.strokeWidth = max(1f, 1.2f * u)
            line.color = Color.argb(150, 255, 255, 255)
            c.drawLine(x(m), y1, x(m), y1 + 5f * u, line)
            say(c, SkyText.time(context, m, s), x(m).coerceIn(left + size * 1.6f, right - size * 1.6f), 84f * u, size, ink)
        }
        val sx = x(t)
        val sy = (y0 + y1) / 2f
        fill.color = Color.BLACK
        c.drawCircle(sx, sy, 15f * u, fill)
        if (up) {
            shade(RadialGradient(sx, sy, 12f * u, Color.rgb(255, 250, 240), Color.rgb(255, 198, 107), Shader.TileMode.CLAMP))
            c.drawCircle(sx, sy, 12f * u, fill)
            shade(null)
        } else {
            line.strokeWidth = max(1.5f, 3f * u)
            line.color = Color.rgb(255, 154, 106)
            c.drawCircle(sx, sy, 10.5f * u, line)
        }
    }

    /** What the dial shows, in words, for screen readers. */
    fun describe(t: Long, s: DialSettings): String {
        val d = cache.today(t, s)
        val (rise, set) = cache.moon(t, s)
        return "${SkyText.next(t, d, cache.tomorrow(t, s))}. Sunrise ${SkyText.time(context, d.rise, s)}, sunset ${SkyText.time(context, d.set, s)}, " +
            "daylight ${SkyText.length(d.daylight)}. ${SkyEvents.phaseName(t)}, next moonrise ${SkyText.time(context, rise, s)}, next moonset ${SkyText.time(context, set, s)}."
    }
}
