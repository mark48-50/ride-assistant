# Ride Assistant

**[Explore the interactive app preview](https://mark48-50.github.io/ride-assistant/)**

![Ride dashboard](screenshots/ride-dashboard.png)

![Navigation preview](screenshots/navigation-preview.png)

Ride Assistant is a native Android dashboard for motorcycle riders. It brings GPS speed, trip history, petrol estimates, music controls, and supported Bluetooth earbud settings into one screen. The dark dashboard uses large speed digits, a real-time clock, and a slide control for starting and ending rides.

## Riding with fewer phone interactions

Start a ride and pick your music before setting off. Ride Assistant records GPS and fuel estimates in the background, keeps live information together in an Android notification, and can pause music at a stop and fade it back in when you move again. The ride summary is ready to review once you park.

Keep your attention on traffic and handle the phone when parked. Use the motorcycle’s instruments for speed and fuel decisions. Loud audio and noise cancellation can make traffic harder to hear, so use a level and mode that let you hear your surroundings.

## GPS dashboard and ride history

- **Ride control.** Slide right to arm GPS tracking and left to end it. The startup needle sweep is visual. Duration, distance, average speed, and top speed start at zero and begin recording when GPS first reports movement above 2 km/h.
- **Speedometer.** Choose a fixed 0–140 km/h dial or an adaptive dial that starts at 0–60, expands after three seconds above 50 km/h, and contracts after five seconds below 40 km/h. The compact scale marks 30–45 km/h in orange and 45–60 km/h in red. The wide dial marks a 30–50 km/h economy band. The needle and digital readout animate between accepted GPS samples. The dashboard requests up to 120 Hz on supported displays.
- **Measurements.** Distance integrates GPS speed over valid sample intervals. Average speed uses those same intervals and top speed records the highest accepted fix. GPS gaps longer than five seconds are excluded from distance and average calculations. Ride duration includes stops after movement begins.
- **Completed trips.** Ending a recorded ride opens its summary and keeps the latest totals on the dashboard for that session. The history lists numbered rides. Tap the eye icon to see start and end times, ride stats, fuel used and estimated cost, and the route when available.
- **Route review.** The offline GPS trace shows recorded endpoints and highlights moving sections below the trip’s average speed. It shows the recorded route without street maps or directions.
- **Background tracking.** An active ride uses Android’s location foreground service. The expandable ride notification shows large live speed, GPS status, duration, distance, average and top speed, remaining petrol range, earbud status, volume, and compatible media controls. Its placement depends on system notification settings.

## Music and earbuds

Use **Choose player** to open an installed app, or use **Follow active player** to pick up a compatible Android media session. A player such as YMusic, Spotify, or YouTube Music can provide track information, artwork, and play, pause, previous, or next controls when it exposes them and Music access is enabled. **Play audio file** opens an audio file directly in Ride Assistant and can continue playing in the background.

The earbud card shows the connected device name when Android provides it. Noise Cancellation, Normal, and Transparency controls are implemented for connected Realme Buds T200. They’re disabled when that model is disconnected or the connected device has no supported mode control. The selected mode reflects the last acknowledgement received by Ride Assistant. A countdown and pulse show a pending automatic switch. Selecting a mode turns **Auto** off until you turn it back on or end the ride.

| Sustained GPS condition | Automatic earbud mode | Media behavior |
| --- | --- | --- |
| 20–40 km/h | Normal | Ramp active media toward 35% |
| Above 50 km/h for five seconds | Noise Cancellation | Ramp active media toward 80% |
| At or below 2 km/h for five seconds | Transparency | Pause active media. Resume the same track with a fade if you move again within one minute and the session still supports it |
| Between those bands | Keep the last mode | Keep the current volume |

The rules run during an armed ride. The earbud **Auto** toggle controls mode switching. Media automation follows the active or chosen player independently. Android volume steps, output devices, and each player’s capabilities affect playback behavior.

## Petrol tracker

Enter tank capacity and starting fuel to show an estimated tank level, fill bar, and red reserve band. Log refills in litres or rupees using the editable petrol price, which starts at ₹111/L. The trip records estimated litres used and their cost.

Fuel use is estimated segment by segment from GPS distance and speed. In Tank settings, each rider can enter tank capacity, current fuel, mileage through 65 km/h, and mileage from 70 km/h upward. The starting mileage values are 62.5 and 55 km/L. The app interpolates between those values at 65–70 km/h. Remaining kilometres use the rider's faster mileage setting. Daily average uses completed rides before today. Until a full week is available it averages over the days since the first ride, including days with no rides. After that it always uses the seven complete calendar days before today. Estimated days divide remaining range by that daily average. Fuel and range update as the app records a ride. The dashboard continues to show the refill warning while the estimate is below the chosen threshold.

## Setup and privacy

1. On first launch, allow notifications for the active ride and enable Music access for controls and track details from other apps.
2. Allow precise location and switch on Android Location and Wi-Fi before starting a ride. If either switch is off, the app shows a themed prompt. The speedometer uses Android GPS speed.
3. Grant Nearby devices if you want Bluetooth device names or compatible earbud controls.

Ride history, GPS traces, and fuel settings are stored on the phone. The project has no sign-in, server, microphone permission, or voice controls. The app can load artwork from URLs supplied by media players.

## Navigation

The **Navigation** tab shows **Coming soon**. Turn-by-turn directions are planned.

## Build from source

Open the repository in Android Studio with JDK 17 and Android SDK Platform 35, then run the `app` configuration. The minimum device version is Android 8.0 (API 26).

From the repository root, build a debug APK with Gradle 8.9:

```shell
./gradlew :app:assembleDebug
```

On Windows, run `gradlew.bat :app:assembleDebug`. The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. The `tests/` directory contains standalone calculation and motion checks plus an Android dashboard instrumentation probe.

