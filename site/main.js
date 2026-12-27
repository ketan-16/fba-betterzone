// BetterZone landing page. One heart rate drives everything that moves: the lines behind the page, the colors and the demo.

const $ = (id) => document.getElementById(id);
const root = document.documentElement;
const calm = matchMedia("(prefers-reduced-motion: reduce)");
const dark = matchMedia("(prefers-color-scheme: dark)");
const LIMITS = [114, 135, 160];
const NAMES = ["Light", "Moderate", "Vigorous", "Peak"];
const zoneOf = (bpm) => 1 + LIMITS.filter((limit) => bpm >= limit).length;
const pause = (ms) => new Promise((done) => setTimeout(done, ms));
const clamp = (x, low, high) => Math.min(high, Math.max(low, x));

// The page's heart rate

const pulse = { bpm: 152, target: 152, phase: 0, strength: 1, want: 1 };
let scene = "top";

function setZone(zone) {
  if (root.dataset.zone !== String(zone)) root.dataset.zone = zone;
}

// Hero: the phone moves through real screenshots, and the bubble says the new zone.

const hero = { shots: [...document.querySelectorAll("#hero-phone .shot")], at: 0 };
const BPM = { 2: 130, 3: 152, 4: 172 };

function nextShot() {
  if (document.hidden || scene !== "top") return;
  hero.shots[hero.at].classList.remove("on");
  hero.at = (hero.at + 1) % hero.shots.length;
  const shot = hero.shots[hero.at];
  shot.classList.add("on");
  const zone = Number(shot.dataset.zone);
  pulse.target = BPM[zone];
  setZone(zone);
  $("bubble-text").textContent = `Zone ${zone}`;
  $("bubble").classList.remove("talk");
  requestAnimationFrame(() => $("bubble").classList.add("talk"));
}
setZone(3);
$("bubble").classList.add("talk");
if (!calm.matches) setInterval(nextShot, 3600);

// Which part of the page is on screen decides the heart rate.

const watcher = new IntersectionObserver((entries) => {
  for (const { target, isIntersecting } of entries) {
    if (!isIntersecting) continue;
    scene = target.id || (target.className === "mark" ? "statement" : "other");
    pulse.want = scene === "top" ? 1 : scene === "statement" ? 0.9 : 0.5;
    if (target.dataset.bpm === "demo") showDemo();
    else if (scene !== "top") {
      pulse.target = Number(target.dataset.bpm);
      setZone(zoneOf(pulse.target));
    } else {
      const zone = Number(hero.shots[hero.at].dataset.zone);
      pulse.target = BPM[zone];
      setZone(zone);
    }
  }
}, { rootMargin: "-45% 0px -45% 0px" });
document.querySelectorAll("[data-bpm]").forEach((section) => watcher.observe(section));

// Arrivals: each thing is started once, and things that show up together follow each other.

const arrivals = new IntersectionObserver((entries) => {
  entries.filter((entry) => entry.isIntersecting).forEach(({ target }, n) => {
    target.style.setProperty("--n", Math.min(n, 5));
    target.classList.add("in");
    arrivals.unobserve(target);
  });
}, { rootMargin: "0px 0px -6% 0px" });
for (const thing of document.querySelectorAll("section:not(.statement) h2, .lead, .panel, .flow, .cell, .compare, .stores, .qs details")) {
  thing.classList.add("arrive");
  arrivals.observe(thing);
}

// The statement lights up word by word. Each word has a marker, and counts as reached while its marker is above the middle.

const words = [...document.querySelectorAll(".statement .w")];
const reached = new Set();
let lit = 0;
const reader = new IntersectionObserver((entries) => {
  for (const { target, isIntersecting } of entries) reached[isIntersecting ? "add" : "delete"](target);
  const before = lit;
  lit = reached.size;
  words.forEach((word, i) => {
    word.style.setProperty("--n", lit > before ? Math.max(0, i - before) : 0);
    word.classList.toggle("lit", i < lit);
  });
}, { rootMargin: "1000000px 0px -50% 0px" });
words.forEach((_, i) => {
  const marker = document.createElement("i");
  marker.className = "word";
  marker.style.top = `${14 + i * 4.8}%`;
  document.querySelector(".statement").append(marker);
  reader.observe(marker);
});

new IntersectionObserver(([entry]) => entry.target.classList.toggle("go", entry.isIntersecting)).observe($("flow"));

// Pointer effects, only where there is a real pointer

