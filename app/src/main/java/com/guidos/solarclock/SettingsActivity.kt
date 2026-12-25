package com.guidos.solarclock

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.DatePickerDialog
import android.app.WallpaperManager
import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

class SettingsActivity : Activity() {

    private lateinit var preview: DialView
    private lateinit var nameIn: EditText
    private lateinit var latIn: EditText
    private lateinit var lonIn: EditText
    private lateinit var zoneIn: AutoCompleteTextView
    private lateinit var playBtn: Button
    private lateinit var yearBtn: Button
    private lateinit var dayTitle: TextView
    private lateinit var table: LinearLayout
    private lateinit var yearView: YearView
    private lateinit var sunsetSwitch: Switch
    private lateinit var fullSwitch: Switch
    private var asked: String? = null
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
        playBtn = button(PLAY_DAY) { play(DialView.Run.DAY) }
        yearBtn = button(PLAY_YEAR) { play(DialView.Run.YEAR) }
        preview.onPlayEnd = { showPlay() }
        col.addView(row(playBtn, yearBtn))
        col.addView(row(button("Set as wallpaper") { setWallpaper() }))
        col.addView(label("When Android asks, choose \"Home and lock screens\". Some phones, including many Samsung models, only allow live wallpapers on the home screen.", 13f, dim))

        // The day's times, for today or any date
        dayTitle = section("Today")
        col.addView(dayTitle)
        table = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(table)
        col.addView(row(button("Day before") { showDay(preview.shiftDays - 1) }, button("Pick a date") { pickDate() }, button("Day after") { showDay(preview.shiftDays + 1) }))

        // The year
        col.addView(section("The year here"))
        yearView = YearView(this)
        col.addView(yearView)
        col.addView(label("A column for each day, midnight at the top and bottom. Blue is daylight, orange is golden hour, black is a dark sky. Steps are clock changes.", 13f, dim))

        // Reminders
        col.addView(section("Reminders"))
        sunsetSwitch = remindSwitch("Before sunset", Prefs.K_REMIND_SUNSET)
        col.addView(sunsetSwitch)
        col.addView(leadBar())
        fullSwitch = remindSwitch("On the evening of a full moon", Prefs.K_REMIND_FULL)
        col.addView(fullSwitch)

        // Home screen widgets
        col.addView(section("Home screen widgets"))
        col.addView(label("The dial, or a slim bar one row high. You can also long-press an empty spot on your home screen, tap Widgets, and find Solar Clock. Make the dial taller than it is wide to add the sunrise and sunset row. Tap a widget to open this screen.", 13f, dim))
        col.addView(row(button("Add the dial") { pinWidget(SolarWidgetProvider::class.java) }, button("Add the slim bar") { pinWidget(StripWidgetProvider::class.java) }))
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
        zoneIn = AutoCompleteTextView(this).apply {
            hint = "Time zone (empty: this phone's)"
            setText(s.zone)
            textSize = 16f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            threshold = 2
            setAdapter(ArrayAdapter(this@SettingsActivity, android.R.layout.simple_dropdown_item_1line, TimeZone.getAvailableIDs().filter { "/" in it }))
        }
        col.addView(row(button("Use my location") { useDeviceLocation() }, button("Reset to Roseburg") { resetLocation() }))
        col.addView(nameIn)
        col.addView(row(button("Find coordinates by name") { findPlace() }))
        col.addView(latIn)
        col.addView(lonIn)
        col.addView(zoneIn)
        col.addView(label("The hours round the dial use this time zone. Type a city, like Tokyo, and pick it from the list.", 13f, dim))
        col.addView(row(button("Save location") { saveLocation() }))

