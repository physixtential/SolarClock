package com.guidos.solarclock

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import java.util.Calendar
import java.util.Locale
import kotlin.math.PI
import kotlin.math.roundToInt

/**
 * The whole year at one place: a column per day, the clock from midnight at the top to midnight
 * at the bottom, in the colors of the dial. Clock changes show as steps.
 */
class YearChart(context: Context) {
    private val dp = context.resources.displayMetrics.density
    private val words = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        color = Color.argb(170, 242, 239, 232)
        textSize = 12f * dp
    }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
    private var bitmap: Bitmap? = null
    private var made: List<Any> = emptyList()

    private fun build(year: Int, s: DialSettings): Bitmap {
        val key = listOf(year, s.lat, s.lon, SkyText.zone(s).id)
        bitmap?.let { if (made == key) return it }
        val cal = Calendar.getInstance(SkyText.zone(s)).apply { clear(); set(year, Calendar.JANUARY, 1, 12, 0) }
        val days = cal.getActualMaximum(Calendar.DAY_OF_YEAR)
        val px = IntArray(days * ROWS)
        val phi = s.lat * SolarMath.RAD
        for (d in 0 until days) {
            val noon = SolarMath.sun(cal.timeInMillis, s.lon)
            for (r in 0 until ROWS) {
                val ha = noon.ha + ((r + 0.5) / ROWS - 0.5) * 2 * PI
                px[r * days + d] = SkyColors.at(SolarMath.altitude(ha, noon.dec, phi) / SolarMath.RAD)
            }
            cal.add(Calendar.DAY_OF_MONTH, 1)
        }
        made = key
        return Bitmap.createBitmap(px, days, ROWS, Bitmap.Config.ARGB_8888).also { bitmap = it }
    }

    fun draw(c: Canvas, w: Float, h: Float, t: Long, s: DialSettings) {
        val cal = Calendar.getInstance(SkyText.zone(s)).apply { timeInMillis = t }
        val year = cal.get(Calendar.YEAR)
        val box = RectF(26f * dp, 6f * dp, w - 2f * dp, h - 20f * dp)
        val b = build(year, s)
        c.drawBitmap(b, null, box, smooth)

        line.strokeWidth = dp
        line.color = Color.argb(46, 255, 255, 255)
        words.textAlign = Paint.Align.RIGHT
        for (hr in intArrayOf(0, 6, 12, 18, 24)) {
            val y = box.top + box.height() * hr / 24f
            if (hr in 1..23) c.drawLine(box.left, y, box.right, y, line)
            c.drawText(hr.toString(), box.left - 5f * dp, y + words.textSize * 0.36f, words)
        }
        words.textAlign = Paint.Align.CENTER
        for (m in 0 until 12) c.drawText("JFMAMJJASOND"[m].toString(), box.left + box.width() * (m + 0.5f) / 12f, box.bottom + 15f * dp, words)

        val x = box.left + box.width() * (cal.get(Calendar.DAY_OF_YEAR) - 0.5f) / b.width
        val y = box.top + box.height() * (cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)) / 1440f
        line.color = Color.argb(150, 255, 255, 255)
        c.drawLine(x, box.top, x, box.bottom, line)
        line.color = Color.BLACK
        line.strokeWidth = 4f * dp
        c.drawCircle(x, y, 5f * dp, line)
        line.color = Color.WHITE
        line.strokeWidth = 2f * dp
        c.drawCircle(x, y, 5f * dp, line)
    }

    companion object { private const val ROWS = 144 }
}

class YearView(context: Context) : View(context) {
    private val chart = YearChart(context)
    /** The moment to mark. */
    var moment = System.currentTimeMillis()
        set(v) { field = v; invalidate() }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, (w * 0.62f).roundToInt())
    }

    override fun onDraw(canvas: Canvas) {
        val s = Prefs.load(context)
        chart.draw(canvas, width.toFloat(), height.toFloat(), moment, s)
        contentDescription = String.format(Locale.US, "Daylight through the year at %s", s.name.ifEmpty { "this place" })
    }
}
