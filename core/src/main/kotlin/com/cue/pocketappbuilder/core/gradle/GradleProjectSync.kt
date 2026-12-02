package com.cue.pocketappbuilder.core.gradle

import com.cue.pocketappbuilder.core.model.BuildConfigField
import com.cue.pocketappbuilder.core.model.PabBuildTypeConfig
import com.cue.pocketappbuilder.core.model.PabConfig
import java.io.File

/**
 * Bidirectional sync between Pocket App Studio `pab.json` and standard Gradle projects
 * (`gradle/libs.versions.toml`, `settings.gradle.kts`, root `build.gradle.kts`, `app/build.gradle.kts`).
 */
object GradleProjectSync {

    fun parseVersionCatalog(tomlText: String): Map<String, String> {
        val versions = mutableMapOf<String, String>()
        val libraries = mutableMapOf<String, String>()
        var section = ""

        tomlText.lines().forEach { rawLine ->
            val line = rawLine.substringBefore('#').trim()
            if (line.isEmpty()) return@forEach
            if (line.startsWith("[") && line.endsWith("]")) {
                section = line.removeSurrounding("[", "]").trim()
                return@forEach
            }
            val eqIdx = line.indexOf('=')
            if (eqIdx <= 0) return@forEach
            val key = line.substring(0, eqIdx).trim()
            val value = line.substring(eqIdx + 1).trim()

            when (section) {
                "versions" -> {
                    val v = value.trim('"', '\'')
                    if (v.isNotEmpty()) versions[key] = v
                }
                "libraries" -> {
                    val coord = parseCatalogLibraryEntry(value, versions)
                    if (coord != null) {
                        libraries["libs.${key.replace('-', '.')}"] = coord
                    }
                }
            }
        }
        return libraries
    }

