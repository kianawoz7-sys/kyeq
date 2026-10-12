# kyEQ Phase 3 - production MVP UI

Version 0.4.0-ui (code 5). This pass implements presentation over the accepted Phase 2 audio foundation.

## Presentation contract

FoundationViewModel / StateFlow remains the UI entry point. HomePresentation projects capabilities and runtime state into product labels, actual native bands, editable saved spectral gains, supported transport actions, and honest pending/bypass/error states.

No Android AudioEffect is created or referenced by the production Compose components. The core audio engines, session manager, PLAYER_BROADCAST receiver, effect lifecycle, capability validation and headroom policy remain unchanged. The Phase 2 core-file SHA-256 baseline is retained at D:/kyEQ-build/backups/phase3-before-ui-20261004/foundation-sha256.json.

New presentation state:
- Separate local appearance DataStore, System / Light / Dark.
- Friendly command errors exposed by FoundationViewModel; existing commands are preserved.
- Transient sheet/dialog/drag state belongs to Compose, not the audio domain.

## Home and interaction

One vertically scrolling Home, no bottom navigation:
- 280 dp centered artwork at the reference 360 dp width, 26 dp corners, soft depth.
- Neutral record-like placeholder when artwork is missing; no fake song data.
- Title/artist/source, real playback progress, capability-gated previous/play-pause/next/seek.
- One rounded translucent EQ surface; stored enable/bypass state is never interpreted as proof of attachment.
- Ten independent DP range controls. Each has at least 48 dp width and can be reached by horizontal scrolling. Narrower native layouts distribute across the available width.
- Dragging updates gains in 0.5 dB steps through the existing ViewModel. Tap a frequency for precise +/-0.5 and reset. Adjustable semantics and arrow keys are available.
- A gain profile illustrates slider values. It is explicitly not a measured DSP/acoustic response; GainProfile is isolated from the audio engine and can be replaced later.
- Auto headroom is a small secondary label only when DP actually exposes it.
- Native compatibility displays actual reported bands only. Failed native attachment has no invented ten controls. Ten-band preset application/save are unavailable there; existing custom presets remain manageable.

The settings sheet offers the two real existing engine preferences: Automatic (DP preferred with validated native fallback) and Compatibility. No unsupported DP-only selection has been invented.

## Artwork, theme and motion

A 24x24 artwork sample is analyzed on Dispatchers.Default. A short debounce cancels work for rapid track changes. A relevant hue is selected, heavily desaturated, then animated for 480 ms. A low-opacity radial wash stays over the warm neutral #F6F5F2 / charcoal #111110 base.

Artwork crossfades in 320 ms; play/pause and switch changes are restrained. Programmatic gain transitions animate; dragging remains immediate. No continuous motion, neon, network artwork fetch, giant gradient or extra playback engine is introduced.

## Presets and diagnostics

PresetSheet uses the existing Flat, Vocal, Bass, Warm, Bright and V-Shape domain presets plus custom save/load/rename/delete. Built-ins are immutable. Name validation, delete confirmation, pending writes and storage errors are handled. Success is shown only after committed FoundationState confirms it.

Long-press kyEQ in a debug build opens the original diagnostics. Back restores the persisted audio configuration through the existing action. MainActivity now saves the hidden-screen navigation flag across activity recreation. Original diagnostics and JSON export are retained.

## Important files

All Kotlin paths below are under app/src/main/java/dev/kyeq/poc:

| File | Role |
|---|---|
| feature/home/KyEqHomeScreen.kt | Production Home, state collection, permissions, action wiring and runtime messages |
| feature/home/HomePresentation.kt | Pure capability/status projection; no DSP mutation |
| feature/home/NowPlaying.kt | Artwork, track information, progress and remote controls |
| feature/home/GraphicEqPanel.kt | Real band controls, accessibility, bypass and isolated gain illustration |
| feature/home/PresetSheet.kt | Built-in/custom preset UX using existing domain actions |
| feature/home/SettingsSheet.kt | Theme, real backend preferences, access and service controls |
| feature/home/KyEqVisuals.kt | Muted artwork palette, theme, typography and small vector icons |
| feature/appearance/AppearanceRepository.kt | Independent persisted UI theme |
| feature/foundation/FoundationViewModel.kt | Existing APIs plus appearance/command-error presentation state |
| MainActivity.kt | Routes Home versus hidden diagnostics |

The Phase 2 temporary FoundationScreen is no longer the activity's normal screen. Audio test controls remain confined to the hidden probe UI.

## Verification and boundary

See PHASE3_UI_VALIDATION.md for final build/test results and artifact checksum.

UI fixtures are in androidTest only. Their generated artwork and sample Spotify metadata exist solely to verify rendering and interactions; screenshots do not claim a real third-party audio session or audible EQ result. Real audio regression on the user's phone remains separate.

## Practical limits

- API 29+ remains supported by the existing application. Emulator UI checks do not establish every OEM's performance, font rendering or audio compatibility.
- The ten controls intentionally scroll horizontally to preserve touch targets on narrow screens. Short screens scroll vertically; large font settings can increase wrapping.
- Visual translucency uses alpha surfaces and restrained colour, not a live expensive backdrop-blur pipeline.
- The gain profile is not an exact response curve. PEQ/Q/peak/shelf UI is absent.
- Native presets are not synthesized from ten-band settings; automatic headroom is unavailable in native mode.
- Output information is labelled connected-device inventory in Settings, not a confirmed physical route.
- Apple Music/TIDAL remain untested and UAPP remains unsupported. The UI does not alter those capabilities.
- A user starts the existing foreground audio service via Start kyEQ. Reboot/process-death automatic restart is not added.

## Short phone check

1. Install the APK as an update, preserving app data. Open kyEQ and Start kyEQ. Enable media access if requested.
2. Play Spotify, then YouTube Music. Check artwork/title/artist, supported previous/play/pause/next/seek, and track changes.
3. Scroll to EQ, move several independent bands, horizontally scroll to 8k/16k, tap a frequency for exact 0.5 dB adjustments, and toggle bypass without losing values. Confirm audible behavior manually.
4. Open Preset. Load a built-in, save a custom name, rename it, load another preset and restore it. Close/reopen the app and confirm persistence. Delete the custom preset.
5. In Settings choose Light, Dark, then System. Check readable text, subtle artwork transitions and persisted selection after reopening.
6. Switch to Compatibility: only actual phone bands appear; no Auto headroom or active ten-band preset mapping. Return to Automatic and confirm saved DP gains return.
7. Long-press kyEQ, inspect the preserved diagnostics, and export JSON. Back must restore production settings.
8. Briefly check the previously validated Bluetooth/USB route and background/foreground behavior. No full long-duration audio matrix is claimed by this UI pass.

