package com.cue.pocketappbuilder.core.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.studioDataStore: DataStore<Preferences> by preferencesDataStore(name = "pocket_studio_settings")

enum class ThemeMode(val id: String, val label: String) {
    LIGHT("light", "Light"),
    DARK("dark", "Dark"),
    SYSTEM("system", "System"),
    KELIVO("kelivo", "Kelivo teal (dark)");

    companion object {
        fun fromId(id: String?): ThemeMode = if (id == "kelivo") DARK else entries.firstOrNull { it.id == id } ?: DARK
    }
}

enum class UiStyle(val id: String, val label: String) {
    MATERIAL_YOU("material_you", "Material 3"),
    MIUIX("miuix", "MIUIX");

    companion object {
        fun fromId(id: String?): UiStyle = when (id) {
            "miuix" -> MIUIX
            "material_you", "material_expressive" -> MATERIAL_YOU
            else -> MATERIAL_YOU
        }
    }
}

enum class StudioMode(val id: String, val label: String, val description: String) {
    STARTER("starter", "Starter", "Guided recipes, visual blocks & 1-tap build"),
    AGENT("agent", "Agent", "Prompt-first AI builder with diff approval"),
    ADVANCED("advanced", "Advanced", "Full IDE, Git, XML preview & toolchain");

    companion object {
        fun fromId(id: String?): StudioMode = entries.firstOrNull { it.id == id } ?: ADVANCED
    }
}

data class StudioSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val uiStyle: UiStyle = UiStyle.MATERIAL_YOU,
    val studioMode: StudioMode = StudioMode.ADVANCED,
    val hasCompletedOnboarding: Boolean = false,
    val autoApplyDiffs: Boolean = false,
    val planApprovalMode: Boolean = false,
    val agentStepCap: Int = 25,
    val buildVariant: String = "debug",
    val onPhoneJavaLevel: String = "1.8",
    val sdkTermsAccepted: Boolean = false,
    val toolchainSelfCheckPassed: Boolean = false,
    val contextWindowTokens: Int = 32768,
    val activeProviderId: String = "groq",
    val fallbackProviderId: String = "",
    val customBaseUrl: String = "",
    val selectedModelByProvider: Map<String, String> = emptyMap(),
    val voiceLanguageTag: String = "en-US",
    val uiTesterEnabled: Boolean = false,
    val soraEditor: Boolean = false,
    val debugCrashForwarderEnabled: Boolean = true,
    val cacheLimitMb: Int = 512,
    val aiQuotaLimitPerProvider: Int = 100,
)

