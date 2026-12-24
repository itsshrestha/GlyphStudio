# Building a Custom Glyph Studio App for Nothing Phone (4a)

A complete research-backed engineering blueprint to build your own free, ad-free, open-source-friendly clone of **GLYPH Studio** tailored specifically for the **Nothing Phone (4a)** (`DEVICE_25111`) and its **Glyph Bar** hardware, matching the iconic Nothing OS / Glyph Studio dark monochrome aesthetic.

> [!NOTE]
> This guide intentionally contains **instructions and reference specs only** — no source files have been scaffolded in this workspace.

---

## 1. Research Summary: Which "Glyph Studio" Are We Cloning?

The Play Store has **two** third-party apps with nearly identical names (the official first-party app by Nothing Technology Limited is simply called **Glyph** and is free):

| App | Package / Developer | Pricing Model | Core Purpose |
| --- | --- | --- | --- |
| **GLYPH Studio** *(Primary target)* | `tech.abra.glyphstudio` — Davide Canali (*AbracaDavi*), independent third-party | Free with ads; ~\$3 USD one-time **Supporter** unlock removes ads and unlocks the **Material** & **Nothing** themes | Audio-to-Glyph `.ogg` ringtone/notification creator, synced haptics, live system/mic music visualizer (screen-off capable), 3 UI themes, 1×1–3×3 widgets, Quick Settings tiles |
| **Nothing 4 Glyph / Glyph Studio Pro** *(Bonus module in §9)* | `com.electronprojects.glyphstudio` — Abhay Ganesh (*ElectronProjects*) | Free download on Play Store | Glyph control hub & mini-tools: Master switch, Torch, Battery/Charging indicators, Compass, Face-down Timer, Dance Visualizer, Piano Matrix, Tap/Shake Dice |

This blueprint covers **100% of `tech.abra.glyphstudio`** as the core app, plus an **optional Bonus Toolkit module (§9)** covering the utility tools from *Glyph Studio Pro* so you have every feature covered.

---

## 2. Target Hardware: Nothing Phone (4a) (`DEVICE_25111`)

Before writing any code, keep the difference between the standard **Phone (4a)** and **Phone (4a) Pro** straight:

| Spec | Nothing Phone (4a) *(Your Phone)* | Nothing Phone (4a) Pro |
| --- | --- | --- |
| SDK Model Constant | `Glyph.DEVICE_25111` (`Common.is25111()`) | `DEVICE_25111p` |
| Rear Lighting System | **Glyph Bar** (vertical strip) | **Glyph Matrix** (13×13 dot matrix) |
| Physical LED Layout | **7 square segments** stacked vertically: **6 white squares** (9 mini-LEDs each = 54 white) + **1 red recording indicator square** at the base (9 mini-LEDs) = **63 mini-LEDs total** | 13×13 precision mini-LED grid (137+ LEDs) |
| Official SDK | `Glyph-Developer-Kit` (`com.nothing.ketchum`) | `GlyphMatrix-Developer-Kit` |
| Primary Channels | `A1`–`A6` indexed `0`–`5` (top → bottom) | `Common.getDeviceMatrixLength()` → `13` |
| Peak Brightness | ~40% brighter than Phone (3a) series (up to 3,500 nits localized peak, bleed-free neutral white) | Matrix brightness control |
| Red Recording Square | Privacy indicator driven by stock Camera (`Rec.light`) | Dedicated camera indicator |

