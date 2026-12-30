# Ride Assistant

**Ride more. Switch less.**

A motorcycle dashboard for Android: navigation, GPS speed estimates, ride recording, estimated petrol level/range, and compatible music controls on one screen.

[![Latest stable Android release](https://img.shields.io/badge/stable-v0.9.1-2d8278)](https://github.com/mark48-50/ride-assistant/releases/tag/v0.9.1)
[![Current source preview](https://img.shields.io/badge/source_preview-v0.9.5-eba34c)](https://github.com/mark48-50/ride-assistant/tree/Harish-React-Native)

**[Explore the interactive preview](https://mark48-50.github.io/ride-assistant/)** · **[Official website](https://ride-assistant-website.vercel.app/)** · **[Telegram](https://t.me/rideassistantapp)** · **[Download stable v0.9.1](https://github.com/mark48-50/ride-assistant/releases/tag/v0.9.1)**

> **Release status:** The v0.9.5 (build 14) source is a testing preview, not a stable release. The latest published stable APK remains v0.9.1. Automated checks and isolated public-mode layout tests have passed; real-ride GPS, background recording and compatible playback tests are still pending.

## Actual v0.9.5 public-mode app preview

These are on-device captures of the separate public-mode test build, parked at zero speed, without personal ride history or device details. Click the browser preview above to try a simulated, responsive version; it does not access GPS, live fuel, navigation or music.

![Ride Assistant landscape digital GPS dashboard](docs/preview/ride-landscape.png)

| Tools | Navigation |
| --- | --- |
| ![Landscape tools](docs/preview/tools-landscape.png) | ![Landscape navigation, with location permission not granted](docs/preview/navigation-landscape.png) |

<details>
<summary>Portrait navigation and landscape settings</summary>

<img src="docs/preview/navigation-portrait.png" alt="Portrait navigation" width="280">

![Landscape settings](docs/preview/landscape-settings.png)

</details>

## What is in the testing preview?

- **One dashboard:** landscape left navigation rail, digital framed speedometer, portrait dial, and adaptive/fixed GPS speed scales.
- **Ride recording:** trip duration, distance, average and highest speed; trip history and saved route review.
- **Fuel and mileage:** configure your tank, log refills, review estimated fuel/range and mileage. These are estimates, not physical fuel sensor readings.
- **Navigation:** set a destination or share a supported map pin; route guidance and map availability depend on connection and location permission.
- **Music:** compatible Android media-session controls and automatic pause/resume during stops when the device, player and permissions support it. The public preview does not change earbud noise modes.
- **Tools:** GPS diagnostics, speed converter, trip planner, ride statistics, performance timing and other parked-use tools.
- **Privacy:** local ride history stored on-device, with saved ride records protected by Android Keystore; third-party map and routing requests as described in the privacy policy.

Keep your attention on the road. Set up and interact only while safely parked. Always use the motorcycle's actual instruments for speed and fuel decisions. GPS, fuel, route and ETA values are estimates and can be inaccurate or unavailable.

## Build and test the public preview

This default branch hosts the website and retains the previous source. Open the React Native preview branch linked below for the v0.9.5 build.

Use the [Harish-React-Native branch](https://github.com/mark48-50/ride-assistant/tree/Harish-React-Native) for the current React Native/Android sources. Android Studio with JDK 17, Android SDK Platform 35, Node.js, and Gradle 8.9 is required (Android 8.0/API 26 minimum). On the source branch:

```sh
npm ci
./gradlew :app:assembleDebug -Pandroid.useAndroidX=true
```

On Windows, use `gradlew.bat`. The debug APK is generated in `app/build/outputs/apk/debug/`. This is for testing only.

Current release checks on Windows with JDK configured:

```powershell
powershell -ExecutionPolicy Bypass -File tests/run-java-release.ps1
node tests/check-web-preview.cjs
```

OpenStreetMap map attribution remains visible; online tiles/routing need connectivity. The browser preview contains simulated values and no permission requests or account connections.

## Feedback and testers

What would you like to see in a single riding dashboard? [Join the Telegram community](https://t.me/rideassistantapp) or send a feature suggestion through our [official website](https://ride-assistant-website.vercel.app/).

[Privacy Policy](https://github.com/mark48-50/ride-assistant/blob/Harish-React-Native/PRIVACY.md) · [Terms of Use](https://github.com/mark48-50/ride-assistant/blob/Harish-React-Native/TERMS.md) · [First-party code notice](https://github.com/mark48-50/ride-assistant/blob/Harish-React-Native/FIRST_PARTY_EULA.md) · [Local security architecture](https://github.com/mark48-50/ride-assistant/blob/Harish-React-Native/SECURITY_ARCHITECTURE.md)

Developed by Harish Sontakke. Support/privacy: rideassistantapp@gmail.com. First-party code and artwork: copyright 2026 Harish Sontakke; all rights reserved except where a separate license applies. Third-party components remain subject to their own licenses and attribution.
