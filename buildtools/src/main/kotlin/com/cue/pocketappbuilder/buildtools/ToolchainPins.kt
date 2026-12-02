package com.cue.pocketappbuilder.buildtools

import android.os.Build

data class ToolchainArtifactPin(
    val id: String,
    val name: String,
    val version: String,
    val expectedSha256: String,
    val sourceUrl: String,
    val licenseName: String,
    val isDownloadedOnDevice: Boolean,
    val isBase64Encoded: Boolean = false,
)

object ToolchainPins {
    const val AAPT2_ARM64_SHA256 = "db737b3bbee99dd8a9e56108cc05d032597874d3f8ac557a69f3c5de5efaf57f"
    const val AAPT2_X86_64_SHA256 = "16810d95aa6d4ebf5cd57775a74a2811bd0f848c6816ed89e3b3ee0845f857c3"
    const val ECJ_SHA256 = "69dad18a1fcacd342a7d44c5abf74f50e7529975553a24c64bce0b29b86af497"
    const val R8_SHA256 = "f8c762ff84640b10083b934a47278758a7665977e618fab0c927fff00521dea3"
    const val APKSIG_SHA256 = "7ae2e5980c77d853e3513074ee7c822bbdcdcde1668889d17faa7fe8bc8aa821"
    const val PLATFORM_36_ZIP_SHA256 = "37607369a28c5b640b3a7998868d45898ebcb777565a0e85f9acf36f29631d2e"
    const val ANDROID_JAR_36_SHA256 = "d9eb9da824d9e247a352f570f01e1169e725b2954bca9e283a71786c59b59f9a"
    const val CORE_LAMBDA_STUBS_SHA256 = "48ebd3b6614a8e4367d1dbda1222aed5ffb6b874214922412af5c9fbcd5e877a"
    const val KOTLINC_ANDROID_SHA256 = "6d4c553061b0cd117db6fc285132eb1997e4b34ca72c1aa853cf44cb55513a0f"
    const val KOTLIN_STDLIB_240_SHA256 = "ccb14ff83fabcb11458b798dbc9824748ccdffeec79c9aba789e6ed1cda86b1c"
    const val KOTLIN_STDLIB_240_DEX_SHA256 = "d9b73a0b2a5cfa1c4f4778400a179d2408e59fc067fea168af9c581479eeb3db"

    const val PLATFORM_36_URL = "https://dl.google.com/android/repository/platform-36_r02.zip"
    const val CORE_LAMBDA_STUBS_URL =
        "https://android.googlesource.com/platform/prebuilts/sdk/+/refs/heads/main/tools/core-lambda-stubs.jar?format=TEXT"

    fun currentAbiAapt2Hash(): String {
        val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
        return if (abi == "x86_64") AAPT2_X86_64_SHA256 else AAPT2_ARM64_SHA256
    }

    fun allPins(): List<ToolchainArtifactPin> = listOf(
        ToolchainArtifactPin(
            id = "aapt2",
            name = "AAPT2 (static native)",
            version = "35.0.2",
            expectedSha256 = currentAbiAapt2Hash(),
            sourceUrl = "https://github.com/lzhiyong/android-sdk-tools/releases/tag/35.0.2",
            licenseName = "Apache-2.0",
            isDownloadedOnDevice = false,
        ),
        ToolchainArtifactPin(
            id = "ecj",
            name = "Eclipse JDT Core (ECJ)",
            version = "3.18.0",
            expectedSha256 = ECJ_SHA256,
            sourceUrl = "https://repo1.maven.org/maven2/org/eclipse/jdt/ecj/3.18.0/ecj-3.18.0.jar",
            licenseName = "EPL-2.0",
            isDownloadedOnDevice = false,
        ),
        ToolchainArtifactPin(
            id = "kotlinc_android",
            name = "Kotlin Compiler Port (kotlinc-android)",
            version = "2.4.0",
            expectedSha256 = KOTLINC_ANDROID_SHA256,
            sourceUrl = "https://jitpack.io/com/github/PranavPurwar/kotlinc-android/2.4.0/kotlinc-android-2.4.0.jar",
            licenseName = "Apache-2.0",
            isDownloadedOnDevice = false,
        ),
        ToolchainArtifactPin(
            id = "kotlin_stdlib",
            name = "Kotlin Standard Library (JAR)",
            version = "2.4.0",
            expectedSha256 = KOTLIN_STDLIB_240_SHA256,
            sourceUrl = "https://repo1.maven.org/maven2/org/jetbrains/kotlin/kotlin-stdlib/2.4.0/kotlin-stdlib-2.4.0.jar",
            licenseName = "Apache-2.0",
            isDownloadedOnDevice = false,
        ),
        ToolchainArtifactPin(
            id = "kotlin_stdlib_dex",
            name = "Kotlin Standard Library (Pre-dexed)",
            version = "2.4.0",
            expectedSha256 = KOTLIN_STDLIB_240_DEX_SHA256,
            sourceUrl = "bundled:assets/kotlinc/kotlin-stdlib-2.4.0.dex.zip",
            licenseName = "Apache-2.0",
            isDownloadedOnDevice = false,
        ),
        ToolchainArtifactPin(
            id = "r8",
            name = "D8 / R8 Dexer",
            version = "9.5.29",
            expectedSha256 = R8_SHA256,
            sourceUrl = "https://dl.google.com/dl/android/maven2/com/android/tools/r8/9.5.29/r8-9.5.29.jar",
            licenseName = "BSD-3-Clause",
            isDownloadedOnDevice = false,
        ),
        ToolchainArtifactPin(
            id = "apksig",
            name = "Android apksig",
            version = "9.5.1",
            expectedSha256 = APKSIG_SHA256,
            sourceUrl = "https://dl.google.com/dl/android/maven2/com/android/tools/build/apksig/9.5.1/apksig-9.5.1.jar",
            licenseName = "Apache-2.0",
            isDownloadedOnDevice = false,
        ),
        ToolchainArtifactPin(
            id = "android_jar",
            name = "Android SDK Platform 36 (android.jar)",
            version = "36_r02",
            expectedSha256 = ANDROID_JAR_36_SHA256,
            sourceUrl = PLATFORM_36_URL,
            licenseName = "Android SDK License",
            isDownloadedOnDevice = true,
        ),
        ToolchainArtifactPin(
            id = "core_lambda_stubs",
            name = "AOSP core-lambda-stubs",
            version = "main",
            expectedSha256 = CORE_LAMBDA_STUBS_SHA256,
            sourceUrl = CORE_LAMBDA_STUBS_URL,
            licenseName = "Apache-2.0",
            isDownloadedOnDevice = true,
            isBase64Encoded = true,
        ),
    )
}
