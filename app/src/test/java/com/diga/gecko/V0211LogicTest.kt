package com.diga.gecko

import com.diga.gecko.core.ConfigBuilder
import com.diga.gecko.core.ProxySide
import com.diga.gecko.core.V0211Logic
import com.diga.gecko.data.NodeProfile
import com.diga.gecko.data.NodeStore
import com.diga.gecko.data.Protocol
import com.diga.gecko.data.RouteMode
import com.diga.gecko.parser.LinkParser
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class V0211LogicTest {

    private fun node(link: String, name: String): NodeProfile =
        LinkParser.parseLink(link).copy(name = name)

    private val vlessCn = node(
        "vless://11111111-2222-3333-4444-555555555555@cn.example.com:443" +
            "?type=ws&path=%2Fws&host=cdn.example.com&security=tls" +
            "&sni=cn.example.com#cn",
        "国内VLESS",
    )
    private val vlessForeign = node(
        "vless://22222222-3333-4444-5555-666666666666@us.example.com:443" +
            "?type=ws&path=%2Fws&host=cdn.example.com&security=tls" +
            "&sni=us.example.com#us",
        "国外VLESS",
    )
    private val vmessForeign = node(
        "vmess://33333333-4444-5555-6666-777777777777@us.example.com:443" +
            "?type=ws&path=%2Fvm&host=cdn.example.com&security=tls#vm",
        "国外VMess",
    )
    private val hy2Cn = node(
        "hysteria2://password123@cn.example.com:8443?sni=cn.example.com#hycn",
        "国内Hy2",
    )
    private val hy2Foreign = node(
        "hysteria2://password123@us.example.com:8443?sni=us.example.com#hyus",
        "国外Hy2",
    )
    private val wgCn = node(
        "wireguard://AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA%3D" +
            "@cn.example.com:51820" +
            "?publickey=BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB%3D" +
            "&address=10.0.0.2%2F32&mtu=1280#wgcn",
        "国内WG",
    )
    private val wgForeign = node(
        "wireguard://AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA%3D" +
            "@us.example.com:51820" +
            "?publickey=BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB%3D" +
            "&address=10.0.0.2%2F32&mtu=1280#wgus",
        "国外WG",
    )

    private fun side(
        mode: RouteMode,
        chain: Boolean,
        domestic: NodeProfile? = vlessCn,
        foreign: NodeProfile? = vlessForeign,
    ) = ConfigBuilder.SideConfig(
        node = foreign,
        routeMode = mode,
        domesticNode = domestic,
        foreignNode = foreign,
        chainEnabled = chain,
    )

    private fun build(
        browser: ConfigBuilder.SideConfig?,
        system: ConfigBuilder.SideConfig? = null,
    ): JSONObject = JSONObject(
        ConfigBuilder.buildDual(
            browser = browser,
            system = system,
            ruleSetDir = "/tmp/ruleset",
            listenPort = 23456,
            clashApiPort = 34567,
        ),
    )

    /** 国内规则集规则的出站，无此规则返回 null。 */
    private fun cnRuleOutbound(config: JSONObject): String? {
        val rules = config.getJSONObject("route").getJSONArray("rules")
        for (i in 0 until rules.length()) {
            val r = rules.getJSONObject(i)
            val sets = r.optJSONArray("rule_set") ?: continue
            val names = (0 until sets.length()).map { sets.optString(it) }
            if ("geosite-cn" in names) return r.optString("outbound")
        }
        return null
    }

    /** browser-in 兜底规则（只有 inbound+outbound）的出站。 */
    private fun finalInboundOutbound(config: JSONObject): String? {
        val rules = config.getJSONObject("route").getJSONArray("rules")
        for (i in 0 until rules.length()) {
            val r = rules.getJSONObject(i)
            if (r.optString("inbound") == "browser-in" &&
                r.length() == 2 && r.has("outbound")
            ) {
                return r.optString("outbound")
            }
        }
        return null
    }

    private fun outbound(config: JSONObject, tag: String): JSONObject? {
        for (key in listOf("outbounds", "endpoints")) {
            val arr = config.optJSONArray(key) ?: continue
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (o.optString("tag") == tag) return o
            }
        }
        return null
    }

    /** 路由规则下标：按匹配字段找第一条，找不到 -1。 */
    private fun routeRuleIndex(
        config: JSONObject,
        match: (JSONObject) -> Boolean,
    ): Int {
        val rules = config.getJSONObject("route").getJSONArray("rules")
        for (i in 0 until rules.length()) {
            if (match(rules.getJSONObject(i))) return i
        }
        return -1
    }

    private fun dnsServerDetour(config: JSONObject, tag: String): String? {
        val servers = config.getJSONObject("dns").getJSONArray("servers")
        for (i in 0 until servers.length()) {
            val srv = servers.getJSONObject(i)
            if (srv.optString("tag") == tag) {
                return srv.optString("detour").takeIf { it.isNotEmpty() }
            }
        }
        return null
    }

    /** DNS 规则里某匹配的 evaluate 主 server tag。 */
    private fun dnsEvalServer(
        config: JSONObject,
        match: (JSONObject) -> Boolean,
    ): String? {
        val rules = config.getJSONObject("dns").getJSONArray("rules")
        for (i in 0 until rules.length()) {
            val r = rules.getJSONObject(i)
            if (r.optString("action") == "evaluate" && match(r)) {
                return r.optString("server")
            }
        }
        return null
    }

    @Test
    fun chainOffConfigIdenticalToDefault() {
        // 链式关（显式 false）与旧版默认参数生成的配置逐字一致，
        // 且不出现 detour 到国内出站、不多出国内出站（分流模式）
        for (mode in RouteMode.values()) {
            val legacy = ConfigBuilder.buildDual(
                browser = ConfigBuilder.SideConfig(
                    node = vlessForeign, routeMode = mode,
                    domesticNode = vlessCn, foreignNode = vlessForeign,
                ),
                system = ConfigBuilder.SideConfig(
                    node = vlessForeign, routeMode = mode,
                    domesticNode = vlessCn, foreignNode = vlessForeign,
                ),
                ruleSetDir = "/tmp/ruleset", listenPort = 23456,
                clashApiPort = 34567,
            )
            val chainOff = ConfigBuilder.buildDual(
                browser = side(mode, chain = false),
                system = side(mode, chain = false),
                ruleSetDir = "/tmp/ruleset", listenPort = 23456,
                clashApiPort = 34567,
            )
            assertEquals("mode=$mode 链关配置应与旧版一致", legacy, chainOff)
            assertFalse(chainOff.contains("\"detour\":\"browser-proxy-cn\""))
            assertFalse(chainOff.contains("\"detour\":\"system-proxy-cn\""))
        }
        // 分流+链关：没有国内出站（旧行为）
        val split = build(side(RouteMode.SPLIT, chain = false))
        assertNull(outbound(split, "browser-proxy-cn"))
        assertNull(outbound(split, "browser-proxy")!!.optString("detour")
            .takeIf { it.isNotEmpty() })
    }

    @Test
    fun chainOnDetourDnsAndRoutingPerMode() {
        // 分流+链（v0.2.26）：国外出站 detour 国内，国内规则
        // 只走国内节点一跳（不再直连），其余走链；国内域名
        // 解析走国内节点一跳 DNS，国外/谷歌远程解析走整链
        val split = build(side(RouteMode.SPLIT, chain = true))
        assertEquals(
            "browser-proxy-cn",
            outbound(split, "browser-proxy")!!.getString("detour"),
        )
        assertNotNull(outbound(split, "browser-proxy-cn"))
        assertEquals("browser-proxy-cn", cnRuleOutbound(split))
        assertEquals("browser-proxy", finalInboundOutbound(split))
        // DNS server detour：远程（国外）走链、国内走国内一跳
        assertEquals(
            "browser-proxy", dnsServerDetour(split, "remote-browser"),
        )
        assertEquals(
            "browser-proxy-cn",
            dnsServerDetour(split, "remote-browser-cn"),
        )
        assertEquals(
            "browser-proxy-cn",
            dnsServerDetour(split, "remote-browser-cn-backup"),
        )
        // DNS 规则：谷歌强制远程、国内走国内 DNS、其余远程
        assertEquals(
            "remote-browser",
            dnsEvalServer(split) { it.has("domain_suffix") },
        )
        assertEquals(
            "remote-browser-cn",
            dnsEvalServer(split) {
                it.optString("rule_set") == "geosite-cn"
            },
        )
        // 路由规则顺序：私有直连 -> 谷歌强制国外（链）->
        // 国内规则（国内一跳）-> 兜底（链）
        val privateIdx = routeRuleIndex(split) {
            it.optBoolean("ip_is_private", false)
        }
        val googleIdx = routeRuleIndex(split) { it.has("domain_suffix") }
        val cnIdx = routeRuleIndex(split) { it.has("rule_set") }
        val finalIdx = routeRuleIndex(split) {
            it.optString("inbound") == "browser-in" && it.length() == 2
        }
        assertTrue("私有规则缺失", privateIdx >= 0)
        assertTrue("谷歌规则须在国内规则之前", googleIdx in 0 until cnIdx)
        assertTrue("私有直连须在国内规则之前", privateIdx < cnIdx)
        assertTrue("兜底须在国内规则之后", finalIdx > cnIdx)
        val rules = split.getJSONObject("route").getJSONArray("rules")
        assertEquals(
            "direct", rules.getJSONObject(privateIdx).optString("outbound"),
        )
        assertEquals(
            "browser-proxy",
            rules.getJSONObject(googleIdx).optString("outbound"),
        )
        assertEquals(
            "browser-proxy-cn",
            rules.getJSONObject(cnIdx).optString("outbound"),
        )

        // 自动+链：国内规则走国内节点（不进链），其余走链，
        // 国内 DNS 同样走国内一跳
        val auto = build(side(RouteMode.AUTO, chain = true))
        assertEquals(
            "browser-proxy-cn",
            outbound(auto, "browser-proxy")!!.getString("detour"),
        )
        assertEquals("browser-proxy-cn", cnRuleOutbound(auto))
        assertEquals("browser-proxy", finalInboundOutbound(auto))
        assertEquals(
            "remote-browser-cn",
            dnsEvalServer(auto) {
                it.optString("rule_set") == "geosite-cn"
            },
        )

        // 全局+链：无国内分流规则，全部（除私有地址）走链，
        // 无国内 DNS（全部远程解析走链）
        val global = build(side(RouteMode.GLOBAL, chain = true))
        assertEquals(
            "browser-proxy-cn",
            outbound(global, "browser-proxy")!!.getString("detour"),
        )
        assertNull(cnRuleOutbound(global))
        assertEquals("browser-proxy", finalInboundOutbound(global))
        assertNull(dnsServerDetour(global, "remote-browser-cn"))
        val gPrivateIdx = routeRuleIndex(global) {
            it.optBoolean("ip_is_private", false)
        }
        assertTrue(gPrivateIdx >= 0)
        assertEquals(
            "direct",
            global.getJSONObject("route").getJSONArray("rules")
                .getJSONObject(gPrivateIdx).optString("outbound"),
        )

        // 非链式不破坏：分流国内直连+本地解析，自动国内走
        // 国内节点（原有行为），且无国内 DNS server
        val splitOff = build(side(RouteMode.SPLIT, chain = false))
        assertEquals("direct", cnRuleOutbound(splitOff))
        assertEquals(
            "local",
            dnsEvalServer(splitOff) {
                it.optString("rule_set") == "geosite-cn"
            },
        )
        assertNull(dnsServerDetour(splitOff, "remote-browser-cn"))
        val autoOff = build(side(RouteMode.AUTO, chain = false))
        assertEquals("browser-proxy-cn", cnRuleOutbound(autoOff))
        assertEquals(
            "local",
            dnsEvalServer(autoOff) {
                it.optString("rule_set") == "geosite-cn"
            },
        )

        // 双开各自独立：浏览器链开、系统链关，系统出站无 detour
        val dual = build(
            side(RouteMode.SPLIT, chain = true),
            side(RouteMode.SPLIT, chain = false),
        )
        assertEquals(
            "browser-proxy-cn",
            outbound(dual, "browser-proxy")!!.getString("detour"),
        )
        assertTrue(
            outbound(dual, "system-proxy")!!.optString("detour").isEmpty(),
        )
        assertNull(outbound(dual, "system-proxy-cn"))
    }

    @Test
    fun chainValidationBlocksMissingSameAndUdpCombos() {
        assertTrue(V0211Logic.chainError(null, null)!!.contains("国内"))
        assertTrue(V0211Logic.chainError(null, vlessForeign)!!
            .contains("缺国内"))
        assertTrue(V0211Logic.chainError(vlessCn, null)!!
            .contains("缺国外"))
        assertTrue(V0211Logic.chainError(vlessCn, vlessCn)!!
            .contains("同一个节点"))
        // UDP 落地 + TCP 前置阻止；UDP 前置放行；TCP 落地全放行
        assertNotNull(V0211Logic.chainError(vlessCn, hy2Foreign))
        assertNotNull(V0211Logic.chainError(vlessCn, wgForeign))
        assertNull(V0211Logic.chainError(hy2Cn, hy2Foreign))
        assertNull(V0211Logic.chainError(wgCn, wgForeign))
        assertNull(V0211Logic.chainError(hy2Cn, wgForeign))
        assertNull(V0211Logic.chainError(wgCn, hy2Foreign))
        assertNull(V0211Logic.chainError(vlessCn, vlessForeign))
        assertNull(V0211Logic.chainError(vlessCn, vmessForeign))
        assertNull(V0211Logic.chainError(hy2Cn, vlessForeign))
        assertNull(V0211Logic.chainError(wgCn, vmessForeign))

        // ConfigBuilder 生成时同样拦截（fail closed，不生成坏配置）
        for ((cn, foreign) in listOf(
            null to vlessForeign,
            vlessCn to null,
            vlessCn to vlessCn,
            vlessCn to hy2Foreign,
        )) {
            try {
                build(side(RouteMode.SPLIT, chain = true, cn, foreign))
                fail("无效链式组合应抛错 cn=$cn foreign=$foreign")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message!!.isNotBlank())
            }
        }
    }

    @Test
    fun chainProtocolMatrix() {
        // 16 组合矩阵与 chainProtocolAllowed 一致
        for (domestic in Protocol.values()) {
            for (foreign in Protocol.values()) {
                val expected = foreign == Protocol.VLESS ||
                    foreign == Protocol.VMESS ||
                    domestic == Protocol.HYSTERIA2 ||
                    domestic == Protocol.WIREGUARD
                assertEquals(
                    "$domestic -> $foreign",
                    expected,
                    V0211Logic.chainProtocolAllowed(domestic, foreign),
                )
            }
        }
        // 允许的组合都能生成带 detour 的配置（含 WG endpoint detour）
        val allowed = listOf(
            vlessCn to vlessForeign, vlessCn to vmessForeign,
            hy2Cn to hy2Foreign, wgCn to wgForeign,
            hy2Cn to wgForeign, wgCn to hy2Foreign,
            hy2Cn to vlessForeign, wgCn to vmessForeign,
        )
        for ((cn, foreign) in allowed) {
            val config = build(side(RouteMode.SPLIT, chain = true, cn, foreign))
            assertEquals(
                "${cn.protocol} -> ${foreign.protocol}",
                "browser-proxy-cn",
                outbound(config, "browser-proxy")!!.getString("detour"),
            )
            assertNotNull(outbound(config, "browser-proxy-cn"))
        }
    }

    @Test
    fun chainStateDefaultOffAndPersistedPerSide() {
        // 老数据无链式字段：两侧默认关
        val legacy = NodeStore.fromJson(JSONObject("{}"))
        assertFalse(legacy.browserChainEnabled)
        assertFalse(legacy.systemChainEnabled)
        assertFalse(legacy.browserSelection.chainEnabled)
        assertFalse(legacy.systemSelection.chainEnabled)
        // 往返持久化：两侧独立记住
        val state = NodeStore.State(
            browserChainEnabled = true, systemChainEnabled = false,
        )
        val restored = NodeStore.fromJson(NodeStore.toJson(state))
        assertTrue(restored.browserChainEnabled)
        assertFalse(restored.systemChainEnabled)
        assertTrue(restored.browserSelection.chainEnabled)
    }

    @Test
    fun footerColumnsRedSwitchAndLatencyText() {
        assertEquals(listOf("系统", "浏览器", "订阅"),
            V0211Logic.PROXY_COLUMN_TITLES)
        assertEquals(96, V0211Logic.proxyFooterHeightDp())
        assertTrue(V0211Logic.PROXY_SWITCH_SCALE > 1f)
        // 代理开关开启红色（R 通道占主导），普通开关仍绿色（G 占主导）
        for (dark in listOf(false, true)) {
            val red = V0211Logic.proxySwitchOnColor(dark)
            val r = (red shr 16) and 0xFF
            val g = (red shr 8) and 0xFF
            val b = red and 0xFF
            assertTrue("dark=$dark 代理开关应红色", r > g && r > b)
            val green = V0211Logic.normalSwitchOnColor(dark)
            val gr = (green shr 16) and 0xFF
            val gg = (green shr 8) and 0xFF
            assertTrue("dark=$dark 普通开关应绿色", gg > gr)
            assertTrue(red != V0211Logic.proxySwitchOffColor(dark))
        }
        // 延迟文案：没开 --、测中 …、测通 Nms、测不通 --
        assertEquals("--", V0211Logic.latencyText(false, false, 128))
        assertEquals("…", V0211Logic.latencyText(true, true, null))
        assertEquals("128ms", V0211Logic.latencyText(true, false, 128))
        assertEquals("--", V0211Logic.latencyText(true, false, null))
        // 分侧测速路径按 tag 分离，地址为用户指定的 generate_204
        assertEquals("browser-proxy", V0211Logic.outboundTag(ProxySide.BROWSER))
        assertEquals("system-proxy", V0211Logic.outboundTag(ProxySide.SYSTEM))
        val browserPath = V0211Logic.clashDelayPath(ProxySide.BROWSER)
        val systemPath = V0211Logic.clashDelayPath(ProxySide.SYSTEM)
        assertTrue(browserPath.startsWith("/proxies/browser-proxy/delay?"))
        assertTrue(systemPath.startsWith("/proxies/system-proxy/delay?"))
        assertTrue(browserPath.contains("generate_204"))
        assertEquals(
            "国内VLESS → 国外VLESS",
            V0211Logic.chainSubtitle(true, vlessCn, vlessForeign),
        )
        assertEquals(
            "国内节点做前置，国外节点做落地",
            V0211Logic.chainSubtitle(false, vlessCn, vlessForeign),
        )
    }

    @Test
    fun sourceWiringFooterChainAndVersion() {
        val main = listOf(
            File("app/src/main/java/com/diga/gecko/MainActivity.java"),
            File(System.getProperty("user.home"),
                "workspace/diga-gecko/app/src/main/java/com/diga/gecko/" +
                    "MainActivity.java"),
        ).firstOrNull { it.exists() }?.readText() ?: return
        assertTrue(main.contains("VERSION = \"0.2.27\""))
        // v0.2.20 混合式：状态卡总开关+范围三段，底部三列去掉
        assertTrue(main.contains("buildStatusCard"))
        assertTrue(main.contains("buildScopeSegments"))
        assertTrue(!main.contains("proxyColumn("))
        assertTrue(main.contains("measureLatency()"))
        // 链式行与校验提示接线
        assertTrue(main.contains("\"链式代理\""))
        assertTrue(main.contains("setChainEnabled(activeSide, checked)"))
        assertTrue(main.contains("链式代理已自动关闭"))
    }
}
