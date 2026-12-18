# Speedometer 1.3.0: GPS and gauge investigation

Analyzed the exact APK installed on the POCO M7 5G. The SHA-256 digest of the installed base APK and the user-supplied `gps.speedometer.gpsspeedometer.odometer_1.3.0.apk` matches: `828438671510DCCAC32B34921FF5D5270BAB8BFDC7127E761650ECE59760E4EA`.

## What the shipped code shows

- **Location inputs:** the app requests a Google Play services fused location stream with a 1,000 ms interval, a 1,000 ms fastest interval, and priority value `100` (high accuracy). It also requests Android `GPS_PROVIDER` updates every 1,000 ms with a 1 m distance threshold. A separate current-location service requests GPS every 5,000 ms with a 1 m threshold. Evidence: DEX `classes2.dex`, around `0x6ac3e4–0x6ac494` and `0x248058–0x248066`.
- **Wi-Fi:** the APK requests network state and internet, but does **not** declare `ACCESS_WIFI_STATE` or scan Wi-Fi signal strength in the traced speed path. The fused provider may internally use Wi-Fi or cellular signals to help locate the phone; that is not the same as calculating bike speed from Wi-Fi strength.
- **Fix filtering:** the app's `py.h(Location)` path examines the fix timestamp, `Location.getSpeed()`, distance and time relative to a prior fix, speed bounds, and location accuracy. One branch blends latitude/longitude with the previous location using accuracy-derived weights. Obfuscation and multiple branches prevent claiming one simple universal speed formula. Evidence: DEX around `0x2096ac–0x209e10`.
- **Gauge animation:** the dashboard method `sh3.l0` converts speed from m/s to display units, clamps it to the dial limits, cancels the previous gauge animator, and starts a new `ValueAnimator` **from the gauge's currently displayed speed** to the new target. It uses `DecelerateInterpolator` and a fixed **2,000 ms** duration. The animator's update callback changes the current gauge speed and invalidates the view. The separate digital speed text receives the current speed directly. Evidence: DEX around `0x2afe04–0x2aff30` and `ta2.a` around `0x277ccc`.

## Why the needle looks smooth

GPS fixes are relatively sparse; the UI fills the time between accepted fixes with animated frames. Starting each animation at the **current rendered position** avoids snapping when a new fix arrives mid-motion. The location filter reduces implausible jumps before the animation sees them. A two-second animation also causes visible lag during fast acceleration or braking, so copying that duration blindly would conflict with Ride Assistant's quick-response goal.

Ride Assistant currently requests raw GPS every 500 ms, rejects stale fixes and speed accuracy worse than 2 m/s, and animates accepted speed changes over **80–180 ms**. If actual fixes arrive around once per second, the needle finishes early and holds between fixes. A sensible experiment is to log real fix intervals and frame times on the next ride, then try a retargetable animation lasting closer to the observed fix interval while limiting lag on large changes. Keep the displayed-speed state separate from the GPS measurement used for distance and fuel.

## Repeat the inspection

From the project folder, run:

```powershell
.\tools\inspect-speedometer.ps1 -ApkPath 'C:\Users\harish\Videos\gps.speedometer.gpsspeedometer.odometer_1.3.0.apk'
```

The script writes the APK hash, manifest permissions, DEX disassembly, and a searchable index of location and animation calls under `.usb-build\speedometer-evidence`. The DEX files are large; the output folder is ignored by Git. This is static APK evidence, not a road test or a claim about actual GPS fix cadence on this phone.
