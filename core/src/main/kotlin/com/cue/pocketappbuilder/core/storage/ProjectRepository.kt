package com.cue.pocketappbuilder.core.storage

import android.content.Context
import com.cue.pocketappbuilder.core.gradle.GradleProjectSync
import com.cue.pocketappbuilder.core.model.FileNode
import com.cue.pocketappbuilder.core.model.PabConfig
import com.cue.pocketappbuilder.core.model.ProjectSummary
import com.cue.pocketappbuilder.core.model.ProjectTemplate
import com.cue.pocketappbuilder.core.templates.ProjectTemplateFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class PathSecurityException(message: String) : SecurityException(message)
class FileTooLargeException(message: String) : IllegalArgumentException(message)

class ProjectRepository(
    private val context: Context,
    private val projectDao: ProjectDao,
    private val buildHistoryDao: BuildHistoryDao,
    private val agentMessageDao: AgentMessageDao,
) {
    companion object {
        const val MAX_EDITOR_FILE_BYTES: Long = 1024L * 1024L // 1 MiB
    }

    val projectsRoot: File
        get() = File(context.filesDir, "projects").apply { mkdirs() }

    fun observeProjects(): Flow<List<ProjectSummary>> =
        projectDao.observeAll().map { list -> list.map { it.toSummary() } }

    suspend fun listProjects(): List<ProjectSummary> =
        projectDao.getAll().map { it.toSummary() }

    suspend fun getProject(projectId: String): ProjectSummary? =
        projectDao.getById(projectId)?.toSummary()

    suspend fun createProject(
        name: String,
        packageName: String,
        template: ProjectTemplate,
        javaLevel: String = "1.8",
        uiStyle: String = "material_you",
    ): ProjectSummary = withContext(Dispatchers.IO) {
        val cleanName = name.trim().ifEmpty { "Pocket App" }
        val cleanPkg = packageName.trim().ifEmpty { "com.example.pocketapp" }
        require(isValidPackageName(cleanPkg)) {
            "Invalid package name '$cleanPkg'. Use lowercase segments like com.example.app."
        }
        val id = UUID.randomUUID().toString()
        val root = File(projectsRoot, id).apply { mkdirs() }
        val files = ProjectTemplateFactory.buildFiles(template, cleanName, cleanPkg, javaLevel, uiStyle)
        files.forEach { (relPath, content) ->
            writeProjectFileInternal(root, relPath, content.toByteArray(Charsets.UTF_8))
        }
        val now = System.currentTimeMillis()
        val entity = ProjectEntity(
            id = id,
            name = cleanName,
            packageName = cleanPkg,
            templateId = template.id,
            rootPath = root.absolutePath,
            createdAt = now,
            updatedAt = now,
        )
        projectDao.upsert(entity)
        entity.toSummary()
    }

    suspend fun createProjectFromRecipe(
        recipeId: String,
        name: String,
        packageName: String,
        uiStyle: String = "material_you",
    ): ProjectSummary = withContext(Dispatchers.IO) {
        val cleanName = name.trim().ifEmpty { "Pocket App" }
        val cleanPkg = packageName.trim().ifEmpty { "com.example.pocketapp" }
        require(isValidPackageName(cleanPkg)) {
            "Invalid package name '$cleanPkg'. Use lowercase segments like com.example.app."
        }
        val id = UUID.randomUUID().toString()
        val root = File(projectsRoot, id).apply { mkdirs() }
        val files = com.cue.pocketappbuilder.core.noncoder.AppRecipeCatalog.buildRecipeFiles(
            recipeId = recipeId,
            appName = cleanName,
            packageName = cleanPkg,
            uiStyle = uiStyle,
        )
        files.forEach { (relPath, content) ->
            writeProjectFileInternal(root, relPath, content.toByteArray(Charsets.UTF_8))
        }
        val now = System.currentTimeMillis()
        val entity = ProjectEntity(
            id = id,
            name = cleanName,
            packageName = cleanPkg,
            templateId = ProjectTemplate.EMPTY_JAVA_XML.id,
            rootPath = root.absolutePath,
            createdAt = now,
            updatedAt = now,
        )
        projectDao.upsert(entity)
        entity.toSummary()
    }

    suspend fun deleteProject(projectId: String) = withContext(Dispatchers.IO) {
        val entity = projectDao.getById(projectId)
        if (entity != null) {
            File(entity.rootPath).deleteRecursively()
        }
        projectDao.deleteById(projectId)
        agentMessageDao.clearForProject(projectId)
        buildHistoryDao.clearForProject(projectId)
    }

    suspend fun updateBuildStatus(projectId: String, ok: Boolean, at: Long) {
        projectDao.updateBuildStatus(projectId, ok, at)
    }

    fun resolveSafePath(projectRoot: File, relativePath: String, allowRoot: Boolean = false): File {
        val trimmed = relativePath.trim()
        if (trimmed.isEmpty()) {
            if (allowRoot) return projectRoot.canonicalFile
            throw PathSecurityException("Empty path is not allowed")
        }
        if (trimmed.startsWith("/") || trimmed.startsWith("\\") ||
            (trimmed.length >= 2 && trimmed[1] == ':')
        ) {
            throw PathSecurityException("Absolute path rejected: $relativePath")
        }
        val segments = trimmed.replace('\\', '/').split('/')
        if (segments.any { it == ".." || it == "." || it.isEmpty() }) {
            throw PathSecurityException("Unsafe path segment rejected: $relativePath")
        }
        val rootCanonical = projectRoot.canonicalFile
        val candidate = File(rootCanonical, segments.joinToString(File.separator)).canonicalFile
        val rootPrefix = rootCanonical.path.let { if (it.endsWith(File.separator)) it else it + File.separator }
        if (!candidate.path.startsWith(rootPrefix) && !(allowRoot && candidate.path == rootCanonical.path)) {
            throw PathSecurityException("Path escapes project root: $relativePath")
        }
        return candidate
    }

    suspend fun listFileTree(projectId: String): List<FileNode> = withContext(Dispatchers.IO) {
        val root = requireProjectRoot(projectId)
        val result = mutableListOf<FileNode>()
        fun walk(dir: File, relPrefix: String, depth: Int) {
            val children = dir.listFiles()
                ?.filter { it.name != ".pab" && !it.name.startsWith(".tmp-") }
                ?.sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() }))
                ?: return
            for (child in children) {
                val rel = if (relPrefix.isEmpty()) child.name else "$relPrefix/${child.name}"
                result += FileNode(
                    relativePath = rel,
                    name = child.name,
                    isDirectory = child.isDirectory,
                    sizeBytes = if (child.isDirectory) 0L else child.length(),
                    lastModified = child.lastModified(),
                    depth = depth,
                )
                if (child.isDirectory) {
                    walk(child, rel, depth + 1)
                }
            }
        }
        walk(root, "", 0)
        result
    }

    suspend fun readFile(projectId: String, relativePath: String): String = withContext(Dispatchers.IO) {
        val root = requireProjectRoot(projectId)
        val file = resolveSafePath(root, relativePath)
        require(file.exists() && file.isFile) { "File not found: $relativePath" }
        if (file.length() > MAX_EDITOR_FILE_BYTES) {
            throw FileTooLargeException("File exceeds 1 MiB editor limit (${file.length()} bytes): $relativePath")
        }
        file.readText(Charsets.UTF_8)
    }

    suspend fun readFileLines(
        projectId: String,
        relativePath: String,
        startLine: Int = 1,
        endLine: Int = Int.MAX_VALUE,
    ): String = withContext(Dispatchers.IO) {
        val content = readFile(projectId, relativePath)
        val lines = content.lines()
        val s = (startLine - 1).coerceIn(0, lines.size)
        val e = endLine.coerceIn(s, lines.size)
        lines.subList(s, e).mapIndexed { idx, line -> "${s + idx + 1}: $line" }.joinToString("\n")
    }

    suspend fun writeFile(projectId: String, relativePath: String, content: String) = withContext(Dispatchers.IO) {
        val bytes = content.toByteArray(Charsets.UTF_8)
        if (bytes.size.toLong() > MAX_EDITOR_FILE_BYTES) {
            throw FileTooLargeException("Content exceeds 1 MiB editor limit (${bytes.size} bytes): $relativePath")
        }
        val root = requireProjectRoot(projectId)
        writeProjectFileInternal(root, relativePath, bytes)
        projectDao.getById(projectId)?.let {
            projectDao.upsert(it.copy(updatedAt = System.currentTimeMillis()))
        }
    }

    suspend fun createFolder(projectId: String, relativePath: String) = withContext(Dispatchers.IO) {
        val root = requireProjectRoot(projectId)
        val dir = resolveSafePath(root, relativePath)
        if (!dir.exists() && !dir.mkdirs()) {
            error("Failed to create folder: $relativePath")
        }
    }

    suspend fun renameEntry(projectId: String, oldRelativePath: String, newRelativePath: String) =
        withContext(Dispatchers.IO) {
            val root = requireProjectRoot(projectId)
            val src = resolveSafePath(root, oldRelativePath)
            val dst = resolveSafePath(root, newRelativePath)
            require(src.exists()) { "Source does not exist: $oldRelativePath" }
            require(!dst.exists()) { "Destination already exists: $newRelativePath" }
            dst.parentFile?.mkdirs()
            if (!src.renameTo(dst)) {
                error("Failed to rename $oldRelativePath to $newRelativePath")
            }
        }

    suspend fun deleteEntry(projectId: String, relativePath: String) = withContext(Dispatchers.IO) {
        val root = requireProjectRoot(projectId)
        val target = resolveSafePath(root, relativePath)
        if (target.exists()) {
            target.deleteRecursively()
        }
    }

    suspend fun searchInProject(projectId: String, query: String): List<String> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val files = listFileTree(projectId).filter { !it.isDirectory && it.sizeBytes <= MAX_EDITOR_FILE_BYTES }
        val root = requireProjectRoot(projectId)
        val hits = mutableListOf<String>()
        for (node in files) {
            val file = resolveSafePath(root, node.relativePath)
            val lines = file.readLines(Charsets.UTF_8)
            lines.forEachIndexed { idx, line ->
                if (line.contains(query, ignoreCase = true)) {
                    hits += "${node.relativePath}:${idx + 1}: ${line.trim().take(160)}"
                    if (hits.size >= 100) return@withContext hits
                }
            }
        }
        hits
    }

    suspend fun readPabConfig(projectId: String): PabConfig = withContext(Dispatchers.IO) {
        val raw = readFile(projectId, "pab.json")
        PabConfig.fromJson(raw)
    }

    suspend fun writePabConfig(projectId: String, config: PabConfig) {
        val root = requireProjectRoot(projectId)
        writeFile(projectId, "pab.json", config.toJson())
        runCatching { GradleProjectSync.exportToGradle(root, config) }
        projectDao.getById(projectId)?.let {
            projectDao.upsert(
                it.copy(
                    name = config.appName,
                    packageName = config.packageName,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    suspend fun importGradleFilesToPab(projectId: String): PabConfig? = withContext(Dispatchers.IO) {
        val root = requireProjectRoot(projectId)
        val imported = GradleProjectSync.importFromGradle(root) ?: return@withContext null
        writeFile(projectId, "pab.json", imported.toJson())
        projectDao.getById(projectId)?.let {
            projectDao.upsert(
                it.copy(
                    name = imported.appName,
                    packageName = imported.packageName,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
        imported
    }

    suspend fun exportProjectZip(projectId: String, outZip: File): File = withContext(Dispatchers.IO) {
        val root = requireProjectRoot(projectId)
        outZip.parentFile?.mkdirs()
        val tempFile = File(outZip.parentFile, ".tmp-${UUID.randomUUID()}.zip")
        ZipOutputStream(BufferedOutputStream(FileOutputStream(tempFile))).use { zos ->
            root.walkTopDown()
                .filter { file ->
                    val rel = file.relativeTo(root).path.replace('\\', '/')
                    !rel.startsWith(".pab") &&
                        !rel.startsWith("build/") &&
                        !file.name.endsWith(".jks") &&
                        !file.name.endsWith(".p12") &&
                        !file.name.startsWith(".tmp-")
                }
                .forEach { file ->
                    if (file.isFile) {
                        val rel = file.relativeTo(root).path.replace('\\', '/')
                        zos.putNextEntry(ZipEntry(rel))
                        FileInputStream(file).use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }
        }
        atomicReplace(tempFile, outZip)
        outZip
    }

    suspend fun importProjectZip(zipStream: java.io.InputStream, fallbackName: String = "Imported App"): ProjectSummary =
        withContext(Dispatchers.IO) {
            val id = UUID.randomUUID().toString()
            val root = File(projectsRoot, id).apply { mkdirs() }
            try {
                ZipInputStream(zipStream).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory) {
                            val cleanName = entry.name.replace('\\', '/').trimStart('/')
                            if (cleanName.isNotEmpty() && !cleanName.startsWith(".pab/")) {
                                val target = resolveSafePath(root, cleanName)
                                val bytes = zis.readBytes()
                                if (bytes.size.toLong() <= MAX_EDITOR_FILE_BYTES) {
                                    writeBytesAtomic(target, bytes)
                                }
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
                val pabFile = File(root, "pab.json")
                val pab = if (pabFile.exists()) {
                    PabConfig.fromJson(pabFile.readText(Charsets.UTF_8))
                } else {
                    (GradleProjectSync.importFromGradle(root)
                        ?: PabConfig(appName = fallbackName, packageName = "com.example.imported")).also {
                        writeProjectFileInternal(root, "pab.json", it.toJson().toByteArray(Charsets.UTF_8))
                    }
                }
                val detectedTemplate = when {
                    pab.enableCompose -> ProjectTemplate.COMPOSE_KOTLIN.id
                    pab.language == "kotlin" -> ProjectTemplate.KOTLIN_EXPERIMENTAL.id
                    else -> ProjectTemplate.EMPTY_JAVA_XML.id
                }
                val now = System.currentTimeMillis()
                val entity = ProjectEntity(
                    id = id,
                    name = pab.appName,
                    packageName = pab.packageName,
                    templateId = detectedTemplate,
                    rootPath = root.absolutePath,
                    createdAt = now,
                    updatedAt = now,
                )
                projectDao.upsert(entity)
                entity.toSummary()
            } catch (t: Throwable) {
                root.deleteRecursively()
                throw t
            }
        }

    suspend fun requireProjectRoot(projectId: String): File {
        val entity = projectDao.getById(projectId) ?: error("Project not found: $projectId")
        val dir = File(entity.rootPath)
        require(dir.exists() && dir.isDirectory) { "Project directory missing: ${dir.absolutePath}" }
        return dir
    }

    private fun writeProjectFileInternal(projectRoot: File, relativePath: String, bytes: ByteArray) {
        val target = resolveSafePath(projectRoot, relativePath)
        writeBytesAtomic(target, bytes)
    }

    private fun writeBytesAtomic(target: File, bytes: ByteArray) {
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, ".tmp-${UUID.randomUUID()}")
        FileOutputStream(temp).use { fos ->
            fos.write(bytes)
            fos.fd.sync()
        }
        atomicReplace(temp, target)
    }

    private fun atomicReplace(temp: File, target: File) {
        try {
            Files.move(
                temp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: Throwable) {
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
        }
    }

    private fun isValidPackageName(pkg: String): Boolean {
        val parts = pkg.split('.')
        if (parts.size < 2) return false
        return parts.all { seg ->
            seg.isNotEmpty() && seg[0].isLetter() && seg.all { it.isLetterOrDigit() || it == '_' }
        }
    }

    private fun ProjectEntity.toSummary() = ProjectSummary(
        id = id,
        name = name,
        packageName = packageName,
        template = ProjectTemplate.fromId(templateId),
        rootPath = rootPath,
        createdAt = createdAt,
        updatedAt = updatedAt,
        lastBuildSuccess = lastBuildSuccess,
        lastBuildAt = lastBuildAt,
    )
}
