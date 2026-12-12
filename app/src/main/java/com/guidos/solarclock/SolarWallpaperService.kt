package com.guidos.solarclock

import android.content.SharedPreferences
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder

/**
 * Live wallpaper. Android draws it on the home screen and, when chosen for
 * "Home and lock screens", on the lock screen too. Redraws once a minute while visible.
 */
class SolarWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = SolarEngine()

    inner class SolarEngine : Engine(), SharedPreferences.OnSharedPreferenceChangeListener {
        private val handler = Handler(Looper.getMainLooper())
        private val renderer = DialRenderer(this@SolarWallpaperService)
        private val prefs = Prefs.get(this@SolarWallpaperService)
        private var visible = false
        private var width = 0
        private var height = 0
        private val tick = Runnable { drawFrame() }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            prefs.registerOnSharedPreferenceChangeListener(this)
        }

        override fun onDestroy() {
            handler.removeCallbacks(tick)
            prefs.unregisterOnSharedPreferenceChangeListener(this)
            super.onDestroy()
        }

        override fun onVisibilityChanged(isVisible: Boolean) {
            visible = isVisible
            if (isVisible) drawFrame() else handler.removeCallbacks(tick)
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) {
            super.onSurfaceChanged(holder, format, w, h)
            width = w
            height = h
            drawFrame()
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            visible = false
            handler.removeCallbacks(tick)
            super.onSurfaceDestroyed(holder)
        }

        override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) {
            if (visible) drawFrame()
        }

        private fun drawFrame() {
            handler.removeCallbacks(tick)
            if (width > 0 && height > 0) {
                val holder = surfaceHolder
                var canvas: Canvas? = try {
                    holder.lockHardwareCanvas()
                } catch (e: Exception) {
                    null
                }
                if (canvas == null) {
                    canvas = try {
                        holder.lockCanvas()
                    } catch (e: Exception) {
                        null
                    }
                }
                if (canvas != null) {
                    try {
                        renderer.draw(canvas, width.toFloat(), height.toFloat(), System.currentTimeMillis(),
                            Prefs.load(this@SolarWallpaperService))
                    } finally {
                        holder.unlockCanvasAndPost(canvas)
                    }
                }
            }
            if (visible && !isPreview) {
                // Wallpaper visible means the home screen is showing: keep widgets minute-accurate too
                try {
                    WidgetUpdater.onWallpaperTick(this@SolarWallpaperService)
                } catch (e: Exception) {
                }
            }
            if (visible) {
                // Next redraw just after the minute turns over (sun moves 0.25 deg per minute)
                val now = System.currentTimeMillis()
                handler.postDelayed(tick, 60_000L - now % 60_000L + 50L)
            }
        }
    }
}
