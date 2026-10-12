# Phase 3 UI validation

Validated on 2026-10-04. Application version: **0.4.0-ui**, version code **5**.

## Build and automated results

| Check | Result |
|---|---|
| Debug APK | PASS |
| JVM unit tests | 70 passed, 0 failures, 0 errors |
| Compose/device instrumentation | 5 passed, 0 failures (80.293 seconds) |
| Android lint | 0 errors, 11 warnings |
| Frozen Phase 2 core checksum comparison | 19 files checked, 0 changed |
| Production Home AudioEffect references | None |
| Parametric / Q / Peak / Shelf controls | None |

Build command:

```powershell
& 'C:\Users\Lenovo\Documents\Portofolio\KyEQ\tools\Build-Poc.ps1' -Tasks @(':app:assembleDebug', ':app:testDebugUnitTest', ':app:lintDebug', ':app:assembleDebugAndroidTest')
```

The final instrumentation-selector-only repair was followed by rebuilding the test APK and rerunning all five instrumentation tests. Production code and APK did not change after the successful full build/unit/lint pass.

All SDK, Gradle, build, temporary and emulator files used for this pass are on D:. The existing source workspace remains in its original location.

Lint warnings are advisory target/backup/dependency-version and bitmap KTX suggestions; inspect the report below for exact findings. No broad dependency or audio changes were made to suppress them.

## What was tested

The 70 JVM tests include the existing audio/session/headroom/preset/persistence tests and 12 new presentation-policy tests. These check actual native band layouts, failed native attachment without invented ten controls, saved spectral state, transport capabilities, and honest waiting/bypass/error states.

Five instrumentation tests ran on the dedicated API 36.1 emulator at 360 x 800 dp:

1. Production MainActivity + FoundationViewModel + local DataStore: save a custom preset, persist Dark theme, recreate the activity, confirm preset/theme, open hidden diagnostics, find JSON export, and return Home.
2. Fixture light/dark Home, ten independent controls, and a single-band action that leaves another band unchanged.
3. Fixture native fallback: exactly five reported controls, no sixth through tenth controls, no Auto headroom, and disabled ten-band preset application/save.
4. Fixture empty, bypass and attachment-error states at 320 dp content width and 150% font scale; unsupported transport is disabled.
5. Fixture preset actions using the real PresetCatalog: save, rename, load and delete; long-press diagnostic action and absence of test/Parametric UI.

The emulator-only production test guards against running its preference reset on a physical device. No APK was installed on the user's phone by this pass.

A final manual emulator cold launch after `am force-stop` also retained Dark theme and the `Persistent sound` custom preset. Evidence: `screenshots/runtime-cold-start.png` and `kyeq-cold-preset.xml` in the verification directory. This was the production activity with no fixture player/artwork.

Espresso 3.7.0 is pinned only for instrumentation because older transitive Espresso versions failed on API 36 before reaching the UI. The AndroidX release notes document its InputManager compatibility change: https://developer.android.com/jetpack/androidx/releases/test

## Visual inspection

Captures are in `D:\kyEQ-build\verification\phase3\screenshots`:

- `fixture-light-home.png`
- `fixture-dark-home.png`
- `fixture-light-eq.png`
- `fixture-dark-eq.png`
- `fixture-native-five-bands.png`
- `fixture-native-presets.png`
- `fixture-preset-sheet.png`
- `fixture-custom-presets.png`
- `fixture-small-large-font-empty.png`
- `fixture-small-large-font-bypass.png`
- `fixture-small-large-font-error.png`

These use generated artwork and test metadata, not actual Spotify playback. Clean final captures were inspected for light/dark readability, artwork proportions, native layout, preset presentation and large-font error wrapping. The custom-preset capture includes the keyboard's closing toolbar; it is evidence of the dialog flow, not a polished marketing capture.

Issues fixed during verification: dark-theme content colour inheritance, dialog focus timing, native rail spacing, and repeated identical artwork references triggering needless crossfades. Test selectors were narrowed to the preset sheet and explicitly scrolled to lazy custom rows.

The emulator initially showed unrelated System UI/Gboard startup ANR dialogs under build load. Those runs were not used as clean visual evidence; the final passing run and final captures followed emulator recovery.

## Artifacts

- APK: `D:\kyEQ-build\output\app\outputs\apk\debug\app-debug.apk`
- Size: 27,119,538 bytes
- SHA-256: `696EA48CB8C11D94F0648E81C7BCFCA7A7219729E72470FAC6024530B172FAAB`
- Instrumentation log: `D:\kyEQ-build\verification\phase3\visual-test-passed.txt`
- Unit report: `D:\kyEQ-build\output\app\reports\tests\testDebugUnitTest\index.html`
- Lint report: `D:\kyEQ-build\output\app\reports\lint-results-debug.html`
- Core baseline: `D:\kyEQ-build\backups\phase3-before-ui-20261004\foundation-sha256.json`

## Scope of the result

This validates UI integration and unchanged foundation code, not fresh audible third-party processing on a phone. The user's accepted Phase 1/2 physical-device results remain the audio evidence. API 29 compatibility is retained by the build configuration; this pass did not run a second API 29 emulator or every OEM.

The gain profile is a slider-value illustration, not an exact DSP transfer function. Ten rails scroll horizontally to preserve touch targets. Native mode uses actual reported bands and has no equivalent DP input preamp. Production JSON export code is preserved; its entry point was checked, while saving a new file through Android's document picker remains in the phone smoke test.

Follow the short phone procedure in [PHASE3_UI.md](PHASE3_UI.md#short-phone-check) before treating this APK as a real-device UI acceptance pass.
