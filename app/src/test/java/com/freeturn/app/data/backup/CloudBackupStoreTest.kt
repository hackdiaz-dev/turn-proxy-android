package com.freeturn.app.data.backup

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CloudBackupStoreTest {
    @get:Rule
    val dir = TemporaryFolder()

    private val noBackup by lazy { dir.newFolder("no_backup") }
    private val files by lazy { dir.newFolder("files") }
    private fun store() = CloudBackupStore(noBackup, files)

    @Test
    fun `disabled by default and sends nothing`() = runTest {
        val store = store()
        assertFalse(store.enabled.value)
        assertFalse(store.restorePending.value)
        assertNull(store.prepareTransfer { error("must not encrypt") })
    }

    @Test
    fun `settings survive restart and password is not stored`() {
        store().enable("test-password", includeVkCookies = true, includeSshCredentials = false)

        val config = store().config()!!
        assertTrue(config.includeVkCookies)
        assertFalse(config.includeSshCredentials)
        assertEquals(32, config.key.bytes.size)
        assertFalse(noBackup.listFiles()!!.single().readText().contains("test-password"))

        store().disable()
        assertNull(store().config())
    }

    @Test
    fun `sends a fresh snapshot and removes it afterwards`() = runTest {
        val store = store()
        store.enable("test-password", includeVkCookies = false, includeSshCredentials = false)

        val sent = store.prepareTransfer { byteArrayOf(1, 2, 3) }!!
        assertArrayEquals(byteArrayOf(1, 2, 3), sent.readBytes())
        store.finishTransfer()
        assertFalse(sent.exists())
    }

    @Test
    fun `restored file waits for password and is sent back until decided`() = runTest {
        val store = store()
        store.transferFile.parentFile!!.mkdirs()
        store.transferFile.writeBytes(byteArrayOf(7, 7))
        store.adoptRestored()

        assertTrue(store.restorePending.value)
        assertArrayEquals(byteArrayOf(7, 7), store.readPending())
        val sent = store.prepareTransfer { error("must not overwrite the restored copy") }!!
        assertArrayEquals(byteArrayOf(7, 7), sent.readBytes())
        store.finishTransfer()

        store.discardPending()
        assertFalse(store().restorePending.value)
    }
}
