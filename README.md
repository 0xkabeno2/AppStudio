# Pocket App Studio

An Android IDE that builds Android apps on the phone itself: Starter, Agent and Advanced modes,
on-device aapt2 + ECJ/Kotlin + D8 + apksig pipeline, MIUIX and Material You styles.

- Package: `com.cue.pocketappbuilder`
- Modules: `:app :core :buildtools :deps :ai :kotlinc`
- License: AGPL-3.0 with a section 7 linking exception for ECJ (EPL-2.0) (see `LICENSE`, `NOTICE`, `app/src/main/assets/THIRD_PARTY.md`)

## Build

CI (GitHub Actions) runs unit + Robolectric tests, assembles the debug APK and runs `:app:checkArtApis`.
Releases are built by `.github/workflows/release.yml` on `v*` tags and signed with repository secrets
(`KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_PASSWORD`, `DEBUG_KEYSTORE_BASE64`).

Locally: JDK 21 + Android SDK 37 (compileSdk 37, targetSdk 35), then `./gradlew :app:assembleDebug`.

## Features

- Live Starter: describe an app (typed or voice), it builds on the phone and hot-reloads in a preview pane; "Full screen" opens it in a separate `:preview` process.
- Sample apps built on GitHub: 10 Apache-2.0 samples (compose-samples, Now in Android, architecture-samples, Material catalog, miuix example) become a private repo on your GitHub and build on Actions; the APK is downloaded and installed. Needs a token with `repo` + `workflow`.
- Clone from Git (JGit 5.13), optional sora-editor code editor, Kelivo teal dark theme, side drawer, agent tool chips.
- Two styles for generated apps (MIUIX / Material You); switching a project's style rewrites its theme resources.
- aapt2 37.0.0 (arm64 LOAD segments 64 KB aligned, so it runs on 4 KB and 16 KB page devices).

## On-device limits

NDK/C++ and kapt/KSP processors are not supported on the phone; build those projects with Gradle on a desktop or CI.

Design decisions: `DECISIONS.md`. Handoff/task list: `HANDOFF_NEXT_AGENT.txt`.
