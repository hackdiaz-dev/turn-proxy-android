package com.freeturn.app.data.config

import com.freeturn.app.data.server.ServerOpts
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderOriginTest {

    private val vk = "https://vk.ru/call/join/abcDEF123"
    private val ok = "https://ok.ru/joincall/X3T8KucfqITFpHZ4e9hthKS"

    @Test
    fun detectsServiceByDomain() {
        assertEquals(ProviderOrigin.VK, ProviderOrigin.fromLink(vk))
        assertEquals(ProviderOrigin.VK, ProviderOrigin.fromLink("https://vk.com/call/join/x"))
        assertEquals(ProviderOrigin.VK, ProviderOrigin.fromLink("vk.ru/call/join/x"))
        assertEquals(ProviderOrigin.VK, ProviderOrigin.fromLink("https://m.VK.com/call/join/x"))
        assertEquals(ProviderOrigin.OK, ProviderOrigin.fromLink(ok))
        assertEquals(ProviderOrigin.OK, ProviderOrigin.fromLink("  ok.ru/joincall/x "))
        assertEquals(ProviderOrigin.OK, ProviderOrigin.fromLink("https://m.odnoklassniki.ru/joincall/x"))
    }

    @Test
    fun lookalikeDomainsAreRejected() {
        for (bad in listOf(
            "https://notvk.ru/call/join/x", "https://vk.ru.evil.com/call/join/x",
            "https://evil.com/?u=ok.ru/joincall/x", "https://ok.ru@evil.com/joincall/x",
        )) {
            assertNull(bad, ProviderOrigin.fromLink(bad))
            assertTrue(bad, ProviderOrigin.isForeignLink(bad))
        }
        assertNull(ProviderOrigin.fromLink("ftp://ok.ru/joincall/x"))
    }

    @Test
    fun bareCodeIsNotALink() {
        assertNull(ProviderOrigin.fromLink("abcDEF123"))
        assertFalse(ProviderOrigin.isForeignLink("abcDEF123"))
        assertFalse(ProviderOrigin.isForeignLink(""))
    }

    @Test
    fun legacyAndUnknownValuesAreVk() {
        assertEquals(ProviderOrigin.VK, ProviderOrigin.normalize(null))
        assertEquals(ProviderOrigin.VK, ProviderOrigin.normalize(""))
        assertEquals(ProviderOrigin.VK, ProviderOrigin.normalize("x"))
        assertEquals(ProviderOrigin.OK, ProviderOrigin.normalize("ok.ru"))
        assertEquals(ProviderOrigin.VK, ClientConfig().providerOrigin)
    }

    @Test
    fun linksNeverMix() {
        val cfg = ClientConfig()
            .withCallLink(ProviderOrigin.VK, " $vk ")
            .withCallLink(ProviderOrigin.OK, ok)
        assertEquals(vk, cfg.callLink)
        assertEquals(ok, cfg.okCallLink)
        assertEquals(vk, cfg.activeCallLink())
        assertEquals(ok, cfg.copy(providerOrigin = ProviderOrigin.OK).activeCallLink())
    }

    @Test
    fun vkAccountOnlyForVkRelay() {
        assertTrue(ClientConfig(provider = Provider.RELAY, providerOrigin = ProviderOrigin.VK).needsVkAccount)
        assertFalse(ClientConfig(provider = Provider.RELAY, providerOrigin = ProviderOrigin.OK).needsVkAccount)
        assertFalse(ClientConfig(provider = Provider.DIRECT, providerOrigin = ProviderOrigin.VK).needsVkAccount)
    }

    private fun core(cfg: ClientConfig) = Json.parseToJsonElement(cfg.toCoreJson(ServerOpts())).jsonObject

    @Test
    fun coreJsonSendsOriginOnlyForOk() {
        val cfg = ClientConfig(serverAddress = "1.2.3.4:56000", callLink = vk, okCallLink = ok)
        // VK: JSON как раньше - ядра без поддержки OK отвергают незнакомые поля.
        assertFalse(core(cfg).containsKey("providerOrigin"))
        assertEquals(listOf(vk), core(cfg)["vk"]!!.jsonObject["links"]!!.jsonArray.map { it.jsonPrimitive.content })

        val okJson = core(cfg.copy(providerOrigin = ProviderOrigin.OK))
        assertEquals("ok.ru", okJson["providerOrigin"]!!.jsonPrimitive.content)
        assertEquals(listOf(ok), okJson["vk"]!!.jsonObject["links"]!!.jsonArray.map { it.jsonPrimitive.content })

        assertFalse(core(cfg.copy(provider = Provider.DIRECT, providerOrigin = ProviderOrigin.OK)).containsKey("providerOrigin"))
    }
}
