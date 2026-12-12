# Ride Assistant Kotlin and Compose migration

Phase 0, 12 December 2026. Baseline source is the current Java working tree on `main`, app version 0.8.2 (code 8), API 26 minimum and API 35 compile/target. Gradle 8.9, AGP 8.7.3, JDK 17 and Lottie 6.7.1 are the existing toolchain. The POCO reports the same app version and build number. Matching version metadata alone does not establish binary identity with the current source.

## Approval gate

The checkout already contains changes to source, Gradle, the manifest, README and the HTML preview, plus Leaflet assets, screenshot deletions, and untracked research and tooling. Review and commit the intended baseline changes before Phase 1. Then create `kotlin-migration` from that commit. Keep the original Java sources available for differential testing through the Phase 6 parity gate. Remove them in a separate commit after that gate. The current Phase 0 work adds only this plan, migration notes and verification tools.

## Java inventory and Kotlin destinations

Destinations are relative to the eventual app namespace. Keep class names where a class remains and use the corresponding name for composables.

| Java | Kotlin destination and responsibility |
|---|---|
| `MainActivity` | `ui/MainActivity.kt`, ComponentActivity, lifecycle and `RideAssistantApp` navigation |
| `AnimatedIcon` | `ui/components/AnimatedIcon.kt`, Lottie visibility and reduced motion |
| `BudsModeSelector` | `ui/components/BudsModeSelector.kt`, selection and pending switch countdown |
| `DialMotion` | `domain/DialMotion.kt`, unchanged Hermite retarget maths |
| `DialRange` | `domain/DialRange.kt`, three adaptive ranges and qualification windows |
| `FuelEstimate` | `domain/FuelEstimate.kt`, steady, acceleration and range maths |
| `FuelPanel` | `ui/components/FuelPanel.kt`, TankBar, refill entry and tank settings |
| `FuelTracking` | `data/FuelTracking.kt`, fuel ledger, refill replay and warning state |
| `GlassMotion` | `domain/GlassMotion.kt`, pure interaction motion |
| `GlassSurface` | `ui/components/GlassSurface.kt`, surface and blur fallback |
| `GlassSwitch` | `ui/components/GlassSwitch.kt`, toggle appearance and interaction |
| `IconConfig` | `domain/IconConfig.kt`, platform independent icon definitions and timings |
| `LocalPlaybackService` | `service/LocalPlaybackService.kt`, Media3 playback and validated picker URIs |
| `MotionTrail` | `domain/MotionTrail.kt`, time based motion trail |
| `MusicAccessService` | `media/MusicAccessService.kt`, notification listener grant for media session access |
| `MusicPlayer` | `media/MusicPlayer.kt`, player discovery, active sessions and selection |
| `NowPlayingCard` | `ui/components/NowPlayingCard.kt`, media controls, progress and resume outline |
| `RideAudio` | `media/RideAudio.kt`, stop/resume ownership and volume ramps |
| `RideHistory` | `data/RideHistory.kt`, persisted ride records and interrupted ride recovery |
| `RideNotification` | `notification/RideNotification.kt`, XML RemoteViews and ride-scoped controls |
| `RideRouteView` | `ui/components/RideRouteView.kt`, Canvas fallback with prepared route and markers |
| `RideSetup` | `ui/RideSetup.kt`, onboarding and disclosure flow |
| `RideSlider` | `ui/components/RideSlider.kt`, gesture, accessibility and haptics |
| `RouteSegments` | `domain/RouteSegments.kt`, route continuity and below-average classification |
| `SpeedDigits` | `ui/components/SpeedDigits.kt`, drawing helpers shared with the gauge Canvas |
| `SpeedForecast` | `domain/SpeedForecast.kt`, display prediction and braking response |
| `SpeedGauge` | `ui/components/SpeedGauge.kt`, draw-phase needle, digits, scale, sweep and glow |
| `SpeedPolicy` | `domain/SpeedPolicy.kt`, speed bands, countdowns and mode/volume targets |
| `SpeedService` | `service/SpeedService.kt`, foreground GPS adapter and session lifecycle. Extract per-fix logic to `domain/RideSession.kt` |
| `T200Controller` | `bluetooth/T200Controller.kt`, bonded-device check, secure RFCOMM and exact reply protocol |
| `ThemedSheet` | `ui/components/ThemedSheet.kt`, dialogs and sheets with parity for focus and dismissal |
| `TripStreetMap` | `ui/components/TripStreetMap.kt`, restricted WebView wrapped by AndroidView |

