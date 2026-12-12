package com.guidos.solarclock

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.format.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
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
 * Draws the solar dial. Used by both the live wallpaper and the in-app preview.
 * Dial angle = solar hour angle, clockwise from the top: top = solar noon, bottom = solar midnight.
 */
class DialRenderer(private val context: Context) {

    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.BUTT }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val light: Typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
    private val thin: Typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
    private val ringOval = RectF()
    private val moonOval = RectF()
    private val path = Path()

    private val ink = Color.rgb(242, 239, 232)
    private val dim = Color.argb(140, 242, 239, 232)

    // Sky color by sun altitude (degrees): night, astronomical, nautical, civil twilight, golden hour, day.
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

    private fun sky(altDeg: Double): IntArray {
        for (i in 1 until stops.size) {
            if (altDeg <= stops[i][0]) {
                val p = stops[i - 1]
                val q = stops[i]
                val t = ((altDeg - p[0]) / (q[0] - p[0])).toFloat().coerceIn(0f, 1f)
                return IntArray(3) { k -> (p[k + 1] + (q[k + 1] - p[k + 1]) * t).roundToInt() }
            }
        }
        val l = stops.last()
        return IntArray(3) { k -> l[k + 1].roundToInt() }
    }

    private fun argb(c: IntArray, a: Float) = Color.argb((a * 255).roundToInt(), c[0], c[1], c[2])
    private fun px(cx: Float, r: Float, th: Double) = cx + r * sin(th).toFloat()
    private fun py(cy: Float, r: Float, th: Double) = cy - r * cos(th).toFloat()

    private fun shade(s: Shader?) {
        fill.color = Color.WHITE   // paint alpha multiplies the shader, so keep it opaque
        fill.shader = s
    }

    private fun dashed(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, dash: Float, gap: Float, p: Paint) {
        val len = hypot(x2 - x1, y2 - y1)
        if (len <= 0f) return
        val dx = (x2 - x1) / len
        val dy = (y2 - y1) / len
        var s = 0f
        while (s < len) {
            val e = min(s + dash, len)
            c.drawLine(x1 + dx * s, y1 + dy * s, x1 + dx * e, y1 + dy * e, p)
            s += dash + gap
        }
    }

    private fun drawMoon(c: Canvas, x: Float, y: Float, rr: Float, phase: Double, alpha: Float) {
        val a = (alpha * 255).roundToInt()
        c.save()
        c.translate(x, y)
        fill.shader = null
        fill.color = Color.argb(a, 27, 31, 43)
        c.drawCircle(0f, 0f, rr, fill)
        val waxing = phase < 0.5
        val k = cos(2 * PI * phase).toFloat()   // +1 new, -1 full
        if (!waxing) c.scale(-1f, 1f)            // waning: lit side on the left
        path.reset()
        moonOval.set(-rr, -rr, rr, rr)
        path.arcTo(moonOval, -90f, 180f, false)  // lit limb, top to bottom along the right
        val rx = max(0.01f, rr * abs(k))
        moonOval.set(-rx, -rr, rx, rr)
        path.arcTo(moonOval, 90f, if (k > 0) -180f else 180f, false)  // terminator back to the top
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

        // Optional clock and date (the lock screen usually draws its own)
        if (s.showClock) {
            val is24 = DateFormat.is24HourFormat(context)
            val timeFmt = SimpleDateFormat(if (is24) "H:mm" else "h:mm", Locale.getDefault())
            text.typeface = thin
            text.textSize = 18f * u
            text.color = ink
            c.drawText(timeFmt.format(Date(t)), cx, h * 0.15f, text)
            text.typeface = light
            text.textSize = 4.2f * u
            text.color = dim
            c.drawText(SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(Date(t)), cx, h * 0.15f + 6.5f * u, text)
        }

        if (s.showFooter) drawFooter(c, w, min(cy + r + labelPad + 7f * u, h - 10f * u), u, t, s)
    }

    /**
     * Home screen widget layout: dial fitted to the box on a transparent bitmap
     * (the widget's rounded black background shows through). Larger text for small sizes.
     * The sunrise/sunset row is added when the widget is taller than it is wide.
     */
    fun drawWidget(c: Canvas, w: Float, h: Float, t: Long, s: DialSettings) {
        val scale = 1.3f
        val showFoot = s.showFooter && h >= w * 1.12f
        val footH = if (showFoot) min(w, h) * 0.18f else 0f
        val boxH = h - footH
        val side = min(w, boxH)
        val u = side / 100f
        val labelPad = 9f * u * scale
        val r = max(10f * u, side / 2f - labelPad)
        drawDial(c, w / 2f, boxH / 2f, r, u, scale, t, s)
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
        val sunAlt = Math.toDegrees(SolarMath.altitude(sun.ha, sun.dec, phi))
        val th = max(1.5f * u, r * 0.075f)
        line.strokeWidth = max(1f, 0.25f * u)

        // Interior wash tinted by the current sky
        val sc = sky(sunAlt)
        shade(LinearGradient(0f, cy - r, 0f, cy + r, argb(sc, if (sunAlt > 0) 0.30f else 0.22f), Color.TRANSPARENT, Shader.TileMode.CLAMP))
        c.drawCircle(cx, cy, r - th / 2f, fill)
        shade(null)

        // Ring: sky color at every hour angle for today's declination
        ringOval.set(cx - r, cy - r, cx + r, cy + r)
        ring.strokeWidth = th
        val n = 240
        val step = 360f / n
        for (i in 0 until n) {
            val mid = (i + 0.5) * step * SolarMath.RAD
            ring.color = argb(sky(Math.toDegrees(SolarMath.altitude(mid, sun.dec, phi))), 1f)
            c.drawArc(ringOval, i * step - 90f, step * 1.08f, false, ring)
        }

        // Meridian stubs and solar noon caret
        line.color = Color.argb(46, 255, 255, 255)
        dashed(c, cx, cy - r + th / 2f, cx, cy - r * 0.62f, 0.8f * u, 1.3f * u, line)
        dashed(c, cx, cy + r - th / 2f, cx, cy + r * 0.62f, 0.8f * u, 1.3f * u, line)
        val ty = cy - r + th / 2f + 0.8f * u
        path.reset()
        path.moveTo(cx, ty)
        path.lineTo(cx - 1.3f * u, ty + 2f * u)
        path.lineTo(cx + 1.3f * u, ty + 2f * u)
        path.close()
        fill.color = Color.argb(180, 255, 255, 255)
        c.drawPath(path, fill)

        // Horizon chord between today's sunrise and sunset hour angles
        val h0 = SolarMath.hourAngleAt(-0.833 * SolarMath.RAD, sun.dec, phi)
        if (h0 != null) {
            val ri = r - th / 2f
            val x1 = px(cx, ri, -h0)
            val y1 = py(cy, ri, -h0)
            val x2 = px(cx, ri, h0)
            line.color = Color.argb(90, 255, 210, 150)
            dashed(c, x1, y1, x2, y1, 1.5f * u, 1.5f * u, line)
            text.typeface = light
            text.textSize = max(2.6f * u, r * 0.055f) * ts
            text.color = Color.argb(140, 255, 210, 150)
            c.drawText("horizon", cx, y1 - 1f * u, text)
        }

        // Civil clock hours placed where the sun actually is at that time today
        val tick = Calendar.getInstance().apply { timeInMillis = t }
        text.typeface = light
        text.textSize = max(2.6f * u, r * 0.06f) * ts
        text.color = Color.argb(153, 242, 239, 232)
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
                val rl = r + th / 2f + 2.6f * u + text.textSize * 0.75f
                c.drawText(hr.toString(), px(cx, rl, ha), py(cy, rl, ha) + text.textSize * 0.35f, text)
            }
        }

        // Moon on the inner track, dimmed when below the horizon
        val mr = r * 0.80f
        line.color = Color.argb(18, 255, 255, 255)
        c.drawCircle(cx, cy, mr, line)
        val moonUp = SolarMath.altitude(moon.ha, moon.dec, phi) > 0
        drawMoon(c, px(cx, mr, moon.ha), py(cy, mr, moon.ha), max(1.2f * u, r * 0.05f), moon.phase, if (moonUp) 1f else 0.35f)

        // Sun on the ring: solid when up, hollow when below the horizon
        val sx = px(cx, r, sun.ha)
        val sy = py(cy, r, sun.ha)
        val up = sunAlt > -0.833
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

        // Center readout
        val nowCal = Calendar.getInstance().apply { timeInMillis = t }
        val solarH = ((sun.ha / (2 * PI)) * 24 + 12 + 24) % 24
        val sm = floor(solarH * 60 + 1e-9).toInt() % 1440
        val civ = nowCal.get(Calendar.HOUR_OF_DAY) * 60 + nowCal.get(Calendar.MINUTE) + nowCal.get(Calendar.SECOND) / 60.0
        var diff = (solarH * 60 - civ).roundToInt()
        if (diff > 720) diff -= 1440
        if (diff < -720) diff += 1440
        val az = (Math.toDegrees(SolarMath.azimuth(sun.ha, sun.dec, phi)) + 180 + 360) % 360

        text.typeface = light
        text.textSize = max(2.8f * u, r * 0.065f) * ts
        text.color = Color.argb(128, 242, 239, 232)
        c.drawText("solar time", cx, cy - r * 0.15f * ts + text.textSize * 0.35f, text)
        text.typeface = thin
        text.textSize = max(6f * u, r * 0.24f)
        text.color = ink
        c.drawText(String.format(Locale.US, "%02d:%02d", sm / 60, sm % 60), cx, cy + r * 0.02f + text.textSize * 0.35f, text)
        text.typeface = light
        text.textSize = max(2.6f * u, r * 0.06f) * ts
        text.color = Color.argb(128, 242, 239, 232)
        val diffText = when {
            diff == 0 -> "matches your clock"
            diff < 0 -> "${-diff} min behind your clock"
            else -> "$diff min ahead of your clock"
        }
        c.drawText(diffText, cx, cy + r * 0.17f * ts + text.textSize * 0.35f, text)
        text.color = if (up) Color.argb(217, 255, 213, 138) else Color.argb(191, 255, 154, 106)
        val altText = String.format(Locale.US, "sun %s%.1f°  ·  az %.0f°  ·  moon %d%%",
            if (sunAlt >= 0) "+" else "−", abs(sunAlt), az, (moon.fraction * 100).roundToInt())
        c.drawText(altText, cx, cy + r * 0.29f * ts + text.textSize * 0.35f, text)
    }

    /** Sunrise / solar noon / sunset / daylight row. */
    private fun drawFooter(c: Canvas, w: Float, top: Float, u: Float, t: Long, s: DialSettings) {
        val phi = s.lat * SolarMath.RAD
        val sun = SolarMath.sun(t, s.lon)
        val h0 = SolarMath.hourAngleAt(-0.833 * SolarMath.RAD, sun.dec, phi)
        val ev = SolarMath.dayEvents(t, s.lat, s.lon)
        val tf = DateFormat.getTimeFormat(context)
        fun fmt(ms: Long?): String = if (ms == null) "none" else tf.format(Date(ms))
        val lenMin = if (ev.rise != null && ev.set != null) (ev.set - ev.rise) / 60000.0
        else if (h0 == null && SolarMath.altitude(0.0, sun.dec, phi) > 0) 1440.0 else 0.0
        val total = lenMin.roundToInt()
        val labels = arrayOf("Sunrise", "Solar noon", "Sunset", "Daylight")
        val values = arrayOf(fmt(ev.rise), fmt(ev.noon), fmt(ev.set), String.format(Locale.US, "%dh %02dm", total / 60, total % 60))
        text.typeface = light
        for (i in 0 until 4) {
            val x = w * (0.125f + 0.25f * i)
            text.textSize = 3.1f * u
            text.color = dim
            c.drawText(labels[i], x, top, text)
            text.textSize = 4.3f * u
            text.color = ink
            c.drawText(values[i], x, top + 5.5f * u, text)
        }
    }
}
