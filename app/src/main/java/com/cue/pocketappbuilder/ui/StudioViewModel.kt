package com.cue.pocketappbuilder.ui

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.IBinder
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cue.pocketappbuilder.StudioApp
import com.cue.pocketappbuilder.ai.AgentRunCallbacks
import com.cue.pocketappbuilder.ai.ProviderPreset
import com.cue.pocketappbuilder.ai.ProviderPresets
import com.cue.pocketappbuilder.ai.ProviderRuntimeConfig
import com.cue.pocketappbuilder.ai.TokenUsage
import com.cue.pocketappbuilder.buildtools.ApkDistributionHelper
import com.cue.pocketappbuilder.buildtools.BuildIssue
import com.cue.pocketappbuilder.buildtools.BuildResult
import com.cue.pocketappbuilder.buildtools.CheckStageResult
import com.cue.pocketappbuilder.buildtools.ElfInspector
import com.cue.pocketappbuilder.buildtools.ReleaseKeyInfo
import com.cue.pocketappbuilder.buildtools.ToolchainArtifactPin
import com.cue.pocketappbuilder.buildtools.ToolchainPins
import com.cue.pocketappbuilder.core.crash.DiagnosticReport
import com.cue.pocketappbuilder.core.model.FileNode
import com.cue.pocketappbuilder.core.model.PabConfig
import com.cue.pocketappbuilder.core.model.ProjectSummary
import com.cue.pocketappbuilder.core.model.ProjectTemplate
import com.cue.pocketappbuilder.core.settings.StudioMode
import com.cue.pocketappbuilder.core.settings.StudioSettings
import com.cue.pocketappbuilder.core.settings.ThemeMode
import com.cue.pocketappbuilder.core.settings.UiStyle
import com.cue.pocketappbuilder.core.storage.AgentMessageEntity
import com.cue.pocketappbuilder.service.InstallEvent
import com.cue.pocketappbuilder.service.InstallEventBus
import com.cue.pocketappbuilder.service.StudioForegroundService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.combine
import com.cue.pocketappbuilder.core.cloud.CloudTemplate
import com.cue.pocketappbuilder.core.cloud.CloudTemplateCatalog
import com.cue.pocketappbuilder.core.cloud.GitHubCloudBuilder
import com.cue.pocketappbuilder.ui.starter.LiveEvent
import com.cue.pocketappbuilder.ui.starter.LiveStarterState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class StudioTab(val label: String) {
    PROJECTS("Projects"),
    AGENT("Agent"),
    FILES("Files"),
    BUILD("Build"),
    SETTINGS("Settings"),
}

enum class SubScreen {
    NONE,
    TOOLCHAIN,
    LICENSES,
    DEPENDENCIES,
    RELEASE_KEYS,
    LIVE_STARTER,
    CLOUD_TEMPLATES,
}

data class StudioUiState(
    val activeTab: StudioTab = StudioTab.PROJECTS,
    val subScreen: SubScreen = SubScreen.NONE,
    val activeProjectId: String? = null,
    val activePabConfig: PabConfig? = null,
    val activeManifestPermissions: List<String> = emptyList(),
    val fileTree: List<FileNode> = emptyList(),
    val openFilePath: String? = null,
    val openFileContent: String = "",
    val openFileDirty: Boolean = false,
    val jumpToLine: Int? = null,
    val editorError: String? = null,
    val buildRunning: Boolean = false,
    val buildCurrentStep: String = "",
    val buildLiveLogs: List<String> = emptyList(),
    val lastBuildResult: BuildResult? = null,
    val buildIssues: List<BuildIssue> = emptyList(),
    val sdkDownloading: Boolean = false,
    val sdkDownloadStatus: String = "",
    val sdkInstalled: Boolean = false,
    val selfCheckRunning: Boolean = false,
    val selfCheckStages: List<CheckStageResult> = emptyList(),
    val selfCheckReady: Boolean = false,
    val mavenCacheBytes: Long = 0L,
    val releaseKeys: List<ReleaseKeyInfo> = emptyList(),
    val agentRunning: Boolean = false,
    val agentStatus: String = "",
    val agentStreamingText: String = "",
    val agentTokenUsage: TokenUsage = TokenUsage(),
    val fetchedModels: List<String> = emptyList(),
    val modelsLoading: Boolean = false,
    val pendingInstallApkPath: String? = null,
    val installedPackageLaunchable: String? = null,
    val diagnosticDialogReport: DiagnosticReport? = null,
    val thirdPartyLicensesText: String = "",
    val snackbarMessage: String? = null,
)

sealed interface UiOneShotEvent {
    data class LaunchIntent(val intent: Intent) : UiOneShotEvent
    data class CopyText(val label: String, val text: String) : UiOneShotEvent
}

class StudioViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as StudioApp).container
    private val projectRepo = container.projectRepository
    private val settingsStore = container.settingsStore
    private val secretStore = container.secretStore
    private val sdkDownloader = container.sdkDownloader
    private val selfCheck = container.toolchainSelfCheck
    private val buildBackend = container.buildBackend
    private val mavenResolver = container.mavenResolver
    private val signingManager = container.signingManager
    private val crashStore = container.crashReportStore
    private val aiClient = container.openAiCompatClient
    private val agentEngine = container.agentEngine

    private val _uiState = MutableStateFlow(StudioUiState())
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<UiOneShotEvent>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    val settings: StateFlow<StudioSettings> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StudioSettings())

    val projects: StateFlow<List<ProjectSummary>> = projectRepo.observeProjects()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val agentMessages: StateFlow<List<AgentMessageEntity>> = _uiState
        .flatMapLatest { state ->
            val pid = state.activeProjectId
            if (pid == null) flowOf(emptyList()) else container.database.agentMessageDao().observeForProject(pid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var foregroundService: StudioForegroundService? = null
    private var serviceBound = false
    private var fallbackJob: Job? = null

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as? StudioForegroundService.LocalBinder ?: return
            foregroundService = binder.getService()
            serviceBound = true
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            foregroundService = null
            serviceBound = false
        }
    }

    init {
        runCatching {
            val intent = Intent(application, StudioForegroundService::class.java)
            application.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
        }
        viewModelScope.launch {
            refreshToolchainMetrics()
            val interrupted = withContext(Dispatchers.IO) { crashStore.checkInterruptedRunOnStartup() }
            if (interrupted != null) {
                _uiState.update { it.copy(diagnosticDialogReport = interrupted) }
            }
            val licenses = withContext(Dispatchers.IO) {
                runCatching {
                    application.assets.open("THIRD_PARTY.md").bufferedReader().readText()
                }.getOrDefault("Third-party notices unavailable.")
            }
            _uiState.update { it.copy(thirdPartyLicensesText = licenses) }
        }
        viewModelScope.launch {
            InstallEventBus.events.collect { ev ->
                when (ev) {
                    is InstallEvent.ConfirmationNeeded -> _events.tryEmit(UiOneShotEvent.LaunchIntent(ev.intent))
                    is InstallEvent.Completed -> {
                        _uiState.update {
                            it.copy(
                                snackbarMessage = ev.message,
                                installedPackageLaunchable = if (ev.success) ev.packageName else null,
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onCleared() {
        if (serviceBound) {
            runCatching { getApplication<Application>().unbindService(serviceConnection) }
            serviceBound = false
        }
        super.onCleared()
    }

    fun selectTab(tab: StudioTab) {
        _uiState.update { it.copy(activeTab = tab, subScreen = SubScreen.NONE) }
    }

    fun openSubScreen(subScreen: SubScreen) {
        _uiState.update { it.copy(subScreen = subScreen) }
    }

    fun closeSubScreen() {
        _uiState.update { it.copy(subScreen = SubScreen.NONE) }
    }

    // --- Live Starter (handoff task 3) ---

    private val _liveEvents = MutableStateFlow<List<LiveEvent>>(emptyList())
    private val _livePreviewTick = MutableStateFlow(0L)
    val livePreviewTick: StateFlow<Long> = _livePreviewTick.asStateFlow()

    val liveState: StateFlow<LiveStarterState> = combine(_uiState, _liveEvents) { ui, events ->
        val streaming = ui.agentStreamingText
        val all = if (ui.agentRunning && streaming.isNotBlank()) {
            events + LiveEvent(LiveEvent.Kind.REASONING, streaming.takeLast(4000))
        } else events
        val res = ui.lastBuildResult
        LiveStarterState(
            events = all,
            working = ui.agentRunning || ui.buildRunning,
            stageLabel = if (ui.buildRunning) ui.buildCurrentStep else ui.agentStatus,
            progress = null,
            apkReady = !ui.agentRunning && !ui.buildRunning && res?.ok == true &&
                res.apkPath?.let { File(it).exists() } == true,
            styleIsMiuix = ui.activePabConfig?.uiStyle == "miuix",
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LiveStarterState())

    private fun liveAdd(kind: LiveEvent.Kind, text: String) {
        if (text.isBlank()) return
        _liveEvents.update { (it + LiveEvent(kind, text)).takeLast(200) }
    }

    private fun liveBuildFinished(res: BuildResult?) {
        if (res == null) return
        if (res.ok) {
            liveAdd(LiveEvent.Kind.BUILD, "Build OK in ${res.durationMs} ms")
            _livePreviewTick.update { it + 1 }
        } else {
            liveAdd(LiveEvent.Kind.ERROR, res.issues.firstOrNull()?.message ?: "Build failed")
        }
    }

    // --- Cloud (GitHub Actions) sample templates (handoff task 7) ---

    data class CloudBuildState(
        val hasToken: Boolean = false,
        val busy: Boolean = false,
        val repo: String? = null,
        val status: String = "",
        val runUrl: String? = null,
        val apkPath: String? = null,
    )

    private val _cloud = MutableStateFlow(CloudBuildState(hasToken = secretStore.hasSecret(GITHUB_SECRET)))
    val cloudState: StateFlow<CloudBuildState> = _cloud.asStateFlow()

    fun saveGithubToken(token: String) {
        if (token.isBlank()) return
        secretStore.putSecret(GITHUB_SECRET, token.trim())
        _cloud.update { it.copy(hasToken = true, status = "Token saved") }
    }

    fun startCloudTemplate(t: CloudTemplate) {
        val token = secretStore.getSecret(GITHUB_SECRET).orEmpty()
        if (token.isBlank()) { _cloud.update { it.copy(status = "Add a GitHub token first (scopes: repo, workflow)") }; return }
        if (_cloud.value.busy) return
        viewModelScope.launch(Dispatchers.IO) {
            val gh = GitHubCloudBuilder(token)
            _cloud.update { CloudBuildState(hasToken = true, busy = true, status = "Creating repository…") }
            runCatching {
                val repo = gh.createRepo("pocket-${t.id}-${System.currentTimeMillis() % 100_000}")
                _cloud.update { it.copy(repo = repo, status = "Adding build workflow to $repo…") }
                gh.putFile(repo, ".github/workflows/pocket-build.yml", CloudTemplateCatalog.workflowYaml(t), "Add Pocket Build workflow for ${t.title}")
                val deadline = System.currentTimeMillis() + 60 * 60_000L
                var run: GitHubCloudBuilder.RunInfo? = null
                while (System.currentTimeMillis() < deadline) {
                    kotlinx.coroutines.delay(20_000)
                    val r = gh.latestRun(repo) ?: continue
                    run = r
                    _cloud.update { it.copy(runUrl = r.htmlUrl, status = "GitHub build: ${r.status}") }
                    if (r.status == "completed") break
                }
                val done = run ?: error("No GitHub run started")
                if (done.status != "completed") error("Build still running after 60 min, check GitHub")
                if (done.conclusion != "success") error("GitHub build ${done.conclusion}")
                _cloud.update { it.copy(status = "Downloading APK…") }
                val apk = gh.downloadApk(repo, done.id, File(getApplication<Application>().filesDir, "cloud/${repo.substringAfter('/')}.apk"))
                _cloud.update { it.copy(busy = false, apkPath = apk.absolutePath, status = "APK ready (${apk.length() / 1024} KB)") }
            }.onFailure { e ->
                _cloud.update { it.copy(busy = false, status = e.message ?: "Cloud build failed") }
            }
        }
    }

    private companion object {
        const val GITHUB_SECRET = "github_pat"
    }

    fun installCloudApk() {
        _cloud.value.apkPath?.let { installBuiltApk(it) }
    }

    fun showMessage(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    /** First prompt with no open project creates one (Java + XML so the live preview can inflate it), then runs the agent. */
    fun sendLivePrompt(prompt: String) {
        val text = prompt.trim()
        if (text.isEmpty()) return
        liveAdd(LiveEvent.Kind.PLAN, "You: $text")
        if (_uiState.value.activeProjectId != null) {
            sendAgentPrompt(text)
            return
        }
        viewModelScope.launch {
            runCatching {
                val words = text.split(Regex("\\s+")).filter { w -> w.any { it.isLetter() } }.take(3)
                val name = words.joinToString(" ").replaceFirstChar { it.uppercase() }.take(30).ifBlank { "My App" }
                var slug = name.lowercase().filter { it.isLetterOrDigit() }.ifBlank { "app" }
                if (slug.first().isDigit()) slug = "a$slug"
                val pkg = "com.pocket.$slug${System.currentTimeMillis() % 10_000}"
                val created = projectRepo.createProject(
                    name, pkg, ProjectTemplate.EMPTY_JAVA_XML, settings.value.onPhoneJavaLevel, "material_you",
                )
                _uiState.update { it.copy(activeProjectId = created.id) }
                liveAdd(LiveEvent.Kind.PLAN, "Created project '${created.name}' ($pkg)")
                openProject(created.id, switchToFiles = false)
                sendAgentPrompt(text)
            }.onFailure { err ->
                liveAdd(LiveEvent.Kind.ERROR, err.message ?: "Could not create a project")
            }
        }
    }

    fun setLiveStyle(miuix: Boolean) {
        val pid = _uiState.value.activeProjectId ?: return
        viewModelScope.launch {
            runCatching {
                val updated = projectRepo.readPabConfig(pid).copy(uiStyle = if (miuix) "miuix" else "material_you")
                projectRepo.writePabConfig(pid, updated)
                val root = projectRepo.requireProjectRoot(pid)
                com.cue.pocketappbuilder.core.templates.ProjectTemplateFactory
                    .styleResources(updated.appName, updated.packageName, updated.uiStyle)
                    .forEach { (rel, text) -> File(root, rel).apply { parentFile?.mkdirs(); writeText(text) } }
                _uiState.update { it.copy(activePabConfig = updated) }
                liveAdd(LiveEvent.Kind.PLAN, "Style set to ${if (miuix) "MIUIX" else "Material You"}. Theme files updated; rebuild to see it.")
            }.onFailure { err -> liveAdd(LiveEvent.Kind.ERROR, err.message ?: "Could not change style") }
        }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun createProject(
        name: String,
        packageName: String,
        template: ProjectTemplate,
        uiStyle: UiStyle = UiStyle.MATERIAL_YOU,
    ) {
        viewModelScope.launch {
            runCatching {
                val javaLevel = settings.value.onPhoneJavaLevel
                val created = projectRepo.createProject(name, packageName, template, javaLevel, uiStyle.id)
                openProject(created.id, switchToFiles = true)
                _uiState.update { it.copy(snackbarMessage = "Created '${created.name}'") }
            }.onFailure { err ->
                _uiState.update { it.copy(snackbarMessage = err.message ?: "Failed to create project") }
            }
        }
    }

    fun openProject(projectId: String, switchToFiles: Boolean = true) {
        viewModelScope.launch {
            val tree = runCatching { projectRepo.listFileTree(projectId) }.getOrDefault(emptyList())
            val pab = runCatching { projectRepo.readPabConfig(projectId) }.getOrNull()
            val defaultFile = tree.firstOrNull { !it.isDirectory && it.name.startsWith("MainActivity.") }?.relativePath
                ?: tree.firstOrNull { !it.isDirectory && it.name == "activity_main.xml" }?.relativePath
                ?: tree.firstOrNull { !it.isDirectory }?.relativePath

            val root = runCatching { projectRepo.requireProjectRoot(projectId) }.getOrNull()
            val lastBuild = root?.let {
                val f = File(it, ".pab/last-build.json")
                if (f.exists()) runCatching { BuildResult.fromJson(f.readText()) }.getOrNull() else null
            }

            val permissions = readManifestPermissions(projectId)
            _uiState.update {
                it.copy(
                    activeProjectId = projectId,
                    activePabConfig = pab,
                    activeManifestPermissions = permissions,
                    fileTree = tree,
                    lastBuildResult = lastBuild,
                    buildIssues = lastBuild?.issues ?: emptyList(),
                    activeTab = if (switchToFiles) StudioTab.FILES else it.activeTab,
                )
            }
            if (defaultFile != null) {
                openFile(defaultFile)
            }
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            projectRepo.deleteProject(projectId)
            if (_uiState.value.activeProjectId == projectId) {
                _uiState.update {
                    it.copy(
                        activeProjectId = null,
                        activePabConfig = null,
                        fileTree = emptyList(),
                        openFilePath = null,
                        openFileContent = "",
                        openFileDirty = false,
                        lastBuildResult = null,
                        buildIssues = emptyList(),
                    )
                }
            }
            _uiState.update { it.copy(snackbarMessage = "Project deleted") }
        }
    }

    fun openFile(relativePath: String, atLine: Int? = null) {
        val pid = _uiState.value.activeProjectId ?: return
        viewModelScope.launch {
            runCatching {
                projectRepo.readFile(pid, relativePath)
            }.onSuccess { text ->
                _uiState.update {
                    it.copy(
                        openFilePath = relativePath,
                        openFileContent = text,
                        openFileDirty = false,
                        jumpToLine = atLine,
                        editorError = null,
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(editorError = err.message ?: "Unable to read $relativePath") }
            }
        }
    }

    fun openIssueInEditor(issue: BuildIssue) {
        _uiState.update { it.copy(activeTab = StudioTab.FILES, subScreen = SubScreen.NONE) }
        openFile(issue.file, atLine = issue.line)
    }

    fun updateEditorContent(newText: String) {
        _uiState.update { it.copy(openFileContent = newText, openFileDirty = true) }
    }

    fun clearJumpToLine() {
        _uiState.update { it.copy(jumpToLine = null) }
    }

    fun saveCurrentFile() {
        val pid = _uiState.value.activeProjectId ?: return
        val path = _uiState.value.openFilePath ?: return
        val content = _uiState.value.openFileContent
        viewModelScope.launch {
            runCatching {
                projectRepo.writeFile(pid, path, content)
                refreshActiveFileTree(pid)
            }.onSuccess {
                _uiState.update { it.copy(openFileDirty = false, snackbarMessage = "Saved $path") }
            }.onFailure { err ->
                _uiState.update { it.copy(snackbarMessage = err.message ?: "Save failed") }
            }
        }
    }

    fun createFileOrFolder(relativePath: String, isFolder: Boolean) {
        val pid = _uiState.value.activeProjectId ?: return
        viewModelScope.launch {
            runCatching {
                if (isFolder) {
                    projectRepo.createFolder(pid, relativePath)
                } else {
                    projectRepo.writeFile(pid, relativePath, "")
                }
                refreshActiveFileTree(pid)
                if (!isFolder) openFile(relativePath)
            }.onFailure { err ->
                _uiState.update { it.copy(snackbarMessage = err.message ?: "Failed to create entry") }
            }
        }
    }

    fun renameEntry(oldPath: String, newPath: String) {
        val pid = _uiState.value.activeProjectId ?: return
        viewModelScope.launch {
            runCatching {
                projectRepo.renameEntry(pid, oldPath, newPath)
                refreshActiveFileTree(pid)
                if (_uiState.value.openFilePath == oldPath) {
                    openFile(newPath)
                }
            }.onFailure { err ->
                _uiState.update { it.copy(snackbarMessage = err.message ?: "Rename failed") }
            }
        }
    }

    fun deleteEntry(relativePath: String) {
        val pid = _uiState.value.activeProjectId ?: return
        viewModelScope.launch {
            runCatching {
                projectRepo.deleteEntry(pid, relativePath)
                refreshActiveFileTree(pid)
                if (_uiState.value.openFilePath == relativePath) {
                    _uiState.update { it.copy(openFilePath = null, openFileContent = "", openFileDirty = false) }
                }
            }.onFailure { err ->
                _uiState.update { it.copy(snackbarMessage = err.message ?: "Delete failed") }
            }
        }
    }

    fun exportActiveProjectZip() {
        val pid = _uiState.value.activeProjectId ?: return
        viewModelScope.launch {
            runCatching {
                val summary = projectRepo.getProject(pid) ?: error("Project missing")
                val outDir = File(getApplication<Application>().filesDir, "exports").apply { mkdirs() }
                val safeName = summary.name.replace(Regex("[^A-Za-z0-9_-]"), "_")
                val zipFile = projectRepo.exportProjectZip(pid, File(outDir, "${safeName}.zip"))
                val uri = ApkDistributionHelper.shareFileUri(getApplication(), zipFile)
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/zip"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                _events.tryEmit(UiOneShotEvent.LaunchIntent(Intent.createChooser(shareIntent, "Export Project ZIP")))
            }.onFailure { err ->
                _uiState.update { it.copy(snackbarMessage = err.message ?: "ZIP export failed") }
            }
        }
    }

    fun importProjectZip(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val ctx = getApplication<Application>()
                val ins = ctx.contentResolver.openInputStream(uri) ?: error("Cannot open selected ZIP")
                ins.use { stream ->
                    val imported = projectRepo.importProjectZip(stream)
                    openProject(imported.id, switchToFiles = true)
                    _uiState.update { it.copy(snackbarMessage = "Imported '${imported.name}'") }
                }
            }.onFailure { err ->
                _uiState.update { it.copy(snackbarMessage = err.message ?: "Import failed") }
            }
        }
    }

    // --- Toolchain & SDK ---

    fun getToolchainPins(): List<ToolchainArtifactPin> = ToolchainPins.allPins()

    fun getAapt2ElfSummary(): String {
        val aapt2 = selfCheck.getAapt2Executable()
        return ElfInspector.inspectAapt2(aapt2).diagnosticMessage
    }

    fun acceptSdkTermsAndDownload(forceRedownload: Boolean = false) {
        viewModelScope.launch {
            settingsStore.setSdkTermsAccepted(true)
            runForegroundJob("Downloading Android SDK", "Preparing Platform 36...") { updateProgress ->
                _uiState.update { it.copy(sdkDownloading = true, sdkDownloadStatus = "Checking storage...") }
                try {
                    crashStore.markRunStep("sdk_download", "platform_36")
                    sdkDownloader.downloadAndVerifySdk(
                        termsAccepted = true,
                        forceRedownload = forceRedownload,
                    ) { p ->
                        val pct = if (p.totalBytes > 0) ((p.bytesDownloaded * 100) / p.totalBytes).toInt() else null
                        val status = "${p.stage} (${p.bytesDownloaded / (1024 * 1024)} MB)"
                        updateProgress(status, pct)
                        _uiState.update { it.copy(sdkDownloadStatus = status) }
                    }
                    crashStore.clearActiveRun()
                    refreshToolchainMetrics()
                    _uiState.update { it.copy(sdkDownloadStatus = "SDK Platform 36 verified!", snackbarMessage = "SDK installed & verified") }
                } catch (ce: CancellationException) {
                    crashStore.clearActiveRun()
                    _uiState.update { it.copy(sdkDownloadStatus = "Download cancelled (resume supported)") }
                } catch (t: Throwable) {
                    crashStore.clearActiveRun()
                    _uiState.update { it.copy(sdkDownloadStatus = "Failed: ${t.message}", snackbarMessage = t.message) }
                } finally {
                    _uiState.update { it.copy(sdkDownloading = false) }
                }
            }
        }
    }

    fun runToolchainSelfCheck() {
        runForegroundJob("Toolchain 8-Stage Check", "Starting Stage 1...") { updateProgress ->
            _uiState.update { it.copy(selfCheckRunning = true, selfCheckStages = emptyList()) }
            try {
                crashStore.markRunStep("self_check", "running")
                val report = selfCheck.runAllStages { stage ->
                    updateProgress("Stage ${stage.stageNumber}/8: ${stage.title}", (stage.stageNumber * 100) / 8)
                    _uiState.update { it.copy(selfCheckStages = it.selfCheckStages + stage) }
                }
                settingsStore.setToolchainSelfCheckPassed(report.allPassed)
                report.detectedJavaLevel?.let { lvl ->
                    settingsStore.setOnPhoneJavaLevel(lvl)
                }
                crashStore.clearActiveRun()
                _uiState.update {
                    it.copy(
                        selfCheckReady = report.allPassed,
                        snackbarMessage = if (report.allPassed) {
                            "8/8 passed! On-phone Java level: ${report.detectedJavaLevel}"
                        } else {
                            "Self-check failed at stage ${report.stages.lastOrNull()?.stageNumber ?: 1}"
                        },
                    )
                }
            } catch (t: Throwable) {
                crashStore.clearActiveRun()
                _uiState.update { it.copy(snackbarMessage = "Self-check error: ${t.message}") }
            } finally {
                _uiState.update { it.copy(selfCheckRunning = false) }
            }
        }
    }

    // --- Build & Distribution (M3) ---

    fun buildActiveProject(releasePassword: String? = null) {
        val pid = _uiState.value.activeProjectId ?: return
        if (_uiState.value.openFileDirty) {
            saveCurrentFile()
        }
        val variant = settings.value.buildVariant
        runForegroundJob("Building APK ($variant)", "Starting pipeline...") { updateProgress ->
            _uiState.update {
                it.copy(
                    buildRunning = true,
                    buildCurrentStep = "Starting",
                    buildLiveLogs = emptyList(),
                    installedPackageLaunchable = null,
                )
            }
            try {
                val root = projectRepo.requireProjectRoot(pid)
                val res = buildBackend.build(
                    projectRoot = root,
                    variant = variant,
                    releasePassword = releasePassword,
                    onLog = { line ->
                        _uiState.update { st -> st.copy(buildLiveLogs = (st.buildLiveLogs + line).takeLast(300)) }
                    },
                    onStep = { step ->
                        liveAdd(LiveEvent.Kind.BUILD, step)
                        updateProgress(step, null)
                        _uiState.update { st -> st.copy(buildCurrentStep = step) }
                    },
                )
                projectRepo.updateBuildStatus(pid, res.ok, System.currentTimeMillis())
                liveBuildFinished(res)
                _uiState.update {
                    it.copy(
                        lastBuildResult = res,
                        buildIssues = res.issues,
                        snackbarMessage = if (res.ok) "Build succeeded (${res.durationMs} ms)" else "Build failed (${res.issues.size} issue(s))",
                    )
                }
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(snackbarMessage = "Build cancelled cleanly — project intact") }
            } finally {
                _uiState.update { it.copy(buildRunning = false, buildCurrentStep = "") }
            }
        }
    }

    fun cancelRunningTask() {
        foregroundService?.cancelActiveTask()
        fallbackJob?.cancel()
        fallbackJob = null
        _uiState.update { it.copy(buildRunning = false, agentRunning = false, sdkDownloading = false) }
    }

    fun cleanActiveBuild() {
        val pid = _uiState.value.activeProjectId ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val root = projectRepo.requireProjectRoot(pid)
                File(root, ".pab").deleteRecursively()
            }
            _uiState.update {
                it.copy(
                    lastBuildResult = null,
                    buildIssues = emptyList(),
                    buildLiveLogs = emptyList(),
                    snackbarMessage = "Cleaned build cache",
                )
            }
        }
    }

    fun installBuiltApk(apkPathOverride: String? = null) {
        val apkPath = apkPathOverride ?: _uiState.value.lastBuildResult?.apkPath ?: return
        val apkFile = File(apkPath)
        if (!apkFile.exists()) {
            _uiState.update { it.copy(snackbarMessage = "APK file missing — rebuild first") }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                ApkDistributionHelper.installViaPackageInstaller(
                    context = getApplication(),
                    apkFile = apkFile,
                    statusAction = StudioForegroundService.ACTION_INSTALL_RESULT,
                )
            }.onFailure { err ->
                _uiState.update { it.copy(snackbarMessage = "Install error: ${err.message}") }
            }
        }
    }

    fun launchInstalledPackage() {
        val pkg = _uiState.value.installedPackageLaunchable ?: _uiState.value.activePabConfig?.packageName ?: return
        val pm = getApplication<Application>().packageManager
        val intent = pm.getLaunchIntentForPackage(pkg)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            _events.tryEmit(UiOneShotEvent.LaunchIntent(intent))
        } else {
            _uiState.update { it.copy(snackbarMessage = "Launcher activity not found for $pkg") }
        }
    }

    fun exportBuiltApkToDownloads() {
        val apkPath = _uiState.value.lastBuildResult?.apkPath ?: return
        val apkFile = File(apkPath)
        if (!apkFile.exists()) return
        viewModelScope.launch(Dispatchers.IO) {
            val pab = _uiState.value.activePabConfig
            val name = "${pab?.appName?.replace(' ', '_') ?: "app"}-${_uiState.value.lastBuildResult?.variant ?: "debug"}.apk"
            val uri = ApkDistributionHelper.exportApkToDownloads(getApplication(), apkFile, name)
            _uiState.update {
                it.copy(
                    snackbarMessage = if (uri != null) {
                        "Exported to Downloads/PocketAppStudio/Builds/$name"
                    } else {
                        "Export failed"
                    },
                )
            }
        }
    }

    fun shareBuiltApk() {
        val apkPath = _uiState.value.lastBuildResult?.apkPath ?: return
        val apkFile = File(apkPath)
        if (!apkFile.exists()) return
        val uri = ApkDistributionHelper.shareFileUri(getApplication(), apkFile)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.android.package-archive"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        _events.tryEmit(UiOneShotEvent.LaunchIntent(Intent.createChooser(shareIntent, "Share APK")))
    }

    // --- Dependencies & Release Keys (M3/M4) ---

    fun addDependency(coordinate: String) {
        val pid = _uiState.value.activeProjectId ?: return
        viewModelScope.launch {
            runCatching {
                com.cue.pocketappbuilder.deps.UnsupportedDependencyGuard.validateCoordinate(coordinate)
                com.cue.pocketappbuilder.deps.MavenCoordinate.parse(coordinate)
                val pab = projectRepo.readPabConfig(pid)
                if (coordinate !in pab.deps) {
                    val updated = pab.copy(deps = pab.deps + coordinate.trim())
                    projectRepo.writePabConfig(pid, updated)
                    _uiState.update { it.copy(activePabConfig = updated, snackbarMessage = "Added $coordinate") }
                }
            }.onFailure { err ->
                _uiState.update { it.copy(snackbarMessage = err.message ?: "Invalid dependency") }
            }
        }
    }

    fun removeDependency(coordinate: String) {
        val pid = _uiState.value.activeProjectId ?: return
        viewModelScope.launch {
            val pab = projectRepo.readPabConfig(pid)
            val updated = pab.copy(deps = pab.deps.filterNot { it == coordinate })
            projectRepo.writePabConfig(pid, updated)
            _uiState.update { it.copy(activePabConfig = updated, snackbarMessage = "Removed $coordinate") }
        }
    }

    fun clearMavenCache() {
        viewModelScope.launch(Dispatchers.IO) {
            mavenResolver.clearCache()
            refreshToolchainMetrics()
            _uiState.update { it.copy(snackbarMessage = "Cleared Maven & pre-dex cache") }
        }
    }

    fun createReleaseKey(alias: String, cn: String, org: String, password: String) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                signingManager.createReleaseKey(alias, cn, org, password)
            }.onSuccess {
                refreshToolchainMetrics()
                _uiState.update { it.copy(snackbarMessage = "Created PKCS12 release key '${it}'") }
            }.onFailure { err ->
                _uiState.update { it.copy(snackbarMessage = err.message ?: "Key creation failed") }
            }
        }
    }

    fun selectReleaseKeyForProject(alias: String?) {
        val pid = _uiState.value.activeProjectId ?: return
        viewModelScope.launch {
            val pab = projectRepo.readPabConfig(pid)
            val updated = pab.copy(releaseKeyAlias = alias)
            projectRepo.writePabConfig(pid, updated)
            _uiState.update {
                it.copy(
                    activePabConfig = updated,
                    snackbarMessage = if (alias != null) "Selected release key '$alias'" else "Using debug key",
                )
            }
        }
    }

    fun exportReleaseKeyBackup(alias: String) {
        val file = signingManager.getReleaseKeystoreFile(alias)
        if (!file.exists()) return
        val uri = ApkDistributionHelper.shareFileUri(getApplication(), file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/x-pkcs12"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        _events.tryEmit(UiOneShotEvent.LaunchIntent(Intent.createChooser(shareIntent, "Backup Keystore ($alias.p12)")))
    }

    // --- AI Agent & Settings (M5) ---

    fun getProviderKey(preset: ProviderPreset): String =
        secretStore.getSecret(preset.secretKeyName).orEmpty()

    fun saveProviderKey(preset: ProviderPreset, apiKey: String) {
        secretStore.putSecret(preset.secretKeyName, apiKey)
        _uiState.update { it.copy(snackbarMessage = "Saved encrypted key for ${preset.displayName}") }
    }

    fun fetchModelsForActiveProvider() {
        viewModelScope.launch {
            val cfg = buildProviderConfig(settings.value.activeProviderId)
            if (cfg == null || cfg.apiKey.isBlank()) {
                _uiState.update { it.copy(snackbarMessage = "Enter and save an API key first") }
                return@launch
            }
            _uiState.update { it.copy(modelsLoading = true) }
            container.hostAllowlistRegistry.allowAiProviderBaseUrl(cfg.baseUrl)
            runCatching {
                aiClient.fetchModels(cfg)
            }.onSuccess { models ->
                _uiState.update {
                    it.copy(
                        fetchedModels = models,
                        modelsLoading = false,
                        snackbarMessage = "Fetched ${models.size} model(s)",
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        modelsLoading = false,
                        snackbarMessage = err.message ?: "Failed to fetch models",
                    )
                }
            }
        }
    }

    fun sendAgentPrompt(prompt: String) {
        val pid = _uiState.value.activeProjectId
        if (pid == null) {
            _uiState.update { it.copy(snackbarMessage = "Open or create a project first") }
            return
        }
        val st = settings.value
        val primary = buildProviderConfig(st.activeProviderId)
        if (primary == null || primary.apiKey.isBlank() || primary.modelId.isBlank()) {
            _uiState.update { it.copy(snackbarMessage = "Configure provider key & model ID in Settings") }
            return
        }
        val fallback = st.fallbackProviderId.takeIf { it.isNotBlank() && it != st.activeProviderId }
            ?.let { buildProviderConfig(it) }

        container.hostAllowlistRegistry.allowAiProviderBaseUrl(primary.baseUrl)
        fallback?.let { container.hostAllowlistRegistry.allowAiProviderBaseUrl(it.baseUrl) }

        runForegroundJob("AI Coding Agent", "Thinking...") { updateProgress ->
            _uiState.update {
                it.copy(
                    agentRunning = true,
                    agentStatus = "Starting agent...",
                    agentStreamingText = "",
                    pendingInstallApkPath = null,
                )
            }
            try {
                crashStore.markRunStep("agent", "running", primary.preset.displayName)
                val summary = agentEngine.runAgentTurn(
                    projectId = pid,
                    userPrompt = prompt,
                    primaryConfig = primary,
                    fallbackConfig = fallback,
                    autoApplyDiffs = st.autoApplyDiffs,
                    stepCap = st.agentStepCap,
                    contextWindowTokens = st.contextWindowTokens,
                    variant = st.buildVariant,
                    javaLevel = st.onPhoneJavaLevel,
                    callbacks = AgentRunCallbacks(
                        onStatus = { s ->
                            liveAdd(LiveEvent.Kind.PLAN, s)
                            updateProgress(s, null)
                            _uiState.update { it.copy(agentStatus = s) }
                        },
                        onStreamDelta = { delta ->
                            _uiState.update { it.copy(agentStreamingText = it.agentStreamingText + delta) }
                        },
                        onTokenUsage = { usage ->
                            _uiState.update { it.copy(agentTokenUsage = usage) }
                        },
                        onInstallRequested = { apkPath ->
                            _uiState.update { it.copy(pendingInstallApkPath = apkPath) }
                        },
                    ),
                )
                refreshActiveFileTree(pid)
                summary.lastBuildResult?.let { res ->
                    _uiState.update { it.copy(lastBuildResult = res, buildIssues = res.issues) }
                }
                liveBuildFinished(summary.lastBuildResult)
                crashStore.clearActiveRun()
            } catch (ce: CancellationException) {
                crashStore.clearActiveRun()
                _uiState.update { it.copy(agentStatus = "Stopped by user") }
            } catch (t: Throwable) {
                crashStore.clearActiveRun()
                _uiState.update { it.copy(agentStatus = "Error: ${t.message}", snackbarMessage = t.message) }
            } finally {
                liveAdd(LiveEvent.Kind.REASONING, _uiState.value.agentStreamingText.takeLast(2000))
                _uiState.update { it.copy(agentRunning = false, agentStreamingText = "") }
            }
        }
    }

    fun approveDiffCard(msg: AgentMessageEntity) {
        val pid = _uiState.value.activeProjectId ?: return
        viewModelScope.launch {
            agentEngine.applyStoredDiff(pid, msg)
            refreshActiveFileTree(pid)
            if (_uiState.value.openFilePath == msg.pendingDiffPath) {
                openFile(msg.pendingDiffPath!!)
            }
        }
    }

    fun rejectDiffCard(msg: AgentMessageEntity) {
        viewModelScope.launch {
            agentEngine.rejectStoredDiff(msg)
        }
    }

    fun replyToAskUser(answer: String) {
        agentEngine.submitUserAnswer(answer)
    }

    fun clearAgentHistory() {
        val pid = _uiState.value.activeProjectId ?: return
        viewModelScope.launch {
            container.database.agentMessageDao().clearForProject(pid)
        }
    }

    // --- Settings updates ---
    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { settingsStore.setThemeMode(mode) }
    fun setUiStyle(style: UiStyle) = viewModelScope.launch { settingsStore.setUiStyle(style) }
    fun setStudioMode(mode: StudioMode) = viewModelScope.launch { settingsStore.setStudioMode(mode) }
    fun setPlanApprovalMode(enabled: Boolean) = viewModelScope.launch { settingsStore.setPlanApprovalMode(enabled) }
    fun setCacheLimitMb(mb: Int) = viewModelScope.launch { settingsStore.setCacheLimitMb(mb) }
    fun setSoraEditor(enabled: Boolean) = viewModelScope.launch { settingsStore.setSoraEditor(enabled) }

    /** Clones a Git repo with JGit and imports it like a ZIP (handoff task 6). Token: the saved GitHub token, for github.com URLs. */
    fun cloneFromGit(url: String, branch: String) {
        if (url.isBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(snackbarMessage = "Cloning…") }
            runCatching {
                val ctx = getApplication<Application>()
                val token = if (url.contains("github.com")) secretStore.getSecret(GITHUB_SECRET) else null
                val zip = withContext(Dispatchers.IO) {
                    val tmp = File(ctx.cacheDir, "git-clone-${System.currentTimeMillis()}")
                    try {
                        com.cue.pocketappbuilder.core.git.JGitRemote.clone(url.trim(), tmp, token, branch.trim().ifBlank { null })
                        com.cue.pocketappbuilder.core.git.JGitRemote.zipWorkingTree(tmp, File(ctx.cacheDir, "${tmp.name}.zip"))
                    } finally {
                        tmp.deleteRecursively()
                    }
                }
                try {
                    val name = url.trimEnd('/').substringAfterLast('/').removeSuffix(".git").ifBlank { "Cloned App" }
                    val imported = zip.inputStream().use { projectRepo.importProjectZip(it, name) }
                    openProject(imported.id, switchToFiles = true)
                    _uiState.update { it.copy(snackbarMessage = "Cloned '${imported.name}'") }
                } finally {
                    zip.delete()
                }
            }.onFailure { err -> _uiState.update { it.copy(snackbarMessage = "Clone failed: ${err.message}") } }
        }
    }

    fun setUiTesterEnabled(enabled: Boolean) = viewModelScope.launch { settingsStore.setUiTesterEnabled(enabled) }
    fun setDebugCrashForwarder(enabled: Boolean) = viewModelScope.launch { settingsStore.setDebugCrashForwarderEnabled(enabled) }
    fun setAutoApplyDiffs(enabled: Boolean) = viewModelScope.launch { settingsStore.setAutoApplyDiffs(enabled) }
    fun setAgentStepCap(cap: Int) = viewModelScope.launch { settingsStore.setAgentStepCap(cap) }
    fun setBuildVariant(variant: String) = viewModelScope.launch { settingsStore.setBuildVariant(variant) }
    fun setContextWindowTokens(tokens: Int) = viewModelScope.launch { settingsStore.setContextWindowTokens(tokens) }
    fun setActiveProvider(id: String) = viewModelScope.launch { settingsStore.setActiveProvider(id) }
    fun setFallbackProvider(id: String) = viewModelScope.launch { settingsStore.setFallbackProvider(id) }
    fun setCustomBaseUrl(url: String) = viewModelScope.launch { settingsStore.setCustomBaseUrl(url) }
    fun setProviderModel(providerId: String, model: String) = viewModelScope.launch { settingsStore.setProviderModel(providerId, model) }

    // --- Diagnostic Report & M7 Icon Generator ---
    fun showDiagnosticReportSnapshot() {
        viewModelScope.launch(Dispatchers.IO) {
            val report = crashStore.readLastReport() ?: crashStore.buildDiagnosticSnapshot()
            _uiState.update { it.copy(diagnosticDialogReport = report) }
        }
    }

    fun dismissDiagnosticDialog() {
        _uiState.update { it.copy(diagnosticDialogReport = null) }
    }

    fun deleteDiagnosticReport() {
        crashStore.deleteLastReport()
        _uiState.update { it.copy(diagnosticDialogReport = null, snackbarMessage = "Diagnostic report deleted") }
    }

    fun copyDiagnosticReport(report: DiagnosticReport) {
        _events.tryEmit(UiOneShotEvent.CopyText("Pocket App Studio Diagnostic Report", report.content))
        _uiState.update { it.copy(snackbarMessage = "Report copied to clipboard") }
    }

    fun generateProjectIcon(bgHex: String, ringHex: String, glyphType: String) {
        val pid = _uiState.value.activeProjectId ?: return
        val glyphPath = when (glyphType) {
            "star" -> "M54,28L61,45L79,45L64,56L70,74L54,63L38,74L44,56L29,45L47,45Z"
            "bolt" -> "M58,26L34,58L52,58L48,82L74,48L56,48Z"
            else -> "M43,42L31,54L43,66L46,63L37,54L46,45ZM65,42L62,45L71,54L62,63L65,66L77,54ZM56,39L49,69L53,69L60,39Z"
        }
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <vector xmlns:android="http://schemas.android.com/apk/res/android"
                android:width="108dp"
                android:height="108dp"
                android:viewportWidth="108"
                android:viewportHeight="108">
                <path android:fillColor="$bgHex" android:pathData="M0,0h108v108h-108z" />
                <path android:fillColor="$ringHex" android:pathData="M54,16A38,38 0 1,0 54,92A38,38 0 1,0 54,16Z" />
                <path android:fillColor="$bgHex" android:pathData="M54,24A30,30 0 1,0 54,84A30,30 0 1,0 54,24Z" />
                <path android:fillColor="#FFFFFF" android:pathData="$glyphPath" />
            </vector>
        """.trimIndent()
        viewModelScope.launch {
            projectRepo.writeFile(pid, "app/src/main/res/drawable/ic_launcher.xml", xml)
            refreshActiveFileTree(pid)
            _uiState.update { it.copy(snackbarMessage = "Updated app icon drawable") }
        }
    }

    private fun buildProviderConfig(providerId: String): ProviderRuntimeConfig? {
        val preset = ProviderPresets.byId(providerId)
        val st = settings.value
        val baseUrl = if (preset.id == "custom") st.customBaseUrl else preset.defaultBaseUrl
        val key = secretStore.getSecret(preset.secretKeyName).orEmpty()
        val model = st.selectedModelByProvider[preset.id].orEmpty()
        if (baseUrl.isBlank()) return null
        return ProviderRuntimeConfig(preset = preset, baseUrl = baseUrl, apiKey = key, modelId = model)
    }

    fun updateProjectManifest(newAppLabel: String, selectedPermissions: Set<String>) {
        val pid = _uiState.value.activeProjectId ?: return
        viewModelScope.launch {
            runCatching {
                val cleanLabel = newAppLabel.trim().ifEmpty { "My App" }
                val pab = projectRepo.readPabConfig(pid)
                projectRepo.writePabConfig(pid, pab.copy(appName = cleanLabel))

                val stringsPath = "app/src/main/res/values/strings.xml"
                val curStrings = runCatching { projectRepo.readFile(pid, stringsPath) }.getOrNull()
                if (curStrings != null) {
                    val escaped = cleanLabel.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                    val updatedStrings = curStrings.replace(
                        Regex("<string name=\"app_name\">.*?</string>", RegexOption.DOT_MATCHES_ALL),
                        "<string name=\"app_name\">$escaped</string>",
                    )
                    projectRepo.writeFile(pid, stringsPath, updatedStrings)
                }

                val manifestPath = "app/src/main/AndroidManifest.xml"
                val curManifest = projectRepo.readFile(pid, manifestPath)
                val withoutOldPerms = curManifest.replace(
                    Regex("\\s*<uses-permission[^>]*/>\\s*\n?"),
                    "\n",
                )
                val permLines = selectedPermissions.sorted().joinToString("\n") {
                    "    <uses-permission android:name=\"$it\" />"
                }
                val updatedManifest = if (permLines.isNotBlank()) {
                    withoutOldPerms.replaceFirst(
                        "<application",
                        "$permLines\n\n    <application",
                    )
                } else {
                    withoutOldPerms
                }
                projectRepo.writeFile(pid, manifestPath, updatedManifest)
                refreshActiveFileTree(pid)
                _uiState.update { it.copy(snackbarMessage = "Updated manifest & app label") }
            }.onFailure { err ->
                _uiState.update { it.copy(snackbarMessage = err.message ?: "Manifest update failed") }
            }
        }
    }

    private suspend fun readManifestPermissions(projectId: String): List<String> {
        val raw = runCatching { projectRepo.readFile(projectId, "app/src/main/AndroidManifest.xml") }.getOrNull()
            ?: return emptyList()
        return Regex("<uses-permission\\s+[^>]*android:name=\"([^\"]+)\"")
            .findAll(raw)
            .map { it.groupValues[1] }
            .distinct()
            .sorted()
            .toList()
    }

    private suspend fun refreshActiveFileTree(projectId: String) {
        val tree = runCatching { projectRepo.listFileTree(projectId) }.getOrDefault(emptyList())
        val pab = runCatching { projectRepo.readPabConfig(projectId) }.getOrNull()
        val perms = readManifestPermissions(projectId)
        _uiState.update { it.copy(fileTree = tree, activePabConfig = pab, activeManifestPermissions = perms) }
    }

    private suspend fun refreshToolchainMetrics() {
        val sdkOk = withContext(Dispatchers.IO) { sdkDownloader.isAndroidJarValid() }
        val cacheBytes = withContext(Dispatchers.IO) { mavenResolver.getCacheSizeBytes() }
        val keys = withContext(Dispatchers.IO) { signingManager.listReleaseKeys() }
        val st = settingsStore.current()
        _uiState.update {
            it.copy(
                sdkInstalled = sdkOk,
                selfCheckReady = st.toolchainSelfCheckPassed && sdkOk,
                mavenCacheBytes = cacheBytes,
                releaseKeys = keys,
            )
        }
    }

    private fun runForegroundJob(
        title: String,
        detail: String,
        block: suspend (updateProgress: (String, Int?) -> Unit) -> Unit,
    ) {
        val svc = foregroundService
        if (svc != null) {
            runCatching {
                ContextCompat.startForegroundService(
                    getApplication(),
                    Intent(getApplication(), StudioForegroundService::class.java),
                )
            }
            svc.launchTask(title, detail, block)
        } else {
            fallbackJob?.cancel()
            fallbackJob = viewModelScope.launch {
                block { _, _ -> }
            }
        }
    }
}
