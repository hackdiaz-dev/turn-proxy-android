package com.freeturn.app.viewmodel.proxy

import com.freeturn.app.domain.proxy.ProxyPhase
import com.freeturn.app.domain.proxy.ProxyStore
import com.freeturn.app.domain.proxy.VkAccountProfile
import com.freeturn.app.domain.proxy.VkVerifier
import com.freeturn.app.domain.proxy.VkVerifyResult
import com.freeturn.app.viewmodel.HapticEvent
import com.freeturn.app.viewmodel.Haptics
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VkAuthViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var store: ProxyStore
    private lateinit var profiles: FakeVkProfileStorage
    private lateinit var session: FakeVkSessionBridge
    private lateinit var verifier: FakeVkVerifier
    private val hapticsEvents = mutableListOf<HapticEvent>()
    private var webCookiesClearedCount = 0
    private var nowMs = 1_000L

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        store = ProxyStore()
        profiles = FakeVkProfileStorage()
        session = FakeVkSessionBridge(store)
        verifier = FakeVkVerifier()
        hapticsEvents.clear()
        webCookiesClearedCount = 0
        nowMs = 1_000L
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel() = VkAuthViewModel(
        profiles = profiles,
        session = session,
        store = store,
        verifier = verifier,
        haptics = Haptics { hapticsEvents += it },
        clearWebCookies = { webCookiesClearedCount++ },
        avatarFileExists = { false },
        elapsedRealtimeMs = { nowMs },
    )

    @Test
    fun proactiveLoginStartsProxyAfterSuccessfulVerification() = runTest(testDispatcher) {
        val profile = VkAccountProfile(displayName = "Иван", screenName = "ivan", userId = 10L)
        verifier.nextResult = VkVerifyResult.Verified(
            cookies = "remixsid=valid_session_123456",
            userAgent = "UA/1.0",
            profile = profile,
        )
        val vm = createViewModel()
        advanceUntilIdle()

        vm.openWebLogin(startProxyOnSuccess = true)
        assertTrue(vm.state.value.webViewOpen)
        assertTrue(vm.state.value.startProxyOnSuccess)

        vm.submitSession("remixsid=valid_session_123456", userAgent = "UA/1.0", manual = true)
        advanceUntilIdle()

        val state = vm.state.value
        assertTrue(state.sessionActive)
        assertEquals(profile, state.profile)
        assertFalse(state.webViewOpen)
        assertFalse(state.busy)
        assertNull(state.authError)
        assertEquals(listOf(HapticEvent.SUCCESS), hapticsEvents)
        assertEquals(Unit, vm.startAfterAuth.first())
    }

    @Test
    fun corePromptOpensWebViewAndCancelsOnDismiss() = runTest(testDispatcher) {
        profiles.flow.value = VkAccountProfile(displayName = "Old", userId = 1L)
        val vm = createViewModel()
        advanceUntilIdle()

        store.setPhase(1L, ProxyPhase.AuthRequired, active = 0, total = 4)
        store.requestVkAuth()
        advanceUntilIdle()

        val prompted = vm.state.value
        assertTrue(prompted.webViewOpen)
        assertTrue(prompted.fromCorePrompt)
        assertTrue(verifier.clearAvatarCount >= 1)
        assertEquals(VkAccountProfile(), profiles.flow.value)

        vm.dismissWebLogin()
        advanceUntilIdle()

        assertFalse(vm.state.value.webViewOpen)
        assertFalse(vm.state.value.fromCorePrompt)
        assertEquals(1, session.cancelAuthCount)
    }

    @Test
    fun dismissWebLoginCancelsInFlightVerificationWithoutSavingSession() = runTest(testDispatcher) {
        val gate = CompletableDeferred<VkVerifyResult>()
        verifier.deferredResult = gate
        val vm = createViewModel()
        advanceUntilIdle()

        vm.openWebLogin(startProxyOnSuccess = true)
        vm.submitSession("remixsid=valid_session_123456", manual = true)
        advanceUntilIdle()
        assertTrue(vm.state.value.busy)

        vm.dismissWebLogin()
        gate.complete(
            VkVerifyResult.Verified(
                cookies = "remixsid=valid_session_123456",
                userAgent = "",
                profile = VkAccountProfile(displayName = "Late", userId = 7L),
            )
        )
        advanceUntilIdle()

        assertFalse(vm.state.value.sessionActive)
        assertFalse(vm.state.value.busy)
        assertEquals(0, session.setSessionCount)
        assertTrue(hapticsEvents.isEmpty())
    }

    @Test
    fun rejectedSessionSetsErrorOnlyForManualSubmission() = runTest(testDispatcher) {
        verifier.nextResult = VkVerifyResult.Rejected
        val vm = createViewModel()
        advanceUntilIdle()

        vm.submitSession("remixsid=expired_token_123456", manual = false)
        advanceUntilIdle()
        assertNull(vm.state.value.authError)
        assertTrue(hapticsEvents.isEmpty())

        vm.submitSession("remixsid=expired_token_123456", manual = true)
        advanceUntilIdle()
        assertEquals(VkAuthError.NotAuthorized, vm.state.value.authError)
        assertEquals(listOf(HapticEvent.ERROR), hapticsEvents)
    }

    @Test
    fun clearSessionClearsEngineAvatarProfileAndWebCookies() = runTest(testDispatcher) {
        session.hasSession = true
        session.storedCookies = "remixsid=valid_session_123456"
        store.setVkSessionActive(true)
        profiles.flow.value = VkAccountProfile(displayName = "Иван", userId = 10L)

        val vm = createViewModel()
        advanceUntilIdle()

        vm.clearSession()
        advanceUntilIdle()

        assertFalse(vm.state.value.sessionActive)
        assertEquals(VkAccountProfile(), vm.state.value.profile)
        assertEquals(1, session.clearSessionCount)
        assertTrue(verifier.clearAvatarCount >= 1)
        assertEquals(1, webCookiesClearedCount)
    }

    private class FakeVkProfileStorage : VkProfileStorage {
        val flow = MutableStateFlow(VkAccountProfile())
        override val profileFlow: Flow<VkAccountProfile> = flow
        override suspend fun setProfile(profile: VkAccountProfile) {
            flow.value = profile
        }
        override suspend fun clearProfile() {
            flow.value = VkAccountProfile()
        }
    }

    private class FakeVkSessionBridge(private val store: ProxyStore) : VkSessionBridge {
        var hasSession = false
        var storedCookies = ""
        var setSessionCount = 0
        var clearSessionCount = 0
        var cancelAuthCount = 0

        override suspend fun refreshVkSession(): Boolean {
            store.setVkSessionActive(hasSession)
            return hasSession
        }

        override suspend fun getVkCookies(): String = storedCookies

        override suspend fun setVkSession(cookies: String, userAgent: String): Result<Unit> {
            setSessionCount++
            hasSession = true
            storedCookies = cookies
            store.setVkSessionActive(true)
            store.dismissVkAuthPrompt()
            return Result.success(Unit)
        }

        override suspend fun clearVkSession(): Result<Unit> {
            clearSessionCount++
            hasSession = false
            storedCookies = ""
            store.setVkSessionActive(false)
            return Result.success(Unit)
        }

        override fun cancelVkAuth() {
            cancelAuthCount++
            store.dismissVkAuthPrompt()
        }
    }

    private class FakeVkVerifier : VkVerifier {
        var nextResult: VkVerifyResult = VkVerifyResult.Rejected
        var deferredResult: CompletableDeferred<VkVerifyResult>? = null
        var clearAvatarCount = 0

        override suspend fun verify(
            rawInput: String,
            userAgent: String,
            preferPhysicalNetwork: Boolean,
        ): VkVerifyResult = deferredResult?.await() ?: nextResult

        override suspend fun clearCachedAvatar() {
            clearAvatarCount++
        }
    }
}
