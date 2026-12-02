package com.cue.pocketappbuilder.core.noncoder

import java.io.File

data class PermissionAuditFinding(
    val permission: String,
    val friendlyName: String,
    val reason: String,
    val isMissingFromManifest: Boolean,
    val isProhibitedBroadStorage: Boolean = false,
)

object SmartPermissionsHelper {

    private data class CodeSignal(
        val pattern: Regex,
        val permission: String,
        val friendlyName: String,
        val reason: String,
    )

    private val signals = listOf(
        CodeSignal(
            pattern = Regex("(HttpURLConnection|OkHttpClient|URL\\(\"http|Retrofit|WebView)"),
            permission = "android.permission.INTERNET",
            friendlyName = "Internet Access",
            reason = "Network or WebView usage detected in source files.",
        ),
        CodeSignal(
            pattern = Regex("(CameraManager|CameraX|ACTION_IMAGE_CAPTURE|MediaRecorder)"),
            permission = "android.permission.CAMERA",
            friendlyName = "Camera",
            reason = "Camera API usage detected in source files.",
        ),
        CodeSignal(
            pattern = Regex("(LocationManager|FusedLocationProviderClient|requestLocationUpdates)"),
            permission = "android.permission.ACCESS_FINE_LOCATION",
            friendlyName = "Precise Location",
            reason = "Location tracking API detected in source files.",
        ),
        CodeSignal(
            pattern = Regex("(NotificationManager|NotificationChannel|notify\\()"),
            permission = "android.permission.POST_NOTIFICATIONS",
            friendlyName = "Notifications (Android 13+)",
            reason = "Local notification posting detected.",
        ),
        CodeSignal(
            pattern = Regex("(Vibrator|VibrationEffect)"),
            permission = "android.permission.VIBRATE",
            friendlyName = "Vibration / Haptics",
            reason = "Device Vibrator service detected.",
        ),
        CodeSignal(
            pattern = Regex("(AudioRecord|SpeechRecognizer)"),
            permission = "android.permission.RECORD_AUDIO",
            friendlyName = "Microphone",
            reason = "Audio capture or voice recognition detected.",
        ),
    )

    private val broadStoragePerms = setOf(
        "android.permission.READ_EXTERNAL_STORAGE",
        "android.permission.WRITE_EXTERNAL_STORAGE",
        "android.permission.READ_MEDIA_IMAGES",
        "android.permission.READ_MEDIA_VIDEO",
    )

    fun auditProject(projectRoot: File): List<PermissionAuditFinding> {
        val manifestFile = File(projectRoot, "app/src/main/AndroidManifest.xml")
        val manifestXml = if (manifestFile.exists()) manifestFile.readText() else ""
        val declared = Regex("<uses-permission\\s+[^>]*android:name=\"([^\"]+)\"")
            .findAll(manifestXml)
            .map { it.groupValues[1] }
            .toSet()

        val sourceText = buildString {
            File(projectRoot, "app/src/main/java").takeIf { it.exists() }?.walkTopDown()
                ?.filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
                ?.forEach { append(it.readText()).append('\n') }
        }

        val findings = mutableListOf<PermissionAuditFinding>()
        signals.forEach { sig ->
            if (sig.pattern.containsMatchIn(sourceText)) {
                findings += PermissionAuditFinding(
                    permission = sig.permission,
                    friendlyName = sig.friendlyName,
                    reason = sig.reason,
                    isMissingFromManifest = sig.permission !in declared,
                )
            }
        }
        declared.filter { it in broadStoragePerms }.forEach { bad ->
            findings += PermissionAuditFinding(
                permission = bad,
                friendlyName = "Broad Storage ($bad)",
                reason = "Google Play policy prefers the zero-permission Android Photo Picker (PickVisualMedia) instead of broad storage permissions.",
                isMissingFromManifest = false,
                isProhibitedBroadStorage = true,
            )
        }
        return findings
    }

    fun applyMissingPermissions(projectRoot: File, permissions: List<String>) {
        val manifestFile = File(projectRoot, "app/src/main/AndroidManifest.xml")
        if (!manifestFile.exists() || permissions.isEmpty()) return
        var xml = manifestFile.readText()
        val missing = permissions.distinct().filter { !xml.contains(it) }
        if (missing.isEmpty()) return
        val lines = missing.joinToString("\n") { "    <uses-permission android:name=\"$it\" />" }
        xml = xml.replaceFirst("<application", "$lines\n\n    <application")
        manifestFile.writeText(xml)
    }
}
