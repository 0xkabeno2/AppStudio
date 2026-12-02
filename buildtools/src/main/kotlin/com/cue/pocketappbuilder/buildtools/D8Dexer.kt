package com.cue.pocketappbuilder.buildtools

import com.android.tools.r8.CompilationMode
import com.android.tools.r8.D8
import com.android.tools.r8.D8Command
import com.android.tools.r8.OutputMode
import java.io.File

object D8Dexer {

    fun dexClassesAndMerge(
        appClassFiles: List<File>,
        libraryJars: List<File>,
        androidJar: File,
        preDexCacheDir: File,
        outputDexDir: File,
        isRelease: Boolean,
        minApi: Int = 26,
        preDexedArchives: List<File> = emptyList(),
        extraClasspathJars: List<File> = emptyList(),
    ): List<File> {
        outputDexDir.deleteRecursively()
        outputDexDir.mkdirs()
        preDexCacheDir.mkdirs()

        val mode = if (isRelease) CompilationMode.RELEASE else CompilationMode.DEBUG
        val modeTag = if (isRelease) "rel" else "dbg"

        val dexArchivesToMerge = mutableListOf<File>()
        preDexedArchives.filterTo(dexArchivesToMerge) { it.exists() && it.length() > 0L }

        // 1. Pre-dex each library jar once and cache by SHA-256
        for (jar in libraryJars) {
            if (!jar.exists() || jar.length() == 0L) continue
            val sha = ElfInspector.sha256(jar)
            val cachedZip = File(preDexCacheDir, "${jar.nameWithoutExtension}_${sha.take(16)}_${modeTag}_api$minApi.dex.zip")
            if (!cachedZip.exists() || cachedZip.length() == 0L) {
                val tmp = File(preDexCacheDir, ".tmp-${cachedZip.name}")
                val cmd = D8Command.builder()
                    .setMinApiLevel(minApi)
                    .setMode(mode)
                    .addLibraryFiles(androidJar.toPath())
                    .addProgramFiles(jar.toPath())
                    .setIntermediate(true)
                    .setOutput(tmp.toPath(), OutputMode.DexFilePerClassFile)
                    .build()
                D8.run(cmd)
                if (cachedZip.exists()) cachedZip.delete()
                check(tmp.renameTo(cachedZip)) { "Failed to cache pre-dex archive for ${jar.name}" }
            }
            dexArchivesToMerge += cachedZip
        }

        // 2. Dex app classes (either directly to final dex if no libs, or intermediate archive + merge)
        if (dexArchivesToMerge.isEmpty()) {
            val cmd = D8Command.builder()
                .setMinApiLevel(minApi)
                .setMode(mode)
                .addLibraryFiles(androidJar.toPath())
                .apply {
                    extraClasspathJars.filter { it.exists() }.forEach { addClasspathFiles(it.toPath()) }
                    appClassFiles.forEach { addProgramFiles(it.toPath()) }
                }
                .setOutput(outputDexDir.toPath(), OutputMode.DexIndexed)
                .build()
            D8.run(cmd)
        } else {
            val appIntermediate = File(outputDexDir, "app_classes.dex.zip")
            val appCmd = D8Command.builder()
                .setMinApiLevel(minApi)
                .setMode(mode)
                .addLibraryFiles(androidJar.toPath())
                .apply {
                    libraryJars.filter { it.exists() }.forEach { addClasspathFiles(it.toPath()) }
                    extraClasspathJars.filter { it.exists() }.forEach { addClasspathFiles(it.toPath()) }
                    appClassFiles.forEach { addProgramFiles(it.toPath()) }
                }
                .setIntermediate(true)
                .setOutput(appIntermediate.toPath(), OutputMode.DexFilePerClassFile)
                .build()
            D8.run(appCmd)

            val mergeCmd = D8Command.builder()
                .setMinApiLevel(minApi)
                .setMode(mode)
                .addLibraryFiles(androidJar.toPath())
                .addProgramFiles(appIntermediate.toPath())
                .apply { dexArchivesToMerge.forEach { addProgramFiles(it.toPath()) } }
                .setOutput(outputDexDir.toPath(), OutputMode.DexIndexed)
                .build()
            D8.run(mergeCmd)
            appIntermediate.delete()
        }

        return outputDexDir.listFiles { f -> f.isFile && f.name.endsWith(".dex") }
            ?.sortedBy { it.name }
            ?: emptyList()
    }
}
