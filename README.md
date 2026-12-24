# Glyph Studio for Nothing Phone (4a)

An independent, free, ad-free, 100% offline Android app built with **Kotlin** and **Jetpack Compose** for the **Nothing Phone (4a)** (`A069` / `DEVICE_25111`) and its vertical **Glyph Bar**.

> **Disclaimer:** This is an independent open-source project and is **not affiliated with, endorsed by, or sponsored by Nothing Technology Limited**. It contains no ads, no analytics, and no account requirements — all audio processing runs locally on your device.

---

## Features

### Live Audio Visualizer (`Live` Tab)
- **Dual Audio Sources**: Internal **System Audio** (`AudioPlaybackCapture` via `MediaProjection`) and **Party · Mic** (`AudioRecord` @ `48 kHz`) running in a foreground service with WakeLock for screen-off playback.
- **Real-Time DSP**: Zero-allocation Radix-2 Cooley-Tukey FFT (`1024` samples, Hann window), 6-band log-spaced mapping (`A1` treble → `A6` sub-bass), per-band AGC, asymmetric attack/decay smoothing, perceptual gamma curve, and spectral-flux beat detection.
- **7 Presets**: `EQ Bars`, `VU Meter`, `Center Pulse`, `Beat Wave`, `Beat Drop`, `Dual Split`, `Breathe`.
- **Synced Haptics**: Optional beat-matched vibration pulses using `VibrationEffect.createPredefined` / `createWaveform` (since Phone (4a) reports empty `supportedPrimitives`).
- **Safety & Awareness**: Brightness cap slider, battery guard auto-pause, DRM-silence detection banner, and notification shade controls (`Pause / Next Preset / Stop`).

### ECG Heartbeat Monitor Visualizer (`Wave` Tab)
- Real-time scrolling **ECG / QRS heartbeat-style trace** driven by live music, with Nothing Red beat spikes, leading phosphor dot, calibration grid, rolling **BPM** indicator, and `dBFS` / peak readouts.
- Switch between **`ECG BEAT`**, **`SCOPE`** (smooth quadratic Bézier oscilloscope), and **`DUAL`** views.
- Includes a **`DEMO PULSE`** toggle and a **Fullscreen OLED Monitor** mode (tap the wave card or fullscreen icon — hides system bars & nav pill, keeps screen awake, auto-hides controls, tap anywhere to toggle, Back to exit).

### Audio → `.ogg` Ringtone & Notification Studio (`Studio` & `Library` Tabs)
- Import MP3 / M4A / WAV / FLAC via Storage Access Framework or Share Sheet (`ACTION_VIEW` / `ACTION_SEND`).
- Interactive zoomable waveform trimmer (`1×`, `2×`, `4×`, `8×`), quick lengths (`3s`, `10s`, `15s`, `30s`, `Full`), optional 200 ms fade-in/out, and live synced audio + LED + haptic preview.
- Encodes real **Ogg Vorbis (`.ogg`)** using `dev.ffmpegkit-maintained:ffmpeg-kit-audio` and embeds Nothing Glyph Vorbis comment metadata (`TITLE`, `ALBUM`, `COMPOSER`, `CUSTOM2`, `AUTHOR`, `CUSTOM1` — zlib-compressed, single-line Base64 CSV @ 60 Hz, 12-bit `0..4095`).
- Manage saved tracks in **Library**: preview, share `.ogg`/`.wav`, set as default ringtone/notification, or assign per-contact.

### Bonus Glyph Bar Toolkit (`Tools` Tab)
- **Glyph Torch** (soft 6-square rear fill light with brightness slider)
- **Battery Bar Peek** (`A6 → A1` fill + red indicator at ≤ 15%)
- **Flip-to-Timer** (face-down accelerometer + proximity trigger, draining countdown + finish pulse/haptic)
- **Glyph Compass** (`TYPE_ROTATION_VECTOR` → directional North alignment)
- **6-Key Glyph Piano Bar** (`C4–C5` synthesized tones synced to `A1–A6`)
- **Glyph Dice** (tap or shake to roll 1–6)

### 8 Home Screen Widgets & Quick Settings Tiles
- **Quick Settings Tiles**: `Glyph Live` (System Audio) and `Glyph Party` (Mic).
- **Widget Styles** (live preview + 1-tap **Pin to Home Screen** inside `Config`):
  - **`Solid`** (OLED black), **`Dark Glass`** (translucent frosted), and **`Light Glass`**
  - Configurable **Glass Opacity** (`18%–95%`) and optional **Nothing dot-grid texture**
- **Available Widgets**:
  - **`4×2` Wave Beat** — ultra-minimal pure waveform/pulse trace + corner beat dot (mode selectable in `Config`: `BEAT` / `SCOPE` / `DUAL`; tap to open `Wave`)
  - **`4×2` PCM Scope** — ultra-minimal pure oscilloscope trace + corner beat dot (tap to open `Wave` in `SCOPE` mode)
  - **`4×2` Glyph Studio Deck** — `LIVE`, `MIC`, `TORCH`, `NEXT` preset + status & mini 6+1 bar
  - **`4×1` Glyph Toolkit Strip** — `TORCH`, `BATT`, `DICE`, `OFF`
  - **`2×2` Glyph Preset Card** — cycle presets + `● PARTY MIC` toggle
  - **`1×1` Glyph Live**, **`1×1` Glyph Party**, **`1×1` Glyph Torch**