if (matchMedia("(hover: hover) and (pointer: fine)").matches && !calm.matches) {
  const phone = $("hero-phone");
  let wantX = -10, wantY = 5, x = wantX, y = wantY, moving = false;
  const lean = () => {
    x += (wantX - x) * 0.08;
    y += (wantY - y) * 0.08;
    phone.style.setProperty("--rx", x.toFixed(2));
    phone.style.setProperty("--ry", y.toFixed(2));
    moving = Math.abs(wantX - x) + Math.abs(wantY - y) > 0.02;
    if (moving) requestAnimationFrame(lean);
  };
  document.querySelector(".hero").addEventListener("pointermove", (event) => {
    wantX = (event.clientX / innerWidth - 0.5) * 26 - 4;
    wantY = (0.5 - event.clientY / innerHeight) * 16;
    if (!moving) { moving = true; requestAnimationFrame(lean); }
  }, { passive: true });

  const cells = [...$("bento").children];
  $("bento").addEventListener("pointermove", (event) => {
    const boxes = cells.map((cell) => cell.getBoundingClientRect());
    cells.forEach((cell, i) => {
      cell.style.setProperty("--mx", `${event.clientX - boxes[i].left}px`);
      cell.style.setProperty("--my", `${event.clientY - boxes[i].top}px`);
    });
  }, { passive: true });

  for (const button of document.querySelectorAll("[data-magnet]")) {
    button.addEventListener("pointermove", (event) => {
      const box = button.getBoundingClientRect();
      button.style.transform = `translate(${(event.clientX - box.left - box.width / 2) * 0.18}px, ${(event.clientY - box.top - box.height / 2) * 0.3}px)`;
    }, { passive: true });
    button.addEventListener("pointerleave", () => { button.style.transform = ""; });
  }
}

// The lines behind the page: a heartbeat travelling through a bundle of threads

const FRAGMENT = `
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
uniform vec2 size; uniform float time, phase, strength, dim, lift; uniform vec3 color, paper;
float bump(float p, float at, float width) { float d = (p - at) * width; return exp(-d * d); }
float beat(float p) {
  p = fract(p);
  return bump(p, .30, 26.) * .16 - bump(p, .405, 70.) * .22 + bump(p, .435, 58.) - bump(p, .47, 60.) * .34 + bump(p, .66, 15.) * .24;
}
void main() {
  vec2 uv = (gl_FragCoord.xy - .5 * size) / size.y;
  float edge = size.x / size.y * .5;
  float light = 0., haze = 0.;
  for (int n = 0; n < 7; n++) {
    float i = float(n) - 3.;
    float y = sin(uv.x * 1.6 + time * .22 + i * .33) * .085 + sin(uv.x * 3.3 - time * .17 + i * .55) * .03;
    y += beat(uv.x * .82 - phase + i * .013) * .30 * strength * (1. - abs(i) * .15);
    float d = abs(uv.y - lift - y - i * .013 * (1. + sin(uv.x * 2. + time * .3)));
    float far = 1. - abs(i) * .2;
    light += .0017 / (d + .0011) * far;
    haze += exp(-d * 8.) * .055 * far;
  }
  float sides = smoothstep(edge * 1.05, edge * .45, abs(uv.x));
  float a = clamp((light * .34 + haze) * strength, 0., 1.) * mix(.35, 1., sides) * dim;
  float grain = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453) - .5;
  gl_FragColor = vec4(mix(paper, color, a) + grain * .012, 1.);
}`;

