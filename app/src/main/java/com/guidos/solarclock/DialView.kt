package com.guidos.solarclock

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.View

/** In-app preview shaped like the phone screen, with a one-day time-lapse (24 h in 60 s). */
class DialView(context: Context) : View(context) {
    private val renderer = DialRenderer(context)
    private val aspect: Float = resources.displayMetrics.let { it.heightPixels.toFloat() / it.widthPixels }
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.argb(60, 255, 255, 255)
        strokeWidth = 2f
    }
    private val clip = Path()
    private val box = RectF()

    var playing = false
        private set
    var onPlayEnd: (() -> Unit)? = null
    private var playBase = 0L
    private var playStart = 0L

    private val secondTick = object : Runnable {
        override fun run() {
            if (!playing) invalidate()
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

    fun play() {
        playing = true
        playBase = System.currentTimeMillis()
        playStart = SystemClock.uptimeMillis()
        postInvalidateOnAnimation()
    }

    fun stop() {
        playing = false
        invalidate()
        onPlayEnd?.invoke()
    }

    override fun onDraw(canvas: Canvas) {
        var t = System.currentTimeMillis()
        if (playing) {
            val sim = (SystemClock.uptimeMillis() - playStart) * 1440L
            if (sim >= 86_400_000L) {
                playing = false
                onPlayEnd?.invoke()
            } else {
                t = playBase + sim
                postInvalidateOnAnimation()
            }
        }
        val w = width.toFloat()
        val h = height.toFloat()
        val corner = w * 0.07f
        box.set(1f, 1f, w - 1f, h - 1f)
        clip.reset()
        clip.addRoundRect(box, corner, corner, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clip)
        renderer.draw(canvas, w, h, t, Prefs.load(context))
        canvas.restore()
        canvas.drawRoundRect(box, corner, corner, border)
    }
}
