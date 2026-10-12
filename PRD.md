> **Selected-folder library — current source policy**
>
> Library is now built only from user-selected SAF music folders and explicit individual imports. Persist read grants, recurse by default with a per-folder option, rescan/remove sources without deleting files, and deduplicate by provider document identity. Do not use whole-device MediaStore discovery. Playback/queue/MediaSession/System EQ remain unchanged. See [Folder library](docs/FOLDER_LIBRARY.md).

---

> **Phase 5 - current product direction**
>
> The user explicitly superseded the original "not a music player" scope. kyEQ is now player-first, with an offline local library and Media3 background playback. The validated third-party System EQ remains a separate mode with its unchanged DP/native architecture. Internal playback currently uses Android output with DSP bypass. No bit-perfect, custom USB, DSD, PEQ, AutoEQ or convolution claims/features are included. See [Local Player Core](docs/PHASE5_LOCAL_PLAYER.md).

---

> **Phase 3 production UI - previous milestone**
>
> The production UI uses the accepted Phase 2 engines, session lifecycle and persistence without redesigning DSP. Graphic EQ is included; Parametric EQ remains excluded. Home, local preset management, themes, media controls and hidden diagnostics are implemented. See [Phase 3 UI](docs/PHASE3_UI.md) for current scope, checks and the device procedure. Older requirements below remain historical where superseded.

---

> **Phase 2 MVP decision - supersedes the original audio requirements below**
>
> The user validated the real DynamicsProcessing path on INFINIX X6739 / Android 14: Spotify and YouTube Music, positive PLAYER_BROADCAST sessions, internal/default, Bluetooth and iBasso DC07 Pro USB audio.
>
> Current MVP: ten nominal Graphic EQ spectral ranges (31/62/125/250/500/1k/2k/4k/8k/16k), product gains -12..+12 dB, DP input-gain headroom, local presets and third-party metadata/controls. DynamicsProcessing is preferred only after actual capability/readback validation. Native Equalizer is an explicit, visible compatibility fallback exposing actual OEM band count and no equivalent input preamp.
>
> **Parametric EQ is removed from MVP.** All original Peak/Q/Low Shelf/High Shelf, Parametric tab, PEQ preset and PEQ acceptance requirements below are historical and do not authorize implementation. DP ranges are not ten peak biquads; exact response curves are unavailable and no decorative curve is supplied.
>
> Apple Music/TIDAL remain untested. UAPP's special/private audio path is unsupported for now. The warm neutral design language is preserved; this phase implements foundations and a small verification shell only. Production Home/preset UI/animations/artwork polish require a separate pass.
>
> Current contract: [Phase 2 foundation](docs/PHASE2_FOUNDATION.md), [smoke test](docs/PHASE2_SMOKE_TEST.md), [build evidence](docs/PHASE2_BUILD_VALIDATION.md). The original document is retained unchanged below as historical product/design context.

---

# PRD — kyEQ

**Product Name:** kyEQ  
**Platform:** Android  
**Minimum Android:** Android 10 / API 29  
**Language:** Kotlin  
**UI:** Jetpack Compose  
**Product Type:** Standalone system equalizer  
**Storage:** Local/offline  
**Account:** Tidak ada  
**Backend:** Tidak ada  
**MVP:** Graphic EQ + Parametric EQ + real audio processing + Now Playing

## 1. Product Vision

kyEQ adalah aplikasi equalizer Android standalone dengan UI modern, minimal, dan premium.

Aplikasi **bukan music player**.

Musik tetap diputar dari aplikasi pengguna seperti:

- Spotify
- YouTube Music
- Apple Music
- TIDAL
- USB Audio Player PRO / UAPP

kyEQ bertugas untuk:

```text
Music App
   ↓
kyEQ audio processing
   ↓
Output
   ↓
Headphone / Bluetooth / USB DAC
```

Sambil menampilkan informasi lagu yang sedang diputar:

```text
Album Artwork
Song
Artist
Source App
Playback State
Progress
```

