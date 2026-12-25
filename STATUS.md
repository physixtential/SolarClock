---
name: Solar Clock
summary: Lock screen dial that follows the sun and moon, as an Android app and a web page
state: version 2.0 built and tested, waiting to be merged and tried on the phone
updated: 2026-12-25
live: https://claude.ai/artifact/4gN9kX9z7SGuUNX6E6X7aD
next: Merge claude/next-2027 into main, install the new APK, and look at it on the lock screen
---
# Status

**Where it stands.** Version 2.0 is on the branch `claude/next-2027`. The web page is
already updated. `main` still has version 1, so the phone's download is still version 1.

**New in 2.0**

- Sun and moon positions good to a hundredth of a degree, checked against astropy.
- Moonrise and moonset, twilight, golden hour, moon phases, equinoxes and solstices.
- On the dial: time left to sunset or sunrise, the year's range of sunsets, the hours the
  moon is up, and the moon tilted as it looks in the sky.
- In the app: times for any date, "Play one year", the year chart, time zones and place
  search for faraway places, sunset and full moon reminders.
- A slim one-row widget, a simpler small dial, and a proper app icon.

**Next**

1. Merge and install. Things only a real phone can show: the lock screen, the widgets on
   your launcher, whether a reminder arrives on time, battery use.
2. If you like it on the phone, consider a Play Store listing. That needs a real signing key.

**Not checked.** Nothing here has run on a real phone or an emulator. The app's screen,
drawing, reminders and widgets were tested on a simulated Android 15 (Robolectric). "Find
coordinates by name" needs Google's place search, which the simulation doesn't have.

**Resume with Claude.** "Read STATUS.md in physixtential/solarclock and carry on with the
first item under Next."

## Log

- 2026-12-25: version 2.0.
- 2026-12-21: clock and date removed from the dial, they covered the lock screen's own.
- 2026-12-12: first version, wallpaper and widget.
