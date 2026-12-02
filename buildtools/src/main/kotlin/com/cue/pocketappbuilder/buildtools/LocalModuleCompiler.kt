package com.cue.pocketappbuilder.buildtools

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class CompiledLocalModule(
    val name: String,
    val jarFile: File,
    val resDir: File?,
    val manifestFile: File?,
)

/**
 * Compiles local Gradle sub-modules declared in PabConfig.modules (e.g. ":shared", ":core")
 * into JARs (+ res/manifest) before compiling the `:app` module.
 */
object LocalModuleCompiler {

    suspend fun compileModules(
        projectRoot: File,
        moduleNames: List<String>,
        buildRoot: File,
        javaLevel: String,
        bootClasspath: List<File>,
        depJars: List<File>,
        kotlinCompilerHook: KotlinCompilerHook?,
        enableCompose: Boolean,
        onLog: (String) -> Unit = {},
    ): Pair<List<CompiledLocalModule>, List<BuildIssue>> {
        if (moduleNames.isEmpty()) return emptyList<CompiledLocalModule>() to emptyList()

        val rootCanonical = projectRoot.canonicalFile
        val compiled = mutableListOf<CompiledLocalModule>()
        val issues = mutableListOf<BuildIssue>()

        for (rawMod in moduleNames) {
            val cleanName = rawMod.trim().trimStart(':').replace(':', '/')
            if (cleanName.isBlank() || cleanName == "app" || cleanName.contains("..")) continue
            val moduleDir = File(rootCanonical, cleanName).canonicalFile
            if (!moduleDir.path.startsWith(rootCanonical.path) || !moduleDir.isDirectory) {
                issues += BuildIssue(
                    file = "pab.json",
                    line = 1,
                    col = 1,
                    severity = IssueSeverity.WARNING,
                    message = "Local module '$rawMod' directory not found.",
                )
                continue
            }

            val modWork = File(buildRoot, "modules/${cleanName.replace('/', '_')}").apply {
                deleteRecursively()
                mkdirs()
            }
            val classesDir = File(modWork, "classes").apply { mkdirs() }
            val javaDir = File(moduleDir, "src/main/java")
            val ktDir = File(moduleDir, "src/main/kotlin")
            val ktFiles = listOf(javaDir, ktDir)
                .filter { it.isDirectory }
                .flatMap { it.walkTopDown().filter { f -> f.isFile && f.extension == "kt" }.toList() }
            val javaFiles = if (javaDir.isDirectory) {
                javaDir.walkTopDown().filter { it.isFile && it.extension == "java" }.toList()
            } else emptyList()

            val priorJars = compiled.map { it.jarFile } + depJars
            if (ktFiles.isNotEmpty()) {
                if (kotlinCompilerHook == null) {
                    issues += BuildIssue("pab.json", 1, 1, IssueSeverity.ERROR, "Module $rawMod requires Kotlin compiler.")
                    return compiled to issues
                }
                val ktRes = kotlinCompilerHook.compileKotlin(
                    KotlinCompileRequest(
                        kotlinFiles = ktFiles,
                        javaFiles = javaFiles,
                        classpathJars = bootClasspath + priorJars,
                        outputClassesDir = classesDir,
                        javaLevel = javaLevel,
                        moduleName = cleanName.replace('/', '_'),
                        projectRoot = projectRoot,
                        enableCompose = enableCompose,
                    ),
                    onLog = onLog,
                )
                issues += ktRes.issues
                if (!ktRes.ok) return compiled to issues
            }

            if (javaFiles.isNotEmpty()) {
                val ecjRes = EcjCompiler.compile(
                    sourceFiles = javaFiles,
                    sourceRoots = listOfNotNull(javaDir.takeIf { it.isDirectory }),
                    bootClasspath = bootClasspath,
                    classpathJars = priorJars + listOf(classesDir),
                    outputDir = classesDir,
                    javaLevel = javaLevel,
                    projectRoot = projectRoot,
                )
                issues += ecjRes.issues
                if (!ecjRes.ok) return compiled to issues
            }

            val jarFile = File(modWork, "${cleanName.replace('/', '_')}.jar")
            packClassesJar(classesDir, jarFile)
            onLog("Compiled local module $rawMod (${jarFile.length() / 1024} KB)")

            compiled += CompiledLocalModule(
                name = cleanName,
                jarFile = jarFile,
                resDir = File(moduleDir, "src/main/res").takeIf { it.isDirectory && (it.listFiles()?.isNotEmpty() == true) },
                manifestFile = File(moduleDir, "src/main/AndroidManifest.xml").takeIf { it.isFile },
            )
        }
        return compiled to issues
    }

    internal fun packClassesJar(classesDir: File, outJar: File) {
        outJar.parentFile?.mkdirs()
        ZipOutputStream(BufferedOutputStream(FileOutputStream(outJar))).use { zos ->
            classesDir.walkTopDown().filter { it.isFile }.forEach { f ->
                val rel = f.relativeTo(classesDir).path.replace('\\', '/')
                zos.putNextEntry(ZipEntry(rel))
                FileInputStream(f).use { it.copyTo(zos) }
                zos.closeEntry()
            }
        }
    }
}