async function makeLines(canvas) {
  const gl = canvas.getContext("webgl", { antialias: false, depth: false, powerPreference: "low-power" });
  if (!gl) return null;
  const program = gl.createProgram();
  for (const [type, source] of [[gl.VERTEX_SHADER, "attribute vec2 at; void main() { gl_Position = vec4(at, 0., 1.); }"], [gl.FRAGMENT_SHADER, FRAGMENT]]) {
    const shader = gl.createShader(type);
    gl.shaderSource(shader, source);
    gl.compileShader(shader);
    gl.attachShader(program, shader);
  }
  gl.linkProgram(program);
  // Asking for the result too early would block the page until the graphics driver is done.
  const parallel = gl.getExtension("KHR_parallel_shader_compile");
  while (parallel && !gl.getProgramParameter(program, parallel.COMPLETION_STATUS_KHR)) await pause(30);
  if (!gl.getProgramParameter(program, gl.LINK_STATUS)) return null;
  gl.useProgram(program);
  gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer());
  gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 3, -1, -1, 3]), gl.STATIC_DRAW);
  gl.enableVertexAttribArray(0);
  gl.bindAttribLocation(program, 0, "at");
  gl.vertexAttribPointer(gl.getAttribLocation(program, "at"), 2, gl.FLOAT, false, 0, 0);
  const spot = Object.fromEntries(["size", "time", "phase", "strength", "dim", "lift", "color", "paper"].map((name) => [name, gl.getUniformLocation(program, name)]));
  const fit = () => {
    const scale = Math.min(devicePixelRatio, 1.25);
    canvas.width = Math.round(innerWidth * scale);
    canvas.height = Math.round(innerHeight * scale);
    gl.viewport(0, 0, canvas.width, canvas.height);
  };
  fit();
  addEventListener("resize", fit, { passive: true });
  return (time, color) => {
    gl.uniform2f(spot.size, canvas.width, canvas.height);
    gl.uniform1f(spot.time, time);
    gl.uniform1f(spot.phase, pulse.phase % 1000);
    gl.uniform1f(spot.strength, 0.55 + pulse.strength * 0.45);
    gl.uniform1f(spot.dim, pulse.strength * (dark.matches ? 0.95 : 0.8));
    gl.uniform1f(spot.lift, innerWidth < 900 ? 0.02 : -0.06);
    gl.uniform3fv(spot.color, color);
    gl.uniform3fv(spot.paper, dark.matches ? [0.035, 0.035, 0.043] : [0.957, 0.957, 0.969]);
    gl.drawArrays(gl.TRIANGLES, 0, 3);
  };
}

const COLORS = {
  dark: [[0, 145, 255], [48, 209, 88], [255, 146, 48], [255, 66, 69]],
  light: [[0, 136, 255], [52, 199, 89], [255, 141, 40], [255, 56, 60]],
};
const zoneColor = (zone) => COLORS[dark.matches ? "dark" : "light"][zone - 1];
const mixed = zoneColor(3).map((c) => c / 255);
let drawLines = null;

/** The lines come in once the headline has landed, so that starting them can't disturb it. */
async function startLines() {
  await window.intro;
  await new Promise(requestAnimationFrame);
  const moving = [...document.querySelectorAll("h1 .line > span, .hero-copy > p, .cta, .stage")].flatMap((part) => part.getAnimations());
  await Promise.allSettled(moving.map((animation) => animation.finished));
  drawLines = await makeLines($("pulse"));
  if (!drawLines) return;
  if (calm.matches) still();
  $("pulse").classList.add("on");
}

// The demo

// Starts with a calm two minutes behind it, so the chart is never empty.
const before = Array.from({ length: 150 }, (_, i) => 104 - (1 - i / 149) * (7 + Math.sin(i / 9) * 4 + Math.sin(i / 3.1) * 2));
const demo = { bpm: 104, shown: 0, zone: 0, said: 0, since: 0, playing: false, held: false, started: 0, history: before, sampled: 0, lost: 0 };
const chart = $("chart");
const pen = chart.getContext("2d");

function showDemo() {
  pulse.target = demo.bpm;
  setZone(zoneOf(demo.bpm));
}

function setRate(bpm, now) {
  demo.bpm = clamp(bpm, 90, 184);
  const whole = Math.round(demo.bpm);
  if (whole === demo.shown) return;
  demo.shown = whole;
  $("bpm").textContent = whole;
  const zone = zoneOf(whole);
  if (!demo.held) $("rate").value = whole;
  $("rate").setAttribute("aria-valuetext", `${whole} beats per minute, zone ${zone}`);
  if (zone !== demo.zone) {
    demo.zone = zone;
    demo.since = now;
    $("zone-name").textContent = `Zone ${zone}, ${NAMES[zone - 1]}`;
  }
  if (scene === "hear") showDemo();
}

function drawChart(now) {
  const { clientWidth: w, clientHeight: h } = chart;
  const scale = Math.min(devicePixelRatio, 2);
  if (chart.width !== Math.round(w * scale)) { chart.width = Math.round(w * scale); chart.height = Math.round(h * scale); }
  if (now - demo.sampled > 90) {
    demo.sampled = now;
    demo.history.push(demo.bpm + Math.sin(now / 700) * 0.7);
    if (demo.history.length > 150) demo.history.shift();
  }
  const points = demo.history;
  if (points.length < 2) return;
  const [r, g, b] = mixed.map((c) => Math.round(c * 255));
  pen.setTransform(scale, 0, 0, scale, 0, 0);
  pen.clearRect(0, 0, w, h);
  const slide = (now - demo.sampled) / 90;
  const x = (i) => w - (points.length - 1 - i + slide) * (w / 140);
  const y = (bpm) => h * 0.80 - (bpm - 90) / 94 * h * 0.62;
  pen.beginPath();
  points.forEach((bpm, i) => (i ? pen.lineTo(x(i), y(bpm)) : pen.moveTo(x(i), y(bpm))));
  pen.lineTo(w, y(demo.bpm));
  pen.strokeStyle = `rgb(${r} ${g} ${b} / .5)`;
  pen.lineWidth = 3;
  pen.lineJoin = "round";
  pen.stroke();
  pen.lineTo(w, h);
  pen.lineTo(x(0), h);
  const fill = pen.createLinearGradient(0, h * 0.15, 0, h);
  fill.addColorStop(0, `rgb(${r} ${g} ${b} / .22)`);
  fill.addColorStop(1, `rgb(${r} ${g} ${b} / 0)`);
  pen.fillStyle = fill;
  pen.fill();
}

