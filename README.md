# BetterZone

An iPhone app that says your heart rate zone in your headphones when it changes, using a Fitbit Air.

It only listens to the band over Bluetooth. Google Health keeps recording the workout, and BetterZone
saves nothing to Google Health or Apple Health.

## What it does

- Says "Zone 3" over your music once you have held a new zone for 5 seconds (3 or 10 if you prefer)
- Stays quiet when you bounce around a zone limit
- Says so when the heart rate signal is lost and when it returns
- Shows heart rate and zone on the Lock Screen and in the Dynamic Island
- Speaks only through headphones, unless you change that in Settings

## Install

1. Open the latest **Build** run under the repo's Actions tab and download **BetterZone-ipa**.
2. Unzip it and install `BetterZone.ipa` with Impactor. Keep the app extension: it is the Lock Screen display.

An app signed with a free Apple ID stops opening after 7 days and has to be installed again.

## Use

1. In Google Health, go to **Connections > Fitbit Air > Share heart rate** and turn it on.
2. Open BetterZone and enter where your zones start.
3. Tap **Connect Fitbit** and pick the band.
4. Start your workout in Google Health as usual, then lock the phone.
5. When you finish, tap **Disconnect** and turn sharing off to save the band's battery.

## Development

- `Tests/run.sh` checks the zone logic. It needs the Swift compiler, not Xcode.
- `Tests/simulator.sh` runs a simulated workout in the iPhone Simulator and checks what was spoken. It needs Xcode.
  On GitHub: **Actions > Simulator check > Run workflow**.

## License

BetterZone is under [MITNC-1.0](LICENSE) (MIT + NO CLAUDE). It is source-available, not OSI open source.

It is built on [Pouls](https://github.com/RezeGH/Pouls) by Youcef Afane. Code from Pouls stays under its
original [MIT license](LICENSES/Pouls-MIT.txt).

BetterZone is not a medical device and is not affiliated with Google or Fitbit.
