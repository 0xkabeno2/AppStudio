# Architecture & Implementation Decisions

## D1 — Toolchain Pinning & Build-Time Verification
- **Decision:** Pinned exact SHA-256 checksums for `libaapt2.so` (arm64-v8a & x86_64 from `lzhiyong/android-sdk-tools` 35.0.2), `ecj-3.18.0.jar`, `r8-9.5.29.jar`, `apksig-9.5.1.jar`, `platform-36_r02.zip`, extracted `android.jar`, and `core-lambda-stubs.jar`. Verified `platform-36_r02.zip` pin as exact 64 hex chars (`37607369a28c5b640b3a7998868d45898ebcb777565a0e85f9acf36f29631d2e`) with a dedicated unit test asserting 64 lowercase hex format on all pins.
- **Why:** Prevents silent supply-chain drift or corrupt partial downloads, and lets the user keep already-downloaded zips without redundant re-download if valid.
- **Alternative Considered:** Bundle `android.jar` inside the APK (~40 MB). Rejected to keep APK lean and comply with Android SDK license acceptance on device.

## D2 — `core-lambda-stubs.jar` Base64 Retrieval & Pre-Dex Mode (`r8:9.5.29`)
- **Decision:** `SdkDownloader` fetches `core-lambda-stubs.jar` from `android.googlesource.com/.../tools/core-lambda-stubs.jar?format=TEXT` and Base64-decodes it before SHA-256 verification. `D8Dexer` uses `OutputMode.DexFilePerClassFile` (instead of removed `OutputMode.DexArchive` in R8 9.5.29) for intermediate `.zip` pre-dex caches.
- **Why:** Empirically verified against live AOSP Gitiles HTTP output and `javap` inspection of `r8-9.5.29.jar`.
- **Alternative Considered:** Bundle static lambda stubs binary inside assets. Rejected so every SDK artifact remains auditable and user-repairable via URL + pin.

## D3 — Lazy Reachability-Only `checkArtApis` Verifier
- **Decision:** `CheckArtApisTask` (`buildSrc`) builds a shallow class-header map first, walks BFS strictly from app/toolchain entry roots (`com.cue.pocketappbuilder.*`, `ECJ Main`, `D8`, `ApkSigner`), caches PASS results by DEX + `android.jar` SHA-256, and stops cleanly at a 9-minute deadline. `buildSrc` forces `com.google.guava:guava:33.4.0-jre` to avoid transitive Guava downgrade conflicts with AGP.
- **Why:** Scanning every instruction of ~41k classes in `ecj` + `r8` + `apksig` eagerly timed out; lazy reachability walks actual runtime paths in seconds.
- **Alternative Considered:** Skip static bytecode checks entirely. Rejected because missing ART APIs in ECJ/R8/apksig would fail late on the Moto G54.

## D4 — Single Process IDE + Keystore AES-GCM AAD Binding + Network Allowlist
- **Decision:** Encrypted AI API keys use Android Keystore AES-256-GCM with the secret name bound as Associated Authenticated Data (AAD), with an injection seam (`SecretCipher` / `InMemoryAesGcmCipher`) for deterministic JVM tests. Outbound OkHttp calls share `NetworkAllowlistInterceptor` enforcing HTTPS (allowing `localhost`/`127.0.0.1` only for `MockWebServer` tests) and strict host allowlisting.
- **Why:** Prevents cross-key ciphertext substitution and guarantees no unapproved domains or cleartext traffic leave the device.
- **Alternative Considered:** Plaintext DataStore or EncryptedSharedPreferences (deprecated in AndroidX Security). Rejected for modern Keystore cipher + DataStore separation.

