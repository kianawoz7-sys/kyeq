# kyEQ Phase 2 - production audio foundation

This is the current implementation contract. The user accepted the Phase 1 direction and reported real-device passes on INFINIX X6739 / Android 14. No production Home design, response curve, Parametric tab, animation, or artwork polishing is implemented in this pass.

## Frozen direction

| Engine | Graphic topology | Band count | Preamp | PEQ / Q / shelves | Exact response curve |
|---|---|---|---|---|---|
| DynamicsProcessingAudioEngine | Independent PreEQ spectral ranges | Ten, validated from every actual channel | Real DP input gain | Unavailable | Unavailable |
| NativeEqualizerAudioEngine | Device-defined fixed bands | Actual OEM count (five on the reported phone) | Unavailable | Unavailable | Unavailable |

Ten DP labels are nominal: 31, 62, 125, 250, 500, 1k, 2k, 4k, 8k, 16k. Upper cutoffs remain the Phase 1 geometric boundaries plus the final 96 kHz coverage cutoff. The frequency-resolution variant and preferred 80 ms frame request are unchanged. They are not ten peak biquads. A preferred frame duration is not measured end-to-end latency.

DynamicsProcessing is preferred at each new attachment. Native is an automatic, visibly reported compatibility fallback when the required DP creation/control/architecture/ranges/channels/readbacks fail, and can also be chosen explicitly. No ten-to-five mapping is present.

## Ownership and data flow

~~~mermaid
flowchart TD
  Player[Third-party playback] --> Broadcast[Positive OPEN/CLOSE audio-session broadcasts]
  Broadcast --> Session[AudioSessionManager]
  Session --> Selection[PreferredAudioEngine]
  Selection --> DP[DynamicsProcessingAudioEngine]
  Selection --> Native[NativeEqualizerAudioEngine]
  DP --> FX[Effect attached to the same player session]
  Native --> FX
  Media[MediaRepository: metadata and remote controls] --> Runtime[AudioRuntimeStore]
  Session --> Runtime
  Output[OutputDeviceRepository: inventory only] --> Runtime
  Disk[Local Preferences DataStore] --> Settings[FoundationRepository]
  Settings --> Session
  Runtime --> VM[FoundationViewModel / StateFlow]
  Settings --> VM
  VM --> Shell[Minimal foundation verification shell]
~~~

The app does not own PCM and does not play, capture, or re-render music. Priority 0 in the AudioEffect constructors is the normal controller priority; the separately supplied audio-session ID is always positive.

## Important files

All paths below are relative to the repository.

| File / class | Responsibility |
|---|---|
| core/audio/AudioEngine.kt | UI-independent attach/configure/enable/release contract; proof operations are in a separate DiagnosticAudioEngine contract |
| core/audio/DynamicsProcessingAudioEngine.kt | Validated DP write/readback, equal settings on every actual channel, fail-closed release |
| core/audio/NativeEqualizerAudioEngine.kt | Preserved native operations and actual device capabilities |
| core/audio/PreferredAudioEngine.kt | DP validation, one-effect ownership, same-session native fallback, rejected DP evidence |
| core/audio/AudioSessionManager.kt | Package/session registry, player switching, OPEN/CLOSE, stale-owner checks, apply saved configuration, reacquisition |
| core/audio/AudioProbeService.kt | Existing Android service component retained for update compatibility; exported player receiver, foreground notification, serialized audio worker, bounded startup queue |
| core/model/GraphicEq.kt | Product ranges, ten nominal labels, immutable settings and isolated headroom policy |
| core/model/PresetCatalog.kt | Flat/Vocal/Bass/Warm/Bright/V-Shape and custom preset save/rename/load/delete rules |
| core/storage/FoundationRepository.kt | One application DataStore instance, transactional updates, committed StateFlow, visible storage errors |
| core/storage/FoundationSettingsCodec.kt | Versioned bounded payload, validation and safe Flat recovery with a warning |
| core/model/FoundationState.kt | Persisted settings joined with current audio/media/session/output state |
| core/media/MediaRepository.kt | Existing player selection/control path plus position/duration and absolute seek |
| core/audio/OutputDeviceRepository.kt | Default/internal, Bluetooth, USB and other connected devices; active route remains unconfirmed |
| feature/foundation/FoundationViewModel.kt | StateFlow projection and user commands without Android AudioEffect objects |
| feature/foundation/FoundationScreen.kt | Small verification interface, not the final Home |
| feature/probe/ProbeScreen.kt and core/model/ProbeState.kt | Preserved hidden diagnostics, bounded events and JSON schema 4 |

These paths sit under app/src/main/java/dev/kyeq/poc. The application ID remains dev.kyeq.poc so this APK can update the installed prototype and retain its notification access. Renaming/launch branding for a release is deferred.