// Sound: a small beat made on the spot, and the device's own voice

const sound = { context: null, music: null, next: 0, step: 0 };

function startMusic() {
  sound.context ??= new (window.AudioContext || window.webkitAudioContext)();
  const audio = sound.context;
  audio.resume();
  if (!sound.music) {
    sound.music = audio.createGain();
    const soft = audio.createDynamicsCompressor();
    sound.music.connect(soft).connect(audio.destination);
    sound.noise = audio.createBuffer(1, audio.sampleRate * 0.1, audio.sampleRate);
    const data = sound.noise.getChannelData(0);
    for (let i = 0; i < data.length; i++) data[i] = Math.random() * 2 - 1;
  }
  sound.music.gain.cancelScheduledValues(audio.currentTime);
  sound.music.gain.setTargetAtTime(0.5, audio.currentTime, 0.12);
  sound.next = audio.currentTime + 0.06;
  sound.step = 0;
}

function tone(type, from, to, at, length, volume, cutoff) {
  const audio = sound.context, wave = audio.createOscillator(), level = audio.createGain();
  wave.type = type;
  wave.frequency.setValueAtTime(from, at);
  if (to !== from) wave.frequency.exponentialRampToValueAtTime(to, at + length * 0.6);
  level.gain.setValueAtTime(0.0001, at);
  level.gain.exponentialRampToValueAtTime(volume, at + 0.008);
  level.gain.exponentialRampToValueAtTime(0.0001, at + length);
  let last = wave;
  if (cutoff) {
    const filter = audio.createBiquadFilter();
    filter.type = "lowpass";
    filter.frequency.setValueAtTime(cutoff, at);
    filter.Q.value = 6;
    last = wave.connect(filter);
  }
  last.connect(level).connect(sound.music);
  wave.start(at);
  wave.stop(at + length + 0.02);
}

function hat(at, volume) {
  const audio = sound.context, noise = audio.createBufferSource(), level = audio.createGain(), filter = audio.createBiquadFilter();
  noise.buffer = sound.noise;
  filter.type = "highpass";
  filter.frequency.value = 7500;
  level.gain.setValueAtTime(volume, at);
  level.gain.exponentialRampToValueAtTime(0.0001, at + 0.06);
  noise.connect(filter).connect(level).connect(sound.music);
  noise.start(at);
}

const BASS = [55, 55, 65.4, 55, 49, 49, 73.4, 65.4];
const CHORD = [[220, 261.6, 329.6], [196, 246.9, 293.7]];
function schedule() {
  if (!demo.playing) return;
  const audio = sound.context, beat = 60 / 126 / 4;
  while (sound.next < audio.currentTime + 0.2) {
    const s = sound.step % 32, at = sound.next;
    if (s % 4 === 0) tone("sine", 150, 44, at, 0.26, 0.95);
    if (s % 4 === 2) hat(at, 0.16); else if (s % 2) hat(at, 0.05);
    if (s % 4 !== 0) tone("sawtooth", BASS[s >> 2], BASS[s >> 2], at, 0.13, 0.26, 420 + s * 16);
    if (s % 8 === 3 || s % 8 === 6) for (const note of CHORD[s >> 4]) tone("triangle", note * 2, note * 2, at, 0.24, 0.07, 2600);
    sound.next += beat;
    sound.step++;
  }
  setTimeout(schedule, 60);
}

function speak(text) {
  $("said").textContent = `Spoken: “${text}”`;
  if (!demo.playing || !("speechSynthesis" in window)) return;
  const audio = sound.context, volume = sound.music.gain;
  const quiet = () => volume.setTargetAtTime(0.1, audio.currentTime, 0.07);
  const loud = () => { clearTimeout(demo.lost); if (demo.playing) volume.setTargetAtTime(0.5, audio.currentTime, 0.22); };
  speechSynthesis.cancel();
  const line = new SpeechSynthesisUtterance(text);
  line.lang = "en-US";
  line.onend = line.onerror = loud;
  quiet();
  clearTimeout(demo.lost);
  demo.lost = setTimeout(loud, 2600);   // Some browsers never say when they are done.
  setTimeout(() => speechSynthesis.speak(line), 180);
}

