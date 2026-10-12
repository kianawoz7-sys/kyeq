# Phase 5 — Local Player Core

> **Current source policy:** version 0.5.1 replaces this milestone's whole-device MediaStore discovery with explicitly selected SAF folders. The playback/audio architecture below remains unchanged. See [Folder library](FOLDER_LIBRARY.md) for the current library contract and tests. The MediaStore workflow described below is the historical 0.5.0 baseline.

Version: `0.5.0-player`, versionCode 7. This phase makes kyEQ player-first while retaining the existing System EQ as an additional mode. The user's Phase 5 instruction supersedes the older PRD/design prohibitions on local playback and a library. No advanced audiophile features are authorized here.

## Architecture

```text
MediaStore / persisted SAF file grants
    → AndroidLibraryRepository → PlayerViewModel → Compose Library / Queue / Now Playing

Compose → PlayerController → Media3PlayerController → MediaController
    → LocalPlaybackService / MediaSession
    → Media3PlaybackEngine / ExoPlayer decoder
    → BypassDspEngine (no custom AudioProcessors)
    → AndroidOutputEngine / real DefaultAudioSink
    → Android AudioTrack / system mixer / selected Android route

Spotify / YouTube Music → unchanged PLAYER_BROADCAST AudioSessionManager
    → unchanged PreferredAudioEngine → DynamicsProcessing / native fallback
    → unchanged FoundationViewModel → preserved System EQ Home
```

Media3 is confined to the platform adapters/service. Compose and PlayerViewModel consume domain models, StateFlows and PlayerController commands. The PlaybackEngine adapter supplies the service's Media3 Player bridge; a future replacement engine must preserve that transport/session bridge. OutputEngine supplies the actual PCM AudioSink used by the renderer, and DspEngine supplies its AudioProcessor chain. These are real injection points, not DSP operating alongside a third-party PCM stream.

The present output adapter uses normal Android playback. It may convert PCM and Android may mix/resample it. A future DirectUsbOutputEngine needs a real USB implementation and appropriate sink/player bridge; none is implemented or implied here. Source sample rate/depth are metadata, not output verification. No bit-perfect badge exists.

