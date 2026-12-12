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
