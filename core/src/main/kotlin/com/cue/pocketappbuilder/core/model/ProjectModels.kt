package com.cue.pocketappbuilder.core.model

import org.json.JSONArray
import org.json.JSONObject

enum class ProjectLanguage(val id: String, val displayName: String) {
    JAVA("java", "Java"),
    KOTLIN_EXPERIMENTAL("kotlin", "Kotlin");

    companion object {
        fun fromId(id: String): ProjectLanguage =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: JAVA
    }
}

enum class ProjectTemplate(
    val id: String,
    val title: String,
    val subtitle: String,
    val language: ProjectLanguage,
    val experimental: Boolean = false,
) {
    EMPTY_JAVA_XML(
        id = "empty_java_xml",
        title = "Empty Activity",
        subtitle = "Java + XML views, Material layout, fast incremental builds",
        language = ProjectLanguage.JAVA,
    ),
    WEBVIEW_JAVA(
        id = "webview_java",
        title = "WebView App",
        subtitle = "Java host + local HTML asset (JS disabled by default)",
        language = ProjectLanguage.JAVA,
    ),
    CANVAS_GAME_JAVA(
        id = "canvas_game_java",
        title = "Canvas Game",
        subtitle = "Java custom View arcade bounce loop with touch controls",
        language = ProjectLanguage.JAVA,
    ),
    KOTLIN_EXPERIMENTAL(
        id = "kotlin_experimental",
        title = "Kotlin Activity",
        subtitle = "Kotlin 2.4.0 + XML views compiled natively on device",
        language = ProjectLanguage.KOTLIN_EXPERIMENTAL,
        experimental = false,
    ),
    COMPOSE_KOTLIN(
        id = "compose_kotlin",
        title = "Compose Activity",
        subtitle = "Kotlin 2.4.0 + Jetpack Compose UI on device",
        language = ProjectLanguage.KOTLIN_EXPERIMENTAL,
        experimental = true,
    );

    companion object {
        fun fromId(id: String): ProjectTemplate =
            entries.firstOrNull { it.id == id } ?: EMPTY_JAVA_XML
    }
}

data class BuildConfigField(
    val type: String,
    val name: String,
    val value: String,
)

data class PabBuildTypeConfig(
    val minifyEnabled: Boolean? = null,
    val shrinkResources: Boolean? = null,
    val applicationIdSuffix: String? = null,
    val versionNameSuffix: String? = null,
    val manifestPlaceholders: Map<String, String> = emptyMap(),
    val proguardFiles: List<String> = emptyList(),
    val buildConfigFields: List<BuildConfigField> = emptyList(),
) {
    fun toJson(): JSONObject {
        val obj = JSONObject()
        minifyEnabled?.let { obj.put("minifyEnabled", it) }
        shrinkResources?.let { obj.put("shrinkResources", it) }
        applicationIdSuffix?.let { obj.put("applicationIdSuffix", it) }
        versionNameSuffix?.let { obj.put("versionNameSuffix", it) }
        if (manifestPlaceholders.isNotEmpty()) {
            val ph = JSONObject()
            manifestPlaceholders.forEach { (k, v) -> ph.put(k, v) }
            obj.put("manifestPlaceholders", ph)
        }
        if (proguardFiles.isNotEmpty()) {
            val arr = JSONArray()
            proguardFiles.forEach { arr.put(it) }
            obj.put("proguardFiles", arr)
        }
        if (buildConfigFields.isNotEmpty()) {
            val arr = JSONArray()
            buildConfigFields.forEach { f ->
                arr.put(JSONObject().put("type", f.type).put("name", f.name).put("value", f.value))
            }
            obj.put("buildConfigFields", arr)
        }
        return obj
    }

    companion object {
        fun fromJson(obj: JSONObject): PabBuildTypeConfig {
            val phObj = obj.optJSONObject("manifestPlaceholders")
            val placeholders = buildMap {
                if (phObj != null) {
                    val keys = phObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        put(k, phObj.optString(k, ""))
                    }
                }
            }
            val pgArr = obj.optJSONArray("proguardFiles")
            val pgFiles = buildList {
                if (pgArr != null) {
                    for (i in 0 until pgArr.length()) {
                        val v = pgArr.optString(i).trim()
                        if (v.isNotEmpty()) add(v)
                    }
                }
            }
            return PabBuildTypeConfig(
                minifyEnabled = if (obj.has("minifyEnabled")) obj.optBoolean("minifyEnabled") else null,
                shrinkResources = if (obj.has("shrinkResources")) obj.optBoolean("shrinkResources") else null,
                applicationIdSuffix = obj.optString("applicationIdSuffix", "").ifBlank { null },
                versionNameSuffix = obj.optString("versionNameSuffix", "").ifBlank { null },
                manifestPlaceholders = placeholders,
                proguardFiles = pgFiles,
                buildConfigFields = PabConfig.parseBuildConfigFields(obj),
            )
        }
    }
}

