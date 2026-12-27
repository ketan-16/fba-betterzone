<p align="center">
  <img src="docs/banner.png" alt="BetterZone: hear your heart rate zone" width="100%">
</p>

<p align="center">
  <a href="https://github.com/ketan-16/fba-betterzone/actions/workflows/android.yml"><img src="https://github.com/ketan-16/fba-betterzone/actions/workflows/android.yml/badge.svg?branch=main" alt="Android build status"></a>
  <a href="https://github.com/ketan-16/fba-betterzone/actions/workflows/ios.yml"><img src="https://github.com/ketan-16/fba-betterzone/actions/workflows/ios.yml/badge.svg?branch=main" alt="iOS build status"></a>
  <img src="https://img.shields.io/badge/Android-11%2B-0a84ff" alt="Android 11 or later">
  <img src="https://img.shields.io/badge/iOS-17%2B-ff9f0a" alt="iOS 17 or later">
  <img src="https://img.shields.io/badge/dependencies-none-30d158" alt="No dependencies">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MITNC--1.0-ff453a" alt="License: MITNC-1.0"></a>
</p>

<p align="center">
  <a href="https://ketan-16.github.io/fba-betterzone/"><b>Website</b></a> ·
  <a href="https://ketan-16.github.io/fba-betterzone/app/"><b>Quick trial</b></a> ·
  <a href="#install">Install</a> ·
  <a href="#use-it">Use it</a> ·
  <a href="#how-it-works">How it works</a> ·
  <a href="#questions">Questions</a> ·
  <a href="CONTRIBUTING.md">Contributing</a>
</p>

> ### Your Fitbit Air has no screen. Now it has a voice.

Checking your heart rate zone in the middle of a run means reaching for your phone. BetterZone says it in your
headphones instead: **"Zone 3"**, over your music, when your zone changes. For Android and iPhone.

- **No extra workout.** BetterZone never logs one, so there are no duplicates to clean up.
- **Doesn't break Google's workout tracking.** It only listens to the band. Google Health keeps recording as usual.
- **Lightweight as fuck.** The download is under 150 KB on Android and under 500 KB on iPhone, with no dependencies, no
  account and no network code.

## Screenshots

| | Live zone | Lock Screen | Settings |
|:---:|:---:|:---:|:---:|
| **Android** | <picture><source media="(prefers-color-scheme: dark)" srcset="docs/screens/android-zone2-dark.png"><img src="docs/screens/android-zone2-light.png" width="220" alt="Android: Main screen showing heart rate in zone 2, with a chart of the last two minutes"></picture> | <picture><source media="(prefers-color-scheme: dark)" srcset="docs/screens/android-lock-dark.png"><img src="docs/screens/android-lock-light.png" width="220" alt="Android: Lock Screen showing heart rate and zone 3"></picture> | <picture><source media="(prefers-color-scheme: dark)" srcset="docs/screens/android-settings-dark.png"><img src="docs/screens/android-settings-light.png" width="220" alt="Android: Settings for voice prompts and zone limits"></picture> |
| **iPhone** | <picture><source media="(prefers-color-scheme: dark)" srcset="docs/screens/ios-zone2-dark.png"><img src="docs/screens/ios-zone2-light.png" width="220" alt="iPhone: Main screen showing heart rate in zone 2, with a chart of the last two minutes"></picture> | <picture><source media="(prefers-color-scheme: dark)" srcset="docs/screens/ios-lock-dark.png"><img src="docs/screens/ios-lock-light.png" width="220" alt="iPhone: Lock Screen showing heart rate and zone 3"></picture> | <picture><source media="(prefers-color-scheme: dark)" srcset="docs/screens/ios-settings-dark.png"><img src="docs/screens/ios-settings-light.png" width="220" alt="iPhone: Settings for voice prompts and zone limits"></picture> |

## What you hear

| When | You hear |
|---|---|
| You hold a new zone for 5 seconds | "Zone 3" |
| Your heart rate bounces around a limit | Nothing |
| You climb straight from zone 1 to zone 3 | "Zone 3", without zone 2 on the way |
| Readings stop for about 12 seconds | "Heart rate signal lost" |
| You take the band off | "Heart rate signal lost", after about 30 seconds |
| Readings return | "Heart rate is back" |

Music dips while it speaks, then comes back up. The wait can be 3, 5 or 10 seconds.

## More than a voice

