// Checks web/solar.js against the reference data the Android tests use.   node tools/check_web.js
const fs = require('fs'), path = require('path'), Solar = require('../web/solar.js');
const rows = name => { const [head, ...body] = fs.readFileSync(path.join(__dirname, '../app/src/test/resources', name), 'utf8').trim().split('\n').map(l => l.split(','));
  return body.map(r => Object.fromEntries(head.map((h, i) => [h, isNaN(r[i]) || r[i] === '' ? r[i] : +r[i]]))); };
let bad = 0; const worst = {};
const add = (k, e) => { worst[k] = Math.max(worst[k] || 0, Math.abs(e)); };
const limit = (k, most, unit) => { const ok = worst[k] < most; if (!ok) bad++; console.log(`${ok ? 'ok  ' : 'FAIL'} ${k}: worst ${worst[k].toFixed(4)} ${unit} (allowed ${most})`); };

for (const r of rows('positions.csv')) {
  const phi = r.lat * Solar.RAD, s = Solar.sun(r.ms, r.lon), m = Solar.moon(r.ms, r.lon);
  add('sun height', Solar.altitudeSeen(s, phi) / Solar.RAD - r.sun_alt); add('moon height', Solar.altitudeSeen(m, phi) / Solar.RAD - r.moon_alt);
  add('moon lit', Solar.moonFace(s, m, phi).lit - r.moon_lit);
}
const LEVEL = { rise_set: 'horizon', golden_high: 'goldenHigh', golden_low: 'goldenLow', civil: 'civil', nautical: 'nautical', astro: 'astro' };
for (const r of rows('events.csv')) {
  if (r.event === 'moon') { add('moonrise and set', (Solar.moonNext(r.ms - 3600000, r.lat, r.lon)[r.direction > 0 ? 'rise' : 'set'] - r.ms) / 1000); continue; }
  const d = Solar.day((r.from_ms + r.to_ms) / 2, r.lat, r.lon); if (r.ms < d.start || r.ms > d.end) continue;
  add(r.lat > 60 ? 'sun events, Tromso' : 'sun events', ((r.direction > 0 ? d.up : d.down)[LEVEL[r.event]] - r.ms) / 1000);
}
for (const r of rows('phases.csv')) {
  const moon = ['new', 'first', 'full', 'last'].includes(r.what), got = moon ? Solar.phases(r.ms - Solar.DAY, 1)[0] : Solar.season(r.ms - Solar.DAY);
  if (!got.name.toLowerCase().includes(r.what)) { bad++; console.log('FAIL', r.what, 'came out as', got.name); }
  add(moon ? 'moon phases' : 'equinoxes and solstices', (got.ms - r.ms) / 1000);
}
limit('sun height', 0.01, 'deg'); limit('moon height', 0.03, 'deg'); limit('moon lit', 0.001, 'of the disc'); limit('sun events', 3, 's'); limit('sun events, Tromso', 20, 's');
limit('moonrise and set', 20, 's'); limit('moon phases', 120, 's'); limit('equinoxes and solstices', 900, 's');
process.exit(bad ? 1 : 0);
