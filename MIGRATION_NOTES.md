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