The service owns the player and session; closing/recreating the Activity does not release them. Media3 handles audio focus, becoming-noisy unplug events, media buttons and the media notification. Its playlist supports transitions without manually stopping/recreating the engine for each song. Gapless quality depends on codec padding, decoder and sink/device behavior and is not measured or universally guaranteed by this phase. See the official [background playback guide](https://developer.android.com/media/media3/session/background-playback).

## Playback stack and formats

Pinned Media3 ExoPlayer/session **1.6.1** fits the existing compileSdk 35 / AGP 8.9.2 project without a toolchain migration. Media3 is Apache-2.0; this APK has no bundled FFmpeg/software-decoder extension. Default decoding uses the device's platform codecs; container recognition alone does not guarantee a decoder. See [Media3 format support](https://developer.android.com/media/media3/exoplayer/supported-formats) and [release 1.6.1](https://developer.android.com/jetpack/androidx/releases/media3#1.6.1).

Actual synthetic fixture playback on the dedicated Android emulator:

| Source | Decoder/playback observation |
|---|---|
| PCM WAV 44.1 kHz / 16-bit | PASS |
| MP3 44.1 kHz | PASS |
| FLAC 44.1 kHz / 16-bit | PASS |
| FLAC 44.1 kHz / 24-bit | PASS |
| FLAC 48 kHz / 16-bit | PASS |
| AAC in M4A, 44.1 kHz | PASS |
| ALAC in M4A, 44.1 kHz | PASS on this emulator; not guaranteed on Android 10+ or Infinix |
| Ogg Vorbis 44.1 kHz | PASS |
| Ogg Opus 48 kHz | PASS |

These results establish real decoder/player progression on an emulator, not audible hardware verification, lossless output depth, bit-perfectness or physical route compatibility. The Infinix Phase 5 file/route acceptance matrix remains a manual device test. Unsupported/corrupt/revoked files expose a playback error instead of a support claim.

## Library and metadata

READ_MEDIA_AUDIO on API 33+, READ_EXTERNAL_STORAGE through API 32. No all-files permission. MediaStore discovers indexed audio, including short/non-music-flagged files. Folder grouping uses RELATIVE_PATH, so it describes the media collection rather than unrestricted filesystem browsing. Albums use MediaStore album identity to retain compilation albums; SAF imports use real embedded metadata where available. The file picker stores persistable read grants and imported references locally.

Metadata probing and cover decoding occur on IO, not the audio/UI thread. Artwork is downsampled and stored in a bounded private cache. Unknown fields remain null; display title can use the real filename. MIME/container labels remain distinct: unknown M4A is not automatically called AAC. Sample rate comes from extractor/header data. Source bit depth comes only from FLAC STREAMINFO or integer PCM WAV fmt headers; compressed codec depth and output depth are not guessed.

## State, queue and persistence

PlaybackSource has INTERNAL_PLAYER and EXTERNAL_SESSION. The persisted explicit mode governs Now Playing, independently of external metadata polling. Local play/resume activates INTERNAL_PLAYER. Choosing System EQ stops local playback and clears its playWhenReady before publishing EXTERNAL_SESSION; its queue/gains remain intact. Local notifications/media buttons also activate the internal source when playback resumes.

The local queue allows play from an album/folder/song list, append, select an item and remove. Media3 owns previous/next, shuffle traversal and Repeat Off/All/One. Controls reflect actual Player command availability. Progress updates every 500 ms; queue payloads are decoded only when the timeline changes.

Separate Preferences DataStore persists queue metadata/order, index, position, shuffle, repeat, source and SAF imports. Position saves approximately every five seconds while playing, with event saves debounced 250 ms. Restoration after process death is **paused**, avoiding unexpected focus takeover. Activity dismissal while playing continues through the foreground service; force-stop/reboot/OEM process killing is not a promise of uninterrupted playback. Reopen and Play resumes the saved queue. Notification playback resumption after service destruction is deferred.

Queue/import persistence is bounded to 1000 songs and 4 MB per payload; exceeding the play queue limit produces a visible error. Large-library paging/search, import-folder trees, queue drag-reordering and incremental indexing are not implemented. Folder/album selection is useful for narrower queues.

## Important changes

- `core/player/PlayerModels.kt`: source/library/queue/transport models, truthful nullable metadata and domain controller.
- `core/player/LibraryRepository.kt`: Android media discovery, SAF grants, metadata/cover cache and source-header parsing.
- `core/player/PlaybackPersistence.kt`: versioned bounded local queue/import/source storage.
- `core/player/AndroidPlaybackEngine.kt`: Media3 adapter, actual Android sink and bypass processor chain.
- `core/player/LocalPlaybackService.kt`: service/session ownership, state, metadata updates and saves.
- `core/player/Media3PlayerController.kt`: serialized domain commands and source arbitration.
- `feature/player/PlayerViewModel.kt`, `PlayerScreen.kt`: local UI/library/queue using the existing visual components.
- `KyEqApplication.kt`, `MainActivity.kt`: graph and player-first entry.
- `feature/home/KyEqHomeScreen.kt`: optional mode/library header only; EQ interactions/presets/settings remain unchanged.
- Manifest and app Gradle: media playback service/permissions, Media3, version 7.
- PRD/DESIGN addenda reconcile the new user direction; historical requirements remain preserved below them.

**All existing `core/audio/*.kt` files are unchanged**, checked against the pre-Phase-5 hashes. External MediaRepository and notification listener remain unchanged. No new effect is attached to kyEQ's own playback session. All internal gain/DSP work is bypassed for this phase.

## Checks and device acceptance

Host JVM tests, lint, debug build and dedicated-emulator instrumentation results are recorded in `PHASE5_VALIDATION.md`. Real-device steps are in [PHASE5_SMOKE_TEST.md](PHASE5_SMOKE_TEST.md). The existing audio test suite, preset/theme/diagnostic UI tests and slider performance tests remain included.

Stop after Local Player Core. Do not start custom USB, DSD, PEQ, convolution, AutoEQ or an audiophile UI redesign.
