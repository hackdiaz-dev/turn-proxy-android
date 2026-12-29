package com.freeturn.app.data.backup

import com.freeturn.app.data.config.SshConfig
import com.freeturn.app.data.server.Server
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsBackupTest {
    private val passwordSsh = SshConfig(
        ip = "example.invalid",
        username = "test-user",
        password = "test-ssh-password",
        sudoPassword = "test-sudo-password"
    )
    private val keySsh = passwordSsh.copy(
        authType = SshConfig.AUTH_SSH_KEY,
        sshKey = "test-private-key"
    )
    private val backup = BackupData(
        servers = listOf(Server(name = "Password", ssh = passwordSsh), Server(name = "Key", ssh = keySsh)),
        activeId = null,
        ownClientId = "0".repeat(32),
        dynamicTheme = true,
        nerdMode = true,
        privacyMode = false,
        seasonalDecor = true,
        restartServerOnSwitch = false,
        autoConnect = false,
        hotspotProxy = false,
        suppressUpdatePrompt = false,
        suppressTgPrompt = false
    )

    @Test
    fun `export without opt-ins omits SSH credentials and VK session`() {
        val json = SettingsBackup.encode(backup.forExport(false, null))
        assertFalse(json.contains("vkCookies"))
        assertFalse(json.contains(passwordSsh.username))
        assertFalse(json.contains(passwordSsh.password))
        assertFalse(json.contains(passwordSsh.sudoPassword))
        assertFalse(json.contains(keySsh.sshKey))
        val restored = SettingsBackup.decode(json)
        assertNull(restored.vkCookies)
        assertEquals(passwordSsh.ip, restored.servers.first().ssh.ip)
        assertEquals("", restored.servers.first().ssh.username)
    }

    @Test
    fun `opt-ins round trip cookies and password authentication only`() {
        val cookies = "test=fixture-only"
        val json = SettingsBackup.encode(backup.forExport(true, cookies))
        val restored = SettingsBackup.decode(json)

        assertEquals(cookies, restored.vkCookies)
        assertEquals(passwordSsh.copy(sudoPassword = ""), restored.servers[0].ssh)
        assertEquals(
            keySsh.copy(username = "", password = "", sshKey = "", sudoPassword = ""),
            restored.servers[1].ssh
        )
        assertNull(SettingsBackup.decode(SettingsBackup.encode(backup)).vkCookies)
    }
}
