package com.freeturn.app.service

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.app.backup.FullBackupDataOutput
import android.os.ParcelFileDescriptor
import com.freeturn.app.data.AppPreferences
import com.freeturn.app.data.backup.CloudBackupStore
import com.freeturn.app.domain.backup.BackupManager
import com.freeturn.core.mobile.Mobile
import kotlinx.coroutines.runBlocking
import java.io.File

/**
 * Системный бэкап (Google, Seedvault, перенос между устройствами). Наружу уходят только
 * язык интерфейса и - если пользователь разрешил - профиль, зашифрованный его паролем.
 *
 * Koin здесь не используется: в restricted-режиме класс [com.freeturn.app.App] не создаётся.
 */
class ProfileBackupAgent : BackupAgent() {

    private val store by lazy { CloudBackupStore(noBackupFilesDir, filesDir) }

    // super не зовём: он отправил бы все файлы приложения, включая данные WebView.
    override fun onFullBackup(data: FullBackupDataOutput) {
        // Сначала снимок: если он не получился, бэкап падает целиком и прошлая копия цела.
        val profile = runBlocking { store.prepareTransfer(::encryptProfile) }
        try {
            val locale = File(File(dataDir, "shared_prefs"), "app_locale.xml")
            if (locale.isFile) fullBackupFile(locale, data)
            profile?.let { fullBackupFile(it, data) }
        } finally {
            store.finishTransfer()
        }
    }

    override fun onRestoreFinished() {
        store.adoptRestored()
    }

    private suspend fun encryptProfile(config: CloudBackupStore.Config): ByteArray =
        BackupManager(AppPreferences(this)).export(
            key = config.key,
            includeSshCredentials = config.includeSshCredentials,
            vkCookies = if (config.includeVkCookies) vkCookies() else null
        )

    private fun vkCookies(): String? = runCatching {
        Mobile.setStateDir(noBackupFilesDir.absolutePath)
        Mobile.getVKCookies()
    }.getOrNull()

    // Key-value бэкап не используется (fullBackupOnly), но методы обязательны.
    override fun onBackup(
        oldState: ParcelFileDescriptor?,
        data: BackupDataOutput?,
        newState: ParcelFileDescriptor?
    ) = Unit

    override fun onRestore(
        data: BackupDataInput?,
        appVersionCode: Int,
        newState: ParcelFileDescriptor?
    ) = Unit
}
