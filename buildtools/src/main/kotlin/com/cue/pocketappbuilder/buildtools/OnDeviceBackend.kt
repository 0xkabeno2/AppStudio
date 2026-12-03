package com.cue.pocketappbuilder.buildtools

import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.cue.pocketappbuilder.core.crash.CrashReportStore
import com.cue.pocketappbuilder.core.model.PabConfig
import com.cue.pocketappbuilder.core.security.HostAllowlistRegistry
import com.cue.pocketappbuilder.deps.MavenResolver
import com.cue.pocketappbuilder.deps.SimpleManifestMerger
import com.cue.pocketappbuilder.deps.UnsupportedDependencyGuard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

class OnDeviceBackend(
    private val context: Context,
    private val sdkDownloader: SdkDownloader,
    private val mavenResolver: MavenResolver,
    private val signingManager: ApkSigningManager,
    private val crashReportStore: CrashReportStore,
    private val kotlinCompilerHook: KotlinCompilerHook? = null,
    private val hostAllowlistRegistry: HostAllowlistRegistry? = null,
) : BuildBackend {

    override suspend fun build(
        projectRoot: File,
        variant: String,
        releasePassword: String?,
        onLog: (String) -> Unit,
        onStep: (String) -> Unit,
    ): BuildResult = withContext(Dispatchers.IO) {
        val totalStart = System.currentTimeMillis()
        val steps = mutableListOf<BuildStepResult>()
        val issues = mutableListOf<BuildIssue>()
        val allLogs = mutableListOf<String>()
        val pabDir = File(projectRoot, ".pab").apply { mkdirs() }
        val buildDir = File(pabDir, "build/$variant").apply { mkdirs() }

        fun log(msg: String) {
            allLogs += msg
            onLog(msg)
            crashReportStore.logEvent(msg)
        }

        fun failResult(stepName: String, stepStart: Long, errMsg: String): BuildResult {
            steps += BuildStepResult(stepName, ok = false, cached = false, durationMs = System.currentTimeMillis() - stepStart, detail = errMsg)
            log("ERROR [$stepName]: $errMsg")
            val res = BuildResult(
                ok = false,
                variant = variant,
                apkPath = null,
                sizeBytes = 0L,
                durationMs = System.currentTimeMillis() - totalStart,
                steps = steps,
                issues = issues.ifEmpty { listOf(BuildIssue("pab.json", 1, 1, IssueSeverity.ERROR, errMsg)) },
                logTail = allLogs.takeLast(150),
            )
            File(pabDir, "last-build.json").writeText(res.toJson(), Charsets.UTF_8)
            crashReportStore.clearActiveRun()
            return res
        }

        try {
            // Step 1: Validate pab.json, manifest, package, sdk levels, icon
            var sStart = System.currentTimeMillis()
            onStep("Validate configuration")
            crashReportStore.markRunStep("build", "validate", projectRoot.name)
            val pabFile = File(projectRoot, "pab.json")
            if (!pabFile.exists()) return@withContext failResult("Validate", sStart, "Missing pab.json")
            val pab = PabConfig.fromJson(pabFile.readText(Charsets.UTF_8))

            val resolved = pab.resolveVariant(variant)

            // Guard unsupported Gradle plugins / annotation processors
            listOf(File(projectRoot, "build.gradle.kts"), File(projectRoot, "app/build.gradle.kts"))
                .filter { it.exists() }
                .forEach { UnsupportedDependencyGuard.validateGradleScript(it.readText(Charsets.UTF_8), allowCompose = pab.enableCompose) }

            val appManifest = File(projectRoot, "app/src/main/AndroidManifest.xml")
            if (!appManifest.exists()) return@withContext failResult("Validate", sStart, "Missing app/src/main/AndroidManifest.xml")
            require(pab.minSdk >= 21 && pab.targetSdk >= pab.minSdk) {
                "Invalid SDK levels: minSdk=${pab.minSdk}, targetSdk=${pab.targetSdk}"
            }
            if (!sdkDownloader.isAndroidJarValid()) {
                return@withContext failResult("Validate", sStart, "Android SDK Platform 36 not installed. Open Toolchain to download & verify.")
            }
            val aapt2 = File(context.applicationInfo.nativeLibraryDir, "libaapt2.so")
            val elf = ElfInspector.inspectAapt2(aapt2)
            if (!elf.aapt2Exists || !elf.isCompatible) {
                return@withContext failResult("Validate", sStart, elf.diagnosticMessage)
            }
            steps += BuildStepResult("Validate", ok = true, cached = false, durationMs = System.currentTimeMillis() - sStart, detail = "${resolved.effectiveApplicationId} ($variant)")
            log("Validated ${pab.appName} (${resolved.effectiveApplicationId}), Java ${pab.javaLevel}, Compose=${pab.enableCompose}, Minify=${resolved.minifyEnabled}")

            coroutineContext.ensureActive()

            // Dependency resolution (M4 + custom repos)
            sStart = System.currentTimeMillis()
            onStep("Resolve dependencies")
            crashReportStore.markRunStep("build", "dependencies", "${pab.deps.size} roots")
            hostAllowlistRegistry?.allowMavenRepositoryUrls(pab.repos)
            val depsResult = if (pab.deps.isNotEmpty()) {
                mavenResolver.resolve(pab.deps, repositories = pab.repos) { msg -> log("  $msg") }
            } else null
            val apJars = if (pab.annotationProcessors.isNotEmpty()) {
                runCatching {
                    mavenResolver.resolve(pab.annotationProcessors, repositories = pab.repos) { msg -> log("  apt: $msg") }.jarFiles
                }.getOrElse { err ->
                    log("Warning resolving annotation processors: ${err.message}")
                    emptyList()
                }
            } else emptyList()
            steps += BuildStepResult(
                name = "Dependencies",
                ok = true,
                cached = pab.deps.isEmpty(),
                durationMs = System.currentTimeMillis() - sStart,
                detail = if (depsResult == null) "None" else "${depsResult.artifacts.size} artifacts",
            )

            coroutineContext.ensureActive()

            val bootClasspath = listOfNotNull(
                sdkDownloader.androidJarFile,
                sdkDownloader.coreLambdaStubsFile.takeIf { it.exists() },
            )
            val stdlibArtifactsIfKt = if (pab.language == "kotlin" || pab.enableCompose ||
                File(projectRoot, "app/src").walkTopDown().any { it.isFile && it.extension == "kt" }
            ) {
                KotlincStdlibManager(context).ensureExtracted()
            } else null

            // Compile local Gradle sub-modules if declared in pab.modules
            val (localModules, modIssues) = LocalModuleCompiler.compileModules(
                projectRoot = projectRoot,
                moduleNames = pab.modules,
                buildRoot = buildDir,
                javaLevel = pab.javaLevel,
                bootClasspath = bootClasspath,
                depJars = (depsResult?.jarFiles ?: emptyList()) + listOfNotNull(stdlibArtifactsIfKt?.stdlibJar),
                kotlinCompilerHook = kotlinCompilerHook,
                enableCompose = pab.enableCompose,
                onLog = ::log,
            )
            issues += modIssues
            if (modIssues.any { it.severity == IssueSeverity.ERROR }) {
                return@withContext failResult("Local Modules", sStart, modIssues.first { it.severity == IssueSeverity.ERROR }.message)
            }

            // Merge manifest with library & local-module manifests via Android ManifestMerger2
            val mergedManifest = File(buildDir, "AndroidManifest.merged.xml")
            SimpleManifestMerger.merge(
                appManifestFile = appManifest,
                libraryManifests = (depsResult?.aarManifests ?: emptyList()) + localModules.mapNotNull { it.manifestFile },
                applicationId = resolved.effectiveApplicationId,
                outputFile = mergedManifest,
                minSdkVersion = pab.minSdk,
                targetSdkVersion = pab.targetSdk,
                manifestPlaceholders = resolved.manifestPlaceholders,
                onLog = ::log,
            )

            // Incremental fingerprint check (Step 11)
            val inputHash = computeProjectInputHash(projectRoot, mergedManifest, pab, variant)
            val hashMarker = File(buildDir, "last_input_hash.txt")
            val finalApk = File(buildDir, "app-$variant.apk")
            if (hashMarker.exists() && hashMarker.readText() == inputHash && finalApk.exists()) {
                log("No source/resource/manifest changes detected — incremental cache hit!")
                steps += BuildStepResult("Incremental Cache", ok = true, cached = true, durationMs = System.currentTimeMillis() - totalStart, detail = "Reused up-to-date APK")
                val cachedRes = BuildResult(
                    ok = true,
                    variant = variant,
                    apkPath = finalApk.absolutePath,
                    sizeBytes = finalApk.length(),
                    durationMs = System.currentTimeMillis() - totalStart,
                    steps = steps,
                    issues = emptyList(),
                    logTail = allLogs.takeLast(150),
                )
                File(pabDir, "last-build.json").writeText(cachedRes.toJson(), Charsets.UTF_8)
                crashReportStore.clearActiveRun()
                return@withContext cachedRes
            }

            // Step 2: aapt2 compile resources (cached by file SHA-256)
            sStart = System.currentTimeMillis()
            onStep("Compile resources (aapt2)")
            crashReportStore.markRunStep("build", "aapt2_compile")
            val flatCache = File(buildDir, "flat_cache").apply { mkdirs() }
            val appResDir = File(projectRoot, "app/src/main/res")
            val flatFiles = mutableListOf<File>()
            var resHits = 0
            var resCompiled = 0

            val resDirsToCompile = buildList {
                if (appResDir.isDirectory) add(appResDir to "app")
                localModules.forEachIndexed { idx, mod -> mod.resDir?.let { add(it to "mod$idx") } }
                depsResult?.resDirs?.forEachIndexed { idx, dir -> add(dir to "lib$idx") }
            }

            for ((rDir, tag) in resDirsToCompile) {
                val files = rDir.walkTopDown().filter { it.isFile }.toList()
                for (resFile in files) {
                    coroutineContext.ensureActive()
                    val sha = ElfInspector.sha256(resFile).take(16)
                    val rel = resFile.relativeTo(rDir).path.replace('\\', '_').replace('/', '_')
                    val flatTarget = File(flatCache, "${tag}_${rel}_${sha}.flat")
                    if (flatTarget.exists() && flatTarget.length() > 0) {
                        flatFiles += flatTarget
                        resHits++
                    } else {
                        val tmpDir = File(flatCache, "tmp_$sha").apply { mkdirs() }
                        val procOut = runProcess(listOf(aapt2.absolutePath, "compile", resFile.absolutePath, "-o", tmpDir.absolutePath))
                        if (procOut.first != 0) {
                            tmpDir.deleteRecursively()
                            val relPath = runCatching { resFile.relativeTo(projectRoot).path.replace('\\', '/') }.getOrDefault(resFile.name)
                            issues += BuildIssue(relPath, 1, 1, IssueSeverity.ERROR, procOut.second.trim())
                            return@withContext failResult("aapt2 compile", sStart, procOut.second.trim())
                        }
                        val produced = tmpDir.listFiles()?.firstOrNull()
                        if (produced != null) {
                            produced.renameTo(flatTarget)
                            flatFiles += flatTarget
                            resCompiled++
                        }
                        tmpDir.deleteRecursively()
                    }
                }
            }
            steps += BuildStepResult("aapt2 compile", ok = true, cached = resCompiled == 0 && resHits > 0, durationMs = System.currentTimeMillis() - sStart, detail = "$resCompiled compiled, $resHits cached")
            log("aapt2 compile: $resCompiled compiled, $resHits cached")

            coroutineContext.ensureActive()

            // Step 3: aapt2 link
            sStart = System.currentTimeMillis()
            onStep("Link resources (aapt2)")
            crashReportStore.markRunStep("build", "aapt2_link")
            val genDir = File(buildDir, "gen").apply { deleteRecursively(); mkdirs() }
            val resourcesAp_ = File(buildDir, "resources.ap_")
            val aaptProguardRules = File(buildDir, "aapt_rules.pro")
            val linkCmd = mutableListOf(
                aapt2.absolutePath, "link",
                "-I", sdkDownloader.androidJarFile.absolutePath,
                "--manifest", mergedManifest.absolutePath,
                "--auto-add-overlay",
                "--min-sdk-version", pab.minSdk.toString(),
                "--target-sdk-version", pab.targetSdk.toString(),
                "--version-code", pab.versionCode.toString(),
                "--version-name", resolved.effectiveVersionName,
                "--java", genDir.absolutePath,
                "--proguard", aaptProguardRules.absolutePath,
                "-o", resourcesAp_.absolutePath,
            )
            val extraPkgs = depsResult?.extraPackages?.filter { it != pab.packageName }.orEmpty()
            if (extraPkgs.isNotEmpty()) {
                linkCmd += listOf("--extra-packages", extraPkgs.joinToString(":"))
            }
            val flatListFile = File(buildDir, "flat_files.txt")
            flatListFile.writeText(flatFiles.joinToString("\n") { it.absolutePath })
            linkCmd += "@${flatListFile.absolutePath}"

            val linkOut = runProcess(linkCmd)
            if (linkOut.first != 0) {
                issues += parseAapt2LinkIssues(linkOut.second, projectRoot)
                return@withContext failResult("aapt2 link", sStart, linkOut.second.trim())
            }
            BuildConfigGenerator.generate(genDir = genDir, pab = pab, variant = variant)
            steps += BuildStepResult("aapt2 link", ok = true, cached = false, durationMs = System.currentTimeMillis() - sStart, detail = "resources.ap_ + R.java + BuildConfig.java")
            log("aapt2 link complete (${resourcesAp_.length() / 1024} KB)")

            coroutineContext.ensureActive()

            // Step 4: Compile Kotlin (only when .kt sources exist; Java-only projects never touch :kotlinc) + Java (ECJ 3.18.0)
            sStart = System.currentTimeMillis()
            onStep("Compile sources")
            crashReportStore.markRunStep("build", "compile_sources")
            val classesDir = File(buildDir, "classes").apply { deleteRecursively(); mkdirs() }
            val srcRoot = File(projectRoot, "app/src/main/java")
            val ktRoot = File(projectRoot, "app/src/main/kotlin")
            val kotlinFiles = listOf(srcRoot, ktRoot)
                .filter { it.isDirectory }
                .flatMap { it.walkTopDown().filter { f -> f.isFile && f.extension == "kt" }.toList() }

            val javaFiles = buildList {
                addAll(genDir.walkTopDown().filter { it.isFile && it.extension == "java" }.toList())
                if (srcRoot.isDirectory) {
                    addAll(srcRoot.walkTopDown().filter { it.isFile && it.extension == "java" }.toList())
                }
            }

            val allDepJars = (depsResult?.jarFiles ?: emptyList()) + localModules.map { it.jarFile }
            var kotlinStdlibArtifacts: KotlincStdlibArtifacts? = null
            if (kotlinFiles.isNotEmpty()) {
                val kStart = System.currentTimeMillis()
                val stdlib = stdlibArtifactsIfKt ?: KotlincStdlibManager(context).ensureExtracted()
                kotlinStdlibArtifacts = stdlib
                val kotlincCacheDir = File(buildDir, "kotlinc_classes")
                val kotlincHashFile = File(buildDir, "kotlinc_input_hash.txt")
                val kotlincHash = computeKotlincInputHash(
                    kotlinFiles = kotlinFiles,
                    javaFiles = javaFiles,
                    classpathJars = bootClasspath + stdlib.stdlibJar + allDepJars,
                    javaLevel = "${pab.javaLevel}|compose=${pab.enableCompose}",
                    packageName = pab.packageName,
                )
                val hasCachedClasses = kotlincCacheDir.isDirectory &&
                    kotlincCacheDir.walkTopDown().any { it.isFile && it.extension == "class" }
                if (kotlincHashFile.exists() && kotlincHashFile.readText() == kotlincHash && hasCachedClasses) {
                    copyDirectoryContents(kotlincCacheDir, classesDir)
                    steps += BuildStepResult(
                        name = "Kotlin Compile",
                        ok = true,
                        cached = true,
                        durationMs = System.currentTimeMillis() - kStart,
                        detail = "${kotlinFiles.size} Kotlin (cached)",
                    )
                    log("Kotlin Compile: cache hit (${kotlinFiles.size} .kt file(s))")
                } else {
                    if (kotlinCompilerHook == null) {
                        return@withContext failResult(
                            "Kotlin Compile",
                            kStart,
                            "Kotlin compiler service is not available on this device/build yet.",
                        )
                    }
                    onStep("Compile Kotlin (kotlinc 2.4.0)")
                    val ktRes = kotlinCompilerHook.compileKotlin(
                        KotlinCompileRequest(
                            kotlinFiles = kotlinFiles,
                            javaFiles = javaFiles,
                            classpathJars = bootClasspath + stdlib.stdlibJar + allDepJars,
                            outputClassesDir = classesDir,
                            javaLevel = pab.javaLevel,
                            moduleName = pab.packageName,
                            projectRoot = projectRoot,
                            enableCompose = pab.enableCompose,
                        ),
                        onLog = ::log,
                    )
                    issues += ktRes.issues
                    if (!ktRes.ok || ktRes.issues.any { it.severity == IssueSeverity.ERROR }) {
                        val firstMsg = ktRes.issues.firstOrNull { it.severity == IssueSeverity.ERROR }?.message
                            ?: ktRes.logs.lastOrNull()
                            ?: "Kotlin compilation failed"
                        return@withContext failResult("Kotlin Compile", kStart, firstMsg)
                    }
                    kotlincCacheDir.deleteRecursively()
                    copyDirectoryContents(classesDir, kotlincCacheDir)
                    kotlincHashFile.writeText(kotlincHash, Charsets.UTF_8)
                    steps += BuildStepResult(
                        name = "Kotlin Compile",
                        ok = true,
                        cached = false,
                        durationMs = System.currentTimeMillis() - kStart,
                        detail = "${kotlinFiles.size} Kotlin",
                    )
                    log("Kotlin Compile: ${kotlinFiles.size} file(s) in ${System.currentTimeMillis() - kStart} ms")
                }
            }

            val ecjClasspathJars = buildList {
                kotlinStdlibArtifacts?.stdlibJar?.let { add(it) }
                addAll(allDepJars)
            }
            val aptGenDir = File(genDir, "apt")
            val ecjResult = EcjCompiler.compile(
                sourceFiles = javaFiles,
                sourceRoots = listOfNotNull(genDir, srcRoot.takeIf { it.isDirectory }),
                bootClasspath = bootClasspath,
                classpathJars = ecjClasspathJars,
                outputDir = classesDir,
                javaLevel = pab.javaLevel,
                projectRoot = projectRoot,
                annotationProcessorJars = apJars,
                generatedAptDir = if (apJars.isNotEmpty()) aptGenDir else null,
            )
            issues += ecjResult.issues
            if (ecjResult.rawOutput.isNotBlank()) log(ecjResult.rawOutput.trim())
            if (!ecjResult.ok) {
                val firstErr = ecjResult.issues.firstOrNull { it.severity == IssueSeverity.ERROR }?.message
                    ?: "ECJ compilation failed"
                return@withContext failResult("ECJ Compile", sStart, firstErr)
            }
            steps += BuildStepResult("Compile", ok = true, cached = false, durationMs = System.currentTimeMillis() - sStart, detail = "${javaFiles.size} Java, ${kotlinFiles.size} Kotlin")

            coroutineContext.ensureActive()

            // Step 5: D8 Dexing or R8 Shrink + Minify
            sStart = System.currentTimeMillis()
            val dexDir = File(buildDir, "dex").apply { mkdirs() }
            val classFiles = classesDir.walkTopDown().filter { it.isFile && it.extension == "class" }.toList()
            val libJars = allDepJars.toMutableList()
            val dexFiles = if (resolved.minifyEnabled) {
                onStep("Shrink & Dex (R8)")
                crashReportStore.markRunStep("build", "r8_shrink")
                val projectPgFiles = resolved.proguardFiles.mapNotNull { rel ->
                    val candidate = runCatching { File(projectRoot.canonicalFile, rel).canonicalFile }.getOrNull()
                    if (candidate != null && candidate.path.startsWith(projectRoot.canonicalFile.path) && candidate.isFile) {
                        candidate
                    } else null
                } + listOfNotNull(File(projectRoot, "app/proguard-rules.pro").takeIf { it.isFile })
                val allRules = (listOfNotNull(aaptProguardRules.takeIf { it.exists() }) +
                    (depsResult?.proguardFiles ?: emptyList()) + projectPgFiles).distinctBy { it.absolutePath }
                val r8Dex = R8Shrinker.shrinkAndDex(
                    appClassFiles = classFiles,
                    libraryJars = libJars,
                    extraClasspathJars = listOfNotNull(kotlinStdlibArtifacts?.stdlibJar),
                    androidJar = sdkDownloader.androidJarFile,
                    proguardFiles = allRules,
                    outputDexDir = dexDir,
                    workDir = File(buildDir, "r8_work"),
                    minApi = pab.minSdk,
                )
                steps += BuildStepResult("R8 Shrink & Dex", ok = true, cached = false, durationMs = System.currentTimeMillis() - sStart, detail = "${r8Dex.size} dex file(s), ${allRules.size} rule file(s)")
                log("R8 shrunk & produced ${r8Dex.joinToString { it.name }}")
                r8Dex
            } else {
                onStep("Dex with D8")
                crashReportStore.markRunStep("build", "d8_dex")
                val d8Dex = D8Dexer.dexClassesAndMerge(
                    appClassFiles = classFiles,
                    libraryJars = libJars,
                    androidJar = sdkDownloader.androidJarFile,
                    preDexCacheDir = File(mavenResolver.cacheRoot, "dexed"),
                    outputDexDir = dexDir,
                    isRelease = variant == "release",
                    minApi = pab.minSdk,
                    preDexedArchives = listOfNotNull(kotlinStdlibArtifacts?.stdlibDexZip),
                    extraClasspathJars = listOfNotNull(kotlinStdlibArtifacts?.stdlibJar),
                )
                steps += BuildStepResult("D8 Dex", ok = true, cached = false, durationMs = System.currentTimeMillis() - sStart, detail = "${d8Dex.size} dex file(s)")
                log("D8 produced ${d8Dex.joinToString { it.name }}")
                d8Dex
            }

            coroutineContext.ensureActive()

            // Step 6 & 7: Package & Align unsigned APK (4B stored, 16384B .so)
            sStart = System.currentTimeMillis()
            onStep("Package & align APK")
            crashReportStore.markRunStep("build", "package_align")
            val unsignedApk = File(buildDir, "app-$variant-unsigned.apk")
            val assetsDirs = buildList {
                File(projectRoot, "app/src/main/assets").takeIf { it.isDirectory }?.let { add(it) }
                depsResult?.assetsDirs?.let { addAll(it) }
            }
            val jniDirs = buildList {
                File(projectRoot, "app/src/main/jniLibs").takeIf { it.isDirectory }?.let { add(it) }
                depsResult?.jniDirs?.let { addAll(it) }
            }
            ApkZipAligner.packageAndAlign(resourcesAp_, dexFiles, assetsDirs, jniDirs, unsignedApk)
            steps += BuildStepResult("Package & Align", ok = true, cached = false, durationMs = System.currentTimeMillis() - sStart, detail = "${unsignedApk.length() / 1024} KB")

            coroutineContext.ensureActive()

            // Step 8: Sign & verify with apksig (v2 + v3)
            sStart = System.currentTimeMillis()
            onStep("Sign & verify APK")
            crashReportStore.markRunStep("build", "apksig_sign")
            val alias = pab.releaseKeyAlias
            if (variant == "preview") {
                // Live preview APKs are loaded in-process by the Studio, never installed: skip signing (K fast path).
                finalApk.delete(); unsignedApk.copyTo(finalApk, overwrite = true)
            } else if (variant == "release" && !alias.isNullOrBlank()) {
                require(!releasePassword.isNullOrBlank()) {
                    "Release keystore password is required for signing with '$alias'."
                }
                signingManager.signAndVerifyRelease(unsignedApk, finalApk, alias, releasePassword, minSdk = pab.minSdk)
            } else {
                signingManager.signAndVerifyDebug(unsignedApk, finalApk, minSdk = pab.minSdk)
            }
            unsignedApk.delete()
            val schemeLabel = if (pab.minSdk < 24) "v1+v2+v3 verified" else "v2+v3 verified"
            steps += BuildStepResult("Sign & Verify", ok = true, cached = false, durationMs = System.currentTimeMillis() - sStart, detail = schemeLabel)

            // Save incremental input hash marker
            hashMarker.writeText(inputHash, Charsets.UTF_8)

            val res = BuildResult(
                ok = true,
                variant = variant,
                apkPath = finalApk.absolutePath,
                sizeBytes = finalApk.length(),
                durationMs = System.currentTimeMillis() - totalStart,
                steps = steps,
                issues = issues,
                logTail = allLogs.takeLast(150),
            )
            File(pabDir, "last-build.json").writeText(res.toJson(), Charsets.UTF_8)
            crashReportStore.clearActiveRun()
            log("BUILD SUCCESSFUL in ${res.durationMs} ms (${finalApk.length() / 1024} KB)")
            res
        } catch (ce: CancellationException) {
            crashReportStore.clearActiveRun()
            throw ce
        } catch (t: Throwable) {
            failResult("Pipeline", totalStart, t.message ?: t.javaClass.simpleName)
        }
    }

    override suspend fun buildBundle(
        projectRoot: File,
        variant: String,
        releasePassword: String?,
        onLog: (String) -> Unit,
        onStep: (String) -> Unit,
    ): BundleResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val logs = mutableListOf<String>()
        fun log(msg: String) {
            logs += msg
            onLog(msg)
        }

        val buildRes = build(
            projectRoot = projectRoot,
            variant = variant,
            releasePassword = releasePassword,
            onLog = ::log,
            onStep = onStep,
        )
        if (!buildRes.ok) {
            return@withContext BundleResult(
                ok = false,
                aabPath = null,
                sizeBytes = 0L,
                durationMs = System.currentTimeMillis() - start,
                message = buildRes.issues.firstOrNull()?.message ?: "APK compilation failed prior to AAB packaging.",
                logTail = logs.takeLast(150),
            )
        }

        return@withContext try {
            onStep("Package Android App Bundle (.aab)")
            val pab = PabConfig.fromJson(File(projectRoot, "pab.json").readText(Charsets.UTF_8))
            val resolved = pab.resolveVariant(variant)
            val buildDir = File(projectRoot, ".pab/build/$variant")
            val mergedManifest = File(buildDir, "AndroidManifest.merged.xml")
            val flatListFile = File(buildDir, "flat_files.txt")
            val aapt2 = File(context.applicationInfo.nativeLibraryDir, "libaapt2.so")
            val protoAp_ = File(buildDir, "resources-proto.ap_")

            val protoCmd = mutableListOf(
                aapt2.absolutePath, "link",
                "--proto-format",
                "-I", sdkDownloader.androidJarFile.absolutePath,
                "--manifest", mergedManifest.absolutePath,
                "--auto-add-overlay",
                "--min-sdk-version", pab.minSdk.toString(),
                "--target-sdk-version", pab.targetSdk.toString(),
                "--version-code", pab.versionCode.toString(),
                "--version-name", resolved.effectiveVersionName,
                "-o", protoAp_.absolutePath,
            )
            if (flatListFile.exists()) protoCmd += "@${flatListFile.absolutePath}"
            val protoOut = runProcess(protoCmd)
            if (protoOut.first != 0) {
                error("aapt2 --proto-format failed: ${protoOut.second.trim()}")
            }

            val dexFiles = File(buildDir, "dex").listFiles { f -> f.isFile && f.extension == "dex" }?.toList().orEmpty()
            val assetsDirs = listOfNotNull(File(projectRoot, "app/src/main/assets").takeIf { it.isDirectory })
            val jniDirs = listOfNotNull(File(projectRoot, "app/src/main/jniLibs").takeIf { it.isDirectory })
            val signingCreds = if (variant == "release" && !pab.releaseKeyAlias.isNullOrBlank() && !releasePassword.isNullOrBlank()) {
                signingManager.getReleaseSigningCredentials(pab.releaseKeyAlias!!, releasePassword)
            } else {
                signingManager.getDebugSigningCredentials()
            }
            val aabOut = File(buildDir, "app-$variant.aab")
            AabBuilder.assembleBundle(
                protoResourcesZip = protoAp_,
                dexFiles = dexFiles,
                assetsDirs = assetsDirs,
                jniDirs = jniDirs,
                outputAab = aabOut,
                signingKey = signingCreds,
            )
            log("Bundle exported: ${aabOut.name} (${aabOut.length() / 1024} KB)")
            BundleResult(
                ok = true,
                aabPath = aabOut.absolutePath,
                sizeBytes = aabOut.length(),
                durationMs = System.currentTimeMillis() - start,
                message = "Signed Android App Bundle ready (${aabOut.length() / 1024} KB).",
                logTail = logs.takeLast(150),
            )
        } catch (t: Throwable) {
            BundleResult(
                ok = false,
                aabPath = null,
                sizeBytes = 0L,
                durationMs = System.currentTimeMillis() - start,
                message = "AAB packaging failed: ${t.message ?: t.javaClass.simpleName}",
                logTail = logs.takeLast(150),
            )
        }
    }

    private fun computeKotlincInputHash(
        kotlinFiles: List<File>,
        javaFiles: List<File>,
        classpathJars: List<File>,
        javaLevel: String,
        packageName: String,
    ): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update("$javaLevel|$packageName".toByteArray())
        (kotlinFiles + javaFiles).sortedBy { it.path }.forEach { f ->
            md.update(f.path.toByteArray())
            md.update(f.length().toString().toByteArray())
            md.update(ElfInspector.sha256(f).toByteArray())
        }
        classpathJars.filter { it.exists() }.sortedBy { it.path }.forEach { j ->
            md.update(j.path.toByteArray())
            md.update(j.length().toString().toByteArray())
            md.update(j.lastModified().toString().toByteArray())
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun copyDirectoryContents(src: File, dst: File) {
        if (!src.isDirectory) return
        src.walkTopDown().forEach { file ->
            val rel = file.relativeTo(src)
            val target = File(dst, rel.path)
            if (file.isDirectory) {
                target.mkdirs()
            } else {
                target.parentFile?.mkdirs()
                file.copyTo(target, overwrite = true)
            }
        }
    }

    private fun computeProjectInputHash(
        projectRoot: File,
        mergedManifest: File,
        pab: PabConfig,
        variant: String,
    ): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update("$variant|${pab.toJson()}".toByteArray())
        if (mergedManifest.exists()) md.update(mergedManifest.readBytes())
        val roots = buildList {
            add(File(projectRoot, "app/src/main"))
            pab.modules.forEach { mod ->
                val clean = mod.trim().trimStart(':').replace(':', '/')
                if (clean.isNotBlank() && !clean.contains("..")) {
                    add(File(projectRoot, clean))
                }
            }
        }
        roots.filter { it.isDirectory }.forEach { dir ->
            dir.walkTopDown()
                .filter { it.isFile }
                .sortedBy { it.path }
                .forEach { f ->
                    md.update(f.relativeTo(projectRoot).path.toByteArray())
                    md.update(f.lastModified().toString().toByteArray())
                    md.update(f.length().toString().toByteArray())
                }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun parseAapt2LinkIssues(output: String, projectRoot: File): List<BuildIssue> {
        val regex = Regex("^(.+?):(\\d+):\\s*(error|warning):\\s*(.+)$", RegexOption.IGNORE_CASE)
        return output.lines().mapNotNull { line ->
            val m = regex.matchEntire(line.trim()) ?: return@mapNotNull null
            val f = runCatching { File(m.groupValues[1]).relativeTo(projectRoot).path.replace('\\', '/') }
                .getOrDefault(m.groupValues[1])
            BuildIssue(
                file = f,
                line = m.groupValues[2].toIntOrNull() ?: 1,
                col = 1,
                severity = if (m.groupValues[3].equals("warning", true)) IssueSeverity.WARNING else IssueSeverity.ERROR,
                message = m.groupValues[4],
            )
        }
    }

    private fun runProcess(command: List<String>): Pair<Int, String> {
        val proc = ProcessBuilder(command).redirectErrorStream(true).start()
        val out = proc.inputStream.bufferedReader().readText()
        val code = proc.waitFor()
        return code to out
    }
}

object ApkDistributionHelper {

    fun installViaPackageInstaller(
        context: Context,
        apkFile: File,
        statusAction: String,
    ) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            session.openWrite("app.apk", 0, apkFile.length()).use { out ->
                FileInputStream(apkFile).use { ins -> ins.copyTo(out) }
                session.fsync(out)
            }
            val intent = Intent(statusAction).setPackage(context.packageName)
            val flags = if (Build.VERSION.SDK_INT >= 31) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pendingIntent = PendingIntent.getBroadcast(context, sessionId, intent, flags)
            session.commit(pendingIntent.intentSender)
        }
    }

    fun exportApkToDownloads(context: Context, apkFile: File, displayName: String): Uri? =
        exportArtifactToDownloads(context, apkFile, displayName, "application/vnd.android.package-archive")

    fun exportArtifactToDownloads(
        context: Context,
        artifactFile: File,
        displayName: String,
        mimeType: String,
    ): Uri? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, displayName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            if (Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/PocketAppStudio/Builds")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
        }
        val collection = if (Build.VERSION.SDK_INT >= 29) {
            MediaStore.Downloads.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Files.getContentUri("external")
        }
        val uri = resolver.insert(collection, values) ?: return null
        resolver.openOutputStream(uri)?.use { out ->
            FileInputStream(artifactFile).use { ins -> ins.copyTo(out) }
        }
        if (Build.VERSION.SDK_INT >= 29) {
            val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
        }
        return uri
    }

    fun shareFileUri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}
