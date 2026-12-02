package com.freeturn.app.ui.screens.vkauth

import com.freeturn.app.domain.proxy.hasAuthorizedVkCookie
import com.freeturn.app.domain.proxy.mergeCookieHeaders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VkAuthCookiesTest {

    @Test
    fun resolvesHttpsAndAboutBlankAsAllow() {
        listOf(
            "https://m.vk.ru/",
            "https://vk.ru/feed",
            "https://id.vk.ru/auth?app_id=6287487",
            "https://login.vk.ru/?act=web_token",
            "https://vk.id/auth",
            "https://vk-portal.net/sso",
            "https://id.vk.com/auth",
            "about:blank",
        ).forEach { url ->
            assertEquals("expected Allow: $url", VkNavAction.Allow, resolveVkNavigation(url))
        }
    }

    @Test
    fun extractsHttpsFallbackFromIntentUri() {
        val intent =
            "intent://vk.ru/feed#Intent;scheme=https;package=com.vkontakte.android;" +
                "S.browser_fallback_url=https%3A%2F%2Fm.vk.ru%2Ffeed%3Fref%3D1;end"
        assertEquals(
            VkNavAction.LoadFallback("https://m.vk.ru/feed?ref=1"),
            resolveVkNavigation(intent),
        )
        assertEquals("https://m.vk.ru/feed?ref=1", extractIntentFallbackUrl(intent))
    }

    @Test
    fun blocksAppSchemesNonHttpsAndUnsafeIntentFallbacks() {
        listOf(
            "http://m.vk.ru/",
            "vk://vk.com/feed",
            "intent://vk.ru/#Intent;scheme=https;end",
            "intent://vk.ru/#Intent;S.browser_fallback_url=http%3A%2F%2Fm.vk.ru%2F;end",
            "intent://vk.ru/#Intent;S.browser_fallback_url=javascript%3Aalert(1);end",
            "javascript:alert(1)",
            "",
        ).forEach { url ->
            assertEquals("expected Block: $url", VkNavAction.Block, resolveVkNavigation(url))
        }
        assertNull(extractIntentFallbackUrl("intent://vk.ru/#Intent;end"))
    }

    @Test
    fun detectsPostAuthUrlsOnVkAndVkIdAccount() {
        assertTrue(isVkPostAuthUrl("https://m.vk.ru/feed"))
        assertTrue(isVkPostAuthUrl("https://vk.ru/"))
        assertTrue(isVkPostAuthUrl("https://m.vk.com/"))
        assertTrue(isVkPostAuthUrl("https://vk.com/feed"))
        assertTrue(isVkPostAuthUrl("https://id.vk.ru/account"))
        assertTrue(isVkPostAuthUrl("https://id.vk.ru/about"))
        assertTrue(isVkPostAuthUrl("https://id.vk.com/account"))

        assertFalse(isVkPostAuthUrl("https://id.vk.ru/auth"))
        assertFalse(isVkPostAuthUrl("https://id.vk.ru/auth?app_id=6287487"))
        assertFalse(isVkPostAuthUrl("https://id.vk.ru/restore"))
        assertFalse(isVkPostAuthUrl("https://login.vk.ru/?act=web_token"))
        assertFalse(isVkPostAuthUrl("https://vk.id/auth"))
        assertFalse(isVkPostAuthUrl(null))
        assertFalse(isVkPostAuthUrl(""))
    }

    @Test
    fun mergesCookieHeadersWithLaterPriorityAndDropsDeleted() {
        val merged = mergeCookieHeaders(
            listOf(
                "remixlang=0; remixsid=old_session_value; remixstid=123",
                "remixsid=new_session_value; remixstid=DELETED; remixdt=0",
                null,
                "invalid_pair; broken=\r\nval",
            )
        )
        assertEquals("remixlang=0; remixsid=new_session_value; remixdt=0", merged)
    }

    @Test
    fun detectsAuthorizedSessionCookieAndIgnoresGuestRemixnsid() {
        assertTrue(hasAuthorizedVkCookie("remixlang=0; remixsid=1_abcdef1234567890"))
        assertFalse(hasAuthorizedVkCookie("remixnsid=vk1.a.1234567890abcdef"))
        assertFalse(hasAuthorizedVkCookie("remixlang=0; remixdt=0"))
        assertFalse(hasAuthorizedVkCookie("remixsid=DELETED"))
        assertFalse(hasAuthorizedVkCookie("remixsid=short"))
        assertFalse(hasAuthorizedVkCookie(""))
    }

    @Test
    fun stripsWebViewMarkersAndVersionTokenFromUserAgent() {
        val raw =
            "Mozilla/5.0 (Linux; Android 15; Pixel 9 Build/AP3A; wv) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Version/4.0 Chrome/146.0.0.0 Mobile Safari/537.36"
        val expected =
            "Mozilla/5.0 (Linux; Android 15; Pixel 9 Build/AP3A) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/146.0.0.0 Mobile Safari/537.36"
        assertEquals(expected, sanitizeWebViewUserAgent(raw))
        assertEquals("146" to "146.0.0.0", extractChromeVersion(expected))
    }

    @Test
    fun extractsChromeVersionWithFullPatch() {
        val ua =
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 Chrome/135.0.7049.111 Mobile Safari/537.36"
        assertEquals("135" to "135.0.7049.111", extractChromeVersion(ua))
        assertNull(extractChromeVersion("Mozilla/5.0 Safari/537.36"))
    }
}
