# Migration notes

## Phase 1 toolchain draft

- AGP 9.5.3 comes from the [AGP 9.5 release notes](https://developer.android.com/build/releases/agp-9-5-0-release-notes). It retains JDK 17. Gradle 9.9.4 is pinned to the SHA-256 returned by [Gradle's official checksum endpoint](https://services.gradle.org/distributions/gradle-9.9.4-bin.zip.sha256). The archive downloaded successfully through the official download host and matched that checksum.
- The stable Android SDK 37.2 was confirmed and installed with `sdkmanager`, together with build tools 36.0.0 and 37.0.0. Phase 1 keeps the Java app's target at 35 and minimum at 26. The [Android build documentation](https://developer.android.com/build) describes the minor API DSL.
- Kotlin/Compose compiler 2.5.0 uses [AGP's built-in Kotlin integration](https://kotlinlang.org/docs/compose-compiler-migration-guide.html). The [Compose setup guide](https://developer.android.com/develop/ui/compose/setup-compose-dependencies-and-compiler) lists BOM 2026.12.00, Activity Compose 1.13.0 and Lifecycle 2.11.1. The [AndroidX releases table](https://developer.android.com/jetpack/androidx/versions) and [KSP releases](https://github.com/google/ksp/releases/tag/2.3.15) provide the catalog's Phase 1 references. Versions listed for later phases remain provisional until those phases resolve and verify them.
- Compose and Startup dependencies are scoped to the debug shell in this phase to keep the release manifest comparable with Java. The benchmark skeleton follows [Android's Baseline Profile module setup](https://developer.android.com/topic/performance/baselineprofiles/create-baselineprofile). The app uses the requested small container when dependencies first need to be shared. Phase 1 adds no dependency injection framework.

## Phase 0 source and documentation differences

| Reference | Java behavior to preserve |
|---|---|
| Handoff describes a fixed 0–140 default and tap-based ride controls. | Adaptive defaults on and uses 0–60, 0–90 and 0–120. Fixed mode uses 0–120. Slide right to arm and left to end. |
| Prompt and handoff summarize adaptive as >50 for 3 s and <40 for 5 s. | From 60, sustained >50 for 3 s reaches 90. >75 switches to 120 immediately. From 120, sustained <65 for 5 s reaches 90 unless the <40 rule already selects 60. A discontinuity resets qualifying time. |
| Prompt specifies resuming within 60 seconds. | `RideAudio.RESUME_WINDOW_MS` is 120,000. Preserve the 120-second window and manual pause ownership. |
| Prompt lists stopped volume as 0. | The STOPPED enum contains 0, but `SpeedService` pauses media and clears its applied-volume marker. It does not apply a zero-volume target at a stop. |
| Prompt says recovery salvages an interrupted ride. | `RideHistory` recovers from the persisted metrics. The service retains active route points in memory and can lose those points before finalization. Encrypt the future checkpoint and document any expansion of the recovered fields as a change. |
| Prompt calls `IconConfig` pure. | It references Android and app drawable IDs. Keep semantics and animation timings in a pure catalog and resolve the platform fallback at the UI boundary. |
| Handoff says route review is offline-only. README privacy section still refers to Google imagery. | Trip details use public OpenStreetMap tiles online and a saved route offline. Android Geocoder can resolve endpoints. `docs/speedometer-route-preview.md` describes another app's Google Maps integration and is research. |
| HTML preview includes a Navigation tab. | The current Java app has Ride and Ride Data tabs plus trip details. The browser preview is illustrative. |
| README mentions published v0.8.0. | Current source and installed version metadata are 0.8.2/code 8. The README statement refers to the previous published APK, a separate build. |

## Owner decisions for later phases

- Approve the plan after reviewing the current dirty baseline. Start the migration branch after the intended Java baseline is committed.
- Provide the final `applicationId`, the neutral map contact URL and the release version/code. A changed app ID installs alongside the sideloaded app. Legacy ride and preference data stay in that app unless the owner requests a migration.
- Decide between a hosted map provider, a self-hosted or other MapLibre-compatible source, and licensed offline tiles before Play distribution. MapLibre is a renderer and still needs a tile source. Keep attribution and respect the applicable tile policy. The approval gate leaves the existing public OSM endpoint in place.
- Decide how to provide upload signing credentials locally and where the privacy policy will be hosted. Do not create or modify a signing key without explicit instructions. Review the tradeoffs of the encryption choice after a 16 KB and performance feasibility check.

## Verification limits

- The synthetic JVM replay exercises production Java policy, range, and fuel classes. It mirrors the Android integration loop and is not a service instrumentation run. Gauge frame timing and Perfetto during synthetic device replay are pending. Cold launch and memory were measured on the installed Java build.
- Android instrumentation probes are present but were not run for the baseline. Play eligibility, target API, library upgrades, exact signing workflow, dependency scan and 16 KB compatibility are later gates and have not been verified in Phase 0.

## Phase 1 gate report (build system and skeleton)

Gate run on 2026-12-12 in this clone (`kotlin-migration`). Codex began the phase and stopped at its usage limit before finishing the gate. Claude re-ran every check below from a clean state and finished the report.

| # | Check | Result |
|---|---|---|
| 1 | `gradlew clean :app:assembleDebug :app:assembleRelease :app:assembleBenchmark :app:testDebugUnitTest :benchmark:assemble` | BUILD SUCCESSFUL in 43 s, 191 tasks. The debug unit-test task has no sources yet (`NO-SOURCE`). Java deprecation notes only |
| 2 | `gradlew :app:lintDebug` | Runs. 6 errors, 37 warnings, all in the unchanged Java code. Errors by id: AppCompatCustomView 2, NewApi 2, MissingPermission 1 (`T200Controller.java:137`), ThreadConstraint 1. Two scaffold-introduced errors were fixed earlier. Not fixing the Java findings in Phase 1, as specified. Phase 6 covers them |
| 3 | `tests\run-java-baseline.ps1` | All six Java checks passed. Golden master: 166 accepted, 6 rejected. All four golden fixtures matched. `git diff --stat -- tests/golden` is empty |
| 4 | Merged release manifest | Identical to the Java baseline (109 lines, `Compare-Object` found no difference). The debug manifest removes the launcher filter from `MainActivity` and makes `ShellActivity` the launcher |
| 4 | Release APK size | `app-release-unsigned.apk` 2,816,947 bytes against the recorded Java signed release 3,458,755 bytes. Not like-for-like (unsigned here, signed there, different AGP). Re-measure with the same signing in Phase 6 |
| 5 | Phone install (POCO M7 5G, `7f545f95`) | `com.example.rideassistant.kmig` installed with `-r`, launched with `am start -W` (Status ok, TotalTime 3,547 ms), process alive, no crash-buffer entries. Screenshot `.usb-build/claude-gate1-shell.png` shows "Ride Assistant" and the package id on the dark `#0B1515` background. The real app is still installed, version 0.8.2, untouched |
| 6 | Dependency verification | `gradle/verification-metadata.xml` committed. Tamper test: one character of one checksum changed, build failed with "Dependency verification failed ... activity-1.13.0.aar", file restored and hash confirmed identical |

Notes:
- The debug launch time (3,547 ms) is a debug build with Compose on a cold start. It is not comparable to the Java release cold-start baseline (3,580 ms median) and is not a performance result.
- `gradle.properties` is no longer ignored and is committed.
- Compose and Profile Installer dependencies are scoped to the debug shell so the release manifest and dependency set stay comparable. Phase 5 moves Compose into `implementation`.
- The tracked-file preview before commit contained no APK, SDK, JDK, log or media file.

## Phase 2 gate report (pure logic in `domain/`)

Ported by hand into `app/src/main/java/com/example/rideassistant/domain/`: `SpeedPolicy`, `DialRange`, `DialMotion`, `SpeedForecast`, `FuelEstimate`, `RouteSegments`, `MotionTrail`, `GlassMotion`, `IconConfig`, plus two new composite models. `RideSession` holds the per-fix logic of `SpeedService.onLocationChanged`. `GaugeMotionModel` holds the motion state of `SpeedGauge` (`setSpeed`, `enqueueFix`, `trackFrame`, startup sweep, reset, reduced motion). The Java sources are untouched and still compile.

| # | Check | Result |
|---|---|---|
| 1 | Ported tests | The six Java tests are ported with every original case kept (`DialMotionTest`, `SmallLogicTest` covering DialRange, SpeedPolicy, FuelEstimate, MotionTrail, RouteSegments). 74 JUnit tests in total, 0 failures |
| 1 | Golden differential | `GoldenMasterTest` replays `tests/golden/fixes.csv` through `RideSession` and `GaugeMotionModel` and compares `ride-trace.txt` (173 lines), `gauge-trace.txt` (2,198 lines) and `summary.txt` (28 lines) **line for line, exact text**, which is stricter than the one-ULP allowance. Both scenarios pass: the main run (166 accepted, 6 rejected) and the `compat` run (30 accepted) |
| 2 | No Android in `domain/` | `DomainPurityTest` scans the package and passes. Line coverage of `domain/` is 100% (458 of 458). Branch coverage is 96.2% (329 of 342). The 13 missed branches are short-circuit combinations inside compound conditions (for example `musicActive` false at the stop-pause check) and branches generated for data-class `equals`. None is an untested rule |
| 3 | Java suite and fixtures | `tests\run-java-baseline.ps1` passes, all four golden fixtures match, `git diff --stat -- tests/golden` is empty. The only addition is the new folder `tests/golden/compat/` (see below) |
| 3 | Build | Clean `assembleDebug`, `assembleRelease`, `assembleBenchmark`, `testDebugUnitTest`, `:benchmark:assemble` pass with checksums enforced (exit 0). The merged release manifest is still identical to the Java baseline. Checksum tamper test still fails the build |
| 3 | Lint | Unchanged at 6 errors and 37 warnings, all in the old Java code. No finding in `domain/` or the tests |

### Extra proof beyond the gate

- **Live Java-vs-Kotlin parity** (`JavaParityTest`, package `com.example.rideassistant`). The old Java classes are still in the module, so each pure class is run side by side with its Kotlin port on seeded random input, comparing **raw bits**, not tolerances: 400 random DialMotion scenarios (60 steps each, all three `retarget` overloads, `clear`), 60,000 `SpeedForecast` pairs, 60,000 `FuelEstimate` sweeps over every function, 100,000 `GlassMotion` values, 300 MotionTrail runs, 500 SpeedPolicy and 500 DialRange scenarios with boundary speeds and gaps, 3,000 RouteSegments arrays. All identical. **Delete this test together with the Java classes in Phase 6.**
- **Mutation check.** Three deliberate edits to the Kotlin were each caught: the DialMotion braking slope (3 tests failed, including both golden scenarios), the fuel acceleration coefficient (3 failed) and the 5,000 ms contiguity limit changed to 5,001. The last one is **not** caught by the golden run, whose gaps are exactly 5,000 and 7,000 ms, so the boundary test `aGapOfExactlyFiveSecondsIsIntegratedAndOneMillisecondMoreIsNot` is what protects it. All three were reverted and the suite re-run green.
- **Boundary tests** for `RideSession` (29 cases): speed accuracy 2.0 accepted and 2.01 rejected, arrival delay 3,000 accepted and 3,001 stale, duplicate and older timestamps, before-armed, contiguity at 5,000 and 5,001 ms, dial continuity at 2,000 and 2,001 ms, route spacing at 1,999 and 2,000 ms, accuracy at 30 and 30.01 m, no route before movement, route encoding, first-motion integrates nothing, pause once per stop and only after 5 s and only if moving, an invalid fix mid-stop not restarting the countdown, volume once per band and never at a stop, no music or no headphones, earbud single-flight and 5 s retry throttle, manual override and close, pending earbud mode, summary duration.

### Parity traps handled (so the next phase does not rediscover them)

- Kotlin `Float`/`Double` promotions copy the Java source exactly. Example: `GlassMotion` multiplies in `Float` (`11 * time`, `-9 * time`) and only then widens for `Math.exp`/`cos`/`sin`. `DialMotion` computes `target - from` in `Float` and then widens.
- `Math.round` is `java.lang.Math.round` (ties up). `kotlin.math.round` was not used.
- `Float.compare` is used for the repeat-target check, so `NaN` equals `NaN` and `-0.0` differs from `0.0`.
- `Long` integer division is kept: `fixIntervalMs * 170 / 100`, `(fixIntervalMs * 2 + interval) / 3`.
- `lastFix == 0` and `lastRoutePoint < 0` remain the "no previous fix" sentinels, as in Java. First earbud request therefore cannot fire before `now >= 5000` ms of elapsed time.

### Design decisions

- `RideSession.onFix(fix, environment)` returns a `FixResult` with an immutable `RideSnapshot`, a `FixDecision` (target, pending band, can-apply) and an ordered list of `Effect`s: `MovingStarted`, `SegmentIntegrated`, `RoutePointAdded`, `SpeedObserved`, `HeadphonesDisconnected`, `MusicInactive`, `PauseAtStop`, `ApplyVolume`, `RequestBudsMode`, `StatusChanged`. The order is the order the Java service performed the calls. The service becomes a plain executor in Phase 4.
- The earbud acknowledgement is an input: after `RequestBudsMode`, call `onBudsResult(band, acknowledged, message, manualOverride)`. The golden test acknowledges immediately, as the Java harness did.
- The session never reads the platform. Headphones, music, earbud connection, manual override and the acknowledged earbud mode arrive in `Environment`. Staleness uses the `Fix.arrivalMs` supplied by the caller. `Clock` supplies wall time at first movement and the current time for the summary.
- Dropped on purpose: the `DialRange.KEY` storage key (data layer, Phase 3), and the platform drawable fallback of `IconConfig` (UI layer, Phase 5, keyed by the enum). `FuelEstimate` keeps its Java overloads.
- Not in `RideSession` because they touch storage or the OS: `FuelTracking.recordSegment`/`checkReminder` (the `SegmentIntegrated` effect carries distance and litres for Phase 3), `RideHistory.append` (`summary()` carries the totals), notification, audio and Bluetooth calls.
- The range-change animation (460 ms ValueAnimator) and the needle/scale trails stay in the UI layer in Phase 5. `MotionTrail` is ported and ready.

### Changes outside `domain/`

- `tests/golden/compat/` (four files) is new. It was generated by the unmodified Java harness (`GoldenMasterHarness <dir> compat`) and checked for determinism by running it twice. It is the second differential case. It is not part of `run-java-baseline.ps1`, so nothing guards it against accidental change except the Kotlin test itself.
- `app/build.gradle.kts`: JUnit, `testOptions` system properties for the fixture path, `enableUnitTestCoverage` on debug, and `implementation(compose.runtime)` (see next point). `gradle/verification-metadata.xml` gained checksums for the test and coverage dependencies.
- **Compose runtime is now on the release classpath.** The Compose compiler plugin runs on every Kotlin file in every variant and fails without the runtime ("none could be found") even for files that use no Compose. Codex's Phase 1 scoped all Compose to debug, which broke the first release build once `domain/` entered `main`. The runtime alone is now an `implementation` dependency, the rest of Compose stays debug-only until Phase 5. Cost: unshrunk release APK 2,816,947 to 3,684,382 bytes (benchmark 2,825,199 to 3,692,634), against the Java signed release 3,458,755. R8 in Phase 6 is expected to shrink this. The release manifest is unchanged.

### Not verified

- The golden master is a transcription of the Java service and gauge, not the real classes on a device. Real `SpeedService` behaviour with the Kotlin session is checked in Phase 4 (replay on the phone).
- `GaugeMotionModel` frame timing on a real display is a Phase 5 measurement.
- Fixture latitude and longitude are stored with 7 decimals. The 61 encoded route points still match exactly, but a future fixture with a coordinate within 0.005 of a rounding boundary could differ. Not a problem with the current fixtures.

## Phase 3 gate report (data layer, security)

**Result: PASS.** Clean build of debug, release, benchmark and `:benchmark:assemble` succeeded with strict dependency checksums; 107 JVM tests (74 Phase 2 + 33 new) pass; 26 on-device tests pass on the POCO M7 (API 36) against the `.kmig` package only; `tests/golden/` unchanged.

### What was built (`app/src/main/java/.../data/`)
- `RideDatabase` (Room 2.8.5, schema v1 exported to `app/schemas/`): `rides` (route as binary blob), `ride_checkpoint` (single row, plus `settledKm/settledLitres` so a mid-ride refill is never debited twice), `fuel_ledger` (single row).
- `RouteCodec`: version byte + varint count + zigzag-varint deltas of `[dt, lat x1e5, lon x1e5, speed x10]`. Round-trips 500 random routes exactly, rejects every truncation/trailing byte, and gives the exact arrays `RideRouteView.Prepared` builds from JSON (on-device test via reflection).
- `RideRepository`: Flows; `finalizeRide` saves ride + debits tank + deletes checkpoint in ONE transaction; `recoverInterruptedRide`; `logRefill`; `deleteAllRideData` (one transaction). A `failureHook` lets tests throw inside the transaction.
- `DatabaseKeyStore` + `TinkKeyWrapper` + `RideStore`: random 32-byte key, wrapped with Tink AES-256-GCM under an Android Keystore master key, stored in `noBackupFilesDir`. SQLCipher for Android 4.21.0 opens the DB. Any key/Keystore/open failure returns `StoreState.Failed`; nothing is ever wiped silently. Only `resetEncryptedStore()` deletes, and only when the rider triggers it.
- `AppSettings` (DataStore; defaults as Java, `adaptive_dial` true), `RideSessionRepository` (StateFlow, replaces the SharedPreferences bus), `CheckpointRecorder` (2-5 s throttle, enforced; latest snapshot only; flush on stop; off main thread), `FuelTracking`/`FuelLedger` (pure port), `FuelReminder` (channel `fuel_reminders`, id 10, one warning until cleared), `AppContainer` (manual DI).
- Backup: `dataExtractionRules` + `fullBackupContent` exclude every domain; `allowBackup` stays false. Both attributes verified in the merged release manifest. (Phase 1's "release manifest identical to Java" no longer holds, intentionally.)

### Gate evidence
1. In-memory Room tests (on device): insert, atomic finalise, ledger equals sum of rides over 25 random rides, failure injected at each of 3 points inside finalise rolls back fully and a retry gives one ride / one debit, mid-ride refill debited once, failure during refill and during recovery change nothing, delete-all (and a failed delete-all deletes nothing).
2. Kill test (real): replayed 150-fix ride, checkpoint saved, `adb shell am force-stop com.example.rideassistant.kmig` mid-ride (instrumentation reported "Process crashed"), relaunch: recovered 149 000 ms / 1.49 km / avg 36 / top 36, exactly one ride, tank debited 0.0244 L once, checkpoint gone; second recovery finds nothing.
3. Plaintext check on phone (`run-as`, debug package only): `rides.db` header `0e e4 a7 05 ...` (not `SQLite format 3`), all 256 byte values in first 4096 bytes; no `CREATE TABLE`, table names or coordinates (`1297160`, `12.97`, `77.59`) in the DB or its WAL, even with a ride containing a route stored. Plain `SQLiteDatabase` cannot open it. Wrong key, missing key file and damaged key file each give `Failed` with the data intact.
4. 16 KB alignment: `libsqlcipher.so` PT_LOAD `p_align` = 16384 for all four ABIs (read from the ELF headers of the AAR); `zipalign -c -P 16 -v 4` on the debug APK: "Verification successful", all `.so` OK (sqlcipher, androidx.graphics.path, datastore_shared_counter).
5. Merged manifest has the new backup rules; `git diff tests/golden` empty.

### Decisions
- SQLCipher 4.21.0 passed the 16 KB check, so the Tink-application-layer fallback was not needed.
- Dropped `restoreLegacyRefill`/`replayLitres` (dead: new app ID cannot receive old data). `fuel_model` column kept for forward compatibility. No history importer.
- No ride data, coordinates or device addresses are logged by the data layer (grep clean).
- Room Gradle plugin used for schema export; the plain KSP `room.schemaLocation` argument raced between debug and release KSP tasks and produced an empty-file crash.
- Catalog bumped: Tink 1.24.0, coroutines 1.11.0; added SQLCipher 4.21.0, androidx.sqlite 2.7.1, androidx.test ext 1.3.0.

### Not verified / notes
- Nothing is wired to the UI or service yet (Phase 4/5). `SpeedService` still uses the Java/SharedPreferences path, so the Kotlin store is exercised by tests only.
- Debug APK grew to 24.8 MB (four-ABI SQLCipher + Compose debug); R8/ABI filtering is Phase 6.
- The kill test replays synthetic fixes, not the golden trace, and tests a kill of the instrumented process; a kill during the exact moment of a disk write is covered by the transaction-rollback tests rather than by timing.
- Real-app 0.8.2 (`com.example.rideassistant`) untouched.

## Phase 4 gate report (services, Bluetooth, media)

**Result: PASS with one gate item skipped by the owner.** Clean strict build of debug, release, benchmark and `:benchmark:assemble` succeeded; 147 JVM tests pass (107 earlier + 40 new); 4 service tests pass on the POCO M7 against the `.kmig` package only; `tests/golden/` unchanged. The real app 0.8.2 was never touched.

### What was built
- `bluetooth/T200Protocol` (frames, `awaitReply`, name rule), `T200Controller` (Mutex, 8 s watchdog that closes the socket on timeout AND on caller cancellation, always closes), `RfcommTransport`/`RfcommChannel` interfaces, `BluetoothAudio` (A2DP/HEADSET proxies as a `callbackFlow`, no static fields, secure RFCOMM only, no names or addresses logged). Device must be name-matched AND bonded.
- `media/RideAudioMachine` (pure port of `RideAudio`, all timers kept: 150 ms, 250 ms, 3 000 ms, 120 000 ms, 3 000 ms moving freshness, 2 500/750 ms attempts, 230 ms ramp) behind `PlayerHandle`, `AudioTimers`, `RideAudioEnv`; `RideAudio` (Android glue), `AndroidPlayer`, `Transport`, `MusicPlayer` (16 packages, session flow, local session appended), `MusicAccessService` (empty listener, commented why), `ArtworkGuard`/`ArtworkFetcher`, `AudioUri`.
- `service/SpeedService` (thin shell, `START_NOT_STICKY`, ride-id check, `FLAG_IMMUTABLE`, stops itself with no ride armed), `RideEngine` (runs `RideSession`, carries out effects in order), `LocationSource` + `PlatformLocationSource` (GPS_PROVIDER, 500 ms, 0 m, on a `ride-gps` HandlerThread), single `ride-engine` thread, `LocalPlaybackService` (Media3 `MediaSessionService` + ExoPlayer, `content://` only, persistable grant requested, foreground type mediaPlayback), `notification/RideNotification` (same XML `RemoteViews`, built from `RideSnapshot`, 1 s refresh only while visible).
- Ride finalisation on stop: `recorder.stop()` + `RideRepository.finalizeRide` + latest totals, bounded at 2 s, before `stopForeground`. On timeout the checkpoint stays and is recovered at next launch (logged).
- `RideSessionRepository.running` is now an explicit armed flag (was "snapshot exists"). The service also recovers an interrupted earlier ride before arming, so a new checkpoint cannot overwrite it.
- If the encrypted store cannot open, the ride still runs (no saving) rather than refusing to start.

### Gate evidence
1. Replay through the real service on the phone (`ServiceReplayTest`, debug `.kmig`): the scripted-device effects (MOVING_SINCE, PAUSE_AT_STOP, VOLUME, BUDS_MODE with times) equal the `events:` list of `tests/golden/summary.txt` exactly (18 events, 8x speed); the ride was saved (1 ride, checkpoint gone, distance 1.3289 km). Replay is injected only by instrumentation through `ServiceOverrides`; no exported component.
2. Unit tests pass: T200 (byte-exact frames, valid/garbage/truncated/oversized/wrong-sequence replies, short length, ack rule, timeout closes socket, caller cancel closes socket, stale request cancelled before and after the handshake, one command at a time, unbonded spoof refused), RideAudio state machine (14 cases incl. 120 s window, 3 s confirmation, fade from 0, key retry, track change / destroyed / headphones gone / rider control clear, other player playing, rider volume change), artwork guard (private, loopback, link-local, multicast, CGNAT, v6 unique-local, v4-mapped; https only; image type; 1 MiB cap; DNS change refused; no redirects), `content://`-only URI rule, player selection.
3. Stale intent and no-ride: on the phone, a control intent with no ride armed made the service stop itself; one with a wrong ride id was ignored and the ride continued.
4. Threads: `ride-gps` and `ride-engine` seen in the app's thread list (`/proc/self/task` inside the test and `ps -T` from the host) while the service ran; the foreground notification (id 9, channel `gps_ride_priority`, FOREGROUND_SERVICE flag) was confirmed with `dumpsys notification`.
5. `tests/golden/` unchanged. Release dex contains no `ReplayLocationSource` and no golden assets; the 17 "Replay" strings in release are library names (Media3 ReplayGain, coroutines `replayCache`).

### NOT verified
- **Five minutes with the screen off (gate item 3): skipped at the owner's request.** A 7-minute attempt showed the screen asleep and the service alive, but the test failed on an event-count assumption of mine (later loops start already moving), so it proves nothing. Needs a real ride with the screen locked.
- Artwork DNS rebinding: `HttpURLConnection` cannot pin the resolved address. The guard resolves before and after connecting and requires an overlap, plus https-only, no redirects, image type, 1 MiB cap; a connect-time pin is not possible without a different HTTP client.
- Local playback (Media3) compiles and is registered but was not played on the device.
- Real earbuds (T200 frames, ANC modes), real media-key resume, real GPS fixes: no hardware exercise here.

### Hardware checklist (Appendix D style)
| Item | Status |
|---|---|
| Golden effect list through the real service | device-verified |
| T200 frame bytes and reply parsing | automated |
| Bonded-only earbud selection | automated |
| Pause at stop / resume / fade decisions | automated (fake player) |
| Real earbud mode switch | needs owner |
| Real music app pause/resume | needs owner |
| Real GPS fixes on `ride-gps` | needs owner (thread exists, no outdoor fixes) |
| Screen-off 5 min | needs owner |
| Local audio file playback | needs owner |
| Notification media buttons | needs owner |

### Notes
- Java `SpeedService`, `RideAudio`, etc. remain in `main` and in the release manifest until Phase 6; the Kotlin services are registered in the debug manifest only, with `RideApplication` as the debug application class.
- Phone state: `.kmig` and `.kmig.test` installed; runtime permissions granted to `.kmig` only.

## Phase 5 gate report (Compose UI, solid colours, off-white)

**Result: PASS on the build, tests and gradient checks; two performance targets are NOT met or not demonstrated (listed below), and the side-by-side comparison with the Java screens was not done.** Nothing here was pushed.

### What was built
- `ui/` is a full Compose rewrite, not a conversion: `RideActivity` (edge-to-edge, status bar hidden, asks for up to 120 Hz), `RideApp` (Ride / Ride Data tabs, layout-offset slide pages for Settings and Trip details, `BackHandler` predictive back, permission launchers), `RideViewModel` (500 ms ticker only while resumed), `screens/` (Dashboard, RideData, TripDetails, Settings, Tutorial, SetupDialogs), `components/` (SpeedGauge as one Canvas with cached static parts and draw-phase-only animation, RideSlider, GlassSwitch, BudsModeSelector, FuelPanel, NowPlayingCard, route canvas and street-map WebView, animated icons, sheets).
- No Material library, so no tonal elevation tint. `Modifier.shadow` and every gradient or shader API are unused.
- Tab persistence (`ride_data_open`), return to the dial after 3 s idle, clock = now + 10 min, 500 ms refresh, numbered rides with the eye icon: kept.
- Platform: `targetSdk 36`, edge-to-edge, content descriptions, 48 dp targets, reduced-motion check (`ValueAnimator.areAnimatorsEnabled`), landscape and large screens use the same layouts.

### Owner-approved differences from the Java build (the only intended ones)
1. **Settings page**, opened only by the gear icon at the top right of Ride Data. Holds tank capacity, "Steady mileage near 50 km/h (km/L)" (`FuelSettings.economyKmpl`, default 62.5) and "Steady mileage at 70 km/h (km/L)" (`fastKmpl`, default 55), a **How to use** guide (tank capacity, the two mileages, logging a refill by amount in rupees and by litres), a replay-tutorial button, and a Permissions and setup entry.
2. **First-run tutorial** (six animated steps, Skip / Back / Next, flag `tutorialSeen`), shown before the permission setup sheet.
3. The dashboard fuel panel no longer opens the tank settings on tap (Settings is reachable only by the gear). The "Log refill" button stays on the dashboard.
4. **Delete all ride data** in Ride Data (approved addition), with a confirmation dialog.
5. Location disclosure before the first location permission request, and a notification-listener explanation before the user is sent to its system settings (approved additions).
6. All gradients replaced by solid colours and the off-white family added (spec Appendix B and C).

### Gradient removal (Appendix B), before and after
| Site | Java | Kotlin |
|---|---|---|
| Slider / switch / buds selector track layers | light-to-dark gradient pairs | solid `0xFF080E14`, `0xFF334352`, `0xFF1C2C39` |
| Slider fill track, start and end states | colour ramps | solid `0xFF23AD97` / `0xFF9A524A` (fill), `0xFF15332F` / `0xFF3D242A` (track), per-channel midpoints rounded down |
| Slider thumb | gradient | outer `OffWhite200`, inner `OffWhite300` |
| Gauge bezel (B3) | radial/sweep ramp | solid `0xFF272F30` |
| Needle hub (B2) | steel gradient | solid `OffWhite200`, 1.2 hairline `OffWhite400` |
| Pill surface (B1) | gradient | solid fill plus solid hairline |

Off-white tokens: `OffWhite100 F4F2EC`, `200 E8E5DC`, `300 D6D2C6`, `400 B9B5A8`, `500 8C897F`. `Muted ADBDBA` is kept. The app stays dark.

### Enforcement
- `:app:verifyNoGradients` (wired into `check`) scans `src/main` Kotlin, Java (excluding the Phase 6-bound `java/com/example/rideassistant/*.java`) and XML for `LinearGradient|RadialGradient|SweepGradient|ComposeShader|BitmapShader|ShaderBrush|Shader|Brush.*Gradient|<gradient|tonalElevation|shadow`. **Passed.** The Java sources still contain 13 hits (GlassSurface.java 4, SpeedGauge.java 9) and are deleted in Phase 6.
- Pixel tests on the phone (`FlatColorTest`, 4 tests, all pass): slider track and thumb flat; slider, switch and buds selector contain no colour ramp; gauge bezel (four axes, two offsets each) equals `0xFF272F30`; hub radius samples equal `OffWhite200`. A **negative control** draws a real horizontal gradient and checks the same ramp detector flags it, so a pass is not vacuous.
- Not covered by the pixel test: the launcher art `ride_icon_art.png` (a raster that may contain a gradient) and the Java palettes. See Owner decisions.

### Contrast (WCAG 2.x), computed from the token values
Text needs 4.5:1, graphics 3:1. All text pairs pass (lowest: `OffWhite500` quiet text on `Back` 5.30:1, `Coral` on `SheetBack` 5.87:1, `Red` on `Back` 6.53:1). Primary text on `Back` is 16.57:1, `Muted` on `Panel` 8.59:1, `Mint` on `Panel` 11.03:1, dark text on the mint button 10.77:1.
Graphics that pass: needle hub on face 14.46, thumb on track 11.35, slider start fill on track 4.85, cyan and amber routes on the route background 12.18 and 8.70, tick marks 4.57.
**Graphics below 3:1 (carried over from the Java palette, not changed):** slider track core on panel 1.17, slider end fill on its track 2.48, bezel on back 1.36 and its outline 2.42, dial track on face 1.41, empty tank cell on panel 1.41, panel border `Line` on back 2.24, route contour on its background 1.61. These are decorative or structural surfaces; the information they hold is also carried by the thumb position, the needle, the digits and text labels. Raising them is an owner decision because it changes the look.

### Tests
- 147 JVM unit tests pass (unchanged count). Instrumented on the phone: 3 `CheckpointRecorderTest`, 7 `EncryptedStoreTest`, 13 `RideRepositoryTest` (3 `KillRecoveryTest` cases are skipped by design), 4 `ServiceReplayTest`, 4 `FlatColorTest`, 11 `ScreensTest`, all pass. `GaugeFrameTimeTest` and `RideUiReplayTest` run only with `-Pandroid.testInstrumentationRunnerArguments.frameTimes=true` / `rideReplay=true`.
- `ScreensTest` ports the screen-level cases of `DashboardProbe` and `InterfaceMotionProbe`: section order and content, fuel panel and refill sheet (litres from amount and price), now-playing dimmed and live states with the resume countdown, Ride Data list, gear to Settings, eye to Trip details, empty state, Settings fields, validation and How-to-use guide, tutorial six steps then finish, and Settings and dashboard at 200% font scale.
- **Dropped, with reasons:** `verifySweepInterruption` and `verifyDigitMorphAndRefreshRate` (reflection into the Java `SpeedGauge`; the motion maths is covered by the Phase 2 `GaugeMotionModel` unit tests, the Canvas itself by the frame test); `verifyGpsProcessing`, `verifyLiveAudio`, `verifyFastVolume`, `verifyRideNotification` (service and audio behaviour, covered by the Phase 4 service replay and `RideAudioMachine` tests; the notification was not re-checked in Phase 5); `InterfaceMotionProbe` icon-cue assertions (reflection into the Java `AnimatedIcon`; the Compose icons were checked by eye on the phone, **no automated test replaces them**); `verifyFixedDialAndTrip` Trip details (checked by eye on the phone, including the map, not automated).

### Performance (POCO M7 5G, Android 16, measured here; display supports 120 / 90 / 60 Hz)
| Measure | Java baseline | Kotlin | Note |
|---|---|---|---|
| Cold start, `am start -S -W`, 5 runs | median 3,580 ms (3,725 / 4,755 / 3,580 / 3,445 / 3,488) | 1,522 / 861 / 829 / 837 / 832 ms, median **837 ms** | `.kmigb` benchmark build (not minified, debug-signed) against the Java release build, same phone, measured on different days. First launch includes the tutorial |
| Memory, `dumpsys meminfo` TOTAL PSS | 100,230 kB | **104,430 kB** (+4.2%) | about 8 s after the fifth launch, dashboard idle. Slightly higher, not lower |
| Release APK size | 3,458,755 bytes (signed) | **20,953,589 bytes** (unsigned, not minified) | about 6 times larger: Compose, Media3, Room, Lottie, SQLCipher libraries for four ABIs, four dex files. R8 and resource shrinking are Phase 6; re-measure then. Not a like-for-like comparison |
| Gauge-only animation, 12 s sweep and random-walk speed, 1,450 frames, display at 60 Hz | not measured | UI-thread work p50 3.71 / p95 5.65 ms; GPU p95 7.40 ms; vsync-to-present p50 14.22 / p95 17.85 / p99 19.62 / max 31.97 ms; 1 frame past the platform deadline | **The "p95 frame at or under 8.3 ms at 120 Hz" target is not demonstrated.** UI-thread work and GPU each fit 8.3 ms, but the total present time is above it, and this test ran at 60 Hz because it did not request the high rate |
| Full-app five-minute replay ride (golden replay x2, real service, 24,073 frames, display at adaptive up to 120 Hz) | not measured | **3 frames past the platform deadline (0.012%)**; UI-thread work p50 5.65 / p95 11.13 ms; present time p95 35.7 ms, max 152 ms | "Zero janky frames" is **not** met (3, plus a 152 ms outlier). The p95 UI-thread work of 11.1 ms is above the 8.3 ms budget of a 120 Hz frame. Cause not yet profiled |

No speed-up is claimed beyond these numbers. Baseline Profile and JankStats were not added in Phase 5 (no profile exists, so startup is not tuned); both belong with the R8 work in Phase 6.

### Gate checklist
| Item | Status |
|---|---|
| `verifyNoGradients` and pixel tests | pass |
| Probe cases ported or dropped with reasons | done, see Tests |
| Accessibility and contrast table | done; 8 decorative graphics below 3:1 listed |
| Release manifest | unchanged: still the Java `MainActivity` and Java services until Phase 6; no replay classes in release |
| `tests/golden/` | unchanged (`git diff --stat -- tests/golden` empty) |
| Earlier gates | 147 unit tests, service replay on the phone pass |
| Screen-by-screen comparison with the Java build | **NOT done.** The Java activity is not exported in the debug build and the `java-baseline` APK was not installed beside the Kotlin one. Screens were checked by eye on the phone against the spec only |
| Performance targets | cold start met, memory slightly worse, APK larger (pre-R8), 8.3 ms gauge target and zero-jank replay **not met** |

### Not verified in Phase 5
- Landscape and large screens, reduced motion and predictive-back animation on the device (code is in place; only 200% font is tested).
- Slider drag to start a ride from the UI (Wi-Fi was off on the phone, which raises the accuracy dialog first), tutorial steps 2 to 6 by eye, and tab persistence across a process restart.
- High-refresh behaviour was seen only through the frame-metrics counts above.
- Nothing about earbuds, real GPS or the notification was exercised by hand in this phase.

### Owner decisions (still open)
Final `applicationId`; neutral map-tile contact URL and User-Agent (currently `RideAssistant/0.8.2` with the repository URL); version name and code; map tile provider; signing plan; privacy-policy host; whether to unify the two Java palettes (`Back/Panel/Line/Muted/Coral` and `SheetBack/SheetPanel/SheetLine/SheetMuted/SheetCoral` are both kept); whether the launcher art `ride_icon_art.png` should be redrawn without a gradient; whether to raise the eight sub-3:1 decorative graphics; pushing, renaming or deleting branches (nothing has been pushed).

### Play requirement note
Google Play requires new apps and updates to target Android 16 (API 36) or higher from 31 August 2026, and API 37 from August 2027 (developer.android.com/google/play/requirements/target-sdk). `targetSdk` is 36 now; plan the move to 37 before the 2027 date.

### Notes
- The benchmark build's manifest now launches the Kotlin UI (`.ui.RideActivity`) and Kotlin services so release-like measurements exercise the new app; the release manifest is untouched.
- `connectedDebugAndroidTest` installs and then uninstalls the suffixed `.kmig` app, which removes its runtime grants and test rides. Install with `installDebug` and grant permissions with `pm grant` (suffixed ID only) before running the service tests. The real `com.example.rideassistant` was never installed over, cleared or uninstalled.

## Phase 6 gate report (hardening, parity, Java removal)

**Result: PASS on every build and test item, with the limits listed under "Not verified".** Three local commits: hardening (`9f650d3`), Guava pin, and a deletion-only Java removal (`9a8cded`). Nothing was pushed. `tests/golden/` is identical to the `java-baseline` tag.

### Gate checklist
| # | Item | Result |
|---|---|---|
| 1 | `gradlew clean test lint assembleDebug assembleRelease bundleRelease` from a **clean clone** (`git clone` of the branch, no `local.properties`) | Passed. Release outputs are unsigned and were not installed |
| 2 | Release manifest reviewed, permission table, network security config, backup rules, no cleartext | Done, see below |
| 3 | WebView tests, T200 tests, artwork-guard tests, local-playback URI tests, replay-not-in-release, 16 KB, dependency scan, secrets scan | All pass; details below |
| 4 | Minified benchmark build on the phone, no crash, no missing-class errors in `logcat` | Passed, see "On the phone" |
| 5 | Java removed in its own commit; golden harness reproducible from `java-baseline` | `9a8cded` is deletions only (43 files deleted, 2 build-script lines removed, no added lines). `tests/run-java-baseline.ps1` now exports the Java code from the tag with `git archive`; run after the removal: six Java checks pass and all four golden fixtures match |
| 6 | Final report | This section |

### Parity statement
The Kotlin app keeps the Java behaviour in the A4 table. Evidence per row (all automated, all passing):
| A4 row | Test evidence |
|---|---|
| GPS request, fix acceptance, speed value, ride start, integration, route points | `RideSessionTest` (29 cases, incl. 2.0 / 2.01 m/s, 3,000 / 3,001 ms, 5,000 / 5,001 ms, 2,000 ms spacing, 30 m accuracy), `GoldenMasterTest` (main and `compat` fixtures), `ServiceReplayTest` (real service on the phone) |
| SpeedPolicy, earbud automation, music pause/resume, volume | `RideSessionTest`, `SmallLogicTest`, `RideAudioMachineTest` (13), `ServiceReplayTest` effects equal `summary.txt` |
| DialMotion, SpeedForecast, reduced motion | `DialMotionTest`, `GaugeMotionModelTest` (12), the Java-vs-Kotlin bit-for-bit `JavaParityTest` (8 cases) was run before Java was removed and passed, then deleted with the Java classes |
| Fuel | `FuelTrackingTest` (11), `SmallLogicTest`, `RideRepositoryTest` (ledger and refill by litres and rupees) |
| T200 protocol | `T200Test` (16): byte-exact frames, reply validation, timeout closes socket, bonded-only selection |
| Interrupted ride | `RideRecoveryTest`, `CheckpointRecorderTest`; `KillRecoveryTest` cases are skipped (need a process-kill harness) |
| Notification, background | `ServiceReplayTest` (stale and missing ride id), `FLAG_IMMUTABLE` on every `PendingIntent` (reviewed) |
Counts after Java removal: **146 JVM tests** (154 minus the 8 deleted Java-parity cases) and **49 instrumented tests**, with 5 skipped by design (3 kill-recovery, 2 opt-in timing runs). All pass.

### Permission table (merged release manifest)
| Permission | Why |
|---|---|
| `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION` | Ride speed, distance and route from GPS. Android needs both requested together. No background location |
| `ACCESS_WIFI_STATE` | Verified in use: `RideViewModel` reads whether Wi-Fi is on for the "Turn on Wi-Fi" accuracy hint |
| `INTERNET`, `ACCESS_NETWORK_STATE` | Street-map tiles and https artwork; the network check decides whether the map is worth loading |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_LOCATION` | The ride service keeps GPS running with the screen off |
| `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | The local audio-file player |
| `MODIFY_AUDIO_SETTINGS` | Stepped volume changes during a ride. **Candidate for removal:** the only audio call is `AudioManager.setStreamVolume(STREAM_MUSIC)`, which Android documents as not needing it. Kept because the spec lists it and removal needs a real-device volume check |
| `POST_NOTIFICATIONS` | Ride notification and the fuel reminder |
| `BLUETOOTH_CONNECT`, `BLUETOOTH` (max SDK 30) | Bonded-earbud connection for the T200 modes |
Not requested: background location, `QUERY_ALL_PACKAGES`, storage. Other manifest facts: every component has explicit `exported` (only the launcher activity and the system-protected notification listener are exported), `enableOnBackInvokedCallback="true"`, `usesCleartextTraffic="false"`, `allowBackup="false"`, data-extraction and full-backup rules exclude everything, `debuggable` absent in release.
**Package visibility:** the broad "any launcher app" query was removed. What stays is the `MediaBrowserService` intent query plus the 16 named music apps. The "Choose player" picker was checked on the phone and still lists YMusic, YouTube Music, YouTube, VLC and Music. A music app that has no media-browser service and is not on the list would show by package name. Describe this query on the Play listing.
**Network security config** (`res/xml/network_security_config.xml`): https only, system CAs only (no user-installed CAs, in debug as well), tile host named. **No certificate pinning:** public tile hosts rotate certificates, and a stale pin would break the map in every installed copy until an update ships.

### WebView (`StreetMapPolicy`)
JavaScript on for the bundled page only; file, content and file-URL access off; mixed content never; Safe Browsing on; DOM storage, database, geolocation, multiple windows and automatic popups off; no `addJavascriptInterface`; every navigation denied; every request other than `https://tile.openstreetmap.org/<z>/<x>/<y>.png` answered with 403; renderer crash handled (`onRenderProcessGone` returns true and falls back to the saved native route); page loaded with a neutral base URL. The tile host is one constant (`StreetMapPolicy.TILE_HOST`) and must match the network security config. Tests: 7 JVM URL-matching cases (look-alike hosts, user-info, ports, query, `..` paths, other schemes) and 3 on-phone tests (every setting is applied, other-host navigation and request denied, a page that tries `location.href = https://evil...` stays put). The renderer-crash handler is reviewed, not automatically tested (the framework object cannot be built in a test).
**OpenStreetMap tile policy (owner decision, not chosen):** the public tile servers are not meant for a published app's traffic and may throttle or block it. Options: (1) a hosted tile provider with an API key (cost, a key to protect, simple); (2) a self-hosted tile source with MapLibre (control and cost of hosting); (3) licensed offline tiles (no network, large download). The app works without any of them: the native saved route is always drawn.
**Contact URL:** none is set yet (`StreetMapPolicy.CONTACT_URL = null`). The first version used the placeholder `https://example.com/ride-assistant`; OpenStreetMap answers requests that carry it with a "blocked" picture instead of a map tile (found on the phone, see the follow-up section). Until a real URL is supplied the app sends only `RideAssistant/<version> (Android)` as its identity and no Referer.

### Privacy surfaces
The trip-details screen now says: street names come from the phone's location service, which may send the trip's start and end points to its provider (Android `Geocoder`). For the Phase 7 Data safety form: (a) the geocoder lookup sends two coordinates to the system provider; (b) artwork URLs chosen by the media player are fetched over https (no redirects, 1 MiB cap, image type check), which reveals the phone's IP address to that host; (c) map tiles reveal the viewed area to the tile host. Rides and routes stay in the encrypted database and are excluded from backup. Release builds strip `Log.v/d/i`; the two remaining `Log.w` messages carry no ride data, coordinates or addresses.

### Supply chain and secrets
- **Dependency scan:** 155 resolved release dependencies checked against the OSV database (Maven). One finding: Guava 33.3.1-android, GHSA-xxph-c9ww-hj94 (high, deserialization memory allocation), pulled in by Media3. **Resolved** with a pinned constraint to 33.7.2-android (the first fixed release); rescan: 0 advisories. The app does not deserialize untrusted Java objects, so the exposure was low in any case. The OWASP `dependencyCheck` plugin was not used (it needs an NVD download); OSV was queried with package names and versions only. Gradle dependency verification metadata is regenerated and enforced.
- **Secrets and local data:** 198 tracked files scanned for keys, passwords, tokens, local paths, user names and e-mail addresses: none (only code that reads signing values from `keystore.properties`, and media-session "token" variables). No keystore, APK, zip, log or SDK folder is tracked; git history holds none either. `keystore.properties`, `*.p12`, `*.pfx`, `*.jks`, `*.keystore` are git-ignored. The release APK and AAB (816 extracted files) contain no user name, e-mail, local path or key; the only `/Users/...` string is the SQLCipher vendor's build path inside its `.so`. Golden fixture coordinates are synthetic (12.0, 77.0). **Note:** the git commit author identity in history is the owner's e-mail address; decide whether to keep it before any push.
- **Contents:** the release APK has no replay classes and no golden assets (`ReplayLocationSource`, `summary.txt`, `fixes.csv` absent). `DebugProbesKt.bin` is a coroutines library file.
- **16 KB alignment:** `zipalign -c -P 16` on the release and benchmark APKs passed ("Verification successful"); `libsqlcipher.so` ELF alignment was confirmed in Phase 3.
- **Lint** (`:app:lint`, 0 errors, 20 warnings and hints, none security-related): `AutoboxingStateCreation`, `ClickableViewAccessibility` (map touch listener), `ConfigurationScreenWidthHeight`, `FrequentlyChangingValue`, `GradleDependency` (uiautomator 2.4.1 available), `HardcodedText` (notification layout), `InlinedApi` x3, `NewerVersionAvailable`, `ObsoleteSdkInt`, `OldTargetApi` (target 36 while 37 exists; Play requires 36 until Aug 2027), `RtlEnabled`, `SwitchIntDef`, `UnusedAttribute`, `UnusedResources` x4 (off-white colour mirrors for notifications), `UseKtx`. Before Java removal lint found 32 errors; the 25 in Kotlin were fixed (API-level guards for `ImageDecoder` and the listener-access check, an explicit `BLUETOOTH_CONNECT` check, `super.onStartCommand`, locale reads, `@OptIn`), the other 7 were in Java files that are now deleted.
- **R8:** full mode, `isMinifyEnabled` and `isShrinkResources` on for release and benchmark. Library consumer rules cover Room, Lottie, Media3, Tink, SQLCipher; `app/proguard-rules.pro` only adds the log stripping and keeps source file and line numbers. Keep the `mapping.txt` of each uploaded build for Play de-obfuscation.
- **Signing:** none in the repo. `release` reads `keystore.properties` only if it exists; without it the output is unsigned. No key was created.

### On the phone (POCO M7 5G, Android 16): minified `.kmigb` build
Installed beside the real app (`com.example.rideassistant`, untouched). Walked by hand on the minified build: first-run tutorial (6 steps), location disclosure then the system prompt, setup dialog, dashboard, music-access explanation, "Choose player" picker, slide to start (Wi-Fi off showed the "Enable Wi-Fi" alert, then with Wi-Fi on the ride started and the service ran, "Waiting for GPS", a foreground notification with the ride status appeared; Wi-Fi was turned on only for this and put back off), slide left to end, Ride Data, gear to Settings, save tank capacity (Saved), Back to the previous screen, Log refill by amount (555 rupees at 111 per litre showed 5.00 L and saved). Instrumented tests on the minified build with a test-only keep file (`-PtestBuild=benchmark`): `ServiceReplayTest` (4), `EncryptedStoreTest` (7, SQLCipher and Tink under R8) and the five-minute `RideUiReplayTest` pass; the crash log is empty and no `ClassNotFound`/`NoSuchMethod` came from the app.
The remaining instrumented suites (Room and Compose UI tests) cannot run against a minified build because the test APK is minified separately and its renamed Compose and Room classes no longer match; they pass on the debug build (see below). That is a harness limit, not an app failure, but it means **Room and the Compose screens were checked under R8 by hand only**.
Debug build, full instrumented suite after Java removal: 49 run, 44 pass, 5 skipped by design, 0 fail.

### Final performance (same method as 5.3, minified benchmark build, POCO M7 5G)
| Measure | Java baseline | Kotlin, R8 build | Note |
|---|---|---|---|
| Cold start `am start -S -W`, 5 runs | median 3,580 ms | 1,042 / 880 / 881 / 979 / 812 ms, median **881 ms** | first run includes the tutorial; debug-signed benchmark build, different day from the Java runs |
| TOTAL PSS | 100,230 kB | **65,633 kB** | idle on the tutorial screen after the fifth launch; an unminified build on the dashboard measured 104,430 kB, so the states differ and the saving is not proven |
| Release APK | 3,458,755 bytes (signed) | **10,584,680 bytes** (unsigned, minified) | was 20.95 MB before R8. Still about three times larger: Compose, Media3, Room, Lottie and SQLCipher for four ABIs. AAB 10,707,000 bytes |
| Five-minute replay ride, 24,052 frames | not measured | 3 frames past the platform deadline (0.012%); UI-thread work p50 4.66 / p95 8.97 ms; present time p50 16.8 / p95 30.5 / p99 36.0 / max 77.0 ms | before R8: p95 work 11.13 ms, max 152 ms. The 8.3 ms p95 work target is still slightly missed (8.97 ms); zero-jank is not met (3 frames) |
| Gauge-only animation | not measured | not re-run under R8 (test harness limit above) | last measured unminified: UI-thread p95 5.65 ms, GPU p95 7.40 ms, present p95 17.85 ms at 60 Hz |
No further speed-up is claimed. No Baseline Profile was generated (the AAB contains the profile that a library ships).

### Not verified
- Real earbuds, real GPS fixes, real music apps, vendor battery management, the fuel reminder notification and the notification's media buttons (Appendix D): hardware or outdoor tests, still need the owner.
- The Phase 5 screen-by-screen comparison with the Java build could not be repeated: the Java app is no longer buildable from the tree. It can be built from the `java-baseline` tag if wanted.
- Landscape, reduced motion and predictive-back animation by hand on the phone.
- Renderer-crash recovery, and the `KillRecoveryTest` cases (skipped, need a process-kill harness).
- Release output was never installed or signed; only the `.kmigb` benchmark build was installed.

### Owner decisions and inputs needed for Phase 7
1. Final `applicationId` (currently `com.example.rideassistant`, a placeholder namespace; the debug and benchmark builds add `.kmig` and `.kmigb`).
2. A real, neutral contact URL for the map User-Agent and page origin (none set; OpenStreetMap blocks placeholder addresses such as example.com). Set `StreetMapPolicy.CONTACT_URL`.
3. Tile provider decision (see options above).
4. Privacy-policy host and text (cover geocoder, artwork fetch, map tiles, on-device encrypted storage).
5. Signing and upload-key plan (Play App Signing recommended; create the upload key yourself, store it outside the repo, put the paths in `keystore.properties`).
6. Version name and code (currently 0.8.2 and 8).
7. Developer-account type (personal accounts have extra testing requirements before production).
8. Unify the two Java palettes or keep both; redraw the launcher art (`ride_icon_art.png`) without a gradient or keep it; raise the eight sub-3:1 decorative graphics or keep them.
9. Whether to drop `MODIFY_AUDIO_SETTINGS` after a real-device volume check.
10. The git author identity in history, and the branch push, rename or delete steps (nothing has been pushed).
11. Target API: 36 now; Play moves to 37 in August 2027.

## Phase 6 follow-up: earbud buttons, tutorial over the real home screen, working OpenStreetMap map

Owner requests after the Phase 6 report: the earbud mode buttons were not recognisable as buttons, the welcome tutorial should explain the real home screen as an overlay, and the OpenStreetMap view should actually show. **Owner decision recorded: use OpenStreetMap's public tile server** (the "go ahead" answer to the open tile-provider question). The risks of that choice stay as written above.

- **Earbud mode buttons** (`BudsModeSelector`): each of the three choices is now its own outlined button (mint outline on a panel fill), the selected one is the solid off-white thumb with **dark** text (before: mint text on off-white, which was almost unreadable), labels are 14 sp and read "Noise cancel", "Normal", "Transparency" (was "ANC"). Test: `earbudSelectorShowsEveryChoiceAndMarksTheSelectedOne`.
- **Tutorial** (`Tutorial.kt`): it now draws the real Ride screen with sample values (7.5 of 12 L, a track, connected earbuds), dims everything except the part each step explains, rings it in mint, scrolls the screen so the part is clear of the card, and explains it in a card at the bottom. Seven steps: slider (the real slider slides between start and end), speed dial plus Adaptive (the real needle sweeps), petrol panel, Log refill button, music card, earbud buttons (the real selector cycles Noise cancel, Normal, Transparency), then the Ride Data tab and Settings. Touches never reach the screen underneath; reduced motion stops the demos and the pulse; Back goes to the previous step. Tests: `tutorialWalksSevenStepsThenFinishes`, `tutorialShowsTheRealHomeScreenUnderTheOverlay`.
- **The map never appeared** (found by viewing a seeded ride on the phone; the Phase 6 note that the WebView was reviewed was not enough). Three separate causes:
  1. `StreetMap` treated the first `onPageFinished` as "the page failed" because WebView also reports a finished load for its initial blank page. It now polls for the page's own `fitRideRoute` for up to 12 s before giving up.
  2. `StreetMapPolicy.Client.shouldInterceptRequest` answered 403 for the app's own page (`data:text/html`, a main-frame request), so the page showed "Web page not available, net::ERR_HTTP_RESPONSE_CODE_FAILURE". It now allows that one request (`allowsOwnPage`: main frame and `data:text/html` only). Every other navigation is still refused by `shouldOverrideUrlLoading`, every other request still gets 403.
  3. With both fixed, OpenStreetMap returned its "Access blocked: app is not following the tile usage policy" picture, because of the placeholder identity `example.com`. The identity is removed (see Contact URL above) and real tiles load.
  Regression tests: `theAppsOwnPageLoadsThroughThePolicyClientAndRunsItsScript` (on the phone) and `theAppsOwnMapPageIsAllowedOnlyAsTheMainFrame` (JVM). The two old WebView tests did not catch this because they bypassed `shouldInterceptRequest`.
- **Checked on the phone** (debug `.kmig` and the minified `.kmigb`): a seeded 11.8 km sample ride around central Bengaluru shows the OpenStreetMap street map under the route, with the OpenStreetMap attribution, the start and end markers, the below-average segments in amber and the zoom buttons. The seed is an opt-in helper test (`SeedRideTest`, `-e seedRide true`) and never runs in the normal suite.
- **Results after the change:** 147 JVM tests, 54 instrumented tests (48 pass, 6 skipped by design, 0 fail); lint 0 errors; `verifyNoGradients` passes.
- **Still open for the map:** (a) a real contact URL, (b) OpenStreetMap's public servers are for light use; a published app with many riders should move to the options listed above before launch, and tiles are fetched only for the area a rider opens (never prefetched).

## Follow-up 2: steadier tutorial highlight, one-time bike questions, mileage learning

Owner request (with a screen recording): the tutorial's highlight box moved badly, a one-time popup should ask the bike's mileage and the fuel in the tank, and the app should be able to work out the mileage by itself for a rider who does not know it.

- **Highlight animation.** The recording showed the ring sliding to its next spot while the screen was still scrolling, so it cut the dial in half and crossed the card. Now each step (1) dims the whole screen, (2) scrolls the real screen with a 340 ms ease so the part clears the card, (3) then opens the ring in place with a 260 ms fade and a slight "lens closing" scale. The ring is read live from the layout, never animated across the screen, and is kept inside the screen edge on all four sides. The dial step now includes the clock row so the ring no longer cuts through it. Reduced motion shows the ring at once. Checked by recording the phone screen and stepping through all seven steps.
- **One-time bike questions** (`BikeSetupDialog`, shown once after the tutorial and before the permission sheet; skippable; stored as `bikeSetupSeen`): tank size, petrol in the tank now (with a "The tank is full right now" shortcut), and mileage ("I know it" with a km/L field, or "Not sure"). A typed mileage sets the steady figure near 50 km/h and the 70 km/h figure in the defaults' ratio (0.88). Saving a level corrects the tank baseline. Checked on the minified build: 12 L, level 12, mileage 48 gave "12.0 / 12 L, 506 km remaining" on the Ride screen.
- **Mileage learning** (answer to "can the app find the mileage itself?": yes, from two fills to the top).
  - The refill sheet has a "Not full / Filled to the top" choice. A fill to the top also sets the tank bar to full.
  - With "Not sure" (or "Learn it from my fills" in Settings) the first fill to the top is the starting point. At the next fill to the top the app divides the kilometres it tracked by the litres that fill took, scales both steady-mileage figures by how far its estimate was off, and tells the rider ("Mileage learned: about 50.0 km/L over 200 km").
  - It refuses and says why if less than 30 km was tracked, or if the figures give under 8 or over 150 km/L (a missed ride or a skipped fill), and keeps the old mileage.
  - Limits to know: it only counts distance from rides started with the slider; a partial fill in between breaks the chain; fuel drawn in a different riding style than the estimate curve is averaged into one factor.
  - Stored in DataStore (`learnMileage`, `lastFillFull`), so the database schema is unchanged. `RideRepository.logRefill` now returns the riding since the last fill (`TankStretch`).
  - Tests: `MileageLearningTest` (7), a repository test for the returned stretch, refill-sheet and bike-question screen tests.
- **Results:** 154 JVM tests, 59 instrumented tests (53 pass, 6 skipped by design, 0 fail), lint 0 issues, `verifyNoGradients` passes, release and bundle build, minified build installed beside the real app.
- **Not verified:** the learning result dialog end to end on the phone (it needs two real fills and 30+ km of riding); its maths, the repository hand-off and the screens are tested separately.