Keep the notification XML and icon resources. Reuse bundled Leaflet and its license, UseAnimations JSON and existing artwork. Treat `docs/speedometer-route-preview.md` as reference research. Exclude downloaded APKs, traces, SDKs, keystores, and local build caches. The web preview is documentation and stays outside the Android bundle.

## Shared state and ownership

| State today | Proposed owner and contract |
|---|---|
| `ride_speed`: `ride_started`, `ride_moving_since`, `ride_moving_wall`, `live_fix`, `live_speed`, `live_distance`, `live_average`, `live_top`, `live_fuel_l`, `live_fuel_model`, `live_fuel_price`, `dial_max` | One service-owned session state stream. Publish immutable snapshots with monotonic fix times and a separate wall-clock start. Keep raw measured speed separate from predicted display speed. Persist throttled encrypted checkpoints off the main thread for recovery. |
| `ride_speed`: `buds_manual_override`, `buds_mode`, `buds_next_mode`, `buds_switch_at`, `status`, `music_resume_until` | Explicit UI commands and device/media state flows. Separate requested, pending and acknowledged mode. Clear automatic resume ownership on manual media control and disconnection. Continue speed-based audio policy during a manual buds override. |
| `ride_speed`: `ride_history`, `last_duration`, `last_distance`, `last_average`, `last_top` | Encrypted Room-backed ride repository, typed ride metadata and encoded route. Finalize ride and remove checkpoint in one consistent operation. Preserve the screen's session-scoped completed totals and recovery semantics. |
| `ride_speed` fuel keys and `adaptive_dial`, plus `ride_setup` and `ride_music` | Settings store for user choices. Coordinate fuel ledger updates with ride/checkpoint writes so a crash or refill cannot double debit. Preserve configurable prices, capacity, mileage, refill threshold, last riding day's estimate and player preferences. |
| `AudioManager`, `MediaSessionManager`, Bluetooth profiles, window focus and system animation scale | Lifecycle-aware platform adapters. Build notification and UI from the same session snapshot. Keep view focus, map interaction and transient animations local to their screens. |

## Verification baseline

- `tests/run-java-baseline.ps1` compiled and passed all six standalone Java checks: `DialMotionTest` (including forecast), `DialRangeTest`, `FuelEstimateTest`, `MotionTrailTest`, `RouteSegmentsTest`, and `SpeedPolicyTest`. Port their existing cases directly to JUnit. The initial manual `javac` invocation omitted `SpeedForecast.java` and reported `cannot find symbol` in `DialMotionTest`. The corrected runner includes that dependency.
- The runner uses the golden harness in `tests/golden/`. It calls production Java `SpeedPolicy`, `DialRange`, `FuelEstimate`, `DialMotion` and `SpeedForecast` with a synthetic stop, acceleration, cruise, brake, stop, six-second gap and resume. It accepted 166 fixes, rejected six, and produced 61 route points. Totals were 1.328941 km, 38.895841 km/h average, 85 km/h top and 0.02593479 L. All four regenerated fixtures matched the files in `tests/golden/`.
- The harness mirrors the Android service's integration and route capture loop and part of the gauge on the JVM. It does not execute Android `Location`, the service lifecycle, persisted checkpoints or media and Bluetooth effects. Add direct service/device differential coverage once a replay can drive the Java dashboard. For the Kotlin comparison require exact transitions, timestamps and encoded points, and compare stored floating-point fields with tolerance of one Java `float` ULP or the fixture's decimal rounding, whichever is larger.
- The POCO reported `versionName=0.8.2` / `versionCode=8`. After the phone was unlocked, five process-cold launches reported Android `am start -S -W` `TotalTime` values of **3,725, 4,755, 3,580, 3,445 and 3,488 ms** (median **3,580 ms**). These measure Android launch timing. Time to an interactive dashboard needs a separate readiness signal. One dashboard memory sample measured **100,230 kB PSS** and **235,856 kB RSS**. Local APK `.usb-build/ride-assistant-v0.8.2-osm.apk` is **3,458,755 bytes**. Raw captures are in `.usb-build/migration-phase0/device/`. `tests/device/measure-java-baseline.ps1` also supports `gfxinfo framestats` and Perfetto when supplied a device replay driver. Gauge p95 and replay trace remain unmeasured.
- `DashboardProbe` and `InterfaceMotionProbe` are existing instrumentation sources. Neither was installed or rerun. When porting their cases, check current source assumptions against the probes, including budgets, icon visibility, animation scale, media controls, startup sweep, recovery and dialog behavior.

