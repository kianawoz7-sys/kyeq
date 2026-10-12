# Phase 5 — Infinix X6739 smoke test

Install `D:\kyEQ-build\output\kyEQ-0.5.1-folders-debug.apk` as an update. Do not clear app data; previous System EQ presets and notification access should survive. This is a manual device acceptance test, not an already-established Phase 5 PASS. Also run the [selected-folder test](FOLDER_LIBRARY.md#short-device-test).

1. Copy short MP3, FLAC 44.1/16, FLAC 44.1/24 and a 48 kHz file into Music. Include real embedded art and an album with multiple tracks. Optionally include WAV, AAC/M4A, ALAC, Vorbis and Opus.
2. Open kyEQ → Player → Library → Music folders → Add folder. Select the music folder with Android's picker and approve read access. Confirm Songs, Albums, Artists and Folders contain only selected-source files. Individual files can also be selected with Import files. Accept notification permission.
3. Open an album or folder and tap a song. Check title, artist, album and embedded cover. Technical labels describe the source file. FLAC source depth should be real; unknown bit depth stays absent. There must be no bit-perfect badge.
4. Seek forward/back. Check progress. Test Pause/Play, Next/Previous, queue append/remove/tap, Shuffle and Repeat Off/All/One. Previous after a few seconds may restart the current song first (standard player behavior).
5. Switch apps, dismiss kyEQ from recents while playing, and turn the screen off for a minute. Playback should continue. Use notification/lock-screen Play/Pause and Next; test headset/Bluetooth media buttons. Reopen kyEQ and confirm its own metadata/progress are still current.
6. Play through Bluetooth. Then play through iBasso DC07 Pro using Android's normal USB output. Listen for playback continuity and verify controls. This does not establish direct USB or bit-perfect output. Unplug headphones: playback should pause when Android reports becoming-noisy.
7. Pause, seek to a known position and wait a second. Reopen/restart the app; queue, position, shuffle/repeat and selected source should restore. After process death it restores paused; tap Play. Force-stop cannot provide continuous playback.
8. Tap System EQ (or Stop playback, then System EQ). Start Spotify. Start the existing kyEQ System EQ service if stopped. Verify the positive PLAYER_BROADCAST session, ten DP ranges, gain changes and bypass as before. Long press kyEQ for hidden diagnostics; export JSON if attachment fails.
9. Repeat the external-mode check with YouTube Music. The native compatibility fallback must still show only its actual device bands.
10. Return to Player → Library → play a local song. kyEQ's own artwork/metadata must take over, with no external-state flicker. The local screen must not show active System EQ sliders. Check that old System EQ custom presets survived.
11. Try an unsupported, removed or permission-revoked file. Expect a visible error and a usable library/queue; no crash. Report format, phone Android version and error text. ALAC remains OEM-decoder dependent.

Report each item as PASS / FAIL / not tested, including file format/rate/depth, output route, control used and any interruptions. Precisely measured gapless transitions, latency and hardware output fidelity remain later tests.
