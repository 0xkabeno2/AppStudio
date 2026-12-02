package com.cue.pocketappbuilder.deps

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.StringReader
import java.util.zip.ZipInputStream

object AarExtractor {

    fun extract(aarFile: File, coord: MavenCoordinate, extractRoot: File): ExtractedAar {
        val targetDir = File(extractRoot, "${coord.groupId}_${coord.artifactId}_${coord.version}")
        val marker = File(targetDir, ".extracted_ok")
        if (!marker.exists()) {
            targetDir.deleteRecursively()
            targetDir.mkdirs()
            ZipInputStream(FileInputStream(aarFile)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val name = entry.name.replace('\\', '/').trimStart('/')
                        if (!name.contains("..")) {
                            val outFile = File(targetDir, name)
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { fos -> zis.copyTo(fos) }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            marker.writeText("ok")
        }

        val jars = mutableListOf<File>()
        File(targetDir, "classes.jar").takeIf { it.exists() && it.length() > 0 }?.let { jars += it }
        File(targetDir, "libs").takeIf { it.isDirectory }?.listFiles { f -> f.extension == "jar" }?.forEach {
            jars += it
        }
        val manifest = File(targetDir, "AndroidManifest.xml").takeIf { it.exists() }
        val pkgName = manifest?.let { parseManifestPackage(it) }
        val proguardFiles = listOfNotNull(
            File(targetDir, "proguard.txt").takeIf { it.exists() && it.length() > 0 },
            File(targetDir, "proguard-rules.pro").takeIf { it.exists() && it.length() > 0 },
        )
        return ExtractedAar(
            coordinate = coord,
            packageName = pkgName,
            classesJars = jars,
            resDir = File(targetDir, "res").takeIf { it.isDirectory && (it.listFiles()?.isNotEmpty() == true) },
            assetsDir = File(targetDir, "assets").takeIf { it.isDirectory },
            jniDir = File(targetDir, "jni").takeIf { it.isDirectory },
            manifestFile = manifest,
            rTxtFile = File(targetDir, "R.txt").takeIf { it.exists() },
            proguardFiles = proguardFiles,
        )
    }

    private fun parseManifestPackage(manifestFile: File): String? {
        return runCatching {
            val factory = XmlPullParserFactory.newInstance()
            val parser = factory.newPullParser()
            parser.setInput(StringReader(manifestFile.readText(Charsets.UTF_8)))
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == "manifest") {
                    return parser.getAttributeValue(null, "package")
                }
                event = parser.next()
            }
            null
        }.getOrNull()
    }
}