## Golden master coverage and cross-check

`tests/golden/GoldenMasterHarness.java` replays 172 deterministic fixes (140 s). Its fixtures are `fixes.csv` (the input), `ride-trace.txt` (per-fix ACCEPT or REJECT and state), `gauge-trace.txt` (needle and digit values every 64 ms from a 16 ms frame clock, 2,197 rows) and `summary.txt` (totals, encoded route, and the `PAUSE_AT_STOP`, `VOLUME`, `BUDS_MODE` and `MOVING_SINCE` events). `SpeedService.onLocationChanged` (lines 87-184) and `SpeedGauge.setSpeed`, `enqueueFix` and `trackFrame` (lines 76-147) are transcribed line by line, so the harness is a specification derived from the source, not a run of the real service.

- **Cases covered:** six rejection reasons (before arm time, duplicate timestamp, no speed, speed accuracy 2.5 m/s, stale by 3.5 s, out of order). The exact 5,000 ms contiguity boundary, where 39,000 to 44,000 ms is integrated. A 7 s gap that is excluded. Speed accuracy exactly 2.0 (accepted). A 45 m position fix that is accepted but gets no route point. The dial jumping to 120 above 75 km/h and narrowing again. Needle and digit motion with the forecast window and braking strength. The 5 s earbud retry throttle.
- **The Kotlin port must read `fixes.csv`, not regenerate its input,** and must quantise speed through `Float`. `Location.getSpeed()` returns a `float`, and a `double` shifts the third decimal of some speeds. An early version of the harness made this mistake and a cross-check caught it.
- **Cross-check:** an earlier independent 30-speed harness (since removed) and this one produced the same totals on the same input. 0.206388891 km against 0.206389 km, top 77 km/h on both, 0.011286727 L against 0.01128673 L, and an average of 33.772728 against 33.772727 km/h (1e-6 apart). Two transcriptions agreeing is good evidence, not proof against the real service.
- **Determinism:** two consecutive runs are byte-identical.

## Additional findings from independent review

1. **The on-device probes are welded to the SharedPreferences bus.** `DashboardProbe` writes `live_speed`, `live_fix`, `dial_max` and the fuel keys directly, and reaches private code by reflection: `checkReminder` (line ~217), `restoreLegacyRefill` (273), `remainingRange` (275), `logRefill` (408) and the `RideNotification` constructor (636). Phase 3 removes that bus, so the probes cannot be ported line for line. Phases 2 and 3 need explicit test seams first: a replay source for `RideSession` and internal functions for the fuel ledger. Then rewrite the probes as Compose UI tests.
2. **`FuelTracking.restoreLegacyRefill` and `replayLitres` (lines 130-187) are data migration code.** They parse the ride-history JSON and rewrite fuel figures from route samples, and `DashboardProbe` exercises them. When history moves to Room they need a typed rewrite with their own tests, or an explicit decision to drop them. Dropping them silently would change the displayed tank level.
3. **`SpeedGauge` already caches its housing and face as `Picture` objects,** drives frames from `postOnAnimation`, retargets from the displayed value, runs two `DialMotion` instances (needle and digits), and has a reduced-motion path (`ValueAnimator.areAnimatorsEnabled()`, lines 62 and 115). The Java baseline may already be smooth on a 120 Hz screen, so the Phase 5 gain has to be shown by measurement. Keep both motions and the forecast window in the port.
4. **Earbuds request Transparency while the bike has not moved.** The golden run requests `BUDS_MODE 2` at 6,000 ms, 5 s after arming and before movement starts. The media pause correctly waits for `movingSince`. This matches the code and is preserved in the fixtures. Confirm that it is intended.
5. **`.gitignore` ignores `gradle.properties`** (line 10), which holds `android.useAndroidX=true`, so a clean checkout lacks it and the README works around that with `-Pandroid.useAndroidX=true`. The Kotlin build must commit that setting. `RIDE_ASSISTANT_HANDOFF.md` is also ignored (line 27), so the handoff the first prompt relied on is not under version control.
6. **Test device:** POCO M7 5G (`24108PCE2I`), Android 16 (API 36), arm64-v8a, display modes 120, 90 and 60 Hz. `MainActivity.requestHighRefreshRate` (lines 759-773) picks the highest supported rate up to 120. The device is already on API 36, so the Phase 1 target-API check should confirm what Play requires.

