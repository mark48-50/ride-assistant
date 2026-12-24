# Ride Assistant React Native migration progress

## v0.9.3 secure in-place update

The separate secure test build passed full lint and launched on the phone. A deliberately wrong signing pin showed the blocking violation message; restoring the valid build preserved its sample fuel. The production-pinned build passed full lint, was signed with the existing certificate, and installed in place. Saved ride count, total recorded distance, and displayed petrol level matched before and after without publishing personal values. Four separate Ride Assistant demo packages were removed. Real-road GPS, media playback, and earbud switching were not tested during this stationary upgrade.

## Navigation dashboard rail, v0.9.2 (2026-12-20)

Selected layout: a taller, map-first Navigation view with the active guidance header in one row, route metrics and odometer on the left, and a compact music card on the right. The active dashboard now reserves 160 dp instead of a full-width 236 dp music row plus separate metrics and odometer rows. The Navigation tab has no earbuds-mode panel when earbuds are disconnected. The music card retains playback, seek, access and auto-resume countdown actions. Version code 11 was built and installed over the main package with the existing signing certificate; no uninstall or data clear. Saved rides and fuel were checked before and after without publishing personal values. On the isolated `.rntest` package, a shared coordinate imported, the route drew on the map, navigation started and the rail/map transition rendered. A stationary test does not verify real GPS turns, speed, earbud controls or playback. Full release lint was excluded because the lint dependency was unavailable in the local build environment. No commit or push was made.


## v0.9.1 main-app update (2026-12-19)

Built version 0.9.1 (code 10) with the embedded Android speed gauge. Signed with the existing key whose certificate SHA-256 starts `588698b5`, matching the installed 0.8.2 main app. Installed in place with `adb install -r`; no uninstall or data clear. Saved rides and the fuel card were checked before and after without publishing personal values. The exact post-update preference value could not be read because the release build is not debuggable; the local pre-update backup is in ignored `app/build`. The first-run tutorial and optional bike questions appeared on the updated app; skipped without changing the fuel settings. The `.rntest` build had already shown gauge range morph and tutorial needle motion. No real GPS ride was performed. Release build passed with the unavailable offline lint dependency tasks excluded; `:app:test` found no Gradle unit test sources. APK scan found no Google Maps key, private key, signing key file, local preferences or ride history.

## Native speed gauge in the React Native Ride screen (2026-12-19)

Replaced the React Native SVG speed dial with a React Native view wrapper around the existing Android `SpeedGauge`. React Native still owns the Ride screen and controls; Android draws the gauge and runs the established `DialMotion`, range morph, LEDs and numeric animation. The bridge passes speed, GPS fix time, range and startup sweep together. The tutorial's one-time speed demo is supported without starting a ride. The package exposes the manager to React Native's lazy view-manager loader.

Built and installed only `com.example.rideassistant.rntest` on the POCO. Verified on phone: cold launch renders the gauge; Adaptive off/on morphs 0–60 to 0–120 and back; the tutorial demo visibly moves the needle and digits through multiple speeds, then resets to zero on Skip. A recorded range transition had 2 janky frames of 208 (0.96%), 95th percentile 17 ms; the tutorial demo plus spotlight overlay had 5 of 478 (1.05%), 95th percentile 28 ms. These are short UI probes, not a real GPS ride or a full performance comparison against the former SVG view. Next: verify needle response and automatic 0–60/90/120 transitions during an actual ride, and check the native dial against light mode.

Scope: change this checkout only. The Kotlin `harish-publish` folder is read only. Install and test only `com.example.rideassistant.rntest`; preserve the main app, its saved rides and fuel. No commit or push.

Reference dirty tree inspected read only: `RideApp.kt`, `UiState.kt`, `RideData.kt`, `TripDetails.kt` plus the untracked `TripCounter.kt` and its Android test. These add comma-formatted distance totals, an all-rides total in Trip Details, and rolling changed digits without replaying from zero when a saved ride opens. Preserve these behaviors in the React Native port.

Status meanings: **Not started** = no implementation; **Built** = code compiles or UI exists but action and persistence are not verified on the phone; **Verified on phone** = action and saved data were exercised on `.rntest`.

