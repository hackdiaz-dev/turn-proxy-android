package com.freeturn.app.viewmodel.proxy

import android.os.SystemClock
import android.webkit.CookieManager
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.freeturn.app.data.AppPreferences
import com.freeturn.app.domain.proxy.ProxyEngine
import com.freeturn.app.domain.proxy.ProxyPhase
import com.freeturn.app.domain.proxy.ProxyStore
import com.freeturn.app.domain.proxy.VkAccountProfile
import com.freeturn.app.domain.proxy.VkSessionVerifier
import com.freeturn.app.domain.proxy.VkVerifier
import com.freeturn.app.domain.proxy.VkVerifyResult
import com.freeturn.app.domain.proxy.hasAuthorizedVkCookie
import com.freeturn.app.viewmodel.HapticEvent
import com.freeturn.app.viewmodel.Haptics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicLong

enum class VkAuthError { NotAuthorized, Network, InvalidFormat }

@Immutable
data class VkAuthUiState(
    val sessionActive: Boolean = false,
    val profile: VkAccountProfile = VkAccountProfile(),
    val sheetOpen: Boolean = false,
    val webViewOpen: Boolean = false,
    val webViewRequestId: Long = 0,
    val startProxyOnSuccess: Boolean = false,
    val fromCorePrompt: Boolean = false,
    val manualDialogOpen: Boolean = false,
    val busy: Boolean = false,
    val authError: VkAuthError? = null,
)

internal interface VkSessionBridge {
    suspend fun refreshVkSession(): Boolean
    suspend fun getVkCookies(): String
    suspend fun setVkSession(cookies: String, userAgent: String): Result<Unit>
    suspend fun clearVkSession(): Result<Unit>
    fun cancelVkAuth()
}

internal interface VkProfileStorage {
    val profileFlow: Flow<VkAccountProfile>
    suspend fun setProfile(profile: VkAccountProfile)
    suspend fun clearProfile()
}