class SettingsStore(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val UI_STYLE = stringPreferencesKey("ui_style")
        val STUDIO_MODE = stringPreferencesKey("studio_mode")
        val ONBOARDED = booleanPreferencesKey("has_completed_onboarding")
        val AUTO_APPLY = booleanPreferencesKey("auto_apply_diffs")
        val PLAN_APPROVAL = booleanPreferencesKey("plan_approval_mode")
        val AGENT_STEP_CAP = intPreferencesKey("agent_step_cap")
        val BUILD_VARIANT = stringPreferencesKey("build_variant")
        val JAVA_LEVEL = stringPreferencesKey("on_phone_java_level")
        val SDK_TERMS_ACCEPTED = booleanPreferencesKey("sdk_terms_accepted")
        val SELF_CHECK_PASSED = booleanPreferencesKey("toolchain_self_check_passed")
        val CONTEXT_TOKENS = intPreferencesKey("context_window_tokens")
        val ACTIVE_PROVIDER = stringPreferencesKey("active_provider_id")
        val FALLBACK_PROVIDER = stringPreferencesKey("fallback_provider_id")
        val CUSTOM_BASE_URL = stringPreferencesKey("custom_base_url")
        val MODEL_GROQ = stringPreferencesKey("model_groq")
        val MODEL_OPENROUTER = stringPreferencesKey("model_openrouter")
        val MODEL_GEMINI = stringPreferencesKey("model_gemini")
        val MODEL_CUSTOM = stringPreferencesKey("model_custom")
        val VOICE_LANG = stringPreferencesKey("voice_language_tag")
        val UI_TESTER = booleanPreferencesKey("ui_tester_enabled")
        val SORA_EDITOR = booleanPreferencesKey("sora_editor_enabled")
        val DEBUG_CRASH_FORWARDER = booleanPreferencesKey("debug_crash_forwarder_enabled")
        val CACHE_LIMIT_MB = intPreferencesKey("cache_limit_mb")
        val AI_QUOTA_LIMIT = intPreferencesKey("ai_quota_limit_per_provider")
    }

    val settingsFlow: Flow<StudioSettings> = context.studioDataStore.data.map { prefs ->
        StudioSettings(
            themeMode = ThemeMode.fromId(prefs[Keys.THEME_MODE]),
            uiStyle = UiStyle.fromId(prefs[Keys.UI_STYLE]),
            studioMode = StudioMode.fromId(prefs[Keys.STUDIO_MODE]),
            hasCompletedOnboarding = prefs[Keys.ONBOARDED] ?: false,
            autoApplyDiffs = prefs[Keys.AUTO_APPLY] ?: false,
            planApprovalMode = prefs[Keys.PLAN_APPROVAL] ?: false,
            agentStepCap = (prefs[Keys.AGENT_STEP_CAP] ?: 25).coerceIn(1, 100),
            buildVariant = prefs[Keys.BUILD_VARIANT] ?: "debug",
            onPhoneJavaLevel = prefs[Keys.JAVA_LEVEL] ?: "1.8",
            sdkTermsAccepted = prefs[Keys.SDK_TERMS_ACCEPTED] ?: false,
            toolchainSelfCheckPassed = prefs[Keys.SELF_CHECK_PASSED] ?: false,
            contextWindowTokens = (prefs[Keys.CONTEXT_TOKENS] ?: 32768).coerceIn(4096, 131072),
            activeProviderId = prefs[Keys.ACTIVE_PROVIDER] ?: "groq",
            fallbackProviderId = prefs[Keys.FALLBACK_PROVIDER] ?: "",
            customBaseUrl = prefs[Keys.CUSTOM_BASE_URL] ?: "",
            selectedModelByProvider = buildMap {
                prefs[Keys.MODEL_GROQ]?.let { put("groq", it) }
                prefs[Keys.MODEL_OPENROUTER]?.let { put("openrouter", it) }
                prefs[Keys.MODEL_GEMINI]?.let { put("gemini", it) }
                prefs[Keys.MODEL_CUSTOM]?.let { put("custom", it) }
            },
            voiceLanguageTag = prefs[Keys.VOICE_LANG] ?: "en-US",
            uiTesterEnabled = prefs[Keys.UI_TESTER] ?: false,
            soraEditor = prefs[Keys.SORA_EDITOR] ?: false,
            debugCrashForwarderEnabled = prefs[Keys.DEBUG_CRASH_FORWARDER] ?: true,
            cacheLimitMb = (prefs[Keys.CACHE_LIMIT_MB] ?: 512).coerceIn(128, 4096),
            aiQuotaLimitPerProvider = (prefs[Keys.AI_QUOTA_LIMIT] ?: 100).coerceIn(10, 5000),
        )
    }

    suspend fun current(): StudioSettings = settingsFlow.first()

    suspend fun setThemeMode(mode: ThemeMode) {
        context.studioDataStore.edit { it[Keys.THEME_MODE] = mode.id }
    }

    suspend fun setUiStyle(style: UiStyle) {
        context.studioDataStore.edit { it[Keys.UI_STYLE] = style.id }
    }

    suspend fun setStudioMode(mode: StudioMode) {
        context.studioDataStore.edit { it[Keys.STUDIO_MODE] = mode.id }
    }

    suspend fun setHasCompletedOnboarding(done: Boolean) {
        context.studioDataStore.edit { it[Keys.ONBOARDED] = done }
    }

    suspend fun setAutoApplyDiffs(enabled: Boolean) {
        context.studioDataStore.edit { it[Keys.AUTO_APPLY] = enabled }
    }

    suspend fun setPlanApprovalMode(enabled: Boolean) {
        context.studioDataStore.edit { it[Keys.PLAN_APPROVAL] = enabled }
    }

    suspend fun setAgentStepCap(cap: Int) {
        context.studioDataStore.edit { it[Keys.AGENT_STEP_CAP] = cap.coerceIn(1, 100) }
    }

    suspend fun setBuildVariant(variant: String) {
        context.studioDataStore.edit {
            it[Keys.BUILD_VARIANT] = if (variant == "release") "release" else "debug"
        }
    }

    suspend fun setOnPhoneJavaLevel(level: String) {
        context.studioDataStore.edit { it[Keys.JAVA_LEVEL] = level }
    }

    suspend fun setSdkTermsAccepted(accepted: Boolean) {
        context.studioDataStore.edit { it[Keys.SDK_TERMS_ACCEPTED] = accepted }
    }

    suspend fun setToolchainSelfCheckPassed(passed: Boolean) {
        context.studioDataStore.edit { it[Keys.SELF_CHECK_PASSED] = passed }
    }

    suspend fun setContextWindowTokens(tokens: Int) {
        context.studioDataStore.edit { it[Keys.CONTEXT_TOKENS] = tokens.coerceIn(4096, 131072) }
    }

    suspend fun setActiveProvider(providerId: String) {
        context.studioDataStore.edit { it[Keys.ACTIVE_PROVIDER] = providerId }
    }

    suspend fun setFallbackProvider(providerId: String) {
        context.studioDataStore.edit { it[Keys.FALLBACK_PROVIDER] = providerId }
    }

    suspend fun setCustomBaseUrl(url: String) {
        context.studioDataStore.edit { it[Keys.CUSTOM_BASE_URL] = url.trim() }
    }

    suspend fun setProviderModel(providerId: String, model: String) {
        context.studioDataStore.edit { prefs ->
            when (providerId) {
                "groq" -> prefs[Keys.MODEL_GROQ] = model.trim()
                "openrouter" -> prefs[Keys.MODEL_OPENROUTER] = model.trim()
                "gemini" -> prefs[Keys.MODEL_GEMINI] = model.trim()
                else -> prefs[Keys.MODEL_CUSTOM] = model.trim()
            }
        }
    }

    suspend fun setVoiceLanguageTag(tag: String) {
        context.studioDataStore.edit { it[Keys.VOICE_LANG] = tag.trim().ifEmpty { "en-US" } }
    }

    suspend fun setSoraEditor(enabled: Boolean) {
        context.studioDataStore.edit { it[Keys.SORA_EDITOR] = enabled }
    }

    suspend fun setUiTesterEnabled(enabled: Boolean) {
        context.studioDataStore.edit { it[Keys.UI_TESTER] = enabled }
    }

    suspend fun setDebugCrashForwarderEnabled(enabled: Boolean) {
        context.studioDataStore.edit { it[Keys.DEBUG_CRASH_FORWARDER] = enabled }
    }

    suspend fun setCacheLimitMb(mb: Int) {
        context.studioDataStore.edit { it[Keys.CACHE_LIMIT_MB] = mb.coerceIn(128, 4096) }
    }

    suspend fun setAiQuotaLimitPerProvider(limit: Int) {
        context.studioDataStore.edit { it[Keys.AI_QUOTA_LIMIT] = limit.coerceIn(10, 5000) }
    }
}
