package com.freeturn.app.data.backup

import com.freeturn.app.data.config.ThemeMode
import com.freeturn.app.data.config.ClientId
import com.freeturn.app.data.config.SshConfig
import com.freeturn.app.data.server.Server
import com.freeturn.app.data.server.ServerJson
import org.json.JSONArray
import org.json.JSONObject

/** Содержимое бэкапа: профили + активный + личность устройства + интерфейсные тоггл-настройки. */
data class BackupData(
    val servers: List<Server>,
    val activeId: String?,
    // Постоянный client-id устройства (allowlist на сервере). Без него restore на новом
    // девайсе даёт свежий cid -> сервер отклоняет подключение, поэтому поле обязательное.
    val ownClientId: String,
    val dynamicTheme: Boolean,
    val nerdMode: Boolean,
    val privacyMode: Boolean,
    val seasonalDecor: Boolean,
    val restartServerOnSwitch: Boolean,
    val autoConnect: Boolean,
    val hotspotProxy: Boolean,
    val suppressUpdatePrompt: Boolean,
    val suppressTgPrompt: Boolean,
    val splitSharedMode: String? = null,
    val splitSharedApps: String = "",
    val themeMode: String = ThemeMode.SYSTEM,
    val amoled: Boolean = false,
    val notificationSpeed: Boolean = false,
    val vkCookies: String? = null
) {
    internal fun forExport(includeSshCredentials: Boolean, cookies: String?): BackupData = copy(
        servers = servers.map { server ->
            val ssh = server.ssh
            val includePassword = includeSshCredentials && ssh.authType == SshConfig.AUTH_PASSWORD
            server.copy(
                ssh = ssh.copy(
                    username = ssh.username.takeIf { includePassword }.orEmpty(),
                    password = ssh.password.takeIf { includePassword }.orEmpty(),
                    sshKey = "",
                    sudoPassword = ""
                )
            )
        },
        vkCookies = cookies?.takeIf { it.isNotBlank() }
    )
}

/** Сериализация [BackupData] в JSON (серверы - через тот же [ServerJson], что и в DataStore). */
object SettingsBackup {
    private const val FORMAT_VERSION = 5

    fun encode(data: BackupData): String = JSONObject().apply {
        put("v", FORMAT_VERSION)
        put("servers", JSONArray(ServerJson.encodeList(data.servers)))
        data.activeId?.let { put("activeId", it) }
        put("ownClientId", data.ownClientId)
        put("dynamicTheme", data.dynamicTheme)
        put("nerdMode", data.nerdMode)
        put("privacyMode", data.privacyMode)
        put("seasonalDecor", data.seasonalDecor)
        put("restartServerOnSwitch", data.restartServerOnSwitch)
        put("autoConnect", data.autoConnect)
        put("hotspotProxy", data.hotspotProxy)
        put("suppressUpdatePrompt", data.suppressUpdatePrompt)
        put("suppressTgPrompt", data.suppressTgPrompt)
        data.splitSharedMode?.let {
            put("splitSharedMode", it)
            put("splitSharedApps", data.splitSharedApps)
        }
        put("themeMode", data.themeMode)
        put("amoled", data.amoled)
        put("notificationSpeed", data.notificationSpeed)
        data.vkCookies?.let { put("vkCookies", it) }
    }.toString()

    fun decode(json: String): BackupData {
        val o = try {
            JSONObject(json)
        } catch (_: Exception) {
            throw BackupCrypto.FormatException("bad payload")
        }
        // Restore сначала чистит профиль: битый список дал бы "восстановлено 0" на пустом месте.
        val servers = o.optJSONArray("servers")
            ?.let { ServerJson.decodeListOrNull(it.toString()) }
            ?: throw BackupCrypto.FormatException("bad servers")
        // Битый/отсутствующий cid валим здесь, до затирания профиля: применить такой бэкап -
        // значит подменить личность на чужую и получить обрыв на allowlist.
        val cid = o.optString("ownClientId")
        if (!ClientId.isValid(cid)) throw BackupCrypto.FormatException("bad client id")
        return BackupData(
            servers = servers,
            activeId = o.optString("activeId").takeIf { it.isNotBlank() },
            ownClientId = cid,
            dynamicTheme = o.optBoolean("dynamicTheme", true),
            nerdMode = o.optBoolean("nerdMode", true),
            privacyMode = o.optBoolean("privacyMode", false),
            seasonalDecor = o.optBoolean("seasonalDecor", true),
            restartServerOnSwitch = o.optBoolean("restartServerOnSwitch", false),
            autoConnect = o.optBoolean("autoConnect", false),
            hotspotProxy = o.optBoolean("hotspotProxy", false),
            suppressUpdatePrompt = o.optBoolean("suppressUpdatePrompt", false),
            suppressTgPrompt = o.optBoolean("suppressTgPrompt", false),
            splitSharedMode = o.optString("splitSharedMode").takeIf { it.isNotBlank() },
            splitSharedApps = o.optString("splitSharedApps"),
            themeMode = ThemeMode.normalize(o.optString("themeMode")),
            amoled = o.optBoolean("amoled", false),
            notificationSpeed = o.optBoolean("notificationSpeed", false),
            vkCookies = (o.opt("vkCookies") as? String)?.takeIf { it.isNotBlank() }
        )
    }
}