> [!IMPORTANT]
> **Verified directly on your connected Nothing Phone (4a) via ADB (read-only):**
>
> | Property | Verified Value | Impact on Your Build |
> | --- | --- | --- |
> | Model / Codename | **`A069`** / **`Frogger`** | Target device check alongside `Common.is25111()` |
> | SoC / Platform | Qualcomm **`SM7635`** (`volcano`), `arm64-v8a` | Plenty of headroom for 60 FPS FFT + Compose Canvas |
> | OS / API Level | **Android 17 (API `37`)**, **Nothing OS `5.0`** (`C5.0-261023-2145`) | Test with `targetSdk = 36` or `37` (`minSdk = 32` matches `tech.abra.glyphstudio`) |
> | Kernel / Memory Page | `6.1.172-android14-11`, `PAGE_SIZE = 4096` | Still keep 16 KB ELF alignment for future Android compatibility |
> | Display / RAM | `1224×2720` @ `480 dpi` (`~408×907 dp`), `7.2 GB` RAM | Test UI & Phone (4a) preview aspect ratio at `480 dpi` |
> | Native Audio Rate | **`48000 Hz`**, low-latency HAL `192` frames (normal `960`/`1920`) | Standardize `AudioRecord` & DSP ring buffer at **`48 kHz`** |
> | Audio Codecs (Vorbis) | **Decoder only** (`c2.android.vorbis.decoder`) — **NO built-in Vorbis encoder** | Confirms you **must** bundle a software Ogg Vorbis encoder |
> | Vibrator Capabilities | `supportedEffects = [CLICK, DOUBLE_CLICK, TICK, THUD, POP, HEAVY_CLICK]`, **`supportedPrimitives = []`**, `defaultVibrationAmplitude = 255` | **Do NOT rely on `VibrationEffect.Composition` primitives** — use `createPredefined(...)` or `createWaveform(timings, amplitudes, -1)` |
> | Sensors Present | `lsm6dsv` Accel (`479.85 Hz`) & Gyro (`479.85 Hz`), `och191x` Magnetometer (`100 Hz`), `Rotation Vector` (`200 Hz`), `hx32062secr` Light & Proximity (wakeup + non-wakeup), Gravity, Linear Accel | Every Bonus Toolkit sensor tool (§9: Compass, Flip-to-Timer, Shake Dice) is fully supported |
> | Glyph System Service | `com.nothing.thirdparty` (`13.01.01`, `minSdk=37`, `targetSdk=37`) exposing `com.nothing.thirdparty/.GlyphService` (`action: com.nothing.thirdparty.bind_glyphservice`) | Defines `com.nothing.ketchum.permission.ENABLE` with **`protectionLevel=normal`** (auto-granted at install, no runtime prompt) |
> | Stock Glyph Apps | `com.nothing.glyph` (`1.0.1`), `com.nothing.glyphnotification`, `com.nothing.generateringtoneservice` (`1.0`), `com.nothing.proxy`; **separate `com.nothing.glyph.composer` app is NOT pre-installed** (Nothing OS 5.0 consolidated controls into `com.nothing.glyph`) | Do **not** assume Glyph Composer is installed — inspect a Phone (4a) `.ogg` from `glyphtones.firu.dev` or study `BhuvaneshwarMarri/GlyphBarComposer-4a` (§3) instead |
> | Feature Flag | `com.nothing.feature.glyph` (plus `com.nothing.feature.essential.key`, `ntwidget.V1_2`) | Use `pm.hasSystemFeature("com.nothing.feature.glyph")` for runtime guard |
> | `nt_glyph_interface_debug_enable` | Currently **`null`** (unset) | Run `adb shell settings put global nt_glyph_interface_debug_enable 1` only when you start local SDK testing |
> | Global Glyph Settings | `led_effect_enable=1`, `led_brightness_value=1`, `led_auto_brightness_enable=1`, `led_effect_music_enalbe=0`, `led_effect_volume_indicator_enable=1`, `glyph_timer_time_millis=60000`, `glyph_progress_main_switch=1` (system) | Read-only awareness: respect system brightness/bedtime/master toggles where possible |
> | Reference App Installed | `tech.abra.glyphstudio` v`4.212.0` (`versionCode=190`, `minSdk=32`, `targetSdk=36`, `arm64-v8a`, `pageSizeCompat=0`) | Uses `FOREGROUND_SERVICE_MEDIA_PROJECTION`, `MICROPHONE`, **and `MEDIA_PLAYBACK`**, `GlyphLiveTileService`, `GlyphMicTileService`, `GlyphLiveWidgetProvider`, `GlyphMicWidgetProvider`, `ACTION_VIEW`/`ACTION_SEND` audio import, `READ_MEDIA_AUDIO`, `WRITE_SETTINGS`, `READ/WRITE_CONTACTS`, `WAKE_LOCK`, `VIBRATE`, `ACCESS_LOCAL_NETWORK` (and is **not** battery-idle whitelisted by default) |
> | Existing Ringtones | `/sdcard/Ringtones/` has `.mp3`/`.m4a` only; `/sdcard/Ringtones/Compositions/` **does not exist yet**; `/product/media/audio/ringtones/*.ogg` are legacy plain audio Vorbis files (no Glyph metadata tags) | Your app should create `Ringtones/Compositions` via `MediaStore` (`RELATIVE_PATH`) when exporting |
>
> **Still to verify inside the downloaded `Glyph-Developer-Kit` `.aar`:**
> 1. Exact constant name for Phone (4a) channel indexing (e.g., `Glyph.Code_25111.A1`..`A6` or `0`..`5`).
> 2. Whether the `.aar` exposes **only the 6 white squares (`A1`–`A6`)**, or also exposes the **54 individual mini-LED sub-zones** (9 per square) and/or the **red bottom square**.
> 3. Exact brightness range accepted by `GlyphFrame.Builder` on `DEVICE_25111` (`0..4095`, `0..255`, or boolean toggles).
> 4. Whether `com.nothing.thirdparty/.GlyphService` allows driving LEDs while **screen is off / app is backgrounded** via a `ForegroundService` on **Nothing OS 5.0 / Android 17**.
> 5. Note on `com.nothing.thirdparty` `minSdk=37`: confirm your GDK `.aar` works cleanly against `com.nothing.thirdparty` v`13.01.01` on Nothing OS 5.0 (it clearly works for `tech.abra.glyphstudio` targeting `36`).

---

## 3. Reference GitHub Repositories

Study these repositories first — they solve the hardest reverse-engineering and DSP problems for Nothing devices:

| Repository | URL | What to Study / Reuse |
| --- | --- | --- |
| **Official Glyph Developer Kit (GDK)** | https://github.com/Nothing-Developer-Programme/Glyph-Developer-Kit | Local `com.nothing.ketchum` `.aar`, `GlyphManager`, `GlyphFrame.Builder`, `Common.is25111()`, `DEVICE_25111`, sample app & ADB debug guide |
| **Official Glyph Matrix Kit** | https://github.com/Nothing-Developer-Programme/GlyphMatrix-Developer-Kit | Reference only if you later add Phone (4a) Pro (13×13) or Phone (3) (25×25) support |
| **Better Nothing Music Visualizer (BNMV)** | https://github.com/Aleks-Levet/better-nothing-music-visualizer | Real-time **FFT** pipeline (20 ms window @ 60 FPS / 16.666 ms frames), `MediaProjection` + `AudioPlaybackCapture` + mic capture, Glyph + haptics + flashlight sync |
| **GlyphBarComposer-4a (GB4Aura)** | https://github.com/BhuvaneshwarMarri/GlyphBarComposer-4a | Open-source **Phone (4a)-specific** Kotlin + Jetpack Compose + MVVM + Room + Nothing Glyph SDK app with Music Studio (FFT, Peak Detection, Spectral Flux, BPM Grid), Composer V1/V2, Pattern Lab, Live Preview, and Battery Sync |
| **Custom Nothing Glyph Tools** | https://github.com/SebiAi/custom-nothing-glyph-tools | Exact `.ogg` Vorbis metadata spec (`AUTHOR`, `CUSTOM1`, `CUSTOM2`, `COMPOSER`, `TITLE`, `ALBUM`), zlib + Base64 CSV encoding, 12-bit `0..4095` scale, `GlyphModder.py` |
| **GlyphVisualizer** | https://github.com/SebiAi/GlyphVisualizer | Desktop Qt6 composition player — great for validating `.ogg` files you export |
| **Glyphify v1** | https://github.com/Fr4nKB/Glyphify-v1 | Open-source Android app with automatic "Glyphifier" audio-to-ringtone generator and battery/notification utilities |
| **Better Nothing Glyph Composer** | https://github.com/Krishnagopal-Sinha/better-nothing-glyph-composer | Open-source web timeline editor UX and composition export logic |
| **Glyph Studio (community playground)** | https://github.com/SyedAhkam/glyph-studio | Open-source mobile Glyph playground patterns |
| **MissingCore/Music** | https://github.com/MissingCore/Music | Nothing-inspired Android UI styling and widget design |
| **Font Reference (see §5.2)** | https://github.com/xeji01/nothingfont and https://github.com/spike0en/nothing_archive | Community archives for reference; **prefer open-source Google Fonts equivalents** if you plan to publish/share your app |

---

## 4. Recommended Tech Stack

