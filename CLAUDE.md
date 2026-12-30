# Solar Clock

Android live wallpaper and widgets, plus a web page with the same dial. Start with
`STATUS.md` (where things stand), then `README.md` (what it does, how to build).

## Rules that keep it right

- The astronomy exists twice: `SolarMath.kt` + `SkyEvents.kt`, and `web/solar.js`. Change
  both, then run `./gradlew testDebugUnitTest` and `node tools/check_web.js`. Both read the
  reference in `app/src/test/resources`, made by `tools/make_fixtures.py` from astropy.
  Never edit those files by hand or loosen a limit to make a test pass.
- The dial is drawn twice too: `DialRenderer.kt` and `drawDial` in `web/index.html`. Keep
  them looking the same.
- After changing the look, run the tests and look at `app/build/renders/*.png`. If the
  widget or strip changed, copy `preview_dial.png` and `preview_strip.png` from there into
  `app/src/main/res/drawable-nodpi`.
- The app has no libraries and no internet permission. Keep it that way (tests may use both).
- The dial must not show the time of day in large type: it sat on top of the lock screen's
  own clock, and was removed on 2026-12-21 for that reason.
- Writing: no em dashes anywhere. Plain words, sentence case.

## Builds

Android SDK platform 35, build tools 35, JDK 17 or later (21 to run the drawing tests).
A push to `main` publishes the APK to the "latest" release, so merge only what is ready to
install. Pushes to other branches build and test without publishing.

The web page is a private artifact, slug `1dca752b-8815-487e-895e-51c43f20c6be`: update that
one (files `index.html` and `solar.js`), don't create another.

## Wrapping up

When the owner says "wrap up", and at the end of a longer stretch of work: bring `STATUS.md` up to date, commit and push to a branch.
Then update this project's record in the owner's private Claude artifact "Project hub", document `projects/solar-clock`: `next`, `state`,
`updated` (the date) and one line in `log`. Say so if you cannot reach it.
