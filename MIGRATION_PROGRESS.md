# Migration progress

## Phase 3 complete (gate passed 2026-12-12)

- Branch `kotlin-migration`. Local tags: `java-baseline` (`bd683c4`), `phase-1-complete`, `phase-2-complete`. Nothing has been pushed.
- `domain/` holds the ported pure logic plus `RideSession` and `GaugeMotionModel`. 74 unit tests pass, `domain/` line coverage 100%, branch 96.2%. The golden master matches exactly for the main and `compat` scenarios, and `JavaParityTest` shows bit-identical results against the live Java classes.
- Gate details are in `MIGRATION_NOTES.md` ("Phase 2 gate report").

## Next: Phase 4 (services, Bluetooth, media) (encrypted Room database, DataStore settings, `RideSessionRepository`, checkpoint, backup rules)

Entry points from Phase 2: `RideSession.summary()` feeds `RideRepository.finalizeRide`, `Effect.SegmentIntegrated` feeds the fuel ledger, `RideSnapshot` feeds `RideSessionRepository`.
Before Phase 3 starts the encryption choice needs the 16 KB alignment check described in the prompt.

## Open owner decisions

Final `applicationId`, neutral map contact URL, version name/code, map tile provider, signing plan, privacy-policy host.

## Housekeeping

- `JavaParityTest` and the Java classes are deleted together in Phase 6.
- `tests/golden/compat/` is not covered by `run-java-baseline.ps1`.
