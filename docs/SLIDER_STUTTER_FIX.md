# 0.4.1-slider: continuous Graphic EQ edits

## Root cause in 0.4.0-ui

The production slider already kept a local drag value, but every quantized pointer change called `FoundationViewModel.graphicGain`, launched a DataStore transaction, encoded all foundation settings and persisted them. The service collected each committed setting and applied it on its audio worker.

For each gain setting, `AudioSessionManager.settingsChanged` called `PreferredAudioEngine.select` even though the backend preference was unchanged; that performed a full engine refresh. `DynamicsProcessingAudioEngine.configureGraphic/apply` then disabled DP, wrote input gain and all ten bands on every channel, repeatedly read the entire configuration, restored enable state, and the session manager called enable again. On the validated stereo path this was 20 band writes plus two input writes, three enable requests, and approximately eleven full DP configuration reads per accepted slider value. Effect construction/session acquisition was not the pointer path's main cause.

Repeated bypass and configuration traffic during active music is a concrete regression in the application parameter path. The user reported audible stuttering; this report does not claim a measured native DSP latency or automatic listening verification.

## Changed path

```text
Pointer movement
  -> immediate local Compose gain/profile
  -> ViewModel preview action
  -> memory-only repository gain draft / StateFlow
  -> service latest-settings slot, 40 ms spacing
  -> same AudioSessionManager / same PreferredAudioEngine / same DP handle
  -> only changed PreEQ band(s) on every actual channel
  -> targeted native band/input readback

Pointer release / cancelled accepted drag / discrete tap or accessibility step
  -> capture final gain draft
  -> one application-scope DataStore commit
  -> canonical committed state clears that draft
```

The coalescer has one pending slot and schedules the next write after the previous write completes. Slow native calls cannot accumulate hundreds of pointer events. The latest value, including the final release value, is delivered; it is not a debounce that waits for dragging to stop. UI work is independent of the 40 ms audio cadence.

Repository revisions keep an older disk commit from replacing a newer drag preview. Finished no-op edits clear the pending flag even when DataStore emits no new value. Preset/catalog actions retain their committed-state confirmation and can use the current gain draft. Native controls also preview in memory and persist on release, retaining the actual native layout.

DP architecture is still created/validated only at attachment. The existing full native refresh/architecture verification remains on the one-second service tick and on explicit lifecycle/enable operations. Realtime parameter updates use Android's public per-channel [PreEQ band getter/setter and input-gain APIs](https://developer.android.com/reference/android/media/audiofx/DynamicsProcessing). The hot path does not call `getConfig`, `setEnabled`, `release`, or `attach`.

Automatic headroom uses the existing policy and settings. More attenuation is written to all channels before increasing boosts. Reduced attenuation is written only after reducing gains. Unchanged preamp values cause no native input-gain write. No system-volume manipulation is introduced.

The UI layout, colours, artwork, slider geometry and preset design are retained. The only wording adjustment distinguishes an uncommitted preview from saved settings when waiting for music.

## Exact implementation changes

| File | Change |
|---|---|
| `feature/home/GraphicEqPanel.kt` | Separate preview from finish callback for drag/tap/keyboard/accessibility; local visual gain remains immediate |
| `feature/home/KyEqHomeScreen.kt` | Wire preview/finish through HomeActions; no Android effects in Compose |
| `feature/foundation/FoundationViewModel.kt` | Memory-only graphic/native preview actions and final commit action; discrete adjustments still preview + commit |
| `core/storage/FoundationRepository.kt` | Revisioned in-memory gain drafts, final commit in application scope, pending-persistence state and serialized disk writes |
| `core/audio/CoalescingDispatcher.kt` | Bounded latest-value dispatcher, default 40 ms |
| `core/audio/AudioProbeService.kt` | Feed effective settings through that dispatcher on the existing worker; close it during existing teardown |
| `core/audio/AudioSessionManager.kt` | No repeated select/refresh for gain edits; call enable only when stored enable state differs from native readback |
| `core/audio/DynamicsProcessingAudioEngine.kt` | Diff gains, write only changed bands/all channels and changed preamp, safe order, targeted readback; preserve enabled state |
| `core/audio/AndroidDynamicsPort.kt` | Actual native targeted control/channel/enabled/band/input reads |
| `core/model/ProbeState.kt` | Export whether the displayed gain state still awaits persistence |

