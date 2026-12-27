// Where heart rates come from: a real band over Web Bluetooth, or a made-up one for trying the voice.

import { parseHeartRate } from './zones.js';

const FIRST_NUDGE = 10_000;
const NEXT_NUDGE = 30_000;

const wait = (ms) => new Promise((done) => setTimeout(done, ms));

/**
 * Listens to one standard heart rate sensor (service 0x180D), such as a Fitbit Air that is sharing its heart rate.
 * The only thing it ever writes is the standard "send me updates" switch.
 *
 * Tells `events` about connected(), dropped() and reading(bpm).
 */
export class Band {
  #events;
  /** The band to stay connected to, until disconnect(). */
  #device = null;
  #measurement = null;
  /** True while reconnecting on purpose, to look for the heart rate service again. */
  #refreshing = false;
  #retry;
  #nudge;
  #attempts = 0;

  constructor(events) { this.#events = events; }

  /** Opens the browser's own list of sensors. Only works inside a tap. */
  static choose() {
    return navigator.bluetooth.requestDevice({
      filters: [{ services: ['heart_rate'] }, { namePrefix: 'Fitbit' }],
      optionalServices: ['heart_rate'],
    });
  }

  connect(device) {
    this.disconnect();
    this.#device = device;
    this.#attempts = 0;
    device.addEventListener('gattserverdisconnected', this.#onDisconnected);
    this.#open(device);
  }

  async disconnect() {
    clearTimeout(this.#retry);
    clearTimeout(this.#nudge);
    const [device, measurement] = [this.#device, this.#measurement];
    this.#device = this.#measurement = null;
    this.#refreshing = false;
    if (!device) return;
    device.removeEventListener('gattserverdisconnected', this.#onDisconnected);
    measurement?.removeEventListener('characteristicvaluechanged', this.#onValue);
    // Other apps can share this connection to the band, so ask it to stop sending first.
    if (measurement && device.gatt.connected) await Promise.race([measurement.stopNotifications().catch(() => {}), wait(400)]);
    if (this.#device !== device) device.gatt.disconnect();
  }

  async #open(device) {
    try {
      await device.gatt.connect();
    } catch {
      if (device !== this.#device) return;
      if (this.#refreshing) {
        this.#refreshing = false;
        this.#events.dropped();
      }
      return this.#retryLater(device);
    }
    if (device !== this.#device) return device.gatt.disconnect();
    this.#attempts = 0;
    if (!this.#refreshing) this.#events.connected();
    this.#refreshing = false;
    this.#nudgeIn(FIRST_NUDGE);
    this.#subscribe(device);
  }

  /** Quickly at first, then every 10 seconds, to go easy on the battery. */
  #retryLater(device) {
    clearTimeout(this.#retry);
    this.#retry = setTimeout(() => this.#open(device), Math.min(1_000 * 2 ** this.#attempts++, 10_000));
  }

  #onDisconnected = () => {
    if (this.#refreshing) return;
    clearTimeout(this.#nudge);
    this.#measurement = null;
    this.#events.dropped();
    this.#retryLater(this.#device);
  };

  /** False when the band isn't sharing its heart rate yet. */
  async #subscribe(device) {
    try {
      const service = await device.gatt.getPrimaryService('heart_rate');
      const measurement = await service.getCharacteristic('heart_rate_measurement');
      if (device !== this.#device) return false;
      this.#measurement?.removeEventListener('characteristicvaluechanged', this.#onValue);
      this.#measurement = measurement;
      measurement.addEventListener('characteristicvaluechanged', this.#onValue);
      await measurement.startNotifications();
      return true;
    } catch {
      return false;
    }
  }

  #onValue = ({ target }) => {
    const { value } = target;
    const bpm = parseHeartRate(new Uint8Array(value.buffer, value.byteOffset, value.byteLength));
    if (bpm === null) return;
    this.#nudgeIn(NEXT_NUDGE);
    if (bpm > 0) this.#events.reading(bpm);   // 0 means the band is off the wrist.
  };

  /** Asks again when the band is connected but silent, for example until sharing is turned on in Google Health. */
  #nudgeIn(ms) {
    clearTimeout(this.#nudge);
    const device = this.#device;
    this.#nudge = setTimeout(async () => {
      if (await this.#subscribe(device) || device !== this.#device) return this.#device && this.#nudgeIn(NEXT_NUDGE);
      if (!device.gatt.connected) return;   // Already being retried.
      // Browsers remember which services a band had. Connecting again makes them look.
      this.#refreshing = true;
      device.gatt.disconnect();
      this.#open(device);
    }, ms);
  }
}

/** A made-up run through every zone and back, one reading per second. */
export class SimulatedBand {
  #events;
  #timer;

  constructor(events) { this.#events = events; }

  start(limits) {
    const { zone2, zone3, zone4 } = limits;
    const [moderate, vigorous] = [(zone2 + zone3) / 2, (zone3 + zone4) / 2];
    const run = [zone2 - 12, moderate, vigorous, zone4 + 8, vigorous, moderate];
    const stage = 16;
    let second = 0;
    const next = () => {
      const target = run[Math.floor(second / stage) % run.length];
      const from = second < stage ? target - 8 : run[(Math.floor(second / stage) + run.length - 1) % run.length];
      const progress = Math.min(1, (second % stage) / 8);
      this.#events.reading(Math.round(from + (target - from) * progress + 1.4 * Math.sin(second * 1.3)));
      second++;
    };
    this.stop();
    this.#events.connected();
    next();
    this.#timer = setInterval(next, 1_000);
  }

  stop() { clearInterval(this.#timer); }
}