Goal utama produk:

> User membuka kyEQ, lagu yang sedang dimainkan langsung muncul, lalu user dapat mengubah EQ dan mendengar perubahan suaranya secara nyata.

## 2. Core Principle

kyEQ harus terasa seperti aplikasi musik premium, tetapi fungsi utamanya tetap **equalizer**.

Tidak boleh berubah menjadi:

- Music library
- Streaming service
- File manager
- Audiophile player seperti UAPP
- Aplikasi dengan puluhan menu teknis di halaman utama

Flow utama:

```text
Open kyEQ
    ↓
Detect active music
    ↓
Show Now Playing
    ↓
EQ already active
    ↓
Adjust Graphic EQ / PEQ
    ↓
Sound changes immediately
```

Tidak ada login atau onboarding akun.

## 3. Supported Music Apps

Target compatibility MVP:

| Application | Target |
|---|---|
| Spotify | Required |
| YouTube Music | Required |
| Apple Music | Required |
| TIDAL | Required |
| UAPP | Compatibility target |

Untuk Now Playing, kyEQ menggunakan media session aktif.

Compatibility tidak boleh diasumsikan hanya karena metadata lagu berhasil terbaca.

Ada dua hal berbeda:

```text
MEDIA DETECTION
"Spotify sedang memutar lagu X"

        ≠

AUDIO PROCESSING
"Audio Spotify benar-benar melewati EQ kyEQ"
```

Keduanya harus diuji secara terpisah.

## 4. Important UAPP Limitation

UAPP harus dianggap sebagai **special compatibility case**.

UAPP dapat menggunakan USB audio driver sendiri dan melewati Android audio system ketika menggunakan direct USB playback.

Target:

```text
UAPP using normal Android audio path
→ test kyEQ processing

UAPP using direct USB driver
→ may bypass kyEQ
```

kyEQ tidak perlu mengejar bit-perfect atau direct USB processing pada MVP.

## 5. Main Screen

Halaman utama mengikuti mockup yang sudah disepakati.

```text
kyEQ                         Settings

        ALBUM ARTWORK

Song title
Artist
Source app

──────── Progress ────────

Previous      Play/Pause      Next

╭────────────────────────────╮
│ Equalizer             ON   │
│                            │
│ Graphic   Parametric       │
│                            │
│      Frequency Curve       │
│                            │
│   EQ controls              │
│                            │
│ Preset                     │
╰────────────────────────────╯
```

Tidak ada Bass knob.

Tidak ada Treble knob.

Tidak ada macro control yang menduplikasi EQ.

## 6. Visual Direction

Arah visual utama:

```text
white
warm neutral
soft blur
frosted/translucent layer
subtle album-art colors
clean typography
large artwork
large spacing
minimal borders
```

Album artwork menjadi sumber warna background.

Namun warna artwork hanya menjadi ambience.

Target visual:

```text
Artwork
   ↓
soft desaturated color extraction
   ↓
heavy blur
   ↓
white translucent overlay
   ↓
mostly neutral UI
```

Tidak menggunakan:

```text
gaming neon
cyberpunk
heavy glow
bright blue theme
Material-3-looking cards everywhere
```

## 7. Dark Mode

Dark mode termasuk dalam MVP.

Light:

```text
warm white
translucent white
dark text
soft artwork ambience
```

Dark:

```text
near-black / charcoal
translucent dark surfaces
white/off-white text
soft artwork ambience
```

Dark mode bukan sekadar inverse warna.

## 8. Now Playing

Saat media aktif ditemukan, Home menampilkan:

```text
Album Artwork
Song title
Artist
Source app
Playback state
Position
Duration
```

Contoh:

```text
penjaga hati
Nadhif Basalamah

Spotify
1:42 ━━━━━━━━━━━ 2:58
```

Artwork digunakan juga untuk dynamic background.

## 9. Playback Controls

kyEQ bukan player, tetapi bertindak sebagai remote controller terhadap player aktif.

