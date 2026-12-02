package com.cue.pocketappbuilder.core.cache

import java.io.File

data class CacheBreakdown(
    val mavenBytes: Long = 0L,
    val dexedBytes: Long = 0L,
    val buildArtifactsBytes: Long = 0L,
    val snapshotsBytes: Long = 0L,
) {
    val totalBytes: Long get() = mavenBytes + dexedBytes + buildArtifactsBytes + snapshotsBytes
}

data class CachePruneReport(
    val beforeBytes: Long,
    val afterBytes: Long,
    val deletedFiles: Int,
) {
    val freedBytes: Long get() = (beforeBytes - afterBytes).coerceAtLeast(0L)
}

object CacheHygieneManager {

    fun inspect(filesDir: File): CacheBreakdown {
        val mavenDir = File(filesDir, "maven-cache")
        val dexedDir = File(filesDir, "dexed")
        val projectsDir = File(filesDir, "projects")

        var buildBytes = 0L
        var snapBytes = 0L
        projectsDir.listFiles()?.forEach { proj ->
            if (proj.isDirectory) {
                buildBytes += dirSize(File(proj, ".pab/build")) + dirSize(File(proj, ".pab/cache"))
                snapBytes += dirSize(File(proj, ".pab/snapshots"))
            }
        }

        return CacheBreakdown(
            mavenBytes = dirSize(mavenDir),
            dexedBytes = dirSize(dexedDir),
            buildArtifactsBytes = buildBytes,
            snapshotsBytes = snapBytes,
        )
    }

    fun enforceCap(filesDir: File, capMb: Int): CachePruneReport {
        val maxBytes = capMb.coerceAtLeast(1).toLong() * 1024L * 1024L
        val before = inspect(filesDir).totalBytes
        if (before <= maxBytes) {
            return CachePruneReport(beforeBytes = before, afterBytes = before, deletedFiles = 0)
        }

        val evictableFiles = mutableListOf<File>()
        listOf(
            File(filesDir, "maven-cache"),
            File(filesDir, "dexed"),
        ).forEach { dir ->
            if (dir.exists()) {
                dir.walkTopDown().filter { it.isFile }.forEach { evictableFiles += it }
            }
        }
        File(filesDir, "projects").listFiles()?.forEach { proj ->
            if (proj.isDirectory) {
                File(proj, ".pab/cache").takeIf { it.exists() }?.walkTopDown()?.filter { it.isFile }?.forEach {
                    evictableFiles += it
                }
            }
        }

        evictableFiles.sortBy { it.lastModified() }
        var running = before
        var deleted = 0
        for (file in evictableFiles) {
            if (running <= maxBytes) break
            val len = file.length()
            if (file.delete()) {
                running = (running - len).coerceAtLeast(0L)
                deleted++
            }
        }

        val after = inspect(filesDir).totalBytes
        return CachePruneReport(beforeBytes = before, afterBytes = after, deletedFiles = deleted)
    }

    private fun dirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }
}