| Layer | Recommended Choice | Notes |
| --- | --- | --- |
| Language / UI | **Kotlin + Jetpack Compose + Material 3** | Easiest way to build crisp OLED monochrome UI, custom Canvas Glyph Bar previews, waveforms, and switchable themes |
| Min / Target SDK | `minSdk = 29` (or `32` to match `tech.abra.glyphstudio`), `targetSdk = 36` or `37` | Your Phone (4a) runs **Android 17 (API 37) / Nothing OS 5.0** |
| Async & State | **Kotlin Coroutines + `StateFlow` / MVVM** | Keep DSP + hardware I/O on `Dispatchers.Default` / dedicated high-priority thread |
| Persistence | **Jetpack DataStore (Preferences)** + **Room** | DataStore for theme/visualizer settings; Room for saved custom ringtones, presets, and contact mappings |
| DI | **Hilt** (or lightweight manual DI container) | Clean separation between real hardware controller and emulator mock renderer |
| Glyph SDK | Local `.aar` from `Glyph-Developer-Kit` in `app/libs/` | Not published on Maven Central/JitPack by default |
| Audio Decoding | Android **`MediaExtractor` + `MediaCodec`** | Zero extra APK size to decode MP3/AAC/WAV/FLAC/M4A into 16-bit PCM |
| Audio FFT / DSP | **JTransforms** (pure JVM) or custom Radix-2 Cooley-Tukey FFT in Kotlin | 1024- or 2048-sample FFT with Hann window at 44.1/48 kHz runs well under 1 ms per frame |
| `.ogg` Vorbis Encoding | **Maintained FFmpegKit fork** (e.g., `dev.ffmpegkit-maintained` `audio` or `full` artifact — check latest version) **or** minimal Android NDK `libogg` + `libvorbis` JNI build | **Do NOT use archived `com.arthenica:ffmpeg-kit-*`** (retired in 2025, breaks on Maven Central and 16 KB page-size devices). If compiling natively via NDK, pass `-Wl,-z,max-page-size=16384` for Android 15/16+ compliance |
| Widgets | **Jetpack Glance** (or classic `AppWidgetProvider` + `RemoteViews`) | Glance lets you build crisp 1×1 to 3×3 Nothing-style widgets quickly |
| Quick Settings | **`android.service.quicksettings.TileService`** | Toggle Live Mode / Party Mode / Off straight from notification shade |
| Haptics | Android **`VibratorManager` + `VibrationEffect`** | Phone (4a) reports **`supportedPrimitives = []`**; use `createPredefined` (`CLICK`, `DOUBLE_CLICK`, `TICK`, `THUD`, `POP`, `HEAVY_CLICK`) or `createWaveform(timings, amplitudes, -1)` (amplitude `0..255` supported) |

---

## 5. Theme & Design System (Matching Nothing OS + GLYPH Studio)

To reproduce the exact visual identity you like without lifting proprietary assets or APKs, implement **three switchable themes** behind a single `ThemeMode` enum (`NOTHING`, `GLYPH_STUDIO`, `MATERIAL`) stored in DataStore, defaulting to **`NOTHING`**.

### 5.1 Color Palette (Exact Hex Tokens)

#### Theme 1: `NOTHING` *(Default — signature Nothing OS OLED aesthetic)*

| Token | Hex | Usage |
| --- | --- | --- |
| `Background` | `#000000` | True OLED black root canvas |
| `Surface1` | `#0D0D0D` | Cards, bottom sheets, top/bottom bars |
| `Surface2` | `#1A1A1A` | Elevated panels, selected chips, sliders track |
| `BorderSubtle` | `#1C1C1C` | Hairline row separators |
| `BorderStrong` | `#2E2E2E` | Crisp 1dp structural card/button outlines *(no drop shadows)* |
| `TextPrimary` | `#FFFFFF` | Headings, active labels, active icons |
| `TextSecondary` | `#999999` | Subtitles, descriptions (alt: `#B1B3B3`) |
| `TextMuted` | `#555555` | Disabled states, inactive ticks |
| `AccentRed` | `#D71921` | **Nothing Red** (`rgb(215, 25, 33)`) — strictly reserved for Live/REC badge dot, playhead needle, destructive actions, active status indicator, and the Phone (4a) red bottom LED preview |
| `LedOff` | `#1E1E1E` | Inactive mini-LED dot fill inside Phone (4a) preview |
| `LedOn` | `#FFFFFF` | Active mini-LED dot fill (alpha/radial glow scaled by `0..4095`) |

#### Theme 2: `GLYPH_STUDIO` *(Studio / dark audio-editor aesthetic)*

- Root canvas: `#0B0C10` (deep slate black)
- Surface 1: `#14151F`, Surface 2: `#1E202B`, Border: `#2A2D3D`
- Primary text: `#F5F6FA`, Secondary: `#9AA0B4`
- Accent: `#FFFFFF` for waveforms/active LEDs + `#D71921` playhead/REC indicator (or subtle cool white `#E6EAF2` glow)

#### Theme 3: `MATERIAL` *(Material You dynamic theme)*

- Android 12+: `dynamicDarkColorScheme(context)` / `dynamicLightColorScheme(context)`
- Fallback on older APIs: standard M3 dark monochrome scheme

### 5.2 Typography System

Nothing OS pairs three font roles. Keep proprietary brand fonts strictly optional and prefer **open-source Google Fonts** if redistributing:

| Role | Official Nothing OS Font (reference) | Recommended Open-Source Equivalent | Specs |
| --- | --- | --- | --- |
| **Display / Hero / Section Titles** | `Ndot-55` / `Ndot-57` | **`DotGothic16`** or **`Silkscreen`** (Google Fonts) | Use only at **`≥ 22–24sp`**, uppercase, slight tracking (`0.04em`), e.g. `LIVE`, `STUDIO`, `LIBRARY`, `12:45`, `94%` |
| **UI Headings & Body** | `NType-82` | **`Space Grotesk`** or **`Inter`** | Regular (400) & Medium (500), 14–18sp, high legibility |
| **Technical Metadata** | `Lettera Mono LL` | **`Space Mono`** or **`JetBrains Mono`** | `fontFeatureSettings = "tnum"` (tabular numerals) for timestamps (`00:14.230`), Hz ranges, BPM, brightness (`4095`), and zone IDs (`A1`–`A6`) |

> [!TIP]
> Avoid using dot-matrix fonts for body text or small labels (< 20sp) — they hurt readability. Reserve dot-matrix strictly for display titles, big numeric readouts, and widget headers.

### 5.3 Visual Language & Component Rules

