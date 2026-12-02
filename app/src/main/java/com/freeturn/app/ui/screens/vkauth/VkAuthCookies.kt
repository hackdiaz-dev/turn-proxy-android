package com.freeturn.app.ui.screens.vkauth

import android.webkit.CookieManager
import com.freeturn.app.domain.proxy.mergeCookieHeaders
import java.net.URI
import java.net.URLDecoder
import java.util.Locale

internal const val VK_LOGIN_URL = "https://id.vk.ru/account/"

// Порядок от менее приоритетных к более приоритетным: хостовые куки login.vk.ru побеждают.
private val VK_COOKIE_URLS = listOf(
    "https://id.vk.com/",
    "https://vk.com/",
    "https://login.vk.com/",
    "https://id.vk.ru/",
    "https://m.vk.ru/",
    "https://vk.ru/",
    "https://login.vk.ru/",
)

private val PRIMARY_VK_HOSTS = setOf("m.vk.ru", "vk.ru", "m.vk.com", "vk.com")
private val VK_ID_HOSTS = setOf("id.vk.ru", "id.vk.com")
private val AUTH_PATH_PREFIXES = listOf("/auth", "/login", "/restore", "/register", "/oauth")

internal sealed interface VkNavAction {
    /** Разрешить WebView перейти по URL штатно. */
    data object Allow : VkNavAction

    /** Загрузить резервный HTTPS-URL (например, browser_fallback_url из intent://). */
    data class LoadFallback(val url: String) : VkNavAction

    /** Заблокировать переход (внешние app-схемы vk://, intent:// без fallback и т.д.). */
    data object Block : VkNavAction
}

/**
 * Определяет обработку переходов внутри WebView входа в VK.
 *
 * Разрешает любые `https://` переходы (VK ID использует редиректы через `vk.id`,
 * `vk-portal.net`, SSO-провайдеров и 2FA), но не даёт выкинуть пользователя в нативное
 * приложение VK (`vk://`, `intent://`). Для `intent://` с `S.browser_fallback_url`
 * перенаправляет на безопасный `https://` fallback, чтобы страница не зависала на пустом экране.
 */
internal fun resolveVkNavigation(url: String): VkNavAction {
    val trimmed = url.trim()
    if (trimmed.isEmpty()) return VkNavAction.Block
    if (trimmed.equals("about:blank", ignoreCase = true)) return VkNavAction.Allow

    if (trimmed.startsWith("intent://", ignoreCase = true)) {
        val fallback = extractIntentFallbackUrl(trimmed)
        return if (fallback != null) VkNavAction.LoadFallback(fallback) else VkNavAction.Block
    }

    val uri = runCatching { URI(trimmed) }.getOrNull() ?: return VkNavAction.Block
    return if (uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()) {
        VkNavAction.Allow
    } else {
        VkNavAction.Block
    }
}

/** Извлекает `S.browser_fallback_url=...` из Android `intent://` URI, если это HTTPS URL. */
internal fun extractIntentFallbackUrl(intentUri: String): String? {
    val marker = "S.browser_fallback_url="
    val idx = intentUri.indexOf(marker)
    if (idx < 0) return null
    val start = idx + marker.length
    val end = intentUri.indexOf(';', start).takeIf { it >= 0 } ?: intentUri.length
    val encoded = intentUri.substring(start, end)
    if (encoded.isBlank()) return null
    val decoded = runCatching { URLDecoder.decode(encoded, Charsets.UTF_8.name()) }.getOrNull()
        ?: return null
    val uri = runCatching { URI(decoded) }.getOrNull() ?: return null
    return if (uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()) {
        decoded
    } else {
        null
    }
}

/**
 * True, когда WebView уже ушёл со страницы логина на основной сайт VK или в кабинет VK ID.
 */
internal fun isVkPostAuthUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
    if (host in PRIMARY_VK_HOSTS) return true
    if (host in VK_ID_HOSTS) {
        val path = uri.path.orEmpty().lowercase(Locale.ROOT)
        return AUTH_PATH_PREFIXES.none { path.startsWith(it) }
    }
    return false
}

private val WV_TOKEN_REGEX = Regex(";\\s*wv(?=\\s*[;)])", RegexOption.IGNORE_CASE)
private val WEBVIEW_VERSION_REGEX = Regex("\\bVersion/\\d+(?:\\.\\d+)*\\s*", RegexOption.IGNORE_CASE)
private val MULTI_SPACE_REGEX = Regex("\\s{2,}")
private val CHROME_VERSION_REGEX = Regex("\\bChrome/(\\d+)(\\.\\d+\\.\\d+\\.\\d+)?")

/**
 * Убирает маркеры embedded WebView (`; wv` и `Version/4.0`), чтобы VK ID определял
 * сессию как обычный Chrome Mobile, а не "Chrome Mobile WebView".
 */
internal fun sanitizeWebViewUserAgent(rawUa: String): String =
    rawUa
        .replace(WV_TOKEN_REGEX, "")
        .replace(WEBVIEW_VERSION_REGEX, "")
        .replace(MULTI_SPACE_REGEX, " ")
        .trim()

/** Возвращает пару `(major, full)` версии Chrome из User-Agent, например `"146"` и `"146.0.0.0"`. */
internal fun extractChromeVersion(ua: String): Pair<String, String>? {
    val match = CHROME_VERSION_REGEX.find(ua) ?: return null
    val major = match.groupValues[1]
    val tail = match.groupValues[2]
    val full = if (tail.isNotEmpty()) "$major$tail" else "$major.0.0.0"
    return major to full
}

/** Собирает объединённую строку Cookie для VK из системного [CookieManager]. */
internal fun extractVkCookiesFromManager(cookieManager: CookieManager): String =
    mergeCookieHeaders(VK_COOKIE_URLS.map { url -> runCatching { cookieManager.getCookie(url) }.getOrNull() })