## D5 — M6 Kotlin On-Device Compiler Status (SUPERSEDED 2026-12-02: real K2JVMCompiler via PranavPurwar kotlinc-android 2.4.0 is wired in kotlinc/KotlincRunner.kt; the "not available yet" note below is stale) (`:kotlinc` Process Service)
- **Decision:** Implemented isolated `KotlinCompilerService` declared in `AndroidManifest.xml` with `android:process=":kotlinc"` and `KotlinCompilerHook` interface in `OnDeviceBackend`. Marked Kotlin on-device compilation as `"not available yet"` at runtime without shipping an unverified multi-megabyte `kotlin-compiler-embeddable` JAR inside `:kotlinc`.
- **Why:** No Android Emulator or physical ART device exists in the cloud build container to verify `kotlin-compiler-embeddable:2.0.21` Shadow relocation under ART; shipping an untested embeddable compiler would bloat the APK and risk hidden `java.lang.management` / `javax.*` runtime traps on Moto G54.
- **Alternative Considered:** Embed unverified `kotlin-compiler-embeddable` with stubbed `java.*` classes. Strictly forbidden by engineering policy and project spec.

## D6 — M7 16 KB ELF Page Size Status & `aapt2` Native Packaging
- **Decision:** Shipped `libaapt2.so` (`lzhiyong/android-sdk-tools` 35.0.2) in `app/src/main/jniLibs/arm64-v8a/` and `app/src/debug/jniLibs/x86_64/` with `useLegacyPackaging = true` and `extractNativeLibs = true`. `ElfInspector` checks OS `_SC_PAGESIZE` vs ELF `PT_LOAD` segment `p_align` at runtime and surfaces exact guidance.
- **Why:** Moto G54 (Android 16, 4 KB pages) runs `0x1000`-aligned `aapt2` cleanly. Recompiling `aapt2` with NDK r27+ (`-Wl,-z,max-page-size=16384`) is blocked in this cloud container because neither NDK nor emulator/ADB is installed. `ApkZipAligner` already aligns output APK `.so` entries to 16,384 bytes for apps built *by* Pocket App Studio.
- **Alternative Considered:** Claim 16 KB `aapt2` support without NDK rebuild. Rejected; documented honestly in `BLOCKERS.md` and Settings/Toolchain diagnostics.

## D7 — Preserve AI Studio Signing Config in `app/build.gradle.kts`
- **Decision:** Kept the template's `signingConfigs` (`release` reading `KEYSTORE_PATH` / `STORE_PASSWORD` / `KEY_PASSWORD`, and `debugConfig` using `debug.keystore`) untouched in `app/build.gradle.kts`, while reading `APP_VERSION_NAME` / `APP_VERSION_CODE` from `gradle.properties`.
- **Why:** Required by the AI Studio build system so debug APKs stay compatible and no keystore config is broken.
- **Alternative Considered:** Replacing with custom `PAS_KEYSTORE_*` env vars in `app/build.gradle.kts`. Documented for CI/external release builds in `.github/workflows/release.yml` while keeping `KEYSTORE_PATH`/`STORE_PASSWORD`/`KEY_PASSWORD`.

## D8 — Deterministic Pre-Dexed `kotlin-stdlib-2.4.0` Asset Generation (P0.1)
- **Decision:** Replaced static binary copies in `assets/kotlinc/` with `PrepareKotlincStdlibTask` in `buildSrc`, verifying `kotlin-stdlib-2.4.0.jar` SHA-256, dexing via `D8 --release --min-api 21`, writing timestamp-normalized `kotlin-stdlib-2.4.0.dex.zip` (`d9b73a0b2a5cfa1c4f4778400a179d2408e59fc067fea168af9c581479eeb3db`), and registering it as a generated assets directory wired to `preBuild`.
- **Why:** Guarantees reproducible builds and exact hash verification without committing binary blobs into source control.
- **Alternative Considered:** Downloading `kotlin-stdlib` on device at runtime. Rejected to keep offline Kotlin builds reliable out of the box.

## D9 — Gradle 9.3.1 Wrapper, Ephemeral CI Keystore, and GitHub Releases (P0.2–P0.4)
- **Decision:** Generated Gradle 9.3.1 wrapper (`gradlew`, `gradlew.bat`, `gradle-wrapper.jar`) matching `gradle-wrapper.properties`, generated `debug.keystore` via `keytool` in CI/release workflows if missing, added `:kotlinc:testDebugUnitTest` to `ci.yml`, and configured `softprops/action-gh-release@v2` + `SHA256SUMS` on `v*` tags in `release.yml`.
- **Why:** GitHub Actions runners check out the repo without a pre-existing `debug.keystore` or global `gradle` binary guarantees.
- **Alternative Considered:** Committing `debug.keystore` binary to git. Rejected cleanly in favor of `keytool` generation during CI.

