# QA / Verification Report

Environment note: this report separates what was verified in the build
environment from what can only be verified on a physical 1-2 GB Android TV.
Items that need real hardware are marked NO (not verified) rather than
assumed - run the listed check on your TV to flip them to YES.

| # | Acceptance item | YES/NO | Evidence / how to verify |
|---|---|---|---|
| 1 | RAM under 60-80 MB after 2 minutes on 1-2 GB target | NO - not measured on hardware | No physical TV/emulator was available in the build environment. Design evidence: single RGB_565 wallpaper bitmap at exact display size (capped 1080p), 3 MB icon cache, shared RecyclerView pool, no polling/workers/blur, foreground-only 30s ticker removed in onStop, cleanup in onDestroy, R8 + shrinkResources. Verify: `adb shell dumpsys meminfo com.microtec.tvlauncher` after 2 min on Home; read TOTAL PSS. |
| 2 | Home override without root persists after reboot | NO - not verified on hardware | Implemented: AccessibilityService with `canRequestFilterKeyEvents` intercepting KEYCODE_HOME gated by the settings toggle; app also declares HOME/DEFAULT for default-Home selection. Accessibility enablement persists across reboot by Android design, but some OEM TVs never deliver HOME to accessibility services. Verify on your TV: enable service + toggle, reboot, press Home from another app. |
| 3 | Autostart on boot (launcher or chosen app) | NO - not verified on hardware | Implemented: BOOT_COMPLETED/QUICKBOOT receiver, settings toggle + boot-app picker, fallback to launcher if the chosen app cannot start. Android 10+ background-start limits/OEM policy may block it. Verify: enable, reboot TV, observe. |
| 4 | HDMI/AV inputs + sideloaded APKs appear, D-pad navigation smooth | NO - not verified on hardware | Implemented: TvInputManager input list as an Inputs row + top-bar shortcut, passthrough channel launch; app discovery queries LEANBACK_LAUNCHER then LAUNCHER (includes sideloaded), deduped; focus scale 1.07x/120ms + border, item animators off. Verify on TV with a sideloaded APK and an HDMI source connected. |
| 5 | Wallpapers rotate with scrim, readable, offline fallback-safe | PARTIAL | Code-verified: Wikimedia keyless endpoint (Unsplash/Pexels optional with user key), 6/12/24h inexact one-shot alarm + resume due-check + manual refresh, gradient scrim + dimming slider, downsample-to-display + disk cache, failure keeps cached/solid background. Live rotation over 6-24h and your TV network were not observed. Verify: Settings > Refresh wallpaper now; then airplane-mode refresh keeps the cached image. |
| 6 | Silent prayer widget: 5 prayers + countdown, Al-Thuqbah/Al Khobar, zero audio | YES (code; unit test written, not executed locally) | Default 26.26022, 50.20486, Asia/Riyadh; Umm al-Qura offline calculation with daily cache; countdown to next prayer (incl. tomorrow Fajr). Zero audio: source contains no MediaPlayer/Ringtone/AudioManager/adhan playback code (grep-verified). JUnit test in the project asserts plausible ordered Al Khobar winter times and Isha = Maghrib + 90, but it has not been executed in this environment because the Gradle daemon is killed before tests run (see BUILD_LOG.md); the same calculation was checked externally for 2026-12-25: Fajr 04:59, Dhuhr 11:39, Asr 14:35, Maghrib 16:54, Isha 18:24. Cross-check against the official local timetable on the TV. |
| 7 | Clean build + `adb install -r app-release.apk` | NO - local build not completed | Exact failure in BUILD_LOG.md: Gradle daemon terminated during `:app:testDebugUnitTest` in this memory-constrained environment, before compilation/tests. Fallback delivered: complete source + Gradle wrapper + `.github/workflows/build-apk.yml` (JDK 17, SDK 34, low-memory flags, tests before assembleRelease). Install still needs your TV: `adb connect <tv-ip>:5555` then `adb install -r app-release.apk`. |

Known platform limits (not code defects):

- HOME interception via accessibility is OEM-dependent; default-Home
  selection is the reliable path where offered.
- Boot autostart can be blocked by Android 10+ background activity launch
  rules on some TVs, especially for a non-default launcher.
- Unsplash/Pexels require your own API keys; Wikimedia works keyless.
- Prayer times are calculated (Umm al-Qura angles); official local timetables
  can differ by a minute or two.
