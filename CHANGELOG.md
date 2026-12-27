# Changelog

## Unreleased

- New [website](https://ketan-16.github.io/fba-betterzone/) where you can hear how BetterZone sounds over music
- New [quick trial](https://ketan-16.github.io/fba-betterzone/app/) that runs in your browser. It isn't the full experience: it can stop when you lock your
  phone, and it can't show your heart rate on the Lock Screen. It has not been checked with a real Fitbit Air yet.

## 0.2.0 (2026-12-27)

**BetterZone is now on Android.** It needs Android 11 or later, and the whole app is under 150 KB.

- Everything the iPhone app does: spoken zone changes over your music, your own zones, lost-signal alerts and the chart
- Finds a Fitbit Air that is already paired with your phone, and searches for other heart rate sensors
- Keeps listening and speaking with the phone locked
- Heart rate and zone on the Lock Screen, and in the status bar on Android 16 or later
- No internet permission, so Android itself keeps it offline

On both Android and iPhone:

- BetterZone now notices when you take the band off. A Fitbit Air keeps repeating its last heart rate, so before this the
  old number stayed on screen as if it were live.

**Which file?**

| File | For |
|---|---|
| `BetterZone.apk` | Android |
| `BetterZone.ipa` | iPhone |
| `BetterZone-1ID.ipa` | iPhone, without the Lock Screen display. It needs only one App ID, which helps if your free Apple ID has reached its limit of 10 a week |

The Android app was checked with a real Fitbit Air on a Samsung Galaxy, and with simulated workouts on Android 14 and 17.
Not yet confirmed: a full workout next to Google Health, and the iPhone app with a real Fitbit Air.

## 0.1.2 (2026-12-27)

- The Lock Screen display now appears as soon as you connect. Before, it never showed if you locked the phone before the
  first heart rate reading.
- The Connect button stays readable when Bluetooth is off

**Which file?** `BetterZone.ipa` is the full app. `BetterZone-1ID.ipa` leaves out the Lock Screen display and needs
only one App ID, which helps if your free Apple ID has reached its limit of 10 a week.

Checked with a simulated workout in the iPhone Simulator. Not yet confirmed with a real Fitbit Air.

## 0.1.1 (2026-12-27)

- Black and white design that follows your phone's light or dark mode, with the heart rate in the color of your zone
- Heart rate stays on one line on the Lock Screen

**Which file?** `BetterZone.ipa` is the full app. `BetterZone-1ID.ipa` leaves out the Lock Screen display and needs
only one App ID, which helps if your free Apple ID has reached its limit of 10 a week.

Checked with a simulated workout in the iPhone Simulator. Not yet confirmed with a real Fitbit Air.

## 0.1.0 (2026-12-27)

First release.

- Says your heart rate zone in your headphones when it changes, over whatever is playing
- Zone limits you set yourself, or worked out from your age and resting heart rate
- Waits until a zone has been held for 3, 5 or 10 seconds, and ignores bouncing around a limit
- Says when the heart rate signal is lost and when it returns
- Heart rate and zone on the Lock Screen and in the Dynamic Island

**Which file?** `BetterZone.ipa` is the full app. `BetterZone-1ID.ipa` leaves out the Lock Screen display and needs
only one App ID, which helps if your free Apple ID has reached its limit of 10 a week.

Checked with a simulated workout in the iPhone Simulator. Not yet confirmed with a real Fitbit Air.
