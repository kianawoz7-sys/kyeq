# Mode Spotify

kyEQ's own player UI (Mini-Player, Now Playing, shuffle/repeat buttons) drives the **official Spotify app**
through Spotify's App Remote SDK. Audio stays inside Spotify; kyEQ's EQ reaches it through the standard
Android audio-effect session broadcast.

Entry points: drawer › **Mode Spotify**, or long-press the kyEQ card at the top of the drawer
(this replaced the old USB probe screen).

## One-time setup

1. Create an app at <https://developer.spotify.com/dashboard> and enable **Android**.
   - Package name: `dev.kyeq.poc`
   - Redirect URI: `kyeq://spotify-callback`
   - SHA-1 of the signing certificate (debug: `./gradlew signingReport`).
2. Put the Client ID in `local.properties` (not committed):
   ```
   SPOTIFY_CLIENT_ID=your_client_id
   ```
3. Download `spotify-app-remote-release-<version>.aar` from Spotify's official GitHub repo
   (`spotify/android-sdk`, Releases) into `app/libs/`, then rebuild.
   - Without the `.aar` the app still builds: `src/spotifyStub/java` is used and the screen shows this guide.
   - With it, `src/spotify/java` is compiled and Gson is added (App Remote needs it).
4. On the phone: install Spotify and sign in. Full control needs Spotify Premium.
   In development mode only accounts you add under *Users and Access* in the dashboard can connect.

## How it works

| Piece | File |
|---|---|
| SDK seam (interface) | `core/spotify/SpotifyRemote.kt` |
| Real SDK bridge / stub | `src/spotify/java/.../SpotifyRemoteFactory.kt`, `src/spotifyStub/java/.../SpotifyRemoteFactory.kt` |
| State → `PlayerSnapshot`, commands, position ticker | `core/spotify/SpotifyController.kt` |
| EQ on Spotify's audio session (`DynamicsProcessing`, 24 bands + preamp + balance + limiter) | `core/spotify/ExternalEqualizer.kt` |
| Screen | `feature/player/SpotifyModeScreen.kt` |
| Routing local ↔ Spotify | `PlayerScreen.kt` (`useSpotify`, `routeCommand/Seek/Shuffle/Repeat`) |

## Limits

- Lyrics, queue, favorites and Smart Shuffle are local-library features; in Mode Spotify, Smart Shuffle acts as
  plain Spotify shuffle.
- The EQ attaches only after Spotify announces its audio session (on playback start). If it shows
  "Menunggu…", pause and play once in Spotify. The receiver lives in kyEQ's process, so kyEQ must be running.
- Mono downmix can't be applied to another app's session. Some ROMs refuse effects on foreign sessions; the EQ
  then stays off and Spotify plays untouched.
- Ads on free accounts are Spotify's and are not touched.