data class ResolvedBuildVariantConfig(
    val variant: String,
    val effectiveApplicationId: String,
    val effectiveVersionName: String,
    val minifyEnabled: Boolean,
    val shrinkResources: Boolean,
    val manifestPlaceholders: Map<String, String>,
    val proguardFiles: List<String>,
    val buildConfigFields: List<BuildConfigField>,
)

data class PabConfig(
    val appName: String,
    val packageName: String,
    val minSdk: Int = 26,
    val targetSdk: Int = 35,
    val versionCode: Int = 1,
    val versionName: String = "1.0",
    val javaLevel: String = "1.8",
    val language: String = "java",
    val deps: List<String> = emptyList(),
    val repos: List<String> = DEFAULT_REPOS,
    val buildConfigFields: List<BuildConfigField> = emptyList(),
    val releaseKeyAlias: String? = null,
    val minifyEnabled: Boolean = false,
    val shrinkResources: Boolean = false,
    val applicationIdSuffix: String? = null,
    val versionNameSuffix: String? = null,
    val manifestPlaceholders: Map<String, String> = emptyMap(),
    val proguardFiles: List<String> = emptyList(),
    val modules: List<String> = emptyList(),
    val annotationProcessors: List<String> = emptyList(),
    val enableCompose: Boolean = false,
    val uiStyle: String = "material_you",
    val buildTypes: Map<String, PabBuildTypeConfig> = emptyMap(),
) {
    fun resolveVariant(variant: String): ResolvedBuildVariantConfig {
        val bt = buildTypes[variant]
        val appIdSuffix = bt?.applicationIdSuffix ?: applicationIdSuffix ?: ""
        val verSuffix = bt?.versionNameSuffix ?: versionNameSuffix ?: ""
        val mergedPlaceholders = buildMap {
            putAll(manifestPlaceholders)
            bt?.manifestPlaceholders?.let { putAll(it) }
        }
        val mergedFields = (buildConfigFields + (bt?.buildConfigFields ?: emptyList()))
            .associateBy { it.name }
            .values
            .toList()
        val mergedPg = (proguardFiles + (bt?.proguardFiles ?: emptyList())).distinct()
        return ResolvedBuildVariantConfig(
            variant = variant,
            effectiveApplicationId = packageName + appIdSuffix,
            effectiveVersionName = versionName + verSuffix,
            minifyEnabled = bt?.minifyEnabled ?: (minifyEnabled && variant == "release"),
            shrinkResources = bt?.shrinkResources ?: (shrinkResources && variant == "release"),
            manifestPlaceholders = mergedPlaceholders,
            proguardFiles = mergedPg,
            buildConfigFields = mergedFields,
        )
    }

    fun toJson(): String {
        val obj = JSONObject()
        obj.put("appName", appName)
        obj.put("packageName", packageName)
        obj.put("minSdk", minSdk)
        obj.put("targetSdk", targetSdk)
        obj.put("versionCode", versionCode)
        obj.put("versionName", versionName)
        obj.put("javaLevel", javaLevel)
        obj.put("language", language)
        val arr = JSONArray()
        deps.forEach { arr.put(it) }
        obj.put("deps", arr)
        if (repos != DEFAULT_REPOS) {
            val reposArr = JSONArray()
            repos.forEach { reposArr.put(it) }
            obj.put("repos", reposArr)
        }
        if (buildConfigFields.isNotEmpty()) {
            val fieldsArr = JSONArray()
            buildConfigFields.forEach { field ->
                fieldsArr.put(
                    JSONObject()
                        .put("type", field.type)
                        .put("name", field.name)
                        .put("value", field.value),
                )
            }
            obj.put("buildConfigFields", fieldsArr)
        }
        if (!releaseKeyAlias.isNullOrBlank()) {
            obj.put("releaseKeyAlias", releaseKeyAlias)
        }
        if (minifyEnabled) obj.put("minifyEnabled", true)
        if (shrinkResources) obj.put("shrinkResources", true)
        if (!applicationIdSuffix.isNullOrBlank()) obj.put("applicationIdSuffix", applicationIdSuffix)
        if (!versionNameSuffix.isNullOrBlank()) obj.put("versionNameSuffix", versionNameSuffix)
        if (manifestPlaceholders.isNotEmpty()) {
            val ph = JSONObject()
            manifestPlaceholders.forEach { (k, v) -> ph.put(k, v) }
            obj.put("manifestPlaceholders", ph)
        }
        if (proguardFiles.isNotEmpty()) {
            val pg = JSONArray()
            proguardFiles.forEach { pg.put(it) }
            obj.put("proguardFiles", pg)
        }
        if (modules.isNotEmpty()) {
            val mArr = JSONArray()
            modules.forEach { mArr.put(it) }
            obj.put("modules", mArr)
        }
        if (annotationProcessors.isNotEmpty()) {
            val apArr = JSONArray()
            annotationProcessors.forEach { apArr.put(it) }
            obj.put("annotationProcessors", apArr)
        }
        if (enableCompose) obj.put("enableCompose", true)
        if (uiStyle != "material_you") obj.put("uiStyle", uiStyle)
        if (buildTypes.isNotEmpty()) {
            val btObj = JSONObject()
            buildTypes.forEach { (k, v) -> btObj.put(k, v.toJson()) }
            obj.put("buildTypes", btObj)
        }
        return obj.toString(2)
    }

    companion object {
        val DEFAULT_REPOS = listOf(
            "https://dl.google.com/dl/android/maven2/",
            "https://repo1.maven.org/maven2/",
        )
        const val JITPACK_REPO = "https://jitpack.io/"

        fun fromJson(raw: String): PabConfig {
            val obj = JSONObject(raw)
            fun readStringList(key: String): List<String> {
                val arr = obj.optJSONArray(key) ?: return emptyList()
                return buildList {
                    for (i in 0 until arr.length()) {
                        val v = arr.optString(i).trim()
                        if (v.isNotEmpty()) add(v)
                    }
                }
            }

            val reposList = if (obj.has("repos")) {
                readStringList("repos").ifEmpty { DEFAULT_REPOS }
            } else {
                DEFAULT_REPOS
            }
            val phObj = obj.optJSONObject("manifestPlaceholders")
            val placeholders = buildMap {
                if (phObj != null) {
                    val keys = phObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        put(k, phObj.optString(k, ""))
                    }
                }
            }
            val btObj = obj.optJSONObject("buildTypes")
            val buildTypes = buildMap {
                if (btObj != null) {
                    val keys = btObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        btObj.optJSONObject(k)?.let { put(k, PabBuildTypeConfig.fromJson(it)) }
                    }
                }
            }
            return PabConfig(
                appName = obj.optString("appName", "My App"),
                packageName = obj.optString("packageName", "com.example.myapp"),
                minSdk = obj.optInt("minSdk", 26),
                targetSdk = obj.optInt("targetSdk", 35),
                versionCode = obj.optInt("versionCode", 1),
                versionName = obj.optString("versionName", "1.0"),
                javaLevel = obj.optString("javaLevel", "1.8"),
                language = obj.optString("language", "java"),
                deps = readStringList("deps"),
                repos = reposList,
                buildConfigFields = parseBuildConfigFields(obj),
                releaseKeyAlias = obj.optString("releaseKeyAlias", "").ifBlank { null },
                minifyEnabled = obj.optBoolean("minifyEnabled", false),
                shrinkResources = obj.optBoolean("shrinkResources", false),
                applicationIdSuffix = obj.optString("applicationIdSuffix", "").ifBlank { null },
                versionNameSuffix = obj.optString("versionNameSuffix", "").ifBlank { null },
                manifestPlaceholders = placeholders,
                proguardFiles = readStringList("proguardFiles"),
                modules = readStringList("modules"),
                annotationProcessors = readStringList("annotationProcessors"),
                enableCompose = obj.optBoolean("enableCompose", false),
                uiStyle = obj.optString("uiStyle", "material_you").ifBlank { "material_you" },
                buildTypes = buildTypes,
            )
        }

        internal fun parseBuildConfigFields(obj: JSONObject): List<BuildConfigField> {
            val arr = obj.optJSONArray("buildConfigFields")
            if (arr != null) {
                return buildList {
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val name = item.optString("name").trim()
                        if (name.isEmpty()) continue
                        val type = item.optString("type", "String").trim().ifBlank { "String" }
                        val value = item.opt("value")?.toString() ?: ""
                        add(BuildConfigField(type = type, name = name, value = value))
                    }
                }
            }
            val mapObj = obj.optJSONObject("buildConfigFields") ?: return emptyList()
            return buildList {
                val keys = mapObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next().trim()
                    if (key.isEmpty()) continue
                    val rawVal = mapObj.opt(key)
                    if (rawVal is JSONObject) {
                        val type = rawVal.optString("type", "String").trim().ifBlank { "String" }
                        val value = rawVal.opt("value")?.toString() ?: ""
                        add(BuildConfigField(type = type, name = key, value = value))
                    } else if (rawVal != null && rawVal != JSONObject.NULL) {
                        val inferredType = when (rawVal) {
                            is Boolean -> "boolean"
                            is Int -> "int"
                            is Long -> "long"
                            is Double, is Float -> "double"
                            else -> "String"
                        }
                        add(BuildConfigField(type = inferredType, name = key, value = rawVal.toString()))
                    }
                }
            }
        }
    }
}

data class ProjectSummary(
    val id: String,
    val name: String,
    val packageName: String,
    val template: ProjectTemplate,
    val rootPath: String,
    val createdAt: Long,
    val updatedAt: Long,
    val lastBuildSuccess: Boolean?,
    val lastBuildAt: Long?,
)

data class FileNode(
    val relativePath: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModified: Long,
    val depth: Int = 0,
)
