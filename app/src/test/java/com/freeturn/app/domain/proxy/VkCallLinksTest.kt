package com.freeturn.app.domain.proxy

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class VkCallLinksTest {
    @Test
    fun createsExactlyTheRequestedNumberOfLinks() = runBlocking {
        val (creator, requests) = fixture(listOf(link(1), link(2), link(3)))
        assertEquals(
            (1..3).map { "https://vk.ru/call/join/Call$it" },
            creator.create(3, "remixsid=fixture") { true }
        )
        assertEquals(listOf("/", "/method/calls.start", "/method/calls.start", "/method/calls.start"), requests)
    }

    @Test
    fun stopsAfterVkRefusesAndDoesNotRetryCreation() = runBlocking {
        val (creator, requests) = fixture(listOf(link(1), """{"error":{"error_code":6}}"""))
        val outcome = runCatching { creator.create(3, "remixsid=fixture") { true } }
        val error = outcome.exceptionOrNull() as? VkCallLinks.Failure
        assertNotNull(error)
        requireNotNull(error)
        assertEquals(1, error.created)
        assertEquals(3, error.requested)
        assertEquals("calls.start", error.stage)
        assertEquals("VK error_code=6", error.reason)
        assertEquals(3, requests.size)
    }

    @Test
    fun distinguishesMissingJoinLinkFromAnUnsupportedLink() = runBlocking {
        val cases = listOf(
            Triple("""{"response":{}}""", "join_link is missing", 3),
            Triple(
                """{"response":{"join_link":"https://example.invalid/private-name"}}""",
                "join_link has an unsupported format",
                2
            )
        )
        for ((body, expected, requestCount) in cases) {
            val (creator, requests) = fixture(List(requestCount - 1) { body })
            val error = runCatching { creator.create(5, "remixsid=fixture") { true } }
                .exceptionOrNull() as VkCallLinks.Failure
            assertEquals(expected, error.reason)
            assertEquals(0, error.created)
            assertEquals(requestCount, requests.size)
        }
    }

    @Test
    fun retriesMissingLinkOnceAndContinuesTheBatch() = runBlocking {
        val retries = mutableListOf<Pair<Int, Int>>()
        val (creator, requests) = fixture(
            listOf(link(1), """{"response":{"join_link":""}}""", link(2), link(3))
        ) { index, total -> retries.add(index to total) }
        assertEquals(3, creator.create(3, "remixsid=fixture") { true }.size)
        assertEquals(listOf(2 to 3), retries)
        assertEquals(5, requests.size)
    }

    @Test
    fun doesNotRetryAgainOnALaterMissingLink() = runBlocking {
        val missing = """{"response":{}}"""
        val (creator, requests) = fixture(listOf(missing, link(1), missing))
        val error = runCatching { creator.create(2, "remixsid=fixture") { true } }
            .exceptionOrNull() as VkCallLinks.Failure
        assertEquals(1, error.created)
        assertEquals("join_link is missing", error.reason)
        assertEquals(4, requests.size)
    }

    private fun fixture(
        responses: List<String>,
        onRetry: (Int, Int) -> Unit = { _, _ -> }
    ): Pair<VkCallLinks, List<String>> {
        val requests = mutableListOf<String>()
        val creator = VkCallLinks(onRetry) { url ->
            val response = if (requests.isEmpty()) {
                """{"type":"okay","data":{"access_token":"fixture"}}"""
            } else {
                responses[requests.size - 1]
            }
            requests.add(url.path)
            FixtureConnection(url, response)
        }
        return creator to requests
    }

    private fun link(n: Int) = """{"response":{"join_link":"https://vk.ru/call/join/Call$n"}}"""

    private class FixtureConnection(url: URL, private val body: String) : HttpURLConnection(url) {
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy() = false
        override fun getResponseCode() = 200
        override fun getInputStream() = ByteArrayInputStream(body.toByteArray())
        override fun getOutputStream() = ByteArrayOutputStream()
    }
}
