package com.cue.pocketappbuilder.core.noncoder

import com.github.difflib.DiffUtils
import com.github.difflib.UnifiedDiffUtils
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ProjectSnapshot(
    val id: String,
    val label: String,
    val createdAtMs: Long,
    val fileCount: Int,
)

object UndoSnapshotManager {

    private const val MAX_SNAPSHOTS = 25

    fun createSnapshot(projectRoot: File, label: String): ProjectSnapshot {
        val snapshotsDir = File(projectRoot, ".pab/snapshots").apply { mkdirs() }
        val now = System.currentTimeMillis()
        val safeLabel = label.trim()
            .replace(Regex("[^A-Za-z0-9._-]+"), "_")
            .trim('_')
            .ifEmpty { "snapshot" }
            .take(40)
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date(now))
        val id = "${ts}_$safeLabel"
        val snapDir = File(snapshotsDir, id).apply { mkdirs() }

        var copied = 0
        val pabJson = File(projectRoot, "pab.json")
        if (pabJson.exists()) {
            pabJson.copyTo(File(snapDir, "pab.json"), overwrite = true)
            copied++
        }
        val appSrc = File(projectRoot, "app/src")
        if (appSrc.exists()) {
            appSrc.walkTopDown().filter { it.isFile }.forEach { srcFile ->
                val rel = srcFile.relativeTo(projectRoot).path
                val dest = File(snapDir, rel)
                dest.parentFile?.mkdirs()
                srcFile.copyTo(dest, overwrite = true)
                copied++
            }
        }
        File(snapDir, ".meta_label").writeText("$label\n$now")

        pruneOldSnapshots(snapshotsDir)
        return ProjectSnapshot(id = id, label = label, createdAtMs = now, fileCount = copied)
    }

    fun listSnapshots(projectRoot: File): List<ProjectSnapshot> {
        val snapshotsDir = File(projectRoot, ".pab/snapshots")
        if (!snapshotsDir.exists()) return emptyList()
        return snapshotsDir.listFiles()
            ?.filter { it.isDirectory }
            ?.map { dir ->
                val metaLines = File(dir, ".meta_label").takeIf { it.exists() }?.readLines().orEmpty()
                val label = metaLines.getOrNull(0) ?: dir.name.substringAfter('_', dir.name)
                val ts = metaLines.getOrNull(1)?.toLongOrNull() ?: dir.lastModified()
                val count = dir.walkTopDown().count { it.isFile && it.name != ".meta_label" }
                ProjectSnapshot(id = dir.name, label = label, createdAtMs = ts, fileCount = count)
            }
            ?.sortedByDescending { it.createdAtMs }
            .orEmpty()
    }

    fun unifiedDiffForFile(projectRoot: File, snapshotId: String, relativePath: String): String {
        val snapDir = File(projectRoot, ".pab/snapshots/$snapshotId")
        val snapFile = File(snapDir, relativePath)
        val currentFile = File(projectRoot, relativePath)
        val oldLines = if (snapFile.exists()) snapFile.readLines() else emptyList()
        val newLines = if (currentFile.exists()) currentFile.readLines() else emptyList()
        val patch = DiffUtils.diff(oldLines, newLines)
        val diffLines = UnifiedDiffUtils.generateUnifiedDiff(
            "snapshot/$relativePath",
            "current/$relativePath",
            oldLines,
            patch,
            3,
        )
        return diffLines.joinToString("\n")
    }

    fun restoreSnapshot(projectRoot: File, snapshotId: String): Int {
        val snapDir = File(projectRoot, ".pab/snapshots/$snapshotId")
        require(snapDir.exists() && snapDir.isDirectory) { "Snapshot '$snapshotId' not found" }

        // Save a safety checkpoint of current state before restoring
        createSnapshot(projectRoot, "before_restore")

        val currentSrc = File(projectRoot, "app/src")
        if (currentSrc.exists()) {
            currentSrc.deleteRecursively()
        }

        var restored = 0
        snapDir.walkTopDown().filter { it.isFile && it.name != ".meta_label" }.forEach { snapFile ->
            val rel = snapFile.relativeTo(snapDir).path
            val target = File(projectRoot, rel)
            target.parentFile?.mkdirs()
            snapFile.copyTo(target, overwrite = true)
            restored++
        }
        return restored
    }

    private fun pruneOldSnapshots(snapshotsDir: File) {
        val dirs = snapshotsDir.listFiles()?.filter { it.isDirectory }?.sortedBy { it.name }.orEmpty()
        if (dirs.size > MAX_SNAPSHOTS) {
            dirs.take(dirs.size - MAX_SNAPSHOTS).forEach { it.deleteRecursively() }
        }
    }
}
