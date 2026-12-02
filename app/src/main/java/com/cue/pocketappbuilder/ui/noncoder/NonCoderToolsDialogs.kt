package com.cue.pocketappbuilder.ui.noncoder

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import com.cue.pocketappbuilder.core.noncoder.PermissionAuditFinding
import com.cue.pocketappbuilder.core.noncoder.ProjectSnapshot
import com.cue.pocketappbuilder.core.noncoder.PublishChecklistReport
import com.cue.pocketappbuilder.service.UiInspectionFinding
import com.cue.pocketappbuilder.ui.components.StudioCard
import com.cue.pocketappbuilder.ui.components.StudioPrimaryButton
import com.cue.pocketappbuilder.ui.components.StudioSecondaryButton
import com.cue.pocketappbuilder.ui.theme.StatusFailRed
import com.cue.pocketappbuilder.ui.theme.StatusPassGreen
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

@Composable
fun SnapshotHistoryDialog(
    snapshots: List<ProjectSnapshot>,
    onCreateSnapshot: () -> Unit,
    onRestoreSnapshot: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Time-Machine Undo History") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StudioPrimaryButton(onClick = onCreateSnapshot, modifier = Modifier.fillMaxWidth()) {
                    Text("Save Checkpoint Now")
                }
                if (snapshots.isEmpty()) {
                    Text("No snapshots saved yet. Snapshots are created automatically before AI edits or manually here.", style = MaterialTheme.typography.bodySmall)
                } else {
                    snapshots.forEach { snap ->
                        StudioCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(snap.label, style = MaterialTheme.typography.titleSmall)
                                    Text("${snap.fileCount} files", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { onRestoreSnapshot(snap.id) }) {
                                    Icon(Icons.Default.Restore, contentDescription = "Restore ${snap.label}")
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
fun PublishChecklistDialog(
    report: PublishChecklistReport,
    onInjectAboutHelper: () -> Unit,
    onBuildAab: () -> Unit,
    onOpenReleaseKeys: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Play Publish Checklist (${report.passedCount}/${report.items.size})") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                report.items.forEach { item ->
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = if (item.passed) Icons.Default.CheckCircle else Icons.Default.Error,
                            contentDescription = null,
                            tint = if (item.passed) StatusPassGreen else StatusFailRed,
                            modifier = Modifier.size(18.dp),
                        )
                        Column {
                            Text(item.title, style = MaterialTheme.typography.titleSmall)
                            Text(item.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudioSecondaryButton(onClick = onInjectAboutHelper, modifier = Modifier.weight(1f)) {
                        Text("Add About")
                    }
                    StudioSecondaryButton(onClick = onOpenReleaseKeys, modifier = Modifier.weight(1f)) {
                        Text("Keys")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onDismiss()
                onBuildAab()
            }) { Text("Build AAB") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
fun SmartPermissionsDialog(
    findings: List<PermissionAuditFinding>,
    onApplyMissing: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val missing = findings.filter { it.isMissingFromManifest }.map { it.permission }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Smart Permissions Check") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (findings.isEmpty()) {
                    Text("All clear! No missing or policy-flagged permissions detected.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    findings.forEach { f ->
                        StudioCard {
                            Text(f.friendlyName, style = MaterialTheme.typography.titleSmall)
                            Text(f.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (f.isMissingFromManifest) {
                                Text("Missing from AndroidManifest.xml", style = MaterialTheme.typography.labelSmall, color = StatusFailRed)
                            } else if (f.isProhibitedBroadStorage) {
                                Text("Recommended: Switch to PickVisualMedia", style = MaterialTheme.typography.labelSmall, color = StatusFailRed)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (missing.isNotEmpty()) {
                Button(onClick = {
                    onApplyMissing(missing)
                    onDismiss()
                }) { Text("Add Missing (${missing.size})") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
fun ApkQrShareDialog(
    sharePayloadUrlOrInfo: String,
    onShareApkFile: () -> Unit,
    onShareAabFile: () -> Unit,
    onDismiss: () -> Unit,
) {
    val qrBitmap = remember(sharePayloadUrlOrInfo) { generateQrBitmap(sharePayloadUrlOrInfo, 360) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Share & QR Install Card") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (qrBitmap != null) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = "Share QR Code",
                        modifier = Modifier.size(180.dp),
                    )
                }
                Text(
                    text = sharePayloadUrlOrInfo,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    StudioPrimaryButton(onClick = onShareApkFile, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Share APK")
                    }
                    StudioSecondaryButton(onClick = onShareAabFile, modifier = Modifier.weight(1f)) {
                        Text("Share AAB")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        },
    )
}

@Composable
fun UiTesterDialog(
    findings: List<UiInspectionFinding>,
    onOpenAccessibilitySettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Opt-In Accessibility UI Tester") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Disclosure: When enabled in Android Accessibility Settings, Pocket App Studio inspects layout bounds and labels strictly to help you spot clipped text or small touch targets in apps you test. Nothing leaves your device.",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (findings.isNotEmpty()) {
                    Text("Latest Window Findings (${findings.size}):", style = MaterialTheme.typography.labelLarge)
                    findings.take(6).forEach { f ->
                        Text("• [${f.severity}] ${f.summary}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onDismiss()
                onOpenAccessibilitySettings()
            }) { Text("Open Android Settings") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

private fun generateQrBitmap(content: String, sizePx: Int): Bitmap? {
    return runCatching {
        val matrix = QRCodeWriter().encode(content.ifBlank { "Pocket App Studio" }, BarcodeFormat.QR_CODE, sizePx, sizePx)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        for (x in 0 until sizePx) {
            for (y in 0 until sizePx) {
                bmp.setPixel(x, y, if (matrix[x, y]) AndroidColor.BLACK else AndroidColor.WHITE)
            }
        }
        bmp
    }.getOrNull()
}