MVP wajib menyediakan:

```text
Previous
Play / Pause
Next
Seek
```

Jika player tertentu tidak mendukung suatu action, kontrol harus dinonaktifkan dan aplikasi tidak boleh crash.

## 10. No Music State

Jika tidak ada session:

```text
No music playing

Play something from Spotify,
YouTube Music, Apple Music,
TIDAL or another player.
```

EQ tetap dapat ditampilkan.

## 11. Master Equalizer

Terdapat satu global switch:

```text
Equalizer
ON / OFF
```

ON:

```text
DSP active
```

OFF:

```text
DSP bypassed
```

Semua nilai sebelumnya tetap tersimpan.

## 12. Graphic Equalizer

MVP menyediakan 10-band Graphic EQ:

```text
31 Hz
62 Hz
125 Hz
250 Hz
500 Hz
1 kHz
2 kHz
4 kHz
8 kHz
16 kHz
```

Target level:

```text
-12 dB
   ↕
+12 dB
```

Default:

```text
0 dB
```

Ketika user menyentuh band:

```text
4 kHz
+2.5 dB
```

nilai harus terlihat dan perubahan harus langsung masuk ke audio engine.

## 13. Parametric Equalizer

Parametric EQ tersedia **langsung di MVP**.

Mode:

```text
Graphic
Parametric
```

Setiap PEQ band minimal memiliki:

```text
Filter Type
Frequency
Gain
Q
Enabled
```

Jenis filter awal:

```text
Peak
Low Shelf
High Shelf
```

Jumlah maksimum PEQ band tidak ditentukan dulu dan mengikuti kemampuan engine setelah proof-of-concept audio.

## 14. EQ Response Curve

Graphic dan Parametric mode memiliki visual response curve.

Graphic:

```text
+12 ─────────────────

        ╭─╮
  0 ────╯ ╰────╮────
                ╰─

-12 ─────────────────
```

Untuk PEQ, curve harus merespons perubahan Frequency, Gain, dan Q secara real-time.

## 15. Presets

Preset MVP terdiri dari:

```text
Built-in Presets
+
Custom Presets
```

Preset bawaan awal:

```text
Flat
Vocal
Bass
Warm
Bright
V-Shape
```

User dapat:

```text
Save preset
Rename preset
Load preset
Delete custom preset
```

Preset harus mendukung data Graphic dan Parametric.

## 16. Preset UX

Tap nama preset membuka bottom sheet.

```text
Presets

✓ Vocal

  Flat
  Warm
  Bright
  V-Shape

MY PRESETS

  Meteor
  Daily

+ Save Current
```

Tidak perlu pindah screen hanya untuk memilih preset.

## 17. Output Detection

MVP hanya perlu membedakan:

```text
Default / no external device
Bluetooth
USB DAC
```

Tidak perlu device-assigned preset pada MVP.

## 18. Settings

Settings MVP:

```text
Audio
Appearance
Presets
Permissions
About
```

Audio:

```text
EQ enabled
Audio engine status
Active player
Output
```

Appearance:

```text
Light
Dark
System
Dynamic artwork background
```

Presets:

```text
Manage custom presets
```

Permissions:

```text
Media / notification access status
```

## 19. Permissions

First launch:

```text
kyEQ

See what you're listening to
and control playback from kyEQ.

[ Enable media access ]

[ Continue ]
```

Jangan menampilkan semua permission Android sekaligus tanpa penjelasan.

## 20. Local Only

kyEQ sepenuhnya offline.

Tidak ada:

```text
Login
Register
Supabase
Firebase Auth
API server
Cloud sync
Subscription
```

Data lokal:

```text
Settings
Presets
Last active preset
Theme
EQ state
```

## 21. Storage

Gunakan DataStore untuk:

```text
theme
last preset
EQ enabled
user preferences
```

Room hanya digunakan jika struktur custom preset memang memerlukannya.

## 22. Technical Architecture