| Item | Status | Evidence / remaining work |
| --- | --- | --- |
| 1. Cold start, five debug and release-like runs | Built | Debug baseline in `app/build/migration-debug-before.json`: amStart median 3321 ms; React visible median 5358 ms. Release-like baseline in `app/build/migration-release-before.json`: amStart 2238, 1475, 1317, 1769, 1393 ms (median 1475); React visible 3627, 2311, 2153, 2804, 2166 ms (median 2311). Both had five force-stop launches on `.rntest`. Debug overhead is significant; no new startup fix or after measurement yet. |
| 2. Encrypted ride storage, checkpoints, interrupted recovery and safe import | Not started | Existing SharedPreferences `ride_speed` holds `ride_history`, `fuel_remaining_l`, and `fuel_capacity_l`. Kotlin Room/SQLCipher sources require a behavior port and idempotent sample-data migration. |
| 3. Full fuel settings, full-tank refill and mileage learning | Blocked | React Native settings and refill sheets call the native fuel bridge. On `.rntest`, saved 9 L tank and 2 L level, restarted and confirmed persistence, rejected an empty refill, logged 1 L and confirmed card rose to 3 L, logged a first full fill and confirmed baseline message, then logged a second full fill without riding and confirmed "Not enough riding yet" with mileage unchanged. A true 30+ km calibration needs a real ride and second measured full fill, so this cannot be Verified on phone here. Still test the pure learning calculation and implausible input in item 9. Main app untouched. |
| 4. Ride Data gear, delete action, total distance, trip counter | Verified on phone | On `.rntest`, injected one disposable 1.25 km ride and confirmed count/total; opened the confirmation, cancelled once, then deleted and confirmed 0 rides/0.00 km. Directly checked preferences afterward: `ride_history=[]`, `fuel_remaining_l=9.0`, `fuel_capacity_l=9.0`. Rebuilt/reinstalled, confirmed light-theme heading/history contrast and that the gear opens Settings. Main app and rides untouched. |
| 5. Seven-step tutorial, bike questions and replay | Verified on phone | Kotlin `Tutorial.kt` and `SetupDialogs.kt` read. React Native `Onboarding.js` shows seven steps over the live dashboard, highlights each area, scrolls to music/buds, animates the cutout, runs one-shot sample slider/dial/buds demos, and respects reduced motion. On `.rntest`, advanced through all seven steps, saved a 9 L full tank with "Not sure", restarted and confirmed the tutorial and bike questions stayed dismissed. Settings replay reopened step 1; slider demo moved then rested, cutout aligned with the slider; skipping replay returned to Ride without repeating bike questions. Initial permission-sheet-to-tutorial sequence and reduced-motion system setting still need broader item 7/8 tests. |
| 6. Music and earbuds behavior | Blocked | React Native music and T200 cards are wired to native media/Bluetooth. On `.rntest` with T200 connected, tapped Normal, ANC and Transparency: each mode was acknowledged and persisted as 1, 8, 2 respectively; manual choice disabled Auto, and Auto was restored afterward (`buds_manual_override=false`). Media card rendered but phone had no active player and music access was disabled, so play/pause/seek, automatic stop/resume and the two-minute outline cannot be Verified on phone. Kotlin media state-machine cases were reviewed against Java `RideAudio`; broader pure tests belong to item 9. |
| 7. Tools, Navigation, permissions, setup and remaining dialogs | Built | Tools, converter, planner and speed-check verified earlier. Claude, 2026-12-19: on `.rntest`, verified RN Navigation start, mute, pan, recenter and end with a synthetic position; fixed clipped music card, map buttons over the credits, header box swallowing map touches, and a second native button after End. `ThemedSheet` now renders through React (`Sheet.js`): verified setup sheet, location/Wi-Fi warning, low-fuel warning and all three mileage-test dialogs. Not verified: music player picker (needs earbuds connected), real turn guidance and speed (needs a ride). `RideAbout` is only reachable from the native Settings, so `.rntest` shows no About page. |
| 8. Shared motion, page/sheet transitions, rotation and reduced motion | Built | Some local animations exist; no app-wide tokens or complete fallback coverage. |
| 9. Storage, migration, recovery, fuel, replay, gauge, map and screen tests | Not started | Port Kotlin test cases and run on isolated test build. |
| Extra: Kotlin Media3 state machine | Not started | Current Java media services work differently. Preserve pause ownership, fade, resume window, session controls and artwork behavior while porting. |
| Extra: explicit storage failure and reset UI | Not started | Kotlin store surfaces failure without deleting data; port with encrypted store. |

