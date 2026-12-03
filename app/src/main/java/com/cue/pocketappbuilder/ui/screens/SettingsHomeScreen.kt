package com.cue.pocketappbuilder.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.cue.pocketappbuilder.ai.ProviderPreset
import com.cue.pocketappbuilder.ai.ProviderPresets
import com.cue.pocketappbuilder.core.cache.CacheBreakdown
import com.cue.pocketappbuilder.core.settings.StudioMode
import com.cue.pocketappbuilder.core.settings.StudioSettings
import com.cue.pocketappbuilder.core.settings.ThemeMode
import com.cue.pocketappbuilder.core.settings.UiStyle

/** Which detail page of Settings is open. Each maps to one accordion of [SettingsDetailScreen]. */
enum class SettingsSection(val title: String) {
    APPEARANCE("Appearance & mode"),
    AI("AI providers & model"),
    AGENT("Agent & debugging"),
    TOOLS("Tools"),
}

private data class SettingsRow(
    val key: String,
    val group: String,
    val icon: ImageVector,
    val title: String,
    val value: String? = null,
    val keywords: String = "",
    val onClick: () -> Unit,
)

/**
 * Compact, searchable Settings home (Kelivo/RikkaHub-style): grouped rounded cards of one-line rows
 * with a trailing value and chevron. Same signature as before, so PocketAppStudioApp needs no change.
 * The heavy controls live in [SettingsDetailScreen], one section per page.
 */