class VkAuthViewModel internal constructor(
    private val profiles: VkProfileStorage,
    private val session: VkSessionBridge,
    private val store: ProxyStore,
    private val verifier: VkVerifier,
    private val haptics: Haptics,
    private val clearWebCookies: suspend () -> Unit,
    private val avatarFileExists: suspend (String) -> Boolean,
    private val elapsedRealtimeMs: () -> Long,
) : ViewModel() {

    constructor(
        prefs: AppPreferences,
        engine: ProxyEngine,
        store: ProxyStore,
        verifier: VkVerifier,
        haptics: Haptics,
    ) : this(
        profiles = object : VkProfileStorage {
            override val profileFlow: Flow<VkAccountProfile> = prefs.vkAccountProfileFlow
            override suspend fun setProfile(profile: VkAccountProfile) = prefs.setVkAccountProfile(profile)
            override suspend fun clearProfile() = prefs.clearVkAccountProfile()
        },
        session = object : VkSessionBridge {
            override suspend fun refreshVkSession(): Boolean = engine.refreshVkSession()
            override suspend fun getVkCookies(): String = engine.getVkCookies()
            override suspend fun setVkSession(cookies: String, userAgent: String): Result<Unit> =
                engine.setVkSession(cookies, userAgent)
            override suspend fun clearVkSession(): Result<Unit> = engine.clearVkSession()
            override fun cancelVkAuth() = engine.cancelVkAuth()
        },
        store = store,
        verifier = verifier,
        haptics = haptics,
        clearWebCookies = {
            withContext(Dispatchers.IO) {
                runCatching {
                    CookieManager.getInstance().removeAllCookies(null)
                    CookieManager.getInstance().flush()
                }
            }
        },
        avatarFileExists = { path ->
            withContext(Dispatchers.IO) { path.isNotBlank() && File(path).isFile }
        },
        elapsedRealtimeMs = SystemClock::elapsedRealtime,
    )

    private val _state = MutableStateFlow(VkAuthUiState(sessionActive = store.vkSessionActive.value))
    val state: StateFlow<VkAuthUiState> = _state.asStateFlow()

    // Сигнал HomeScreen: пользователь завершил проактивный вход перед запуском - запускаем туннель с VPN-проверкой.
    private val _startAfterAuth = Channel<Unit>(Channel.BUFFERED)
    val startAfterAuth: Flow<Unit> = _startAfterAuth.receiveAsFlow()

    private val webViewSeq = AtomicLong(0)
    private var handledCorePromptId = 0L
    private var lastProfileSyncAt = 0L
    private var verifyJob: Job? = null
    private var syncJob: Job? = null

    init {
        viewModelScope.launch {
            profiles.profileFlow.collect { profile ->
                _state.update { it.copy(profile = profile) }
            }
        }
        viewModelScope.launch {
            store.vkSessionActive.collect { active ->
                _state.update { it.copy(sessionActive = active) }
            }
        }
        viewModelScope.launch {
            store.status
                .map { Triple(it.authPromptId, it.authRequired, it.busy) }
                .distinctUntilChanged()
                .collect { (promptId, required, busy) ->
                    if (busy && required && promptId > 0L && promptId != handledCorePromptId) {
                        handledCorePromptId = promptId
                        lastProfileSyncAt = 0L
                        syncJob?.cancel()
                        syncJob = null
                        verifyJob?.cancel()
                        verifyJob = null
                        verifier.clearCachedAvatar()
                        profiles.clearProfile()
                        _state.update {
                            it.copy(
                                sheetOpen = false,
                                manualDialogOpen = false,
                                webViewOpen = true,
                                webViewRequestId = webViewSeq.incrementAndGet(),
                                startProxyOnSuccess = false,
                                fromCorePrompt = true,
                                busy = false,
                                authError = null,
                            )
                        }
                    } else if (!required) {
                        _state.update { cur ->
                            if (cur.webViewOpen && cur.fromCorePrompt) {
                                verifyJob?.cancel()
                                verifyJob = null
                                cur.copy(webViewOpen = false, fromCorePrompt = false, busy = false)
                            } else {
                                cur
                            }
                        }
                    }
                }
        }
        launchSync()
    }

    private fun launchSync() {
        if (_state.value.busy) return
        syncJob?.cancel()
        syncJob = viewModelScope.launch {
            syncVkSessionAndProfile()
        }
    }

    /**
     * Проверяет сохранённую сессию на старте/открытии шита:
     * - отбрасывает случайные гостевые куки без `remixsid`;
     * - если имя профиля ещё не загружено, валидирует куки через `web_token` и подгружает имя.
     */
    private suspend fun syncVkSessionAndProfile() {
        val hasSession = session.refreshVkSession()
        if (!hasSession) {
            if (profiles.profileFlow.first().hasProfile) {
                verifier.clearCachedAvatar()
                profiles.clearProfile()
            }
            return
        }
        val cookies = session.getVkCookies()
        if (!hasAuthorizedVkCookie(cookies)) {
            session.clearVkSession()
            verifier.clearCachedAvatar()
            profiles.clearProfile()
            return
        }
        val cached = profiles.profileFlow.first()
        val hasLocalAvatar = avatarFileExists(cached.avatarPath)
        val now = elapsedRealtimeMs()
        if (cached.hasProfile && (hasLocalAvatar || now - lastProfileSyncAt < PROFILE_RESYNC_COOLDOWN_MS)) return

        lastProfileSyncAt = now
        val preferPhysical = store.status.value.let { it.tunnelUp && it.phase != ProxyPhase.Connected }
        when (val res = verifier.verify(cookies, preferPhysicalNetwork = preferPhysical)) {
            is VkVerifyResult.Verified -> {
                if (res.cookies != cookies) {
                    session.setVkSession(res.cookies, res.userAgent)
                }
                profiles.setProfile(res.profile)
            }
            VkVerifyResult.Rejected -> {
                lastProfileSyncAt = 0L
                session.clearVkSession()
                verifier.clearCachedAvatar()
                profiles.clearProfile()
            }
            is VkVerifyResult.NetworkError -> Unit
        }
    }

    fun openAccountSheet() {
        _state.update { it.copy(sheetOpen = true, authError = null) }
        launchSync()
    }

    fun dismissAccountSheet() {
        _state.update { it.copy(sheetOpen = false) }
    }

    fun openWebLogin(startProxyOnSuccess: Boolean = false) {
        verifyJob?.cancel()
        verifyJob = null
        val coreWaiting = store.status.value.let {
            it.busy && (it.authRequired || it.phase == ProxyPhase.AuthRequired)
        }
        _state.update {
            it.copy(
                sheetOpen = false,
                manualDialogOpen = false,
                webViewOpen = true,
                webViewRequestId = webViewSeq.incrementAndGet(),
                startProxyOnSuccess = startProxyOnSuccess && !coreWaiting,
                fromCorePrompt = coreWaiting,
                busy = false,
                authError = null,
            )
        }
    }

    fun dismissWebLogin() {
        verifyJob?.cancel()
        verifyJob = null
        val wasCorePrompt = _state.value.fromCorePrompt
        _state.update {
            it.copy(
                webViewOpen = false,
                fromCorePrompt = false,
                startProxyOnSuccess = false,
                busy = false,
                authError = null,
            )
        }
        if (wasCorePrompt || store.status.value.authRequired ||
            store.status.value.phase == ProxyPhase.AuthRequired
        ) {
            session.cancelVkAuth()
        }
    }

    fun openManualCookies() {
        verifyJob?.cancel()
        verifyJob = null
        _state.update {
            it.copy(
                sheetOpen = false,
                webViewOpen = false,
                manualDialogOpen = true,
                busy = false,
                authError = null,
            )
        }
    }

    fun dismissManualCookies() {
        verifyJob?.cancel()
        verifyJob = null
        val wasCorePrompt = _state.value.fromCorePrompt
        _state.update {
            it.copy(
                manualDialogOpen = false,
                fromCorePrompt = false,
                startProxyOnSuccess = false,
                busy = false,
                authError = null,
            )
        }
        if (wasCorePrompt) {
            session.cancelVkAuth()
        }
    }

    fun clearInputError() {
        _state.update { it.copy(authError = null) }
    }

    /**
     * Верифицирует куки через `login.vk.ru/?act=web_token`, получает имя профиля
     * и только после подтверждения сохраняет сессию в ядро.
     *
     * [manual] == false - фоновая автопроверка из WebView: при отказе не показываем
     * ошибку, давая пользователю спокойно завершить вход.
     */
    fun submitSession(cookies: String, userAgent: String = "", manual: Boolean = true) {
        if (_state.value.busy) return
        val parsed = VkSessionVerifier.parseSessionInput(cookies, userAgent)
        if (parsed == null) {
            if (manual) {
                haptics.perform(HapticEvent.ERROR)
                _state.update { it.copy(authError = VkAuthError.InvalidFormat) }
            }
            return
        }

        syncJob?.cancel()
        syncJob = null
        _state.update { it.copy(busy = true, authError = null) }
        verifyJob?.cancel()
        verifyJob = viewModelScope.launch {
            val preferPhysical = store.status.value.let {
                it.tunnelUp && (it.authRequired || it.phase == ProxyPhase.AuthRequired)
            }
            when (val res = verifier.verify(cookies, userAgent, preferPhysicalNetwork = preferPhysical)) {
                is VkVerifyResult.Verified -> {
                    val saved = session.setVkSession(res.cookies, res.userAgent)
                    if (saved.isSuccess) {
                        lastProfileSyncAt = elapsedRealtimeMs()
                        profiles.setProfile(res.profile)
                        haptics.perform(HapticEvent.SUCCESS)
                        val shouldStart = _state.value.startProxyOnSuccess
                        _state.update {
                            it.copy(
                                sessionActive = true,
                                profile = res.profile,
                                sheetOpen = false,
                                webViewOpen = false,
                                manualDialogOpen = false,
                                fromCorePrompt = false,
                                startProxyOnSuccess = false,
                                busy = false,
                                authError = null,
                            )
                        }
                        if (shouldStart && !store.status.value.busy) {
                            _startAfterAuth.trySend(Unit)
                        }
                    } else {
                        if (manual) haptics.perform(HapticEvent.ERROR)
                        _state.update {
                            it.copy(
                                busy = false,
                                authError = if (manual) VkAuthError.InvalidFormat else null,
                            )
                        }
                    }
                }
                VkVerifyResult.Rejected -> {
                    if (manual) haptics.perform(HapticEvent.ERROR)
                    _state.update {
                        it.copy(
                            busy = false,
                            authError = if (manual) VkAuthError.NotAuthorized else null,
                        )
                    }
                }
                is VkVerifyResult.NetworkError -> {
                    if (manual) haptics.perform(HapticEvent.ERROR)
                    _state.update {
                        it.copy(
                            busy = false,
                            authError = if (manual) VkAuthError.Network else null,
                        )
                    }
                }
            }
        }
    }

    fun clearSession() {
        if (_state.value.busy) return
        syncJob?.cancel()
        syncJob = null
        verifyJob?.cancel()
        verifyJob = null
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            lastProfileSyncAt = 0L
            session.clearVkSession()
            verifier.clearCachedAvatar()
            profiles.clearProfile()
            clearWebCookies()
            _state.update {
                it.copy(
                    busy = false,
                    sessionActive = false,
                    profile = VkAccountProfile(),
                )
            }
        }
    }
}

private const val PROFILE_RESYNC_COOLDOWN_MS = 30_000L
