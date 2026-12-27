// What this browser can do. Decided by trying the features. Names of systems are only used to explain why.

const agent = navigator.userAgent;
export const isApple = /iPhone|iPad|iPod/.test(agent) || (/Macintosh/.test(agent) && navigator.maxTouchPoints > 1);
const isAndroid = /Android/.test(agent);
/** Phones and tablets, which lock their screen and can run Google Health. */
export const isPhone = isApple || isAndroid;

export const can = {
  /** 'yes', 'off' (switched off or missing) or 'no' (the browser doesn't offer it). */
  bluetooth: navigator.bluetooth?.requestDevice ? 'yes' : 'no',
  stayAwake: 'wakeLock' in navigator,
  // Computers have the function too, but nothing to vibrate.
  vibrate: isAndroid && 'vibrate' in navigator && !/Firefox/.test(agent),
  workOffline: 'serviceWorker' in navigator,
  /** Known to lower other apps' music: Chrome's engine on Android, and Apple's on iPhone. */
  lowerMusic: isApple || (isAndroid && 'userAgentData' in navigator),
};

export async function checkBluetooth() {
  if (can.bluetooth === 'no' || !navigator.bluetooth.getAvailability) return;
  can.bluetooth = await navigator.bluetooth.getAvailability().catch(() => true) ? 'yes' : 'off';
}

export function watchBluetooth(changed) {
  navigator.bluetooth?.addEventListener?.('availabilitychanged', async () => {
    await checkBluetooth();
    changed();
  });
}

/** What stands between this browser and a real heart rate, in a few words. */
function bluetoothHint() {
  if (can.bluetooth === 'off') return 'Turn on Bluetooth first';
  if (!window.isSecureContext) return 'Needs an https address';
  return isApple ? "Browsers on iPhone can't use Bluetooth" : 'Needs Chrome or Edge';
}

/** The app's features, as [name, works here, hint]. What works comes first. */
export function features() {
  return [
    ['Spoken zone changes', true],
    ['Charts and time in zones', true],
    ['Live heart rate from your Fitbit', can.bluetooth === 'yes', bluetoothHint()],
    ['Music dips while it speaks', can.lowerMusic],
    ['Vibrates on zone change', can.vibrate],
    ['Works with the screen locked', false],
    ['Heart rate on the Lock Screen', false],
    isPhone ? ['Works next to Google Health', false] : ['Works away from this computer', false],
    ['Stays quiet without headphones', false],
  ].sort((a, b) => b[1] - a[1]);
}
