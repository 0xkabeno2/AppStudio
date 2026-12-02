package com.cue.pocketappbuilder.core.storage

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class SafSyncReport(
    val copiedCount: Int,
    val skippedCount: Int,
    val detail: String,
)

object SafProjectSync {

    private val excludedDirs = setOf(".pab", ".git", "build", ".gradle")

    suspend fun exportToSafTree(
        context: Context,
        projectRoot: File,
        treeUri: Uri,
    ): SafSyncReport = withContext(Dispatchers.IO) {
        val cr = context.contentResolver
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)

        var copied = 0
        var skipped = 0
        projectRoot.walkTopDown()
            .onEnter { dir -> dir == projectRoot || dir.name !in excludedDirs }
            .filter { it.isFile && !it.name.endsWith(".jks") && !it.name.endsWith(".p12") }
            .forEach { file ->
                val rel = file.relativeTo(projectRoot).path.replace('\\', '/')
                val parts = rel.split('/')
                var parentUri = rootDocUri
                for (i in 0 until parts.lastIndex) {
                    parentUri = ensureChildDirectory(context, treeUri, parentUri, parts[i])
                        ?: return@withContext SafSyncReport(copied, skipped, "Unable to create folder ${parts[i]}")
                }
                val fileName = parts.last()
                val existing = findChild(context, treeUri, parentUri, fileName)
                if (existing != null && existing.second == file.length() && existing.third >= file.lastModified()) {
                    skipped++
                } else {
                    val targetUri = existing?.first ?: DocumentsContract.createDocument(
                        cr,
                        parentUri,
                        mimeFor(fileName),
                        fileName,
                    )
                    if (targetUri != null) {
                        cr.openOutputStream(targetUri, "wt")?.use { out ->
                            file.inputStream().use { inp -> inp.copyTo(out) }
                        }
                        copied++
                    } else {
                        skipped++
                    }
                }
            }
        SafSyncReport(copied, skipped, "Exported $copied file(s), skipped $skipped unchanged.")
    }

    suspend fun importFromSafTree(
        context: Context,
        projectRoot: File,
        treeUri: Uri,
    ): SafSyncReport = withContext(Dispatchers.IO) {
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        var copied = 0
        var skipped = 0

        fun walkDoc(parentDocId: String, relPrefix: String) {
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            )
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val docId = c.getString(0)
                    val name = c.getString(1)
                    val mime = c.getString(2)
                    val size = c.getLong(3)
                    val mtime = c.getLong(4)
                    if (name in excludedDirs || name.endsWith(".jks") || name.endsWith(".p12")) {
                        skipped++
                        continue
                    }
                    val rel = if (relPrefix.isEmpty()) name else "$relPrefix/$name"
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        walkDoc(docId, rel)
                    } else {
                        val dest = File(projectRoot, rel)
                        if (dest.exists() && dest.length() == size && dest.lastModified() >= mtime) {
                            skipped++
                        } else {
                            dest.parentFile?.mkdirs()
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            context.contentResolver.openInputStream(docUri)?.use { inp ->
                                dest.outputStream().use { out -> inp.copyTo(out) }
                            }
                            copied++
                        }
                    }
                }
            }
        }

        walkDoc(rootDocId, "")
        SafSyncReport(copied, skipped, "Synced $copied file(s), skipped $skipped unchanged.")
    }

    private fun ensureChildDirectory(context: Context, treeUri: Uri, parentUri: Uri, name: String): Uri? {
        findChild(context, treeUri, parentUri, name)?.first?.let { return it }
        return DocumentsContract.createDocument(
            context.contentResolver,
            parentUri,
            DocumentsContract.Document.MIME_TYPE_DIR,
            name,
        )
    }

    private fun findChild(context: Context, treeUri: Uri, parentUri: Uri, name: String): Triple<Uri, Long, Long>? {
        val parentId = DocumentsContract.getDocumentId(parentUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
        val proj = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        context.contentResolver.query(childrenUri, proj, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                if (c.getString(1) == name) {
                    val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, c.getString(0))
                    return Triple(uri, c.getLong(2), c.getLong(3))
                }
            }
        }
        return null
    }

    private fun mimeFor(fileName: String): String = when {
        fileName.endsWith(".xml") -> "text/xml"
        fileName.endsWith(".json") -> "application/json"
        fileName.endsWith(".kt") || fileName.endsWith(".java") || fileName.endsWith(".kts") -> "text/plain"
        else -> "application/octet-stream"
    }
}
