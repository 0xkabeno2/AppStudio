package com.cue.pocketappbuilder.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.cue.pocketappbuilder.core.model.PabConfig
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.io.File

data class AppCrashReportEvent(
    val packageName: String,
    val projectId: String?,
    val stackTrace: String,
    val timestampMs: Long,
)

object AppCrashEventBus {
    private val _events = MutableSharedFlow<AppCrashReportEvent>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    fun emit(event: AppCrashReportEvent) {
        _events.tryEmit(event)
    }
}

class StudioAppCrashReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_APP_CRASH) return
        val pkg = intent.getStringExtra(EXTRA_PACKAGE_NAME)?.trim().orEmpty()
        val trace = intent.getStringExtra(EXTRA_STACK_TRACE)?.trim().orEmpty()
        if (pkg.isEmpty() || trace.isEmpty()) return

        val ts = intent.getLongExtra(EXTRA_TIMESTAMP, System.currentTimeMillis())
        val projectsDir = File(context.filesDir, "projects")
        var matchedProjectId: String? = null
        projectsDir.listFiles()?.forEach { dir ->
            val pabFile = File(dir, "pab.json")
            if (dir.isDirectory && pabFile.exists()) {
                val cfg = runCatching { PabConfig.fromJson(pabFile.readText()) }.getOrNull()
                if (cfg?.packageName == pkg) {
                    matchedProjectId = dir.name
                    val crashFile = File(dir, ".pab/last-app-crash.txt").apply { parentFile?.mkdirs() }
                    crashFile.writeText("Package: $pkg\nTimestamp: $ts\n\n$trace")
                }
            }
        }
        AppCrashEventBus.emit(
            AppCrashReportEvent(
                packageName = pkg,
                projectId = matchedProjectId,
                stackTrace = trace,
                timestampMs = ts,
            ),
        )
    }

    companion object {
        const val ACTION_APP_CRASH = "pocket.app.studio.ACTION_APP_CRASH"
        const val EXTRA_PACKAGE_NAME = "packageName"
        const val EXTRA_STACK_TRACE = "stackTrace"
        const val EXTRA_TIMESTAMP = "timestamp"

        fun generateDebugCrashHelperJava(packageName: String): String = """
            package $packageName;

            import android.content.Context;
            import android.content.Intent;
            import java.io.PrintWriter;
            import java.io.StringWriter;

            public final class PabCrashHandler {
                private PabCrashHandler() {}

                public static void install(final Context context) {
                    final Context appCtx = context.getApplicationContext();
                    final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
                    Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
                        try {
                            StringWriter sw = new StringWriter();
                            throwable.printStackTrace(new PrintWriter(sw));
                            Intent intent = new Intent("pocket.app.studio.ACTION_APP_CRASH");
                            intent.setPackage("pocket.app.studio");
                            intent.putExtra("packageName", appCtx.getPackageName());
                            intent.putExtra("stackTrace", sw.toString());
                            intent.putExtra("timestamp", System.currentTimeMillis());
                            appCtx.sendBroadcast(intent);
                        } catch (Throwable ignored) {
                        }
                        if (previous != null) previous.uncaughtException(thread, throwable);
                    });
                }
            }
        """.trimIndent()
    }
}
