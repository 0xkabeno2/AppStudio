package com.cue.pocketappbuilder.deps

import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader

object PomParser {

    fun parsePom(xml: String): ParsedPom {
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
        val parser = factory.newPullParser().apply { setInput(StringReader(xml)) }

        var groupId = ""
        var artifactId = ""
        var version = ""
        var packaging = "jar"

        var parentGroup = ""
        var parentArtifact = ""
        var parentVersion = ""

        val properties = mutableMapOf<String, String>()
        val depMgmt = mutableListOf<PomDependency>()
        val deps = mutableListOf<PomDependency>()

        val path = ArrayDeque<String>()
        var currentDepGroup = ""
        var currentDepArtifact = ""
        var currentDepVersion: String? = null
        var currentDepScope = "compile"
        var currentDepType = "jar"
        var currentDepOptional = false
        var currentExclusions = mutableListOf<Exclusion>()
        var currentExclGroup = ""
        var currentExclArtifact = ""

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    path.addLast(parser.name)
                    val joined = path.joinToString("/")
                    when {
                        joined == "project/dependencyManagement/dependencies/dependency" ||
                            joined == "project/dependencies/dependency" -> {
                            currentDepGroup = ""
                            currentDepArtifact = ""
                            currentDepVersion = null
                            currentDepScope = "compile"
                            currentDepType = "jar"
                            currentDepOptional = false
                            currentExclusions = mutableListOf()
                        }
                        joined.endsWith("/exclusions/exclusion") -> {
                            currentExclGroup = ""
                            currentExclArtifact = ""
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    val text = parser.text.orEmpty().trim()
                    if (text.isNotEmpty()) {
                        val joined = path.joinToString("/")
                        when {
                            joined == "project/groupId" -> groupId = text
                            joined == "project/artifactId" -> artifactId = text
                            joined == "project/version" -> version = text
                            joined == "project/packaging" -> packaging = text
                            joined == "project/parent/groupId" -> parentGroup = text
                            joined == "project/parent/artifactId" -> parentArtifact = text
                            joined == "project/parent/version" -> parentVersion = text
                            joined.startsWith("project/properties/") -> {
                                val propName = path.last()
                                properties[propName] = text
                            }
                            joined == "project/dependencyManagement/dependencies/dependency/groupId" ||
                                joined == "project/dependencies/dependency/groupId" -> currentDepGroup = text
                            joined == "project/dependencyManagement/dependencies/dependency/artifactId" ||
                                joined == "project/dependencies/dependency/artifactId" -> currentDepArtifact = text
                            joined == "project/dependencyManagement/dependencies/dependency/version" ||
                                joined == "project/dependencies/dependency/version" -> currentDepVersion = text
                            joined == "project/dependencyManagement/dependencies/dependency/scope" ||
                                joined == "project/dependencies/dependency/scope" -> currentDepScope = text
                            joined == "project/dependencyManagement/dependencies/dependency/type" ||
                                joined == "project/dependencies/dependency/type" -> currentDepType = text
                            joined == "project/dependencyManagement/dependencies/dependency/optional" ||
                                joined == "project/dependencies/dependency/optional" -> currentDepOptional = text.equals("true", true)
                            joined.endsWith("/exclusions/exclusion/groupId") -> currentExclGroup = text
                            joined.endsWith("/exclusions/exclusion/artifactId") -> currentExclArtifact = text
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val joined = path.joinToString("/")
                    when {
                        joined == "project/dependencyManagement/dependencies/dependency" -> {
                            if (currentDepGroup.isNotBlank() && currentDepArtifact.isNotBlank()) {
                                depMgmt += PomDependency(
                                    groupId = currentDepGroup,
                                    artifactId = currentDepArtifact,
                                    version = currentDepVersion,
                                    scope = currentDepScope,
                                    optional = currentDepOptional,
                                    exclusions = currentExclusions.toList(),
                                    type = currentDepType,
                                    isPlatform = currentDepType.equals("pom", ignoreCase = true) &&
                                        currentDepScope.equals("import", ignoreCase = true),
                                )
                            }
                        }
                        joined == "project/dependencies/dependency" -> {
                            if (currentDepGroup.isNotBlank() && currentDepArtifact.isNotBlank()) {
                                deps += PomDependency(
                                    groupId = currentDepGroup,
                                    artifactId = currentDepArtifact,
                                    version = currentDepVersion,
                                    scope = currentDepScope,
                                    optional = currentDepOptional,
                                    exclusions = currentExclusions.toList(),
                                    type = currentDepType,
                                    isPlatform = false,
                                )
                            }
                        }
                        joined.endsWith("/exclusions/exclusion") -> {
                            if (currentExclGroup.isNotBlank() || currentExclArtifact.isNotBlank()) {
                                currentExclusions += Exclusion(
                                    groupId = currentExclGroup.ifBlank { "*" },
                                    artifactId = currentExclArtifact.ifBlank { "*" },
                                )
                            }
                        }
                    }
                    if (path.isNotEmpty()) path.removeLast()
                }
            }
            event = parser.next()
        }

        val resolvedGroup = groupId.ifBlank { parentGroup }
        val resolvedVersion = version.ifBlank { parentVersion }
        val parent = if (parentGroup.isNotBlank() && parentArtifact.isNotBlank() && parentVersion.isNotBlank()) {
            MavenCoordinate(parentGroup, parentArtifact, parentVersion)
        } else null

        return ParsedPom(
            groupId = resolvedGroup,
            artifactId = artifactId,
            version = resolvedVersion,
            packaging = packaging,
            parent = parent,
            properties = properties,
            dependencyManagement = depMgmt,
            dependencies = deps,
        )
    }

    fun selectBestGradleVariant(moduleJson: String): GradleModuleResolution? {
        return runCatching {
            val root = JSONObject(moduleJson)
            val variants = root.optJSONArray("variants") ?: return null
            var bestScore = Int.MIN_VALUE
            var bestVariant: JSONObject? = null

            for (i in 0 until variants.length()) {
                val v = variants.optJSONObject(i) ?: continue
                val score = scoreGradleVariant(v)
                if (score > bestScore) {
                    bestScore = score
                    bestVariant = v
                }
            }
            val picked = bestVariant ?: return null
            if (bestScore < -200) return null

            val attrs = picked.optJSONObject("attributes")
            val avObj = picked.optJSONObject("available-at")
            val availableAt = if (avObj != null) {
                val avGroup = avObj.optString("group").trim()
                val avModule = avObj.optString("module").trim()
                val avVersion = avObj.optString("version").trim()
                if (avGroup.isNotEmpty() && avModule.isNotEmpty() && avVersion.isNotEmpty()) {
                    GradleAvailableAt(
                        groupId = avGroup,
                        artifactId = avModule,
                        version = avVersion,
                        url = avObj.optString("url").ifBlank { null },
                    )
                } else null
            } else null

            val depsArr = picked.optJSONArray("dependencies")
            val dependencies = buildList {
                if (depsArr != null) {
                    for (i in 0 until depsArr.length()) {
                        val d = depsArr.optJSONObject(i) ?: continue
                        val g = d.optString("group").trim()
                        val m = d.optString("module").trim()
                        val verObj = d.optJSONObject("version")
                        val ver = verObj?.optString("requires")?.ifBlank { null }
                            ?: verObj?.optString("strictly")?.ifBlank { null }
                            ?: verObj?.optString("prefers")?.ifBlank { null }
                        val depAttrs = d.optJSONObject("attributes")
                        val depCategory = depAttrs?.optString("org.gradle.category").orEmpty()
                        val isPlatform = depCategory == "platform" || depCategory == "enforced-platform"
                        val excludesArr = d.optJSONArray("excludes")
                        val exclusions = buildList {
                            if (excludesArr != null) {
                                for (j in 0 until excludesArr.length()) {
                                    val ex = excludesArr.optJSONObject(j) ?: continue
                                    add(Exclusion(ex.optString("group", "*"), ex.optString("module", "*")))
                                }
                            }
                        }
                        if (g.isNotBlank() && m.isNotBlank()) {
                            add(
                                PomDependency(
                                    groupId = g,
                                    artifactId = m,
                                    version = ver,
                                    scope = "compile",
                                    optional = false,
                                    exclusions = exclusions,
                                    type = if (isPlatform) "pom" else "jar",
                                    isPlatform = isPlatform,
                                ),
                            )
                        }
                    }
                }
            }

            val filesArr = picked.optJSONArray("files")
            val fileNames = buildList {
                if (filesArr != null) {
                    for (i in 0 until filesArr.length()) {
                        val f = filesArr.optJSONObject(i) ?: continue
                        val n = f.optString("name").trim()
                        if (n.isNotEmpty()) add(n)
                    }
                }
            }

            GradleModuleResolution(
                variantName = picked.optString("name"),
                category = attrs?.optString("org.gradle.category")?.ifBlank { null },
                usage = attrs?.optString("org.gradle.usage")?.ifBlank { null },
                platformType = attrs?.optString("org.jetbrains.kotlin.platform.type")?.ifBlank { null },
                availableAt = availableAt,
                dependencies = dependencies,
                fileNames = fileNames,
            )
        }.getOrNull()
    }

    private fun scoreGradleVariant(variant: JSONObject): Int {
        val name = variant.optString("name")
        val lowerName = name.lowercase()
        val attrs = variant.optJSONObject("attributes")

        val category = attrs?.optString("org.gradle.category")?.lowercase().orEmpty()
        val usage = attrs?.optString("org.gradle.usage")?.lowercase().orEmpty()
        val platformType = attrs?.optString("org.jetbrains.kotlin.platform.type")?.lowercase().orEmpty()
        val jvmEnv = attrs?.optString("org.gradle.jvm.environment")?.lowercase().orEmpty()
        val buildType = attrs?.optString("com.android.build.api.attributes.BuildTypeAttr")?.lowercase().orEmpty()

        // Never select documentation/sources/signing/test variants
        if (category == "documentation" || category == "verification") return -10_000
        if (lowerName.contains("sources") || lowerName.contains("javadoc") || lowerName.contains("test")) {
            return -10_000
        }
        if (platformType in setOf("native", "js", "wasm")) return -10_000
        if (usage.contains("kotlin-metadata") || lowerName == "metadataapielements") return -500

        var score = 0
        score += when (usage) {
            "java-runtime" -> 120
            "java-api" -> 50
            "kotlin-runtime" -> 90
            "kotlin-api" -> 30
            else -> when {
                usage.contains("runtime") -> 70
                usage.contains("api") -> 25
                else -> 0
            }
        }
        score += when (platformType) {
            "androidjvm" -> 100
            "jvm" -> 60
            "common" -> -40
            else -> 0
        }
        score += when (jvmEnv) {
            "android" -> 40
            "standard-jvm" -> 15
            else -> 0
        }
        score += when (buildType) {
            "release" -> 25
            "debug" -> -15
            else -> 0
        }
        score += when (category) {
            "library" -> 20
            "platform", "enforced-platform" -> 10
            else -> 0
        }

        // Name fallback scoring when Gradle attributes are sparse
        if (lowerName == "releaseruntimepublication" || lowerName == "androidruntimeelements" ||
            lowerName.startsWith("androidruntimeelements")
        ) {
            score += 45
        } else if (lowerName == "runtimeelements" || lowerName.startsWith("jvmruntimeelements")) {
            score += 30
        } else if (lowerName.contains("runtime")) {
            score += 15
        } else if (lowerName.contains("api")) {
            score += 5
        }

        if (variant.has("available-at") || (variant.optJSONArray("files")?.length() ?: 0) > 0) {
            score += 10
        }
        return score
    }

    fun parseGradleModuleDependencies(moduleJson: String): List<PomDependency> =
        selectBestGradleVariant(moduleJson)?.dependencies ?: emptyList()

    fun substituteProperties(value: String?, props: Map<String, String>): String? {
        if (value == null) return null
        var out: String = value
        var guard = 0
        while (out.contains("\${") && guard < 6) {
            guard++
            out = Regex("\\$\\{([^}]+)\\}").replace(out) { m ->
                props[m.groupValues[1]] ?: m.value
            }
        }
        return out
    }
}
