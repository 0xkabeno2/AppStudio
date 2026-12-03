# Third-Party Notices & Open Source Licenses

Pocket App Studio bundles and interacts with the following open-source and SDK components:

## 1. Eclipse JDT Core Batch Compiler (ECJ) 3.18.0
- **Coordinate**: `org.eclipse.jdt:ecj:3.18.0`
- **SHA-256**: `69dad18a1fcacd342a7d44c5abf74f50e7529975553a24c64bce0b29b86af497`
- **Source**: https://repo1.maven.org/maven2/org/eclipse/jdt/ecj/3.18.0/ecj-3.18.0.jar
- **License**: Eclipse Public License - v 2.0 (EPL-2.0)
  https://www.eclipse.org/legal/epl-2.0/

## 2. Android R8 / D8 Dexer 9.5.29
- **Coordinate**: `com.android.tools:r8:9.5.29`
- **SHA-256**: `f8c762ff84640b10083b934a47278758a7665977e618fab0c927fff00521dea3`
- **Source**: https://dl.google.com/dl/android/maven2/com/android/tools/r8/9.5.29/r8-9.5.29.jar
- **License**: BSD 3-Clause License (Google R8)

## 3. Android apksig 9.5.1
- **Coordinate**: `com.android.tools.build:apksig:9.5.1`
- **SHA-256**: `7ae2e5980c77d853e3513074ee7c822bbdcdcde1668889d17faa7fe8bc8aa821`
- **Source**: https://dl.google.com/dl/android/maven2/com/android/tools/build/apksig/9.5.1/apksig-9.5.1.jar
- **License**: Apache License, Version 2.0

## 4. AAPT2 Static Native Binary 37.0.0 (16 KB page-size ready: arm64 LOAD segments 64 KB aligned)
- **Release**: `lzhiyong/android-sdk-tools` 37.0.0
- **arm64-v8a SHA-256**: `f65d35d16c3ba766f9ea29edb15c2cf1696801b891c74ad2ec7190cfcd563e49`
- **x86_64 (debug) SHA-256**: `ff4b602447f0528b39f2168e775e3f00b5636a574e097362c246fdc1034d080c`
- **Source**: https://github.com/lzhiyong/android-sdk-tools/releases/tag/37.0.0
- **License**: Apache License, Version 2.0 (Android Open Source Project)

## 5. Android SDK Platform 36 (`android.jar`) & AOSP `core-lambda-stubs.jar`
- **Platform 36 Zip SHA-256**: `37607369a28c5b640b3a7998868d45898ebcb777565a0e85f9acf36f29631d2e`
- **android.jar SHA-256**: `d9eb9da824d9e247a352f570f01e1169e725b2954bca9e283a71786c59b59f9a`
- **core-lambda-stubs.jar SHA-256**: `48ebd3b6614a8e4367d1dbda1222aed5ffb6b874214922412af5c9fbcd5e877a`
- **License**: Android Software Development Kit License Agreement (downloaded only after explicit user acceptance) & Apache License, Version 2.0

## 6. Jetpack, Kotlin, OkHttp, Room, DataStore, and Google Fonts
- **AndroidX / Jetpack / Room / DataStore / Compose**: Apache License, Version 2.0
- **OkHttp**: Apache License, Version 2.0
- **Space Grotesk, Plus Jakarta Sans, JetBrains Mono**: SIL Open Font License 1.1

## 7. On-Device Kotlin Compiler Port (`PranavPurwar/kotlinc-android`) & `kotlin-stdlib`
- **Coordinate**: `com.github.PranavPurwar:kotlinc-android:2.4.0`
- **SHA-256**: `6d4c553061b0cd117db6fc285132eb1997e4b34ca72c1aa853cf44cb55513a0f`
- **Source**: https://github.com/PranavPurwar/kotlinc-android
- **License**: Apache License, Version 2.0 (includes `javac-android` and `Cosmic-IDE/kotlinc-android:jaxp` components)
- **Target `kotlin-stdlib` Coordinate**: `org.jetbrains.kotlin:kotlin-stdlib:2.4.0`
- **Target `kotlin-stdlib` SHA-256**: `ccb14ff83fabcb11458b798dbc9824748ccdffeec79c9aba789e6ed1cda86b1c`
- **License**: Apache License, Version 2.0 (JetBrains s.r.o.)

## 8. Android Manifest Merger 32.1.1
- **Coordinate**: `com.android.tools.build:manifest-merger:32.1.1`
- **Source**: https://dl.google.com/dl/android/maven2/com/android/tools/build/manifest-merger/32.1.1/manifest-merger-32.1.1.jar
- **License**: Apache License, Version 2.0 (Android Open Source Project)



## Sample app templates (built on the user's GitHub Actions; source is cloned from upstream, not bundled)

All Apache License, Version 2.0. The import commit copies the upstream LICENSE as `LICENSE.upstream`.

- android/compose-samples (JetNews, Jetchat, Jetsnack, Jetcaster, Reply, JetLagged): https://github.com/android/compose-samples
- android/nowinandroid: https://github.com/android/nowinandroid
- android/architecture-samples: https://github.com/android/architecture-samples
- material-components/material-components-android (catalog): https://github.com/material-components/material-components-android
- compose-miuix-ui/miuix (example app): https://github.com/compose-miuix-ui/miuix

## Added in v0.5.0
- PocketBase 0.40.6 (MIT), official linux_arm64 binary shipped as libpocketbase.so for the local database tool: https://github.com/pocketbase/pocketbase
- AndroidX WebKit 1.12.1 (Apache-2.0), website preview dark mode: https://developer.android.com/jetpack/androidx/releases/webkit
