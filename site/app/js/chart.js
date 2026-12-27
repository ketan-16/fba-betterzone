// Heart rate over time. Swipe sideways, or tap, to change the period.

import { average, highest } from './session.js';

export const PERIODS = [
  { title: 'Last 2 minutes', span: 120_000, maxGap: 10_000, step: 60_000, empty: 'The chart will appear here', points: (session) => session.recent },
  { title: 'Last hour', span: 3_600_000, maxGap: 60_000, step: 900_000, empty: 'The last hour fills in as you train', points: (session) => session.hour.points },
  { title: 'Last 24 hours', span: 86_400_000, maxGap: 900_000, step: 21_600_000, empty: 'History fills in while BetterZone is connected', points: (session) => session.day.points },
];

const HEIGHT = 210;
const LOW = 40;
const clock = new Intl.DateTimeFormat(undefined, { hour: 'numeric', minute: '2-digit' });
const calm = matchMedia('(prefers-reduced-motion: reduce)');

export class Chart {
  period = PERIODS[0];
  #canvas;
  #ink;
  #session;
  #changed;
  #font = getComputedStyle(document.body).fontFamily;
  #width = 0;
  #inView = true;
  #colors = {};
  #accent = '';
  #now = 0;
  /** Which period is in view. Between whole numbers while swiping. */
  #page = 0;
  #frame;

