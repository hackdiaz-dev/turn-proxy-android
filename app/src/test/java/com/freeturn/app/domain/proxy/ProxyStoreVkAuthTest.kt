package com.freeturn.app.domain.proxy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProxyStoreVkAuthTest {

    @Test
    fun requestVkAuthIncrementsPromptIdAndClearsActiveSessionFlag() {
        val store = ProxyStore()
        store.setVkSessionActive(true)
        store.setPhase(1L, ProxyPhase.AuthRequired, active = 0, total = 12)

        store.requestVkAuth()

        val status = store.status.value
        assertTrue(status.authRequired)
        assertTrue(status.authPromptId > 0)
        assertFalse(store.vkSessionActive.value)
    }

    @Test
    fun dismissVkAuthPromptClearsFlagWithoutResettingPromptId() {
        val store = ProxyStore()
        store.requestVkAuth()
        val promptId = store.status.value.authPromptId

        store.dismissVkAuthPrompt()

        val status = store.status.value
        assertFalse(status.authRequired)
        assertEquals(promptId, status.authPromptId)
    }

    @Test
    fun movingOutOfAuthRequiredClearsAuthFlag() {
        val store = ProxyStore()
        store.setPhase(1L, ProxyPhase.AuthRequired, active = 0, total = 12)
        store.requestVkAuth()
        assertTrue(store.status.value.authRequired)

        store.setPhase(1L, ProxyPhase.Connecting, active = 1, total = 12)

        assertFalse(store.status.value.authRequired)
        assertEquals(ProxyPhase.Connecting, store.status.value.phase)
    }

    @Test
    fun repeatedRequestsGenerateDistinctPromptIds() {
        val store = ProxyStore()
        store.requestVkAuth()
        val first = store.status.value.authPromptId
        store.dismissVkAuthPrompt()
        store.requestVkAuth()
        val second = store.status.value.authPromptId

        assertTrue(second > first)
        assertTrue(store.status.value.authRequired)
    }
}
