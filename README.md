# Media Pulse Widget

A customizable Android home-screen media control widget and companion settings app built with **Kotlin**, **Jetpack Compose**, and **AppWidget RemoteViews**. Designed for phones, foldables, and wide-screen desktop Android environments (e.g., GooglebookOS).

---

## Features

- **Universal Media Control**: Play/Pause, Next, Previous, and configurable skip-forward/rewind (`10s`, `15s`, `30s`, `60s` or per-app defaults).
- **Per-Source Adapter Architecture**: Dedicated isolated adapters under `domain/adapters/` for:
  - **Spotify** (`com.spotify.music`)
  - **Libby** (`com.overdrive.mobile.android.libby`)
  - **Audible** (`com.audible.application`)
  - **YouTube** (`com.google.android.youtube`)
  - **Apple Music** (`com.apple.android.music`)
  - **Amazon Music** (`com.amazon.mp3`, `com.amazon.music`)
  - Plus a `GenericMediaSourceAdapter` for **Tidal**, **Qobuz**, **YouTube Music**, **Musicolet**, and any user-selected custom media apps.
- **One-Tap Background Source Switching & Wake Pipeline**: Switching sources pauses all other playing sessions and pre-warms the selected source in the background. Transport controls on inactive sources run a serialized background wake pipeline (`MediaBrowser` → `MediaSessionService` → targeted `ACTION_MEDIA_BUTTON` → app launch fallback only if all background paths fail).
- **Capability-Gated Shuffle & Like**: Opt-in Shuffle and Like/Heart buttons automatically hide when the active app does not support them.
- **Themes & Visual Customization**:
  - **System Default** (Material You dynamic color tokens)
  - **Dynamic** (active audio source brand palette)
  - **Album Art** (live palette extraction + optional blurred artwork backdrop)
  - **Monochrome Greyscale** (with desaturated cover art)
  - **Frosted Glass** (translucent glass rim & caustic glow)
  - **Custom Colors** (with Nord, Dracula, Sunset, Forest, and OLED Black presets)
  - Adjustable corner radius (`0dp`–`32dp`), backdrop opacity, section visibility/reordering, and lightweight 2-second partial progress updates (`AppWidgetManager.partiallyUpdateAppWidget`).
- **Companion Settings App**:
  - Responsive two-pane layout on wide screens (`>= 680dp`) with a pinned live widget preview, and a compact single-column layout on phones.
  - Segmented categories (**Appearance**, **Sources**, **Layout**, **Diagnostics**) including a read-only **Active Session Inspector** with one-tap debug report copy.
  - Built-in **Sleep Timer**, **Volume Slider** synced with `STREAM_MUSIC`, and **Audio Output Switcher**.

---

## Architecture

```text
app/src/main/java/com/droid/mediawidget/
├── data/           # SharedPreferences store, WidgetSettingsRepository, LiveMediaArtworkCache
├── domain/
│   ├── adapters/   # MediaSourceAdapter interface, GenericMediaSourceAdapter, 6 priority adapters, registry
│   └── ...         # MediaPlaybackController, AndroidMediaSystemBridge, InstalledMediaAppScanner
├── model/          # AudioSource, WidgetTheme, WidgetSettings, MediaTrackState, WidgetElement
├── service/        # MediaSessionListenerService, ActiveMediaSessionRegistry, SleepTimerManager, SystemVolumeObserver
├── ui/             # Jetpack Compose SettingsScreen, SettingsViewModel, LiveWidgetPreviewCard, DiagnosticsCard, etc.
└── widget/         # MediaControlWidgetProvider, WidgetVisualRenderer, FormFactorLayoutResolver
```

---

## Requirements & Setup

- **Android SDK**: `compileSdk = 36`, `targetSdk = 36`, `minSdk = 26`
- **JDK**: Java 17
- **Permissions**: Optional **Notification Access** (`BIND_NOTIFICATION_LISTENER_SERVICE`) for reading live `MediaSession` metadata, cover art, and session actions.

### Build & Test

1. Clone the repository and open it in Android Studio (or use the Gradle wrapper).
2. Ensure `local.properties` points to your local Android SDK (`sdk.dir=...`). Do **not** commit `local.properties` or signing keystores.
3. Run unit & Robolectric tests:
   ```bash
   ./gradlew testDebugUnitTest
   ```
4. Run Android Lint:
   ```bash
   ./gradlew lintDebug
   ```
5. Assemble a debug APK:
   ```bash
   ./gradlew assembleDebug
   ```

### Release Signing (Local Only)

Release signing reads `KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD` from environment variables or an untracked `local.properties` file. Never commit keystores (`*.jks`, `*.keystore`) or signing credentials to version control.