    private fun parseCatalogLibraryEntry(rawValue: String, versions: Map<String, String>): String? {
        if (!rawValue.startsWith("{")) {
            val literal = rawValue.trim('"', '\'')
            return literal.takeIf { it.count { c -> c == ':' } == 2 }
        }
        fun attr(name: String): String? =
            Regex("""$name\s*=\s*"([^"]+)"""").find(rawValue)?.groupValues?.getOrNull(1)

        val module = attr("module")
        val group = attr("group")
        val name = attr("name")
        val directVer = attr("version")
        val verRef = attr("version.ref")
        val resolvedVer = directVer ?: verRef?.let { versions[it] } ?: return null

        return when {
            module != null -> "$module:$resolvedVer"
            group != null && name != null -> "$group:$name:$resolvedVer"
            else -> null
        }
    }

    fun importFromGradle(projectRoot: File): PabConfig? {
        val appGradle = File(projectRoot, "app/build.gradle.kts")
        if (!appGradle.exists()) return null

        val appText = appGradle.readText(Charsets.UTF_8)
        val settingsText = File(projectRoot, "settings.gradle.kts")
            .takeIf { it.exists() }?.readText(Charsets.UTF_8).orEmpty()
        val tomlText = File(projectRoot, "gradle/libs.versions.toml")
            .takeIf { it.exists() }?.readText(Charsets.UTF_8).orEmpty()
        val catalog = if (tomlText.isNotBlank()) parseVersionCatalog(tomlText) else emptyMap()

        val rootName = Regex("""rootProject\.name\s*=\s*"([^"]+)"""")
            .find(settingsText)?.groupValues?.getOrNull(1)
        val appName = extractStringResource(File(projectRoot, "app/src/main/res/values/strings.xml"))
            ?: rootName ?: projectRoot.name

        val packageName = Regex("""applicationId\s*=\s*"([^"]+)"""")
            .find(appText)?.groupValues?.getOrNull(1)
            ?: Regex("""namespace\s*=\s*"([^"]+)"""")
                .find(appText)?.groupValues?.getOrNull(1)
            ?: "com.example.imported"

        val minSdk = Regex("""minSdk\s*=\s*(\d+)""").find(appText)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 26
        val targetSdk = Regex("""targetSdk\s*=\s*(\d+)""").find(appText)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 35
        val versionCode = Regex("""versionCode\s*=\s*(\d+)""").find(appText)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 1
        val versionName = Regex("""versionName\s*=\s*"([^"]+)"""").find(appText)?.groupValues?.getOrNull(1) ?: "1.0"
        val minify = Regex("""isMinifyEnabled\s*=\s*true|minifyEnabled\s*=\s*true""").containsMatchIn(appText)
        val shrinkRes = Regex("""isShrinkResources\s*=\s*true|shrinkResources\s*=\s*true""").containsMatchIn(appText)
        val enableCompose = Regex("""compose\s*=\s*true|kotlin\.compose""").containsMatchIn(appText)

        val javaLevel = when {
            appText.contains("VERSION_11") -> "11"
            appText.contains("VERSION_1_10") -> "10"
            appText.contains("VERSION_1_9") -> "9"
            else -> "1.8"
        }

        val hasKotlin = File(projectRoot, "app/src/main").walkTopDown().any { it.isFile && it.extension == "kt" } ||
            appText.contains("kotlin.android") || enableCompose

        val directDeps = Regex("""(?:implementation|api)\(\s*"([^"]+:[^"]+:[^"]+)"\s*\)""")
            .findAll(appText).map { it.groupValues[1] }.toList()
        val catalogDeps = Regex("""(?:implementation|api)\(\s*(libs\.[A-Za-z0-9_.]+)\s*\)""")
            .findAll(appText).mapNotNull { catalog[it.groupValues[1]] }.toList()

        val includedModules = Regex("""include\(\s*"([^"]+)"\s*\)""")
            .findAll(settingsText)
            .map { it.groupValues[1].trim() }
            .filter { it != ":app" && it.isNotBlank() }
            .distinct()
            .toList()

        val apDeps = Regex("""annotationProcessor\(\s*"([^"]+:[^"]+:[^"]+)"\s*\)""")
            .findAll(appText).map { it.groupValues[1] }.toList()

        val fields = Regex("""buildConfigField\(\s*"([^"]+)"\s*,\s*"([^"]+)"\s*,\s*"(.+?)"\s*\)""")
            .findAll(appText).map {
                BuildConfigField(
                    type = it.groupValues[1],
                    name = it.groupValues[2],
                    value = it.groupValues[3].replace("\\\"", "\"").trim('"'),
                )
            }.toList()

        val repos = buildList {
            if (settingsText.contains("google()") || tomlText.isNotEmpty()) add("https://dl.google.com/dl/android/maven2/")
            if (settingsText.contains("mavenCentral()") || tomlText.isNotEmpty()) add("https://repo1.maven.org/maven2/")
            if (settingsText.contains("jitpack.io")) add(PabConfig.JITPACK_REPO)
        }.ifEmpty { PabConfig.DEFAULT_REPOS }

        return PabConfig(
            appName = appName,
            packageName = packageName,
            minSdk = minSdk,
            targetSdk = targetSdk,
            versionCode = versionCode,
            versionName = versionName,
            javaLevel = javaLevel,
            language = if (hasKotlin) "kotlin" else "java",
            deps = (directDeps + catalogDeps).distinct(),
            repos = repos,
            buildConfigFields = fields,
            minifyEnabled = minify,
            shrinkResources = shrinkRes,
            modules = includedModules,
            annotationProcessors = apDeps,
            enableCompose = enableCompose,
            buildTypes = if (minify || shrinkRes) {
                mapOf("release" to PabBuildTypeConfig(minifyEnabled = minify, shrinkResources = shrinkRes))
            } else {
                emptyMap()
            },
        )
    }

    fun exportToGradle(projectRoot: File, pab: PabConfig) {
        val gradleJava = when (pab.javaLevel) {
            "11" -> "JavaVersion.VERSION_11"
            "10" -> "JavaVersion.VERSION_1_10"
            "9" -> "JavaVersion.VERSION_1_9"
            else -> "JavaVersion.VERSION_1_8"
        }

        // 1. settings.gradle.kts
        val includes = (listOf(":app") + pab.modules.map { if (it.startsWith(':')) it else ":$it" }).distinct()
        val jitpackRepoLine = if (pab.repos.any { it.contains("jitpack.io") }) {
            "\n        maven { url = uri(\"https://jitpack.io\") }"
        } else ""
        File(projectRoot, "settings.gradle.kts").writeText(
            """
            pluginManagement {
                repositories {
                    google()
                    mavenCentral()
                    gradlePluginPortal()
                }
            }
            dependencyResolutionManagement {
                repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
                repositories {
                    google()
                    mavenCentral()$jitpackRepoLine
                }
            }
            rootProject.name = "${pab.appName.replace("\"", "")}"
            ${includes.joinToString("\n") { "include(\"$it\")" }}
            """.trimIndent() + "\n",
            Charsets.UTF_8,
        )

        // 2. root build.gradle.kts
        val composePluginRoot = if (pab.enableCompose) {
            "\n    alias(libs.plugins.kotlin.compose) apply false"
        } else ""
        File(projectRoot, "build.gradle.kts").writeText(
            """
            plugins {
                alias(libs.plugins.android.application) apply false$composePluginRoot
            }
            """.trimIndent() + "\n",
            Charsets.UTF_8,
        )

        // 3. gradle/libs.versions.toml
        val tomlFile = File(projectRoot, "gradle/libs.versions.toml").apply { parentFile?.mkdirs() }
        val libAliases = mutableListOf<Pair<String, String>>()
        val tomlContent = buildString {
            appendLine("[versions]")
            appendLine("""agp = "8.7.3"""")
            appendLine("""kotlin = "2.4.0"""")
            pab.deps.forEachIndexed { idx, spec ->
                val parts = spec.split(':')
                if (parts.size == 3) {
                    val rawKey = "${parts[0].substringAfterLast('.')}-${parts[1]}"
                        .replace(Regex("[^A-Za-z0-9-]"), "-")
                        .lowercase()
                        .let { base -> if (libAliases.any { it.first == base }) "$base-$idx" else base }
                    libAliases += rawKey to spec
                }
            }
            appendLine()
            appendLine("[libraries]")
            libAliases.forEach { (alias, spec) ->
                val (g, a, v) = spec.split(':')
                appendLine("""$alias = { group = "$g", name = "$a", version = "$v" }""")
            }
            appendLine()
            appendLine("[plugins]")
            appendLine("""android-application = { id = "com.android.application", version.ref = "agp" }""")
            if (pab.enableCompose) {
                appendLine("""kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }""")
            }
        }
        tomlFile.writeText(tomlContent, Charsets.UTF_8)

        // 4. app/build.gradle.kts
        val appDir = File(projectRoot, "app").apply { mkdirs() }
        val composePluginApp = if (pab.enableCompose) "\n    alias(libs.plugins.kotlin.compose)" else ""
        val composeFeatures = if (pab.enableCompose) "\n\n    buildFeatures {\n        compose = true\n    }" else ""
        val bcBlock = if (pab.buildConfigFields.isNotEmpty()) {
            "\n        buildFeatures {\n            buildConfig = true\n        }\n" +
                pab.buildConfigFields.joinToString("\n") { f ->
                    val valLit = if (f.type == "String") "\\\"${f.value}\\\"" else f.value
                    """        buildConfigField("${f.type}", "${f.name}", "$valLit")"""
                }
        } else ""

        val depsBlock = buildString {
            pab.modules.forEach { mod ->
                val modName = if (mod.startsWith(':')) mod else ":$mod"
                appendLine("""    implementation(project("$modName"))""")
            }
            libAliases.forEach { (alias, _) ->
                appendLine("""    implementation(libs.${alias.replace('-', '.')})""")
            }
            pab.annotationProcessors.forEach { ap ->
                appendLine("""    annotationProcessor("$ap")""")
            }
        }.trimEnd()

        File(appDir, "build.gradle.kts").writeText(
            """
            plugins {
                alias(libs.plugins.android.application)$composePluginApp
            }

            android {
                namespace = "${pab.packageName}"
                compileSdk = 36

                defaultConfig {
                    applicationId = "${pab.packageName}"
                    minSdk = ${pab.minSdk}
                    targetSdk = ${pab.targetSdk}
                    versionCode = ${pab.versionCode}
                    versionName = "${pab.versionName}"
            $bcBlock
                }

                buildTypes {
                    release {
                        isMinifyEnabled = ${pab.minifyEnabled}
                        isShrinkResources = ${pab.shrinkResources}
                        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
                    }
                }

                compileOptions {
                    sourceCompatibility = $gradleJava
                    targetCompatibility = $gradleJava
                }$composeFeatures
            }

            dependencies {
            $depsBlock
            }
            """.trimIndent() + "\n",
            Charsets.UTF_8,
        )
    }

    private fun extractStringResource(stringsXml: File): String? {
        if (!stringsXml.exists()) return null
        val text = stringsXml.readText(Charsets.UTF_8)
        return Regex("""<string name="app_name">([^<]+)</string>""").find(text)?.groupValues?.getOrNull(1)?.trim()
    }
}
