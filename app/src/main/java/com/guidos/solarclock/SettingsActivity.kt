package com.guidos.solarclock

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.WallpaperManager
import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import kotlin.math.roundToInt

class SettingsActivity : Activity() {

    private lateinit var preview: DialView
    private lateinit var nameIn: EditText
    private lateinit var latIn: EditText
    private lateinit var lonIn: EditText
    private lateinit var playBtn: Button
    private lateinit var widgetStatus: TextView
    private lateinit var fastSwitch: Switch
    private var settingSwitch = false
    private val prefs by lazy { Prefs.get(this) }

    private val ink = Color.rgb(242, 239, 232)
    private val dim = Color.argb(150, 242, 239, 232)
    private val lightFace: Typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)

    private fun dp(v: Float): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).roundToInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(16f), dp(20f), dp(32f))
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.BLACK)
            fitsSystemWindows = true
            addView(col)
        }
        setContentView(scroll)

        col.addView(label("Solar Clock", 30f, ink))
        col.addView(label("Top of the dial is when the sun is highest in your sky (solar noon). Bottom is solar midnight. Hour numbers show where the sun is at each hour on your clock.", 14f, dim))

        // Preview
        preview = DialView(this)
        val pw = (resources.displayMetrics.widthPixels * 0.62f).toInt()
        col.addView(preview, LinearLayout.LayoutParams(pw, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(12f)
            bottomMargin = dp(12f)
        })
        playBtn = button("Play one day") { if (preview.playing) preview.stop() else { preview.play(); playBtn.text = "Stop" } }
        preview.onPlayEnd = { playBtn.text = "Play one day" }
        col.addView(row(playBtn, button("Set as wallpaper") { setWallpaper() }))
        col.addView(label("When Android asks, choose \"Home and lock screens\". Some phones, including many Samsung models, only allow live wallpapers on the home screen.", 13f, dim))

        // Home screen widget
        col.addView(section("Home screen widget"))
        col.addView(label("Long-press an empty spot on your home screen, tap Widgets, and find Solar Clock. Make it taller than it is wide to add the sunrise and sunset row. Tap the widget to open these settings.", 13f, dim))
        col.addView(row(button("Add widget to home screen") { pinWidget() }))
        widgetStatus = label("", 13f, dim)
        col.addView(widgetStatus)
        fastSwitch = Switch(this).apply {
            text = "Update widget every minute"
            textSize = 16f
            setTextColor(ink)
            setPadding(0, dp(10f), 0, dp(10f))
            setOnCheckedChangeListener { _, checked -> if (!settingSwitch) onFastToggled(checked) }
        }
        col.addView(fastSwitch)

        // Location
        col.addView(section("Location"))
        val s = Prefs.load(this)
        nameIn = edit("Place name", s.name, false)
        latIn = edit("Latitude (north +)", String.format(Locale.US, "%.4f", s.lat), true)
        lonIn = edit("Longitude (east +, west -)", String.format(Locale.US, "%.4f", s.lon), true)
        col.addView(nameIn)
        col.addView(latIn)
        col.addView(lonIn)
        col.addView(row(button("Save location") { saveLocation() }, button("Use my location") { useDeviceLocation() }))
        col.addView(row(button("Reset to Roseburg") { resetLocation() }))

        // Display
        col.addView(section("Display"))
        col.addView(toggle("Show clock and date on the dial", Prefs.K_CLOCK, Prefs.DEF_CLOCK))
        col.addView(label("Off is recommended on the lock screen, which already shows the time.", 13f, dim))
        col.addView(toggle("Show sunrise and sunset row", Prefs.K_FOOTER, Prefs.DEF_FOOTER))
        col.addView(seek("Dial size", Prefs.K_SIZE, 50, 100, (Prefs.DEF_SIZE * 100).roundToInt()))
        col.addView(seek("Dial height on screen", Prefs.K_Y, 35, 75, (Prefs.DEF_Y * 100).roundToInt()))
    }

    override fun onResume() {
        super.onResume()
        refreshWidgetStatus()
        WidgetUpdater.scheduleNext(this)
    }

    override fun onPause() {
        super.onPause()
        WidgetUpdater.updateAll(this)   // push any setting changes to the widgets
    }

    private fun refreshWidgetStatus() {
        val wanted = WidgetUpdater.fastWanted(this)
        val allowed = WidgetUpdater.exactAllowed(this)
        settingSwitch = true
        fastSwitch.isChecked = wanted && allowed
        settingSwitch = false
        widgetStatus.text = when {
            !wanted -> "Every-minute updates are off. The widget updates about every 10 minutes, which uses the least battery."
            allowed -> "The widget updates every minute. Turn the switch off to go back to about every 10 minutes."
            else -> "The widget updates every minute while Solar Clock is your wallpaper, otherwise about every 10 minutes (an Android limit). Turn the switch on to allow alarms so it is every minute always."
        }
    }

    private fun onFastToggled(checked: Boolean) {
        prefs.edit().putBoolean(Prefs.K_WIDGET_FAST, checked).apply()
        if (checked && !WidgetUpdater.exactAllowed(this)) {
            requestExactAlarms()   // switch state is re-read in onResume after the user returns
        } else {
            WidgetUpdater.scheduleNext(this)
            refreshWidgetStatus()
        }
    }

    // ---------- UI helpers ----------

    private fun label(s: String, sp: Float, color: Int): TextView = TextView(this).apply {
        text = s
        textSize = sp
        setTextColor(color)
        typeface = lightFace
        setPadding(0, dp(4f), 0, dp(4f))
    }

    private fun section(s: String): TextView = label(s, 20f, ink).apply { setPadding(0, dp(24f), 0, dp(4f)) }

    private fun button(s: String, onClick: () -> Unit): Button = Button(this).apply {
        text = s
        isAllCaps = false
        setOnClickListener { onClick() }
    }

    private fun row(vararg views: View): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        views.forEachIndexed { i, v ->
            addView(v, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (i < views.size - 1) marginEnd = dp(8f)
            })
        }
    }

    private fun edit(hintText: String, value: String, numeric: Boolean): EditText = EditText(this).apply {
        hint = hintText
        setText(value)
        textSize = 16f
        setTextColor(Color.WHITE)
        setHintTextColor(Color.GRAY)
        inputType = if (numeric)
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        else
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
    }

    private fun toggle(title: String, key: String, def: Boolean): Switch = Switch(this).apply {
        text = title
        textSize = 16f
        setTextColor(ink)
        setPadding(0, dp(10f), 0, dp(10f))
        isChecked = prefs.getBoolean(key, def)
        setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean(key, checked).apply()
            preview.invalidate()
        }
    }

    private fun seek(title: String, key: String, lo: Int, hi: Int, recommended: Int): View {
        val lbl = label("", 15f, ink)
        val bar = SeekBar(this)
        bar.max = hi - lo
        bar.progress = (prefs.getFloat(key, recommended / 100f) * 100).roundToInt() - lo
        fun update() {
            lbl.text = "$title: ${bar.progress + lo}%   (recommended $recommended%)"
        }
        update()
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                update()
                prefs.edit().putFloat(key, (progress + lo) / 100f).apply()
                preview.invalidate()
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8f), 0, 0)
            addView(lbl)
            addView(bar)
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    // ---------- actions ----------

    private fun setWallpaper() {
        val intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
            .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(this, SolarWallpaperService::class.java))
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            try {
                startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
            } catch (e2: ActivityNotFoundException) {
                toast("This phone has no live wallpaper picker")
            }
        }
    }

    private fun pinWidget() {
        val mgr = AppWidgetManager.getInstance(this)
        if (mgr.isRequestPinAppWidgetSupported) {
            mgr.requestPinAppWidget(ComponentName(this, SolarWidgetProvider::class.java), null, null)
        } else {
            toast("Add it from your home screen's widget list")
        }
    }

    private fun requestExactAlarms() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        try {
            startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
        } catch (e: ActivityNotFoundException) {
            toast("Open Settings > Apps > Solar Clock > Alarms & reminders")
        }
    }

    private fun saveLocation() {
        val lat = latIn.text.toString().trim().replace(',', '.').toDoubleOrNull()
        val lon = lonIn.text.toString().trim().replace(',', '.').toDoubleOrNull()
        if (lat == null || lon == null || lat < -89.9 || lat > 89.9 || lon < -180.0 || lon > 180.0) {
            toast("Latitude must be -90 to 90 and longitude -180 to 180")
            return
        }
        storeLocation(nameIn.text.toString().trim(), lat, lon)
        toast("Location saved")
    }

    private fun storeLocation(name: String, lat: Double, lon: Double) {
        prefs.edit()
            .putString(Prefs.K_NAME, name)
            .putFloat(Prefs.K_LAT, lat.toFloat())
            .putFloat(Prefs.K_LON, lon.toFloat())
            .apply()
        nameIn.setText(name)
        latIn.setText(String.format(Locale.US, "%.4f", lat))
        lonIn.setText(String.format(Locale.US, "%.4f", lon))
        preview.invalidate()
    }

    private fun resetLocation() {
        storeLocation(Prefs.DEF_NAME, Prefs.DEF_LAT, Prefs.DEF_LON)
        toast("Reset to Roseburg")
    }

    private fun useDeviceLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), REQ_LOC)
            return
        }
        fetchLocation()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_LOC) return
        if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) fetchLocation()
        else toast("Location permission denied. You can still type coordinates.")
    }

    private fun applyLocation(loc: Location) {
        storeLocation("Current location", loc.latitude, loc.longitude)
        toast("Location updated")
    }

    @SuppressLint("MissingPermission")
    private fun fetchLocation() {
        val lm = getSystemService(LocationManager::class.java) ?: return
        val best = lm.getProviders(true)
            .mapNotNull { p -> try { lm.getLastKnownLocation(p) } catch (e: Exception) { null } }
            .maxByOrNull { it.time }
        if (best != null) {
            applyLocation(best)
            return
        }
        val provider = when {
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            else -> {
                toast("Location is turned off on this phone")
                return
            }
        }
        toast("Finding your location…")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            lm.getCurrentLocation(provider, null, mainExecutor) { loc ->
                if (loc != null) applyLocation(loc) else toast("Couldn't get a location fix")
            }
        } else {
            requestSingleLegacy(lm, provider)
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun requestSingleLegacy(lm: LocationManager, provider: String) {
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) = applyLocation(location)
            @Deprecated("Deprecated in API 29")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }
        lm.requestSingleUpdate(provider, listener, Looper.getMainLooper())
    }

    companion object {
        private const val REQ_LOC = 42
    }
}
