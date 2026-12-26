# Solar Clock

A 24 hour dial for the lock screen. The sun sits at the top at true solar noon (highest in
your sky) and at the bottom at solar midnight. The ring has the color of the sky at every
hour, the numbers show where the sun is at each hour of your clock, and the moon rides an
inner track with its phase, tilted the way you would see it.

![The dial on a winter evening and in April in Oregon, and at midnight in June in Tromsø](docs/dial.png)

- **Android app** (`app/`): live wallpaper, a dial widget, a slim one-row widget, a day
  planner, the year at a glance, optional sunset and full moon reminders. Android 8.0+, no
  third party libraries. Nothing leaves the phone, except a place name if you search for one.
- **Web page** (`web/`): the same dial, which you can drag, plus the day's times and a chart
  of the year. [Private page](https://claude.ai/artifact/4gN9kX9z7SGuUNX6E6X7aD).

## Reading the dial

| | |
|---|---|
| Ring | Sky color at that hour: night, twilight, golden hour, day |
| Dashed line | The horizon. The sun is up while it is above this line |
| Warm arcs with a dot | How far sunrise and sunset move over the year, and where they are today |
| Inner circle | The moon's track, brighter over the hours the moon is up |
| Middle | Solar time, time left to sunset or sunrise, how far your clock is from the sun |

## Install

**From GitHub:** open the repo's Releases page on the phone, tap "Latest build", download
`SolarClock.apk` and install it (allow "Install unknown apps" for your browser when asked).
Every push to `main` rebuilds it.

**From Android Studio:** open this folder, let it sync, plug in the phone, press Run.

Then open Solar Clock, tap "Set as wallpaper", and choose "Home and lock screens". Some
phones, including many Samsung models, only allow live wallpapers on the home screen.

If the icons at the bottom of your home screen cover the row of times, as on the left below,
set "Dial height on screen" to about 51.

![On an Android 14 phone: as the wallpaper, as two widgets, and the year in the app](docs/phone.png)

## Widgets

Long-press the home screen, tap Widgets, find Solar Clock, or add them from the app.

![The slim widget](docs/strip.png)

The dial grows with its box: small shows the time and the countdown, taller than wide adds
the sunrise and sunset row. Widgets refresh every minute while Solar Clock is the wallpaper
or if you allow "Alarms & reminders", otherwise about every 10 minutes (an Android limit).
Nothing runs while the screen is off.

## How accurate it is

Measured against [astropy](https://www.astropy.org) for six places from the equator to
Tromsø, by the tests in this repo:

| | Worst error | In version 1 |
|---|---|---|
| Sunrise, sunset, twilight, golden hour | 2.4 s (Tromsø 5.1 s) | 87 s (Tromsø 236 s), sunrise and sunset only |
| Moonrise and moonset | 16 s | not shown |
| Height of the sun | 0.008° | 0.22° |
| Height of the moon | 0.011° | 3.1° |

These are times for a flat horizon and average air. Hills, buildings and weather move real
sunsets by minutes.

![Daylight through the year in Roseburg](docs/year.png)

## Work on it

    ./gradlew testDebugUnitTest      accuracy, drawing, reminders, widgets, the app screen
    ./gradlew assembleDebug          the APK, in app/build/outputs/apk/debug
    node tools/check_web.js          the web page's astronomy against the same reference
    node tools/check_page.js         the web page used like a person would (needs playwright)

The drawing tests save pictures to `app/build/renders`: look at them after changing the dial.

- `SolarMath.kt`: where the sun and moon are (Meeus). `SkyEvents.kt`: when things happen.
- `DialRenderer.kt`: draws the dial and the slim bar on any canvas. `YearView.kt`: the year.
- `Sky.kt`: sky colors, times and words. `DayTable.kt`: the day's times for the app screen.
- `SolarWallpaperService.kt`, `SolarWidgetProvider.kt`, `WidgetUpdater.kt`, `Reminders.kt`.
- `SettingsActivity.kt`, `DialView.kt`: the app screen and its preview.
- `web/solar.js`: the same astronomy in JavaScript. `web/index.html`: the page.
- `tools/make_fixtures.py`: rebuilds the astropy reference in `app/src/test/resources`.

`app/debug.keystore` is a throwaway debug key (password `android`) so builds from different
machines install over each other. Don't use it for a Play Store release.
