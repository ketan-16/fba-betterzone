# Contributing

Bug reports and small, focused pull requests are welcome.

The repo holds two apps that should look and behave the same: `android/` in Kotlin and `ios/` in Swift. If you change one,
please change the other too, or say in the pull request what is still missing.

You don't need Android Studio or Xcode. Open a pull request and GitHub Actions builds and tests the app you changed. You
can start the simulator check and the screenshots from the Actions tab.

## Android

Run these in `android/`. The first needs JDK 21 and the Android SDK, the others also need a running emulator.

- `./gradlew testDebugUnitTest lintRelease assembleRelease` checks the zone logic and the code, and builds the app.
- `python Tests/workout.py <apk>` plays a whole workout with the screen off. A pretend band (`Tests/band.py`) sends the
  heart rate over the emulator's Bluetooth, and the test compares what was spoken.
- `python Scripts/screenshots.py <debug apk>` takes the raw README screenshots.

Use a spare emulator: the scripts change its settings. `.github/workflows/android.yml` shows how to start one with
Bluetooth.

| Path in `android/app/src/main/kotlin/com/fba/betterzone/` | What it does |
|---|---|
| `ZoneLimits.kt` | Zone limits, and the estimate from age and resting heart rate |
| `ZoneTracker.kt` | Decides when a zone change is worth announcing |
| `VoiceCoach.kt` | Prepares and plays the spoken prompts |
| `BandLink.kt` | Bluetooth: finding a band and listening to it |
| `HeartRate.kt` | The session: readings, history and lost-signal checks |
| `HeartRateService.kt` | Keeps the app running while locked, and the Lock Screen display |
| `MainActivity.kt`, `Sheets.kt`, `Drawings.kt`, `ChartView.kt` | Main screen, settings, and what they draw |

The app uses only what Android provides, which is why it is so small. Please don't add libraries.

## iPhone

Run these in `ios/`. All but the first need Xcode.

- `Tests/run.sh` checks the zone logic. It only needs the Swift compiler.
- `Tests/simulator.sh` plays a simulated workout in the iPhone Simulator and compares what was spoken.
- `Tests/live.sh` checks on screen that the heart rate appears in the Dynamic Island and on the Lock Screen. It waits up
  to 10 minutes for the Simulator to calm down first.
- `Scripts/package.sh` builds the unsigned IPAs.
- `Scripts/screenshots.sh` takes the raw README screenshots.

| Path in `ios/` | What it does |
|---|---|
| `Shared/ZoneLimits.swift` | Zone limits, and the estimate from age and resting heart rate |
| `BetterZone/ZoneTracker.swift` | Decides when a zone change is worth announcing |
| `BetterZone/VoiceCoach.swift` | Prepares and plays the spoken prompts |
| `BetterZone/HeartRateManager.swift` | Bluetooth connection, readings and lost-signal checks |
| `BetterZone/ContentView.swift` | Main screen and settings |
| `BetterZoneWidget/` | Lock Screen and Dynamic Island |

## Before you open a pull request

- Changes to when something is spoken need a check in both `android/app/src/test/` and `ios/Tests/main.swift`.
- BetterZone must never write to Google Health or Apple Health, and must not use the network.
- Contributions are accepted under the repo's [license](LICENSE).
