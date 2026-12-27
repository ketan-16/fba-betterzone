# Contributing

Bug reports and small, focused pull requests are welcome.

## Setup

- `Tests/run.sh` checks the zone logic. It only needs the Swift compiler.
- `Tests/simulator.sh` plays a simulated workout in the iPhone Simulator and compares what was spoken. It needs Xcode.
- `Tests/live.sh` checks on screen that the heart rate appears in the Dynamic Island and on the Lock Screen. It needs
  Xcode, and waits up to 10 minutes for the Simulator to calm down first.
- `Scripts/package.sh` builds the unsigned IPAs. It needs Xcode.
- `Scripts/screenshots.sh` takes the raw README screenshots. It needs Xcode.

No Xcode? Push to a branch and open a pull request. GitHub Actions builds it for you, and the simulator check and
screenshots can be started from the Actions tab.

## Where things are

| Path | What it does |
|---|---|
| `Shared/ZoneLimits.swift` | Zone limits, and the estimate from age and resting heart rate |
| `BetterZone/ZoneTracker.swift` | Decides when a zone change is worth announcing |
| `BetterZone/VoiceCoach.swift` | Prepares and plays the spoken prompts |
| `BetterZone/HeartRateManager.swift` | Bluetooth connection, readings and lost-signal checks |
| `BetterZone/ContentView.swift` | Main screen and settings |
| `BetterZoneWidget/` | Lock Screen and Dynamic Island |

## Before you open a pull request

- Changes to when something is spoken need a check in `Tests/main.swift`.
- BetterZone must never write to Google Health or Apple Health, and must not use the network.
- Contributions are accepted under the repo's [license](LICENSE).
