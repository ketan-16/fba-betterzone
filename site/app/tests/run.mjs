// Plain checks for the zone logic, the same ones as in ios/Tests/main.swift, plus the session and the offline list.
// Run with: node tests/run.mjs            After changing a file: node tests/run.mjs --stamp

import { createHash } from 'node:crypto';
import { readFileSync, writeFileSync } from 'node:fs';
import { FrozenCheck, ZoneLimits, ZoneTracker, parseHeartRate } from '../js/zones.js';
import { Session } from '../js/session.js';

let failures = 0;
function check(name, got, want) {
  const [a, b] = [JSON.stringify(got), JSON.stringify(want)];
  if (a === b) return console.log(`ok   ${name}`);
  failures++;
  console.log(`FAIL ${name}: got ${a}, want ${b}`);
}

const limits = ZoneLimits.of(114, 135, 160);

/** Feeds one reading per second and lists "second:zone" for every announcement. */
function run(bpms, hold = 5) {
  const tracker = new ZoneTracker();
  tracker.hold = hold * 1000;
  return bpms.flatMap((bpm, i) => {
    const zone = tracker.reading(bpm, limits, i * 1000);
    return zone === null ? [] : [`${i}:${zone}`];
  });
}
const rep = (bpm, n) => Array(n).fill(bpm);

// Google's own example: age 45, resting 74 -> 114-134, 135-159, 160+
check("matches Google's published example", ZoneLimits.estimate(45, 74), limits);
check('zone edges', [113, 114, 134, 135, 159, 160].map((bpm) => limits.zone(bpm)), [1, 2, 2, 3, 3, 4]);
check('range text', [1, 2, 3, 4].map((zone) => limits.range(zone)), ['under 114 bpm', '114–134 bpm', '135–159 bpm', '160+ bpm']);
check('save and load', ZoneLimits.parse(limits.stored), limits);
check('rejects limits out of order', ZoneLimits.of(135, 114, 160), null);
check('rejects equal limits', ZoneLimits.of(114, 114, 160), null);
check('rejects damaged settings', ZoneLimits.parse('114,x,160'), null);
check('rejects missing settings', ZoneLimits.parse(null), null);
check('rejects nonsense age', ZoneLimits.estimate(200, 74), null);
check('rejects an empty field', ZoneLimits.of(114, NaN, 160), null);

check('announces the first steady zone', run(rep(100, 10)), ['5:1']);
check('announces a held change', run([...rep(100, 10), ...rep(120, 10)]), ['5:1', '15:2']);
check('ignores a 3 second blip', run([...rep(100, 10), ...rep(120, 3), ...rep(100, 10)]), ['5:1']);
check('ignores bouncing on the line', run([...rep(100, 10), ...rep(0, 40).map((_, i) => (i % 2 ? 114 : 113))]), ['5:1']);
check('says only the final zone on a fast climb', run([...rep(100, 10), ...rep(120, 3), ...rep(140, 8)]), ['5:1', '15:3']);
check('speaks when resting exactly on a limit', run([...rep(100, 10), ...rep(114, 10)]), ['5:1', '15:2']);
check('hovering just below the line waits 15 s', run([...rep(100, 10), ...rep(115, 10), ...rep(113, 20)]), ['5:1', '15:2', '35:1']);
check('a clear drop is announced at normal speed', run([...rep(100, 10), ...rep(120, 10), ...rep(105, 10)]), ['5:1', '15:2', '25:1']);
check('hold time is adjustable', run([...rep(100, 5), ...rep(120, 6)], 3), ['3:1', '8:2']);

const tracker = new ZoneTracker();
for (let i = 0; i <= 5; i++) tracker.reading(120, limits, i * 1000);
check('settles on a zone', tracker.current, 2);
tracker.reset();
check('reset forgets the zone', tracker.current, null);

check('reads an ordinary heart rate', parseHeartRate([0x00, 142]), 142);
check('reads the two byte format', parseHeartRate([0x01, 0x2C, 0x01]), 300);
check('ignores the number when the band is off', parseHeartRate([0x14, 75, 1, 2]), 0);
check('reads the number when the band is on', parseHeartRate([0x06, 75]), 75);
check("reads the number when the band can't tell", parseHeartRate([0x00, 75]), 75);
check('rejects short data', parseHeartRate([0x00]), null);
check('rejects half a two byte number', parseHeartRate([0x01, 75]), null);

