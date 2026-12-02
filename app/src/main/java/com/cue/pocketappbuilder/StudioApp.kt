package com.cue.pocketappbuilder

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.room.Room
import com.cue.pocketappbuilder.ai.AgentEngine
import com.cue.pocketappbuilder.ai.OpenAiCompatClient
import com.cue.pocketappbuilder.buildtools.ApkSigningManager
import com.cue.pocketappbuilder.buildtools.KotlinCompilerHook
import com.cue.pocketappbuilder.buildtools.OnDeviceBackend
import com.cue.pocketappbuilder.buildtools.SdkDownloader
import com.cue.pocketappbuilder.buildtools.ToolchainSelfCheck
import com.cue.pocketappbuilder.kotlinc.ServiceKotlinCompilerHook
import com.cue.pocketappbuilder.core.crash.CrashReportStore
import com.cue.pocketappbuilder.core.security.HostAllowlistRegistry
import com.cue.pocketappbuilder.core.security.KeystoreSecretStore
import com.cue.pocketappbuilder.core.security.NetworkAllowlistInterceptor
import com.cue.pocketappbuilder.core.settings.SettingsStore
import com.cue.pocketappbuilder.core.storage.ProjectRepository
import com.cue.pocketappbuilder.core.storage.StudioDatabase
import com.cue.pocketappbuilder.deps.MavenResolver
import com.cue.pocketappbuilder.BuildConfig
import com.cue.pocketappbuilder.R
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class StudioContainer(context: Context) {
    val appContext: Context = context.applicationContext

    val database: StudioDatabase by lazy {
        Room.databaseBuilder(appContext, StudioDatabase::class.java, "pocket_studio.db")
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()
    }

    val settingsStore: SettingsStore by lazy { SettingsStore(appContext) }
    val secretStore: KeystoreSecretStore by lazy { KeystoreSecretStore(appContext) }
    val hostAllowlistRegistry: HostAllowlistRegistry by lazy { HostAllowlistRegistry() }

    val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor(NetworkAllowlistInterceptor(hostAllowlistRegistry))
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    val crashReportStore: CrashReportStore by lazy {
        CrashReportStore(
            context = appContext,
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
        )
    }

    val projectRepository: ProjectRepository by lazy {
        ProjectRepository(
            context = appContext,
            projectDao = database.projectDao(),
            buildHistoryDao = database.buildHistoryDao(),
            agentMessageDao = database.agentMessageDao(),
        )
    }

    val sdkDownloader: SdkDownloader by lazy {
        SdkDownloader(appContext, okHttpClient)
    }

    val mavenResolver: MavenResolver by lazy {
        MavenResolver(appContext, okHttpClient)
    }

    val signingManager: ApkSigningManager by lazy {
        ApkSigningManager(appContext)
    }

    val kotlinCompilerHook: KotlinCompilerHook by lazy {
        ServiceKotlinCompilerHook(appContext)
    }

    val toolchainSelfCheck: ToolchainSelfCheck by lazy {
        ToolchainSelfCheck(appContext, sdkDownloader, signingManager, kotlinCompilerHook)
    }

    val buildBackend: OnDeviceBackend by lazy {
        OnDeviceBackend(
            context = appContext,
            sdkDownloader = sdkDownloader,
            mavenResolver = mavenResolver,
            signingManager = signingManager,
            crashReportStore = crashReportStore,
            kotlinCompilerHook = kotlinCompilerHook,
            hostAllowlistRegistry = hostAllowlistRegistry,
        )
    }

    val openAiCompatClient: OpenAiCompatClient by lazy {
        OpenAiCompatClient(okHttpClient)
    }

    val agentEngine: AgentEngine by lazy {
        AgentEngine(
            projectRepository = projectRepository,
            buildBackend = buildBackend,
            agentMessageDao = database.agentMessageDao(),
            client = openAiCompatClient,
        )
    }
}

class StudioApp : Application() {
    val container: StudioContainer by lazy { StudioContainer(this) }

    override fun onCreate() {
        super.onCreate()
        container.crashReportStore.installGlobalUncaughtHandler()
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                getString(R.string.notification_channel_id),
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Live progress and cancellation for SDK downloads, APK builds, and AI agent runs"
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }
}
