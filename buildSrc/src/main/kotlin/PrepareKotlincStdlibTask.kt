package com.cue.pocketappbuilder.buildchecks

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

abstract class PrepareKotlincStdlibTask : DefaultTask() {

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val stdlibJar: RegularFileProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val d8Classpath: ConfigurableFileCollection

    @get:Input
    abstract val expectedJarSha256: Property<String>

    @get:Input
    @get:Optional
    abstract val androidJarPath: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun prepare() {
        val jarFile = stdlibJar.get().asFile
        if (!jarFile.exists()) {
            throw GradleException("Missing kotlin-stdlib jar at ${jarFile.absolutePath}")
        }
        val actualJarSha = sha256(jarFile)
        val expectedSha = expectedJarSha256.get()
        if (!actualJarSha.equals(expectedSha, ignoreCase = true)) {
            throw GradleException(
                "kotlin-stdlib-2.4.0.jar SHA-256 mismatch: expected $expectedSha, got $actualJarSha",
            )
        }

        val kotlincDir = File(outputDir.get().asFile, "kotlinc").apply { mkdirs() }
        val targetJar = File(kotlincDir, "kotlin-stdlib-2.4.0.jar")
        jarFile.copyTo(targetJar, overwrite = true)

        val rawDexZip = File(temporaryDir, "kotlin-stdlib-2.4.0-raw.dex.zip")
        if (rawDexZip.exists()) rawDexZip.delete()

        val javaBin = File(System.getProperty("java.home"), "bin/java").let {
            if (it.exists()) it.absolutePath else "java"
        }
        val cp = d8Classpath.files.joinToString(File.pathSeparator) { it.absolutePath }
        val cmd = mutableListOf(
            javaBin,
            "-Xmx1024m",
            "-cp", cp,
            "com.android.tools.r8.D8",
            "--release",
            "--min-api", "21",
            "--output", rawDexZip.absolutePath,
        )
        val sdkJar = androidJarPath.orNull?.let(::File)?.takeIf { it.exists() }
        if (sdkJar != null) {
            cmd += listOf("--lib", sdkJar.absolutePath)
        }
        cmd += jarFile.absolutePath

        val proc = ProcessBuilder(cmd).redirectErrorStream(true).start()
        val output = proc.inputStream.bufferedReader().readText()
        val exitCode = proc.waitFor()
        if (exitCode != 0 || !rawDexZip.exists()) {
            throw GradleException("D8 failed while dexing kotlin-stdlib-2.4.0.jar (exit=$exitCode):\n$output")
        }

        val targetDexZip = File(kotlincDir, "kotlin-stdlib-2.4.0.dex.zip")
        writeDeterministicZip(rawDexZip, targetDexZip)
        val dexSha = sha256(targetDexZip)
        File(kotlincDir, "kotlin-stdlib-2.4.0.dex.zip.sha256").writeText(dexSha, Charsets.UTF_8)
        logger.lifecycle("Prepared bundled kotlinc stdlib: jar=$actualJarSha, dexZip=$dexSha (${targetDexZip.length() / 1024} KB)")
    }

    private fun writeDeterministicZip(sourceZip: File, destZip: File) {
        ZipFile(sourceZip).use { zip ->
            val entries = zip.entries().toList().sortedBy { it.name }
            ZipOutputStream(FileOutputStream(destZip)).use { zos ->
                for (entry in entries) {
                    if (entry.isDirectory) continue
                    val normalized = ZipEntry(entry.name).apply {
                        time = 0L
                    }
                    zos.putNextEntry(normalized)
                    zip.getInputStream(entry).use { it.copyTo(zos) }
                    zos.closeEntry()
                }
            }
        }
    }

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { ins ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = ins.read(buf)
                if (read <= 0) break
                md.update(buf, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
