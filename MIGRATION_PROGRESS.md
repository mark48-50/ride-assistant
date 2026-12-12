# Migration progress

## Phase 6 complete (gate reported 2026-12-13)

Hardened manifest, locked-down map WebView, R8 minify and shrink, Guava pin, lint clean, Java removed in a deletion-only commit, clean-clone build passes. Details and limits: `MIGRATION_NOTES.md` "Phase 6 gate report". Phase 7 (Google Play preparation) starts only when the owner asks; its inputs are listed in the notes.

## Phase 5 complete (gate reported 2026-12-13)

Compose UI, Settings page, How to use guide and first-run tutorial are built. `verifyNoGradients` and the pixel tests pass. Two performance targets are not met and the Java comparison was not done; see `MIGRATION_NOTES.md` "Phase 5 gate report". Next: Phase 6 (hardening, R8, Java removal) only after the owner says go.

## Phase 4 complete (gate passed 2026-12-12)

- Branch `kotlin-migration`. Local tags: `java-baseline` (`bd683c4`), `phase-1-complete`, `phase-2-complete`. Nothing has been pushed.
- `domain/` holds the ported pure logic plus `RideSession` and `GaugeMotionModel`. 74 unit tests pass, `domain/` line coverage 100%, branch 96.2%. The golden master matches exactly for the main and `compat` scenarios, and `JavaParityTest` shows bit-identical results against the live Java classes.
- Gate details are in `MIGRATION_NOTES.md` ("Phase 2 gate report").

## Earlier notes (Phase 4 entry points)

Entry points from Phase 2: `RideSession.summary()` feeds `RideRepository.finalizeRide`, `Effect.SegmentIntegrated` feeds the fuel ledger, `RideSnapshot` feeds `RideSessionRepository`.
Before Phase 3 starts the encryption choice needs the 16 KB alignment check described in the prompt.

## Open owner decisions

Final `applicationId`, neutral map contact URL, version name/code, map tile provider, signing plan, privacy-policy host.

## Housekeeping

- `JavaParityTest` and the Java classes are deleted together in Phase 6.
- `tests/golden/compat/` is not covered by `run-java-baseline.ps1`.

## Owner request received during Phase 4 (not yet built; belongs to Phase 5 Compose UI)
1. Settings page, opened ONLY by a settings icon at the top right of the Ride Data screen. Holds things not changed every ride: tank capacity, steady mileage at 50 km/h, steady mileage at 50-70 km/h (feeds `FuelSettings.economyKmpl` / `fastKmpl`, tank capacity feeds `FuelLedger.capacityL`), and log-refuel (by rupees or by litres).
2. A "How to use" guide, reachable from Settings, explaining how to set tank capacity, the two steady mileages, and how to log a refuel by amount or litres.
3. First launch: an animated step-by-step tutorial with key-frame instructions (uses `settings.setupSeen`).
Interpretation to confirm: "steady mileage at 50 km/h" = economy mileage, "50-70 km/h" = fast mileage (defaults 62.5 and 55 km/L).
Phase 4 status: code written and compiling; unit tests written but the last test run was interrupted by the user and has not been checked.
