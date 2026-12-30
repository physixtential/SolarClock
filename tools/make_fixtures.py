#!/usr/bin/env python3
"""Reference sky positions and events for the tests, from astropy.

    pip install astropy
    python3 tools/make_fixtures.py

Writes app/src/test/resources/positions.csv, events.csv and phases.csv, which the
Kotlin tests and tools/check_web.js both read. Uses astropy's built-in ephemeris (no
download): the Sun to better than an arcsecond, the Moon to a few arcseconds. Run it
again only to change what is tested.
"""
import csv
import os
import warnings

import numpy as np
from astropy import units as u
from astropy.coordinates import AltAz, EarthLocation, GCRS, GeocentricTrueEcliptic, TETE, get_body
from astropy.time import Time
from astropy.utils import iers

iers.conf.auto_download = False
iers.conf.iers_degraded_accuracy = "warn"
warnings.filterwarnings("ignore")

OUT = os.path.join(os.path.dirname(__file__), "..", "app", "src", "test", "resources")
PLACES = [("Roseburg", 43.2165, -123.3417), ("London", 51.5074, -0.1278), ("Quito", -0.1807, -78.4678),
          ("Sydney", -33.8688, 151.2093), ("Tromso", 69.6492, 18.9553), ("Honolulu", 21.3069, -157.8583)]
MS = 1000.0


def ms(t):
    return int(round((t.utc.unix) * MS))


def alt(body, t, where):
    """Topocentric altitude of the centre, no refraction, degrees."""
    frame = AltAz(obstime=t, location=where, pressure=0 * u.hPa)
    return get_body(body, t, where).transform_to(frame).alt.deg


def positions():
    rng = np.random.default_rng(2027)
    with open(os.path.join(OUT, "positions.csv"), "w", newline="") as f:
        w = csv.writer(f, lineterminator="\n")
        w.writerow("place,lat,lon,ms,sun_alt,sun_az,sun_dec,moon_alt,moon_az,moon_dec,moon_lit".split(","))
        for name, lat, lon in PLACES:
            where = EarthLocation(lat=lat * u.deg, lon=lon * u.deg)
            t = Time("2025-01-01T00:00:00") + np.sort(rng.uniform(0, 5 * 365.25, 40)) * u.day
            frame = AltAz(obstime=t, location=where, pressure=0 * u.hPa)
            s, m = get_body("sun", t, where), get_body("moon", t, where)
            sa, ma = s.transform_to(frame), m.transform_to(frame)
            gs, gm = get_body("sun", t).transform_to(TETE(obstime=t)), get_body("moon", t).transform_to(TETE(obstime=t))
            elong = gs.separation(gm).rad
            i = np.arctan2(gs.distance.km * np.sin(elong), gm.distance.km - gs.distance.km * np.cos(elong))
            lit = (1 + np.cos(i)) / 2
            for k in range(len(t)):
                w.writerow([name, lat, lon, ms(t[k])] + [f"{v:.4f}" for v in (
                    sa.alt.deg[k], sa.az.deg[k], gs.dec.deg[k], ma.alt.deg[k], ma.az.deg[k], gm.dec.deg[k], lit[k])])


def crossings(body, where, t0, days, level):
    """Times when the altitude passes level(t): (time, +1 rising or -1 setting)."""
    t = t0 + np.arange(0, days, 1 / 144) * u.day
    y = alt(body, t, where) - level(t)
    out = []
    for k in np.flatnonzero(np.sign(y[1:]) != np.sign(y[:-1])):
        a, b, ya = t[k], t[k + 1], y[k]
        for _ in range(22):
            c = a + (b - a) / 2
            yc = float(alt(body, c, where) - level(c))
            if (yc > 0) == (ya > 0):
                a, ya = c, yc
            else:
                b = c
        out.append((a, 1 if y[k + 1] > y[k] else -1))
    return out


def moon_level(t):
    """Upper limb on the horizon with 34' of refraction; altitudes here are topocentric."""
    d = get_body("moon", t).distance.km
    return -34 / 60 - np.degrees(np.arcsin(1737.4 / d))


def events():
    levels = {"rise_set": -0.8333, "golden_high": 6.0, "golden_low": -4.0, "civil": -6.0, "nautical": -12.0, "astro": -18.0}
    dates = ["2026-01-10", "2026-03-20", "2026-06-21", "2026-09-05", "2026-12-21", "2027-08-02"]
    with open(os.path.join(OUT, "events.csv"), "w", newline="") as f:
        w = csv.writer(f, lineterminator="\n")
        w.writerow("place,lat,lon,from_ms,to_ms,event,direction,ms".split(","))
        for name, lat, lon in PLACES:
            where = EarthLocation(lat=lat * u.deg, lon=lon * u.deg)
            for d in dates:
                # The day the app would show: solar midnight to solar midnight, roughly.
                t0 = Time(d + "T00:00:00") - lon / 360 * u.day
                span = [name, lat, lon, ms(t0), ms(t0 + 1 * u.day)]
                for event, level in levels.items():
                    for t, way in crossings("sun", where, t0, 1, lambda _: level):
                        w.writerow(span + [event, way, ms(t)])
                for t, way in crossings("moon", where, t0, 1, moon_level):
                    w.writerow(span + ["moon", way, ms(t)])


def longitude(body, t):
    return get_body(body, t).transform_to(GeocentricTrueEcliptic(equinox=t, obstime=t)).lon.deg


def roots(f, t0, days, step):
    t = t0 + np.arange(0, days, step) * u.day
    y = (f(t) + 180) % 360 - 180
    out = []
    for k in np.flatnonzero((y[:-1] < 0) & (y[1:] >= 0) & (y[1:] - y[:-1] < 180)):
        a, b = t[k], t[k + 1]
        for _ in range(24):
            c = a + (b - a) / 2
            if (f(c) + 180) % 360 - 180 < 0:
                a = c
            else:
                b = c
        out.append(a)
    return out


def phases():
    with open(os.path.join(OUT, "phases.csv"), "w", newline="") as f:
        w = csv.writer(f, lineterminator="\n")
        w.writerow(["what", "ms"])
        t0 = Time("2026-01-01T00:00:00")
        for deg, name in ((0, "new"), (90, "first"), (180, "full"), (270, "last")):
            for t in roots(lambda t: longitude("moon", t) - longitude("sun", t) - deg, t0, 730, 0.5):
                w.writerow([name, ms(t)])
        for deg, name in ((0, "march"), (90, "june"), (180, "september"), (270, "december")):
            for t in roots(lambda t: longitude("sun", t) - deg, t0, 1826, 2):
                w.writerow([name, ms(t)])


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    positions()
    events()
    phases()
