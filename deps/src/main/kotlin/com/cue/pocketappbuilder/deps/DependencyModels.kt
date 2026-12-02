package com.cue.pocketappbuilder.deps

import java.io.File

data class MavenCoordinate(
    val groupId: String,
    val artifactId: String,
    val version: String,
) {
    val ga: String get() = "$groupId:$artifactId"
    val gav: String get() = "$groupId:$artifactId:$version"

    fun repoPath(ext: String): String =
        "${groupId.replace('.', '/')}/$artifactId/$version/$artifactId-$version.$ext"

    companion object {
        fun parse(spec: String): MavenCoordinate {
            val parts = spec.trim().split(':')
            require(parts.size == 3 && parts.all { it.isNotBlank() }) {
                "Invalid dependency coordinate '$spec'. Expected group:artifact:version."
            }
            return MavenCoordinate(parts[0].trim(), parts[1].trim(), parts[2].trim())
        }
    }
}

data class Exclusion(
    val groupId: String,
    val artifactId: String,
) {
    fun matches(group: String, artifact: String): Boolean {
        val gMatch = groupId == "*" || groupId == group
        val aMatch = artifactId == "*" || artifactId == artifact
        return gMatch && aMatch
    }
}

data class PomDependency(
    val groupId: String,
    val artifactId: String,
    val version: String?,
    val scope: String = "compile",
    val optional: Boolean = false,
    val exclusions: List<Exclusion> = emptyList(),
    val type: String = "jar",
    val isPlatform: Boolean = false,
)

data class GradleAvailableAt(
    val groupId: String,
    val artifactId: String,
    val version: String,
    val url: String? = null,
)

data class GradleModuleResolution(
    val variantName: String,
    val category: String?,
    val usage: String?,
    val platformType: String?,
    val availableAt: GradleAvailableAt?,
    val dependencies: List<PomDependency>,
    val fileNames: List<String>,
)

data class ParsedPom(
    val groupId: String,
    val artifactId: String,
    val version: String,
    val packaging: String,
    val parent: MavenCoordinate?,
    val properties: Map<String, String>,
    val dependencyManagement: List<PomDependency>,
    val dependencies: List<PomDependency>,
)

data class MavenSearchHit(
    val groupId: String,
    val artifactId: String,
    val latestVersion: String,
    val packaging: String = "jar",
) {
    val coordinate: String get() = "$groupId:$artifactId:$latestVersion"
}

data class ExtractedAar(
    val coordinate: MavenCoordinate,
    val packageName: String?,
    val classesJars: List<File>,
    val resDir: File?,
    val assetsDir: File?,
    val jniDir: File?,
    val manifestFile: File?,
    val rTxtFile: File?,
    val proguardFiles: List<File> = emptyList(),
)

data class ResolvedArtifact(
    val coordinate: MavenCoordinate,
    val packaging: String,
    val artifactFile: File,
    val extractedAar: ExtractedAar?,
)

data class DependencyResolutionResult(
    val artifacts: List<ResolvedArtifact>,
    val jarFiles: List<File>,
    val resDirs: List<File>,
    val assetsDirs: List<File>,
    val jniDirs: List<File>,
    val aarManifests: List<File>,
    val extraPackages: List<String>,
    val logs: List<String>,
    val proguardFiles: List<File> = emptyList(),
)

class UnsupportedBuildFeatureException(message: String) : IllegalArgumentException(message)

object UnsupportedDependencyGuard {
    fun validateCoordinate(spec: String, allowCompose: Boolean = true) {
        val lower = spec.lowercase()
        when {
            lower.contains("kapt") || lower.contains("ksp") || lower.contains("annotationprocessor") ->
                throw UnsupportedBuildFeatureException(
                    "Annotation processors (kapt/KSP/annotationProcessor) are not supported on the on-phone toolchain ($spec)."
                )
            lower.contains("databinding") ->
                throw UnsupportedBuildFeatureException(
                    "Data Binding is not supported on the on-phone toolchain ($spec)."
                )
            !allowCompose && (lower.startsWith("androidx.compose.") || lower.contains(":compose-")) ->
                throw UnsupportedBuildFeatureException(
                    "Jetpack Compose compiler plugin is disabled for this project ($spec)."
                )
        }
    }

    fun validateGradleScript(scriptText: String, allowCompose: Boolean = true) {
        val checks = buildList {
            add(Regex("\\bkapt\\b") to "kapt annotation processing is not supported on device.")
            add(Regex("\\bksp\\b") to "KSP symbol processing is not supported on device.")
            add(Regex("\\bannotationProcessor\\b") to "annotationProcessor is not supported on device.")
            add(Regex("dataBinding\\s*=\\s*true|buildFeatures\\s*\\{[^}]*dataBinding") to "Data Binding is not supported on device.")
            if (!allowCompose) {
                add(
                    Regex("org\\.jetbrains\\.kotlin\\.plugin\\.compose|buildFeatures\\s*\\{[^}]*compose\\s*=\\s*true") to
                        "Jetpack Compose compiler plugin is disabled for this project."
                )
            }
        }
        for ((regex, msg) in checks) {
            if (regex.containsMatchIn(scriptText)) {
                throw UnsupportedBuildFeatureException(msg)
            }
        }
    }
}

object VersionComparator : Comparator<String> {
    override fun compare(a: String, b: String): Int {
        val pa = tokenize(a)
        val pb = tokenize(b)
        val len = maxOf(pa.size, pb.size)
        for (i in 0 until len) {
            val ta = pa.getOrNull(i) ?: "0"
            val tb = pb.getOrNull(i) ?: "0"
            val na = ta.toLongOrNull()
            val nb = tb.toLongOrNull()
            val cmp = when {
                na != null && nb != null -> na.compareTo(nb)
                na != null -> 1
                nb != null -> -1
                else -> qualifierRank(ta).compareTo(qualifierRank(tb)).let {
                    if (it != 0) it else ta.compareTo(tb)
                }
            }
            if (cmp != 0) return cmp
        }
        return 0
    }

    private fun tokenize(v: String): List<String> =
        v.trim().split('.', '-', '_').filter { it.isNotEmpty() }

    private fun qualifierRank(q: String): Int = when (q.lowercase()) {
        "alpha" -> -5
        "beta" -> -4
        "rc" -> -3
        "snapshot" -> -2
        else -> 0
    }
}