@Composable
fun SettingsScreen(
    settings: StudioSettings,
    mavenCacheBytes: Long,
    cacheBreakdown: CacheBreakdown = CacheBreakdown(),
    getProviderKey: (ProviderPreset) -> String,
    onSaveProviderKey: (ProviderPreset, String) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetUiStyle: (UiStyle) -> Unit,
    onSetStudioMode: (StudioMode) -> Unit,
    onSetAutoApply: (Boolean) -> Unit,
    onSetPlanApprovalMode: (Boolean) -> Unit,
    onSetStepCap: (Int) -> Unit,
    onSetContextTokens: (Int) -> Unit,
    onSetCacheLimitMb: (Int) -> Unit,
    onSetUiTesterEnabled: (Boolean) -> Unit,
    onSetSoraEditor: (Boolean) -> Unit = {},
    onSetDebugCrashForwarder: (Boolean) -> Unit,
    onSetActiveProvider: (String) -> Unit,
    onSetFallbackProvider: (String) -> Unit,
    onSetCustomBaseUrl: (String) -> Unit,
    onSetProviderModel: (String, String) -> Unit,
    onFetchModels: () -> Unit,
    fetchedModels: List<String>,
    modelsLoading: Boolean,
    onClearMavenCache: () -> Unit,
    onPruneCacheToCap: () -> Unit = {},
    onOpenToolchain: () -> Unit,
    onOpenReleaseKeys: () -> Unit,
    onOpenLicenses: () -> Unit,
    onOpenUiTesterSetup: () -> Unit = {},
    onReplayOnboarding: () -> Unit = {},
    onViewDiagnosticReport: () -> Unit,
    modifier: Modifier = Modifier,
    githubConnected: Boolean = false,
    onSaveGithubToken: (String) -> Unit = {},
    onLinkWebsite: (String, String) -> Unit = { _, _ -> },
    onOpenSampleApps: () -> Unit = {},
    onOpenLiveStarter: () -> Unit = {},
) {
    var openSection by rememberSaveable { mutableStateOf<SettingsSection?>(null) }
    var showLinkSite by rememberSaveable { mutableStateOf(false) }
    if (showLinkSite) {
        LinkWebsiteDialog(
            githubConnected = githubConnected,
            onSaveToken = onSaveGithubToken,
            onLink = { u, b -> showLinkSite = false; onLinkWebsite(u, b) },
            onDismiss = { showLinkSite = false },
        )
    }

    val section = openSection
    if (section != null) {
        BackHandler { openSection = null }
        Column(modifier = modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { openSection = null }, modifier = Modifier.testTag("settings_back")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text(section.title, style = MaterialTheme.typography.titleLarge)
            }
            SettingsDetailScreen(
                section = section,
                settings = settings,
                mavenCacheBytes = mavenCacheBytes,
                cacheBreakdown = cacheBreakdown,
                getProviderKey = getProviderKey,
                onSaveProviderKey = onSaveProviderKey,
                onSetThemeMode = onSetThemeMode,
                onSetUiStyle = onSetUiStyle,
                onSetStudioMode = onSetStudioMode,
                onSetAutoApply = onSetAutoApply,
                onSetPlanApprovalMode = onSetPlanApprovalMode,
                onSetStepCap = onSetStepCap,
                onSetContextTokens = onSetContextTokens,
                onSetCacheLimitMb = onSetCacheLimitMb,
                onSetUiTesterEnabled = onSetUiTesterEnabled,
                onSetSoraEditor = onSetSoraEditor,
                onSetDebugCrashForwarder = onSetDebugCrashForwarder,
                onSetActiveProvider = onSetActiveProvider,
                onSetFallbackProvider = onSetFallbackProvider,
                onSetCustomBaseUrl = onSetCustomBaseUrl,
                onSetProviderModel = onSetProviderModel,
                onFetchModels = onFetchModels,
                fetchedModels = fetchedModels,
                modelsLoading = modelsLoading,
                onClearMavenCache = onClearMavenCache,
                onPruneCacheToCap = onPruneCacheToCap,
                onOpenToolchain = onOpenToolchain,
                onOpenReleaseKeys = onOpenReleaseKeys,
                onOpenLicenses = onOpenLicenses,
                onOpenUiTesterSetup = onOpenUiTesterSetup,
                onReplayOnboarding = onReplayOnboarding,
                onViewDiagnosticReport = onViewDiagnosticReport,
                modifier = Modifier.fillMaxSize(),
            )
        }
        return
    }

    val preset = ProviderPresets.byId(settings.activeProviderId)
    val model = settings.selectedModelByProvider[preset.id].orEmpty().ifBlank { "Not set" }
    val rows = listOf(
        SettingsRow("color", "General", Icons.Filled.Contrast, "Color mode", settings.themeMode.label, "theme dark light") { openSection = SettingsSection.APPEARANCE },
        SettingsRow("style", "General", Icons.Filled.Palette, "Style", settings.uiStyle.label, "miuix material you look") { openSection = SettingsSection.APPEARANCE },
        SettingsRow("mode", "General", Icons.Filled.Dashboard, "Workspace mode", settings.studioMode.label, "starter agent advanced") { openSection = SettingsSection.APPEARANCE },
        SettingsRow("onboarding", "General", Icons.Filled.Replay, "Replay setup guide", null, "onboarding wizard tips") { onReplayOnboarding() },
        SettingsRow("provider", "Models & Services", Icons.Filled.Hub, "Providers", preset.displayName, "api key byok openai gemini") { openSection = SettingsSection.AI },
        SettingsRow("model", "Models & Services", Icons.Filled.AutoAwesome, "Default model", model, "model llm") { openSection = SettingsSection.AI },
        SettingsRow("agent", "Models & Services", Icons.Filled.SmartToy, "Agent", "${settings.agentStepCap} steps", "plan approval auto apply context") { openSection = SettingsSection.AGENT },
        SettingsRow("toolchain", "Tools", Icons.Filled.Build, "Toolchain & SDK", null, "aapt2 kotlin d8 ecj self check") { onOpenToolchain() },
        SettingsRow("cache", "Tools", Icons.Filled.Storage, "Dependencies & cache", "${mavenCacheBytes / (1024 * 1024)} MB", "maven cache clear prune") { openSection = SettingsSection.TOOLS },
        SettingsRow("keys", "Tools", Icons.Filled.Key, "Signing keys", null, "keystore release pkcs12 backup") { onOpenReleaseKeys() },
        SettingsRow("diag", "Tools", Icons.Filled.BugReport, "Diagnostics", null, "crash report logs ui tester") { onViewDiagnosticReport() },
        SettingsRow("sites", "Websites", Icons.Filled.Hub, "Linked websites", if (githubConnected) "GitHub connected" else "Link a site", "website github pages sftp ftp publish") { showLinkSite = true },
        SettingsRow("samples", "Websites", Icons.Filled.Build, "Sample apps built on GitHub", null, "cloud templates actions") { onOpenSampleApps() },
        SettingsRow("live", "General", Icons.Filled.AutoAwesome, "Live AI starter (split view)", null, "live starter preview") { onOpenLiveStarter() },
        SettingsRow("licenses", "About", Icons.AutoMirrored.Filled.MenuBook, "Open source licenses", "AGPL-3.0", "third party notice") { onOpenLicenses() },
    )

    var query by remember { mutableStateOf("") }
    val q = query.trim().lowercase()
    val visible = if (q.isEmpty()) rows else rows.filter {
        it.title.lowercase().contains(q) || it.keywords.contains(q) || it.group.lowercase().contains(q)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().testTag("settings_search"),
            placeholder = { Text("Search settings") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(24.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedBorderColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ),
        )
        visible.groupBy { it.group }.forEach { (group, items) ->
            Text(
                group,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 2.dp),
            )
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    items.forEachIndexed { i, row ->
                        SettingsListRow(row)
                        if (i != items.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 56.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                            )
                        }
                    }
                }
            }
        }
        if (visible.isEmpty()) {
            Text(
                "Nothing matches \"$query\"",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
        Spacer(Modifier.size(24.dp))
    }
}

@Composable
private fun SettingsListRow(row: SettingsRow) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = row.onClick)
            .testTag("settings_row_${row.key}")
            .padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(row.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(18.dp))
        Text(row.title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (row.value != null) {
            Text(
                row.value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}


/** Settings > Linked websites (requirement N): GitHub first. SFTP/FTP come later. */
@Composable
private fun LinkWebsiteDialog(
    githubConnected: Boolean,
    onSaveToken: (String) -> Unit,
    onLink: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var token by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("https://github.com/") }
    var branch by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Link a website") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Pick the GitHub repo your site is published from (GitHub Pages, Netlify, Vercel or Cloudflare). " +
                    "You edit it here, check the preview, then Publish. A backup is made first and Undo is one tap.",
                    style = MaterialTheme.typography.bodySmall)
                if (!githubConnected) {
                    OutlinedTextField(token, { token = it }, label = { Text("GitHub token (repo scope)") }, singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                }
                OutlinedTextField(url, { url = it }, label = { Text("Repo URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(branch, { branch = it }, label = { Text("Branch (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("SFTP and FTP links are coming in a later version.", style = MaterialTheme.typography.labelSmall)
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                if (token.isNotBlank()) onSaveToken(token.trim())
                onLink(url.trim(), branch.trim())
            }, enabled = url.length > "https://github.com/".length) { Text("Link") }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