function play(on) {
  demo.playing = on;
  $("play").setAttribute("aria-pressed", on);
  $("play-text").textContent = on ? "Pause" : "Play";
  if (on) {
    startMusic();
    schedule();
    demo.started = performance.now();
    demo.from = demo.bpm;
    demo.auto = true;
    demo.said = 0;
    demo.since = demo.started;
  } else {
    demo.auto = false;
    speechSynthesis?.cancel();
    sound.music?.gain.setTargetAtTime(0.0001, sound.context.currentTime, 0.05);
    setTimeout(() => { if (!demo.playing) sound.context?.suspend(); }, 400);
  }
}

$("play").addEventListener("click", () => play(!demo.playing));
$("rate").addEventListener("input", (event) => {
  demo.auto = false;
  demo.held = true;
  setRate(Number(event.target.value), performance.now());
  wake();
});
for (const done of ["pointerup", "change", "blur"]) $("rate").addEventListener(done, () => { demo.held = false; });
document.addEventListener("visibilitychange", () => { if (document.hidden && demo.playing) play(false); });

/** Until someone takes over, the heart rate climbs through the zones by itself, like the start of a run. */
const RUN = [[0, 104], [4, 108], [8, 122], [13, 128], [17, 146], [22, 151], [26, 166], [31, 170], [36, 150], [42, 124], [48, 104]];
function autoRate(seconds) {
  const t = seconds % 48;
  const i = RUN.findIndex(([at], n) => n + 1 < RUN.length && t >= at && t < RUN[n + 1][0]);
  const [[a, from], [b, to]] = [RUN[i], RUN[i + 1]];
  const k = (t - a) / (b - a);
  return from + (to - from) * k * k * (3 - 2 * k);
}

function stepDemo(now) {
  if (demo.auto) setRate(autoRate(Math.max(0, now - demo.started) / 1000), now);   // A frame can carry a time from just before the click.
  if (demo.zone !== demo.said && now - demo.since > 2000) {
    demo.said = demo.zone;
    if (demo.playing || demo.touched) speak(`Zone ${demo.zone}`);
  }
}
$("rate").addEventListener("input", () => { demo.touched = true; }, { once: true });

// One loop for everything, asleep when nothing can be seen

let last = 0, running = false;
const heart = $("beat");

function loop(now) {
  if (document.hidden) { running = false; return; }
  const seconds = Math.min(0.05, (now - last) / 1000);
  last = now;
  pulse.bpm += (pulse.target - pulse.bpm) * Math.min(1, seconds * 1.6);
  pulse.strength += (pulse.want - pulse.strength) * Math.min(1, seconds * 2.2);
  pulse.phase += seconds * pulse.bpm / 60 * 0.36;
  const goal = zoneColor(Number(root.dataset.zone));
  for (let i = 0; i < 3; i++) mixed[i] += (goal[i] / 255 - mixed[i]) * Math.min(1, seconds * 4);
  drawLines?.(now / 1000, mixed);
  stepDemo(now);
  if (scene === "hear") {
    drawChart(now);
    const beat = (now / 60000 * demo.bpm) % 1;
    heart.style.transform = `scale(${1 + 0.2 * Math.exp(-beat * 7) * Math.sin(Math.min(1, beat * 9) * Math.PI / 2)})`;
  }
  requestAnimationFrame(loop);
}

/** With reduced motion the page only redraws when something changes. */
function still() {
  const now = performance.now();
  pulse.bpm = pulse.target;
  pulse.strength = 0.5;
  pulse.phase = 0.12;
  zoneColor(Number(root.dataset.zone)).forEach((c, i) => { mixed[i] = c / 255; });
  drawLines?.(4, mixed);
  stepDemo(now);
  drawChart(now);
  if (demo.playing || demo.zone !== demo.said) setTimeout(still, 250);
}

function wake() {
  if (calm.matches) return still();
  if (running) return;
  running = true;
  last = performance.now();
  requestAnimationFrame(loop);
}

setRate(104, performance.now());
demo.said = demo.zone;
if (calm.matches) $("play").addEventListener("click", () => setTimeout(still, 50));
document.addEventListener("visibilitychange", wake);
dark.addEventListener("change", wake);
wake();
startLines();
