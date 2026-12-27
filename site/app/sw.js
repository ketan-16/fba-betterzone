// Makes the page work without internet. Everything is saved together under one version, so old and new files never
// mix. After changing any file in the list, run `node tests/run.mjs --stamp` to update the version.

const VERSION = 'a23ae922a9';
const FILES = [
  './', 'style.css', 'manifest.webmanifest', '../fonts/betterzone-sans.woff2',
  'js/app.js', 'js/band.js', 'js/chart.js', 'js/device.js', 'js/session.js', 'js/voice.js', 'js/zones.js',
  'voice/zone1.m4a', 'voice/zone2.m4a', 'voice/zone3.m4a', 'voice/zone4.m4a', 'voice/lost.m4a', 'voice/back.m4a',
];
const CACHE = `betterzone-${VERSION}`;

self.addEventListener('install', (event) => {
  event.waitUntil(caches.open(CACHE).then((cache) => cache.addAll(FILES.map((file) => new Request(file, { cache: 'reload' })))));
});

self.addEventListener('activate', (event) => {
  event.waitUntil(caches.keys().then((names) =>
    Promise.all(names.filter((name) => name.startsWith('betterzone-') && name !== CACHE).map((name) => caches.delete(name)))));
});

self.addEventListener('fetch', (event) => {
  const { request } = event;
  if (request.method !== 'GET' || new URL(request.url).origin !== location.origin) return;
  const page = request.mode === 'navigate' && request.url.startsWith(registration.scope);
  event.respondWith(
    caches.open(CACHE).then((cache) => cache.match(page ? './' : request)).then((saved) => saved ?? fetch(request)),
  );
});
