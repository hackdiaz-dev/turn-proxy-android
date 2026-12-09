package com.freeturn.app.data.config

import java.net.URI

internal fun isWorkspaceCallLink(link: String): Boolean = runCatching {
    val uri = URI(link.trim())
    uri.scheme == "https" && uri.host.equals("calls.myteam.mail.ru", ignoreCase = true)
}.getOrDefault(false)

private val workspaceJoinPath = Regex("/join/[A-Za-z0-9_-]+")

internal fun workspaceCallKey(link: String): String? = runCatching {
    val uri = URI(link.trim())
    uri.path?.takeIf {
        uri.scheme == "https" && uri.rawAuthority.equals("calls.myteam.mail.ru", ignoreCase = true) &&
            workspaceJoinPath.matches(it)
    }
}.getOrNull()

private fun normalizeWorkspaceLinks(links: List<String>): List<String> =
    links.asSequence().mapNotNull(::workspaceCallKey).distinct().take(ClientConfig.MAX_CALLS)
        .map { "https://calls.myteam.mail.ru$it" }.toList()

data class ClientConfig(
    val serverAddress: String = "",
    val callLink: String = "",
    val provider: String = Provider.RELAY,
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
    val clientId: String = "",
    // Empty in older profiles: infer the initial selection from the saved link.
    val relaySource: String = "",
    val otherRelayCallLink: String = "",
    val workspaceExtraLinks: List<String> = emptyList(),
    val vkCallCount: Int = 1
) {
    val usesWorkspace: Boolean
        get() = provider == Provider.RELAY && workspaceSelected

    private val workspaceSelected: Boolean
        get() = relaySource == "workspace" ||
            (relaySource.isBlank() && isWorkspaceCallLink(callLink))

    fun selectWorkspace(selected: Boolean): ClientConfig {
        val source = if (selected) "workspace" else "vk"
        return if (selected == workspaceSelected) copy(relaySource = source)
        else copy(relaySource = source, callLink = otherRelayCallLink, otherRelayCallLink = callLink)
    }

    fun withCallLink(link: String): ClientConfig {
        val trimmed = link.trim()
        val target = if (trimmed.isBlank()) this else selectWorkspace(isWorkspaceCallLink(trimmed))
        return target.copy(callLink = trimmed)
    }

    val relayCallLinks: List<String>
        get() = if (usesWorkspace) {
            normalizeWorkspaceLinks(listOf(callLink) + workspaceExtraLinks)
        } else {
            listOfNotNull(callLink.trim().takeIf(String::isNotEmpty))
        }

    fun withWorkspaceCallLinks(links: List<String>): ClientConfig {
        // The core uses only the invite path and splits its input on commas.
        val clean = normalizeWorkspaceLinks(links)
        return selectWorkspace(true).copy(
            callLink = clean.firstOrNull().orEmpty(),
            workspaceExtraLinks = clean.drop(1)
        )
    }

    val requiresVkAccount: Boolean
        get() = provider == Provider.RELAY && !usesWorkspace

    val wireGuardActive: Boolean
        get() = tunnelTransport == TunnelTransport.WIREGUARD && wireGuardConfig.isNotBlank()

    companion object {
        const val MAX_CALLS = 12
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
