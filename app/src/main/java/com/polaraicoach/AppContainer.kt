package com.polaraicoach

import android.content.Context
import android.net.Uri
import com.polaraicoach.data.local.AppDatabase
import com.polaraicoach.data.remote.HttpFactory
import com.polaraicoach.data.remote.ai.OpenAiCompatibleClient
import com.polaraicoach.data.remote.polar.PolarAccessLinkSource
import com.polaraicoach.data.remote.polar.PolarAuth
import com.polaraicoach.data.remote.polar.PolarAuthException
import com.polaraicoach.data.repository.HealthRepository
import com.polaraicoach.data.security.SecureStore
import com.polaraicoach.data.settings.AiMode
import com.polaraicoach.data.settings.AppSettings
import com.polaraicoach.data.sync.SyncWorker
import com.polaraicoach.domain.coach.LlmClient
import com.polaraicoach.domain.source.SyncResult
import com.polaraicoach.domain.source.SyncTrigger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant

sealed interface SyncState {
    data object Idle : SyncState
    data object Running : SyncState
    data class Done(val result: SyncResult) : SyncState
    data class Error(val message: String) : SyncState
}

/** Manual dependency container (keeps the build simple; replaceable by Hilt later). */
class AppContainer(private val context: Context) {
    val secureStore = SecureStore(context)
    val settings = AppSettings(context)
    private val http = HttpFactory.baseClient()
    val database: AppDatabase by lazy { AppDatabase.create(context, secureStore.databasePassphrase()) }
    private val dao by lazy { database.healthDao() }
    private val api by lazy { HttpFactory.accessLinkApi(http, secureStore) }
    val polarAuth = PolarAuth(http)
    val polarSource by lazy { PolarAccessLinkSource({ api }, secureStore, dao) }
    val repository by lazy { HealthRepository(dao, database) }

    private val syncMutex = Mutex()
    private val _syncState = MutableStateFlow<SyncState>(SyncState.Idle)
    val syncState: StateFlow<SyncState> = _syncState.asStateFlow()

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    suspend fun refreshConnected() { _connected.value = withContext(Dispatchers.IO) { polarSource.isConnected() } }

    suspend fun runSync(trigger: SyncTrigger): SyncResult = syncMutex.withLock {
        _syncState.value = SyncState.Running
        val r = withContext(Dispatchers.IO) { polarSource.sync(trigger) }
        settings.update { it.copy(lastSyncEpochMs = r.finishedAt.toEpochMilli(), lastSyncMessage = PolarAccessLinkSource.summarize(r)) }
        _syncState.value = SyncState.Done(r)
        refreshConnected()
        r
    }

    // ---------- OAuth2 ----------
    fun redirectUri(): String = secureStore.get(SecureStore.KEY_REDIRECT_URI) ?: BuildConfig.DEFAULT_REDIRECT_URI

    /** Returns the authorization URL to open in a Custom Tab, or an error if credentials are missing. */
    fun beginAuthorization(): Result<Uri> = runCatching {
        val id = secureStore.get(SecureStore.KEY_CLIENT_ID) ?: throw PolarAuthException("Podaj Client ID w ustawieniach.")
        secureStore.get(SecureStore.KEY_CLIENT_SECRET) ?: throw PolarAuthException("Podaj Client Secret w ustawieniach.")
        val state = polarAuth.newState()
        secureStore.put(SecureStore.KEY_OAUTH_STATE, state)
        polarAuth.authorizationUri(id, redirectUri(), state)
    }

