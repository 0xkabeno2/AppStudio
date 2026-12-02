package com.cue.pocketappbuilder.core.git

import org.eclipse.jgit.api.Git
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Real Git clone via JGit 5.13 (Java 8 line, the one that runs on ART; JGit 6+ needs Java 11 APIs).
 * Local history stays in [GitManager]; this only brings remote repos in.
 */
object JGitRemote {
    fun clone(url: String, dir: File, token: String?, branch: String?): String {
        val cmd = Git.cloneRepository().setURI(url).setDirectory(dir).setCloneAllBranches(false)
        if (branch != null) cmd.setBranch(branch)
        if (!token.isNullOrBlank()) cmd.setCredentialsProvider(UsernamePasswordCredentialsProvider("x-access-token", token))
        cmd.call().use { git -> return git.repository.branch }
    }

    /** Zips [dir] without .git so the existing ZIP importer can take it. */
    fun zipWorkingTree(dir: File, out: File): File {
        ZipOutputStream(out.outputStream().buffered()).use { zip ->
            dir.walkTopDown()
                .onEnter { it.name != ".git" }
                .filter { it.isFile }
                .forEach { f ->
                    zip.putNextEntry(ZipEntry(f.relativeTo(dir).invariantSeparatorsPath))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
        }
        return out
    }
}
