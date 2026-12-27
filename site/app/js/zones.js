// The zone logic, the same as in the Android and iPhone apps. Nothing here touches the page,
// so `node tests/run.mjs` can check it. All times are in milliseconds.

/** The names of the four zones Google Health uses for the Fitbit Air. */
export const ZONE_NAMES = ['Light', 'Moderate', 'Vigorous', 'Peak'];

/** The heart rate (bpm) at which zones 2, 3 and 4 start. Everything below zone 2 is zone 1. */
export class ZoneLimits {
  constructor(zone2, zone3, zone4) {
    Object.assign(this, { zone2, zone3, zone4 });
    Object.freeze(this);
  }

  /** Null unless the limits go up and sit in a sensible range. */
  static of(zone2, zone3, zone4) {
    const allowed = (bpm) => Number.isInteger(bpm) && bpm >= 40 && bpm <= 230;
    return allowed(zone2) && allowed(zone3) && allowed(zone4) && zone2 < zone3 && zone3 < zone4
      ? new ZoneLimits(zone2, zone3, zone4) : null;
  }

  /** Google's published method: 40%, 60% and 85% of heart rate reserve, with max = 220 - age. */
  static estimate(age, resting) {
    const start = (share) => Math.round(share * (220 - age - resting)) + resting;
    return ZoneLimits.of(start(0.40), start(0.60), start(0.85));
  }

  static parse(stored) {
    const parts = String(stored ?? '').split(',');
    return parts.length === 3 && parts.every((part) => /^\d+$/.test(part)) ? ZoneLimits.of(...parts.map(Number)) : null;
  }

  /** Saved as "114,135,160". */
  get stored() { return `${this.zone2},${this.zone3},${this.zone4}`; }

  zone(bpm) { return bpm >= this.zone4 ? 4 : bpm >= this.zone3 ? 3 : bpm >= this.zone2 ? 2 : 1; }

  /** First bpm of a zone. Zone 1 has no lower limit. */
  start(zone) { return [0, 0, this.zone2, this.zone3, this.zone4][zone]; }

  range(zone) {
    return [
      '',
      `under ${this.zone2} bpm`,
      `${this.zone2}–${this.zone3 - 1} bpm`,
      `${this.zone3}–${this.zone4 - 1} bpm`,
      `${this.zone4}+ bpm`,
    ][zone];
  }
}

/** Google's own example (age 45, resting 74). Used by the simulated run until there are real zones. */
export const EXAMPLE_LIMITS = ZoneLimits.of(114, 135, 160);

const MARGIN = 2;
const SLOW_HOLD = 15_000;
const RECENT = 60_000;

/**
 * Decides when a zone change is real enough to say out loud.
 *
 * A change counts once readings have stayed outside the current zone for `hold`. Hovering on a limit would
 * still flip back and forth, so returning to the zone you just left takes longer while you are within
 * MARGIN bpm of the line.
 */
export class ZoneTracker {
  hold = 5_000;
  current = null;
  #previous = null;
  #changedAt = 0;
  #outsideSince = null;

  /** Returns the new zone when it should be announced, otherwise null. */
  reading(bpm, limits, now) {
    const zone = limits.zone(bpm);
    if (zone === this.current) {
      this.#outsideSince = null;
      return null;
    }
    this.#outsideSince ??= now;
    const needed = this.#isHovering(bpm, zone, limits, now) ? Math.max(this.hold, SLOW_HOLD) : this.hold;
    if (now - this.#outsideSince < needed) return null;
    this.#previous = this.current;
    this.current = zone;
    this.#changedAt = now;
    this.#outsideSince = null;
    return zone;
  }

  /** Forget everything, so the next steady zone is announced again. */
  reset() {
    this.current = this.#previous = this.#outsideSince = null;
  }

  #isHovering(bpm, zone, limits, now) {
    if (this.current === null || zone !== this.#previous || now - this.#changedAt >= RECENT) return false;
    return zone < this.current
      ? bpm >= limits.start(this.current) - MARGIN
      : bpm < limits.start(this.current + 1) + MARGIN;
  }
}

/**
 * Notices a band that was taken off. A Fitbit Air never says so: it keeps repeating its last heart rate every
 * second. A real heart rate doesn't hold still like that. On a real band the longest pause measured was about
 * 9 seconds.
 */
export class FrozenCheck {
  static LIMIT = 30_000;
  #value = null;
  #since = 0;
  #last = 0;
  #frozen = false;

  /** Give it every reading. Once frozen, it stays that way until the number changes, also when the link drops. */
  isFrozen(bpm, now) {
    if (bpm !== this.#value || (!this.#frozen && now - this.#last > 10_000)) {
      this.#value = bpm;
      this.#since = now;
    }
    this.#last = now;
    return this.#frozen = now - this.#since >= FrozenCheck.LIMIT;
  }

  reset() {
    this.#value = null;
    this.#frozen = false;
  }
}

/**
 * Decodes a reading (an array of bytes) as defined by the Bluetooth heart rate standard. 0 means the band says it
 * is off the wrist. Not every band does: see FrozenCheck.
 */
export function parseHeartRate(bytes) {
  if (bytes.length < 2) return null;
  if ((bytes[0] & 0b110) === 0b100) return 0;
  if ((bytes[0] & 1) === 0) return bytes[1];
  return bytes.length < 3 ? null : bytes[1] | (bytes[2] << 8);
}
