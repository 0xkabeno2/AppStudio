package com.cue.pocketappbuilder.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.cue.pocketappbuilder.MainActivity
import com.cue.pocketappbuilder.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ForegroundTaskState(
    val running: Boolean = false,
    val title: String = "",
    val detail: String = "",
    val progressPercent: Int? = null,
)

class StudioForegroundService : Service() {

    companion object {
        const val ACTION_CANCEL = "com.cue.pocketappbuilder.action.CANCEL_JOB"
        const val ACTION_INSTALL_RESULT = "com.cue.pocketappbuilder.action.INSTALL_RESULT"
        private const val NOTIFICATION_ID = 4201
    }

    inner class LocalBinder : Binder() {
        fun getService(): StudioForegroundService = this@StudioForegroundService
    }

    private val binder = LocalBinder()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var activeJob: Job? = null

    private val _taskState = MutableStateFlow(ForegroundTaskState())
    val taskState = _taskState.asStateFlow()

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            cancelActiveTask()
        }
        return START_NOT_STICKY
    }

    fun launchTask(
        title: String,
        initialDetail: String,
        block: suspend (updateProgress: (detail: String, percent: Int?) -> Unit) -> Unit,
    ) {
        activeJob?.cancel()
        _taskState.value = ForegroundTaskState(true, title, initialDetail, null)
        promoteToForeground(title, initialDetail, null)

        activeJob = serviceScope.launch {
            try {
                block { detail, pct ->
                    _taskState.value = ForegroundTaskState(true, title, detail, pct)
                    updateNotification(title, detail, pct)
                }
            } finally {
                _taskState.value = ForegroundTaskState(running = false)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    fun cancelActiveTask() {
        activeJob?.cancel()
        activeJob = null
        _taskState.value = ForegroundTaskState(running = false, title = "Cancelled")
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun promoteToForeground(title: String, detail: String, percent: Int?) {
        val notification = buildNotification(title, detail, percent)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(title: String, detail: String, percent: Int?) {
        val nm = getSystemService(android.app.NotificationManager::class.java) ?: return
        nm.notify(NOTIFICATION_ID, buildNotification(title, detail, percent))
    }

    private fun buildNotification(title: String, detail: String, percent: Int?): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val cancelIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, StudioForegroundService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, getString(R.string.notification_channel_id))
            .setSmallIcon(R.mipmap.ic_launcher_round)
            .setContentTitle(title)
            .setContentText(detail)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .setProgress(100, percent ?: 0, percent == null)
            .addAction(0, getString(R.string.action_stop), cancelIntent)
            .build()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }
}

sealed interface InstallEvent {
    data class ConfirmationNeeded(val intent: Intent) : InstallEvent
    data class Completed(val success: Boolean, val message: String, val packageName: String?) : InstallEvent
}

object InstallEventBus {
    private val _events = MutableSharedFlow<InstallEvent>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    fun emit(event: InstallEvent) {
        _events.tryEmit(event)
    }
}

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val pkg = intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME)
        val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirmIntent = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirmIntent != null) {
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    InstallEventBus.emit(InstallEvent.ConfirmationNeeded(confirmIntent))
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                InstallEventBus.emit(InstallEvent.Completed(true, "Installed successfully!", pkg))
            }
            else -> {
                InstallEventBus.emit(
                    InstallEvent.Completed(false, msg.ifBlank { "Install failed (status $status)" }, pkg),
                )
            }
        }
    }
}
