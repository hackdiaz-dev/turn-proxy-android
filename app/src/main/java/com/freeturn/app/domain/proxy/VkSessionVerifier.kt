package com.freeturn.app.domain.proxy

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Network
import android.util.Log
import com.freeturn.app.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest

sealed interface VkVerifyResult {
    data class Verified(
        val cookies: String,
        val userAgent: String,
        val profile: VkAccountProfile,
    ) : VkVerifyResult

    /** login.vk.ru явно отклонил куки (вход не завершён или сессия истекла). */
    data object Rejected : VkVerifyResult

    /** Сетевая/временная ошибка при проверке. */
    data class NetworkError(val detail: String) : VkVerifyResult
}

interface VkVerifier {
    suspend fun verify(
        rawInput: String,
        userAgent: String = "",
        preferPhysicalNetwork: Boolean = false,
    ): VkVerifyResult

    suspend fun clearCachedAvatar()
}

/**
 * Верифицирует веб-сессию VK через тот же endpoint, что и Go-ядро
 * (`POST https://login.vk.ru/?act=web_token`), а затем загружает имя профиля
 * через `users.get`. Гарантирует, что гостевые или протухшие куки не будут
 * приняты как "сессия активна".
 */
class VkSessionVerifier internal constructor(
    private val filesDir: File,
    private val physicalNetworkProvider: () -> Network?,
    private val webTokenUrl: String = DEFAULT_WEB_TOKEN_URL,
    private val usersGetUrl: String = DEFAULT_USERS_GET_URL,
) : VkVerifier {
    constructor(
        context: Context,
        webTokenUrl: String = DEFAULT_WEB_TOKEN_URL,
        usersGetUrl: String = DEFAULT_USERS_GET_URL,
    ) : this(
        filesDir = context.filesDir,
        physicalNetworkProvider = { findPhysicalNetwork(context) },
        webTokenUrl = webTokenUrl,
        usersGetUrl = usersGetUrl,
    )

    override suspend fun verify(
        rawInput: String,
        userAgent: String,
        preferPhysicalNetwork: Boolean,
    ): VkVerifyResult = withContext(Dispatchers.IO) {
        val (cookies, effectiveUa) = parseSessionInput(rawInput, userAgent)
            ?: return@withContext VkVerifyResult.Rejected

        val ua = effectiveUa.ifBlank { DEFAULT_MOBILE_UA }
        val network = if (preferPhysicalNetwork) physicalNetworkProvider() else null

        val tokenResp = try {
            postForm(
                rawUrl = webTokenUrl,
                body = "version=1&app_id=$VK_WEB_TOKEN_APP_ID",
                cookies = cookies,
                userAgent = ua,
                network = network,
            )
        } catch (e: IOException) {
            return@withContext VkVerifyResult.NetworkError(e.message ?: "network error")
        }

        val parsedToken = parseWebTokenResponse(tokenResp.body)
        if (BuildConfig.DEBUG) {
            val type = runCatching { JSONObject(tokenResp.body).optString("type") }.getOrDefault("?")
            debugLog(
                "web_token http=${tokenResp.code} type=$type ok=${parsedToken != null} setCookies=${tokenResp.setCookies.size}"
            )
        }
        if (parsedToken == null) return@withContext VkVerifyResult.Rejected

        val mergedCookies = mergeRotatedSetCookies(cookies, tokenResp.setCookies)

        val profile = fetchUserProfile(
            accessToken = parsedToken.accessToken,
            fallbackUserId = parsedToken.userId,
            userAgent = ua,
            network = network,
        )

        VkVerifyResult.Verified(
            cookies = mergedCookies,
            userAgent = effectiveUa,
            profile = profile,
        )
    }

    override suspend fun clearCachedAvatar() = withContext(Dispatchers.IO) {
        clearCachedAvatarFiles()
    }

    private fun clearCachedAvatarFiles(excludeName: String? = null) {
        try {
            filesDir.listFiles { f ->
                f.isFile && f.name.startsWith(AVATAR_FILE_PREFIX) && f.name != excludeName
            }?.forEach { it.delete() }
        } catch (_: Exception) {
        }
    }

    private suspend fun fetchUserProfile(
        accessToken: String,
        fallbackUserId: Long,
        userAgent: String,
        network: Network?,
    ): VkAccountProfile {
        val fallback = VkAccountProfile(
            displayName = if (fallbackUserId > 0L) "id$fallbackUserId" else "",
            userId = fallbackUserId,
        )
        return try {
            val encodedToken = URLEncoder.encode(accessToken, Charsets.UTF_8.name())
            val resp = postForm(
                rawUrl = usersGetUrl,
                body = "access_token=$encodedToken&fields=screen_name,photo_200,photo_100,has_photo",
                cookies = "",
                userAgent = userAgent,
                network = network,
            )
            val parsed = parseUsersGetResponse(resp.body, fallbackUserId) ?: return fallback
            val avatarUrl = parseUsersGetAvatarUrl(resp.body)
            if (BuildConfig.DEBUG) {
                val u = runCatching {
                    JSONObject(resp.body).optJSONArray("response")?.optJSONObject(0)
                }.getOrNull()
                debugLog(
                    "users.get http=${resp.code} hasPhoto=${u?.opt("has_photo")} " +
                        "p200=${u?.optString("photo_200")?.isNotBlank()} " +
                        "p100=${u?.optString("photo_100")?.isNotBlank()} " +
                        "avatarUrlOk=${avatarUrl.isNotEmpty()}"
                )
            }
            val avatarPath = if (avatarUrl.isNotEmpty()) {
                downloadAndCacheAvatar(avatarUrl, parsed.userId, userAgent, network).orEmpty()
            } else {
                clearCachedAvatarFiles()
                ""
            }
            parsed.copy(avatarPath = avatarPath)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (BuildConfig.DEBUG) {
                warnLog("fetchUserProfile failed: ${e.javaClass.simpleName}: ${e.message}")
            }
            fallback
        }
    }

    private suspend fun downloadAndCacheAvatar(
        rawUrl: String,
        userId: Long,
        userAgent: String,
        network: Network?,
    ): String? = try {
        val bytes = fetchImageBytesWithRetry(rawUrl, userAgent, network) ?: run {
            if (BuildConfig.DEBUG) warnLog("avatar download returned null")
            return null
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (BuildConfig.DEBUG) {
            debugLog("avatar bytes=${bytes.size} bounds=${bounds.outWidth}x${bounds.outHeight}")
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val hash = MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .take(6)
            .joinToString("") { "%02x".format(it) }
        val target = File(filesDir, "${AVATAR_FILE_PREFIX}${userId}_$hash.img")
        if (!target.isFile) {
            target.writeBytes(bytes)
            clearCachedAvatarFiles(excludeName = target.name)
        }
        target.absolutePath
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (BuildConfig.DEBUG) {
            warnLog("downloadAndCacheAvatar error: ${e.javaClass.simpleName}: ${e.message}")
        }
        null
    }

    private suspend fun fetchImageBytesWithRetry(
        rawUrl: String,
        userAgent: String,
        network: Network?,
    ): ByteArray? {
        repeat(2) { attempt ->
            val result = try {
                fetchImageBytes(rawUrl, userAgent, network)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (result != null) return result
            if (attempt == 0) delay(250)
        }
        return null
    }

    private fun fetchImageBytes(
        rawUrl: String,
        userAgent: String,
        network: Network?,
    ): ByteArray? {
        var current = URI(rawUrl)
        repeat(MAX_AVATAR_REDIRECTS) {
            if (!current.scheme.equals("https", ignoreCase = true)) return null
            val url = current.toURL()
            val conn = ((network?.openConnection(url) ?: url.openConnection()) as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept", "image/*,*/*;q=0.8")
            }
            try {
                when (val code = conn.responseCode) {
                    in 200..299 -> {
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        conn.inputStream.use { input ->
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                if (out.size() + n > MAX_AVATAR_BYTES) return null
                                out.write(buf, 0, n)
                            }
                        }
                        return out.toByteArray().takeIf { it.isNotEmpty() }
                    }
                    301, 302, 303, 307, 308 -> {
                        val loc = conn.getHeaderField("Location") ?: return null
                        current = current.resolve(loc)
                    }
                    else -> {
                        if (BuildConfig.DEBUG) {
                            warnLog("avatar HTTP $code host=${current.host}")
                        }
                        return null
                    }
                }
            } finally {
                conn.disconnect()
            }
        }
        return null
    }

    private data class HttpResp(val code: Int, val body: String, val setCookies: List<String>)

    private fun postForm(
        rawUrl: String,
        body: String,
        cookies: String,
        userAgent: String,
        network: Network?,
    ): HttpResp {
        val url = URI(rawUrl).toURL()
        val conn = ((network?.openConnection(url) ?: url.openConnection()) as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            instanceFollowRedirects = false
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setRequestProperty("Accept", "*/*")
            setRequestProperty("Origin", "https://vk.ru")
            setRequestProperty("Referer", "https://vk.ru/")
            setRequestProperty("User-Agent", userAgent)
            if (cookies.isNotBlank()) {
                setRequestProperty("Cookie", cookies)
            }
        }
        return try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val setCookies = conn.headerFields
                .filterKeys { it != null && it.equals("Set-Cookie", ignoreCase = true) }
                .values
                .flatten()
            HttpResp(code, text, setCookies)
        } finally {
            conn.disconnect()
        }
    }

    private fun debugLog(msg: String) {
        try {
            Log.d(VERIFY_LOG_TAG, msg)
        } catch (_: Throwable) {
        }
    }

    private fun warnLog(msg: String) {
        try {
            Log.w(VERIFY_LOG_TAG, msg)
        } catch (_: Throwable) {
        }
    }

    internal data class WebTokenInfo(val accessToken: String, val userId: Long)

    companion object {
        private const val DEFAULT_WEB_TOKEN_URL = "https://login.vk.ru/?act=web_token"
        private const val DEFAULT_USERS_GET_URL =
            "https://api.vk.ru/method/users.get?v=5.282&client_id=6287487"
        private const val VK_WEB_TOKEN_APP_ID = "6287487"
        private const val DEFAULT_MOBILE_UA =
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/146.0.0.0 Mobile Safari/537.36"
        private const val VERIFY_LOG_TAG = "VkAuthVerify"
        private const val TIMEOUT_MS = 12_000
        private const val AVATAR_FILE_PREFIX = "vk_avatar_"
        private const val MAX_AVATAR_BYTES = 1_048_576
        private const val MAX_AVATAR_REDIRECTS = 4

        /**
         * Разбирает сырую строку Cookie (с префиксом `Cookie:` или без) либо JSON `vk_session.json`.
         * Возвращает пару `(normalizedCookies, userAgent)` или null при невалидном вводе.
         */
        internal fun parseSessionInput(raw: String, overrideUa: String = ""): Pair<String, String>? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            var cookieStr = trimmed
            var parsedUa = ""
            if (trimmed.startsWith("{")) {
                val obj = runCatching { JSONObject(trimmed) }.getOrNull() ?: return null
                cookieStr = obj.optString("cookies").trim()
                parsedUa = obj.optString("ua").trim()
            } else if (cookieStr.regionMatches(0, "cookie:", 0, 7, ignoreCase = true)) {
                cookieStr = cookieStr.substring(7).trim()
            }
            val normalized = mergeCookieHeaders(listOf(cookieStr))
            if (normalized.isEmpty()) return null
            val ua = overrideUa.trim().ifEmpty { parsedUa }
                .takeUnless { it.contains('\r') || it.contains('\n') }
                .orEmpty()
            return normalized to ua
        }

        internal fun parseWebTokenResponse(body: String): WebTokenInfo? {
            val root = runCatching { JSONObject(body) }.getOrNull() ?: return null
            if (root.optString("type") != "okay") return null
            val data = root.optJSONObject("data") ?: return null
            val token = data.optString("access_token").trim()
            if (token.isEmpty()) return null
            val uid = data.optLong("user_id", 0L)
            return WebTokenInfo(accessToken = token, userId = uid)
        }

        internal fun parseUsersGetResponse(body: String, fallbackUserId: Long = 0L): VkAccountProfile? {
            val root = runCatching { JSONObject(body) }.getOrNull() ?: return null
            val arr = root.optJSONArray("response") ?: return null
            val user = arr.optJSONObject(0) ?: return null
            val first = user.optString("first_name").trim()
            val last = user.optString("last_name").trim()
            val fullName = listOf(first, last).filter { it.isNotEmpty() }.joinToString(" ")
            val screenName = user.optString("screen_name").trim()
            val uid = user.optLong("id", fallbackUserId)
            if (fullName.isEmpty() && uid <= 0L) return null
            return VkAccountProfile(
                displayName = fullName.ifEmpty { "id$uid" },
                screenName = screenName,
                userId = uid,
            )
        }

        /** Извлекает HTTPS-URL пользовательского аватара из ответа `users.get`, отбрасывая дефолтные заглушки VK. */
        internal fun parseUsersGetAvatarUrl(body: String): String {
            val root = runCatching { JSONObject(body) }.getOrNull() ?: return ""
            val arr = root.optJSONArray("response") ?: return ""
            val user = arr.optJSONObject(0) ?: return ""
            if (user.has("has_photo") && user.optInt("has_photo", 1) == 0) return ""
            val candidate = user.optString("photo_200").trim()
                .ifEmpty { user.optString("photo_100").trim() }
            if (!candidate.startsWith("https://", ignoreCase = true)) return ""
            val lower = candidate.lowercase()
            if (lower.contains("/images/camera_") || lower.contains("/images/deactivated_")) return ""
            return candidate
        }

        /** Подмешивает `Set-Cookie` от `login.vk.ru` в исходный заголовок Cookie. */
        internal fun mergeRotatedSetCookies(baseCookies: String, setCookies: List<String>): String {
            if (setCookies.isEmpty()) return baseCookies
            val pairs = setCookies.mapNotNull { header ->
                val pair = header.substringBefore(';').trim()
                pair.takeIf { it.contains('=') }
            }
            if (pairs.isEmpty()) return baseCookies
            return mergeCookieHeaders(listOf(baseCookies, pairs.joinToString("; ")))
        }
    }
}
