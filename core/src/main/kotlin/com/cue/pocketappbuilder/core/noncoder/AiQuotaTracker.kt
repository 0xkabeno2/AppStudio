package com.cue.pocketappbuilder.core.noncoder

import android.content.Context

data class ProviderQuotaSnapshot(
    val providerId: String,
    val callsUsed: Int,
    val softCap: Int,
) {
    val isNearOrOverCap: Boolean get() = callsUsed >= softCap
}

class AiQuotaTracker(private val context: Context) {

    private val prefs by lazy {
        context.getSharedPreferences("pab_ai_quota_prefs", Context.MODE_PRIVATE)
    }

    fun recordCall(providerId: String): Int {
        val clean = providerId.lowercase().ifBlank { "custom" }
        val next = getCalls(clean) + 1
        prefs.edit().putInt("calls_$clean", next).apply()
        return next
    }

    fun getCalls(providerId: String): Int =
        prefs.getInt("calls_${providerId.lowercase().ifBlank { "custom" }}", 0)

    fun snapshot(providerId: String, softCap: Int): ProviderQuotaSnapshot =
        ProviderQuotaSnapshot(
            providerId = providerId,
            callsUsed = getCalls(providerId),
            softCap = softCap,
        )

    fun reset(providerId: String) {
        prefs.edit().remove("calls_${providerId.lowercase().ifBlank { "custom" }}").apply()
    }
}
