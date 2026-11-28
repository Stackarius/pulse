# Pulse Music Player

A minimalist, monochrome (black & white) offline-first Android music player built with Kotlin, Jetpack Compose, Material 3, Media3 ExoPlayer, and Room.

## Features

- **Media3 Playback Engine**: Persistent background playback via `MediaSessionService`, gapless crossfade, playback speed control, equalizer presets, and sleep timer.
- **Library Filter & Folder Blacklist**: Hide short audio clips by minimum track length and exclude or restore individual device folders across Library, Home, and Search.
- **Playback Resume & A–B Loop**: Automatically restores the last queue and position on startup, resumes long tracks (`5m+`) with a one-tap Restart option, and loops any `[A, B]` timestamp range with visual seekbar markers.
- **Track Metadata Editor**: Edit Title, Artist, and Album tags, replace cover art via Android Photo Picker (`PickVisualMedia`, zero storage permissions), or auto-clean filenames and `[Official Audio]` tags.
- **Synced Lyrics & Online Fetch**: Scrollable auto-centering LRC lyrics with click-to-seek and LRCLIB fetching.
- **Voice Control & Smart Playlists**: Hands-free voice command parser and optional Gemini-powered mood playlist curation.

---

## Pushing to GitHub & Publishing a Release

### 1. Initialize & Push to GitHub

```bash
git init
git add .
git commit -m "Initial commit: Pulse Music Player"
git branch -M main
git remote add origin https://github.com/<your-username>/<your-repo>.git
git push -u origin main
```

### 2. Configure GitHub Repository Secrets (for Production Release Signing)

In your GitHub repository, open **Settings → Secrets and variables → Actions** and add:

| Secret | Description |
| --- | --- |
| `KEYSTORE_BASE64` | Base64-encoded `.jks` upload keystore (with key alias `upload`) |
| `STORE_PASSWORD` | Keystore password |
| `KEY_PASSWORD` | Key password for the `upload` alias |
| `GEMINI_API_KEY` | *(Optional)* Gemini API key for smart playlist generation |

To encode an existing keystore on Linux/macOS:

```bash
base64 -w 0 my-upload-key.jks
```

> If `KEYSTORE_BASE64` is not yet configured, the release workflow automatically builds with an ephemeral CI signing key so you can still test `.apk` / `.aab` artifacts before setting up your Play upload key.

### 3. Trigger a GitHub Release

Push a semantic version tag (`v*`):

```bash
git tag v1.0.0
git push origin v1.0.0
```

GitHub Actions (`.github/workflows/android-release.yml`) will:
1. Run `:app:testDebugUnitTest` and `:app:assembleDebug`
2. Build `:app:assembleRelease` (`.apk`) and `:app:bundleRelease` (`.aab`)
3. Publish a GitHub Release under tag `v1.0.0` with the APK and AAB attached

## Local Build & Test

```bash
gradle :app:testDebugUnitTest
gradle :app:assembleDebug
```