    /** Handles polaraicoach://oauth2callback?code=..&state=.. (or a manually pasted redirect URL). */
    suspend fun completeAuthorization(callback: Uri): Result<Unit> = runCatching {
        callback.getQueryParameter("error")?.let { throw PolarAuthException("Polar: autoryzacja odrzucona ($it).") }
        val code = callback.getQueryParameter("code") ?: throw PolarAuthException("Brak parametru 'code' w adresie przekierowania.")
        val expected = secureStore.get(SecureStore.KEY_OAUTH_STATE)
        val got = callback.getQueryParameter("state")
        if (expected == null || got != expected) throw PolarAuthException("Niezgodny parametr 'state' – możliwa próba ataku CSRF. Rozpocznij logowanie ponownie.")
        val id = secureStore.get(SecureStore.KEY_CLIENT_ID)!!
        val secret = secureStore.get(SecureStore.KEY_CLIENT_SECRET)!!
        val token = polarAuth.exchangeCode(id, secret, code, redirectUri())
        secureStore.put(SecureStore.KEY_ACCESS_TOKEN, token.accessToken)
        secureStore.put(SecureStore.KEY_USER_ID, token.userId)
        secureStore.put(SecureStore.KEY_OAUTH_STATE, null)
        withContext(Dispatchers.IO) { polarSource.registerUser() }.getOrElse {
            secureStore.clearPolar(); throw it
        }
        refreshConnected()
        val s = settings.state.value
        SyncWorker.schedulePeriodic(context, s.syncIntervalHours, s.wifiOnlySync)
        SyncWorker.runNow(context, SyncTrigger.INITIAL)
    }

    suspend fun disconnectPolar(): Result<Unit> {
        SyncWorker.cancelAll(context)
        val r = withContext(Dispatchers.IO) { polarSource.disconnect() }
        refreshConnected()
        return r
    }

    /** Removes ALL local data: health records, tokens, keys, settings. */
    suspend fun wipeEverything() {
        disconnectPolar()
        withContext(Dispatchers.IO) { repository.wipe() }
        secureStore.put(SecureStore.KEY_CLIENT_ID, null)
        secureStore.put(SecureStore.KEY_CLIENT_SECRET, null)
        secureStore.put(SecureStore.KEY_REDIRECT_URI, null)
        secureStore.put(SecureStore.KEY_OPENAI_KEY, null)
        settings.clear()
        _syncState.value = SyncState.Idle
    }

    // ---------- AI ----------
    /** Null when AI is disabled, consent is missing or configuration is incomplete. */
    fun llmClient(): LlmClient? {
        if (!settings.state.value.aiConsent) return null
        return buildLlmClient()
    }

    private fun buildLlmClient(): LlmClient? {
        val s = settings.state.value
        return when (s.aiMode) {
            AiMode.LOCAL_ONLY -> null
            AiMode.OPENAI_DIRECT -> secureStore.get(SecureStore.KEY_OPENAI_KEY)?.let {
                OpenAiCompatibleClient(http, OpenAiCompatibleClient.OPENAI_URL, it, s.aiModel, "OpenAI (${s.aiModel})")
            }
            AiMode.BACKEND_PROXY -> s.proxyUrl.takeIf { it.startsWith("https://") }?.let { url ->
                OpenAiCompatibleClient(http, url.trimEnd('/') + "/v1/chat/completions", secureStore.get(SecureStore.KEY_OPENAI_KEY), s.aiModel, "Backend proxy")
            }
        }
    }

    /** Connectivity test: sends only a fixed "ping" text – no health data – so it does not require consent. */
    suspend fun testAi(): Result<String> {
        val client = buildLlmClient() ?: return Result.failure(IllegalStateException(
            when (settings.state.value.aiMode) {
                AiMode.LOCAL_ONLY -> "Wybierz tryb AI."
                AiMode.OPENAI_DIRECT -> "Brak klucza OpenAI."
                AiMode.BACKEND_PROXY -> "Podaj adres backendu zaczynający się od https://"
            },
        ))
        return client.complete("Odpowiadasz jednym słowem.", emptyList(), "Napisz: działa")
            .map { "Połączenie działa (${client.name}). Odpowiedź modelu: ${it.take(60)}" }
    }

    fun rescheduleSync() {
        val s = settings.state.value
        SyncWorker.schedulePeriodic(context, s.syncIntervalHours, s.wifiOnlySync)
    }

    fun lastSyncInstant(): Instant? = settings.state.value.lastSyncEpochMs?.let(Instant::ofEpochMilli)
}
