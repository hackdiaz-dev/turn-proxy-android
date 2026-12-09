package com.freeturn.app.domain.proxy

import com.freeturn.app.data.config.ClientConfig
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import org.json.JSONObject
import org.json.JSONException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Creates calls through the signed-in VK session, following FreeTurnX's VkCallLink. */
internal class VkCallLinks(
    private val onRetry: (Int, Int) -> Unit = { _, _ -> },
    private val openConnection: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection }
) {
    class Failure(val created: Int, val requested: Int, val stage: String, val reason: String) : Exception()

    private open class Rejected(val reason: String) : Exception()

    private class MissingCallLink(reason: String) : Rejected(reason)

    suspend fun create(count: Int, session: String, isCurrent: () -> Boolean): List<String> =
        creationLock.withLock {
            withContext(Dispatchers.IO) {
                require(count in 1..ClientConfig.MAX_CALLS)
                check(isCurrent())
                val (token, ua) = atStage(0, count, "token") {
                    val (cookies, userAgent) = VkSessionVerifier.parseSessionInput(session)
                        ?: throw Rejected("saved session is missing")
                    val agent = userAgent.ifBlank { DEFAULT_UA }
                    val response = request(
                        "https://login.vk.ru/?act=web_token", agent, cookies, "version=1&app_id=6287487"
                    )
                    val token = VkSessionVerifier.parseWebTokenResponse(response)?.accessToken
                        ?: throw Rejected("VK did not return an access token")
                    token to agent
                }
                val callUrl = "https://api.vk.ru/method/calls.start?v=5.276&access_token=" +
                    URLEncoder.encode(token, "UTF-8")
                val links = linkedMapOf<String, String>()
                var retried = false
                repeat(count) {
                    check(isCurrent())
                    atStage(links.size, count, "calls.start") {
                        val link = try {
                            requestCallLink(callUrl, ua)
                        } catch (e: MissingCallLink) {
                            if (retried) throw e
                            retried = true
                            onRetry(links.size + 1, count)
                            delay(500)
                            check(isCurrent())
                            requestCallLink(callUrl, ua)
                        }
                        val code = joinCode(link) ?: throw Rejected("join_link has an unsupported format")
                        if (code in links) throw Rejected("duplicate call link")
                        links[code] = link
                    }
                }
                links.values.toList()
            }
        }

    private fun requestCallLink(callUrl: String, ua: String): String {
        val response = JSONObject(request(callUrl, ua))
        response.optJSONObject("error")?.let {
            throw Rejected("VK error_code=${it.optInt("error_code")}")
        }
        val result = response.optJSONObject("response") ?: throw Rejected("VK response object is missing")
        val rawLink = result.opt("join_link")
        if (rawLink == null || rawLink == JSONObject.NULL) throw MissingCallLink("join_link is missing")
        val link = (rawLink as? String)?.trim() ?: throw Rejected("join_link is not text")
        if (link.isEmpty()) throw MissingCallLink("join_link is empty")
        return link
    }

    private inline fun <T> atStage(created: Int, requested: Int, stage: String, block: () -> T): T =
        try {
            block()
        } catch (e: Rejected) {
            throw Failure(created, requested, stage, e.reason)
        } catch (_: SocketTimeoutException) {
            throw Failure(created, requested, stage, "network timeout")
        } catch (_: IOException) {
            throw Failure(created, requested, stage, "network I/O error")
        } catch (_: JSONException) {
            throw Failure(created, requested, stage, "invalid VK response")
        }

    private fun request(url: String, ua: String, cookies: String = "", form: String? = null): String {
        val connection = openConnection(URL(url))
        try {
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 12_000
            connection.readTimeout = 12_000
            connection.setRequestProperty("Origin", "https://vk.ru")
            connection.setRequestProperty("Referer", "https://vk.ru/")
            connection.setRequestProperty("User-Agent", ua)
            if (cookies.isNotEmpty()) connection.setRequestProperty("Cookie", cookies)
            if (form != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                connection.outputStream.use { it.write(form.toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            if (status !in 200..299) throw Rejected("HTTP $status")
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val buffer = CharArray(4096)
                buildString {
                    while (true) {
                        val n = reader.read(buffer)
                        if (n < 0) break
                        if (length + n > 64 * 1024) throw Rejected("VK response is too large")
                        append(buffer, 0, n)
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun joinCode(link: String): String? = runCatching {
        val uri = URI(link)
        uri.path?.takeIf {
            uri.scheme == "https" && (uri.rawAuthority == "vk.ru" || uri.rawAuthority == "vk.com") &&
                JOIN_PATH.matches(it)
        }?.substringAfterLast('/')
    }.getOrNull()

    private companion object {
        val creationLock = Mutex()
        val JOIN_PATH = Regex("/call/join/[A-Za-z0-9_-]+")
        const val DEFAULT_UA =
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/146.0.0.0 Mobile Safari/537.36"
    }
}