Engine construction, positive PLAYER_BROADCAST acquisition, registry ownership, OPEN/CLOSE, stale CLOSE rejection, switching, release, fallback validation, preamp policy, media detection and output-route handling are preserved. Native fallback remains truthful; no ten-to-five mapping or PEQ is added. OEM failures/control loss still fail closed through the existing recovery/fallback path.

## Real-device acceptance procedure

1. Install 0.4.1-slider as an update. Open kyEQ, Start kyEQ and start/restart Spotify playback if needed to obtain a fresh positive PLAYER_BROADCAST session. Confirm DynamicsProcessing, two actual channels, ten ranges, control and enabled state in hidden diagnostics; return Home.
2. Scroll to the 1k slider. Keep Spotify playing through internal/default output and drag up/down continuously for 5–10 seconds. Judge whether playback remains continuous. Release at an easily recognised gain such as +6 dB.
3. Wait approximately one second, long-press kyEQ and check both actual channels' band 5 readback against the UI. Session ID and attachment generation must remain unchanged through the drag. JSON export must have `gainsPendingPersistence = false` after completion.
4. Repeat with 62 Hz (index 1) and 8k (index 8; scroll the band row horizontally). Confirm both-channel readback, unchanged unrelated gains, and no repeated dropouts.
5. Bypass, adjust a band, then re-enable: edits must preserve bypass and gains. Close/reopen kyEQ and verify final values persist. Briefly switch Spotify / YouTube Music to check the preserved lifecycle path.

Listening acceptance is **pending the user's manual result**. Unit tests/native readback cannot prove that a physical output is free of audible stutter. The 40 ms interval is a starting value to validate on the INFINIX X6739; further tuning must be driven by that result.

## Verification results (2026-10-05)

- Debug app and instrumentation APK builds: PASS.
- JVM tests: **81 passed**, zero failures/errors. This includes the existing lifecycle/fallback/headroom/preset checks, stereo changed-band/no-bypass/no-full-read assertions, bounded coalescer behavior, final-only persistence and stale-commit handling.
- Five existing UI checks: PASS in the six-test suite run. The newly added held-gesture check initially failed because the EQ needed to be brought fully into view before touch injection. After correcting the test scroll/visibility precondition, its focused rerun passed in **11.554 seconds** for 1k, 62 and 8k through real MainActivity/ViewModel/repository state. No further production changes were made for that test correction.
- The held gesture check observes memory preview while the pointer remains down, final commit after release, and retained gains after activity recreation. It does not simulate an audible third-party audio chain.
- Lint rerun after the test correction: **0 errors, 11 advisory warnings**.
- PreferredAudioEngine, NativeEqualizerAudioEngine, PLAYER_BROADCAST OPEN/CLOSE receiver and ownership/lifecycle branches were retained; the session manager's settings application and service settings scheduling changed as listed above.
- No APK was installed on the physical Infinix during this pass. Wireless ADB was briefly detected then disconnected; the user will reconnect and perform listening acceptance.

Artifacts:

- Version: **0.4.1-slider**, version code **6**.
- Stable APK: `D:\kyEQ-build\output\kyEQ-0.4.1-slider-debug.apk`
- Build APK: `D:\kyEQ-build\output\app\outputs\apk\debug\app-debug.apk`
- Size: **27,187,546 bytes**.
- SHA-256: `7C656794A7B8AEB93CF2B75BA22F0F936D2AFBB66A470891FDE5229254022F74`
- Original APK/source backup: `D:\kyEQ-build\backups\slider-stutter-before-20261005`
- UI suite log (five existing passes + initial new-test failure): `D:\kyEQ-build\verification\slider-fix\ui-tests.txt`
- Corrected focused gesture PASS log: `D:\kyEQ-build\verification\slider-fix\gesture-test.txt`
- Unit report: `D:\kyEQ-build\output\app\reports\tests\testDebugUnitTest\index.html`
- Lint report: `D:\kyEQ-build\output\app\reports\lint-results-debug.html`

No real-device frame timing or audible stutter measurement is claimed. Physical acceptance remains pending the three manual drag tests above.