- **Widget Performance**: Cached static card/button bitmaps, reused pre-allocated `440×104` wave buffers, quadratic Bézier curve smoothing, `partiallyUpdateAppWidget()` fast path, screen-off pause (`PowerManager.isInteractive`), and selectable rate (`4 FPS` / `10 FPS` / `15 FPS`). *(Android launchers cap widget IPC below 60 FPS, so `10–15 FPS` is the smooth, battery-safe sweet spot.)*

### 3 Switchable Themes (`Config` Tab)
- **Nothing** *(default)* — pure OLED `#000000`, `1dp` `#2E2E2E` hairline borders, `#D71921` red accent, dot-matrix display font
- **Studio** — dark slate audio-editor theme (`#0B0C10` / `#14151F`)
- **Material** — Android dynamic color (`dynamicDarkColorScheme`)

---

## Hardware Compatibility

| Device | Model Code | SDK Channel Mapping | Status |
| --- | --- | --- | --- |
| **Nothing Phone (4a)** | `A069` (`DEVICE_25111`) | `A_1`–`A_6` (`0`–`5`) + optional 7th red index (auto-fallback to 6-ch) | Primary target |
| Other Nothing Phones | `20111`–`25131` | Registered via `Common.is*()` | Best-effort (preview tailored to 4a bar) |
| Non-Nothing Devices | — | Virtual Phone (4a) Canvas preview | UI & DSP preview only |

---

## Build & Install

### Requirements
- Android Studio or CLI with **JDK 17** and **Android SDK** (`compileSdk 35`, `build-tools 36.0.0`, `minSdk 33`)
- Official `glyph-matrix-sdk-2.0.aar` placed in `app/libs/` (already sourced from [Nothing-Developer-Programme/Glyph-Developer-Kit](https://github.com/Nothing-Developer-Programme/Glyph-Developer-Kit) — review Nothing's SDK license before redistributing binaries)

### Commands
```bash
# Run unit tests (FFT, beat detection, presets, haptics, OGG codec, ECG telemetry)
./gradlew testDebugUnitTest

# Build arm64-v8a debug APK
./gradlew assembleDebug

# Install onto a connected device via ADB
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

---

## Project Structure

```text
app/src/main/java/com/delip/glyphstudio/
├── GlyphStudioApp.kt                 # App singleton (settings, library, Glyph, quick actions)
├── data/                             # Models, SharedPreferences settings, JSON/binary library
├── glyph/                            # GlyphManager wrapper (DEVICE_25111) & quick controller
├── audio/
│   ├── capture/                      # AudioRecord (Mic) & AudioPlaybackCapture (System)
│   ├── dsp/                          # FFT, 6-band mapper, beat detector, presets, ECG bus, haptics
│   └── export/                       # MediaCodec PCM decoder, Vorbis tag codec, FFmpegKit OGG export
├── service/                          # LiveVisualizerService (ForegroundService + WakeLock)
├── integration/                      # MediaStore ringtone assigner, QS tiles, 8 widgets
├── tools/                            # Torch, Battery, Flip-to-Timer, Compass, Piano, Dice
└── ui/
    ├── theme/                        # Nothing / Studio / Material themes & OFL fonts
    ├── components/                   # Phone4aPreviewCanvas, WaveformTrimmer, Nothing UI kit
    └── screens/                      # Live, Wave, Studio, Library, Tools, Config
```

---

## Permissions Explained

| Permission | Purpose |
| --- | --- |
| `com.nothing.ketchum.permission.ENABLE` | Bind Nothing Glyph system service (normal permission) |
| `RECORD_AUDIO` | Party · Mic visualizer mode |
| `FOREGROUND_SERVICE_*` / `POST_NOTIFICATIONS` / `WAKE_LOCK` | Keep Live/Party Mode running with controls while screen is off |
| `VIBRATE` | Optional beat-synced haptics & timer/dice feedback |
| `WRITE_SETTINGS` | Optional: set generated track as default ringtone/notification |
| `READ_CONTACTS` / `WRITE_CONTACTS` | Optional: assign custom ringtone to a chosen contact |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Optional user-triggered shortcut for uninterrupted screen-off sessions |

---

## Privacy & Security
- No accounts, no servers, no ads, no analytics, and **no `INTERNET` permission** in the manifest.
- `local.properties`, keystores, and build outputs are excluded via `.gitignore`.
- `NothingKey="test"` in `AndroidManifest.xml` is the public placeholder recommended by Nothing's official GDK documentation (Android 16+ does not require a private API key).

---

## Credits & References
- [Nothing-Developer-Programme/Glyph-Developer-Kit](https://github.com/Nothing-Developer-Programme/Glyph-Developer-Kit) — Official Nothing Glyph SDK
- [BhuvaneshwarMarri/GlyphBarComposer-4a](https://github.com/BhuvaneshwarMarri/GlyphBarComposer-4a) — Phone (4a) Glyph Bar reference
- [Aleks-Levet/better-nothing-music-visualizer](https://github.com/Aleks-Levet/better-nothing-music-visualizer) — Real-time FFT & audio capture concepts
- [SebiAi/custom-nothing-glyph-tools](https://github.com/SebiAi/custom-nothing-glyph-tools) — `.ogg` Vorbis metadata specification
- `dev.ffmpegkit-maintained:ffmpeg-kit-audio` (Maven Central) — Ogg Vorbis encoding
- Google Fonts (SIL Open Font License): **DotGothic16**, **Space Grotesk**, **Space Mono**
