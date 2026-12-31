# Hark

A snoring journal for Android. Start it when you go to bed; in the morning you see when you snored, how much and how loudly, and you can listen to it. Free, no account, no ads. The sound never leaves the phone.

<p>
<img src="docs/img/tonight.png" width="24%" alt="Start screen with last night's result">
<img src="docs/img/night.png" width="24%" alt="One night: score, snoring time, timeline">
<img src="docs/img/moments.png" width="24%" alt="Pauses and loudest moments to play back">
<img src="docs/img/trends.png" width="24%" alt="Trends over 30 nights and what makes a difference">
</p>

*The screenshots show made-up nights.*

**[Download the APK](https://github.com/SikamikanikoBG/hark/releases/latest)** (Android 10 or newer, 64-bit). After that it updates itself.

## What it does

- **The night as a skyline.** Snoring by minute and loudness, and a 0-100 score to compare nights.
- **Clips.** The loudest moment of each quarter hour, kept 30 or 90 days or for good.
- **Silent pauses.** Silences of 10-90 seconds that break steady snoring, each with its sound from before to after, to listen to and to show a doctor.
- **Sleep talking.** Short speech in the night is kept apart from the snoring, to listen to in the morning. It can be switched off.
- **What makes a difference.** Mark the evening (alcohol, blocked nose, sleeping on your side, nasal strip and so on). With enough nights on both sides, Hark shows the difference.
- **For the doctor.** A PDF with the last 30 nights; a CSV with all of them.
- **Your own server.** After each night the numbers can go to an address of yours as JSON: [docs/API.md](docs/API.md).
- English and Bulgarian.

## Battery

The phone's audio hardware fills a buffer; the app wakes every 8 seconds, looks through it and sleeps again. The neural network runs only on sounds that stand out from the room. In a quiet room with the screen off, the app itself used 0.36 s of processor time in 70 s (measured on an emulator, not on a phone). Each night shows how much battery it took on yours.

## How far to trust it

Hark is **not a medical device** and does not detect sleep apnea. A phone hears neither airflow nor oxygen. How it decides, what was tested and what was not: [docs/HOW-IT-WORKS.md](docs/HOW-IT-WORKS.md). Loud snoring with pauses, gasping or sleepiness during the day is worth a sleep study whatever an app says.

## Privacy

Sound is worked out on the phone and only short clips of snoring, pauses and sleep talking are kept, in the app's private storage. The network is used for two things: looking for a new version on GitHub, and sending numbers to your server if you set one up.

## Build

```
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

JDK 21 and Android SDK 37.2. `scripts/release.sh` publishes a version and needs the signing key.

MIT. The sound model is Google's [YAMNet](https://ai.google.dev/edge/mediapipe/solutions/audio/audio_classifier) (Apache 2.0), the typeface is [Geologica](https://github.com/google/fonts/tree/main/ofl/geologica) (OFL).
