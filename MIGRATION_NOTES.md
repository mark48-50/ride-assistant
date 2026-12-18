# Migration notes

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