## D10 — Android `manifest-merger:32.1.1` Replacing Manual DOM Merger (P0.5)
- **Decision:** Replaced the manual DOM loop in `SimpleManifestMerger` with `com.android.tools.build:manifest-merger:32.1.1` (`ManifestMerger2` + `Feature.REMOVE_TOOLS_DECLARATIONS`), passing `minSdkVersion`/`targetSdkVersion` from `PabConfig` and adding `Lcom/android/manifmerger/` to `CheckArtApisTask`.
- **Why:** Properly handles `tools:node`, `tools:replace`, `tools:remove`, `<uses-feature>`, `<property>`, `<uses-sdk>`, and nested `<provider>/<meta-data>` merging (e.g., `androidx.startup`).
- **Alternative Considered:** Extending manual DOM merging. Retained only as a documented fallback if GitHub Actions `:app:checkArtApis` flags any non-ART API inside `manifest-merger`.

## D11 — KMP `available-at`, Attribute Ranking, BOM `import`/Platform, V1 Signing, `BuildConfig`, and `repos` (P0.6–P0.9)
- **Decision:** Upgraded `PomParser` & `MavenResolver` with variant attribute scoring (`java-runtime` + `androidJvm` > `jvm`, rejecting `sources`/`documentation`/`native`/`js`/`wasm`), `available-at` redirect resolution, recursive `<dependencyManagement>` `<scope>import</scope>` BOM expansion, and Gradle `platform` BOM resolution. Updated `ApkSigningManager` to enable V1 signing when `minSdk < 24`, added `BuildConfigGenerator` writing `<pkg>/BuildConfig.java` into `gen/` before compilation, and added `repos` + `buildConfigFields` to `PabConfig` wired through `HostAllowlistRegistry.allowMavenRepositoryUrls`.
- **Why:** Required for modern AndroidX/KMP artifacts, API 21–23 device compatibility, standard `BuildConfig.*` constants, and JitPack/custom repositories.
- **Alternative Considered:** Leaving KMP/BOM resolution partial or hardcoding `minSdk = 26` signing. Rejected to ensure real library parity.

## D12 — License: AGPL-3.0 (2026-12-02, changed from GPL-3.0 same day)
- Owner approved relicensing to AGPL-3.0 at 14:07 CET so RikkaHub (AGPL-3.0) code can be reused with notices. Earlier GPL-3.0 note below is superseded.
- Owner decision: Pocket App Studio is open source under GPL-3.0 (LICENSE at repo root). Code from GPL-3.0 IDEs (Sketchware Pro, CodeAssist, AndroidIDE, Cosmic IDE) may be reused with their notices kept. Open check: ECJ (EPL-2.0) compatibility. Reusing RikkaHub (AGPL-3.0) code would require relicensing to AGPL-3.0: owner has NOT decided; until then the Kelivo/RikkaHub look is recreated from scratch.

## D13 — Settings redesign (2026-12-02)
- SettingsScreen (ui/screens/SettingsHomeScreen.kt) is now a compact searchable list in grouped cards (General / Models & Services / Tools / About), Kelivo-style. Old accordion body kept as SettingsDetailScreen(section) and opened per row. Same public signature, so PocketAppStudioApp is unchanged.

