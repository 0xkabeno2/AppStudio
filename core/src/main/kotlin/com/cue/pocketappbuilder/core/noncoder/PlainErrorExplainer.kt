package com.cue.pocketappbuilder.core.noncoder

data class ExplainedIssue(
    val title: String,
    val plainSummary: String,
    val howToFix: String,
    val aiFixPrompt: String,
    val file: String = "",
    val line: Int = 1,
)

object PlainErrorExplainer {

    fun explainCompilerMessage(file: String, line: Int, rawMessage: String): ExplainedIssue {
        val m = rawMessage.trim()
        val loc = if (file.isNotBlank()) " in ${file.substringAfterLast('/')} (line $line)" else ""
        return when {
            m.contains("cannot find symbol", true) || m.contains("Unresolved reference", true) -> {
                val missing = Regex("(?:symbol:\\s*(?:class|variable|method)\\s+|Unresolved reference[:\\s]+)([A-Za-z0-9_]+)")
                    .find(m)?.groupValues?.getOrNull(1) ?: "that name"
                ExplainedIssue(
                    title = "Missing Import or Name ($missing)",
                    plainSummary = "The app tried to use '$missing'$loc, but Android couldn't find where it was defined.",
                    howToFix = "Check spelling, add the missing import statement at the top, or define '$missing'.",
                    aiFixPrompt = "Fix the missing symbol or import error '$m' at $file:$line.",
                    file = file,
                    line = line,
                )
            }
            m.contains("does not exist", true) && m.contains("package", true) -> ExplainedIssue(
                title = "Missing Library / Package",
                plainSummary = "Your code imports a library package$loc that isn't added to project dependencies yet.",
                howToFix = "Open Deps and add the required Maven library, or switch to standard Android classes.",
                aiFixPrompt = "Resolve the missing package error '$m' at $file:$line by adding the right dependency or import.",
                file = file,
                line = line,
            )
            m.contains("expected", true) && m.contains(";") -> ExplainedIssue(
                title = "Missing Semicolon",
                plainSummary = "A Java statement$loc is missing a ';' at the end of the line.",
                howToFix = "Add a semicolon ';' at the end of line $line.",
                aiFixPrompt = "Fix the syntax error (missing semicolon) in $file at line $line: $m",
                file = file,
                line = line,
            )
            m.contains("AAPT", true) || m.contains("resource", true) && m.contains("not found", true) -> ExplainedIssue(
                title = "Layout or Resource Mistake",
                plainSummary = "An XML layout, icon, or ID reference$loc doesn't match any resource in res/.",
                howToFix = "Open the Visual Screen Builder or check the @id / @drawable spelling in XML.",
                aiFixPrompt = "Fix the Android XML resource/layout error '$m' at $file:$line.",
                file = file,
                line = line,
            )
            m.contains("Duplicate class", true) -> ExplainedIssue(
                title = "Duplicate Library Conflict",
                plainSummary = "Two dependencies include the same Java/Kotlin class.",
                howToFix = "Remove the overlapping dependency in Deps or use a single AndroidX version.",
                aiFixPrompt = "Resolve the duplicate class conflict in dependencies: $m",
                file = file,
                line = line,
            )
            else -> ExplainedIssue(
                title = "Build Problem$loc",
                plainSummary = m.ifEmpty { "Compilation stopped due to a code or resource issue." },
                howToFix = "Tap 'Fix with AI' to let the agent inspect $file around line $line.",
                aiFixPrompt = "Diagnose and fix this build error in $file:$line -> $m",
                file = file,
                line = line,
            )
        }
    }

    fun explainRuntimeCrash(stackTrace: String): ExplainedIssue {
        val raw = stackTrace.trim()
        return when {
            raw.contains("NullPointerException", true) -> ExplainedIssue(
                title = "Missing View or Empty Value (NullPointer)",
                plainSummary = "The app tried to use a button, text box, or variable that wasn't created yet.",
                howToFix = "Check that findViewById(R.id.something) matches the exact android:id in activity_main.xml.",
                aiFixPrompt = "Fix this NullPointerException crash from my app:\n${raw.take(800)}",
            )
            raw.contains("ActivityNotFoundException", true) -> ExplainedIssue(
                title = "Screen Not Registered",
                plainSummary = "The app tried to open a screen or external chooser that isn't declared in AndroidManifest.xml.",
                howToFix = "Add the <activity> entry to AndroidManifest.xml or wrap the Intent launch in a try/catch.",
                aiFixPrompt = "Fix this ActivityNotFoundException crash:\n${raw.take(800)}",
            )
            raw.contains("SecurityException", true) -> ExplainedIssue(
                title = "Missing Android Permission",
                plainSummary = "Android blocked the action because a required permission wasn't declared or granted.",
                howToFix = "Open Permissions Check and add the missing <uses-permission> or runtime request.",
                aiFixPrompt = "Fix this SecurityException permission crash:\n${raw.take(800)}",
            )
            raw.contains("NetworkOnMainThreadException", true) -> ExplainedIssue(
                title = "Network Call on UI Thread",
                plainSummary = "Android forbids downloading data directly on the screen thread because it freezes UI.",
                howToFix = "Move the HTTP request to a background Thread or Kotlin Coroutine (Dispatchers.IO).",
                aiFixPrompt = "Move network code off the main thread to fix NetworkOnMainThreadException:\n${raw.take(800)}",
            )
            else -> ExplainedIssue(
                title = "App Stopped Unexpectedly",
                plainSummary = raw.lineSequence().firstOrNull()?.take(180) ?: "Runtime exception captured from debug app.",
                howToFix = "Tap 'Fix Crash with AI' to automatically inspect and repair the crashing code.",
                aiFixPrompt = "Analyze and fix this runtime crash captured from the debug app:\n${raw.take(900)}",
            )
        }
    }
}