- **Zero soft shadows**: Communicate depth strictly through `#000000` → `#0D0D0D` → `#1A1A1A` stepping + crisp **`1dp` solid `#2E2E2E` borders**.
- **Corner geometry**: Large rounded pill/capsule corners (`RoundedCornerShape(24.dp)` or `CircleShape` for buttons/switches) mixed with technical sharp hairlines for waveforms and timelines.
- **Dot-grid background texture**: Subtle 2–3% opacity radial dot matrix behind the Live Visualizer stage and Phone (4a) hardware preview.
- **Nothing-style toggle switch**: Stadium pill track (`#1A1A1A` off / `#FFFFFF` on) with solid circular thumb (`#999999` off / `#000000` on), plus optional `#D71921` tiny indicator dot for active background services.
- **Hardware-accurate Phone (4a) Preview Card**: Custom Compose `Canvas` drawing the rear outline + camera pill silhouette + vertical **Glyph Bar** of **6 white 3×3 mini-LED squares (`A1`–`A6`)** + **1 bottom red square**, rendered in real time at 60 FPS with proportional white bloom/glow.
- **Bottom Navigation Bar** (4 minimal icon+dot tabs in a floating pill or pure `#000000` bar with `1dp` top hairline):
  1. **Live** — Real-time visualizer & Party Mode
  2. **Studio** — Import audio, trim, generate `.ogg` & haptics
  3. **Library** — Saved compositions, preview, assign ringtone / contact
  4. **Tools / Settings** — Theme switcher, hardware calibration, widgets, optional Bonus Toolkit (§9)

### 5.4 Wireframe Sketch (Core Screens)

```text
+-----------------------------------+   +-----------------------------------+
|  GLYPH STUDIO            [REC ●]  |   |  STUDIO                  [EXPORT] |
|  PHONE (4a) · 25111               |   |  "Track_Name.mp3"       00:28.400 |
+-----------------------------------+   +-----------------------------------+
|   · · · · · · · · · · · · · · ·   |   |   ┌───────────────────┐  ┌─────┐  |
|   ·      ┌───────────┐        ·   |   |   │  6-ZONE PREVIEW   │  │ [ ] │  |
|   ·      │ [:::][:::][:::] A1 │   |   |   │  (synced scrub)   │  │ ... │  |
|   ·      │ [:::][:::][:::] A2 │   |   |   └───────────────────┘  │ [■] │  |
|   ·      │ [:::][:::][:::] A3 │   |   +-----------------------------------+
|   ·      │ [:::][:::][:::] A4 │   |   |  [◄  |||||■|||||||||||  ►]        |
|   ·      │ [:::][:::][:::] A5 │   |   |  Zoom: [1x][2x][4x][8x]  00:05.2  |
|   ·      │ [:::][:::][:::] A6 │   |   |  Start: 00:03.100  Len: 15.0s     |
|   ·      │ [RED SQUARE]       │   |   +-----------------------------------+
|   ·      └───────────┘        ·   |   |  PRESET:  (Bars)(Wave)(Pulse)(Beat|
|   · · · · · · · · · · · · · · ·   |   |  [●] Synced Haptics   Intensity   |
+-----------------------------------+   |  [====●------]  Sensitivity       |
|  SOURCE:  ( SYSTEM )  (  MIC  )   |   |  [=======●---]  Smoothness        |
|  PRESET:  [Bars][Wave][Pulse][Eq] |   +-----------------------------------+
|  SENSITIVITY    [======●----] 68% |   |  [ ▶ PREVIEW ]   [ ✦ GENERATE ]   |
|  BRIGHTNESS     [=========●-] 85% |   +-----------------------------------+
|  [  ●  START LIVE MODE  ]         |   | (Live) [Studio] (Library) (More)  |
+-----------------------------------+   +-----------------------------------+
| [Live] (Studio) (Library) (More)  |
+-----------------------------------+
```

---

## 6. App Architecture & Suggested Package Layout

```text
com.yourname.glyphstudio/
├── GlyphStudioApp.kt                 // Initializes DataStore, Room, GlyphController
├── data/
│   ├── prefs/SettingsRepository.kt   // ThemeMode, preset, brightness, AGC, haptics
│   ├── db/AppDatabase.kt             // Room DB: GeneratedTrackEntity, PresetEntity
│   └── media/MediaStoreExporter.kt   // Saves .ogg to Ringtones/Compositions & Notifications
├── glyph/
│   ├── GlyphController.kt            // Interface: connect(), setZones(FloatArray), clear(), release()
│   ├── Phone4aGlyphController.kt     // Wraps Nothing GDK GlyphManager + DEVICE_25111
│   ├── MockGlyphController.kt        // No-op + emits StateFlow for Emulator / UI preview
│   └── GlyphStateBus.kt              // Shared StateFlow<FloatArray(6)> + redLed state @ 60 FPS
├── audio/
│   ├── capture/
│   │   ├── PlaybackAudioSource.kt    // MediaProjection + AudioPlaybackCaptureConfiguration
│   │   └── MicAudioSource.kt         // AudioRecord (Party Mode)
│   ├── decode/AudioDecoder.kt        // MediaExtractor + MediaCodec -> PCM FloatArray
│   ├── dsp/
│   │   ├── FftAnalyzer.kt            // Hann window + 1024/2048 FFT -> magnitudes
│   │   ├── BandMapper.kt             // Log-spaced 6-band mapping (A1..A6) + AGC
│   │   ├── BeatDetector.kt           // Spectral flux + adaptive threshold
│   │   └── VisualizerEngine.kt       // Preset math -> 6 zone values [0..1] + gamma -> [0..4095]
│   └── export/
│       ├── OggCompositionWriter.kt   // zlib+Base64 CSV + Vorbis tags + FFmpeg/libvorbis mux
│       └── HapticPatternGenerator.kt // Converts frame peaks -> VibrationEffect timings/amplitudes
├── service/
│   ├── LiveVisualizerService.kt      // ForegroundService (mediaProjection | microphone)
│   └── NotificationTriggerService.kt // Optional fallback NotificationListenerService
├── integration/
│   ├── RingtoneAssigner.kt           // Default ringtone / per-contact CUSTOM_RINGTONE
│   ├── GlyphQsTileService.kt         // Quick Settings tile
│   └── GlyphWidget.kt                // Resizable 1×1–3×3 Glance widget
├── tools/                            // Optional Bonus Toolkit (§9)
│   ├── GlyphTorch.kt
│   ├── BatteryGlyphMonitor.kt
│   ├── FlipToTimerSensor.kt
│   ├── GlyphCompass.kt
│   ├── GlyphPianoEngine.kt
│   └── GlyphDice.kt
└── ui/
    ├── theme/                        // Color.kt, Type.kt, Theme.kt (3 switchable modes)
    ├── components/                   // Phone4aPreviewCanvas, WaveformTrimmer, DotGridBg, NothingSwitch
    └── screens/                      // LiveScreen, StudioScreen, LibraryScreen, SettingsScreen, ToolsScreen
```

