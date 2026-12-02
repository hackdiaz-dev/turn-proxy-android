package com.freeturn.app.domain.proxy

import java.util.Locale

// Только настоящая авторизованная сессионная кука VK.
// remixnsid выставляется и неавторизованным гостям, поэтому триггером входа быть не может.
private const val AUTH_COOKIE_NAME = "remixsid"

/** Объединяет несколько заголовков Cookie, удаляя дубликаты и значения DELETED. */
internal fun mergeCookieHeaders(headers: List<String?>): String {
    val map = LinkedHashMap<String, String>()
    for (raw in headers) {
        if (raw.isNullOrBlank()) continue
        for (part in raw.split(';')) {
            if (part.contains('\r') || part.contains('\n')) continue
            val eq = part.indexOf('=')
            if (eq <= 0) continue
            val name = part.substring(0, eq).trim()
            val value = part.substring(eq + 1).trim()
            if (name.isEmpty()) continue
            if (value.equals("DELETED", ignoreCase = true)) {
                map.remove(name)
            } else {
                map[name] = value
            }
        }
    }
    return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
}

/** Проверяет наличие настоящей авторизованной куки `remixsid` (гостевой `remixnsid` не подходит). */
internal fun hasAuthorizedVkCookie(cookieHeader: String): Boolean {
    if (cookieHeader.isBlank()) return false
    return cookieHeader.split(';').any { part ->
        val eq = part.indexOf('=')
        if (eq <= 0) return@any false
        val name = part.substring(0, eq).trim().lowercase(Locale.ROOT)
        val value = part.substring(eq + 1).trim()
        name == AUTH_COOKIE_NAME &&
            value.length >= 10 &&
            !value.equals("DELETED", ignoreCase = true)
    }
}
