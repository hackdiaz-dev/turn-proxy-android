package com.freeturn.app.data.config

/** Ссылка сервиса [origin]; у VK и OK свои ссылки, они не смешиваются. */
fun ClientConfig.callLinkFor(origin: String): String =
    (if (origin == ProviderOrigin.OK) okCallLink else callLink).trim()

/** Ссылка выбранного сервиса - её видит UI и получает ядро. */
fun ClientConfig.activeCallLink(): String = callLinkFor(providerOrigin)

/** Заменяет ссылку сервиса [origin], не трогая ссылку другого сервиса. */
fun ClientConfig.withCallLink(origin: String, link: String): ClientConfig =
    if (origin == ProviderOrigin.OK) copy(okCallLink = link.trim()) else copy(callLink = link.trim())

/** Аккаунт VK нужен только реле VK; OK и direct обходятся без него. */
val ClientConfig.needsVkAccount: Boolean
    get() = provider == Provider.RELAY && providerOrigin == ProviderOrigin.VK

data class ClientConfig(
    val serverAddress: String = "",
    /** Ссылка VK. */
    val callLink: String = "",
    val provider: String = Provider.RELAY,
    /** Сервис реле ([ProviderOrigin]); имеет смысл только при [Provider.RELAY]. */
    val providerOrigin: String = ProviderOrigin.DEFAULT,
    /** Ссылка OK Calls. */
    val okCallLink: String = "",
    val threads: Int = DEFAULT_THREADS,
    val streamsPerCred: Int = DEFAULT_STREAMS_PER_CRED,
    val useUdp: Boolean = false,
    val bond: Boolean = false,
    val localPort: String = DEFAULT_LOCAL_PORT,
    val debugMode: Boolean = false,
    val useCarrierDns: Boolean = true,
    val dnsMode: String = DnsMode.AUTO,
    val customDns: String = "",
    val syncServerSwitches: Boolean = true,
    val magicSwitch: Boolean = false,
    val magicTurn: String = "",
    val tunnelTransport: String = TunnelTransport.NONE,
    val wireGuardConfig: String = "",
    val wireGuardTunnelName: String = TunnelTransport.DEFAULT_TUNNEL_NAME,
    val splitTunnelMode: String = SplitTunnelMode.EXCLUDE,
    /**
     * Package-имена для include/exclude (разделители: запятая/пробел/перенос строки).
     * Пустой в exclude-режиме = дефолтный список рос-сервисов (см. [splitTunnelSelection]).
     */
    val splitTunnelApps: String = "",
    /** true - правила берутся из общего набора (AppPreferences.splitSharedFlow). */
    val splitTunnelShared: Boolean = false,
    val logsEnabled: Boolean = true,
    val clientId: String = ""
) {
    val wireGuardActive: Boolean
        get() = tunnelTransport == TunnelTransport.WIREGUARD && wireGuardConfig.isNotBlank()

    companion object {
        const val DEFAULT_LOCAL_PORT = "127.0.0.1:9000"
        const val DEFAULT_THREADS = 12
        // Без реле нет лимитов на аллокацию: второй поток только делит очередь и добавляет handshake.
        const val DIRECT_THREADS = 1
        const val DEFAULT_STREAMS_PER_CRED = 12
        // Не настройка, а константа транспорта: WG идёт поверх TURN (STUN-обёртка +
        // UDP + IP), дефолтные 1420 фрагментируются. 1280 - минимум IPv6, живёт везде.
        // Серверная сторона держит то же значение (install.sh, WG_MTU).
        const val WG_MTU = 1280
    }
}