> [!TIP]
> Having a `GlyphController` interface with both `Phone4aGlyphController` and `MockGlyphController` lets you build and polish 90% of the UI, audio DSP, waveform trimmer, and presets on any Android emulator before touching real hardware.

---

## 7. Nothing Glyph Developer Kit (GDK) Setup

1. **Clone/download the official SDK** from https://github.com/Nothing-Developer-Programme/Glyph-Developer-Kit and locate the `.aar` file.
2. **Copy the `.aar`** into `app/libs/` and add to `app/build.gradle.kts`:
   ```kotlin
   dependencies {
       implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.aar"))))
   }
   ```
3. **Configure `AndroidManifest.xml`**:
   ```xml
   <uses-permission android:name="com.nothing.ketchum.permission.ENABLE" />

   <application ...>
       <!-- Keep NothingKey meta-data for compatibility across Nothing OS versions.
            Use "test" while developing locally. -->
       <meta-data
           android:name="NothingKey"
           android:value="test" />
   </application>
   ```
   *(Per the official GDK docs, Android 16+ relaxed strict production API key enforcement, though keeping the `NothingKey` metadata tag is still strongly recommended.)*
4. **Enable Glyph debugging on your Phone (4a)** over ADB (for local dev with `NothingKey="test"`):
   ```bash
   adb shell settings put global nt_glyph_interface_debug_enable 1
   ```
5. **Follow the strict `GlyphManager` lifecycle**:
   ```kotlin
   val manager = GlyphManager.getInstance(context)
   // 1. Initialize in Service/Application entry
   manager.init(object : GlyphManager.Callback {
       override fun onServiceConnected(name: ComponentName?) {
           if (Common.is25111()) {
               manager.register(Glyph.DEVICE_25111) // Verify exact constant in .aar
               manager.openSession()
           }
       }
       override fun onServiceDisconnected(name: ComponentName?) { /* mark disconnected */ }
   })

   // 2. Render frames (verify exact method signatures for DEVICE_25111 in .aar):
   //    GlyphFrame.Builder -> buildChannel(index) / buildPeriod() / buildInterval() / buildCycles()
   //    manager.toggle(frame) / manager.animate(frame) / manager.displayProgress(frame, progress)

   // 3. Always clean up on stop/destroy:
   manager.turnOff()
   manager.closeSession()
   manager.unInit()
   ```
6. **Hardware safety & throttling**:
   - Guard all calls against `NullPointerException` / `GlyphException` and disconnected service states.
   - Rate-limit hardware frame writes to ~30–60 FPS (every 16.67–33.3 ms) and **skip sending duplicate frames** when zone values haven't changed (huge battery savings during silence).
   - Provide a **Master Brightness Cap** slider (e.g., 20%–100%) since Phone (4a)'s Glyph Bar reaches high localized brightness.
   - Keep a **thermal/battery guard** option (auto-pause Live Mode below X% battery).

---

## 8. Feature-by-Feature Implementation Blueprint

### 8.1 Feature A — Live Audio Visualizer (`Live Mode` & `Party Mode`)

#### Audio Capture Modes
1. **System Audio ("Live Mode")**:
   - Request `MediaProjectionManager.createScreenCaptureIntent()` (Android requires user consent per session).
   - Build `AudioPlaybackCaptureConfiguration.Builder(mediaProjection)` matching `USAGE_MEDIA`, `USAGE_GAME`, and `USAGE_UNKNOWN`.
   - Start an `AudioRecord` at **48 kHz** (or 44.1 kHz), mono, `ENCODING_PCM_16BIT` (or `ENCODING_PCM_FLOAT`).
   - **DRM / Opt-out caveat**: Apps that declare `ALLOW_CAPTURE_BY_NONE` (some DRM music/video streams) produce silence via `AudioPlaybackCapture`. Detect sustained zeros and show a subtle banner suggesting switching to **Party Mode (Mic)**.
2. **Microphone ("Party Mode")**:
   - Request `RECORD_AUDIO` permission and read directly from `AudioRecord(MediaRecorder.AudioSource.MIC, ...)`.
   - Note: Android disables concurrent mic capture in some phone-call states — handle gracefully.

#### Background & Screen-Off Operation
- Run audio capture + DSP + Glyph writes inside **`LiveVisualizerService`** (`ForegroundService`).
- Declare exact Android 14+/15+/16+ foreground service types:
  ```xml
  <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
  <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION" />
  <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MICROPHONE" />
  <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />

  <service
      android:name=".service.LiveVisualizerService"
      android:foregroundServiceType="mediaProjection|microphone"
      android:exported="false" />
  ```
  - On start, pass only the active `foregroundServiceType` flag matching the selected source (`FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION` or `FOREGROUND_SERVICE_TYPE_MICROPHONE`).
  - Include a persistent notification with **Pause / Resume / Switch Preset / Stop** actions.
  - Prompt optionally for **Ignore Battery Optimizations** so Nothing OS doesn't kill the service when the screen turns off.
  - Test early on your Phone (4a) whether the Ketchum Glyph session stays alive with the screen locked/off!

