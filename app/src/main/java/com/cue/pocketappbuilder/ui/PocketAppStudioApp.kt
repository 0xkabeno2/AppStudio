package com.cue.pocketappbuilder.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import android.content.Intent
import android.speech.RecognizerIntent
import com.cue.pocketappbuilder.ui.screens.CloudTemplatesScreen
import com.cue.pocketappbuilder.ui.starter.LivePreviewPane
import com.cue.pocketappbuilder.ui.starter.LiveStarterScreen
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cue.pocketappbuilder.core.settings.UiStyle
import com.cue.pocketappbuilder.ui.screens.AgentScreen
import com.cue.pocketappbuilder.ui.screens.BuildScreen
import com.cue.pocketappbuilder.ui.screens.DependenciesScreen
import com.cue.pocketappbuilder.ui.screens.FilesScreen
import com.cue.pocketappbuilder.ui.screens.LicensesScreen
import com.cue.pocketappbuilder.ui.screens.ProjectsScreen
import com.cue.pocketappbuilder.ui.screens.ReleaseKeysScreen
import com.cue.pocketappbuilder.ui.screens.SettingsScreen
import com.cue.pocketappbuilder.ui.screens.ToolchainScreen
import com.cue.pocketappbuilder.ui.theme.CodeFontFamily
import com.cue.pocketappbuilder.ui.theme.PocketAppStudioTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun PocketAppStudioApp(
    viewModel: StudioViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val agentMessages by viewModel.agentMessages.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) viewModel.sendLivePrompt(spoken)
    }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    val zipPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.importProjectZip(uri)
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { ev ->
            when (ev) {
                is UiOneShotEvent.LaunchIntent -> {
                    runCatching { context.startActivity(ev.intent) }
                }
                is UiOneShotEvent.CopyText -> {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText(ev.label, ev.text))
                }
            }
        }
    }

    BackHandler(enabled = uiState.subScreen != SubScreen.NONE || uiState.activeTab != StudioTab.HOME) {
        if (uiState.subScreen != SubScreen.NONE) viewModel.closeSubScreen() else viewModel.navigate(StudioTab.HOME)
    }

    PocketAppStudioTheme(
        themeMode = settings.themeMode,
        uiStyle = settings.uiStyle,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            val drawerState = androidx.compose.material3.rememberDrawerState(androidx.compose.material3.DrawerValue.Closed)
            val drawerScope = androidx.compose.runtime.rememberCoroutineScope()
            val closeDrawer: () -> Unit = { drawerScope.launch { drawerState.close() } }
            val openDrawer: () -> Unit = { drawerScope.launch { drawerState.open() } }
            val newApp by viewModel.newApp.collectAsStateWithLifecycle()
            val kinds by viewModel.projectKinds.collectAsStateWithLifecycle()
            val preview by viewModel.previewState.collectAsStateWithLifecycle()
            val projectTab by viewModel.projectTab.collectAsStateWithLifecycle()
            val isWebsite by viewModel.activeIsWebsite.collectAsStateWithLifecycle()
            val cloud by viewModel.cloudState.collectAsStateWithLifecycle()
            val learnMode by viewModel.learnMode.collectAsStateWithLifecycle()
            val tools by viewModel.toolsState.collectAsStateWithLifecycle()
            var showCloneDialog by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
            var showNewChooser by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
            var showByHand by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
            var byHandTemplate by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<com.cue.pocketappbuilder.core.model.ProjectTemplate?>(null) }
            var showAdvanced by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
            var showMore by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
            var moreChoice by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("") }
            var dashboardMode by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
            val uploadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { viewModel.attachFiles(it) }
            val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { viewModel.attachCameraPhoto(it) }
            val openUrl: (String) -> Unit = { url ->
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            val startVoice: () -> Unit = {
                runCatching {
                    voiceLauncher.launch(
                        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Describe your app"),
                    )
                }.onFailure { viewModel.showMessage("No speech recognizer on this phone") }
            }
            val usageLine = "This session: ${uiState.agentTokenUsage.promptTokens + uiState.agentTokenUsage.completionTokens} tokens · " +
                "model ${settings.selectedModelByProvider[settings.activeProviderId].orEmpty().ifBlank { "not set" }}"
            val storageLine = "Maven cache ${uiState.mavenCacheBytes / (1024 * 1024)} MB (limit ${settings.cacheLimitMb} MB)"
            val onDash: (com.cue.pocketappbuilder.ui.shell.DashItem) -> Unit = { item ->
                closeDrawer()
                when (item) {
                    com.cue.pocketappbuilder.ui.shell.DashItem.KEYS -> viewModel.navigate(StudioTab.SETTINGS)
                    com.cue.pocketappbuilder.ui.shell.DashItem.PROJECTS -> viewModel.navigate(StudioTab.HOME)
                    com.cue.pocketappbuilder.ui.shell.DashItem.USAGE, com.cue.pocketappbuilder.ui.shell.DashItem.LIMITS -> viewModel.showMessage(usageLine)
                    com.cue.pocketappbuilder.ui.shell.DashItem.STORAGE -> viewModel.showMessage(storageLine)
                    com.cue.pocketappbuilder.ui.shell.DashItem.BUILD_LOGS -> viewModel.openSubScreen(SubScreen.BUILD_TOOLS)
                    com.cue.pocketappbuilder.ui.shell.DashItem.CRASH_LOGS -> viewModel.showDiagnosticReportSnapshot()
                    com.cue.pocketappbuilder.ui.shell.DashItem.TOOLCHAIN -> viewModel.openSubScreen(SubScreen.TOOLCHAIN)
                    com.cue.pocketappbuilder.ui.shell.DashItem.CHANGELOG -> openUrl("https://github.com/0xkabeno2/AppStudio/releases")
                }
            }
            val onPlus: (String) -> Unit = { id ->
                when (id) {
                    "github" -> showCloneDialog = true
                    "zip" -> zipPickerLauncher.launch(arrayOf("application/zip", "*/*"))
                    "upload" -> uploadLauncher.launch("*/*")
                    "camera" -> runCatching { cameraLauncher.launch(null) }.onFailure { viewModel.showMessage("No camera app found") }
                    "hand" -> { byHandTemplate = null; showByHand = true }
                    "templates" -> viewModel.navigate(StudioTab.GALLERY)
                }
            }
            if (showCloneDialog) {
                com.cue.pocketappbuilder.ui.components.CloneGitDialog(
                    onDismiss = { showCloneDialog = false },
                    onClone = { url, branch -> showCloneDialog = false; viewModel.cloneFromGit(url, branch) },
                )
            }
            if (showNewChooser) {
                com.cue.pocketappbuilder.ui.shell.NewAppChooser(
                    onAndroid = { showNewChooser = false; viewModel.setNewAppWebsite(false); viewModel.navigate(StudioTab.START) },
                    onWebsite = { showNewChooser = false; viewModel.setNewAppWebsite(true); viewModel.navigate(StudioTab.START) },
                    onDismiss = { showNewChooser = false },
                )
            }
            if (showByHand) {
                com.cue.pocketappbuilder.ui.screens.NewProjectDialog(
                    initialUiStyle = if (newApp.miuix) UiStyle.MIUIX else UiStyle.MATERIAL_YOU,
                    initialTemplate = byHandTemplate,
                    onDismiss = { showByHand = false },
                    onConfirm = { n, p, t, style -> showByHand = false; viewModel.createProject(n, p, t, style) },
                )
            }
            if (showAdvanced) {
                com.cue.pocketappbuilder.ui.shell.AdvancedSettingsSheet(
                    models = uiState.fetchedModels,
                    model = settings.selectedModelByProvider[settings.activeProviderId].orEmpty(),
                    framework = newApp.framework,
                    miuix = newApp.miuix,
                    instructions = newApp.instructions,
                    usageLine = usageLine,
                    onModel = { viewModel.setProviderModel(settings.activeProviderId, it) },
                    onFramework = { viewModel.setNewAppFramework(it) },
                    onStyle = { viewModel.setNewAppMiuix(it) },
                    onInstructions = { viewModel.setCustomInstructions(it) },
                    onFetchModels = { viewModel.fetchModelsForActiveProvider() },
                    onDismiss = { showAdvanced = false },
                    learnMode = learnMode,
                    onLearnMode = { viewModel.setLearnMode(it) },
                )
            }
            if (showMore) {
                com.cue.pocketappbuilder.ui.shell.ProjectMoreSheet(
                    onRemix = { showMore = false; viewModel.remixProject() },
                    onSharing = { showMore = false; moreChoice = "sharing" },
                    onPublish = { showMore = false; moreChoice = "publish" },
                    onSettings = { showMore = false; moreChoice = "settings" },
                    onDismiss = { showMore = false },
                )
            }
            when (moreChoice) {
                "sharing" -> com.cue.pocketappbuilder.ui.shell.ChoiceSheet(
                    "Sharing",
                    listOf(
                        "Share APK" to { moreChoice = ""; viewModel.shareBuiltApk() },
                        "Save APK to Downloads" to { moreChoice = ""; viewModel.exportBuiltApkToDownloads() },
                        "Export source as ZIP" to { moreChoice = ""; viewModel.exportActiveProjectZip() },
                    ),
                    onDismiss = { moreChoice = "" },
                )
                "publish" -> com.cue.pocketappbuilder.ui.shell.ChoiceSheet(
                    "Publish",
                    if (isWebsite) listOf(
                        "Publish website" to { moreChoice = ""; viewModel.websitePublish() },
                        "Get latest from the live site" to { moreChoice = ""; viewModel.websitePull() },
                        "Undo last publish or pull" to { moreChoice = ""; viewModel.websiteUndo() },
                        "Turn into Android app (build + install)" to { moreChoice = ""; viewModel.runOnDevice() },
                    ) else listOf(
                        "Signed APK / AAB" to { moreChoice = ""; viewModel.openSubScreen(SubScreen.BUILD_TOOLS) },
                        "Push to GitHub" to { moreChoice = ""; viewModel.openSubScreen(SubScreen.BUILD_TOOLS) },
                    ),
                    onDismiss = { moreChoice = "" },
                )
                "settings" -> com.cue.pocketappbuilder.ui.shell.ChoiceSheet(
                    "App settings",
                    listOf(
                        "Name, icon, permissions & build" to { moreChoice = ""; viewModel.openSubScreen(SubScreen.BUILD_TOOLS) },
                        "Dependencies" to { moreChoice = ""; viewModel.openSubScreen(SubScreen.DEPENDENCIES) },
                        "Signing keys" to { moreChoice = ""; viewModel.openSubScreen(SubScreen.RELEASE_KEYS) },
                        (if (uiState.activePabConfig?.uiStyle == "miuix") "Switch look to Material 3" else "Switch look to MIUIX") to {
                            moreChoice = ""; viewModel.setLiveStyle(uiState.activePabConfig?.uiStyle != "miuix")
                        },
                    ),
                    onDismiss = { moreChoice = "" },
                )
            }
            androidx.compose.material3.ModalNavigationDrawer(
                drawerState = drawerState,
                gesturesEnabled = uiState.subScreen == SubScreen.NONE && uiState.activeTab != StudioTab.PROJECT,
                drawerContent = {
                    com.cue.pocketappbuilder.ui.shell.AppDrawer(
                        current = uiState.activeTab,
                        dashboardMode = dashboardMode,
                        toolchainReady = uiState.selfCheckReady,
                        githubConnected = cloud.hasToken,
                        onNavigate = { tab ->
                            closeDrawer()
                            if (tab == StudioTab.DASHBOARD) dashboardMode = true
                            if (tab == StudioTab.START) viewModel.setNewAppWebsite(false)
                            viewModel.navigate(tab)
                        },
                        onNewApp = { closeDrawer(); showNewChooser = true },
                        onDocs = { closeDrawer(); openUrl("https://github.com/0xkabeno2/AppStudio#readme") },
                        onTools = { closeDrawer(); viewModel.openSubScreen(SubScreen.TOOLS) },
                        onDash = onDash,
                        onExitDashboard = { dashboardMode = false },
                        onBell = { closeDrawer(); viewModel.showMessage("No new notifications") },
                        onSearch = { closeDrawer(); viewModel.navigate(StudioTab.HOME) },
                        onKeys = { closeDrawer(); viewModel.navigate(StudioTab.SETTINGS) },
                        onClose = closeDrawer,
                    )
                },
            ) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                contentWindowInsets = WindowInsets.safeDrawing,
            ) { innerPadding ->
                Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                        when (uiState.subScreen) {
                            SubScreen.TOOLCHAIN -> {
                                ToolchainScreen(
                                    pins = viewModel.getToolchainPins(),
                                    elfSummary = viewModel.getAapt2ElfSummary(),
                                    sdkInstalled = uiState.sdkInstalled,
                                    sdkDownloading = uiState.sdkDownloading,
                                    sdkDownloadStatus = uiState.sdkDownloadStatus,
                                    selfCheckRunning = uiState.selfCheckRunning,
                                    selfCheckStages = uiState.selfCheckStages,
                                    selfCheckReady = uiState.selfCheckReady,
                                    javaLevel = settings.onPhoneJavaLevel,
                                    onDownloadSdk = { viewModel.acceptSdkTermsAndDownload(it) },
                                    onRunSelfCheck = { viewModel.runToolchainSelfCheck() },
                                    onBack = { viewModel.closeSubScreen() },
                                )
                            }
                            SubScreen.DEPENDENCIES -> {
                                DependenciesScreen(
                                    pabConfig = uiState.activePabConfig,
                                    onAddDependency = { viewModel.addDependency(it) },
                                    onRemoveDependency = { viewModel.removeDependency(it) },
                                    onBack = { viewModel.closeSubScreen() },
                                )
                            }
                            SubScreen.RELEASE_KEYS -> {
                                ReleaseKeysScreen(
                                    keys = uiState.releaseKeys,
                                    activeProjectKeyAlias = uiState.activePabConfig?.releaseKeyAlias,
                                    onCreateKey = { a, c, o, p -> viewModel.createReleaseKey(a, c, o, p) },
                                    onSelectForProject = { viewModel.selectReleaseKeyForProject(it) },
                                    onExportKeyBackup = { viewModel.exportReleaseKeyBackup(it) },
                                    onBack = { viewModel.closeSubScreen() },
                                )
                            }
                            SubScreen.BUILD_TOOLS -> {
                                Column(Modifier.fillMaxSize()) {
                                    com.cue.pocketappbuilder.ui.components.StudioSubScreenHeader(title = "Build & publish", onBack = { viewModel.closeSubScreen() })
                                    BuildScreen(
                                        activeProjectId = uiState.activeProjectId,
                                        pabConfig = uiState.activePabConfig,
                                        manifestPermissions = uiState.activeManifestPermissions,
                                        variant = settings.buildVariant,
                                        javaLevel = settings.onPhoneJavaLevel,
                                        buildRunning = uiState.buildRunning,
                                        currentStep = uiState.buildCurrentStep,
                                        liveLogs = uiState.buildLiveLogs,
                                        lastBuildResult = uiState.lastBuildResult,
                                        issues = uiState.buildIssues,
                                        installedPackageLaunchable = uiState.installedPackageLaunchable,
                                        onSetVariant = { viewModel.setBuildVariant(it) },
                                        onBuildClick = { viewModel.buildActiveProject(it) },
                                        onCancelClick = { viewModel.cancelRunningTask() },
                                        onCleanClick = { viewModel.cleanActiveBuild() },
                                        onInstallClick = { viewModel.installBuiltApk() },
                                        onLaunchInstalledClick = { viewModel.launchInstalledPackage() },
                                        onExportClick = { viewModel.exportBuiltApkToDownloads() },
                                        onShareClick = { viewModel.shareBuiltApk() },
                                        onIssueClick = { viewModel.openIssueInEditor(it) },
                                        onOpenDependencies = { viewModel.openSubScreen(SubScreen.DEPENDENCIES) },
                                        onUpdateManifest = { lbl, perms -> viewModel.updateProjectManifest(lbl, perms) },
                                    )
                                }
                            }
                            SubScreen.LIVE_STARTER -> {
                                val live by viewModel.liveState.collectAsStateWithLifecycle()
                                val tick by viewModel.livePreviewTick.collectAsStateWithLifecycle()
                                LiveStarterScreen(
                                    state = live,
                                    onSend = { viewModel.sendLivePrompt(it) },
                                    onVoice = startVoice,
                                    onInstall = { viewModel.installBuiltApk() },
                                    onStyleChange = { viewModel.setLiveStyle(it) },
                                    preview = {
                                        LivePreviewPane(
                                            apkPath = uiState.lastBuildResult?.takeIf { it.ok }?.apkPath,
                                            packageName = uiState.activePabConfig?.packageName,
                                            tick = tick,
                                        )
                                    },
                                )
                            }
                            SubScreen.CLOUD_TEMPLATES -> {
                                CloudTemplatesScreen(
                                    state = cloud,
                                    templates = com.cue.pocketappbuilder.core.cloud.CloudTemplateCatalog.all,
                                    onSaveToken = { viewModel.saveGithubToken(it) },
                                    onBuild = { viewModel.startCloudTemplate(it) },
                                    onInstall = { viewModel.installCloudApk() },
                                    onBack = { viewModel.closeSubScreen() },
                                )
                            }
                            SubScreen.TOOLS -> com.cue.pocketappbuilder.ui.shell.ToolsScreen(
                                pbAvailable = com.cue.pocketappbuilder.service.PocketBaseRunner.available(context),
                                pbStatus = tools.pbStatus,
                                results = tools.results,
                                searching = tools.searching,
                                onBack = { viewModel.closeSubScreen() },
                                onSearch = { gh, q -> viewModel.searchLibraries(gh, q) },
                                onAddLibrary = { c ->
                                    if (uiState.activeProjectId == null) viewModel.showMessage("Open an app first, then add $c") else viewModel.addDependency(c)
                                },
                                onClone = { url -> viewModel.closeSubScreen(); viewModel.cloneFromGit(url, "") },
                                onStartPb = { viewModel.pocketBase(true) },
                                onStopPb = { viewModel.pocketBase(false) },
                                onOpenPb = { openUrl(com.cue.pocketappbuilder.service.PocketBaseRunner.ADMIN_URL) },
                            )
                            SubScreen.LICENSES -> {
                                LicensesScreen(
                                    licensesMarkdown = uiState.thirdPartyLicensesText,
                                    onBack = { viewModel.closeSubScreen() },
                                )
                            }
                            SubScreen.NONE -> {
                                when (uiState.activeTab) {
                                    StudioTab.HOME -> com.cue.pocketappbuilder.ui.shell.MyAppsScreen(
                                        projects = projects,
                                        websites = kinds.first,
                                        toolchainReady = uiState.selfCheckReady,
                                        onMenu = openDrawer,
                                        onOpen = { viewModel.openProject(it, switchToFiles = false) },
                                        onDelete = { viewModel.deleteProject(it) },
                                        onNew = { byHandTemplate = null; showByHand = true },
                                        onFixToolchain = { viewModel.openSubScreen(SubScreen.TOOLCHAIN) },
                                        onUseTemplate = { byHandTemplate = it; showByHand = true },
                                    )
                                    StudioTab.START -> com.cue.pocketappbuilder.ui.shell.StartScreen(
                                        website = newApp.website,
                                        planMode = settings.planApprovalMode,
                                        framework = newApp.framework,
                                        miuix = newApp.miuix,
                                        attachmentName = newApp.attachmentName,
                                        busy = uiState.agentRunning,
                                        onPlanMode = { viewModel.setPlanApprovalMode(it) },
                                        onSend = { viewModel.sendLivePrompt(it) },
                                        onVoice = startVoice,
                                        onPlus = onPlus,
                                        onClearAttachment = { viewModel.clearAttachment() },
                                        onMenu = openDrawer,
                                        onGear = { showAdvanced = true },
                                        onToggleWebsite = { viewModel.setNewAppWebsite(!newApp.website) },
                                    )
                                    StudioTab.HISTORY -> com.cue.pocketappbuilder.ui.shell.HistoryScreen(
                                        projects = projects,
                                        chatIds = kinds.second,
                                        onMenu = openDrawer,
                                        onOpen = { viewModel.openProject(it, switchToFiles = false) },
                                    )
                                    StudioTab.GALLERY -> com.cue.pocketappbuilder.ui.shell.GalleryScreen(
                                        items = com.cue.pocketappbuilder.core.model.ProjectTemplate.entries.map {
                                            com.cue.pocketappbuilder.ui.shell.GalleryItem(it.id, it.title, it.subtitle, cloud = false)
                                        } + com.cue.pocketappbuilder.core.cloud.CloudTemplateCatalog.all.map {
                                            com.cue.pocketappbuilder.ui.shell.GalleryItem("cloud_" + it.id, it.title, it.subtitle, cloud = true)
                                        },
                                        onMenu = openDrawer,
                                        onUse = { g ->
                                            if (g.cloud) {
                                                viewModel.openSubScreen(SubScreen.CLOUD_TEMPLATES)
                                            } else {
                                                byHandTemplate = com.cue.pocketappbuilder.core.model.ProjectTemplate.entries.firstOrNull { it.id == g.id }
                                                showByHand = true
                                            }
                                        },
                                    )
                                    StudioTab.LEARN -> com.cue.pocketappbuilder.ui.shell.LearnScreen(
                                        onMenu = openDrawer,
                                        onTry = { viewModel.tryLesson(it) },
                                    )
                                    StudioTab.DASHBOARD -> com.cue.pocketappbuilder.ui.shell.DashboardScreen(
                                        usageLine = usageLine,
                                        storageLine = storageLine,
                                        onMenu = { dashboardMode = true; openDrawer() },
                                        onItem = onDash,
                                        onImport = { zipPickerLauncher.launch(arrayOf("application/zip", "*/*")) },
                                        onNew = { showNewChooser = true },
                                        onDocs = { openUrl("https://github.com/0xkabeno2/AppStudio#readme") },
                                    )
                                    StudioTab.SETTINGS -> Column(Modifier.fillMaxSize()) {
                                        com.cue.pocketappbuilder.ui.components.StudioSubScreenHeader(title = "Settings", onBack = { viewModel.navigate(StudioTab.HOME) })
                                        SettingsScreen(
                                            settings = settings,
                                            mavenCacheBytes = uiState.mavenCacheBytes,
                                            getProviderKey = { viewModel.getProviderKey(it) },
                                            onSaveProviderKey = { p, k -> viewModel.saveProviderKey(p, k) },
                                            onSetThemeMode = { viewModel.setThemeMode(it) },
                                            onSetUiStyle = { viewModel.setUiStyle(it) },
                                            onSetStudioMode = { viewModel.setStudioMode(it) },
                                            onSetPlanApprovalMode = { viewModel.setPlanApprovalMode(it) },
                                            onSetCacheLimitMb = { viewModel.setCacheLimitMb(it) },
                                            onSetUiTesterEnabled = { viewModel.setUiTesterEnabled(it) },
                                            onSetSoraEditor = { viewModel.setSoraEditor(it) },
                                            onSetDebugCrashForwarder = { viewModel.setDebugCrashForwarder(it) },
                                            onSetAutoApply = { viewModel.setAutoApplyDiffs(it) },
                                            onSetStepCap = { viewModel.setAgentStepCap(it) },
                                            onSetContextTokens = { viewModel.setContextWindowTokens(it) },
                                            onSetActiveProvider = { viewModel.setActiveProvider(it) },
                                            onSetFallbackProvider = { viewModel.setFallbackProvider(it) },
                                            onSetCustomBaseUrl = { viewModel.setCustomBaseUrl(it) },
                                            onSetProviderModel = { p, m -> viewModel.setProviderModel(p, m) },
                                            onFetchModels = { viewModel.fetchModelsForActiveProvider() },
                                            fetchedModels = uiState.fetchedModels,
                                            modelsLoading = uiState.modelsLoading,
                                            onClearMavenCache = { viewModel.clearMavenCache() },
                                            onOpenToolchain = { viewModel.openSubScreen(SubScreen.TOOLCHAIN) },
                                            onOpenReleaseKeys = { viewModel.openSubScreen(SubScreen.RELEASE_KEYS) },
                                            onOpenLicenses = { viewModel.openSubScreen(SubScreen.LICENSES) },
                                            onViewDiagnosticReport = { viewModel.showDiagnosticReportSnapshot() },
                                            githubConnected = cloud.hasToken,
                                            onSaveGithubToken = { viewModel.saveGithubToken(it) },
                                            onLinkWebsite = { u, b -> viewModel.linkWebsite(u, b) },
                                            onOpenSampleApps = { viewModel.openSubScreen(SubScreen.CLOUD_TEMPLATES) },
                                            onOpenLiveStarter = { viewModel.openSubScreen(SubScreen.LIVE_STARTER) },
                                        )
                                    }
                                    StudioTab.PROJECT -> com.cue.pocketappbuilder.ui.shell.ProjectView(
                                        name = uiState.activePabConfig?.appName ?: "App",
                                        isWebsite = isWebsite,
                                        tab = projectTab,
                                        running = uiState.buildRunning,
                                        status = when {
                                            uiState.agentRunning -> uiState.agentStatus.ifBlank { "AI is working…" }
                                            uiState.buildRunning -> uiState.buildCurrentStep
                                            preview.building -> "Updating preview…"
                                            else -> settings.selectedModelByProvider[settings.activeProviderId].orEmpty()
                                        },
                                        onTab = { viewModel.setProjectTab(it) },
                                        onBack = { viewModel.navigate(StudioTab.HOME) },
                                        onRun = { if (isWebsite) viewModel.setProjectTab(com.cue.pocketappbuilder.ui.preview.ProjectTab.PREVIEW) else viewModel.runOnDevice() },
                                        onMore = { showMore = true },
                                    ) { tab ->
                                        when (tab) {
                                            com.cue.pocketappbuilder.ui.preview.ProjectTab.CHAT -> Column(Modifier.fillMaxSize()) {
                                              if (uiState.recentlyChangedFiles.isNotEmpty() && !uiState.agentRunning) {
                                                com.cue.pocketappbuilder.ui.shell.WhatChangedCard(
                                                    files = uiState.recentlyChangedFiles,
                                                    onOpen = { viewModel.openFile(it); viewModel.setProjectTab(com.cue.pocketappbuilder.ui.preview.ProjectTab.CODE) },
                                                    onDismiss = { viewModel.dismissChanges() },
                                                )
                                              }
                                              AgentScreen(
                                                activeProjectId = uiState.activeProjectId,
                                                settings = settings,
                                                messages = agentMessages,
                                                agentRunning = uiState.agentRunning,
                                                agentStatus = uiState.agentStatus,
                                                streamingText = uiState.agentStreamingText,
                                                tokenUsage = uiState.agentTokenUsage,
                                                pendingInstallApkPath = uiState.pendingInstallApkPath,
                                                onSendPrompt = { viewModel.sendAgentPrompt(it) },
                                                onStopAgent = { viewModel.cancelRunningTask() },
                                                onApproveDiff = { viewModel.approveDiffCard(it) },
                                                onRejectDiff = { viewModel.rejectDiffCard(it) },
                                                onInstallApk = { viewModel.installBuiltApk(it) },
                                                onReplyAskUser = { viewModel.replyToAskUser(it) },
                                                onClearHistory = { viewModel.clearAgentHistory() },
                                                onOpenSettings = { viewModel.navigate(StudioTab.SETTINGS) },
                                                modifier = Modifier.weight(1f),
                                              )
                                            }
                                            com.cue.pocketappbuilder.ui.preview.ProjectTab.PREVIEW -> if (isWebsite) {
                                                val root = projects.firstOrNull { it.id == uiState.activeProjectId }?.rootPath
                                                if (root != null) com.cue.pocketappbuilder.ui.preview.WebsitePreview(
                                                    siteDir = com.cue.pocketappbuilder.core.web.WebsiteManager.siteDir(java.io.File(root)),
                                                    tick = preview.tick,
                                                    dark = preview.dark,
                                                    onDark = { viewModel.setPreviewDark(it) },
                                                    onFixWithAi = { viewModel.websiteFixWithAi(it) },
                                                )
                                            } else com.cue.pocketappbuilder.ui.preview.ProjectPreviewPanel(
                                                state = preview,
                                                isMiuix = uiState.activePabConfig?.uiStyle == "miuix",
                                                onToggleStyle = { viewModel.setLiveStyle(uiState.activePabConfig?.uiStyle != "miuix") },
                                                onDark = { viewModel.setPreviewDark(it) },
                                                onRotate = { viewModel.togglePreviewLandscape() },
                                                onReload = { viewModel.reloadPreview() },
                                                onRun = { viewModel.runOnDevice() },
                                                onInspect = { viewModel.setPreviewInspect(it) },
                                                onTapped = { viewModel.onPreviewTapped(it) },
                                                onCrash = { viewModel.onPreviewCrash(it) },
                                                onFixWithAi = { viewModel.fixPreviewWithAi() },
                                                onApplyEdit = { t, a, b, c, d, e -> viewModel.applyElementEdit(t, a, b, c, d, e) },
                                                onShowCode = { viewModel.showElementCode(it) },
                                                onAskAi = { t, r -> viewModel.askAiAboutElement(t, r) },
                                                onDismissTapped = { viewModel.dismissTapped() },
                                            )
                                            com.cue.pocketappbuilder.ui.preview.ProjectTab.CODE -> Box(Modifier.fillMaxSize()) {
                                              FilesScreen(
                                                useSoraEditor = settings.soraEditor,
                                                activeProjectId = uiState.activeProjectId,
                                                fileTree = uiState.fileTree,
                                                openFilePath = uiState.openFilePath,
                                                openFileContent = uiState.openFileContent,
                                                openFileDirty = uiState.openFileDirty,
                                                issues = uiState.buildIssues,
                                                jumpToLine = uiState.jumpToLine,
                                                onJumpHandled = { viewModel.clearJumpToLine() },
                                                onOpenFile = { viewModel.openFile(it) },
                                                onContentChange = { viewModel.updateEditorContent(it) },
                                                onSaveFile = { viewModel.saveCurrentFile() },
                                                onCreateEntry = { p, dir -> viewModel.createFileOrFolder(p, dir) },
                                                onRenameEntry = { o, n -> viewModel.renameEntry(o, n) },
                                                onDeleteEntry = { viewModel.deleteEntry(it) },
                                                recentlyChanged = uiState.recentlyChangedFiles,
                                              )
                                              if (uiState.openFilePath != null) {
                                                  androidx.compose.material3.SmallFloatingActionButton(
                                                      onClick = { viewModel.explainOpenFile() },
                                                      modifier = Modifier.align(Alignment.BottomStart).padding(16.dp),
                                                  ) { Text("Explain", Modifier.padding(horizontal = 10.dp)) }
                                              }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                }
            }
            }

            uiState.diagnosticDialogReport?.let { report ->
                AlertDialog(
                    onDismissRequest = { viewModel.dismissDiagnosticDialog() },
                    title = { Text("Diagnostic Report") },
                    text = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(report.reason, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = report.content,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = CodeFontFamily),
                            )
                        }
                    },
                    confirmButton = {
                        Button(onClick = { viewModel.copyDiagnosticReport(report) }) {
                            Text("Copy")
                        }
                    },
                    dismissButton = {
                        Row {
                            TextButton(onClick = { viewModel.deleteDiagnosticReport() }) { Text("Delete") }
                            Spacer(Modifier.width(4.dp))
                            TextButton(onClick = { viewModel.dismissDiagnosticDialog() }) { Text("Not now") }
                        }
                    },
                )
            }
        }
    }
}
