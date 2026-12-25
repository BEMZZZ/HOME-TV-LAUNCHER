# Build Log

## Environment probe (2026-12-26)
- JDK 17 (Temurin 17.0.21.1) present in the workspace toolchain.
- Android SDK present: platform 34, build-tools 34.0.0, platform-tools.
- Gradle 8.14.3 present; wrapper (gradlew + gradle-wrapper.jar) now included
  in the project, distribution pinned to gradle-8.14.3-bin.zip.
- Host memory at probe time: 7.8 GiB total, only ~0.3-0.45 GiB available.

## Attempted build (separate steps, tests first)
Command:
  gradle :app:testDebugUnitTest --no-daemon --max-workers=1
    -Dorg.gradle.jvmargs="-Xmx768m -XX:MaxMetaspaceSize=320m -XX:+UseSerialGC"
    -Dkotlin.compiler.execution.strategy=in-process

Result: FAILED before compilation/tests.
  "Could not receive a message from the daemon."
The single-use Gradle daemon starts, accepts the build, then is terminated
(~10 s, daemon log: "Daemon vm is shutting down... terminated in response
to a user interrupt") under host memory pressure. Retried with matched
client/daemon JVM options (-Xmx640m) and in a background process; same
failure. Per low-memory build discipline, the same command was not repeated
further.

## Fallback delivered
- Complete source project (Kotlin + XML Views + RecyclerView + Room).
- Gradle wrapper included.
- `.github/workflows/build-apk.yml`: JDK 17, Android SDK 34, low-memory
  flags (--no-daemon --max-workers=1, serial GC, in-process Kotlin),
  `:app:testDebugUnitTest` as a separate step before `:app:assembleRelease`,
  APK uploaded as the `app-release` artifact.
- Signing: no key embedded. Unsigned release without your
  `keystore.properties`; debug-signed APK via `assembleDebug` for install
  testing; exact own-keystore steps in README.md.
- Install: `adb install -r app-release.apk`.

## Not verified
- Local compilation and unit-test execution: NOT VERIFIED (daemon killed).
- All hardware items (1-2 GB RAM footprint, post-reboot Home override,
  autostart, HDMI tiles): NOT VERIFIED ON HARDWARE. See QA_REPORT.md.
