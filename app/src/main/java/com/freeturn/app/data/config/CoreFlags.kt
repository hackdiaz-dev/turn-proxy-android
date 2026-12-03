package com.freeturn.app.data.config

import java.security.SecureRandom

private val HEX_DIGITS = "0123456789abcdef".toCharArray()

internal fun ByteArray.toHex(): String {
    val out = CharArray(size * 2)
    for (i in indices) {
        val v = this[i].toInt() and 0xFF
        out[i * 2] = HEX_DIGITS[v ushr 4]
        out[i * 2 + 1] = HEX_DIGITS[v and 0x0F]
    }
    return String(out)
}

object DnsMode {
    const val AUTO = "auto"
    const val PLAIN = "plain"
    const val DOH = "doh"
    val VALUES = listOf(AUTO, PLAIN, DOH)
}

object Provider {
    // Через TURN-реле звонков. "vk" - wire-значение ядра (config.ClientJSON, freeturn://).
    const val RELAY = "vk"
    /** Без реле: DTLS+OBF прямо на peer; не спасает, если IP VPS недоступен. */
    const val DIRECT = "direct"
    val VALUES = listOf(RELAY, DIRECT)
}

/**
 * Сервис звонков, через TURN-реле которого идёт режим [Provider.RELAY]
 * (`providerOrigin` в config.ClientJSON = `-provider-origin` ядра).
 * VK требует веб-сессию аккаунта, OK входит в звонок гостем.
 */
object ProviderOrigin {
    const val VK = "vk.ru"
    const val OK = "ok.ru"
    val VALUES = listOf(VK, OK)

    /** По умолчанию - VK, как до поддержки OK. */
    const val DEFAULT = VK

    /** Конфиги до поддержки OK были только VK: пустое и незнакомое значение - VK. */
    fun normalize(raw: String?): String = if (raw == OK) OK else VK

    private val VK_HOSTS = listOf("vk.ru", "vk.com")
    private val OK_HOSTS = listOf("ok.ru", "odnoklassniki.ru")

    /**
     * Хост ссылки на звонок: разбор URI, а не поиск подстроки. Ссылка без схемы
     * читается как `host/path`. null - не URL (например, голый код звонка).
     */
    fun hostOf(raw: String): String? {
        val s = raw.trim()
        if (s.isEmpty() || s.any { it.isWhitespace() }) return null
        val uri = runCatching { java.net.URI(if ("://" in s) s else "https://$s") }.getOrNull()
            ?: return null
        if (uri.scheme?.lowercase() !in setOf("https", "http")) return null
        val host = uri.host?.lowercase()?.trimEnd('.') ?: return null
        // У кода звонка нет точек; у домена - есть.
        return host.takeIf { '.' in it }
    }

    /** Сервис по домену ссылки: точное совпадение хоста или поддомен. null - не VK и не OK. */
    fun fromLink(raw: String): String? {
        val host = hostOf(raw) ?: return null
        fun matches(hosts: List<String>) = hosts.any { host == it || host.endsWith(".$it") }
        return when {
            matches(VK_HOSTS) -> VK
            matches(OK_HOSTS) -> OK
            else -> null
        }
    }

    /** Ссылка с доменом, но не VK и не OK - такую ядро не обслужит. */
    fun isForeignLink(raw: String): Boolean = hostOf(raw) != null && fromLink(raw) == null
}

object ObfProfile {
    const val NONE = "none"
    const val RTPOPUS = "rtpopus"
    const val RTPOPUS2 = "rtpopus2"
    const val RTPOPUS3 = "rtpopus3"
    val VALUES = listOf(NONE, RTPOPUS, RTPOPUS2, RTPOPUS3)

    // Пейсинг (-obf-timing), мс. 20 = ptime Opus, эталон для мимикрии; выше 60 поток
    // уже не похож на живой звонок и упирается в потолок ~1 пакет на интервал.
    const val TIMING_OFF = 0
    const val TIMING_MAX = 60
    const val TIMING_STEP = 5

    private val KEY_REGEX = Regex("^[0-9a-fA-F]{64}$")

    fun isValidKey(key: String): Boolean = key.matches(KEY_REGEX)

    fun generateKey(): String =
        ByteArray(32).also { SecureRandom().nextBytes(it) }.toHex()
}

// Ядро не принимает IPv6-адреса в скобках.
object HostPort {
    private val REGEX = Regex("""^[\w.\-]+:\d{1,5}$""")

    fun isValid(value: String): Boolean =
        value.matches(REGEX) && value.substringAfterLast(":").toInt() in 1..65535
}

object ClientId {
    private val ID_REGEX = Regex("^[0-9a-f]{32}$")

    fun isValid(id: String): Boolean = id.matches(ID_REGEX)

    fun generate(): String =
        ByteArray(16).also { SecureRandom().nextBytes(it) }.toHex()
}

/** Режим проброса (-mode): udp - датаграммы WireGuard, tcp - поток Xray/sing-box. */
object ProxyMode {
    const val UDP = "udp"
    const val TCP = "tcp"
    val VALUES = listOf(UDP, TCP)
}

object TunnelTransport {
    const val NONE = "none"
    const val WIREGUARD = "wireguard"
    const val DEFAULT_TUNNEL_NAME = "freeturn-wg"
    val VALUES = listOf(NONE, WIREGUARD)
}

object SplitTunnelMode {
    const val ALL = "all"
    const val INCLUDE = "include"
    const val EXCLUDE = "exclude"
    val VALUES = listOf(ALL, INCLUDE, EXCLUDE)
}
