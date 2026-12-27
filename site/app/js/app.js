// The screen: shows the session, and connects the buttons to the band, the voice and the settings.

import { EXAMPLE_LIMITS, ZONE_NAMES, ZoneLimits } from './zones.js';
import { Session, average, highest } from './session.js';
import { Band, SimulatedBand } from './band.js';
import { Voice } from './voice.js';
import { Chart } from './chart.js';
import { can, checkBluetooth, features, isPhone, watchBluetooth } from './device.js';

const $ = (id) => document.getElementById(id);
const GIVE_UP = 30 * 60_000;

// What the user has chosen. Stored in this browser only.

const saved = {
  read(key) { try { return localStorage.getItem(`betterzone.${key}`); } catch { return null; } },
  write(key, value) { try { localStorage.setItem(`betterzone.${key}`, value); } catch { /* Private window. */ } },
};
const settings = { voice: true, holdSeconds: 5, keepAwake: true, haptics: true, seen: false };
try { Object.assign(settings, JSON.parse(saved.read('settings'))); } catch { /* Damaged: start over. */ }
const keep = (change) => saved.write('settings', JSON.stringify(Object.assign(settings, change)));

// The parts

const voice = new Voice(settings);
const session = new Session({
  changed: () => render(),
  say: (phrase) => voice.say(phrase),
  hold: () => settings.holdSeconds * 1_000,
  save: saveHistory,
});
let giveUp;
const link = {
  connected: () => { giveUpLater(); session.setState('connected'); },
  dropped: () => { giveUpLater(); session.dropped(); },
  reading: (bpm) => session.record(bpm),
};
const band = new Band(link);
const simulation = new SimulatedBand(link);

let myLimits = ZoneLimits.parse(saved.read('zones'));
session.limits = myLimits;
session.history = saved.read('history') ?? '';
function saveHistory() { saved.write('history', session.history); }

/** Stops waiting for a band that has been gone for half an hour, unless the page is on screen. */
function giveUpLater() {
  clearTimeout(giveUp);
  giveUp = setTimeout(() => {
    if (document.hidden && session.state === 'connecting') stop();
    else giveUpLater();
  }, GIVE_UP);
}

// Drawing

/** Only touches the page when the text is different, which saves a layout every second. */
function show(element, text) {
  if (element.textContent !== text) element.textContent = text;
}

/** 65 seconds become "1:05". */
function duration(ms) {
  const s = Math.max(0, Math.floor(ms / 1_000));
  const two = (n) => String(n).padStart(2, '0');
  return s >= 3600 ? `${Math.floor(s / 3600)}:${two(Math.floor(s / 60) % 60)}:${two(s % 60)}` : `${Math.floor(s / 60)}:${two(s % 60)}`;
}

const calm = matchMedia('(prefers-reduced-motion: reduce)');
let shownDigits = null;

/** Digits that change roll upwards into place, and the heart beats. */
function showDigits(text) {
  if (text === shownDigits) return;
  const before = shownDigits ?? '';
  const rolls = shownDigits !== null && !calm.matches && !document.hidden;
  shownDigits = text;
  const digits = $('digits');
  digits.classList.toggle('empty', text === '--');
  digits.replaceChildren(...[...text].map((digit, i) => {
    const place = document.createElement('span');
    place.textContent = digit;
    const old = before[before.length - text.length + i];
    if (!rolls || old === digit) return place;
    const timing = { duration: 380, easing: 'cubic-bezier(.3, 0, .1, 1)' };
    if (old && text !== '--' && before !== '--') {
      // The old digit leaves in a layer of its own.
      const next = document.createElement('i');
      const last = document.createElement('i');
      next.textContent = digit;
      last.textContent = old;
      last.setAttribute('aria-hidden', 'true');
      place.style.color = 'transparent';
      place.append(next, last);
      next.animate([{ transform: 'translateY(41px)', opacity: 0 }, { transform: 'none', opacity: 1 }], timing);
      last.animate([{ transform: 'none', opacity: 1 }, { opacity: 0.25, offset: 0.5 }, { transform: 'translateY(-41px)', opacity: 0 }], timing)
        .onfinish = () => { place.textContent = digit; place.style.color = ''; };
    } else {
      place.animate([{ transform: 'translateY(41px)', opacity: 0 }, { transform: 'none', opacity: 1 }], timing);
    }
    return place;
  }));
  if (rolls && text !== '--') $('heart').animate([{ transform: 'scale(1)' }, { transform: 'scale(1.16)' }, { transform: 'scale(1)' }], { duration: 380 });
}