        // Display
        col.addView(section("Display"))
        col.addView(toggle("Sunrise and sunset row", Prefs.K_FOOTER, Prefs.DEF_FOOTER))
        col.addView(toggle("Moonrise and moonset row (wallpaper)", Prefs.K_MOON_ROW, false))
        col.addView(toggle("Time left to sunset or sunrise", Prefs.K_NEXT, true))
        col.addView(toggle("How far your clock is from solar time", Prefs.K_DIFF, true))
        col.addView(toggle("Height and bearing of the sun, moon lit", Prefs.K_NUMBERS, true))
        col.addView(toggle("Marks for the year's earliest and latest sunset", Prefs.K_RANGE, true))
        col.addView(seek("Dial size", Prefs.K_SIZE, 50, 100, (Prefs.DEF_SIZE * 100).roundToInt()))
        col.addView(seek("Dial height on screen", Prefs.K_Y, 35, 75, (Prefs.DEF_Y * 100).roundToInt()))
    }

    private val minute = object : Runnable {
        override fun run() {
            showDay(preview.shiftDays)
            preview.postDelayed(this, 60_000L - System.currentTimeMillis() % 60_000L + 50L)
        }
    }

    override fun onResume() {
        super.onResume()
        refreshWidgetStatus()
        WidgetUpdater.scheduleNext(this)
        minute.run()
    }

    override fun onPause() {
        super.onPause()
        preview.removeCallbacks(minute)
        WidgetUpdater.updateAll(this)   // push any setting changes to the widgets
        Reminders.schedule(this)
    }

    // ---------- the dial's time-lapses and the day's times ----------

    private fun play(run: DialView.Run) {
        if (preview.playing == run) preview.stop() else preview.play(run)
        showPlay()
    }

    private fun showPlay() {
        playBtn.text = if (preview.playing == DialView.Run.DAY) "Stop" else PLAY_DAY
        yearBtn.text = if (preview.playing == DialView.Run.YEAR) "Stop" else PLAY_YEAR
    }

    private fun showDay(shift: Int) {
        preview.shiftDays = shift
        val t = preview.moment()
        val s = Prefs.load(this)
        yearView.moment = t
        val date = DateFormat.getLongDateFormat(this).apply { timeZone = SkyText.zone(s) }
        dayTitle.text = if (shift == 0) "Today" else date.format(Date(t))
        table.removeAllViews()
        for ((what, value) in DayTable.rows(this, t, s)) {
            val name = label(what, 15f, dim)
            val text = label(value, 15f, ink)
            table.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f))
                addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 3f))
            })
        }
    }

    private fun pickDate() {
        val zone = SkyText.zone(Prefs.load(this))
        val c = Calendar.getInstance(zone).apply { timeInMillis = preview.moment() }
        DatePickerDialog(this, { _, y, m, d ->
            val now = Calendar.getInstance(zone)
            val then = Calendar.getInstance(zone).apply { set(y, m, d) }
            showDay(((then.timeInMillis - now.timeInMillis) / SolarMath.DAY_MS).roundToInt())
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
    }

    // ---------- reminders ----------

    private fun remindSwitch(title: String, key: String): Switch = Switch(this).apply {
        text = title
        textSize = 16f
        setTextColor(ink)
        setPadding(0, dp(10f), 0, dp(10f))
        isChecked = prefs.getBoolean(key, false) && Reminders.allowed(this@SettingsActivity)
        setOnCheckedChangeListener { _, on ->
            prefs.edit().putBoolean(key, on).apply()
            if (on && !Reminders.allowed(this@SettingsActivity) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                asked = key
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTE)
            } else Reminders.schedule(this@SettingsActivity)
        }
    }

    private fun leadBar(): View {
        val lbl = label("", 15f, ink)
        val bar = SeekBar(this)
        bar.max = (LEAD_MAX - LEAD_MIN) / LEAD_STEP
        bar.progress = (prefs.getInt(Prefs.K_REMIND_LEAD, Prefs.DEF_REMIND_LEAD) - LEAD_MIN) / LEAD_STEP
        fun minutes() = LEAD_MIN + bar.progress * LEAD_STEP
        lbl.text = "${minutes()} minutes before"
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                lbl.text = "${minutes()} minutes before"
                prefs.edit().putInt(Prefs.K_REMIND_LEAD, minutes()).apply()
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) = Reminders.schedule(this@SettingsActivity)
        })
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(lbl)
            addView(bar)
        }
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

    private fun pinWidget(kind: Class<*>) {
        val mgr = AppWidgetManager.getInstance(this)
        if (mgr.isRequestPinAppWidgetSupported) {
            mgr.requestPinAppWidget(ComponentName(this, kind), null, null)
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
        val lat = latIn.text.toString().replace(',', '.').toDoubleOrNull()
        val lon = lonIn.text.toString().replace(',', '.').toDoubleOrNull()
        val zone = zoneIn.text.toString().trim()
        when {
            lat == null || lat < -89.9 || lat > 89.9 || lon == null || lon < -180 || lon > 180 -> toast("Check the coordinates")
            zone.isNotEmpty() && zone !in TimeZone.getAvailableIDs() -> toast("Pick a time zone from the list, or leave it empty")
            else -> {
                storeLocation(nameIn.text.toString().trim(), lat, lon, zone)
                toast("Location saved")
            }
        }
    }

    private fun storeLocation(name: String, lat: Double, lon: Double, zone: String) {
        prefs.edit()
            .putString(Prefs.K_NAME, name)
            .putFloat(Prefs.K_LAT, lat.toFloat())
            .putFloat(Prefs.K_LON, lon.toFloat())
            .putString(Prefs.K_ZONE, zone)
            .apply()
        nameIn.setText(name)
        latIn.setText(String.format(Locale.US, "%.4f", lat))
        lonIn.setText(String.format(Locale.US, "%.4f", lon))
        zoneIn.setText(zone)
        showDay(0)
        Reminders.schedule(this)
    }

    private fun resetLocation() {
        storeLocation(Prefs.DEF_NAME, Prefs.DEF_LAT, Prefs.DEF_LON, "")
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
        if (requestCode == REQ_NOTE) {
            if (Reminders.allowed(this)) Reminders.schedule(this)
            else {
                (if (asked == Prefs.K_REMIND_FULL) fullSwitch else sunsetSwitch).isChecked = false
                toast("Android is blocking notifications. Allow them in Settings > Apps > Solar Clock.")
            }
            return
        }
        if (requestCode != REQ_LOC) return
        if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) fetchLocation()
        else toast("Location permission denied. You can still type coordinates.")
    }

    private fun applyLocation(loc: Location) {
        storeLocation("Current location", loc.latitude, loc.longitude, "")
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

    /** Looks the typed name up with Android's place search, which needs a connection. */
    private fun findPlace() {
        val name = nameIn.text.toString().trim()
        if (name.isEmpty()) return toast("Type a place name first")
        if (!Geocoder.isPresent()) return toast("This phone has no place search. Type the coordinates instead.")
        Thread {
            @Suppress("DEPRECATION")
            val found = try { Geocoder(this).getFromLocationName(name, 1)?.firstOrNull() } catch (e: Exception) { null }
            runOnUiThread {
                if (found == null) toast("Couldn't find \"$name\"")
                else {
                    latIn.setText(String.format(Locale.US, "%.4f", found.latitude))
                    lonIn.setText(String.format(Locale.US, "%.4f", found.longitude))
                    toast("Found it. Check the time zone, then save.")
                }
            }
        }.start()
    }

    companion object {
        private const val REQ_LOC = 42
        private const val REQ_NOTE = 43
        private const val PLAY_DAY = "Play one day"
        private const val PLAY_YEAR = "Play one year"
        private const val LEAD_MIN = 10
        private const val LEAD_MAX = 120
        private const val LEAD_STEP = 5
    }
}
