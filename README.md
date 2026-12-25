# Light TV Launcher

Lightweight Android TV launcher for 1-2 GB RAM TVs. Kotlin + XML Views +
RecyclerView only: no Compose, no Flutter/React Native, no WebView, no ads,
no blur shaders, no infinite animations, no background polling.

Projectivy-style UX: horizontal category rows with a subtle D-pad focus
scale/border, minimal top bar (search / refresh / inputs / settings), and
granular settings for card size and custom scale, corner radius, title
visibility (always / on focus / hidden), focus elevation/glow, row and card
spacing, max apps per row, custom categories (create/rename/delete/reorder/
hide), hide/show apps, reorder apps inside a row (long-press or MENU on a
card), wallpaper source/interval/dimming scrim, launcher override,
autostart on boot, and the silent prayer widget location.

## Features

- **Rows & categories (Room):** Favorites, All Apps, Inputs plus unlimited
  custom categories. Sideloaded launchable APKs are discovered automatically
  (LEANBACK_LAUNCHER first, then LAUNCHER, deduped by package).
- **Inputs:** HDMI/AV/component/tuner tiles via `TvInputManager`, launched
  through the passthrough-input channel URI.
- **Home override (no root):** optional AccessibilityService filtering
  `KEYCODE_HOME`, gated by a settings toggle. The app also declares
  `HOME`/`DEFAULT`, so it can be chosen as the default Home app where the TV
  allows it. Some OEM TVs never deliver HOME to accessibility services; on
  those, default-Home selection is the working path.
- **Autostart:** `BOOT_COMPLETED` receiver launches this launcher or a
  user-chosen app. Android 10+ background-start restrictions and OEM policy
  can still block this on some TVs.
- **Wallpapers:** Wikimedia Commons (keyless) by default; optional Unsplash /
  Pexels with your own free API key entered in Settings. Rotation at
  6h / 12h / 24h via one inexact one-shot alarm plus a due-check on resume,
  manual refresh, or static solid dark. Images are downsampled to the exact
  display size (capped at 1080p), cached as a single JPEG on disk, decoded
  as RGB_565. Offline/rate-limit failure keeps the cached image or the solid
  dark background. A gradient + adjustable dimming scrim keeps tiles readable.
- **Silent prayer widget:** Fajr, Dhuhr, Asr, Maghrib, Isha plus a live
  "next prayer in Xh Ym" countdown. Default Al-Thuqbah / Al Khobar
  (26.26022, 50.20486, Asia/Riyadh), editable city/coordinates/time zone.
  Umm al-Qura calculation (Fajr 18.5 degrees, Isha = Maghrib + 90 min) is
  fully offline with a daily cache. **No audio, no adhan, no alarms** - there
  is no media/audio code in the app. The countdown ticks every 30s only while
  the launcher is in the foreground.

## Memory discipline

- One wallpaper bitmap at a time (RGB_565, exact display size, recycled on
  replace/destroy); 3 MB icon cache rasterised at card size; shared
  RecyclerView pool; item animators disabled; handler/executor/adapter/icon
  cache cleaned up in `onStop`/`onDestroy`; `largeHeap=false`; R8 minify +
  resource shrinking. Target: 40-60 MB PSS on a 1-2 GB TV (verify on your
  hardware, see QA_REPORT.md).

## Build

Requirements: JDK 17, Android SDK platform 34 + build-tools 34.0.0.
Gradle wrapper (8.14.3) is included; no local Gradle install is needed.

Low-memory build, tests and packaging as separate steps:

```bash
./gradlew :app:testDebugUnitTest --no-daemon --max-workers=1 \
  -Dorg.gradle.jvmargs="-Xmx1024m -XX:MaxMetaspaceSize=384m -XX:+UseSerialGC" \
  -Dkotlin.compiler.execution.strategy=in-process

./gradlew :app:assembleRelease --no-daemon --max-workers=1 \
  -Dorg.gradle.jvmargs="-Xmx1024m -XX:MaxMetaspaceSize=384m -XX:+UseSerialGC" \
  -Dkotlin.compiler.execution.strategy=in-process
# output: app/build/outputs/apk/release/app-release.apk
```

The same settings are in `gradle.properties` and in
`.github/workflows/build-apk.yml` (JDK 17, Android SDK 34), so GitHub
Actions can build the APK without local RAM limits: push to `main` or run
the workflow manually, then download the `app-release` artifact.

### Signing (honest status)

No signing key is embedded in this project. Without your own
`keystore.properties`, `assembleRelease` produces an **unsigned** release
APK, and `assembleDebug` produces a debug-signed APK for install testing.

For a signed release with your own key (keep it safe; updates must use the
same key):

```bash
keytool -genkeypair -v -keystore release.keystore -alias lighttv \
  -keyalg RSA -keysize 2048 -validity 10000
cp keystore.properties.example keystore.properties
# edit keystore.properties with your passwords (never commit it)
./gradlew :app:assembleRelease --no-daemon --max-workers=1
```

### Install

```bash
adb connect <tv-ip>:5555   # network ADB, if needed
adb install -r app-release.apk
```

First-run setup on the TV:

1. Open Light TV Launcher once.
2. Settings > "Choose default Home app" and select Light TV Launcher if your
   TV offers it. Otherwise Settings > enable "Launcher override", then
   "Open system Accessibility settings" and enable *Light TV Home override*.
3. Optional: enable "Autostart on boot" and pick the boot app.
4. Long-press / MENU on any card to favourite, categorise, hide or reorder it.
