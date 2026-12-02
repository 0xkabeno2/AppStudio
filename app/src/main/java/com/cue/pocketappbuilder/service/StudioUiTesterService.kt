package com.cue.pocketappbuilder.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AccessibilityNodeSnapshot(
    val className: String,
    val viewId: String,
    val text: String,
    val contentDescription: String,
    val clickable: Boolean,
    val widthPx: Int,
    val heightPx: Int,
    val screenWidthPx: Int,
    val screenHeightPx: Int,
)

data class UiInspectionFinding(
    val severity: String,
    val summary: String,
)

object UiTreeAnalyzer {

    fun inspectNodes(
        nodes: List<AccessibilityNodeSnapshot>,
        density: Float = 3.0f,
    ): List<UiInspectionFinding> {
        val findings = mutableListOf<UiInspectionFinding>()
        val minTouchPx = (48f * density).toInt()
        for (node in nodes) {
            if (node.clickable && (node.widthPx in 1 until minTouchPx || node.heightPx in 1 until minTouchPx)) {
                findings += UiInspectionFinding(
                    severity = "WARN",
                    summary = "Small touch target (${node.widthPx}x${node.heightPx}px < 48dp) on ${node.viewId.ifBlank { node.className }}",
                )
            }
            if (node.clickable && node.text.isBlank() && node.contentDescription.isBlank()) {
                findings += UiInspectionFinding(
                    severity = "WARN",
                    summary = "Missing accessibility label / contentDescription on interactive ${node.viewId.ifBlank { node.className }}",
                )
            }
            if (node.screenWidthPx > 0 && node.widthPx > node.screenWidthPx) {
                findings += UiInspectionFinding(
                    severity = "ERROR",
                    summary = "Horizontal overflow clipped on ${node.viewId.ifBlank { node.className }}",
                )
            }
        }
        return findings
    }
}

object UiTesterReportBus {
    private val _latestFindings = MutableStateFlow<List<UiInspectionFinding>>(emptyList())
    val latestFindings: StateFlow<List<UiInspectionFinding>> = _latestFindings.asStateFlow()

    fun publish(findings: List<UiInspectionFinding>) {
        _latestFindings.value = findings
    }
}

class StudioUiTesterService : AccessibilityService() {

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString().orEmpty()
        if (pkg.isBlank() || pkg == packageName || pkg.startsWith("com.android.systemui")) return

        val metrics = resources.displayMetrics
        val snapshots = mutableListOf<AccessibilityNodeSnapshot>()
        collectNodes(root, metrics.widthPixels, metrics.heightPixels, snapshots, depth = 0)
        val findings = UiTreeAnalyzer.inspectNodes(snapshots, metrics.density)
        UiTesterReportBus.publish(findings)
    }

    override fun onInterrupt() = Unit

    private fun collectNodes(
        node: AccessibilityNodeInfo,
        screenW: Int,
        screenH: Int,
        out: MutableList<AccessibilityNodeSnapshot>,
        depth: Int,
    ) {
        if (depth > 16 || out.size >= 120) return
        val rect = Rect()
        node.getBoundsInScreen(rect)
        out += AccessibilityNodeSnapshot(
            className = node.className?.toString().orEmpty(),
            viewId = node.viewIdResourceName.orEmpty(),
            text = node.text?.toString().orEmpty(),
            contentDescription = node.contentDescription?.toString().orEmpty(),
            clickable = node.isClickable,
            widthPx = rect.width().coerceAtLeast(0),
            heightPx = rect.height().coerceAtLeast(0),
            screenWidthPx = screenW,
            screenHeightPx = screenH,
        )
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { child ->
                collectNodes(child, screenW, screenH, out, depth + 1)
            }
        }
    }
}
