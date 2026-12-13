package com.diga.gecko

import com.diga.gecko.core.ConfigBuilder
import com.diga.gecko.core.DualProxyLogic
import com.diga.gecko.core.ProxySide
import com.diga.gecko.data.RouteMode
import com.diga.gecko.parser.LinkParser
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeckoCoreTest {

    private val vless = "vless://11111111-2222-3333-4444-555555555555@example.com:443" +
        "?type=ws&path=%2Fws&host=cdn.example.com&security=tls&sni=example.com#test-node"
    private val hy2 = "hysteria2://password123@example.com:8443?sni=example.com#hy2-node"
    private val vmess = "vmess://22222222-3333-4444-5555-666666666666@example.com:443" +
        "?type=ws&path=%2Fvm&host=cdn.example.com&security=tls#vmess-node"
    private val wg = "wireguard://AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA%3D@example.com:51820" +
        "?publickey=BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB%3D" +
        "&address=10.0.0.2%2F32&mtu=1280#wg-node"

    @Test
    fun parseFourProtocols() {
        val result = LinkParser.parseText(listOf(vless, hy2, vmess, wg).joinToString("\n"))
        assertEquals(4, result.nodes.size)
        assertTrue(result.errors.isEmpty())
    }

    @Test
    fun directBrowserConfigHasNoProxyOutbound() {
        val config = JSONObject(
            ConfigBuilder.buildDual(
                browser = ConfigBuilder.SideConfig(direct = true),
                system = null,
                ruleSetDir = "/tmp/ruleset",
                listenPort = 23456,
            ),
        )
        val text = config.toString()
        assertTrue(text.contains("\"listen_port\":23456"))
        assertTrue(text.contains("\"outbound\":\"direct\""))
        assertFalse(text.contains("browser-proxy"))
        assertFalse(text.contains("remote-browser"))
        // 直连不拦截 UDP443（QUIC 可用）
        assertFalse(text.contains("\"action\":\"reject\""))
        assertEquals("local", config.getJSONObject("dns").getString("final"))
    }

    @Test
    fun proxiedBrowserConfigKeepsDomainPath() {
        val node = LinkParser.parseLink(vless)
        val config = JSONObject(
            ConfigBuilder.buildDual(
                browser = ConfigBuilder.SideConfig(node, RouteMode.SPLIT),
                system = null,
                ruleSetDir = "/tmp/ruleset",
                listenPort = 23456,
            ),
        )
        val text = config.toString()
        assertTrue(text.contains("browser-proxy"))
        assertTrue(text.contains("dns.alidns.com"))
        assertTrue(text.contains("\"action\":\"reject\"")) // UDP443 拦截
        assertFalse(text.contains("\"action\":\"sniff\""))
        assertFalse(text.contains("\"action\":\"resolve\""))
    }

    @Test
    fun dualConfigBothSides() {
        val node = LinkParser.parseLink(hy2)
        val config = JSONObject(
            ConfigBuilder.buildDual(
                browser = ConfigBuilder.SideConfig(node, RouteMode.GLOBAL),
                system = ConfigBuilder.SideConfig(node, RouteMode.SPLIT),
                ruleSetDir = "/tmp/ruleset",
                listenPort = 23456,
            ),
        )
        val text = config.toString()
        assertTrue(text.contains("browser-in"))
        assertTrue(text.contains("tun-in"))
        assertTrue(text.contains("system-proxy"))
        assertTrue(text.contains("hijack-dns"))
    }

    @Test
    fun autoConfigUsesDomesticAndForeign() {
        val cn = LinkParser.parseLink(vless)
        val foreign = LinkParser.parseLink(hy2)
        val config = JSONObject(
            ConfigBuilder.buildDual(
                browser = ConfigBuilder.SideConfig(
                    node = foreign,
                    routeMode = RouteMode.AUTO,
                    domesticNode = cn,
                    foreignNode = foreign,
                ),
                system = null,
                ruleSetDir = "/tmp/ruleset",
                listenPort = 23456,
            ),
        )
        assertTrue(config.toString().contains("browser-proxy-cn"))
    }

    @Test
    fun takeoverLogic() {
        assertEquals(
            ProxySide.BROWSER,
            DualProxyLogic.effectiveBrowserSide(true, true),
        )
        assertEquals(
            ProxySide.SYSTEM,
            DualProxyLogic.effectiveBrowserSide(false, true),
        )
        assertNull(DualProxyLogic.effectiveBrowserSide(false, false))
    }
}
