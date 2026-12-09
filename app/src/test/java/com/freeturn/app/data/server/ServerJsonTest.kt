package com.freeturn.app.data.server

import com.freeturn.app.data.config.ClientConfig
import com.freeturn.app.data.config.KcpProfile
import com.freeturn.app.data.config.ObfProfile
import com.freeturn.app.data.config.ProxyMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerJsonTest {

    @Test
    fun `relay selection and both links survive reload of legacy workspace profile`() {
        val link = "https://calls.myteam.mail.ru/join/WorkspaceInvite"
        val legacy = ServerJson.decodeList("""[{"id":"legacy","client":{"callLink":"$link"}}]""").single()
        assertEquals(true, legacy.client.usesWorkspace)
        val vk = legacy.client.selectWorkspace(false).withCallLink("https://vk.com/call/VkInvite")
        val decoded = ServerJson.decodeList(ServerJson.encodeList(listOf(legacy.copy(client = vk)))).single().client
        assertEquals(true, decoded.requiresVkAccount)
        assertEquals(vk.callLink, decoded.callLink)
        assertEquals(link, decoded.selectWorkspace(true).callLink)
        val workspace = decoded.selectWorkspace(true)
        val reloaded = ServerJson.decodeList(ServerJson.encodeList(listOf(legacy.copy(client = workspace)))).single().client
        assertEquals(true, reloaded.usesWorkspace)
        assertEquals(vk.callLink, reloaded.selectWorkspace(false).callLink)
    }

    @Test
    fun `bond persists and old profiles keep it disabled`() {
        val server = Server(name = "bond", client = ClientConfig(bond = true))
        val decoded = ServerJson.decodeList(ServerJson.encodeList(listOf(server))).single()
        assertEquals(true, decoded.client.bond)
        assertEquals(false, ServerJson.decodeList("""[{"id":"old","client":{}}]""").single().client.bond)
    }

    @Test
    fun `workspace links and VK call count persist independently`() {
        val links = (1..12).map { "https://calls.myteam.mail.ru/join/Call$it" }
        val config = ClientConfig(vkCallCount = 4).withWorkspaceCallLinks(links)
        val decoded = ServerJson.decodeList(ServerJson.encodeList(listOf(Server(name = "test", client = config))))
            .single().client
        assertEquals(links, decoded.relayCallLinks)
        assertEquals(4, decoded.selectWorkspace(false).vkCallCount)
        assertEquals(1, ServerJson.decodeList("""[{"id":"old","client":{}}]""").single().client.vkCallCount)
    }

    @Test
    fun `opts round trip keeps mode and arq`() {
        val srv = Server(
            name = "s",
            opts = ServerOpts(
                proxyMode = ProxyMode.TCP,
                kcp = KcpProfile.MOBILE
            )
        )
        val decoded = ServerJson.decodeList(ServerJson.encodeList(listOf(srv))).single()
        assertEquals(ProxyMode.TCP, decoded.opts.proxyMode)
        assertEquals(KcpProfile.MOBILE, decoded.opts.kcp)
    }

    @Test
    fun `install opts round trip`() {
        val srv = Server(
            name = "s",
            opts = ServerOpts(
                method = ServerMethod.SYSTEMD,
                backend = ServerBackend.EXTERNAL,
                wgPort = 51999,
                wgNet = "10.20.0.0/16"
            )
        )
        val o = ServerJson.decodeList(ServerJson.encodeList(listOf(srv))).single().opts
        assertEquals(ServerMethod.SYSTEMD, o.method)
        assertEquals(ServerBackend.EXTERNAL, o.backend)
        assertEquals(51999, o.wgPort)
        assertEquals("10.20.0.0/16", o.wgNet)
    }

    @Test
    fun `snapshot without install opts falls back to defaults`() {
        val raw = """[{"id":"1","name":"s","opts":{"backend":"bogus"}}]"""
        val o = ServerJson.decodeList(raw).single().opts
        assertEquals(ServerMethod.DOCKER, o.method)
        assertEquals(ServerBackend.NEW, o.backend)
        assertEquals(ServerBackend.DEFAULT_WG_NET, o.wgNet)
    }

    @Test
    fun `snapshot without mode and kcp falls back to defaults`() {
        val raw = """[{"id":"1","name":"s","opts":{"obfProfile":"none","obfKey":""}}]"""
        val decoded = ServerJson.decodeList(raw).single()
        assertEquals(ProxyMode.UDP, decoded.opts.proxyMode)
        assertEquals(KcpProfile.DEFAULT, decoded.opts.kcp)
    }

    @Test
    fun `obf timing round trip and clamp`() {
        val srv = Server(name = "s", opts = ServerOpts(obfTimingMs = 20))
        assertEquals(20, ServerJson.decodeList(ServerJson.encodeList(listOf(srv))).single().opts.obfTimingMs)

        val raw = """[{"id":"1","name":"s","opts":{"obfTimingMs":9000}}]"""
        assertEquals(
            ObfProfile.TIMING_MAX,
            ServerJson.decodeList(raw).single().opts.obfTimingMs
        )
    }

    @Test
    fun `unknown mode falls back to udp`() {
        val raw = """[{"id":"1","name":"s","opts":{"proxyMode":"quic"}}]"""
        assertEquals(ProxyMode.UDP, ServerJson.decodeList(raw).single().opts.proxyMode)
    }

    // null запрещает запись поверх: пустой список + правка стирали все серверы.
    @Test
    fun `unparseable list is null, not empty`() {
        assertNull(ServerJson.decodeListOrNull("{broken"))
        assertEquals(emptyList<Server>(), ServerJson.decodeListOrNull(null))
    }

    @Test
    fun `junk element does not drop the rest`() {
        val raw = """[42,{"id":"1","name":"s"}]"""
        assertEquals("1", ServerJson.decodeListOrNull(raw)!!.single().id)
    }
}
