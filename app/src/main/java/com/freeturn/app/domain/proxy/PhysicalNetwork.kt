package com.freeturn.app.domain.proxy

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.freeturn.app.data.config.Provider

/**
 * Выбирает лучшую физическую (не VPN) сеть с выходом в интернет:
 * Ethernet -> Wi-Fi -> Cellular -> прочие.
 */
@Suppress("DEPRECATION")
internal fun findPhysicalNetwork(cm: ConnectivityManager): Network? {
    val candidates = cm.allNetworks.mapNotNull { net ->
        val caps = cm.getNetworkCapabilities(net) ?: return@mapNotNull null
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
            !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
            !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        ) {
            return@mapNotNull null
        }
        val rank = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> 0
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> 1
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> 2
            else -> 3
        }
        rank to net
    }
    return candidates.minByOrNull { it.first }?.second
}

internal fun findPhysicalNetwork(context: Context): Network? {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return null
    return findPhysicalNetwork(cm)
}

/** Auto: мобильная сеть использует Relay; Wi-Fi (и прочие сети) — Direct. */
internal fun automaticProviderForTransports(wifi: Boolean, cellular: Boolean): String =
    if (cellular && !wifi) Provider.RELAY else Provider.DIRECT

/** Определяет провайдера по той же приоритетной физической сети, что использует сервис. */
internal fun automaticProviderForCurrentNetwork(context: Context): String {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return Provider.DIRECT
    val network = findPhysicalNetwork(cm) ?: return Provider.DIRECT
    val caps = cm.getNetworkCapabilities(network) ?: return Provider.DIRECT
    return automaticProviderForTransports(
        wifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
        cellular = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
    )
}