const colors = {};
function readColors() {
  const style = getComputedStyle(document.documentElement);
  for (const name of ['text', 'secondary', 'grid', 'zone1', 'zone2', 'zone3', 'zone4']) colors[name] = style.getPropertyValue(`--${name}`).trim();
  colors.zone0 = colors.secondary;
}

const shares = [4, 3, 2, 1].map((zone) => {
  const row = document.createElement('div');
  row.className = `share zone${zone}`;
  row.innerHTML = `<div>Zone ${zone} · ${ZONE_NAMES[zone - 1]}<small></small></div><i></i><span>0:00</span>`;
  $('shares').append(row);
  return { zone, range: row.querySelector('small'), bar: row.querySelector('i'), time: row.querySelector('span') };
});

const chart = new Chart($('chart'), session, () => render());
let tick;
let shownZone = null;
let steadyZone = null;

function render() {
  clearTimeout(tick);
  if (document.hidden) return;   // Drawn again when the page is back on screen.
  const now = Date.now();
  const { state, bpm, simulated } = session;
  const stale = session.isStale(now);
  const zone = bpm === null ? 0 : session.zone;

  const [status, dot] = simulated ? ['Simulated run', 'zone3'] : {
    connected: ['Connected', 'zone2'],
    connecting: ['Connecting…', 'zone3'],
    searching: ['Searching…', 'zone3'],
    idle: can.bluetooth === 'yes' ? ['Not connected', 'secondary'] : [can.bluetooth === 'off' ? 'Bluetooth off' : 'No Bluetooth', 'zone4'],
  }[state];
  show($('status-text'), status);
  $('status').style.setProperty('--dot', `var(--${dot})`);

  showDigits(bpm === null ? '--' : String(bpm));
  $('digits').classList.toggle('stale', stale);
  $('hero').setAttribute('aria-label', bpm === null ? 'No heart rate' : `${bpm} beats per minute`);
  show($('subtitle'), subtitle(stale, now));
  $('subtitle').classList.toggle('quiet', bpm === null || stale);
  if (zone !== shownZone) {
    shownZone = zone;
    $('hero').style.setProperty('--accent', `var(--zone${zone})`);
    [...$('gauge').children].forEach((bar, i) => bar.classList.toggle('on', i + 1 === zone));
  }
  show($('note-text'), note());
  $('note').classList.toggle('warning', simulated);

  const points = chart.period.points(session);
  show($('chart-title'), chart.period.title);
  show($('chart-summary'), points.length ? `avg ${average(points)} · max ${highest(points)}` : '');
  $('chart').setAttribute('aria-label', chart.description);
  chart.show(colors[`zone${zone}`], colors, now);

  show($('minimum'), String(session.minBpm ?? '--'));
  show($('maximum'), String(session.maxBpm ?? '--'));
  show($('average'), String(session.averageBpm ?? '--'));
  const end = state === 'connected' ? now : session.lastUpdate;
  show($('duration'), session.sessionStart ? duration(end - session.sessionStart) : '0:00');

  const total = Math.max(1, session.zoneMillis.reduce((sum, ms) => sum + ms, 0));
  for (const { zone, range, bar, time } of shares) {
    const ms = session.zoneMillis[zone];
    show(range, session.limits?.range(zone) ?? '');
    bar.style.setProperty('--share', `${(ms / total * 100).toFixed(1)}%`);
    bar.classList.toggle('none', ms === 0);
    show(time, duration(ms));
  }

  const [label, icon, prominent] =
    simulated ? ['Stop', 'close', false]
    : state === 'connected' ? ['Disconnect', 'close', false]
    : state === 'connecting' ? ['Cancel', 'close', false]
    : can.bluetooth === 'no' ? ['Start a simulated run', 'play', true]
    : ['Connect Fitbit', 'radio', true];
  show($('connect').lastElementChild, label);
  $('connect').querySelector('use').setAttribute('href', `#i-${icon}`);
  $('connect').classList.toggle('prominent', prominent);
  $('reset').disabled = !session.sessionStart;

  if (session.steadyZone !== steadyZone) {
    steadyZone = session.steadyZone;
    if (steadyZone && settings.haptics && can.vibrate) navigator.vibrate(40);
  }
  stayAwake();

  // Keeps the clock and the chart moving between readings.
  tick = setTimeout(render, session.isBusy ? 1_100 : 15_000);
}

function subtitle(stale, now) {
  const { state, bpm, limits } = session;
  if (state === 'connecting') return 'Connecting…';
  if (state !== 'connected') {
    if (can.bluetooth === 'yes') return 'Connect your Fitbit to start';
    return can.bluetooth === 'off' ? 'Turn on Bluetooth' : 'Try the voice with a simulated run';
  }
  if (bpm === null) return now - session.connectedAt > 10_000 ? 'No heart rate yet: turn on heart rate sharing in Google Health' : 'Waiting for heart rate…';
  if (stale) return 'Signal lost. Is the band on and nearby?';
  if (!limits) return 'Set your zones in Settings';
  const zone = limits.zone(bpm);
  return `Zone ${zone} · ${ZONE_NAMES[zone - 1]} · ${limits.range(zone)}`;
}

