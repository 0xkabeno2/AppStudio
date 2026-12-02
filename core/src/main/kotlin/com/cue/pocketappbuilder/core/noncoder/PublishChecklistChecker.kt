package com.cue.pocketappbuilder.core.noncoder

import com.cue.pocketappbuilder.core.model.PabConfig
import java.io.File

data class ChecklistItem(
    val id: String,
    val title: String,
    val passed: Boolean,
    val detail: String,
)

data class PublishChecklistReport(
    val items: List<ChecklistItem>,
) {
    val allPassed: Boolean get() = items.all { it.passed }
    val passedCount: Int get() = items.count { it.passed }
}

object PublishChecklistChecker {

    private val buzzwords = listOf("free", "best", "#1", "top")

    fun evaluate(
        projectRoot: File,
        pab: PabConfig,
        releaseKeyBackupConfirmed: Boolean = true,
    ): PublishChecklistReport {
        val pkgOk = !pab.packageName.startsWith("com.example.") &&
            pab.packageName.count { it == '.' } >= 2
        val titleTrimmed = pab.appName.trim()
        val hasBuzzword = buzzwords.any { titleTrimmed.lowercase().contains(it) }
        val titleOk = titleTrimmed.isNotEmpty() && titleTrimmed.length <= 30 && !hasBuzzword
        val keyOk = !pab.releaseKeyAlias.isNullOrBlank()
        val targetOk = pab.targetSdk >= 35
        val minifyOk = pab.minifyEnabled
        val permFindings = SmartPermissionsHelper.auditProject(projectRoot)
        val storageOk = permFindings.none { it.isProhibitedBroadStorage }
        val missingPermCount = permFindings.count { it.isMissingFromManifest }
        val hasAboutOrPrivacy = File(projectRoot, "app/src/main").walkTopDown()
            .any { it.isFile && (it.name.contains("About", true) || it.name.contains("Privacy", true)) }

        val items = listOf(
            ChecklistItem(
                id = "package_id",
                title = "Unique Application ID",
                passed = pkgOk,
                detail = if (pkgOk) pab.packageName else "Replace com.example.* with your own domain package (e.g. dev.yourname.app).",
            ),
            ChecklistItem(
                id = "play_title",
                title = "Google Play App Name (<= 30 chars)",
                passed = titleOk,
                detail = if (titleOk) "\"$titleTrimmed\" (${titleTrimmed.length}/30)" else "Keep app title <= 30 chars without promotional words like Free/Best/#1.",
            ),
            ChecklistItem(
                id = "release_key",
                title = "Release Keystore Assigned",
                passed = keyOk,
                detail = if (keyOk) "Signing with alias '${pab.releaseKeyAlias}'" else "Create & assign a PKCS12 release key in Settings -> Release Keystores.",
            ),
            ChecklistItem(
                id = "key_backup",
                title = "Keystore Backup Safety",
                passed = keyOk && releaseKeyBackupConfirmed,
                detail = if (keyOk && releaseKeyBackupConfirmed) "PKCS12 key present for backup/export" else "Export a backup of your .p12 key before uploading to Play.",
            ),
            ChecklistItem(
                id = "target_sdk",
                title = "Target SDK >= 35",
                passed = targetOk,
                detail = "targetSdk = ${pab.targetSdk}",
            ),
            ChecklistItem(
                id = "r8_minify",
                title = "Release Shrinking (R8 minifyEnabled)",
                passed = minifyOk,
                detail = if (minifyOk) "R8 code shrinking enabled" else "Enable minifyEnabled in pab.json / release config for smaller AAB/APK.",
            ),
            ChecklistItem(
                id = "play_storage",
                title = "Zero Broad Storage Permissions",
                passed = storageOk && missingPermCount == 0,
                detail = when {
                    !storageOk -> "Remove READ_EXTERNAL_STORAGE / READ_MEDIA_*; use Android Photo Picker."
                    missingPermCount > 0 -> "$missingPermCount permission(s) detected in code missing from AndroidManifest.xml."
                    else -> "Manifest permissions look compliant."
                },
            ),
            ChecklistItem(
                id = "about_privacy",
                title = "About & Licenses Helper Included",
                passed = hasAboutOrPrivacy,
                detail = if (hasAboutOrPrivacy) "AboutHelper included in project" else "Add an About / Licenses helper from the Starter checklist.",
            ),
        )
        return PublishChecklistReport(items)
    }
}
