# Ride Assistant

**[Open the interactive HTML app preview](https://mark48-50.github.io/ride-assistant/)** · [Preview source](docs/index.html)

Explore the dashboard, ride data, and navigation layout in a browser. Preview values are simulated; GPS, music, and earbud controls require the Android app.

Ride Assistant is a native Android dashboard for motorcycle riders. It brings GPS speed, trip history, petrol estimates, music controls, and supported Bluetooth earbud settings into one screen. The dark dashboard uses large speed digits, a real-time clock, and a slide control for starting and ending rides.

## Riding with fewer phone interactions

Start a ride and pick your music before setting off. Ride Assistant records GPS and fuel estimates in the background, keeps live information together in an Android notification, and can pause music at a stop and fade it back in when you move again. The ride summary is ready to review once you park.

Keep your attention on traffic and handle the phone when parked. Use the motorcycle’s instruments for speed and fuel decisions. Loud audio and noise cancellation can make traffic harder to hear, so use a level and mode that let you hear your surroundings.

## GPS dashboard and ride history

- **Ride control.** Slide right to arm GPS tracking and left to end it. The startup needle sweep is visual. Duration, distance, average speed, and top speed start at zero and begin recording when GPS first reports movement above 2 km/h.
- **Speedometer.** Choose a fixed 0–120 km/h dial or an adaptive dial with 0–60, 0–90, and 0–120 km/h scales. A segmented petrol bar below the dial shows litres remaining and marks the refill threshold in red. The needle and digital readout animate between accepted GPS samples. The dashboard requests up to 120 Hz on supported displays.
- **Measurements.** Distance integrates GPS speed over valid sample intervals. Average speed uses those same intervals and top speed records the highest accepted fix. GPS gaps longer than five seconds are excluded from distance and average calculations. Ride duration includes stops after movement begins.
- **Completed trips.** Ending a recorded ride opens its summary. Ride Data keeps the latest totals for that session and lists numbered rides in a timeline. Tap the eye icon to see start and end times, ride stats, fuel used and estimated cost, and the route when available.
- **Route review.** Trip details show the recorded GPS track, its endpoints and slower stretches in amber. Builds configured for Google Maps add a dark street-map preview and a **Track only** switch. The track drawing works offline. A loop that ends at its exact starting coordinate uses a shared start/end pin on the street map.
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

The app estimates fuel use for each GPS segment from distance, speed, and positive acceleration. The default steady mileage is 62.5 km/L near 50 km/h and 55 km/L at 70 km/h. Mileage falls further at higher speeds, and hard acceleration adds fuel use over the steady estimate. Tank settings let you edit the mileage values and correct the estimated fuel level. Range is remaining fuel multiplied by the effective mileage from all tracked riding since the last logged refill, including the active ride. Over the first five kilometres the estimate blends in the configured faster mileage. Estimated days use that range and the distance from the most recent day with completed rides. The trip details show estimated fuel used, fuel cost, and average mileage. The dashboard shows a refill warning while the estimated range is below the chosen threshold.

## Setup and privacy

1. On first launch, allow notifications for the active ride and enable Music access for controls and track details from other apps.
2. Allow precise location and switch on Android Location and Wi-Fi before starting a ride. If either switch is off, the app shows a themed prompt. The speedometer uses Android GPS speed.
3. Grant Nearby devices if you want Bluetooth device names or compatible earbud controls.

Ride history, GPS traces, and fuel settings are stored on the phone. Opening trip details can request map imagery from Google and send the two endpoints to Android’s geocoder to resolve street addresses. Coordinates are displayed when an address is unavailable. The app can also load artwork from URLs supplied by media players.

## Animated controls

Ride Assistant uses bundled UseAnimations icons for media, route, and dashboard controls. The controls respect Android's system animation setting. [Icon sources and animation triggers](docs/animated-icons.md)

## Build from source

Open the repository in Android Studio with JDK 17 and Android SDK Platform 35, then run the `app` configuration. The minimum device version is Android 8.0 (API 26).

To enable street maps, enable **Maps SDK for Android** in your Google Cloud project. Restrict its API key to that SDK and the Android app `com.example.rideassistant` with the SHA-1 fingerprint of the certificate used to sign the build. Set `RIDE_MAPS_API_KEY` in the build environment or your personal Gradle properties file, then rebuild. [Google Maps Android setup](https://developers.google.com/maps/documentation/android-sdk/config)

The public release APK has no Maps key. Its ride history shows the saved GPS track with the **Track only** view. A private build with your own key adds Google street imagery.

From the repository root, build a debug APK with Gradle 8.9:

```shell
./gradlew :app:assembleDebug -Pandroid.useAndroidX=true
```

On Windows, run `gradlew.bat :app:assembleDebug -Pandroid.useAndroidX=true`. The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. The `tests/` directory contains standalone calculation and motion checks plus an Android dashboard instrumentation probe.