/** The most important limit right now, in one line. */
function note() {
  if (session.simulated) return 'Simulated heart rate, not yours';
  if (!session.isBusy) return 'Quick trial. See what works here';
  return isPhone ? 'Keep this page open and the screen on' : 'Keep this page open and the band nearby';
}

function showVoice() {
  $('sound').querySelector('use').setAttribute('href', settings.voice ? '#i-sound' : '#i-mute');
  $('sound').setAttribute('aria-label', settings.voice ? 'Turn voice off' : 'Turn voice on');
}

// Keeping the screen on

let awake = null;
let asking = false;
let refused = 0;

async function stayAwake() {
  const wanted = can.stayAwake && settings.keepAwake && session.state === 'connected' && !document.hidden;
  if (!wanted) return awake?.release();
  if (awake || asking || Date.now() - refused < 30_000) return;
  asking = true;
  try {
    awake = await navigator.wakeLock.request('screen');
    awake.addEventListener('release', () => { awake = null; });
  } catch {
    refused = Date.now();   // For example by battery saver.
  }
  asking = false;
}

// Actions

function connectTapped() {
  if (session.isBusy) stop();
  else if (can.bluetooth === 'no') simulate();
  else if (!myLimits) openZones(choose);
  else choose();
}

async function choose() {
  voice.unlock();
  session.setState('searching');
  let device;
  try {
    device = await Band.choose();
  } catch {
    // Closed without picking one, most likely because the band wasn't in the list.
    session.setState('idle');
    return open($('lost'));
  }
  session.setState('connecting');
  giveUpLater();
  band.connect(device);
}

function simulate() {
  voice.unlock();
  stop();
  session.reset();
  session.simulated = true;
  session.setLimits(myLimits ?? EXAMPLE_LIMITS);
  simulation.start(session.limits);
  scrollTo({ top: 0 });
}

function stop() {
  clearTimeout(giveUp);
  simulation.stop();
  band.disconnect();
  voice.stop();
  session.limits = myLimits;
  session.end();
  saveHistory();
}

$('connect').onclick = connectTapped;
$('sound').onclick = () => {
  keep({ voice: !settings.voice });
  if (!settings.voice) voice.stop();
  showVoice();
};
$('reset').onclick = async () => {
  if (await ask('Reset the session?', 'The chart, stats and time in zones will be cleared.', 'Reset')) session.reset();
};

// Sheets

function open(sheet) {
  if (sheet.open) return;
  sheet.classList.remove('closing');
  sheet.showModal();
  const content = sheet.querySelector('.content');
  if (content) content.scrollTop = 0;
}

function close(sheet) {
  if (!sheet.open || sheet.classList.contains('closing')) return;
  sheet.classList.add('closing');
  setTimeout(() => {
    sheet.classList.remove('closing');
    sheet.close();
  }, calm.matches ? 0 : 230);
}

for (const sheet of document.querySelectorAll('dialog:not(.alert)')) {
  sheet.addEventListener('click', (event) => {
    if (event.target === sheet || event.target.closest('[data-close]')) close(sheet);
    if (event.target.closest('[data-simulate]')) {
      document.querySelectorAll('dialog[open]').forEach(close);
      simulate();
    }
  });
  sheet.addEventListener('cancel', (event) => {
    event.preventDefault();
    close(sheet);
  });
}

function ask(title, text, yes) {
  const alert = $('alert');
  $('alert-title').textContent = title;
  $('alert-text').textContent = text;
  $('alert-yes').textContent = yes;
  alert.returnValue = '';
  alert.showModal();
  return new Promise((done) => alert.addEventListener('close', () => done(alert.returnValue === 'yes'), { once: true }));
}

// What works in this trial

function fillWorks() {
  $('features').replaceChildren(...features().map(([name, works, hint]) => {
    const row = document.createElement('li');
    row.className = works ? 'yes' : 'no';
    row.innerHTML = `<i role="img" aria-label="${works ? 'Works' : 'App only'}"><svg aria-hidden="true"><use href="#i-${works ? 'check' : 'close'}"/></svg></i><div></div>`;
    row.lastElementChild.textContent = name;
    if (!works && hint) row.lastElementChild.append(Object.assign(document.createElement('small'), { textContent: hint }));
    return row;
  }));
  $('use-fitbit').hidden = can.bluetooth === 'no';
}

