package com.polaraicoach.data.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AiMode(val labelPl: String) {
    LOCAL_ONLY("Tylko analiza lokalna (bez wysyłania danych)"),
    OPENAI_DIRECT("OpenAI – własny klucz (tryb deweloperski)"),
    BACKEND_PROXY("Własny backend pośredniczący (zalecane)"),
}

data class SettingsState(
    val stepGoal: Int = 8000,
    val aiMode: AiMode = AiMode.LOCAL_ONLY,
    val aiConsent: Boolean = false,
    val aiModel: String = "gpt-4o-mini",
    val proxyUrl: String = "",
    val syncIntervalHours: Int = 6,
    val wifiOnlySync: Boolean = false,
    val lastSyncEpochMs: Long? = null,
    val lastSyncMessage: String? = null,
)

/** Non-sensitive preferences. Secrets live in [com.polaraicoach.data.security.SecureStore]. */
class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<SettingsState> = _state.asStateFlow()

    private fun read() = SettingsState(
        stepGoal = prefs.getInt("step_goal", 8000),
        aiMode = runCatching { AiMode.valueOf(prefs.getString("ai_mode", AiMode.LOCAL_ONLY.name)!!) }.getOrDefault(AiMode.LOCAL_ONLY),
        aiConsent = prefs.getBoolean("ai_consent", false),
        aiModel = prefs.getString("ai_model", "gpt-4o-mini")!!,
        proxyUrl = prefs.getString("proxy_url", "")!!,
        syncIntervalHours = prefs.getInt("sync_interval_h", 6),
        wifiOnlySync = prefs.getBoolean("wifi_only", false),
        lastSyncEpochMs = prefs.getLong("last_sync", -1L).takeIf { it > 0 },
        lastSyncMessage = prefs.getString("last_sync_msg", null),
    )

    fun update(block: (SettingsState) -> SettingsState) {
        val n = block(_state.value)
        prefs.edit()
            .putInt("step_goal", n.stepGoal)
            .putString("ai_mode", n.aiMode.name)
            .putBoolean("ai_consent", n.aiConsent)
            .putString("ai_model", n.aiModel)
            .putString("proxy_url", n.proxyUrl)
            .putInt("sync_interval_h", n.syncIntervalHours)
            .putBoolean("wifi_only", n.wifiOnlySync)
            .putLong("last_sync", n.lastSyncEpochMs ?: -1L)
            .putString("last_sync_msg", n.lastSyncMessage)
            .apply()
        _state.value = n
    }

    fun clear() {
        prefs.edit().clear().commit()
        _state.value = read()
    }
}
