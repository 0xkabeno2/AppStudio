# Pocket App Studio

An Android IDE that builds Android apps on the phone itself: Starter, Agent and Advanced modes,
on-device aapt2 + ECJ/Kotlin + D8 + apksig pipeline, MIUIX and Material You styles.

- Package: `com.cue.pocketappbuilder`
- Modules: `:app :core :buildtools :deps :ai :kotlinc`
- License: AGPL-3.0 (see `LICENSE`, `NOTICE`, `app/src/main/assets/THIRD_PARTY.md`)

## Build

CI (GitHub Actions) runs unit + Robolectric tests, assembles the debug APK and runs `:app:checkArtApis`.
Releases are built by `.github/workflows/release.yml` on `v*` tags and signed with repository secrets
(`KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_PASSWORD`, `DEBUG_KEYSTORE_BASE64`).

Locally: JDK 21 + Android SDK 36, then `./gradlew :app:assembleDebug`.

## On-device limits

NDK/C++ and kapt/KSP processors are not supported on the phone; build those projects with Gradle on a desktop or CI.

Design decisions: `DECISIONS.md`. Handoff/task list: `HANDOFF_NEXT_AGENT.txt`.
