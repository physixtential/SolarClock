package com.guidos.solarclock

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import java.util.Calendar

/** In-app preview shaped like the phone screen. Plays a day in 60 s, or a year in 36 s at today's clock time. */
class DialView(context: Context) : View(context) {
    enum class Run { DAY, YEAR }

    private val renderer = DialRenderer(context)
    private val aspect: Float = resources.displayMetrics.let { it.heightPixels.toFloat() / it.widthPixels }
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.argb(60, 255, 255, 255)
        strokeWidth = 2f
    }
    private val clip = Path()
    private val box = RectF()

    var playing: Run? = null
        private set
    var onPlayEnd: (() -> Unit)? = null
    /** Shows this many days from today, at the present clock time. */
    var shiftDays = 0
        set(v) { field = v; invalidate() }
    private var playStart = 0L

    private val secondTick = object : Runnable {
        override fun run() {
            if (playing == null) invalidate()
            postDelayed(this, 1000L)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        post(secondTick)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(secondTick)
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, (w * aspect).toInt())
    }

    fun play(run: Run) {
        playing = run
        playStart = SystemClock.uptimeMillis()
        postInvalidateOnAnimation()
    }

    fun stop() {
        playing = null
        invalidate()
        onPlayEnd?.invoke()
    }

    /** Now, moved by whole days on the calendar so a clock change doesn't shift the hour. */
    fun moment(extraDays: Int = 0): Long = Calendar.getInstance(SkyText.zone(Prefs.load(context)))
        .apply { add(Calendar.DAY_OF_YEAR, shiftDays + extraDays) }.timeInMillis

    override fun onDraw(canvas: Canvas) {
        val s = Prefs.load(context)
        val gone = SystemClock.uptimeMillis() - playStart
        var t = moment()
        when (playing) {
            Run.DAY -> t += gone * 1440L
            Run.YEAR -> t = moment((gone / 100L).toInt())
            null -> {}
        }
        if (playing != null) {
            if (gone >= (if (playing == Run.DAY) 60_000L else 36_500L)) {
                playing = null
                t = moment()
                onPlayEnd?.invoke()
            } else postInvalidateOnAnimation()
        }
        val w = width.toFloat()
        val h = height.toFloat()
        val corner = w * 0.07f
        box.set(1f, 1f, w - 1f, h - 1f)
        clip.reset()
        clip.addRoundRect(box, corner, corner, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clip)
        renderer.draw(canvas, w, h, t, s)
        canvas.restore()
        canvas.drawRoundRect(box, corner, corner, border)
        if (playing == null) contentDescription = renderer.describe(t, s)
    }
}
