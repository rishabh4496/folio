# Folio

Folio is an Android manga and anime library project built around a shared media model, local-first storage, source adapters, and an adaptive Compose interface. The application and its modules are under active development; this repository is not yet a finished consumer release.

The project is licensed under **GNU GPL v3.0 or later**. See [LICENSE](LICENSE) for the full terms.

## What is implemented

- A Room-backed domain model for manga and anime, with chapter and episode progress, categories, history, tracking records, and offline full-text library search.
- A Compose application shell with Library, Updates, History, Discover, and Settings destinations. Navigation adapts between a compact bottom bar, a rail, and a drawer. The app also observes book and tabletop foldable postures.
- A first-run setup flow for theme, preferred source languages, and content rating. Six theme presets are available: Obsidian OLED, Aurora Liquid Glass, Cyber Slate, Archival Sepia, E-Ink, and Material Dynamic.
- Built-in Kotatsu/Kototoro parser adapters, extension repository management, global source search, and Android package installer handoff for compatible extensions.
- SAF-backed local storage and download management, local manga/video discovery, backup import/export, scheduled backup work, WebDAV backup sync, and on-device reading statistics.
- Settings for privacy, family mode, secure screen capture, app lock, and encrypted local storage of tracker and WebDAV credentials.
- Reader and video-player feature modules. The player module contains a Media3-based Compose player surface and Anime4K-inspired GPU effect controls.

## Current integration limits

The launcher currently exposes the five destinations listed above. Reader and player are present as feature modules but are not yet connected to the normal library open/read/watch flow in the app navigation. The Discover migration tab is also a UI seam; the launcher does not yet provide an end-to-end source migration action.

Tracker settings can store credentials encrypted on-device, but provider OAuth flows and background progress sync still need provider client configuration. Backup format support varies by target and by data available from the selected source; check the import/export status in the app for the result of each operation.

These limits are stated here so the module inventory is not mistaken for complete end-to-end application behavior.

## Build requirements

- JDK 17
- Android SDK with the compile SDK configured by the project (API 37), plus the Android SDK Platform Tools (`adb`)
- A connected Android device or emulator running Android 8.0 / API 26 or newer for app preview

The Gradle wrapper downloads the configured Gradle distribution on the first build. Do not commit `local.properties`, SDK paths, signing keys, or generated APK/AAB files.

### Build and run

On macOS or Linux:

```sh
./gradlew :app:assembleStandardDebug
adb install -r app/build/outputs/apk/standard/debug/folio-v1.0.0-debug-universal.apk
adb shell am start -n com.folio/com.folio.app.MainActivity
```

On Windows PowerShell:

```powershell
.\gradlew.bat :app:assembleStandardDebug
adb install -r app\build\outputs\apk\standard\debug\folio-v1.0.0-debug-universal.apk
adb shell am start -n com.folio/com.folio.app.MainActivity
```

For a connected emulator or device, the preview scripts below do the build, install, and launch steps. They accept an existing adb serial, a TCP/IP target, or the name of an installed AVD to start. They use `adb install -r`, so existing Folio app data is retained. If `scrcpy` is on `PATH`, the script opens a live H.265 mirror at up to 60 fps; without it, the app still installs and launches normally.

```sh
bash scripts/live-preview.sh --device emulator-5554
bash scripts/live-preview.sh --tcpip 192.168.1.42:5555
bash scripts/live-preview.sh --avd Folio_Phone_API36
```

```powershell
.\scripts\live-preview.ps1 -DeviceSerial emulator-5554
.\scripts\live-preview.ps1 -TcpIp 192.168.1.42:5555
.\scripts\live-preview.ps1 -Avd Folio_Phone_API36
```

The AVD option starts the named emulator only when that AVD is not already running. It requires the Android SDK emulator command and an installed AVD. You can also set `FOLIO_DEVICE_SERIAL` and omit the target option. When more than one target is connected, select the intended device explicitly.

## Verification commands

Run these from the repository root:

```sh
./gradlew :app:compileStandardDebugKotlin :app:compileProMpvDebugKotlin
./gradlew testDebugUnitTest
./gradlew spotlessCheck
./gradlew lintDebug
```

## Macrobenchmarks and baseline profile

With a connected API 36+ device or emulator, collect the standard release profile and run the macrobenchmark instrumentation:

```sh
./gradlew :app:generateStandardReleaseBaselineProfile
./gradlew :macrobenchmark:connectedCheck
```

The benchmark instrumentation seeds a fixed 500-item Library fixture and measures cold startup plus library scrolling. AndroidX Benchmark result JSON files are written under `macrobenchmark/build/outputs/connected_android_test_additional_output/`; review `frameDurationCpuMs` P95 against 16.6 ms on a physical device. Emulator timing is useful for smoke checking only and is not a hardware performance claim. Reader page zoom/fling and player HUD journeys remain unavailable until those routes are connected from the launcher.

The checked-in production profile belongs at `app/src/main/baselineProfiles/`; the generated result is copied there by the standard release profile task when instrumentation succeeds.

The current API 36 emulator run and its limitations are recorded in [docs/benchmarks/folio-1.0-baseline.md](docs/benchmarks/folio-1.0-baseline.md).

The app currently defines `standard` and `proMpv` product flavors. `standardDebug` is the default preview flavor; `proMpv` remains an optional backend seam and does not ship an MPV binary in this repository.

## Repository layout

| Area | Modules | Responsibility |
| --- | --- | --- |
| Application | `:app` | Launcher, app navigation, manifest, and module composition |
| Shared core | `:core:common`, `:core:designsystem`, `:core:hardware` | Shared primitives, visual system, and device profiling |
| Data and domain | `:core:domain`, `:core:database`, `:core:storage`, `:core:backup`, `:core:network` | Domain contracts, Room persistence, SAF/downloads, backup flows, and HTTP transport |
| Source adapters | `:source-bridge`, `:source-parsers` | External extension compatibility and built-in parser integration |
| User features | `:feature:library`, `:feature:browse`, `:feature:reader`, `:feature:player`, `:feature:settings` | Library, source discovery, reading, playback, and settings UI |
| Performance | `:macrobenchmark` | Macrobenchmark and performance instrumentation |

Feature UI depends on domain-facing contracts rather than accessing Room directly. Mihon/Aniyomi compatibility types, Injekt, and RxJava are isolated in `:source-bridge`.

## Signed releases

Local release APKs are unsigned unless KEYSTORE_FILE, KEYSTORE_PASSWORD, KEY_ALIAS, and KEY_PASSWORD are configured. The GitHub release workflow expects the matching repository secrets ANDROID_KEYSTORE_BASE64, KEYSTORE_PASSWORD, KEY_ALIAS, and KEY_PASSWORD; it decodes the keystore into the runner's temporary directory and removes it after the build. Never commit the keystore or its passwords.

## Contributing

Read [AGENTS.md](AGENTS.md) for module boundaries, security rules, and build checks. Use Conventional Commits. Keep local credentials and signing material out of source control, and avoid describing a feature as complete until its user-facing flow is wired and verified.
