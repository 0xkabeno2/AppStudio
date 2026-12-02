package com.cue.pocketappbuilder.buildtools

import android.content.Context
import java.io.File
import java.io.FileOutputStream

data class KotlincStdlibArtifacts(
    val stdlibJar: File,
    val stdlibDexZip: File,
)

class KotlincStdlibManager(private val context: Context) {

    val kotlincRoot: File
        get() = File(context.filesDir, "toolchain/kotlinc").apply { mkdirs() }

    val stdlibJarFile: File
        get() = File(kotlincRoot, "kotlin-stdlib-2.4.0.jar")

    val stdlibDexZipFile: File
        get() = File(kotlincRoot, "kotlin-stdlib-2.4.0.dex.zip")

    fun ensureExtracted(): KotlincStdlibArtifacts {
        extractVerifiedAsset(
            assetPath = "kotlinc/kotlin-stdlib-2.4.0.jar",
            target = stdlibJarFile,
            expectedSha256 = ToolchainPins.KOTLIN_STDLIB_240_SHA256,
        )
        val bundledDexSha = runCatching {
            context.assets.open("kotlinc/kotlin-stdlib-2.4.0.dex.zip.sha256")
                .bufferedReader()
                .readText()
                .trim()
        }.getOrNull()?.takeIf { it.length == 64 }
        extractVerifiedAsset(
            assetPath = "kotlinc/kotlin-stdlib-2.4.0.dex.zip",
            target = stdlibDexZipFile,
            expectedSha256 = bundledDexSha ?: ToolchainPins.KOTLIN_STDLIB_240_DEX_SHA256,
        )
        return KotlincStdlibArtifacts(
            stdlibJar = stdlibJarFile,
            stdlibDexZip = stdlibDexZipFile,
        )
    }

    private fun extractVerifiedAsset(
        assetPath: String,
        target: File,
        expectedSha256: String,
    ) {
        if (target.exists() && ElfInspector.sha256(target) == expectedSha256) {
            return
        }
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, ".tmp-${target.name}")
        context.assets.open(assetPath).use { input ->
            FileOutputStream(tmp).use { output ->
                input.copyTo(output)
            }
        }
        val actualSha = ElfInspector.sha256(tmp)
        if (actualSha != expectedSha256) {
            tmp.delete()
            error("SHA-256 mismatch extracting $assetPath: expected $expectedSha256, got $actualSha")
        }
        if (target.exists()) target.delete()
        check(tmp.renameTo(target)) { "Failed to finalize extracted $assetPath" }
    }
}
