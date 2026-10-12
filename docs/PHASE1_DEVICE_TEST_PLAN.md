# Phase 1B: first Spotify/internal proof
Current scope supersedes the earlier broad matrix/stability instructions.
APK version: 0.2.1-phase1b. Native remains the startup default; DP is an explicitly selected experimental ten-range spectral Graphic EQ candidate. No PEQ operations, filter editor, production UI or response plot is included.

## Prepare
1. Install D:\kyEQ-build\output\app\outputs\apk\debug\app-debug.apk. Android Studio must open the source at C:\Users\Lenovo\Documents\Portofolio\KyEQ, not the D:\kyEQ-build cache folder.
2. Use Spotify on the phone with internal/default output. Stop casting/Spotify Connect and confirm where you actually hear the music. Use low listening volume. Keep Spotify/hardware volume fixed during each comparison.
3. Open kyEQ and start the audio probe. Native is selected initially. Enable media/notification access for metadata if needed, then restart Spotify playback so it emits a fresh OPEN broadcast.
4. Verify active player Spotify, positive session ID, session source PLAYER_BROADCAST, and native control. Metadata alone is not an audio session. Do not substitute a manual ID or session zero for this acceptance test.
5. Select **DP 10-band backend**. The old native backend releases before DP attaches to the exact same ID. Confirm the ID/source remain unchanged. No silent five-band fallback is performed.

## Check actual configuration
DP starts flat and bypassed, with its actual upstream input gain set to -9 dB on every channel. Selecting a range then enables processing.

The debug screen and JSON expose:
- active/claimed player, session ID, source and backend;
- effect enabled/control and implementation UUID;
- actual channel count, actual number of PreEQ bands, every channel's input gain;
- every range's upper cutoff, gain and enabled state;
- PreEQ architecture and absence of MBC/PostEQ/limiter;
- errors and the most recent raw native configuration.

Expect ten actual PreEQ ranges per channel. Interior cutoffs remain sqrt(adjacent nominal center frequencies), followed by a final requested 96 kHz upper cutoff as accepted in Phase 1A. Labels are nominal range labels, not programmable biquad centers. Inspect the real readbacks. If the engine rejects/clamps the architecture or loses control, DP releases, reports no usable capability, and retains available historical readback for diagnosis. Historical values on error are not presented as an active effect. Select **Native EQ backend** explicitly if needed.

## Ten manual comparisons
Use the same song passage at fixed listening volume. Each button:
- clears all ten range gains;
- boosts exactly one range to +6 dB, leaving the other nine at 0;
- applies and reads back input gain approximately -9 dB on every actual channel;
- enables DP.

For each row:
1. Tap that frequency's **+6 dB** button.
2. Check only its actual range is boosted, all others are zero, DP enabled=true, hasControl=true and Preamp=-9 dB.
3. Listen, tap **Matched Flat**, listen again, then tap the SAME range to alternate. Matched Flat enables DP with all gains zero and retains the same preamp. No extra Enable tap is needed.
4. Add actual output/Spotify version/notes and record **Heard change**, **No change**, or **Inconclusive**. You can record while Matched Flat is active: the result remains linked to the selected boosted range.
5. Repeat for the next range.

| Nominal range | Boost | Reference | Manual outcome |
|---|---|---|---|
| 31 Hz | +6 dB, others 0 | Matched Flat, -9 dB input | Pending |
| 62 Hz | +6 dB, others 0 | Matched Flat, -9 dB input | Pending |
| 125 Hz | +6 dB, others 0 | Matched Flat, -9 dB input | Pending |
| 250 Hz | +6 dB, others 0 | Matched Flat, -9 dB input | Pending |
| 500 Hz | +6 dB, others 0 | Matched Flat, -9 dB input | Pending |
| 1 kHz | +6 dB, others 0 | Matched Flat, -9 dB input | Pending |
| 2 kHz | +6 dB, others 0 | Matched Flat, -9 dB input | Pending |
| 4 kHz | +6 dB, others 0 | Matched Flat, -9 dB input | Pending |
| 8 kHz | +6 dB, others 0 | Matched Flat, -9 dB input | Pending |
| 16 kHz | +6 dB, others 0 | Matched Flat, -9 dB input | Pending |

31 Hz/16 kHz may be hard to hear on the speaker or for the listener. Inconclusive is a valid observation; do not invent a pass. No external capture or precise latency measurement is required at this first gate.

**DP Bypass** disables the entire effect, including input attenuation. It is available for a basic processing check, but its loudness is not matched to the -9 dB reference. Use Matched Flat for the per-range result.

A session/player/output-context change invalidates the active comparison; choose the range again. Historical manual results remain in the exported JSON. The output-device inventory is not a verified route; describe actual output in your notes.

## Export and stop
Export local test report after the ten comparisons. JSON schema 3 contains a dedicated listeningResults array with range index/nominal frequency, manual outcome, notes, selected boost configuration, actual configuration at observation, comparison mode and session provenance. It records whether the selection matches the Spotify broadcast path, without claiming that route or audible processing was automatically verified.

Stop & release after export. Provide the JSON and listening results for review. **Stop here. Do not proceed to production UI or another validation stage automatically.**

Only after this result is reviewed may the next stage cover Spotify/Bluetooth, Spotify/USB DAC, then YouTube Music/internal, Bluetooth and USB. Long-duration stability, external captures, precise latency measurements and stress cycles are deferred. This document does not instruct those tests now.

## Evidence status
Phase 0 remains user-reported PASS. This new build's Spotify/internal DP sound test is PENDING manual results. Build success, host unit tests, correct parameter readback and hasControl never constitute automatic audible verification.
