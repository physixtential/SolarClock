// Where the Sun and Moon are, and when things happen. The same formulas as SolarMath.kt and
// SkyEvents.kt in the Android app (Meeus, "Astronomical Algorithms", chapters 25 and 47), and
// checked against the same astropy reference by tools/check_web.js. Angles in radians.
const Solar = (() => {
  'use strict';
  const { PI, sin, cos, tan, asin, acos, atan2, abs, sqrt, min, max } = Math;
  const RAD = PI / 180, DAY = 86400000, J2000 = 946728000000, EARTH = 6371, AU = 149597870.7, DELTA_T = 69.2 / 86400;
  // Multiples of the Moon's elongation, Sun's anomaly, Moon's anomaly and argument of latitude,
  // then millionths of a degree of longitude and metres of distance.
  const LON = [0,0,1,0,6288774,-20905355, 2,0,-1,0,1274027,-3699111, 2,0,0,0,658314,-2955968, 0,0,2,0,213618,-569925,
    0,1,0,0,-185116,48888, 0,0,0,2,-114332,-3149, 2,0,-2,0,58793,246158, 2,-1,-1,0,57066,-152138, 2,0,1,0,53322,-170733,
    2,-1,0,0,45758,-204586, 0,1,-1,0,-40923,-129620, 1,0,0,0,-34720,108743, 0,1,1,0,-30383,104755, 2,0,0,-2,15327,10321,
    0,0,1,2,-12528,0, 0,0,1,-2,10980,79661, 4,0,-1,0,10675,-34782, 0,0,3,0,10034,-23210, 4,0,-2,0,8548,-21636,
    2,1,-1,0,-7888,24208, 2,1,0,0,-6766,30824, 1,0,-1,0,-5163,-8379, 1,1,0,0,4987,-16675, 2,-1,1,0,4036,-12831,
    2,0,2,0,3994,-10445, 4,0,0,0,3861,-11650, 2,0,-3,0,3665,14403, 0,1,-2,0,-2689,-7003, 2,0,-1,2,-2602,0,
    2,-1,-2,0,2390,10056, 1,0,1,0,-2348,6322, 2,-2,0,0,2236,-9884];
  const LAT = [0,0,0,1,5128122, 0,0,1,1,280602, 0,0,1,-1,277693, 2,0,0,-1,173237, 2,0,-1,1,55413, 2,0,-1,-1,46271,
    2,0,0,1,32573, 0,0,2,1,17198, 2,0,1,-1,9266, 0,0,2,-1,8822, 2,-1,0,-1,8216, 2,0,-2,-1,4324, 2,0,1,1,4200,
    2,1,0,-1,-3359, 2,-1,-1,1,2463, 2,-1,0,1,2211, 2,-1,-1,-1,2065, 0,1,-1,-1,-1870, 4,0,-1,-1,1828, 0,1,0,1,-1794,
    0,0,0,3,-1749, 0,1,-1,1,-1565, 1,0,0,1,-1491, 0,1,1,1,-1475, 0,1,1,-1,-1410, 0,1,0,-1,-1344, 1,0,0,-1,-1335];

  const wrap = a => { a = (a + PI) % (2 * PI); return (a < 0 ? a + 2 * PI : a) - PI; };
  const centuries = ms => ((ms - J2000) / DAY + DELTA_T) / 36525;
  const node = t => RAD * (125.04 - 1934.136 * t);
  const wobble = t => RAD * -0.00478 * sin(node(t));
  const tiltAt = t => RAD * (23.4392911 - 0.0130042 * t + 0.00256 * cos(node(t)));
  function body(ms, lonDeg, t, lon, lat, dist) {
    const eps = tiltAt(t), ra = atan2(sin(lon) * cos(eps) - tan(lat) * sin(eps), cos(lon));
    const star = RAD * ((280.46061837 + 360.98564736629 * ((ms - J2000) / DAY)) % 360) + wobble(t) * cos(eps);
    return { ha: wrap(star + RAD * lonDeg - ra), dec: asin(sin(lat) * cos(eps) + cos(lat) * sin(eps) * sin(lon)), ra, lon, dist };
  }
  function sun(ms, lonDeg) {
    const t = centuries(ms), m = RAD * (357.52911 + 35999.05029 * t - 0.0001537 * t * t), e = 0.016708634 - 0.000042037 * t;
    const c = RAD * ((1.914602 - 0.004817 * t) * sin(m) + (0.019993 - 0.000101 * t) * sin(2 * m) + 0.000289 * sin(3 * m));
    const lon = RAD * (280.46646 + 36000.76983 * t + 0.0003032 * t * t - 0.00569) + c + wobble(t);
    return body(ms, lonDeg, t, lon, 0, AU * 1.000001018 * (1 - e * e) / (1 + e * cos(m + c)));
  }
  function moon(ms, lonDeg) {
    const t = centuries(ms), l = 218.3164477 + 481267.88123421 * t - 0.0015786 * t * t;
    const d = RAD * (297.8501921 + 445267.1114034 * t - 0.0018819 * t * t), m = RAD * (357.5291092 + 35999.0502909 * t - 0.0001536 * t * t);
    const mp = RAD * (134.9633964 + 477198.8675055 * t + 0.0087414 * t * t), f = RAD * (93.272095 + 483202.0175233 * t - 0.0036539 * t * t);
    const e = 1 - 0.002516 * t; let sl = 0, sr = 0, sb = 0;
    for (let i = 0; i < LON.length; i += 6) {
      const a = LON[i] * d + LON[i + 1] * m + LON[i + 2] * mp + LON[i + 3] * f, k = e ** abs(LON[i + 1]);
      sl += k * LON[i + 4] * sin(a); sr += k * LON[i + 5] * cos(a);
    }
    for (let i = 0; i < LAT.length; i += 5) sb += e ** abs(LAT[i + 1]) * LAT[i + 4] * sin(LAT[i] * d + LAT[i + 1] * m + LAT[i + 2] * mp + LAT[i + 3] * f);
    const lr = RAD * l, a1 = RAD * (119.75 + 131.849 * t);
    sl += 3958 * sin(a1) + 1962 * sin(lr - f) + 318 * sin(RAD * (53.09 + 479264.29 * t));
    sb += -2235 * sin(lr) + 382 * sin(RAD * (313.45 + 481266.484 * t)) + 175 * (sin(a1 - f) + sin(a1 + f)) + 127 * sin(lr - mp) - 115 * sin(lr + mp);
    return body(ms, lonDeg, t, RAD * (l + sl * 1e-6) + wobble(t), RAD * sb * 1e-6, 385000.56 + sr * 1e-3);
  }
  const altitude = (ha, dec, phi) => asin(max(-1, min(1, sin(phi) * sin(dec) + cos(phi) * cos(dec) * cos(ha))));
  // As seen from the ground instead of the Earth's centre, without refraction.
  const altitudeSeen = (b, phi) => { const a = altitude(b.ha, b.dec, phi); return atan2(sin(a) - EARTH / b.dist, cos(a)); };
  const azimuth = (ha, dec, phi) => atan2(sin(ha), cos(ha) * sin(phi) - tan(dec) * cos(phi));    // from south, west positive
  const hourAngleAt = (h, dec, phi) => { const c = (sin(h) - sin(phi) * sin(dec)) / (cos(phi) * cos(dec)); return abs(c) > 1 ? null : acos(c); };
  function moonFace(s, m, phi) {
    const dra = s.ra - m.ra, x = sin(s.dec) * sin(m.dec) + cos(s.dec) * cos(m.dec) * cos(dra);
    const i = atan2(s.dist * sqrt(max(0, 1 - x * x)), m.dist - s.dist * x);
    const limb = atan2(cos(s.dec) * sin(dra), sin(s.dec) * cos(m.dec) - cos(s.dec) * sin(m.dec) * cos(dra));
    const zenith = atan2(sin(m.ha), tan(phi) * cos(m.dec) - sin(m.dec) * cos(m.ha));
    return { lit: (1 + cos(i)) / 2, tilt: wrap(-(limb - zenith) - PI / 2) };
  }

  // Heights of the Sun's centre, degrees.
  const LEVEL = { horizon: -0.8333, goldenHigh: 6, goldenLow: -4, civil: -6, nautical: -12, astro: -18 };
  function crossings(ts, ys, level, f, found) {
    for (let i = 1; i < ts.length; i++) {
      const rising = ys[i - 1] < level; if ((ys[i] < level) === rising) continue;
      let lo = ts[i - 1], hi = ts[i];
      while (hi - lo > 200) { const mid = (lo + hi) / 2; if ((f(mid) < level) === rising) lo = mid; else hi = mid; }
      found(Math.round((lo + hi) / 2), rising);
    }
  }
  function transit(t, ha, lon) { for (let k = 0; k < 3; k++) t -= wrap(sun(t, lon).ha - ha) / (2 * PI) * DAY; return Math.round(t); }
  // The day around the solar noon nearest to ms, from solar midnight to solar midnight.
  function day(ms, lat, lon) {
    const phi = lat * RAD, height = t => altitudeSeen(sun(t, lon), phi) / RAD, STEP = 15 * 60000;
    const noon = transit(ms - sun(ms, lon).ha / (2 * PI) * DAY, 0, lon), start = transit(noon - DAY / 2, -PI, lon), end = transit(noon + DAY / 2, PI, lon);
    const from = start - 30 * 60000, ts = Array.from({ length: Math.floor((end - from) / STEP + 3) }, (_, i) => from + i * STEP), ys = ts.map(height);
    const d = { lat, lon, start, noon, end, noonAlt: height(noon), up: {}, down: {} };
    for (const k in LEVEL) {
      d.up[k] = d.down[k] = null; if (d.noonAlt < LEVEL[k]) continue;
      crossings(ts, ys, LEVEL[k], height, (t, rising) => { if (rising && t <= noon) d.up[k] = t; if (!rising && t >= noon && d.down[k] == null) d.down[k] = t; });
    }
    d.rise = d.up.horizon; d.set = d.down.horizon;
    d.daylight = d.rise == null && d.set == null ? (d.noonAlt > LEVEL.horizon ? end - start : 0) : (d.set ?? end) - (d.rise ?? start);
    return d;
  }
  const moonHeight = (m, phi) => altitudeSeen(m, phi) / RAD + 34 / 60 + asin(1737.4 / m.dist) / RAD;     // top edge, with refraction
  function moonNext(ms, lat, lon) {
    const phi = lat * RAD, f = t => moonHeight(moon(t, lon), phi), ts = Array.from({ length: 121 }, (_, i) => ms + i * 15 * 60000), out = { rise: null, set: null };
    crossings(ts, ts.map(f), 0, f, (t, rising) => { const k = rising ? 'rise' : 'set'; if (out[k] == null) out[k] = t; });
    return out;
  }
  const turn = a => { a = a / (2 * PI) % 1; return a < 0 ? a + 1 : a; };
  function nextQuarter(ms, period, angle) {
    const now = turn(angle(ms)), q = Math.floor(now * 4) + 1; let t = ms + (q / 4 - now) * period * DAY;
    for (let k = 0; k < 8; k++) t += wrap(q * PI / 2 - angle(t)) / (2 * PI) * period * DAY;
    return [q % 4, Math.round(t)];
  }
  const elongation = t => moon(t, 0).lon - sun(t, 0).lon, PHASES = ['New moon', 'First quarter', 'Full moon', 'Last quarter'];
  const SEASONS = ['March equinox', 'June solstice', 'September equinox', 'December solstice'];
  function phases(ms, count) { const out = []; for (let t = ms; out.length < count;) { const [q, at] = nextQuarter(t, 29.530589, elongation); out.push({ name: PHASES[q], ms: at }); t = at + 3 * DAY; } return out; }
  function season(ms) { const [q, at] = nextQuarter(ms, 365.2422, t => sun(t, 0).lon); return { name: SEASONS[q], ms: at }; }
  function phaseName(ms) {
    const e = turn(elongation(ms)) * 360; for (let q = 0; q < 5; q++) if (abs(e - q * 90) < 6.1) return PHASES[q % 4];
    return e < 90 ? 'Waxing crescent' : e < 180 ? 'Waxing gibbous' : e < 270 ? 'Waning gibbous' : 'Waning crescent';
  }
  return { RAD, DAY, LEVEL, wrap, sun, moon, altitude, altitudeSeen, azimuth, hourAngleAt, moonFace, moonHeight, day, moonNext, phases, season, phaseName, obliquity: ms => tiltAt(centuries(ms)) };
})();
if (typeof module !== 'undefined') module.exports = Solar;