const frozen = new FrozenCheck();
function feed(bpm, from, to = from) {
  const seen = [];
  for (let second = from; second <= to; second++) seen.push(frozen.isFrozen(bpm, second * 1000));
  return seen;
}
check('a steady heart rate is fine for a while', feed(75, 0, 29).includes(true), false);
check('a changed number starts over', feed(76, 30), [false]);
check('notices a frozen band after 30 seconds', feed(75, 31, 61).indexOf(true), 30);
check('still off after a dropped link', feed(75, 90), [true]);
check('back on the wrist', feed(80, 91), [false]);
check('an ordinary gap starts over', feed(80, 200), [false]);

// The session: what gets spoken and counted.
function start(simulated = false) {
  const said = [];
  const session = new Session({ changed() {}, save() {}, hold: () => 5000, say: (phrase) => said.push(phrase) });
  session.limits = limits;
  session.simulated = simulated;
  session.state = 'connected';
  const t0 = 1_800_000_000_000;
  const play = (bpms, from) => bpms.forEach((bpm, i) => session.record(bpm, t0 + (from + i) * 1000));
  return { session, said, play, stop: () => session.end() };
}
const wobble = (bpm, n) => rep(bpm, n).map((value, i) => value + i % 2);

let s = start();
s.play([...wobble(100, 20), ...wobble(120, 20)], 0);
check('speaks each zone once', s.said, ['zone1', 'zone2']);
check('counts time in zones', s.session.zoneMillis, [0, 19_000, 20_000, 0, 0]);
check('minimum, maximum and average', [s.session.minBpm, s.session.maxBpm, s.session.averageBpm], [100, 121, 111]);
s.play(rep(120, 45), 40);
check('says when a frozen band is lost, once', s.said, ['zone1', 'zone2', 'lost']);
check('a frozen band stops counting', s.session.lastUpdate, 1_800_000_000_000 + 69_000);
s.play(wobble(118, 8), 85);
check('says when it is back, then the zone', s.said.slice(3), ['back', 'zone2']);
s.stop();

s = start();
s.play([100, 101, 180, 100, 102], 0);
check('drops a one-off jump', s.session.maxBpm, 102);
s.play([150, 151], 5);
check('accepts a confirmed jump', s.session.bpm, 151);
s.play([20, 240], 7);
check('drops impossible values', s.session.bpm, 151);
s.play([100], 60);
check('a gap does not count as time in a zone', s.session.zoneMillis.reduce((a, b) => a + b), 6_000);
s.play([90], 60 + 1801);
check('starts a new session after half an hour', [s.session.minBpm, s.session.maxBpm], [90, 90]);
s.stop();

s = start();
s.play(wobble(100, 700), 0);
const copy = start().session;
s.session.hour.points.forEach((point) => { point.time += Date.now() - 1_800_000_700_000; });
s.session.day.points = [];
copy.history = s.session.history;
check('saves and loads history', [copy.hour.points.length > 60, copy.hour.points], [true, s.session.hour.points]);
copy.history = 'damaged\n\n12';
check('ignores damaged history', [copy.hour.points, copy.day.points], [[], []]);
s.stop();

s = start(true);
s.play(wobble(100, 60), 0);
check('a simulated run is never saved', s.session.history, '\n\n');
s.stop();
check('a simulated run leaves nothing behind', [s.session.minBpm, s.session.sessionStart, s.session.simulated], [null, 0, false]);

// The offline copy has to change when a file does.
const at = (file) => new URL(`../${file}`, import.meta.url);
const worker = readFileSync(at('sw.js'), 'utf8');
const files = [...worker.match(/FILES = \[([^\]]*)\]/)[1].matchAll(/'([^']+)'/g)].map(([, file]) => (file === './' ? 'index.html' : file));
const hash = createHash('sha256');
for (const file of files) hash.update(readFileSync(at(file)));
const version = hash.digest('hex').slice(0, 10);
if (process.argv.includes('--stamp')) writeFileSync(at('sw.js'), worker.replace(/VERSION = '[^']*'/, `VERSION = '${version}'`));
check('the offline version matches the files', readFileSync(at('sw.js'), 'utf8').match(/VERSION = '([^']*)'/)[1], version);

console.log(failures ? `${failures} failed` : 'All checks passed');
process.exit(failures ? 1 : 0);
