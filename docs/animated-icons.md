# Ride Assistant animated icons

Ride Assistant uses the native Lottie Android renderer and bundles the JSON files so the dashboard works offline. [AnimatedIcon](../app/src/main/java/com/example/rideassistant/AnimatedIcon.java) loads compositions when their views first become visible and shares Lottie's composition cache. [IconConfig](../app/src/main/java/com/example/rideassistant/IconConfig.java) defines the assets, fallback vectors, clip durations, and looping behavior.

| Control | Verified UseAnimations ID | When it moves |
| --- | --- | --- |
| Ride tab | Native speedometer vector | A 200 ms pulse when the whole-number GPS speed changes on the active Ride tab. |
| Fuel estimate and range | Native pump vector | A 200 ms pulse when the displayed tank level or remaining range changes. The icon and warning turn red for low fuel. |
| Clock and ride duration | [`clock`](https://useanimations.com/icons/clock.json) | A short tick at a displayed minute change. |
| Ride Details Back | [`arrow-left`](https://useanimations.com/icons/arrow-left.json) | A 180 ms cue on pointer hover or press. Activation closes the details screen. |
| Ride start | [`target`](https://useanimations.com/icons/target.json) | A 360 ms cue when a live ride starts or its summary is revealed. Saved start markers stay still. |
| Ride end | [`circle`](https://useanimations.com/icons/circle.json) | Static red marker on saved rides. |
| GPS route | [`map`](https://useanimations.com/icons/map.json) | Repeats only when saved route processing takes long enough to show the loading state. Stops once processing finishes. |
| Play and pause | [`play-pause`](https://useanimations.com/icons/play-pause.json) | A reversible 230 ms transition when the media session changes state. |
| Previous and next | [`skip-back`](https://useanimations.com/icons/skip-back.json), [`skip-forward`](https://useanimations.com/icons/skip-forward.json) | A 320 ms cue when the control is activated. |
| Connected audio device | [`headphones`](https://useanimations.com/icons/headphones.json) | A 320 ms cue when the audio device connects, disconnects, or changes. |
| Adaptive dial | [`toggle`](https://useanimations.com/icons/toggle.json) | A 240 ms transition on a confirmed toggle change. Turquoise indicates Adaptive. |
| Ride Data tab | [`bar-chart-2`](https://useanimations.com/icons/bar-chart-2.json) | Plays once when the tab is selected. |
| Ride History details | [`visibility-v3`](https://useanimations.com/icons/visibility-v3.json) | Eye icon beside the numbered ride. New rows fade and slide in once when they are appended. |

The [UseAnimations catalog](https://useanimations.com/icons.json) lists these assets under the MIT license. The catalog has no suitable speedometer or fuel pump icon. The needle, tank level, route path, and typography use the app's own drawing and layout code.

On Android, turning system animations off makes icons settle on their static state, skips timeline entry effects and GPS looping, and updates the gauge directly.

## Device verification

The Android probe in `tests/device/InterfaceMotionProbe.java` passed with the animator scale at 1× and 0× on a POCO M7 5G. It checks lazy loading, visible icon rendering, tab navigation, playback and toggle states, the GPS loading loop and its stop condition, the saved route, and the focusable Back action. It uses a fictional route for the trip detail screen.