## Changes from Phase 1

- Native-first manual selection becomes DP-preferred verified attachment with a visible native compatibility state.
- OPEN/CLOSE and package association move into a pure, regression-tested session manager. Media tokens remain separate.
- All effect operations are serialized off the UI thread. Early broadcasts are queued until stored settings have loaded.
- A true controller disappearance can release its old session. Missing permission or a transient metadata read failure is not treated as an audio CLOSE.
- New/reopened sessions receive committed gains, input compensation and enabled/bypass state automatically.
- Flat production input gain is 0 dB by default. Positive +6 dB needs -9 dB, retaining the validated practical rule. Hidden Matched Flat comparisons retain their current -9 dB attenuation.
- Ten-range saved settings and native settings are distinct. Native settings are keyed to actual center-frequency layout; mismatched layouts start flat. Ten-range presets are retained but never mapped to native bands.
- Diagnostics are reached only by long-pressing kyEQ in a debug build. Android Back restores persisted production EQ/backend preference after temporary diagnostic overrides.
- The old manual selector survives only as a test fixture; legacy engine names remain test-suite names, not production implementations.

## State and persistence

Preferences DataStore persists EQ enabled/bypass, backend preference, ten gains, input-gain policy, matching native gains, current preset ID and custom presets atomically. Built-ins are immutable code-defined tonal starting points, not headphone corrections. Custom presets contain Graphic EQ and headroom settings only. Save and rename reject blank, control-character or duplicate names; delete/rename of built-ins is rejected. The verification UI publishes committed storage values.

The compact payload is versioned and bounded to 100 custom presets. Invalid saved fields expose a warning and load safe Flat without automatically overwriting the original payload. Storage read/write failures are visible. Notification access, current sessions, artwork, route inventory and audio handles are runtime state; dead session IDs are never restored from disk.

DataStore provides coroutine/Flow-based transactional storage, with one instance per application file. See [Android's DataStore guide](https://developer.android.com/topic/libraries/architecture/datastore). The dependency remains pinned to [DataStore 1.1.7](https://developer.android.com/jetpack/androidx/releases/datastore#1.1.7), compatible with the existing project toolchain.

## Headroom

AutomaticHeadroom implements:

~~~text
input gain = -(maximum positive range gain + safety margin when boosting)
             - optional additional attenuation
~~~

The default margin is 3 dB. No boost and no additional attenuation means 0 dB. The policy's optional margin/attenuation is persisted with presets, and DP applies the resulting gain upstream on every channel before changing band gains. No system music-volume operation is used.

This is practical conservative compensation, not a guarantee against every source peak, FFT reconstruction overshoot or inter-sample peak. The processing configuration continues to disable MBC, PostEQ and limiter. Native has no equivalent exposed preamp.

## Media and output truth

The current third-party MediaController supplies artwork, title, artist, source, playback state, available actions, duration and position if present. Playing position is estimated from the reported position, elapsed-realtime timestamp and speed. Previous/play-pause/next/absolute seek are forwarded only when supported.

Output data is connected AudioDeviceInfo inventory. Bluetooth/USB presence is not proof that the foreign player's AudioTrack is routed there. activeRouteVerified remains false. Remote playback is exposed separately.

## Limits and verification boundary

- DP remains OEM-dependent, even on API 29+. Creation and real readback may fail or lose control. One tested Android 14 phone does not establish universal compatibility.
- Apple Music and TIDAL remain untested. UAPP processing is excluded for now; metadata does not establish its private/direct-USB compatibility.
- No true PEQ, peak/shelf/Q support or exact response curve is advertised. No decorative curve is drawn.
- Broadcast package extras are claims, not authenticated ownership. Stale IDs/other owners are ignored; an old CLOSE with an exactly reused ID and the same owner has no Android-provided generation marker and cannot be perfectly distinguished.
- If an OEM silently kills a foreign session without CLOSE, controller destruction or control failure, public APIs provide no universal foreign-PCM liveness probe. Fresh OPEN or playback restart is the recovery mechanism.
- Service start is user initiated through the shell. START_NOT_STICKY deliberately does not promise automatic recovery after process death/reboot. Reopening the app restores values; Start audio resumes monitoring and a fresh player OPEN is needed.
- No long-duration/stress, acoustic capture, precise latency, Play Store compliance or release-signing validation is claimed here.

Host validation and APK details are in [PHASE2_BUILD_VALIDATION.md](PHASE2_BUILD_VALIDATION.md). Real-device regression for this refactor is still to be performed by the user: [PHASE2_SMOKE_TEST.md](PHASE2_SMOKE_TEST.md).

Stop after this foundation pass. A separate production UI pass requires the user's next instruction.
