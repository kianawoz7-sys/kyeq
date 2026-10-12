# kyEQ compatibility - current evidence

## User-reported real-device Phase 0/1 baseline

Device: INFINIX X6739 / Android 14. USB DAC: iBasso DC07 Pro.
The evidence below comes from the user's manual validation report, not automated acoustic measurement by Codex.

| Player | Internal/default | Bluetooth | USB DAC | Scope |
|---|---|---|---|---|
| Spotify | PASS | PASS | PASS | DP attach/control, two channels, ten actual ranges; all ten audible on internal; representative 62/1k/8k on external routes |
| YouTube Music | PASS | PASS | PASS | DP session processing and manual audible changes; representative external-route checks |
| Apple Music | Not tested | Not tested | Not tested | Target only |
| TIDAL | Not tested | Not tested | Not tested | Target only |
| UAPP | Unsupported for now | Unsupported for now | Unsupported/private path | Metadata does not prove processing |

PLAYER_BROADCAST positive IDs, player switching, reacquisition, effect attach/release, DP input gain and native fallback were validated by the user. Native hardware bands on this phone are 60/230/910/3.6k/14k; counts/centers are OEM-dependent.

## Phase 2 refactor regression

APK 0.3.0-foundation has host regression tests and build validation. Physical Spotify/YouTube Music smoke has not been performed by Codex and is pending the user's checks in PHASE2_SMOKE_TEST.md.

Do not transfer a historical Phase 1 PASS to the new service/state/persistence implementation as if it were a new measured result. Internal/default is the first short smoke, followed by representative Bluetooth/USB checks because lifecycle orchestration changed materially. No long-duration QA is claimed.

Output information remains inventory with activeRouteVerified=false; actual routes above are operator-confirmed.