  constructor(canvas, session, changed) {
    this.#canvas = canvas;
    this.#ink = canvas.getContext('2d');
    this.#session = session;
    this.#changed = changed;
    new ResizeObserver(([entry]) => {
      this.#width = entry.contentRect.width;
      const scale = devicePixelRatio;
      canvas.width = Math.round(this.#width * scale);
      canvas.height = Math.round(HEIGHT * scale);
      this.#ink.setTransform(scale, 0, 0, scale, 0, 0);
      this.#draw();
    }).observe(canvas);
    // Costs nothing while scrolled out of view.
    new IntersectionObserver(([entry]) => {
      this.#inView = entry.isIntersecting;
      this.#draw();
    }).observe(canvas);
    this.#listen();
  }

  /** `colors` holds text, secondary and grid. */
  show(accent, colors, now) {
    this.#accent = accent;
    this.#colors = colors;
    this.#now = now;
    this.#draw();
  }

  #draw() {
    if (!this.#inView || !this.#width || !this.#now) return;
    const ink = this.#ink;
    ink.clearRect(0, 0, this.#width, HEIGHT);
    const first = Math.floor(this.#page);
    for (const index of [first, first + 1]) {
      const offset = (index - this.#page) * this.#width;
      if (!PERIODS[index] || offset >= this.#width) continue;
      ink.save();
      ink.translate(offset, 0);
      this.#drawPeriod(PERIODS[index]);
      ink.restore();
    }
    this.#drawDots();
  }

  #drawPeriod(period) {
    const ink = this.#ink;
    const now = this.#now;
    const w = this.#width - 36;
    const h = HEIGHT - 42;
    const top = Math.max(200, (this.#session.maxBpm ?? 0) + 10);
    const x = (at) => w - (now - at) / period.span * w;
    const y = (bpm) => h - Math.max(0, bpm - LOW) / (top - LOW) * h;

    ink.lineWidth = 0.7;
    ink.strokeStyle = this.#colors.grid;
    ink.fillStyle = this.#colors.secondary;
    ink.font = `11px ${this.#font}`;
    ink.textAlign = 'left';
    ink.beginPath();
    for (let bpm = 60; bpm <= 180; bpm += 40) {
      ink.moveTo(0, y(bpm));
      ink.lineTo(w, y(bpm));
      ink.fillText(bpm, w + 6, y(bpm) + 4);
    }
    // Full minutes and hours in local time.
    const zone = new Date(now).getTimezoneOffset() * -60_000;
    for (let tick = Math.ceil((now - period.span + zone) / period.step) * period.step - zone; tick <= now; tick += period.step) {
      ink.moveTo(x(tick), 0);
      ink.lineTo(x(tick), h);
      const text = clock.format(tick);
      if (x(tick) + ink.measureText(text).width < this.#width) ink.fillText(text, x(tick) + 4, h + 14);
    }
    ink.stroke();

    const points = period.points(this.#session);
    if (points.length < 2) {
      ink.font = `15px ${this.#font}`;
      ink.textAlign = 'center';
      this.#wrap(period.empty, w).forEach((line, i, all) => ink.fillText(line, w / 2, h / 2 + 5 + (i - (all.length - 1) / 2) * 18));
      return;
    }

    ink.save();
    ink.beginPath();
    ink.rect(-2, 0, w + 4, h);
    ink.clip();
    ink.strokeStyle = this.#accent;
    ink.lineWidth = period === PERIODS[0] ? 3 : 2;
    ink.lineCap = ink.lineJoin = 'round';
    // Breaks the line where data is missing instead of joining the gaps.
    let from = 0;
    for (let i = 1; i <= points.length; i++) {
      if (i < points.length && points[i].time - points[i - 1].time <= period.maxGap) continue;
      const line = this.#smooth(points, from, i - 1, x, y);
      if (period === PERIODS[0]) {
        const area = new Path2D(line);
        area.lineTo(x(points[i - 1].time), h);
        area.lineTo(x(points[from].time), h);
        const fade = ink.createLinearGradient(0, 0, 0, h);
        fade.addColorStop(0, `${this.#accent}73`);
        fade.addColorStop(1, `${this.#accent}00`);
        ink.fillStyle = fade;
        ink.fill(area);
      }
      ink.stroke(line);
      from = i;
    }
    ink.restore();
  }

  #wrap(text, width) {
    const lines = [''];
    for (const word of text.split(' ')) {
      const longer = `${lines.at(-1)} ${word}`.trim();
      if (this.#ink.measureText(longer).width <= width) lines[lines.length - 1] = longer;
      else lines.push(word);
    }
    return lines;
  }

  /** A Catmull-Rom curve through the points. */
  #smooth(points, from, to, x, y) {
    const path = new Path2D();
    path.moveTo(x(points[from].time), y(points[from].bpm));
    if (from === to) path.lineTo(x(points[from].time) + 0.1, y(points[from].bpm));
    for (let i = from; i < to; i++) {
      const a = points[Math.max(i - 1, from)];
      const b = points[i];
      const c = points[i + 1];
      const d = points[Math.min(i + 2, to)];
      path.bezierCurveTo(
        x(b.time) + (x(c.time) - x(a.time)) / 6, y(b.bpm) + (y(c.bpm) - y(a.bpm)) / 6,
        x(c.time) - (x(d.time) - x(b.time)) / 6, y(c.bpm) - (y(d.bpm) - y(b.bpm)) / 6,
        x(c.time), y(c.bpm),
      );
    }
    return path;
  }

  #drawDots() {
    const ink = this.#ink;
    const small = 6;
    const wide = 10;
    let x = (this.#width - PERIODS.length * small - wide - (PERIODS.length - 1) * small) / 2;
    PERIODS.forEach((_, i) => {
      const near = Math.max(0, 1 - Math.abs(this.#page - i));
      ink.globalAlpha = 0.4 + 0.6 * near;
      ink.fillStyle = near > 0.5 ? this.#colors.text : this.#colors.secondary;
      ink.beginPath();
      ink.roundRect(x, HEIGHT - small, small + wide * near, small, small / 2);
      ink.fill();
      x += small + wide * near + small;
    });
    ink.globalAlpha = 1;
  }

  /** For screen readers. */
  get description() {
    const points = this.period.points(this.#session);
    return `${this.period.title}. ${points.length ? `Average ${average(points)}, maximum ${highest(points)}` : this.period.empty}`;
  }

  // Swiping

  #listen() {
    const canvas = this.#canvas;
    let start = null;
    canvas.addEventListener('pointerdown', (event) => {
      cancelAnimationFrame(this.#frame);
      start = { x: event.clientX, time: event.timeStamp, page: this.#page, swiping: false };
    });
    canvas.addEventListener('pointermove', (event) => {
      if (!start) return;
      const dx = event.clientX - start.x;
      if (!start.swiping && Math.abs(dx) > 8) {
        start.swiping = true;
        canvas.setPointerCapture(event.pointerId);
      }
      if (!start.swiping) return;
      this.#page = Math.min(PERIODS.length - 1, Math.max(0, start.page - dx / this.#width));
      this.#draw();
    });
    const release = (event) => {
      if (!start) return;
      const { x, time, page, swiping } = start;
      start = null;
      const dx = event.clientX - x;
      if (!swiping) this.#go(event.type === 'pointerup' ? (PERIODS.indexOf(this.period) + 1) % PERIODS.length : Math.round(page));
      else if (Math.abs(dx) / (event.timeStamp - time) > 0.3) this.#go(Math.round(page) - Math.sign(dx));
      else this.#go(Math.round(this.#page));
    };
    canvas.addEventListener('pointerup', release);
    canvas.addEventListener('pointercancel', release);
    canvas.addEventListener('keydown', (event) => {
      const now = PERIODS.indexOf(this.period);
      const next = { ArrowRight: now + 1, ArrowLeft: now - 1, Enter: (now + 1) % PERIODS.length, ' ': (now + 1) % PERIODS.length }[event.key];
      if (next === undefined) return;
      event.preventDefault();
      this.#go(next);
    });
  }

  #go(index) {
    const target = Math.min(PERIODS.length - 1, Math.max(0, index));
    this.period = PERIODS[target];
    this.#changed();
    const from = this.#page;
    const began = performance.now();
    const step = (now) => {
      const progress = calm.matches ? 1 : Math.min(1, Math.max(0, now - began) / 260);
      this.#page = from + (target - from) * (1 - (1 - progress) ** 3.2);
      this.#draw();
      if (progress < 1) this.#frame = requestAnimationFrame(step);
    };
    this.#frame = requestAnimationFrame(step);
  }
}
