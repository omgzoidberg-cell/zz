package com.diga.gecko

import com.diga.gecko.core.NodeEditLogic
import com.diga.gecko.parser.LinkParser
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class V021LogicTest {

    private fun node(link: String) = LinkParser.parseText(link).nodes.first()

    @Test
    fun bridgeManifestHasGeckoViewAddonsAndBumpedVersion() {
        // v0.2.0 翻译不能用根因：缺 geckoViewAddons 时
        // runtime.connectNative 不可用，native port 永远连不上。
        val candidates = listOf(
            File("app/src/main/assets/diga-bridge/manifest.json"),
            File(System.getProperty("user.home"),
                "workspace/diga-gecko/app/src/main/assets/diga-bridge/manifest.json"),
        )
        val file = candidates.first { it.exists() }
        val manifest = JSONObject(file.readText())
        val perms = manifest.getJSONArray("permissions")
        val names = (0 until perms.length()).map { perms.getString(it) }
        assertTrue("geckoViewAddons" in names)
        assertTrue("nativeMessaging" in names)
        assertTrue(manifest.getString("version") != "1.0")
    }

    @Test
    fun vlessWsFieldsRoundTrip() {
        val n = node(
            "vless://11111111-2222-3333-4444-555555555555@example.com:443" +
                "?type=ws&path=%2Fws&host=cdn.example.com&sni=sni.example.com" +
                "&security=tls#test-node",
        )
        val fields = NodeEditLogic.fields(n).associate { it.key to it.value }
        assertEquals("example.com", fields["server"])
        assertEquals("443", fields["port"])
        assertEquals("/ws", fields["path"])
        assertEquals("cdn.example.com", fields["host"])
        assertEquals("sni.example.com", fields["sni"])
        assertEquals("ws", fields["transport"])

        val updated = NodeEditLogic.apply(
            n,
            fields + mapOf(
                "name" to "改名", "server" to "new.example.com",
                "port" to "8443", "path" to "/new", "host" to "h.example.com",
            ),
        )
        assertEquals("改名", updated.name)
        assertEquals("new.example.com", updated.server)
        assertEquals(8443, updated.port)
        val ob = JSONObject(updated.outboundJson)
        assertEquals("new.example.com", ob.getString("server"))
        assertEquals(8443, ob.getInt("server_port"))
        assertEquals("/new", ob.getJSONObject("transport").getString("path"))
        assertEquals(
            "h.example.com",
            ob.getJSONObject("transport").getJSONObject("headers").getString("Host"),
        )
        assertEquals(n.id, updated.id)
    }

    @Test
    fun hy2AndWireGuardEdit() {
        val hy2 = node("hysteria2://secret@hy.example.com:443?sni=hy.example.com#hy")
        val hyFields = NodeEditLogic.fields(hy2).associate { it.key to it.value }
        assertEquals("secret", hyFields["credential"])
        val hyUpdated = NodeEditLogic.apply(
            hy2, hyFields + mapOf("credential" to "newsecret", "port" to "8443"),
        )
        val hyOb = JSONObject(hyUpdated.outboundJson)
        assertEquals("newsecret", hyOb.getString("password"))
        assertEquals(8443, hyOb.getInt("server_port"))

        val wg = node(
            "wireguard://cHJpdmF0ZWtleQ==@wg.example.com:51820" +
                "?publickey=cHVibGlja2V5&address=10.0.0.2/32#wg",
        )
        val wgFields = NodeEditLogic.fields(wg).associate { it.key to it.value }
        assertEquals("cHVibGlja2V5", wgFields["public_key"])
        val wgUpdated = NodeEditLogic.apply(
            wg, wgFields + mapOf("server" to "wg2.example.com"),
        )
        val peer = JSONObject(wgUpdated.outboundJson)
            .getJSONArray("peers").getJSONObject(0)
        assertEquals("wg2.example.com", peer.getString("address"))
    }

    @Test
    fun applyLinkReparsesKeepingId() {
        val n = node("vless://11111111-2222-3333-4444-555555555555@a.example.com:443#old")
        val updated = NodeEditLogic.applyLink(
            n,
            "hysteria2://pw@b.example.com:8443?sni=b.example.com#new",
        )
        assertEquals(n.id, updated.id)
        assertEquals("b.example.com", updated.server)
        assertEquals(8443, updated.port)
    }

    @Test
    fun applyRejectsBadPort() {
        val n = node("vless://11111111-2222-3333-4444-555555555555@a.example.com:443#x")
        val fields = NodeEditLogic.fields(n).associate { it.key to it.value }
        try {
            NodeEditLogic.apply(n, fields + ("port" to "99999"))
            fail("应抛校验异常")
        } catch (expected: IllegalArgumentException) {
            // ok
        }
    }
}