class MavenResolver(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val repositories: List<String> = listOf(
        "https://dl.google.com/dl/android/maven2/",
        "https://repo1.maven.org/maven2/",
    ),
) {
    val cacheRoot: File
        get() = File(context.filesDir, "maven-cache").apply { mkdirs() }

    private val extractedRoot: File
        get() = File(cacheRoot, "extracted").apply { mkdirs() }

    fun getCacheSizeBytes(): Long =
        cacheRoot.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    fun clearCache() {
        cacheRoot.deleteRecursively()
        cacheRoot.mkdirs()
    }

    suspend fun resolve(
        rootSpecs: List<String>,
        repositories: List<String> = this.repositories,
        onProgress: (String) -> Unit = {},
    ): DependencyResolutionResult = withContext(Dispatchers.IO) {
        val activeRepos = repositories.ifEmpty { this@MavenResolver.repositories }
        val logs = mutableListOf<String>()
        rootSpecs.forEach { UnsupportedDependencyGuard.validateCoordinate(it) }
        val roots = rootSpecs.map { MavenCoordinate.parse(it) }

        val selectedVersions = linkedMapOf<String, String>() // group:artifact -> highest version
        val visitedGavs = mutableSetOf<String>()
        val pomCache = mutableMapOf<String, ParsedPom>()
        val variantCache = mutableMapOf<String, GradleModuleResolution>()
        val redirectedGas = mutableMapOf<String, MavenCoordinate>()
        val bomManagedDeps = linkedMapOf<String, PomDependency>()
        val unresolvedDeps = mutableListOf<Pair<PomDependency, Set<Exclusion>>>()
        val resolvedOrder = linkedMapOf<String, ResolvedArtifact>()

        data class QueueItem(
            val coord: MavenCoordinate,
            val exclusions: Set<Exclusion>,
            val isPlatform: Boolean = false,
        )

        val queue = ArrayDeque<QueueItem>()
        roots.forEach { queue.addLast(QueueItem(it, emptySet())) }

        fun enqueueChild(dep: PomDependency, ver: String, mergedExcl: Set<Exclusion>) {
            val childCoord = MavenCoordinate(dep.groupId, dep.artifactId, ver)
            queue.addLast(QueueItem(childCoord, mergedExcl, isPlatform = dep.isPlatform))
        }

        while (queue.isNotEmpty()) {
            val item = queue.removeFirst()
            val coord = item.coord
            UnsupportedDependencyGuard.validateCoordinate(coord.gav)

            val existingVer = selectedVersions[coord.ga]
            if (existingVer != null && VersionComparator.compare(existingVer, coord.version) > 0) {
                continue
            }
            selectedVersions[coord.ga] = coord.version
            if (!visitedGavs.add(coord.gav)) continue

            onProgress("Resolving ${coord.gav}")
            val pom = loadMergedPom(coord, pomCache, activeRepos, mutableSetOf())
            pom.dependencyManagement.forEach { mgmt ->
                bomManagedDeps.putIfAbsent("${mgmt.groupId}:${mgmt.artifactId}", mgmt)
            }

            if (item.isPlatform || pom.packaging.equals("pom", true) || pom.packaging.equals("bom", true)) {
                logs += "Imported BOM/platform constraints from ${coord.gav}"
            }

            val moduleJson = tryFetchText(coord.repoPath("module"), coord, "module", activeRepos)
            val selectedVariant = if (moduleJson != null) PomParser.selectBestGradleVariant(moduleJson) else null
            if (selectedVariant != null) {
                variantCache[coord.gav] = selectedVariant
            }

            val availableAt = selectedVariant?.availableAt
            if (availableAt != null) {
                val targetCoord = MavenCoordinate(availableAt.groupId, availableAt.artifactId, availableAt.version)
                redirectedGas[coord.ga] = targetCoord
                logs += "KMP variant ${coord.gav} (${selectedVariant.variantName}) -> ${targetCoord.gav}"
                queue.addLast(QueueItem(targetCoord, item.exclusions))
            }

            val effectiveDeps = if (selectedVariant != null && selectedVariant.dependencies.isNotEmpty()) {
                selectedVariant.dependencies
            } else {
                pom.dependencies
            }

            for (dep in effectiveDeps) {
                if (dep.optional) continue
                if (dep.scope != "compile" && dep.scope != "runtime") continue
                if (item.exclusions.any { it.matches(dep.groupId, dep.artifactId) }) continue
                val mgmt = pom.dependencyManagement.firstOrNull {
                    it.groupId == dep.groupId && it.artifactId == dep.artifactId
                } ?: bomManagedDeps["${dep.groupId}:${dep.artifactId}"]
                val rawVer = dep.version ?: mgmt?.version
                val ver = cleanVersion(PomParser.substituteProperties(rawVer, pom.properties))
                val mergedExcl = item.exclusions + dep.exclusions + (mgmt?.exclusions ?: emptyList())
                if (ver.isNullOrBlank() || ver.contains("\${")) {
                    // Defer in case a platform BOM appearing later in the graph supplies the version
                    unresolvedDeps += dep to mergedExcl
                    continue
                }
                enqueueChild(dep, ver, mergedExcl)
            }

            // Retry previously unversioned dependencies once new BOM constraints arrive
            if (unresolvedDeps.isNotEmpty() && queue.isEmpty()) {
                val iter = unresolvedDeps.iterator()
                while (iter.hasNext()) {
                    val (pendingDep, pendingExcl) = iter.next()
                    val mgmt = bomManagedDeps["${pendingDep.groupId}:${pendingDep.artifactId}"]
                    val ver = cleanVersion(mgmt?.version)
                    if (!ver.isNullOrBlank() && !ver.contains("\${")) {
                        iter.remove()
                        enqueueChild(pendingDep, ver, pendingExcl + (mgmt?.exclusions ?: emptyList()))
                    }
                }
            }
        }

        // Download and extract only the winning highest version for each GA
        for ((ga, winVer) in selectedVersions) {
            if (redirectedGas.containsKey(ga)) {
                logs += "Skipped KMP root metadata artifact for $ga (redirected to ${redirectedGas[ga]?.gav})"
                continue
            }
            val (g, a) = ga.split(':')
            val coord = MavenCoordinate(g, a, winVer)
            val pom = pomCache[coord.gav] ?: loadMergedPom(coord, pomCache, activeRepos, mutableSetOf())
            val variant = variantCache[coord.gav]
            val packaging = inferPackaging(pom, variant)
            if (packaging == "pom" || packaging == "bom") {
                logs += "BOM/POM-only artifact: ${coord.gav}"
                continue
            }
            val ext = if (packaging == "aar") "aar" else "jar"
            onProgress("Fetching ${coord.gav}.$ext")
            val artifactFile = fetchBinary(coord, ext, activeRepos)
            val extracted = if (ext == "aar") {
                AarExtractor.extract(artifactFile, coord, extractedRoot)
            } else null

            resolvedOrder[ga] = ResolvedArtifact(
                coordinate = coord,
                packaging = ext,
                artifactFile = artifactFile,
                extractedAar = extracted,
            )
            logs += "Resolved ${coord.gav} ($ext)"
        }

        val artifacts = resolvedOrder.values.toList()
        val jars = mutableListOf<File>()
        val resDirs = mutableListOf<File>()
        val assetsDirs = mutableListOf<File>()
        val jniDirs = mutableListOf<File>()
        val manifests = mutableListOf<File>()
        val extraPackages = linkedSetOf<String>()
        val proguardFiles = mutableListOf<File>()

        for (art in artifacts) {
            val aar = art.extractedAar
            if (aar != null) {
                jars += aar.classesJars
                aar.resDir?.let { resDirs += it }
                aar.assetsDir?.let { assetsDirs += it }
                aar.jniDir?.let { jniDirs += it }
                aar.manifestFile?.let { manifests += it }
                aar.packageName?.takeIf { it.isNotBlank() }?.let { extraPackages += it }
                proguardFiles += aar.proguardFiles
            } else {
                jars += art.artifactFile
            }
        }

        DependencyResolutionResult(
            artifacts = artifacts,
            jarFiles = jars,
            resDirs = resDirs,
            assetsDirs = assetsDirs,
            jniDirs = jniDirs,
            aarManifests = manifests,
            extraPackages = extraPackages.toList(),
            logs = logs,
            proguardFiles = proguardFiles,
        )
    }

    suspend fun searchMavenCentral(
        query: String,
        maxResults: Int = 15,
        searchEndpoint: String = "https://search.maven.org/solrsearch/select",
    ): List<MavenSearchHit> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext emptyList()
        val encoded = java.net.URLEncoder.encode(clean, "UTF-8")
        val url = "$searchEndpoint?q=$encoded&rows=${maxResults.coerceIn(1, 30)}&wt=json"
        val req = Request.Builder().url(url).get().build()
        val body = okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("Maven search HTTP ${resp.code}")
            resp.body?.string() ?: ""
        }
        if (body.isBlank()) return@withContext emptyList()
        val root = org.json.JSONObject(body)
        val docs = root.optJSONObject("response")?.optJSONArray("docs") ?: return@withContext emptyList()
        buildList {
            for (i in 0 until docs.length()) {
                val item = docs.optJSONObject(i) ?: continue
                val g = item.optString("g").trim()
                val a = item.optString("a").trim()
                val v = item.optString("latestVersion").trim().ifBlank { item.optString("v").trim() }
                val p = item.optString("p", "jar").trim().ifBlank { "jar" }
                if (g.isNotEmpty() && a.isNotEmpty() && v.isNotEmpty()) {
                    add(MavenSearchHit(groupId = g, artifactId = a, latestVersion = v, packaging = p))
                }
            }
        }
    }

    private fun inferPackaging(pom: ParsedPom, variant: GradleModuleResolution?): String {
        val variantFiles = variant?.fileNames.orEmpty()
        return when {
            variantFiles.any { it.endsWith(".aar", ignoreCase = true) } -> "aar"
            variantFiles.any { it.endsWith(".jar", ignoreCase = true) } -> "jar"
            else -> pom.packaging.lowercase()
        }
    }

    private fun cleanVersion(raw: String?): String? =
        raw?.trim('[', ']', '(', ')')
            ?.substringBefore(',')
            ?.trim()
            ?.ifBlank { null }

    private fun loadMergedPom(
        coord: MavenCoordinate,
        cache: MutableMap<String, ParsedPom>,
        activeRepos: List<String>,
        visitedBoms: MutableSet<String>,
    ): ParsedPom {
        cache[coord.gav]?.let { return it }
        val xml = tryFetchText(coord.repoPath("pom"), coord, "pom", activeRepos)
            ?: error("Unable to download POM for ${coord.gav} from configured Maven repositories.")
        val raw = PomParser.parsePom(xml)
        val parentPom = raw.parent?.let { loadMergedPom(it, cache, activeRepos, visitedBoms) }
        val mergedProps = buildMap {
            parentPom?.properties?.let { putAll(it) }
            putAll(raw.properties)
            put("project.groupId", raw.groupId.ifBlank { coord.groupId })
            put("project.artifactId", raw.artifactId.ifBlank { coord.artifactId })
            put("project.version", raw.version.ifBlank { coord.version })
            put("version", raw.version.ifBlank { coord.version })
        }

        val combinedRawMgmt = raw.dependencyManagement + (parentPom?.dependencyManagement ?: emptyList())
        val substitutedMgmt = combinedRawMgmt.map {
            it.copy(
                groupId = PomParser.substituteProperties(it.groupId, mergedProps) ?: it.groupId,
                artifactId = PomParser.substituteProperties(it.artifactId, mergedProps) ?: it.artifactId,
                version = PomParser.substituteProperties(it.version, mergedProps),
            )
        }

        val directMgmt = mutableListOf<PomDependency>()
        val importedMgmt = mutableListOf<PomDependency>()
        for (entry in substitutedMgmt) {
            if (entry.scope.equals("import", ignoreCase = true) && !entry.version.isNullOrBlank()) {
                val bomCoord = MavenCoordinate(entry.groupId, entry.artifactId, entry.version)
                if (visitedBoms.add(bomCoord.gav)) {
                    val bomPom = loadMergedPom(bomCoord, cache, activeRepos, visitedBoms)
                    importedMgmt += bomPom.dependencyManagement
                }
            } else {
                directMgmt += entry
            }
        }

        // Direct dependencyManagement overrides imported BOM entries
        val mergedMgmt = (directMgmt + importedMgmt)
            .distinctBy { "${it.groupId}:${it.artifactId}" }

        val mergedDeps = raw.dependencies.map {
            it.copy(
                groupId = PomParser.substituteProperties(it.groupId, mergedProps) ?: it.groupId,
                artifactId = PomParser.substituteProperties(it.artifactId, mergedProps) ?: it.artifactId,
                version = PomParser.substituteProperties(it.version, mergedProps),
            )
        }
        val merged = raw.copy(
            groupId = raw.groupId.ifBlank { coord.groupId },
            artifactId = raw.artifactId.ifBlank { coord.artifactId },
            version = raw.version.ifBlank { coord.version },
            properties = mergedProps,
            dependencyManagement = mergedMgmt,
            dependencies = mergedDeps,
        )
        cache[coord.gav] = merged
        return merged
    }

    private fun cachedFile(coord: MavenCoordinate, ext: String): File {
        val dir = File(cacheRoot, "${coord.groupId.replace('.', '/')}/${coord.artifactId}/${coord.version}")
        dir.mkdirs()
        return File(dir, "${coord.artifactId}-${coord.version}.$ext")
    }

    private fun tryFetchText(
        repoRelPath: String,
        coord: MavenCoordinate,
        ext: String,
        activeRepos: List<String>,
    ): String? {
        val local = cachedFile(coord, ext)
        if (local.exists() && local.length() > 0) {
            return local.readText(Charsets.UTF_8)
        }
        for (repo in activeRepos) {
            val base = if (repo.endsWith('/')) repo else "$repo/"
            val req = Request.Builder().url("$base$repoRelPath").get().build()
            runCatching {
                okHttpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string()
                        if (!body.isNullOrBlank()) {
                            local.writeText(body, Charsets.UTF_8)
                            return body
                        }
                    }
                }
            }
        }
        return null
    }

    private fun fetchBinary(coord: MavenCoordinate, ext: String, activeRepos: List<String>): File {
        val local = cachedFile(coord, ext)
        if (local.exists() && local.length() > 0) return local
        val repoRelPath = coord.repoPath(ext)
        for (repo in activeRepos) {
            val base = if (repo.endsWith('/')) repo else "$repo/"
            val req = Request.Builder().url("$base$repoRelPath").get().build()
            val downloaded = runCatching {
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use false
                    val tmp = File(local.parentFile, ".tmp-${local.name}")
                    resp.body?.byteStream()?.use { ins ->
                        FileOutputStream(tmp).use { out -> ins.copyTo(out) }
                    } ?: return@use false
                    tmp.renameTo(local)
                }
            }.getOrDefault(false)
            if (downloaded && local.exists()) return local
        }
        error("Failed to download ${coord.gav}.$ext from Maven repositories.")
    }
}