## Ordered implementation and gates

| Phase | Gate |
|---|---|
| 1. Build skeleton | Verify stable compatible AGP, Gradle, Java, Kotlin and Compose via official docs. Pin Kotlin DSL/catalog dependencies and enable verification. Empty Compose shell builds and launches on the POCO. |
| 2. Domain | JUnit parity, GPS acceptance/interval property cases and differential golden replay. Test every threshold and boundary in the source, including 120 km/h scale logic and true stop versus a brief invalid fix. |
| 3. Data | Encrypted storage and settings, atomic ride finalization, backup exclusion, killed process recovery and device check for plaintext. Verify all new native binaries for 16 KB alignment if native encryption is used. |
| 4. Services | Drive the Java/Kotlin replay through the session boundary. Verify foreground operation, stale ride-id rejection, exact RFCOMM framing, manual playback control, local file grant and dedicated GPS thread. Prepare the requested manual device checklist. |
| 5. Compose | Screen-by-screen comparison with the same data, gesture and accessibility checks, reduced motion, benchmark startup/history/ride replay, and Baseline Profile. Record 120 Hz mode and compare p95 and jank on the same device and settings. |
| 6. Hardening and parity | Run lint, review the merged manifest and dependency scan, validate storage/backup protections and WebView restrictions, and exercise an R8 release build. Remove Java in a separate commit only after parity is demonstrated. |
| 7. Play preparation | Use the owner-provided app ID and release inputs. Verify current Play policy on official pages before drafting the checklist, disclosures, privacy policy and listing. Validate AAB contents, native ABIs and signing without publishing. |

## Risks and verification strategy

1. **Timing drift.** Use monotonic time for fixes, band deadlines and audio timers, and wall time for display and history. Compare rejected/duplicate/future/stale fixtures, first motion, separate two- and five-second windows, pending-policy cancellation and interrupted rides. Preserve float conversion and rounding at storage boundaries.
2. **Data mismatch on process death.** Stress termination during checkpoint, refill and finalization, and check totals and stored addresses/routes. New package identity installs separately and existing sideloaded data stays in the old package unless the owner requests a migration.
3. **Device and audio behavior.** Test acknowledged mode, unknown model, disconnected output, manual override, volume ramp, stale media session and explicit pause. Validate secure bonded RFCOMM on real T200 hardware. Bound blocked socket I/O with close and cancellation tests.
4. **Frame time and visual parity.** No per-frame recomposition or route decoding during draw. Compare instrumented frames at a verified refresh rate with animation settings matched. Benchmark cold startup both before and after introducing a profile. Report actual results against the 8.3 ms p95 and five-minute replay goals.
5. **Privacy and networking.** Keep visible OSM credits. Never prefetch public tiles. Preserve a legible saved route when offline or when tiles fail. Audit tile requests, optional geocoding and media artwork separately. Keep the service broker single process, bound network work, validate DNS/connect targets for artwork and exercise release manifest and backup rules.
6. **Packaging and release.** Validate the merged manifest, release bundle, 64-bit and page alignment, and clean checkout build. Scan tracked and bundled files for secrets, test data and local artifacts before signing. Owner decisions and documentation conflicts are in `MIGRATION_NOTES.md`.
