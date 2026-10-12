> **Selected-folder library — current interaction**
>
> Library → Music folders → + Add folder uses the Android SAF tree picker. Keep kyEQ's existing theme and sheet language. Each source shows its name/path, track count, scan status/error, Scan subfolders, Rescan and Remove. Folder management becomes the primary workflow; individual imports remain secondary. Do not redesign Now Playing, playback or System EQ. See [Folder library](docs/FOLDER_LIBRARY.md).

---

> **Phase 5 - current presentation scope**
>
> Reuse the established warm neutral theme, artwork, progress and transport controls. Add Player / System EQ source selection and compact Library / Queue sheets. Local Songs, Albums, Artists and Folders are now explicitly authorized by the user, superseding the original library exclusion below. System EQ keeps its Phase 3 presentation and hidden diagnostics. Internal DSP is bypassed; do not show System EQ sliders as processing local audio, PEQ controls or a bit-perfect badge. No audiophile visual redesign is part of this phase.

---

> **Phase 3 production UI - previous design scope**
>
> Production Home, preset/settings sheets, light/dark theme, artwork ambience and restrained motion are now authorized and implemented over the unchanged Phase 2 audio foundation. Graphic EQ only; no Parametric UI. The user's Phase 3 instruction permits a clearly identified slider-value Gain profile, not an exact DSP/acoustic response. This supersedes the earlier blanket prohibition on illustrative curves and the UI deferral below. See [Phase 3 UI](docs/PHASE3_UI.md).

---

> **Phase 2 design reconciliation - historical foundation scope**
>
> Preserve the original warm neutral kyEQ visual language below. This pass implements production audio/state/persistence foundations with a minimal verification shell; final Home, blur, artwork backgrounds, glass panels, typography/spacing polish and animations are deferred.
>
> The MVP has Graphic EQ only. **Do not implement a Parametric tab, Q control, Peak/Low Shelf/High Shelf options, PEQ presets or a PEQ placeholder.** These older sections below are superseded by the accepted stock-session technical decision.
>
> DP uses ten real PreEQ spectral ranges with nominal labels 31/62/125/250/500/1k/2k/4k/8k/16k, not peak biquads. Native fallback shows its actual device-dependent bands. DP has a real input-gain preamp; native does not. Exact response curves are not exposed by either current backend and no decorative response curve is permitted.
>
> Preserve third-party metadata/controls. Route inventory must not imply a confirmed physical route. Phase 0/1 diagnostic proof controls remain behind the hidden debug entry, excluded from normal navigation.
>
> Current contract and limits: [Phase 2 foundation](docs/PHASE2_FOUNDATION.md). Physical regression steps: [Phase 2 smoke test](docs/PHASE2_SMOKE_TEST.md). The original reference is retained unchanged below.

---

# kyEQ

## Overview
A premium Android equalizer interface focused on music first, controls second. The visual language takes inspiration from the calm, polished feel of Apple Music without copying its layout directly. The interface is soft, minimal, and spacious, using large album artwork, warm neutral surfaces, subtle translucency, and blurred colors sampled from the currently playing track.

The experience should feel like a modern music app rather than an audio engineering utility. Equalizer controls stay immediately accessible, but technical complexity is progressively revealed through Graphic EQ and Parametric EQ modes. The UI must remain clean even when advanced controls are available.

Reference viewport: **1080 × 2400 px** / **360 × 800 dp**.

