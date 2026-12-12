# Solar Clock (Android live wallpaper)

A 24 hour dial for the lock screen. The sun sits at the top at true solar noon (highest in your sky)
and at the bottom at solar midnight. Your clock's hours are marked where the sun actually is at each hour,
the ring is colored by daylight and twilight, a dashed horizon line shows today's day length,
and the moon rides an inner track with its current phase. Redraws once a minute.

Android 8.0+ (minSdk 26). No third party libraries.

## Build option A: GitHub (no install needed)
1. Create an empty GitHub repo and push this folder to its `main` branch.
2. The "Build APK" workflow runs automatically (Actions tab).
3. On your phone open the repo's Releases page, tap "Latest build", download `SolarClock.apk`, install
   (allow "Install unknown apps" for your browser when asked).

## Build option B: Android Studio
Open this folder in Android Studio, let it sync, plug in the phone, press Run.

## Put it on the lock screen
Open Solar Clock, tap "Set as wallpaper", then "Set wallpaper" and choose "Home and lock screens".
Some phones, including many Samsung models, only allow live wallpapers on the home screen.

## Settings (in the app)
- Location: typed coordinates or "Use my location". Default Roseburg, OR (43.2165, -123.3417).
- Show clock and date on the dial: off by default, since the lock screen draws its own clock.
- Show sunrise and sunset row: on by default.
- Dial size (recommended 86% of screen width) and dial height (recommended 56% down the screen).
- "Play one day" runs a 24 hour time-lapse in the preview (one minute per day).

## Files
- `SolarMath.kt`: sun and moon positions, hour angle, sunrise/sunset (SunCalc / Meeus low precision).
- `DialRenderer.kt`: draws the dial on any Canvas.
- `SolarWallpaperService.kt`: the live wallpaper engine.
- `SettingsActivity.kt`, `DialView.kt`: settings screen with live preview.

`app/debug.keystore` is a throwaway debug key (password `android`) so builds from different machines
install over each other. Don't use it for a Play Store release.