function openWorks() {
  fillWorks();
  open($('works'));
}

$('status').onclick = $('note').onclick = $('open-works').onclick = openWorks;
$('works').addEventListener('close', () => keep({ seen: true }));
$('use-fitbit').onclick = () => {
  close($('works'));
  if (!session.isBusy || session.simulated) {
    if (session.simulated) stop();
    connectTapped();
  }
};
$('again').onclick = () => {
  close($('lost'));
  choose();
};
$('lost-shared').hidden = !isPhone;

// Zones

const form = $('zones-form');
const number = (name) => (/^\d+$/.test(form.elements[name].value) ? Number(form.elements[name].value) : NaN);
const limitFields = ['zone2', 'zone3', 'zone4'];
let afterSaving = null;

const draft = () => ZoneLimits.of(...limitFields.map(number));
const estimate = () => ZoneLimits.estimate(number('age'), number('resting'));

function checkZones() {
  const wrong = limitFields.every((name) => form.elements[name].value) && !draft();
  show($('zones-help'), wrong
    ? 'Each zone must start higher than the one before it, between 40 and 230 bpm.'
    : 'Copy these from Google Health so both apps agree. Anything below zone 2 counts as zone 1.');
  $('zones-help').classList.toggle('wrong', wrong);
  $('zones-save').disabled = !draft();
  $('estimate').disabled = !estimate();
}

function fillZones(limits) {
  for (const name of limitFields) form.elements[name].value = limits?.[name] ?? '';
  checkZones();
}

function openZones(next = null) {
  afterSaving = next;
  form.reset();
  fillZones(myLimits);
  open($('zones'));
}

form.addEventListener('input', checkZones);
$('estimate').onclick = () => fillZones(estimate());
form.addEventListener('submit', (event) => {
  event.preventDefault();
  myLimits = draft() ?? myLimits;
  saved.write('zones', myLimits.stored);
  session.setLimits(myLimits);
  showRanges();
  close($('zones'));
  afterSaving?.();   // Still inside the tap, which the browser's list of sensors needs.
});

function showRanges() {
  document.querySelectorAll('.range').forEach((range, i) => { range.textContent = myLimits?.range(i + 1) ?? 'Not set'; });
}

// Settings

$('open-settings').onclick = () => open($('settings'));
$('edit-zones').onclick = () => openZones();
$('test-voice').onclick = () => {
  voice.unlock();
  voice.say('zone2', { test: true });
};
for (const toggle of document.querySelectorAll('[data-setting]')) {
  toggle.checked = settings[toggle.dataset.setting];
  toggle.onchange = () => {
    keep({ [toggle.dataset.setting]: toggle.checked });
    showVoice();
    stayAwake();
  };
}
$('open-settings').addEventListener('click', () => { document.querySelector('[data-setting=voice]').checked = settings.voice; });
$('hold').value = settings.holdSeconds;
$('hold').onchange = (event) => keep({ holdSeconds: Number(event.target.value) });
$('voice-help').textContent = can.lowerMusic
  ? 'Play some music and tap Test voice: the music should dip while it speaks. It uses the speaker when no headphones are connected.'
  : 'Your music may keep its volume while it speaks. It uses the speaker when no headphones are connected.';
$('awake-row').hidden = !can.stayAwake;
$('vibrate-row').hidden = !can.vibrate;
$('clear').onclick = async () => {
  if (await ask('Clear the last 24 hours of history?', '', 'Clear')) session.clearHistory();
};

let installPrompt;
addEventListener('beforeinstallprompt', (event) => {
  event.preventDefault();
  installPrompt = event;
  $('install').hidden = false;
});
$('install').textContent = isPhone ? 'Add to Home screen' : 'Install on this computer';
$('install').onclick = async () => {
  installPrompt.prompt();
  if ((await installPrompt.userChoice).outcome === 'accepted') $('install').hidden = true;
};

// Starting

const dark = matchMedia('(prefers-color-scheme: dark)');
dark.addEventListener('change', () => {
  readColors();
  render();
});
document.addEventListener('visibilitychange', () => {
  if (document.hidden && !session.simulated) saveHistory();
  render();
});
// The big number's font can arrive after the first drawing.
readColors();
showVoice();
showRanges();
render();
await checkBluetooth();
render();
watchBluetooth(() => {
  render();
  fillWorks();
});
if (!settings.seen) openWorks();

if (can.workOffline) {
  try { await navigator.serviceWorker.register('sw.js'); } catch { /* Works without it, only not offline. */ }
}
// Ready before the first prompt, but after everything the screen needs.
(window.requestIdleCallback ?? setTimeout)(() => voice.prepare());
