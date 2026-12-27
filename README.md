<p align="center">
  <img src="docs/banner.png" alt="BetterZone: hear your heart rate zone" width="100%">
</p>

<p align="center">
  <a href="https://github.com/ketan-16/fba-betterzone/actions/workflows/build.yml"><img src="https://github.com/ketan-16/fba-betterzone/actions/workflows/build.yml/badge.svg" alt="Build status"></a>
  <img src="https://img.shields.io/badge/iOS-17%2B-0a84ff" alt="iOS 17 or later">
  <img src="https://img.shields.io/badge/Swift-SwiftUI-ff9f0a" alt="Swift and SwiftUI">
  <img src="https://img.shields.io/badge/dependencies-none-30d158" alt="No dependencies">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MITNC--1.0-ff453a" alt="License: MITNC-1.0"></a>
</p>

<p align="center">
  <a href="#install">Install</a> ·
  <a href="#use-it">Use it</a> ·
  <a href="#how-it-works">How it works</a> ·
  <a href="#questions">Questions</a> ·
  <a href="CONTRIBUTING.md">Contributing</a>
</p>

> ### Your Fitbit Air has no screen. Now it has a voice.

Checking your heart rate zone in the middle of a run means reaching for your phone. BetterZone says it in your
headphones instead: **"Zone 3"**, over your music, when your zone changes.

- **No extra workout.** BetterZone never logs one, so there are no duplicates to clean up.
- **Doesn't break Google's workout tracking.** It only listens to the band. Google Health keeps recording as usual.
- **Lightweight as fuck.** The download is under 500 KB, with no dependencies, no account and no network code.

## Screenshots

| Live zone | Lock Screen | Settings |
|:---:|:---:|:---:|
| <picture><source media="(prefers-color-scheme: dark)" srcset="docs/screens/zone2-dark.png"><img src="docs/screens/zone2-light.png" width="240" alt="Main screen showing heart rate in zone 2, with a chart of the last two minutes"></picture> | <picture><source media="(prefers-color-scheme: dark)" srcset="docs/screens/lock-dark.png"><img src="docs/screens/lock-light.png" width="240" alt="Lock Screen showing heart rate and zone 3"></picture> | <picture><source media="(prefers-color-scheme: dark)" srcset="docs/screens/settings-dark.png"><img src="docs/screens/settings-light.png" width="240" alt="Settings for voice prompts and zone limits"></picture> |

## What you hear

| When | You hear |
|---|---|
| You hold a new zone for 5 seconds | "Zone 3" |
| Your heart rate bounces around a limit | Nothing |
| You climb straight from zone 1 to zone 3 | "Zone 3", without zone 2 on the way |
| Readings stop for about 12 seconds | "Heart rate signal lost" |
| Readings return | "Heart rate is back" |

Music dips while it speaks, then comes back up. The wait can be 3, 5 or 10 seconds.

## More than a voice

- **Your zones.** Enter the limits you see in Google Health, or let BetterZone work them out from your age and resting
  heart rate using [Google's published method](https://support.google.com/fitbit/answer/14237938).
- **At a glance.** Heart rate and zone on the Lock Screen and in the Dynamic Island.
- **Polite.** By default it speaks only through headphones, never the phone's speaker.
- **Private.** No analytics, and nothing is written to Google Health or Apple Health.
- **Black and white.** It follows your phone's light or dark mode. Your heart rate takes the color of its zone.

## Install

You need an iPhone on iOS 17 or later and a sideloading app such as [Impactor](https://github.com/claration/impactor).

1. Download an IPA from the [latest release](https://github.com/ketan-16/fba-betterzone/releases/latest).
2. Open it in Impactor and install it on your iPhone.
3. If iOS won't open the app, trust your account in **Settings > General > VPN & Device Management**.

| File | Lock Screen display | App IDs needed |
|---|:---:|:---:|
| `BetterZone.ipa` | Yes | 2 |
| `BetterZone-1ID.ipa` | No | 1 |

> [!NOTE]
> A free Apple ID can create 10 App IDs every 7 days, and its apps stop opening after 7 days until you install them
> again. If you see "maximum App ID limit", try the 1ID file, use another Apple ID, or wait for older IDs to expire.

## Use it

1. In Google Health, open **Connections > Fitbit Air > Share heart rate** and turn it on.
2. Open BetterZone and enter your zones. You only do this once.
3. Tap **Connect Fitbit** and pick your band.
4. Start your workout in Google Health as usual, and lock your phone.
5. Afterwards, tap **Disconnect** and turn sharing off to save the band's battery.

To check the sound first, play some music and tap **Settings > Test voice**.

## How it works

```mermaid
flowchart LR
    band["Fitbit Air"] -- "Bluetooth" --> health["Google Health<br>records the workout"]
    band -- "Bluetooth heart rate" --> app["BetterZone"]
    app --> tracker{"New zone held<br>for 5 seconds?"}
    tracker -- "yes" --> voice["Zone 3<br>in your headphones"]
    app --> lock["Lock Screen and<br>Dynamic Island"]
```

The band shares its heart rate over the standard Bluetooth heart rate service, the one chest straps use. BetterZone
subscribes to it and keeps running with the screen locked. The voice prompts are prepared on your phone the first time
you open the app.

## Status

BetterZone is an early release. A simulated workout in the iPhone Simulator passes, covering every zone and a lost
signal. **It has not been confirmed with a real Fitbit Air yet**, including alongside a Google Health workout.

## Questions

<details>
<summary><b>Will it interfere with my Google Health workout?</b></summary>
<br>
It shouldn't. BetterZone only reads the heart rate the band shares, and never writes to Google Health. Check that your
first saved workout has no gaps.
</details>

<details>
<summary><b>Does it work with other heart rate monitors?</b></summary>
<br>
It should work with any monitor that uses the standard Bluetooth heart rate service, such as most chest straps. None have
been tested.
</details>

<details>
<summary><b>Why isn't this a web app?</b></summary>
<br>
Safari and Home Screen web apps on iPhone can't use Bluetooth, and iOS pauses them when the screen locks.
</details>

<details>
<summary><b>The zone doesn't match Google Health. Why?</b></summary>
<br>
Google Health can adjust your zones over time. Compare the limits and update them in <b>Settings > Edit zones</b>.
BetterZone also waits a few seconds before it speaks.
</details>

<details>
<summary><b>It can't find my band.</b></summary>
<br>
Turn <b>Share heart rate</b> off and on again in Google Health, and keep the band close to your phone.
</details>

<details>
<summary><b>The heart rate isn't on my Lock Screen.</b></summary>
<br>
Check that <b>Heart rate on Lock Screen</b> is on in Settings and that you installed <code>BetterZone.ipa</code>, since
<code>BetterZone-1ID.ipa</code> leaves it out. If it's still missing, restart your iPhone: iOS can fail to load the
display of a newly installed app until then. The voice works either way.
</details>

## Credits

BetterZone is built on [Pouls](https://github.com/RezeGH/Pouls) by Youcef Afane, which reads the Fitbit Air and shows it
on the Lock Screen. BetterZone adds the voice, your own zone limits and lost-signal alerts.

## License

[MITNC-1.0](LICENSE) (MIT + NO CLAUDE). It is source-available, not OSI open source. Code from Pouls stays under its
original [MIT license](LICENSES/Pouls-MIT.txt).

BetterZone is not a medical device and is not affiliated with Google or Fitbit.
