package com.freeturn.app.data.backup

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.bouncycastle.util.encoders.Base64
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * Состояние бэкапа в Google/Seedvault на диске:
 * - настройка (noBackup): есть файл - бэкап разрешён. Пароль не хранится, только ключ из него;
 * - [transferFile]: единственный файл профиля, который уходит в системный бэкап; сюда же
 *   система кладёт его при восстановлении;
 * - ожидающая копия (noBackup): восстановленная, но ещё не расшифрованная паролем.
 */
class CloudBackupStore(noBackupDir: File, filesDir: File) {

    class Config(
        val key: BackupCrypto.Key,
        val includeVkCookies: Boolean,
        val includeSshCredentials: Boolean
    )

    private val configFile = File(noBackupDir, "cloud_backup.json")
    private val pendingFile = File(noBackupDir, "cloud_restore.ftbackup")
    val transferFile = File(File(filesDir, "cloud_backup"), "profile.ftbackup")

    private val _enabled = MutableStateFlow(configFile.isFile)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _restorePending = MutableStateFlow(pendingFile.isFile)
    val restorePending: StateFlow<Boolean> = _restorePending.asStateFlow()

    init {
        // Страховка, если система восстановила файл, но не позвала onRestoreFinished.
        if (!configFile.isFile) adoptRestored()
    }

    /** Тяжёлый вызов (PBKDF2) - не с главного потока. */
    fun enable(password: String, includeVkCookies: Boolean, includeSshCredentials: Boolean) {
        val key = BackupCrypto.newKey(password)
        val json = JSONObject()
            .put("salt", Base64.toBase64String(key.salt))
            .put("iter", key.iterations)
            .put("key", Base64.toBase64String(key.bytes))
            .put("vkCookies", includeVkCookies)
            .put("sshCredentials", includeSshCredentials)
        write(configFile, json.toString().toByteArray(Charsets.UTF_8))
        _enabled.value = true
    }

    fun disable() {
        configFile.delete()
        transferFile.delete()
        _enabled.value = false
    }

    /** null - бэкап выключен. Повреждённая настройка - ошибка, а не "выключено". */
    fun config(): Config? {
        if (!configFile.isFile) return null
        val o = JSONObject(configFile.readText())
        return Config(
            key = BackupCrypto.Key(
                salt = Base64.decode(o.getString("salt")),
                iterations = o.getInt("iter"),
                bytes = Base64.decode(o.getString("key"))
            ),
            includeVkCookies = o.getBoolean("vkCookies"),
            includeSshCredentials = o.getBoolean("sshCredentials")
        )
    }

    /**
     * Готовит [transferFile] к отправке; null - отправлять нечего. Пока восстановленная
     * копия ждёт решения, отправляется она же: иначе пустой профиль затёр бы её в облаке.
     */
    suspend fun prepareTransfer(encryptProfile: suspend (Config) -> ByteArray): File? {
        val bytes = if (pendingFile.isFile) {
            pendingFile.readBytes()
        } else {
            encryptProfile(config() ?: return null)
        }
        write(transferFile, bytes)
        return transferFile
    }

    fun finishTransfer() {
        transferFile.delete()
    }

    /** Переносит восстановленный файл туда, где его не затронет следующий бэкап. */
    fun adoptRestored() {
        if (!transferFile.isFile) return
        write(pendingFile, transferFile.readBytes())
        transferFile.delete()
        _restorePending.value = true
    }

    fun readPending(): ByteArray = pendingFile.readBytes()

    fun discardPending() {
        pendingFile.delete()
        _restorePending.value = false
    }

    // Через временный файл: оборванная запись не должна оставить половину.
    private fun write(target: File, bytes: ByteArray) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(target)) throw IOException("cannot replace ${target.name}")
    }
}
