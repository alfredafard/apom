<p align="center">
  <img src="docs/apom-icon.svg" width="112" height="112" alt="APOM icon" />
</p>

<h1 align="center">APOM</h1>
<p align="center"><strong>Alfred's Part of Mind</strong> — Native Android music player built with Kotlin, Jetpack Compose, Material 3 Expressive, and Media3.</p>

<p align="center">
  <img src="https://img.shields.io/badge/Kotlin-2.1.0-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin 2.1.0" />
  <img src="https://img.shields.io/badge/Android-10%2B%20(API%2029–35)-3DDC84?logo=android&logoColor=white" alt="Android 10+" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/License-GPL--3.0-blue.svg" alt="GPL-3.0" />
</p>

---

## Features

- **Hybrid Streaming & Offline Library**
  - Streams and downloads tracks via **Deezer** (using your own local ARL token) with **SoundCloud** fallback for progressive/HLS streams.
  - Full local library scanner combining on-device music and downloaded tracks, with sorting, **global playlists** (mix local & online songs together with auto 2×2 collage covers), multi-select batch actions, and mood filters (`Focus`, `Night`, `Chill`, `Hype`).
- **Taste Studio & Personalized Feed**
  - Visual genre studio with live cover art, smart like/dislike learning, local-library taste seeding, followed artists, and blocked artist filtering.
  - Auto-generated mood mixes and artist radio queues (`Up Next` drawer with reorder/remove).
- **Synced Lyrics, Translation & Story Cards**
  - Time-synced lyrics sheet with tap-to-seek, smooth auto-scroll that yields to touch, and side-by-side translation across 11 target languages (skipping tracks already in your target language).
  - Export any lyric line as a crisp **1080×1920 PNG story card** with artwork backdrop, RTL translation support, and native share sheet.
- **Audio Tune (EQ, Presets & Volume Leveling)**
  - 10-band equalizer with live animated cubic Bézier curve, 8 built-in presets (`Flat`, `Metal / Rock`, `Bass Head`, `LDAC Reference`, `Vocal`, `Late Night`, `Electronic`, `Acoustic`), custom saved presets, per-device **Reset to Default**, and optional **Volume Leveling** (`LoudnessEnhancer` + limiter).
- **Playback Controls & Smart Tools**
  - **Real Audio Waveforms** extracted and cached on-device for local & downloaded tracks with smooth zero-blink morphing from the wavy seekbar.
  - **Sleep Timer** (`15 / 30 / 45 / 60 min` or end of track with 15-second fade-out), **Playback Speed (`0.5x–2.0x`)**, **Pitch (`0.75x–1.5x`)**, and **A-B Loop**.
- **Material 3 Expressive UI (120Hz)**
  - Expandable floating navigation capsule with detached search circle, dynamic theme matching either wallpaper (**Material You**) or the **playing song's cover art** when toggled off, micro-haptics, drifting blurred artwork backdrop, and adaptive + monochrome themed launcher icon.
- **System Integration & Performance**
  - Full Media3 `MediaSession` & foreground notification ownership for Lock Screen, Quick Settings (Prev, Play/Pause, Next, Like, Shuffle), Bluetooth headsets, wake/Wi-Fi locks, and `apom://track/...` or Deezer share links.
  - **R8 minification, resource shrinking & ART Baseline Profiles** delivering a **~5.7 MB** release APK.
- **Privacy, Cache & Backup**
  - Your Deezer ARL, likes, follows, blocks, playlists, stats (`APOM Recap`), and EQ presets stay strictly local. Includes stream/artwork/waveform cache manager and **JSON backup/restore** (no credentials exported).

---

## Screenshots

| Feed | Player | Lyrics & Translation |
| :---: | :---: | :---: |
| <img src="docs/screenshots/01-feed.jpg" width="230" alt="Feed" /> | <img src="docs/screenshots/02-player.jpg" width="230" alt="Player" /> | <img src="docs/screenshots/03-lyrics.jpg" width="230" alt="Lyrics" /> |

| Audio Tune | Taste Studio | Local Library |
| :---: | :---: | :---: |
| <img src="docs/screenshots/04-audiotune.jpg" width="230" alt="Audio Tune" /> | <img src="docs/screenshots/05-taste-studio.jpg" width="230" alt="Taste Studio" /> | <img src="docs/screenshots/06-local.jpg" width="230" alt="Local Library" /> |

---

## Architecture

20-module Gradle project built on Kotlin `2.1.0`, Hilt `2.53.1`, Room `2.6.1`, DataStore `1.1.1`, Ktor `3.0.3`, Coil `2.7.0`, WorkManager `2.10.0`, and Media3 `1.5.1`:

- **Core:** `:core:model`, `:core:common`, `:core:designsystem`, `:core:database`, `:core:datastore`, `:core:local`, `:core:innertube`, `:core:lyrics`, `:core:audio`, `:core:downloader`, `:core:player`
- **Features:** `:feature:onboarding`, `:feature:feed`, `:feature:local`, `:feature:search`, `:feature:player`, `:feature:audiotune`, `:feature:stats`, `:feature:settings`
- **App:** `:app` (`com.apom.music`)

---

## Build from Source

### Prerequisites
- **JDK 17**
- **Android SDK 35** (`platforms;android-35`, `build-tools;35.0.0`)
- `minSdk = 29` (Android 10) / `targetSdk = 35` (Android 15)

### Build Commands
```bash
# Debug APK
./gradlew :app:assembleDebug

# Release APK (non-debuggable, R8-minified ~5.7 MB with Baseline Profile)
./gradlew :app:assembleRelease
```

The release APK is written to `app/build/outputs/apk/release/app-release.apk`.

### Optional Release Signing
If no signing keystore is provided, `:app:assembleRelease` falls back to the debug signing key so local builds stay immediately installable. To sign with your own release keystore, set:

| Environment Variable | Description |
| :--- | :--- |
| `APOM_KEYSTORE_PATH` | Path to `.jks` / `.keystore` file |
| `APOM_KEYSTORE_PASSWORD` | Keystore password |
| `APOM_KEY_ALIAS` | Key alias |
| `APOM_KEY_PASSWORD` | Key password |

The included GitHub Actions workflow ([`.github/workflows/release.yml`](.github/workflows/release.yml)) automatically builds on pushes to `main` and publishes a signed GitHub Release with the APK whenever you push a `v*` tag (e.g. `git tag v1.0.0 && git push origin v1.0.0`). CI strictly requires `APOM_KEYSTORE_BASE64`, `APOM_KEYSTORE_PASSWORD`, `APOM_KEY_ALIAS`, and `APOM_KEY_PASSWORD` in repository secrets (no debug-signed fallback).

---

## Disclaimer

APOM does not bundle any streaming credentials or copyrighted media. Streaming and downloading from Deezer requires your own user-provided ARL cookie, which is stored strictly on-device.

---

## Author & License

- **Developer:** [Alfred aFard](https://github.com/alfredafard)
- **Repository:** [alfredafard/apom](https://github.com/alfredafard/apom)
- **License:** [GNU General Public License v3.0 (GPL-3.0)](LICENSE)
