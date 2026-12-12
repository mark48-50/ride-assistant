# Migration progress

## Phase 1 complete (gate passed 2026-12-12)

- Branch `kotlin-migration`, local tags `java-baseline` (at `bd683c4`) and `phase-1-complete`. Nothing has been pushed.
- Toolchain: AGP 9.5.3, Gradle 9.9.4 (checksum-pinned), Kotlin 2.5.0, Compose BOM 2026.12.00, JDK 17. Details and sources are in `MIGRATION_NOTES.md`.
- Gate 1 results are in `MIGRATION_NOTES.md` ("Phase 1 gate report").

## Next: Phase 2 (pure logic in `domain/`, no Android imports)

Start with `SpeedPolicy`, `DialRange`, `DialMotion`, `SpeedForecast`, `FuelEstimate`, `RouteSegments`, `MotionTrail`, `GlassMotion`, then `RideSession` and `GaugeMotionModel`. Differential-test against `tests/golden/`.

## Open owner decisions

Final `applicationId`, neutral map contact URL, version name/code, map tile provider, signing plan, privacy-policy host. Local `kotlin-migration` is based on the committed baseline `bd683c4`.
