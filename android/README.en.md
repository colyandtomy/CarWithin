# CarWithin Android (KYMCO H150 only)

**English** · [简体中文](README.md) · [CarWithin project home](../README.en.md)

This Android app is a slimmed-down, refactored build of CarWithin that targets **KYMCO H150 (2025) dashboard projection only**. The phone acts as a CarLife head unit for the local car-life component (OPPO Car+, Xiaomi CarWith, vivo Jovi InCar or standalone Baidu CarLife+), decodes the received video, re-encodes it as H.264 and sends it to the KYMCO H150 dashboard over the EasyConn/PXC TCP protocol.

All other vehicle profiles, BLE onboarding, vehicle BLE pairing, BMS battery support, the LAN browser, in-app updates, donations, QR onboarding and release history have been removed. Only general projection features and the complete KYMCO H150 requirement set remain.

## Features

- Local CarLife HU stack: 7 channels, handshake, RSA/AES, canvas negotiation, video/audio/touch.
- KYMCO H150 output: `1600×700 / 30 FPS / 4 Mbps / H.264 Baseline`, `EASYCONN_5G-` hotspot prefix, Wi-Fi Direct or instrument hotspot, EasyConn TCP session (listen 10920/10921/10922, wake 10930, `0x10` media negotiation, `0x70` start, `0x72` frame pulls).
- Phone preview, touch forwarding, immersive fullscreen with edge drawer, picture-in-picture.
- Dynamic test pattern, display-area margins, P2P scan / reuse existing connection, hotspot confirmation, logs and diagnostics.
- 20/30/60 FPS, full AMap on car display, lock-screen keep-alive hint, vehicle display name.
- Audio is routed through the phone's audio output (can play over car Bluetooth).

## Module layout

Multi-module Gradle project; dependencies point inward (`:app` → `:feature:*` → `:core:*`) with no reverse dependencies between core modules:

| Module | Responsibility |
| --- | --- |
| `:app` | Thin shell: `CarWithinApp`, `AppContainer` composition root, `MainActivity` (permissions/window/system intents), `ProjectionService` (foreground service), `CarLifeShortcutActivity`, Manifest and launcher resources |
| `:feature:projection` | Projection UI and presentation: `ProjectionViewModel` (MVI), `ProjectionUiMapper`, `StatusTextMapper`, `ProjectionNavigator`, screens, `PreviewView`, `FullscreenScreen` |
| `:core:designsystem` | Theme, typography, colors, shared components (`Group`, `Setting`, `NavigationButton`, ...) and icons |
| `:core:session` | Use-case orchestration and state machines: `ProjectionEngine` (single-writer actor), `ProjectionState/Action/Effect`, `CarLifeInputController`, `LinkCoordinator`, `OutputSessionController/Runner`, ports |
| `:core:media` | Media pipeline: CarLife decode/redraw, H.264 encoding, test pattern, preview sources, audio routing and playback |
| `:core:protocol` | Protocol adapters: vendored CarLife link, EasyConn/PXC transport, frame pacing, hotspot/device descriptors, KYMCO identity store port |
| `:core:data` | Persistence: `KeyValueStore` abstraction, `SharedPreferences` implementation, settings/navigation/host preferences and identity repository (legacy keys preserved) |
| `:core:platform` | Android platform adapters: P2P transport, hotspot detection, host detection/launch, AMap navigation, notifications, permissions, clock and scheduler |
| `:core:model` | Pure Kotlin domain model: KYMCO H150 spec, canvas policy, stream profile, connection models, errors and logging port |

## Usage

1. On a parked bike, install and open a compatible car-life component once and grant permissions.
2. Tap "启动本机 CarLife" on the Home page. Pick the host under Settings → CarLife → 本机车联组件 if needed.
3. In Output settings, scan for a P2P dashboard whose name starts with `EASYCONN_5G-`, or join the dashboard hotspot and confirm it.
4. Use the dynamic test pattern first, then tap "投送 CarLife".
5. Follow the car-life component prompts and return to CarWithin for preview or fullscreen.

## Build and test

Requires JDK 21 and Android SDK 37. From `android/`:

```bash
# JVM unit tests for all modules
./gradlew :core:model:testDebugUnitTest :core:protocol:testDebugUnitTest \
  :core:data:testDebugUnitTest :core:session:testDebugUnitTest \
  :core:media:testDebugUnitTest :feature:projection:testDebugUnitTest --offline

# Build Debug / Release APKs
./gradlew :app:assembleDebug --offline
./gradlew :app:assembleRelease --offline

# Compile instrumented tests (run on a device)
./gradlew :app:compileDebugAndroidTestKotlin --offline
```

The debug APK is written to `app/build/outputs/apk/debug/` and the release APK to `app/build/outputs/apk/release/`. Package `com.example.carwithin`, applicationId `com.xmz28.carwithin`.

## Architecture

See the [architecture design document](../kymco-app/02-架构重构设计方案.md) (Chinese) and the `refactor/android-architecture-v2` branch history. In short: single-writer `ProjectionEngine` actor with MVI state/actions/effects, ports-and-adapters boundaries around protocol/platform/data/media/session, explicit state machines (`CarLifeState`, `OutputState`, `LinkState`, `SessionPhase`), and no new dependencies (existing AndroidX/Compose, `SharedPreferences`, manual DI via `AppContainer`).

Legacy preference file names (`projection`, `android_navigation`, `MainActivity`, `zeeho_identity_2048`) and keys are unchanged, so upgrading in place keeps KYMCO connection memory.

## License

AGPL-3.0 as in the repository [LICENSE](../LICENSE). Third-party notices: [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
