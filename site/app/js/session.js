// The current session: what the band says, what gets spoken and what the screen shows.

import { FrozenCheck, ZoneTracker } from './zones.js';

/** After this much silence the next reading starts a new session. */
const SESSION_GAP = 30 * 60_000;

export const average = (points) => Math.round(points.reduce((sum, point) => sum + point.bpm, 0) / points.length);
export const highest = (points) => points.reduce((top, point) => Math.max(top, point.bpm), 0);

/** Averages over fixed intervals of `size` milliseconds, going back `span` milliseconds. */
export class Average {
  points = [];
  #size;
  #span;
  #start = 0;
  #sum = 0;
  #count = 0;

  constructor(size, span) {
    this.#size = size;
    this.#span = span;
  }

  /** True when an interval was completed. */
  add(bpm, now) {
    const interval = Math.floor(now / this.#size) * this.#size;
    const completed = this.#count > 0 && interval !== this.#start;
    if (completed) {
      this.points.push({ time: this.#start + this.#size / 2, bpm: Math.round(this.#sum / this.#count) });
      this.trim(now);
      this.#sum = this.#count = 0;
    }
    this.#start = interval;
    this.#sum += bpm;
    this.#count++;
    return completed;
  }

  trim(now) { this.points = this.points.filter((point) => now - point.time <= this.#span); }

  clear() {
    this.points = [];
    this.#sum = this.#count = 0;
  }
}

export class Session {
  /** 'idle', 'searching', 'connecting' or 'connected'. */
  state = 'idle';
  /** True while the heart rate is made up. It is never saved. */
  simulated = false;
  limits = null;

  bpm = null;
  /** Zone of the latest reading, 1 to 4. 0 until there is one. */
  zone = 0;
  /** Last zone held long enough to be announced. */
  steadyZone = null;
  /** True from the spoken "signal lost" until the next reading. */
  signalLost = false;
  /** When we connected, to explain why no heart rate is arriving. */
  connectedAt = 0;

  /** Every reading of the last 2 minutes. */
  recent = [];
  /** 10 second averages of the last hour. */
  hour = new Average(10_000, 3_600_000);
  /** 5 minute averages of the last 24 hours. */
  day = new Average(300_000, 86_400_000);

  #events;
  #tracker = new ZoneTracker();
  #frozen = new FrozenCheck();
  #signalTimer;
  /** A sudden jump waiting to be confirmed by the next reading. */
  #suspect = null;
  #sum = 0;
  #count = 0;

  /**
   * `events.changed()` after anything the screen shows, `events.say(phrase)` when something should be spoken,
   * `events.hold()` for how long a zone has to last, `events.save()` when the history is worth saving.
   */
  constructor(events) {
    this.#events = events;
    this.#clear();
  }

  get averageBpm() { return this.#count ? Math.round(this.#sum / this.#count) : null; }
  get isBusy() { return this.state === 'connected' || this.state === 'connecting'; }

  /** No reading for a few seconds while connected. */
  isStale(now = Date.now()) { return this.state === 'connected' && now - this.lastUpdate > 5_000; }

  setLimits(limits) {
    this.limits = limits;
    this.#tracker.reset();
    if (this.bpm !== null) this.zone = limits.zone(this.bpm);
    this.#events.changed();
  }

  // Connection

  setState(state) {
    this.state = state;
    if (state === 'connected') this.connectedAt = Date.now();
    this.#events.changed();
  }

  /** Unplanned: the band is out of reach, and gets reconnected when it is back. */
  dropped() {
    this.#clearReading();
    if (Date.now() - this.lastUpdate < 30_000 && !this.signalLost) this.#watchSignal(6_000);
    this.setState('connecting');
  }

  end() {
    this.#clearReading();
    clearTimeout(this.#signalTimer);
    this.signalLost = false;
    this.steadyZone = null;
    this.#tracker.reset();
    this.#frozen.reset();
    if (this.simulated) this.#clear();   // Never leaves made-up numbers behind.
    this.simulated = false;
    this.setState('idle');
  }

  #clearReading() {
    this.bpm = this.#suspect = null;
    this.connectedAt = 0;
  }

  // Readings

  /** Drops impossible values and one-off jumps from the optical sensor. */
  #filtered(value, now) {
    if (value < 30 || value > 230) return null;
    if (this.bpm !== null && now - this.lastUpdate < 5_000 && Math.abs(value - this.bpm) > 25) {
      // A real change this sudden is confirmed by the next reading.
      const confirmed = this.#suspect !== null && Math.abs(value - this.#suspect) <= 10;
      this.#suspect = confirmed ? null : value;
      return confirmed ? value : null;
    }
    this.#suspect = null;
    return value;
  }

  record(raw, now = Date.now()) {
    if (this.#frozen.isFrozen(raw, now)) {
      if (!this.signalLost) this.#signalDropped();
      return;
    }
    const value = this.#filtered(raw, now);
    if (value === null) return;

    // More than 30 minutes without a heart rate: this is a new session.
    if (this.lastUpdate && now - this.lastUpdate > SESSION_GAP) this.#clear();

    this.sessionStart ||= now;
    this.zone = this.limits?.zone(value) ?? 0;
    if (this.lastUpdate) {
      // Gaps over 10 seconds (lost signal) do not count.
      const gap = now - this.lastUpdate;
      if (gap >= 0 && gap < 10_000) this.zoneMillis[this.zone] += gap;
      else this.#tracker.reset();
    }
    this.lastUpdate = now;

    this.bpm = value;
    this.minBpm = Math.min(this.minBpm ?? value, value);
    this.maxBpm = Math.max(this.maxBpm ?? value, value);
    this.#sum += value;
    this.#count++;

    this.recent.push({ time: now, bpm: value });
    while (now - this.recent[0].time > 120_000) this.recent.shift();
    this.#announce(value, now);
    this.#watchSignal(12_000);

    if (!this.simulated) {
      this.hour.add(value, now);
      if (this.day.add(value, now)) this.#events.save();
    }
    this.#events.changed();
  }

  /** Says the zone once it has settled, and mentions when a lost signal returns. */
  #announce(value, now) {
    if (!this.limits) return;
    if (this.signalLost) {
      this.signalLost = false;
      this.#events.say('back');
    }
    this.#tracker.hold = this.#events.hold();
    const zone = this.#tracker.reading(value, this.limits, now);
    if (zone === null) return;
    this.steadyZone = zone;
    this.#events.say(`zone${zone}`);
  }

  /** Restarted by every reading, so it only fires when readings stop. */
  #watchSignal(ms) {
    clearTimeout(this.#signalTimer);
    this.#signalTimer = setTimeout(() => this.#signalDropped(), ms);
  }

  #signalDropped() {
    clearTimeout(this.#signalTimer);
    this.signalLost = true;
    this.steadyZone = null;
    this.#tracker.reset();
    this.#events.say('lost');
    this.#events.changed();
  }

  // Clearing and saving

  #clear() {
    this.recent = [];
    this.sessionStart = this.lastUpdate = 0;
    this.minBpm = this.maxBpm = null;
    this.zoneMillis = [0, 0, 0, 0, 0];
    this.#sum = this.#count = 0;
  }

  reset() {
    this.#clear();
    this.#events.changed();
  }

  clearHistory() {
    this.hour.clear();
    this.day.clear();
    this.#events.save();
    this.#events.changed();
  }

  /** One "time bpm" line per point: the hour, an empty line, then the day. */
  get history() {
    return [this.hour, this.day].map(({ points }) => points.map(({ time, bpm }) => `${time} ${bpm}`).join('\n')).join('\n\n');
  }

  set history(text) {
    const [hour = '', day = ''] = text.split('\n\n');
    for (const [saved, lines] of [[this.hour, hour], [this.day, day]]) {
      saved.points = lines.split('\n').map((line) => line.split(' ').map(Number))
        .filter(([time, bpm]) => time > 0 && bpm > 0).map(([time, bpm]) => ({ time, bpm }));
      saved.trim(Date.now());
    }
  }
}
