package com.freeturn.app.domain.proxy

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.InetSocketAddress

class VkSessionVerifierTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun parsesRawCookieStringAndCookiePrefix() {
        assertEquals(
            "remixlang=0; remixsid=1_abcdef123456" to "",
            VkSessionVerifier.parseSessionInput("remixlang=0; remixsid=1_abcdef123456"),
        )
        assertEquals(
            "remixsid=1_abcdef123456" to "Mozilla/5.0",
            VkSessionVerifier.parseSessionInput(
                "Cookie: remixsid=1_abcdef123456",
                overrideUa = "Mozilla/5.0",
            ),
        )
    }

    @Test
    fun parsesVkSessionJsonWithUserAgent() {
        val json = """{"cookies":"remixsid=1_abcdef123456; remixlang=0","ua":"CustomUA/1.0"}"""
        assertEquals(
            "remixsid=1_abcdef123456; remixlang=0" to "CustomUA/1.0",
            VkSessionVerifier.parseSessionInput(json),
        )
        assertEquals(
            "remixsid=1_abcdef123456; remixlang=0" to "OverrideUA/2.0",
            VkSessionVerifier.parseSessionInput(json, overrideUa = "OverrideUA/2.0"),
        )
    }

    @Test
    fun rejectsEmptyInvalidJsonAndCrlfInUserAgent() {
        assertNull(VkSessionVerifier.parseSessionInput(""))
        assertNull(VkSessionVerifier.parseSessionInput("   "))
        assertNull(VkSessionVerifier.parseSessionInput("{broken json"))
        assertNull(VkSessionVerifier.parseSessionInput("""{"cookies":""}"""))
        assertNull(VkSessionVerifier.parseSessionInput("no_equals_sign"))

        val parsed = VkSessionVerifier.parseSessionInput(
            "remixsid=1_abcdef123456",
            overrideUa = "Bad\r\nUA",
        )
        assertEquals("remixsid=1_abcdef123456" to "", parsed)
    }

    @Test
    fun parsesWebTokenSuccessAndRejectsInvalidResponses() {
        val ok = """{"type":"okay","data":{"access_token":"vk1.a.tok123","user_id":4242}}"""
        assertEquals(
            VkSessionVerifier.WebTokenInfo(accessToken = "vk1.a.tok123", userId = 4242L),
            VkSessionVerifier.parseWebTokenResponse(ok),
        )

        assertNull(VkSessionVerifier.parseWebTokenResponse("""{"type":"error","error_info":"expired"}"""))
        assertNull(VkSessionVerifier.parseWebTokenResponse("""{"type":"okay","data":{"access_token":""}}"""))
        assertNull(VkSessionVerifier.parseWebTokenResponse("not json"))
    }

    @Test
    fun parsesUsersGetResponseAndFallsBackToUserId() {
        val full = """{"response":[{"id":12345,"first_name":"Иван","last_name":"Петров","screen_name":"ivanp"}]}"""
        assertEquals(
            VkAccountProfile(displayName = "Иван Петров", screenName = "ivanp", userId = 12345L),
            VkSessionVerifier.parseUsersGetResponse(full),
        )

        val noName = """{"response":[{"id":999,"first_name":"","last_name":""}]}"""
        assertEquals(
            VkAccountProfile(displayName = "id999", screenName = "", userId = 999L),
            VkSessionVerifier.parseUsersGetResponse(noName),
        )

        assertNull(VkSessionVerifier.parseUsersGetResponse("""{"error":{"error_code":5}}"""))
    }

    @Test
    fun extractsUserAvatarUrlAndSkipsDefaultPlaceholders() {
        val withPhoto =
            """{"response":[{"id":1,"has_photo":1,"photo_200":"https://sun9-1.userapi.com/avatar_200.jpg","photo_100":"https://sun9-1.userapi.com/avatar_100.jpg"}]}"""
        assertEquals(
            "https://sun9-1.userapi.com/avatar_200.jpg",
            VkSessionVerifier.parseUsersGetAvatarUrl(withPhoto),
        )

        val fallback100 =
            """{"response":[{"id":1,"has_photo":1,"photo_100":"https://sun9-1.userapi.com/avatar_100.jpg"}]}"""
        assertEquals(
            "https://sun9-1.userapi.com/avatar_100.jpg",
            VkSessionVerifier.parseUsersGetAvatarUrl(fallback100),
        )

        val noPhotoFlag =
            """{"response":[{"id":1,"has_photo":0,"photo_200":"https://sun9-1.userapi.com/avatar_200.jpg"}]}"""
        assertEquals("", VkSessionVerifier.parseUsersGetAvatarUrl(noPhotoFlag))

        val cameraPlaceholder =
            """{"response":[{"id":1,"photo_200":"https://vk.com/images/camera_200.png"}]}"""
        assertEquals("", VkSessionVerifier.parseUsersGetAvatarUrl(cameraPlaceholder))

        val nonHttps =
            """{"response":[{"id":1,"has_photo":1,"photo_200":"http://example.com/a.jpg"}]}"""
        assertEquals("", VkSessionVerifier.parseUsersGetAvatarUrl(nonHttps))
    }

    @Test
    fun mergesRotatedSetCookiesOverBaseCookies() {
        val merged = VkSessionVerifier.mergeRotatedSetCookies(
            baseCookies = "remixlang=0; remixsid=old_token_1234567; remixdt=0",
            setCookies = listOf(
                "remixsid=new_token_7654321; Path=/; Domain=.vk.ru; HttpOnly; Secure",
                "remixdt=DELETED; Path=/",
                "remixstlid=999; Path=/",
            ),
        )
        assertEquals("remixlang=0; remixsid=new_token_7654321; remixstlid=999", merged)
    }

    @Test
    fun verifyReturnsVerifiedWithRotatedCookiesAndProfile() = runTest {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/web_token") { exchange ->
            val resp = """{"type":"okay","data":{"access_token":"vk1.a.tok","user_id":42}}"""
            exchange.responseHeaders.add("Set-Cookie", "remixsid=rotated_token_999999; Path=/")
            val bytes = resp.toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.createContext("/users.get") { exchange ->
            val resp = """{"response":[{"id":42,"first_name":"Анна","last_name":"Иванова","screen_name":"anna","has_photo":0}]}"""
            val bytes = resp.toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val verifier = VkSessionVerifier(
                filesDir = tempFolder.root,
                physicalNetworkProvider = { null },
                webTokenUrl = "$baseUrl/web_token",
                usersGetUrl = "$baseUrl/users.get",
            )
            val result = verifier.verify("remixlang=0; remixsid=old_token_123456", userAgent = "TestUA/1.0")
            assertTrue("expected Verified, got $result", result is VkVerifyResult.Verified)
            val verified = result as VkVerifyResult.Verified
            assertEquals("remixlang=0; remixsid=rotated_token_999999", verified.cookies)
            assertEquals("TestUA/1.0", verified.userAgent)
            assertEquals(
                VkAccountProfile(displayName = "Анна Иванова", screenName = "anna", userId = 42L),
                verified.profile,
            )
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun verifyReturnsRejectedWhenWebTokenRejectsCookies() = runTest {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/web_token") { exchange ->
            val resp = """{"type":"error","error_info":"session expired"}"""
            val bytes = resp.toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val verifier = VkSessionVerifier(
                filesDir = tempFolder.root,
                physicalNetworkProvider = { null },
                webTokenUrl = "$baseUrl/web_token",
                usersGetUrl = "$baseUrl/users.get",
            )
            val result = verifier.verify("remixsid=expired_token_123456")
            assertEquals(VkVerifyResult.Rejected, result)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun verifyReturnsNetworkErrorWhenEndpointUnreachable() = runTest {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val unusedPort = server.address.port
        server.stop(0)

        val verifier = VkSessionVerifier(
            filesDir = tempFolder.root,
            physicalNetworkProvider = { null },
            webTokenUrl = "http://127.0.0.1:$unusedPort/web_token",
            usersGetUrl = "http://127.0.0.1:$unusedPort/users.get",
        )
        val result = verifier.verify("remixsid=valid_token_123456")
        assertTrue("expected NetworkError, got $result", result is VkVerifyResult.NetworkError)
    }
}