Data retention contract: preserve saved `ride_history` and `fuel_remaining_l` plus `fuel_capacity_l` from the `ride_speed` SharedPreferences file. Test copies first. Import must be repeatable, verify new records before retiring old data, and leave old data untouched on failure.

Next step: item 8 (motion tokens and reduced motion), then 2, Extras, 9. Item 1 is skipped per the active goal.

Before any upgrade of the main app: the React surfaces are gated on the package name ending in `.rntest`, so a main-app build would still show the Java screens. Remove that gate only as part of the final upgrade.

Build: `app/build/ride-rntest.init.gradle` with `.gradle-tools/gradle-8.9`, then install `app/build/outputs/apk/debug/app-debug.apk`.

## Theme and About goal (Claude, 2026-12-19) — Built, partly verified
- One palette: `react-native-ui/colors.json` (copied into assets for Java). Dark values are the old literals.
- Live switching on `.rntest` without activity restart: `MainActivity.applyTheme()`, `rideTheme` event, `theme.js`. Manifest handles `uiMode`. Non-`.rntest` still recreates.
- Settings: "Use system theme" + "Dark mode" (own toggle; RN `Switch` crashes under this activity theme). RN About page (`About.js`).
- Verified on phone: five tabs in dark match the earlier look (Settings changed on purpose); five tabs in light; dark-to-light switch from Settings with the same process; tool dialogs, destination and refill sheets in light; About scrolls in light.
- Verified 2026-12-19 (later run): system theme followed live with a popup open, during navigation (made-up GPS) and during an active ride, same process; saved-ride screen and map in both looks; warning, setup and tutorial; startup is light with app=Light and phone=dark.
- Not verified: switching while music plays, notification appearance, music picker.
- Owner decided 2026-12-19: no developer name, support email or privacy link on the About page.

## Tutorial highlight and ride-history encryption (2026-12-19)

Tutorial highlight (`react-native-ui/Spotlight.js`, `Onboarding.js`): now moves like the Kotlin build.
The box and the dashboard scroll start together (400 ms scroll, spring 190/0.8 for the box), only
translate/scale on the native driver, words fade while the card stays. Checked on screen recordings on
`.rntest`: Next through all 7 steps, Back, quick double press, Skip returns to the top.

Ride history is encrypted (`RideStore.java`): AES-GCM, 256-bit key in Android Keystore, no new library.
Stored as `ride_history_enc`. A readable `ride_history` is removed only after the encrypted copy has been
read back and matched. History that cannot be opened is set aside as `ride_history_unreadable_<time>`,
never written over. Petrol and tank values are unchanged. About page privacy text updated.
Not gated to `.rntest`: a main-app build would encrypt the real history on first start (not installed).
Uninstall or clear data loses the key with the data; there is no export.

Checked on `.rntest` with sample rides only: migration, reopen after force-stop, ride detail and route,
adding a ride through interrupted-ride recovery, a deliberately damaged copy, delete all.
Not checked: adding a ride from a live GPS ride (shell mock GPS has no speed), Keystore write failure,
mileage re-learning after a refill, ride statistics screen.

## Navigation end confirmation — Verified on `.rntest`

The React Native Navigation End control now opens an app-themed, accessible three-choice dialog.
Cancel keeps navigation and ride active. Only End Navigation stops guidance and keeps the ride
active. End Ride Also stops both services. Ending a ride from the Ride slider also stops active
navigation through `SpeedService.onDestroy()`. Verified all four paths on the phone with an isolated
`.rntest` build and a temporary mock GPS fix; mock provider and shell permission were restored.
No moving ride was simulated, so creation of a completed history record still needs a real ride.

## v0.9.0 release build (2026-12-19)

React screens are now on in every build (`RideReact.REACT_UI`); timing logs stay `.rntest` only.
Version 0.9.0 (code 9), release APK for arm64-v8a and armeabi-v7a, signed with the same debug key as
the public v0.8.0 (SHA-256 starts 588698b5). Smoke-tested as `.reltest`: first-run setup, tutorial,
five tabs, About. Not tested: update over v0.8.0, real ride. The phone's installed app is signed with a
different key (952011d6), so this APK is not expected to install over it.

## Continuous icons and disconnected music (2026-12-19) — Verified on `.rntest`

