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

    BackHandler(enabled = uiState.subScreen != SubScreen.NONE) {
        viewModel.closeSubScreen()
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
            val useRail = maxWidth >= 600.dp

            val drawerState = androidx.compose.material3.rememberDrawerState(androidx.compose.material3.DrawerValue.Closed)
            val drawerScope = androidx.compose.runtime.rememberCoroutineScope()
            val closeDrawer: () -> Unit = { drawerScope.launch { drawerState.close() } }
            var showCloneDialog by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
            if (showCloneDialog) {
                com.cue.pocketappbuilder.ui.components.CloneGitDialog(
                    onDismiss = { showCloneDialog = false },
                    onClone = { url, branch -> showCloneDialog = false; viewModel.cloneFromGit(url, branch) },
                )
            }
            androidx.compose.material3.ModalNavigationDrawer(
                drawerState = drawerState,
                gesturesEnabled = uiState.subScreen == SubScreen.NONE && uiState.activeTab != StudioTab.FILES,
                drawerContent = {
                    com.cue.pocketappbuilder.ui.components.StudioDrawer(
                        projects = projects,
                        activeProjectId = uiState.activeProjectId,
                        onLive = { closeDrawer(); viewModel.openSubScreen(SubScreen.LIVE_STARTER) },
                        onNewChat = { closeDrawer(); viewModel.selectTab(StudioTab.AGENT) },
                        onCloud = { closeDrawer(); viewModel.openSubScreen(SubScreen.CLOUD_TEMPLATES) },
                        onCloneGit = { closeDrawer(); showCloneDialog = true },
                        onOpenProject = { closeDrawer(); viewModel.openProject(it, switchToFiles = false) },
                        onSettings = { closeDrawer(); viewModel.selectTab(StudioTab.SETTINGS) },
                    )
                },
            ) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = {
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier.padding(
                            bottom = if (uiState.activeTab == StudioTab.PROJECTS && uiState.subScreen == SubScreen.NONE) {
                                80.dp
                            } else {
                                0.dp
                            },
                        ),
                    )
                },
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    if (!useRail && uiState.subScreen == SubScreen.NONE) {
                        if (settings.uiStyle == UiStyle.MIUIX) {
                            MiuixStudioBottomBar(
                                activeTab = uiState.activeTab,
                                onSelectTab = { viewModel.selectTab(it) },
                            )
                        } else {
                            ExpressiveStudioBottomBar(
                                activeTab = uiState.activeTab,
                                onSelectTab = { viewModel.selectTab(it) },
                            )
                        }
                    }
                },
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    if (useRail && uiState.subScreen == SubScreen.NONE) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxHeight(),
                        ) {
                            StudioTab.entries.forEach { tab ->
                                val selected = uiState.activeTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = {
                                        Icon(
                                            imageVector = tabIcon(tab, selected),
                                            contentDescription = tab.label,
                                        )
                                    },
                                    label = { Text(tab.label) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    ),
                                    modifier = Modifier.testTag("nav_rail_${tab.name.lowercase()}"),
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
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
                            SubScreen.LIVE_STARTER -> {
                                val live by viewModel.liveState.collectAsStateWithLifecycle()
                                val tick by viewModel.livePreviewTick.collectAsStateWithLifecycle()
                                LiveStarterScreen(
                                    state = live,
                                    onSend = { viewModel.sendLivePrompt(it) },
                                    onVoice = {
                                        runCatching {
                                            voiceLauncher.launch(
                                                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                                    .putExtra(RecognizerIntent.EXTRA_PROMPT, "Describe your app"),
                                            )
                                        }.onFailure { viewModel.showMessage("No speech recognizer on this phone") }
                                    },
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
                                val cloud by viewModel.cloudState.collectAsStateWithLifecycle()
                                CloudTemplatesScreen(
                                    state = cloud,
                                    templates = com.cue.pocketappbuilder.core.cloud.CloudTemplateCatalog.all,
                                    onSaveToken = { viewModel.saveGithubToken(it) },
                                    onBuild = { viewModel.startCloudTemplate(it) },
                                    onInstall = { viewModel.installCloudApk() },
                                    onBack = { viewModel.closeSubScreen() },
                                )
                            }
                            SubScreen.LICENSES -> {
                                LicensesScreen(
                                    licensesMarkdown = uiState.thirdPartyLicensesText,
                                    onBack = { viewModel.closeSubScreen() },
                                )
                            }
                            SubScreen.NONE -> {
                                when (uiState.activeTab) {
                                    StudioTab.PROJECTS -> ProjectsScreen(
                                        projects = projects,
                                        activeProjectId = uiState.activeProjectId,
                                        onCreateProject = { n, p, t, style -> viewModel.createProject(n, p, t, style) },
                                        onOpenProject = { viewModel.openProject(it) },
                                        onDeleteProject = { viewModel.deleteProject(it) },
                                        onExportZip = { viewModel.exportActiveProjectZip() },
                                        onImportZipClick = { zipPickerLauncher.launch(arrayOf("application/zip", "*/*")) },
                                        onGenerateIcon = { b, r, g -> viewModel.generateProjectIcon(b, r, g) },
                                        onOpenToolchain = { viewModel.openSubScreen(SubScreen.TOOLCHAIN) },
                                        onOpenLiveStarter = { viewModel.openSubScreen(SubScreen.LIVE_STARTER) },
                                        onOpenCloudTemplates = { viewModel.openSubScreen(SubScreen.CLOUD_TEMPLATES) },
                                        onOpenDrawer = { drawerScope.launch { drawerState.open() } },
                                        sdkInstalled = uiState.sdkInstalled,
                                        selfCheckReady = uiState.selfCheckReady,
                                    )
                                    StudioTab.AGENT -> AgentScreen(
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
                                        onOpenSettings = { viewModel.selectTab(StudioTab.SETTINGS) },
                                    )
                                    StudioTab.FILES -> FilesScreen(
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
                                    )
                                    StudioTab.BUILD -> BuildScreen(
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
                                    StudioTab.SETTINGS -> SettingsScreen(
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
                                    )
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

@Composable
private fun ExpressiveStudioBottomBar(
    activeTab: StudioTab,
    onSelectTab: (StudioTab) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        NavigationBar(
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            windowInsets = WindowInsets.navigationBars,
        ) {
            StudioTab.entries.forEach { tab ->
                val selected = activeTab == tab
                NavigationBarItem(
                    selected = selected,
                    onClick = { onSelectTab(tab) },
                    icon = {
                        Icon(
                            imageVector = tabIcon(tab, selected),
                            contentDescription = tab.label,
                        )
                    },
                    label = {
                        Text(
                            text = tab.label,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                    modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}"),
                )
            }
        }
    }
}

@Composable
private fun MiuixStudioBottomBar(
    activeTab: StudioTab,
    onSelectTab: (StudioTab) -> Unit,
) {
    Surface(
        color = MiuixTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(color = MiuixTheme.colorScheme.dividerLine, thickness = 0.75.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StudioTab.entries.forEach { tab ->
                    val selected = activeTab == tab
                    val tint = if (selected) {
                        MiuixTheme.colorScheme.primary
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelectTab(tab) }
                            .padding(vertical = 6.dp)
                            .testTag("nav_tab_${tab.name.lowercase()}"),
                    ) {
                        Icon(
                            imageVector = tabIcon(tab, selected),
                            contentDescription = tab.label,
                            tint = tint,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = tint,
                        )
                    }
                }
            }
        }
    }
}

private fun tabIcon(tab: StudioTab, selected: Boolean) = when (tab) {
    StudioTab.PROJECTS -> if (selected) Icons.Filled.Folder else Icons.Outlined.Folder
    StudioTab.AGENT -> if (selected) Icons.Filled.SmartToy else Icons.Outlined.SmartToy
    StudioTab.FILES -> if (selected) Icons.Filled.Code else Icons.Outlined.Code
    StudioTab.BUILD -> if (selected) Icons.Filled.Build else Icons.Outlined.Build
    StudioTab.SETTINGS -> if (selected) Icons.Filled.Settings else Icons.Outlined.Settings
}