#### Real-Time DSP Pipeline (60 FPS / 16.666 ms Pacing)
Follow the architecture proven in **`better-nothing-music-visualizer`**:
1. **Ring Buffer**: Collect PCM samples continuously; on every 16.666 ms tick (60 Hz), snapshot the most recent **1024 samples** (~21.3 ms @ 48 kHz; or 2048 for finer bass resolution).
2. **Windowing**: Multiply by a **Hann window** to prevent spectral leakage.
3. **FFT**: Compute magnitude spectrum `|X[k]|`.
4. **6-Band Log-Spaced Mapping** (matched to Phone (4a)'s 6 white Glyph Bar squares `A1`–`A6`):
   - `A6` (bottom): **Sub-Bass / Kick** (20–80 Hz)
   - `A5`: **Bass** (80–200 Hz)
   - `A4`: **Low-Mid** (200–500 Hz)
   - `A3`: **Mid / Vocals** (500–1,500 Hz)
   - `A2`: **High-Mid / Presence** (1,500–4,500 Hz)
   - `A1` (top): **Treble / Air** (4,500–16,000 Hz)
   *(Add a toggle to invert top-to-bottom so bass can sit on top or expand from center!)*
5. **Auto-Gain Control (AGC) + Noise Gate**:
   - Track a slowly decaying peak floor per band so quiet songs still animate nicely while loud drops don't clip to solid white.
   - Multiply by user **Sensitivity** slider; zero out values below noise gate threshold.
6. **Asymmetric Attack/Decay Smoothing**:
   - Fast attack (`α_up ≈ 0.65`) so hits snap instantaneously; slower decay (`α_down ≈ 0.18–0.30`) for fluid falloff.
7. **Beat Detection (Spectral Flux)**:
   - Sum positive magnitude increases across bass/mid bins (`max(0, curr[k] - prev[k])`).
   - Trigger beat flag when flux exceeds `movingAverage * multiplier` (with ~140 ms cooldown).
8. **Perceptual Gamma Correction**:
   - LEDs look linear-bright too early: apply `out = pow(val.coerceIn(0f, 1f), gamma)` (default `gamma ≈ 2.0f`), then scale to hardware range (`0..4095` or verified SDK range) and apply Master Brightness cap.

#### Visualization Presets (Adapted for Phone (4a)'s 6-Segment Bar)
1. **EQ Bars** — Direct 6-band frequency mapping across `A1`–`A6`
2. **VU Meter (Bottom-Up)** — Total RMS energy fills `A6 → A1` like a classic level meter with peak-hold dot
3. **Center-Out Pulse** — Bass blooms outward from `A3/A4` → `A2/A5` → `A1/A6`
4. **Beat Wave / Ripple** — Every detected beat spawns a traveling pulse down or up the bar
5. **Strobe Drop** — Full-bar flash on strong kicks/transients with exponential decay
6. **Dual Split** — Top half (`A1`–`A3`) tracks treble/melody, bottom half (`A4`–`A6`) tracks bass/kick
7. **Ambient Breathe** — Slow organic glow modulated by RMS energy (ideal for chill listening)
8. **Synced Haptics Toggle** — Optional crisp `VibrationEffect` tick/thud fired on strong beats (with strength slider & screen-face-down option)

*(Optional future extension: if you ever test on a Phone (4a) Pro / Phone (3), add a `MatrixVisualizerRenderer` strategy implementing 2D bars, radial ring, waveform, and spectrum circle over `13×13` / `25×25`.)*

---

### 8.2 Feature B — Audio-to-Glyph Ringtone & Notification Generator (`.ogg`)

#### Step-by-Step Pipeline
1. **Import Audio**: Use Android Storage Access Framework (`ActivityResultContracts.OpenDocument`, MIME `audio/*`) so no broad storage permission is required.
2. **Decode to PCM**: `MediaExtractor` + `MediaCodec` → resample/downmix to mono float PCM (also compute a downsampled peak envelope array for the UI waveform trimmer — e.g., 100 peaks/sec).
3. **Interactive Waveform Trimmer**:
   - Canvas waveform with draggable start/end handles.
   - Pinch-to-zoom + quick zoom buttons (`1×`, `2×`, `4×`, `8×`) for surgical trimming.
   - Duration presets (e.g., `3s` notification, `10s`, `15s`, `30s`, `Full`).
   - Audio preview playback synchronized with the playhead AND live virtual/hardware Glyph Bar preview.
   - Optional short fade-in / fade-out (e.g., 200 ms) to avoid clicks.
4. **Offline Frame Generation (Faster-Than-Realtime)**:
   - Run the **exact same `FftAnalyzer` + `BandMapper` + `BeatDetector` + preset engine** across the trimmed PCM at **16.666 ms step intervals (60 Hz)**, producing a list of `IntArray` rows with values in `0..4095`.
   - Support quick regeneration when user tweaks Preset, Sensitivity, Smoothness, or Brightness without re-decoding audio.
   - Optionally generate a **synced haptic sequence** (`HapticPatternGenerator`: convert beat onset timestamps & intensities into vibration pulse events).
5. **`.ogg` Vorbis Metadata Container Export** *(per `SebiAi/custom-nothing-glyph-tools`)*:
   - Encode the trimmed audio into **Ogg Vorbis** (`.ogg`).
   - Compute the **CSV lighting sequence** (1 row per ~16.666 ms tick, comma-separated `0..4095` integers, `\r\n` or `\n` — verify exact delimiter/trailing comma against `custom-nothing-glyph-tools`!).
   - Compress CSV bytes with **zlib (`Deflater(Deflater.BEST_COMPRESSION)`)**, then **Base64-encode** (no line wraps).
   - Write these **Vorbis comment tags** into the `.ogg` container:
     - `TITLE`: Composition display title *(stock Composer relies on filename)*
     - `ALBUM`: Sound pack / app label (e.g., `GlyphStudio`)
     - `AUTHOR`: Base64(zlib(CSV light sequence))
     - `COMPOSER`: Target phone model metadata matching `CUSTOM2`
     - `CUSTOM1`: Haptic/secondary encoded stream (inspect a real Phone (4a) composition!)
     - `CUSTOM2`: Column/zone count for the target device:
       - Known historical values from `custom-nothing-glyph-tools`:
         - Phone (1): `5`
         - Phone (2): `33`
         - Phone (2a) / (2a) Plus: `26`
         - Phone (3a) / (3a) Pro: `36`
       - **Phone (4a) (`25111`): VERIFY FIRST!**

> [!WARNING]
> **Mandatory Day-1 Check Before Coding the Exporter (No Glyph Composer Needed):**
> Since Phone (4a) / Nothing OS 5.0 does not ship with `com.nothing.glyph.composer`, grab any Phone (4a)-compatible `.ogg` from **`glyphtones.firu.dev`** (or check how **`BhuvaneshwarMarri/GlyphBarComposer-4a`** exports/plays compositions) and inspect its Vorbis tags (`ffprobe -v quiet -print_format json -show_format sample.ogg` or `GlyphModder.py` from `custom-nothing-glyph-tools`). Confirm:
> - Exact `CUSTOM2` value (is Phone (4a) `6`, `54`, or something else?)
> - Exact `COMPOSER` string (e.g., `v1-Phone (4a)` or codename)
> - Whether `CUSTOM1` is required or holds haptic/extra LED data
> - Whether Phone (4a)'s stock ringtone picker reads embedded Glyph tags from `Ringtones/Compositions/` directly (without Glyph Composer installed)

6. **Save & Assign**:
   - Write `.ogg` via `MediaStore.Audio.Media`:
     - Ringtones: `Environment.DIRECTORY_RINGTONES + "/Compositions"` (`IS_RINGTONE = 1`)
     - Notifications: `Environment.DIRECTORY_NOTIFICATIONS` (`IS_NOTIFICATION = 1`)
   - For **default ringtone/notification**: request `ACTION_MANAGE_WRITE_SETTINGS`, then call `RingtoneManager.setActualDefaultRingtoneUri(...)`.
   - For **per-contact ringtone**: let the user pick a contact via `Intent(Intent.ACTION_PICK, ContactsContract.Contacts.CONTENT_URI)` (avoids `READ_CONTACTS` spam) and update `ContactsContract.Contacts.CUSTOM_RINGTONE` (requires `WRITE_CONTACTS`).
   - Also expose **Share / Export `.ogg`** via `FileProvider` so users can manually import into stock Glyph Composer or preview in `GlyphVisualizer`.
   - **Bonus fallback**: If stock Phone (4a) OS ignores custom `.ogg` Glyph metadata for notifications, offer an optional `NotificationListenerService` + `TelephonyCallback` mode that plays your saved animation directly via `GlyphManager` when that contact/app notifies!

---

### 8.3 Feature C — Quick Settings Tile & Resizable Widgets

- **Quick Settings Tile (`GlyphQsTileService`)**:
  - Single tap: toggles Live Mode (or cycles Off → System → Mic → Off).
  - Subtitle shows active preset name (`EQ Bars` / `Beat Wave`).
  - Long-press (`ACTION_QS_TILE_PREFERENCES`): opens the app directly to `LiveScreen`.
  - Provide icon matching Nothing's crisp monochrome stroke style.
- **Home Screen Widgets (1×1, 2×1, 2×2, 3×2, 3×3)**:
  - **1×1**: Circular Nothing-style toggle button (pure `#000000` circle, `#2E2E2E` ring, `#D71921` dot when active).
  - **2×1 / 3×1**: Toggle button + preset label + live mini 6-bar preview.
  - **2×2 / 3×3**: Dot-matrix header (`GLYPH`), active mode (`MIC` / `SYS`), mini Phone (4a) vertical bar indicator, preset quick-cycle buttons, and red live dot.
  - Support Nothing OS home-screen styling natively (pure black / `#0D0D0D` or translucent dark + white/red accents).

---

## 9. Optional Bonus Toolkit Module (From *Glyph Studio Pro* / `com.electronprojects.glyphstudio`)

If you also want the utility tools from *Glyph Studio Pro* alongside audio visualization & ringtones, each one is very quick to build on Phone (4a)'s 6-segment Glyph Bar:

| Tool | Phone (4a) Mapping (`A1`–`A6`) | Implementation Notes |
| --- | --- | --- |
| **Glyph Torch** | All 6 white squares `A1`–`A6` at configurable brightness | Instant soft fill light (gentler than camera flash); add Quick Settings tile & brightness slider |
| **Battery Indicator** | Meter across `A6 → A1` (each square ≈ 16.7%) | Read `BatteryManager` sticky broadcast; trigger on shake/flip or quick button |
| **Charging Indicator** | Filling pulse from bottom `A6` up to current % | `ACTION_POWER_CONNECTED` / `BatteryManager`; subtle breathing cap LED while charging |
| **Glyph Compass** | Directional alignment sweep across `A1`–`A6` | `TYPE_ROTATION_VECTOR` sensor; narrow brightest square converges on North (`0°`) |
| **Flip-to-Timer** | Countdown bar draining `A1 → A6` | User sets duration → `TYPE_ACCELEROMETER` + `TYPE_PROXIMITY` detects face-down → runs countdown & pulses on completion |
| **Glyph Piano Bar** | 6-key vertical touch keyboard (`A1`–`A6`) | Synthesize simple sine/piano tones (`SoundPool` or `AudioTrack`) + light corresponding square instantly |
| **Glyph Dice (1–6)** | Rolls 1–6 lit squares with tumble animation | Tap button or shake (`TYPE_ACCELEROMETER` threshold) → plays roll animation → settles on `1..6` squares |

---

## 10. Permissions & Modern Android Gotchas

| Permission / Mechanism | Why Needed | Gotcha to Handle |
| --- | --- | --- |
| `com.nothing.ketchum.permission.ENABLE` | Access Glyph SDK | Also needs `NothingKey` metadata & ADB debug flag during dev |
| `RECORD_AUDIO` | Party Mode (mic visualizer) | Runtime request + rationale sheet |
| `MediaProjection` consent | System audio capture (`AudioPlaybackCapture`) | Android 14+ requires re-prompting every capture session; handle user cancel gracefully |
| `FOREGROUND_SERVICE_MEDIA_PROJECTION` / `MICROPHONE` | Background & screen-off Live Mode | Must match the active capture source; call `startForeground()` immediately with matching type |
| `POST_NOTIFICATIONS` | Persistent FGS control notification | Android 13+ runtime prompt |
| `WRITE_SETTINGS` | Set default ringtone/notification | Special system settings intent (`ACTION_MANAGE_WRITE_SETTINGS`) |
| `WRITE_CONTACTS` | Assign per-contact custom ringtone | Pair with `ACTION_PICK` so you don't need broad `READ_CONTACTS` |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Prevent OS killing screen-off visualizer | Keep optional with clear explanation |
| **DRM Audio Opt-Out** | `ALLOW_CAPTURE_BY_NONE` blocks internal capture | Show clear UI hint to switch to Party Mode (mic) |
| **16 KB Page Size (Android 15/16+)** | Native `.so` libraries must be 16 KB aligned | Avoid old/archived `ffmpeg-kit`; use maintained fork or compile `libvorbis` with `-Wl,-z,max-page-size=16384` |

---

## 11. Step-by-Step Build Roadmap

Work through these phases in order — each phase has a clear milestone before moving on:

### Phase 0 — Environment & Hardware Verification *(Day 1)*
- [ ] Clone `Nothing-Developer-Programme/Glyph-Developer-Kit` and inspect the `.aar` API for `DEVICE_25111` (channels, brightness range, `displayProgress`, red square availability).
- [ ] Enable ADB debug on your Phone (4a): `adb shell settings put global nt_glyph_interface_debug_enable 1`.
- [ ] Create one short test composition in Nothing's stock **Glyph Composer** app, pull the `.ogg`, and inspect `CUSTOM2`, `COMPOSER`, `AUTHOR`, and `CUSTOM1` tags.
- [ ] Create a new Android Studio Kotlin + Jetpack Compose project (`minSdk 29`, `targetSdk 35/36`).

### Phase 1 — Design System & Virtual Phone (4a) Preview
- [ ] Set up `DotGothic16`/`Silkscreen` + `Space Grotesk` + `Space Mono` fonts in `res/font/`.
- [ ] Implement `Color.kt`, `Type.kt`, `Theme.kt` for all 3 modes (`NOTHING`, `GLYPH_STUDIO`, `MATERIAL`) + DataStore persistence.
- [ ] Build `DotGridBackground`, `NothingSwitch`, pill buttons, hairline cards, and **`Phone4aPreviewCanvas`** (6 white 3×3 squares + 1 bottom red square with intensity glow).
- [ ] **Exit check**: All 4 tabs render cleanly in OLED monochrome with smooth fake test animations on the virtual Glyph Bar.

### Phase 2 — Real Hardware Integration (`GlyphController`)
- [ ] Add GDK `.aar` to `app/libs/`, manifest permission, and `NothingKey="test"`.
- [ ] Implement `GlyphController` + `MockGlyphController` + `Phone4aGlyphController` with safe lifecycle and frame deduplication.
- [ ] Build a hidden/settings **Hardware Test Panel** with 6 manual sliders (`A1`–`A6`), Brightness Cap, All-On/All-Off, and chase animation.
- [ ] **Exit check**: Sliders smoothly dim every square on your physical Phone (4a) Glyph Bar and cleanly shut off on exit.

### Phase 3 — DSP Engine & Live Visualizer (Mic First, Then System Audio)
- [ ] Implement `FftAnalyzer` (Hann + FFT), `BandMapper` (6 log bands + AGC + smoothing + gamma), `BeatDetector`, and all 7 presets.
- [ ] Wire `MicAudioSource` → `VisualizerEngine` → `GlyphStateBus` → hardware + preview canvas.
- [ ] Wrap in `LiveVisualizerService` (`ForegroundService`) with notification controls.
- [ ] Add `PlaybackAudioSource` (`MediaProjection` + `AudioPlaybackCapture`) + DRM-silence detector banner.
- [ ] Test **screen off / locked** behavior & battery optimization prompt on Phone (4a).
- [ ] **Exit check**: Music plays from Spotify/local player or room speakers → physical Glyph Bar syncs tightly at ~60 FPS with screen off and zero UI jank.

### Phase 4 — Audio Import, Waveform Trimmer & Studio Preview
- [ ] Implement SAF `OpenDocument` import + `MediaExtractor`/`MediaCodec` PCM decoder.
- [ ] Build zoomable `WaveformTrimmer` with start/end handles, fade controls, and live playhead.
- [ ] Run offline `VisualizerEngine` across trimmed PCM → cache 60 FPS frame array + preview playback (audio + virtual + real Glyph Bar simultaneously).
- [ ] Implement `HapticPatternGenerator` with synchronized haptic test playback.
- [ ] **Exit check**: Import any MP3, trim to 15s, change preset/sensitivity, preview audio + LEDs + haptics in tight sync.

### Phase 5 — `.ogg` Exporter, Library & Ringtone Assignment
- [ ] Integrate maintained `ffmpegkit-maintained` (or minimal NDK `libogg`+`libvorbis` JNI).
- [ ] Implement `OggCompositionWriter` using the exact `CUSTOM2`/`COMPOSER`/`AUTHOR`/`CUSTOM1` schema verified in Phase 0.
- [ ] Save to `MediaStore` (`Ringtones/Compositions` & `Notifications`) and track metadata in Room DB.
- [ ] Validate exported `.ogg` round-trip using `custom-nothing-glyph-tools` / `GlyphVisualizer` **and** test importing into Nothing's stock Glyph Composer / Phone (4a) ringtone picker.
- [ ] Build `LibraryScreen` with play/preview, delete, share, set default ringtone/notification, and per-contact assign (`ACTION_PICK` + `CUSTOM_RINGTONE`).
- [ ] *(Fallback if Phone (4a) stock ringtones ignore custom `.ogg` metadata)*: add optional `NotificationListenerService` / call-state playback trigger.
- [ ] **Exit check**: Generated `.ogg` plays back audio + synced lights both in preview and as an actual ringtone/notification.

### Phase 6 — Quick Settings Tile & Home Screen Widgets
- [ ] Build `GlyphQsTileService` (Live / Party / Off toggle + long-press deep link).
- [ ] Build resizable Glance widgets (1×1, 2×1, 2×2, 3×3) styled after Nothing OS widgets.
- [ ] **Exit check**: Start/stop Live Mode straight from home screen or shade without opening the app.

### Phase 7 — Optional Bonus Toolkit (§9)
- [ ] Add Torch, Battery Bar, Charging Pulse, Compass, Flip-to-Timer, 6-Key Piano Bar, and Tap/Shake Dice under the Tools tab.

### Phase 8 — Polish, Profiling & Hardening
- [ ] Profile CPU/RAM/battery with Android Studio Profiler during 30-min Live Mode session.
- [ ] Test edge cases: phone call interruption, Bluetooth disconnect, silent tracks, DRM capture block, rotation, screen off, app force-kill (ensure LEDs turn off on crash/unbind!).
- [ ] Double-check R8/ProGuard keep rules for `com.nothing.ketchum.**` before building a release APK.

---

## 12. Verification & Testing Checklist

- **Unit tests (JVM)**:
  - `FftAnalyzer` with synthetic sine waves (e.g., 60 Hz lights `A6`, 1 kHz lights `A3`, 10 kHz lights `A1`).
  - `BeatDetector` with synthetic kick track at 120 BPM (expect ~2 beats/sec).
  - `OggCompositionWriter` round-trip test: Base64-decode → zlib-inflate `AUTHOR` tag → assert row count ≈ `duration_ms / 16.666`, column count matches verified Phone (4a) spec, all values in `0..4095`.
- **On-device Phone (4a) checks**:
  - Verify latency between speaker beat and LED flash (target < 50 ms perceived lag).
  - Verify LEDs immediately turn off when stopping Live Mode, closing the app, or pausing.
  - Verify `GlyphQsTileService` reflects actual service state after reboot/process death.
  - Verify release APK installs cleanly on Android 15/16+ (16 KB page-size check).

---

## 13. Legal & Attribution Notes

- Build this as an **independent personal/open-source app** — clearly state it is **not affiliated with, endorsed by, or sponsored by Nothing Technology Limited** (and avoid calling a published Play Store listing "Nothing ..." or copying the official app icon).
- Use **open-source fonts** (`DotGothic16` / `Silkscreen`, `Space Grotesk` / `Inter`, `Space Mono` / `JetBrains Mono`) rather than redistributing proprietary `Ndot` / `NType` / `Lettera Mono` font files extracted from firmware.
- Follow the license terms of Nothing's `Glyph-Developer-Kit` and every open-source reference repository you study or borrow code from.
- Zero ads, zero tracking, zero accounts — 100% offline local processing.