Bundled stable Lottie loops and a reusable React Native `LottieIcon` bridge. Visible dashboard,
navigation, tools, media, earbuds, settings and Ride Data icons loop while on screen; play and
pause keep distinct artwork. Stateful native play/pause and Adaptive icons use a subtle
continuous scale pulse without switching their indicated state. Motion stops when Android
animations or reduced motion are disabled.
The Ride home music card and active Navigation music panel now hide without headphone output.
Navigation metrics take the full row when the panel is hidden.

Built and installed only `com.example.rideassistant.rntest`. On the phone, with Bluetooth
temporarily disabled, the home music card was absent. A sample active route with temporary
mock GPS showed no navigation music panel and a full-width metrics card. Bluetooth and mock
GPS were restored, and the test navigation services were stopped. Two phone screenshots
470 ms apart had 19 changed pixels in the Navigation tab icon, confirming a running loop.
`git diff --check` passed. No real earbuds or moving ride were available, so connected-device
playback and GPS-dependent behavior remain unverified. Next: test with actual earbuds and a
real ride, then decide whether to publish or install over the main app.

The icon coverage audit found mismatched symbols in Tools and the tab bar. Added distinct
looping Lottie artwork for speed conversion, trip planning, average speed, G-force, Tools,
and Settings. The new assets rendered visibly on the POCO in `.rntest`. Added a live
animation-scale observer so loops stop as soon as Android animations are disabled.
Phone check on the converter icon: 7 pixels changed across two normal-motion frames and
0 changed with animations disabled; Android animation scale was restored to `1.0`.
The GPS mode selection check was also converted to Lottie and visually verified in its
dialog. The final isolated APK was installed on `.rntest` only. Bluetooth remains on;
the final animation scale is `1.0`. No main-app package or saved ride was changed.

## Icon visibility follow-up (2026-12-21)

The first loops were too subtle: frozen source artwork scaled just 6% and reversed,
making the motion hard to see. Regenerated 36-frame seamless loops with clearer
scale/opacity changes and per-icon movement. Converter arrows now slide in opposite
directions within the art bounds. Removed reverse playback so one loop takes roughly
1.1–1.3 seconds. Built and installed only `.rntest`. Phone screen recording and
`app/build/icon-loop-review-filmstrip.png` show repeated arrow travel without clipping.
Android animator duration scale was `1.0`; the main app and saved rides were untouched.

## Semantic sourced icon motion (2026-12-21) — Verified on `.rntest`

Replaced 22 custom/generic loop assets with animations derived from official Lucide
Static v1.94.0 SVG artwork; bundled the upstream ISC license and source SVGs.
The speedometer needle rotates on its axle, map creases fold, gear rotates,
converter arrows oppose one another, stopwatch/clock hands rotate, chart bars
rise and fall, trip route endpoints move, and the G-force reticle has a moving
center dot. Play/pause, media skips, fuel, eye, Tools, and route markers also
have distinct part-level motion. The original sourced UseAnimations toggle
and play/pause state transitions remain; their generic whole-view pulse was
removed. Reduced motion still pauses loops on the first frame.

The semantic JSON generator is `scripts/generate-semantic-icons.mjs`; it reads
SVG-to-Lottie bases in `app/build/lucide-static-lottie`. All 22 assets passed
the strict loop lint. Built and installed only `.rntest` and visually reviewed
the Tools screen recording in `app/build/semantic-tools-filmstrip.png`: clock
hand, gauge needle, converter arrows and bar heights visibly differ between
frames, while the rest of each icon stays anchored. The final map-fold
refinement was rebuilt and installed on `.rntest`; the navigation/gear
filmstrip is `app/build/semantic-nav-icons.png`. No main-app
package or saved ride was changed. Actual moving-vehicle G-force readings and
earbuds/music were not available for a functional test.

## Animated icons setting (2026-12-21) — Verified on `.rntest`

Settings now has an accessible Animated icons switch. The value is saved in
`ride_speed/animate_icons`, defaults to on, and gates all native Lottie icon
motion (continuous loops and interaction transitions). Android reduced-motion
settings still take precedence. Turning it off immediately stops visible
icons; turning it on resumes them. The same setting covers icons hosted in
React Native and the remaining native views.

Built and installed only `.rntest`. The switch rendered correctly on the
POCO. After the Tools tab transition settled, a 50×50 converter-icon crop
had one unique frame with motion off and 20 unique frames with motion on.
The off value survived force-stop and relaunch. Restored the `.rntest`
setting to on after testing. Main app and saved rides were untouched.