- **Your zones.** Enter the limits you see in Google Health, or let BetterZone work them out from your age and resting
  heart rate using [Google's published method](https://support.google.com/fitbit/answer/14237938).
- **At a glance.** Heart rate and zone on the Lock Screen, plus the status bar on Android 16 or later and the Dynamic
  Island on iPhone.
- **Polite.** By default it speaks only through headphones, never the phone's speaker.
- **Private.** No analytics, and nothing is written to Google Health or Apple Health. The Android app doesn't even ask
  for internet access.
- **Black and white.** It follows your phone's light or dark mode. Your heart rate takes the color of its zone.

## Try it first

The [quick trial](https://ketan-16.github.io/fba-betterzone/app/) runs in your browser, with nothing to install. It is a taste, **not the full experience**. For
real workouts, get the app.

| | Trial | App |
|---|:---:|:---:|
| Spoken zone changes | ✅ | ✅ |
| Charts and time in zones | ✅ | ✅ |
| Live heart rate | Chrome or Edge, not on iPhone | ✅ |
| Works with the screen locked | ❌ | ✅ |
| Heart rate on the Lock Screen | ❌ | ✅ |
| Stays quiet without headphones | ❌ | ✅ |

The trial shows what works in your browser when you open it. Without Bluetooth, a simulated run lets you hear the voice.

## Install

### Android

You need Android 11 or later.

1. On your phone, download `BetterZone.apk` from the
   [latest release](https://github.com/ketan-16/fba-betterzone/releases/latest).
2. Open it, and allow your browser to install apps if Android asks.

> [!NOTE]
> On a Samsung phone, **Auto Blocker** can stop the install. It's in **Settings > Security and privacy**, and you can
> turn it back on afterwards. Google also plans to
> [verify app developers worldwide in 2027](https://developer.android.com/developer-verification). From then on,
> Android may ask for a one-time setup before it installs an app like this one.

### iPhone

You need iOS 17 or later and a sideloading app such as [Impactor](https://github.com/claration/impactor).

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
3. Tap **Connect Fitbit** and pick your band. If your phone asks to pair with it, accept.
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
    app --> lock["Lock Screen"]
```

The band shares its heart rate over the standard Bluetooth heart rate service, the one chest straps use. BetterZone
subscribes to it and keeps running with the screen locked. The voice prompts are prepared on your phone the first time
you open the app.

## Status

BetterZone is an early release.

| | Android | iPhone |
|---|---|---|
| Simulated workout: every zone, a lost signal, locked screen | Passes on Android 14 and 17 | Passes in the Simulator |
| Real Fitbit Air | Works on a Samsung Galaxy with Android 17 | **Not confirmed yet** |
| Next to a Google Health workout | **Not confirmed yet** | **Not confirmed yet** |

The browser trial has only been checked in Chrome with a pretend band, not yet with a real Fitbit Air.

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
<summary><b>Why isn't the full app a web app?</b></summary>
<br>
Safari and Home Screen web apps on iPhone can't use Bluetooth, and phones can stop web pages when the screen locks. That's
why the <a href="https://ketan-16.github.io/fba-betterzone/app/">web version</a> is only a quick trial.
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
In the browser trial, this often happens when Google Health on the same phone is already connected to the band. The app
doesn't have that limit.
<br><br>
Turn <b>Share heart rate</b> off and on again in Google Health, and keep the band close to your phone. If Google Health
asks whether to share with a new device, accept. On Android 11, BetterZone also needs the location permission, because
that version ties Bluetooth searches to it.
</details>

<details>
<summary><b>On Android, the voice stops during a workout.</b></summary>
<br>
Some phones close apps to save battery. Open Android's settings for BetterZone and set its battery use to
<b>Unrestricted</b>.
</details>

<details>
<summary><b>The heart rate isn't on my Lock Screen.</b></summary>
<br>
Check that <b>Heart rate on Lock Screen</b> is on in Settings. The voice works either way.
<br><br>
On Android, also check that BetterZone may send notifications, and that your phone shows them on the Lock Screen.
<br><br>
On iPhone, check that you installed <code>BetterZone.ipa</code>, since <code>BetterZone-1ID.ipa</code> leaves the display
out. If it's still missing, restart your iPhone: iOS can fail to load the display of a newly installed app until then.
</details>

## Credits

The iPhone app is built on [Pouls](https://github.com/RezeGH/Pouls) by Youcef Afane, which reads the Fitbit Air and shows
it on the Lock Screen. BetterZone adds the voice, your own zone limits and lost-signal alerts. The Android app is new
code with the same design.

The big digits and the website's font come from [Google Sans Flex](https://github.com/googlefonts/googlesans-flex), the
website's icons from [Phosphor](https://phosphoricons.com), and the trial's voice was made with
[Kokoro](https://huggingface.co/hexgrad/Kokoro-82M).

## License

[MITNC-1.0](LICENSE) (MIT + NO CLAUDE). It is source-available, not OSI open source. Code from Pouls stays under its
original [MIT license](LICENSES/Pouls-MIT.txt), the font under the
[SIL Open Font License](LICENSES/GoogleSansFlex-OFL.txt), and the Phosphor icons under the
[MIT license](LICENSES/Phosphor-MIT.txt).

BetterZone is not a medical device and is not affiliated with Google or Fitbit.