## D14 — checkArtApis scope (2026-12-02)
- APK copies of java/javax/jdk classes (bundled inside fat jars such as kotlinc-android) are skipped: ART loads the boot-classpath version first, so those copies never run.
- Known gap: com.android.ide.common.vectordrawable (sdk-common, via manifest-merger) references java.awt.geom. Allowed only from that package; App Studio must not call the SVG converter on device.
- Gate (2026-12-02 16:20): checkArtApis fails only when a missing/forbidden ART symbol is called directly from com.cue.pocketappbuilder code. Gaps inside bundled compilers (javac classes in kotlinc-android using javax.tools, intellij/analytics using java.awt, java.beans, java.lang.management) are reported as info. They are believed unreachable in practice (Kotlin compiler does not run javac; ECJ apt unused) but only on-device testing confirms it.
- D15 (2026-12-02 17:35): On-device manifest merge falls back to DomManifestMerger (platform DOM only) when ManifestMerger2 fails to load on ART (Moto G54: ExceptionInInitializerError in com.android.utils.PositionXmlParser). App wins; lib elements added by key; tools:node=remove honoured; relative lib names qualified; placeholders substituted; tools attrs stripped.
- D16 (2026-12-02): Live preview runs in-process in the Starter pane and full-screen in PreviewActivity (android:process=":preview"). Compose projects get a Kotlin PocketPreviewEntry returning a ComposeView. Voice input uses RecognizerIntent.
- D17 (2026-12-02): Public samples are GitHub-build templates, not on-phone recipes (Nabil). The app creates a private repo, adds one workflow that imports the upstream sample on first run and builds with Gradle on Actions, then downloads the artifact APK. Upstream code is not bundled; credited in THIRD_PARTY.md.
- D18 (2026-12-02): Library swaps. sora-editor 0.24.7 (LGPL-2.1) added as an opt-in editor; built-in editor stays default (quick fixes, error marks, UI tests). JGit 5.13.5 (EDL-1.0) used for clone/import only; local history stays in GitManager. bundletool not added (custom AabBuilder kept; bundletool pulls protobuf/guava and is desktop-oriented). Layout preview = the live preview host (no proteus).
- D19 (2026-12-02): 16 KB pages: aapt2 switched to lzhiyong/android-sdk-tools 37.0.0 (NDK r29). arm64 PT_LOAD p_align 0x10000, checked from the ELF headers; x86_64 debug copy is 0x1000. Supersedes D6's "rebuild blocked". Not device-tested.
- D20 (2026-12-02): ECJ licence check. ECJ is EPL-2.0 with no Secondary License designation, so it is not GPL-compatible by default. Since the app loads it in-process, the clean fix is an AGPL section 7 additional permission from the copyright holder allowing linking with ECJ (EPL-2.0). Applied 2026-12-02 20:10 with Nabil's approval: exception text in NOTICE and README. Third-party AGPL code (RikkaHub/Kelivo) is not reused, so the exception can be granted by Nabil alone.

- D21 (2026-12-03): Release build shrinks with R8 (isMinifyEnabled + isShrinkResources) but never obfuscates or optimizes (-dontobfuscate, -dontoptimize). The on-phone toolchain (ECJ, D8/R8, kotlinc, apksig, manifest merger, JGit, sora/TextMate) and our own classes are kept whole, because they load by name, reflection or ServiceLoader. CI builds the minified release and fails if key toolchain classes are missing. targetSdk 36 (Android 16); live preview uses ResourcesLoader on API 30+.
- D22 (2026-12-03): Live preview runs the built app in the `:preview` process via SurfaceControlViewHost (API 30+), so a crash never closes the Studio; below API 30 it runs in-process. Preview builds use a "preview" variant that skips signing. Rebuild is debounced 600 ms after any save, AI turn or visual edit. Incremental compile and per-class dex are not done yet.
- D23 (2026-12-03): New AI-workspace layout under our own name, Material Symbols only, no third-party logos or fonts. Material 3 dark is the default; MIUIX is a switch; the Kelivo theme is retired (stored value maps to Dark).
- D24 (2026-12-03): Website projects reuse the WebView template; the site lives in app/src/main/assets so "Turn into Android app" is a normal build. GitHub first (Pages or linked repo); SFTP/FTP later. Every pull or publish takes a backup first.
- D25 (2026-12-03): PocketBase 0.40.6 (MIT) official linux_arm64 binary, SHA-256 pinned, downloaded at build time and shipped as libpocketbase.so (arm64 only).