```text
Kotlin
+
Jetpack Compose

         UI
          │
          ↓
     ViewModels
       │     │
       │     └──────── MediaRepository
       │                    ↓
       │              MediaSession
       │
       └──────────── AudioRepository
                          ↓
                     AudioEngine
```

Struktur utama:

```text
core
 ├── audio
 ├── media
 ├── model
 ├── storage
 └── design

feature
 ├── home
 ├── equalizer
 ├── presets
 ├── settings
 └── onboarding
```

Tidak perlu over-engineer menjadi terlalu banyak Gradle module pada MVP.

## 23. Audio Engine

Audio layer harus dibuat abstraction:

```text
AudioEngine
```

Contoh:

```text
AudioEngine
├── enable()
├── disable()
├── setGraphicBand()
├── setParametricBand()
├── applyPreset()
└── getCapabilities()
```

UI tidak boleh bergantung langsung pada satu implementasi Android AudioEffect tertentu.

## 24. Audio Session Strategy

Audio session harus menjadi bagian dari proof-of-concept.

Jangan menjadikan global output/session `0` sebagai fondasi utama.

Target arsitektur harus mendukung attach processing ke audio session target bila memungkinkan.

## 25. First Development Milestone

Sebelum UI production dibangun, buat **Audio Proof of Concept**.

Target pertama:

```text
Spotify
   ↓
play song
   ↓
kyEQ detects session
   ↓
attach audio processing
   ↓
set EQ:
1 kHz +10 dB
   ↓
sound noticeably changes
```

UI PoC boleh sangat sederhana.

Contoh:

```text
EQ ON

[ 1 kHz +10 ]
[ 1 kHz 0 ]
```

Tujuannya memastikan konsep benar-benar bekerja.

## 26. Compatibility Test Matrix

PoC wajib diuji:

| App | Metadata | Playback Control | EQ Processing |
|---|---|---|---|
| Spotify | Test | Test | Test |
| YouTube Music | Test | Test | Test |
| Apple Music | Test | Test | Test |
| TIDAL | Test | Test | Test |
| UAPP normal path | Test | Test | Test |
| UAPP direct USB | Test | Test | Expected limitation |

Jangan lanjut terlalu jauh sebelum aplikasi target utama benar-benar bisa diproses.

## 27. MVP Definition of Done

kyEQ MVP dianggap selesai jika:

```text
Install kyEQ
↓
Grant required access
↓
Open Spotify
↓
Play music
↓
Open kyEQ
↓
Artwork/title/artist detected
↓
Previous / play / pause / next works
↓
Graphic EQ selected
↓
Move EQ slider
↓
AUDIO ACTUALLY CHANGES
↓
Switch to Parametric EQ
↓
Change filter
↓
AUDIO ACTUALLY CHANGES
↓
Save custom preset
↓
Restart kyEQ
↓
Preset still exists
↓
Switch light/dark
↓
Works
```

> **MVP tidak dianggap selesai jika UI EQ bergerak tetapi audio tidak benar-benar berubah.**

## 28. Out of Scope

Jangan dibuat kecuali scope berubah:

```text
Music library
Streaming service
File browser
Lyrics
Login
Cloud
Backend
User profile
Social
Automatic headphone presets
AutoEQ online database
Device-specific presets
Bit-perfect playback
USB audio driver
Convolution
AI EQ
Music recommendations
```

## 29. Development Order

```text
01  Create minimal Android project
        ↓
02  Audio-processing PoC
        ↓
03  Test Spotify
        ↓
04  Test YouTube Music
        ↓
05  Test Apple Music
        ↓
06  Test TIDAL
        ↓
07  Test UAPP
        ↓
08  Freeze audio architecture
        ↓
09  MediaSession / Now Playing
        ↓
10  Graphic EQ engine
        ↓
11  Parametric EQ engine
        ↓
12  Preset storage
        ↓
13  kyEQ production UI
        ↓
14  Dynamic artwork blur
        ↓
15  Dark mode
        ↓
16  Polish / animations
        ↓
17  Device compatibility QA
```