## Colors
- **Background Light** (#F6F5F2): Main light theme background — warm white, never stark white
- **Background Dark** (#111110): Main dark theme background — charcoal, not pure black
- **Surface Light** (rgba(255,255,255,0.62)): EQ panels, sheets, floating controls
- **Surface Strong Light** (rgba(255,255,255,0.78)): Selected controls, tooltips, active glass surfaces
- **Surface Dark** (rgba(33,33,32,0.62)): Dark theme panels and overlays
- **Text Primary Light** (#151515): Song title, headings, primary controls
- **Text Secondary Light** (#68686C): Artist, labels, secondary information
- **Text Tertiary Light** (#939397): Source app, timestamps, inactive labels
- **Text Primary Dark** (#F4F3F1): Primary text in dark mode
- **Border Light** (rgba(20,20,20,0.06)): Very subtle separators and panel definition
- **Border Dark** (rgba(255,255,255,0.08)): Dark mode separators
- **Disabled** (rgba(20,20,20,0.28)): Disabled controls in light mode
- **Accent**: Dynamically extracted from album artwork, then desaturated and softened before use

Accent color is reserved for EQ curves, active slider states, selected Parametric EQ points, active toggles, seek progress, and selected interactive states. It must never dominate the whole screen.

The background may use blurred artwork-derived color blobs at roughly 10–20% visual influence, with the remaining composition staying neutral white or charcoal.

## Typography
- **Font Family**: Android system sans / Roboto
- **App Wordmark**: 22sp, bold
- **Song Title**: 21sp, semibold-bold
- **Artist**: 15sp, medium
- **Source / Device**: 12sp, medium
- **Section Heading**: 18sp, semibold
- **Body**: 14sp, regular-medium
- **Small Label**: 11–12sp, medium
- **EQ Frequency Label**: 10sp, medium
- **Settings Title**: 26sp, bold

Typography should feel clean and editorial. Use no more than two visible font weights within the same component group. Song information should have stronger hierarchy than technical EQ labels.

## Elevation
kyEQ uses almost no traditional elevation.

Large surfaces rely on translucency, backdrop blur, spacing, and subtle borders instead of visible drop shadows. Album artwork may use a very soft shadow around `0 8dp 28dp rgba(0,0,0,0.08)` in light mode.

Bottom sheets use background blur plus a faint scrim instead of a heavy shadow. EQ controls should never have glow effects. Focus and selected states use accent color and contrast rather than elevation.

## Components
- **Album Artwork**: Large centered square, approximately 280dp on the 360dp reference layout, 26dp radius, edge-to-edge image crop, soft shadow, no border
- **Now Playing Info**: Song title, artist, source app, and output device grouped directly below artwork with compact spacing
- **Playback Progress**: Thin 3dp track with a small 8dp thumb, active section uses dynamic accent, timestamps sit below
- **Playback Controls**: Previous, Play/Pause, Next. Play/Pause gets a subtle translucent circular surface; secondary controls remain visually lighter
- **Equalizer Panel**: 26dp radius translucent surface with subtle border, no heavy card shadow
- **Master EQ Toggle**: Compact 42×24dp switch, accent when active, neutral gray when inactive
- **Mode Selector**: Two-part custom segmented control for `Graphic` and `Parametric`, soft neutral selected surface, no Material tab underline
- **Graphic EQ Sliders**: Ten narrow vertical controls for 31, 62, 125, 250, 500, 1k, 2k, 4k, 8k, 16k. Custom appearance, thin tracks, small circular thumbs
- **EQ Tooltip**: Small translucent pill showing values like `+2.5 dB` while dragging
- **EQ Response Curve**: Smooth 2dp line using the dynamic accent, subtle 0dB baseline, no heavy grid
- **Parametric EQ Points**: Small draggable/selectable points over the response curve, selected point filled with accent
- **PEQ Band Chips**: Compact rounded chips such as `B1`, `B2`, `B3`, `+`, horizontally scrollable if needed
- **Preset Row**: Minimal row at the bottom of the EQ panel showing the active preset and chevron
- **Preset Bottom Sheet**: Large translucent sheet with rounded top corners, selected item shown with checkmark rather than a colored card
- **PEQ Editor Sheet**: Taller bottom sheet containing Frequency, Gain, Q, Filter Type, Enabled state, and Delete Band action
- **Settings Groups**: Quiet grouped surfaces with 48dp minimum row height and subtle internal dividers
- **Onboarding Button**: One strong filled neutral button for granting media access; no gradient or glow
- **Status Messages**: Small inline text for unsupported processing or missing media, never large warning cards unless truly necessary

## Layout
The Home screen uses a single vertical composition with no bottom navigation.

Reference structure:

```text
kyEQ                                 Settings

             Album Artwork

Song Title
Artist
Spotify • USB DAC

──────────── progress ────────────
1:42                           2:58

        Previous   Play   Next

╭────────────────────────────────╮
│ Equalizer                  ON  │
│                                │
│ Graphic       Parametric       │
│                                │
│        EQ response curve       │
│                                │
│      EQ controls / PEQ         │
│                                │
│ Preset                   Vocal │
╰────────────────────────────────╯
```

Primary horizontal padding is **20dp**. Main vertical spacing uses **12, 16, 20, and 24dp** increments. The artwork occupies most of the visual focus, but the EQ panel should still be reachable without excessive scrolling.

## Screens
- **Home / Now Playing**: Main screen containing artwork, playback information, transport controls, Graphic EQ or Parametric EQ, and current preset
- **Preset Sheet**: Bottom sheet listing built-in presets and custom presets, with `Save Current Preset`
- **Parametric EQ Editor**: Bottom sheet for editing one PEQ band with Frequency, Gain, Q, Filter Type, Enabled state, and Delete
- **Settings**: Audio status, appearance, preset management, permissions, and About
- **Onboarding**: Single-purpose media access screen shown only when required permission has not been granted

No dedicated music library, search screen, profile page, or bottom navigation is part of the MVP.

## Home Screen
The Home screen should feel visually closest to a premium music player.

- Header sits at the top with `kyEQ` left and Settings right
- Artwork is centered and large, approximately 280×280dp
- Song information is left aligned
- Playback controls remain visually simple and secondary to artwork
- Equalizer panel sits below playback controls
- Graphic and Parametric modes occupy the same panel rather than separate screens
- Preset selection opens a bottom sheet instead of navigating away
- Output context may appear as `Spotify • Bluetooth`, `TIDAL • USB DAC`, or similar
- If no song is playing, artwork becomes a neutral placeholder while the EQ remains accessible

## Graphic EQ
Graphic EQ contains ten bands:

`31 / 62 / 125 / 250 / 500 / 1k / 2k / 4k / 8k / 16k`

The sliders are custom, narrow, and visually lightweight. The current dB value appears only while interacting. The EQ response curve updates immediately while the user drags a band.

The visual range is `-12 dB` to `+12 dB`, but large axis labels are hidden during normal use to preserve visual cleanliness.

## Parametric EQ
Parametric mode keeps the same overall panel structure but replaces the ten sliders with an interactive response curve and band points.

Each band supports:

- Peak
- Low Shelf
- High Shelf
- Frequency
- Gain
- Q
- Enabled state

The Home view only shows a concise summary of the selected band. Full editing happens inside the PEQ Editor bottom sheet so the main interface stays clean.

## Presets
Built-in presets:

- Flat
- Vocal
- Bass
- Warm
- Bright
- V-Shape

Custom presets appear in a separate `MY PRESETS` section.

Preset selection uses checkmarks and typography hierarchy instead of filled accent cards. The sheet should feel like an extension of the main interface rather than a separate visual system.

## Dark Mode
Dark mode keeps the same layout and translucency model.

Use charcoal rather than pure black. Artwork-derived ambience remains visible at lower opacity. Glass surfaces become dark translucent layers with subtle white borders. Accent color stays artwork-derived but should remain muted enough to avoid neon appearance.

Dark mode should feel like the same product at night, not a different theme.

## Spacing
- Base unit: 4dp
- Scale: 4, 8, 12, 16, 20, 24, 32, 40dp
- Screen horizontal padding: 20dp
- Compact component gap: 8–12dp
- Standard component gap: 16dp
- Section gap: 20–24dp
- Large visual gap: 32dp
- EQ panel internal padding: 16dp
- Bottom sheet horizontal padding: 20dp

## Border Radius
- **12–14dp**: Small pills, segmented controls, tooltips
- **16–20dp**: Settings rows, secondary controls
- **24–26dp**: Main EQ panel, playback button
- **26dp**: Album artwork
- **30dp**: Bottom sheet top corners
- **9999dp**: Circular thumbs, dots, toggles where appropriate

## Motion
Motion should be subtle and functional.

- **Artwork Change**: 280–340ms fade with very slight scale transition
- **Background Color Change**: 380–500ms crossfade
- **EQ Curve Update**: Immediate during drag, 140–200ms when values change programmatically
- **Bottom Sheet**: Soft spring with low bounce
- **Play/Pause**: Small icon transition only
- **Toggle**: 150–200ms

No continuous floating animation, glowing pulse, aggressive bounce, or heavy parallax.

## Responsive Behavior
The 360×800dp layout is the visual baseline.

For 320–359dp width:
- reduce horizontal padding to 16dp
- scale artwork down slightly
- keep touch targets at least 44dp
- allow PEQ band chips to scroll horizontally

For screens wider than 420dp:
- cap primary content width around 400dp
- do not stretch artwork or EQ controls unnecessarily

For short screens:
- allow Home to scroll vertically
- preserve component proportions rather than shrinking controls

## Do's and Don'ts
- Do keep the interface predominantly warm white or charcoal
- Do use album artwork colors only as subtle ambience and interaction accents
- Do keep artwork visually dominant
- Do keep EQ controls custom and lightweight
- Do use bottom sheets for presets and PEQ editing
- Do keep playback controls simple
- Do preserve 44dp minimum touch targets
- Do keep the same visual language in light and dark modes
- Don't use a dominant blue theme
- Don't use neon, cyberpunk, gaming, or futuristic styling
- Don't use heavy glow or large decorative gradients
- Don't fall back to default-looking Material 3 cards, sliders, tabs, or switches
- Don't add bottom navigation
- Don't add music library, lyrics, profile, social, or search UI
- Don't turn the equalizer into a dense engineering dashboard
- Don't use pure white or pure black as the primary page background
- Don't add Bass or Treble macro knobs to the Home screen
