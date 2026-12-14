package com.diga.gecko

import com.diga.gecko.core.ConfigBuilder
import com.diga.gecko.core.ProxyScope
import com.diga.gecko.core.V0227Logic
import com.diga.gecko.data.NodeProfile
import com.diga.gecko.data.RouteMode
import com.diga.gecko.parser.LinkParser
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** v0.2.27：标题小开关双开（浏览器+系统共用同一套选择）。 */
class V0227LogicTest {

    private fun src(path: String): String = listOf(
        File(path),
        File(System.getProperty("user.home"), "workspace/diga-gecko/$path"),
    ).firstOrNull { it.exists() }?.readText() ?: ""

    private fun node(link: String, name: String): NodeProfile =
        LinkParser.parseLink(link).copy(name = name)

    private val cn = node(
        "vless://11111111-2222-3333-4444-555555555555" +
            "@cn.example.com:443?type=ws&path=%2Fws" +
            "&host=cdn.example.com&security=tls&sni=cn.example.com#cn",
        "国内",
    )
    private val foreign = node(
        "vless://22222222-3333-4444-5555-666666666666" +
            "@us.example.com:443?type=ws&path=%2Fws" +
            "&host=cdn.example.com&security=tls&sni=us.example.com#us",
        "国外",
    )

    // ------------------------------------------------ 语义

    @Test
    fun dualFlagsBothOnRegardlessUnderlyingScope() {
        for (scope in ProxyScope.values()) {
            assertTrue(V0227Logic.browserFlag(scope, true))
            assertTrue(V0227Logic.systemFlag(scope, true))
            assertTrue(V0227Logic.anyOn(scope, true))
        }
        // 非双开同 v0.2.20 单范围
        assertFalse(V0227Logic.browserFlag(ProxyScope.OFF, false))
        assertFalse(V0227Logic.systemFlag(ProxyScope.OFF, false))
        assertTrue(V0227Logic.browserFlag(ProxyScope.BROWSER, false))
        assertFalse(V0227Logic.systemFlag(ProxyScope.BROWSER, false))
        assertFalse(V0227Logic.browserFlag(ProxyScope.SYSTEM, false))
        assertTrue(V0227Logic.systemFlag(ProxyScope.SYSTEM, false))
        assertFalse(V0227Logic.anyOn(ProxyScope.OFF, false))
    }

    @Test
    fun segmentHighlightDualBothSingleOne() {
        // 双开：仅浏览器+全局系统两段同时高亮，关不高亮
        assertFalse(
            V0227Logic.segmentSelected(
                ProxyScope.OFF, ProxyScope.BROWSER, true,
            ),
        )
        assertTrue(
            V0227Logic.segmentSelected(
                ProxyScope.BROWSER, ProxyScope.BROWSER, true,
            ),
        )
        assertTrue(
            V0227Logic.segmentSelected(
                ProxyScope.SYSTEM, ProxyScope.BROWSER, true,
            ),
        )
        // 非双开：只有当前范围高亮
        assertTrue(
            V0227Logic.segmentSelected(
                ProxyScope.BROWSER, ProxyScope.BROWSER, false,
            ),
        )
        assertFalse(
            V0227Logic.segmentSelected(
                ProxyScope.SYSTEM, ProxyScope.BROWSER, false,
            ),
        )
    }

    @Test
    fun statusSubtitleDualAndSingle() {
        assertEquals(
            "浏览器+系统 · 自动 · 链式 · 已连接",
            V0227Logic.statusCardSubtitle(
                ProxyScope.BROWSER, true, RouteMode.AUTO, true, "已连接",
            ),
        )
        assertEquals(
            "浏览器+系统 · 分流 · 已连接",
            V0227Logic.statusCardSubtitle(
                ProxyScope.OFF, true, RouteMode.SPLIT, false, "已连接",
            ),
        )
        assertEquals(
            "仅浏览器 · 自动 · 链式 · 已连接",
            V0227Logic.statusCardSubtitle(
                ProxyScope.BROWSER, false, RouteMode.AUTO, true, "已连接",
            ),
        )
        assertEquals(
            "已关闭 · 点开关开启",
            V0227Logic.statusCardSubtitle(
                ProxyScope.OFF, false, RouteMode.SPLIT, false, "未连接",
            ),
        )
    }

    @Test
    fun reconcileDualFallbacks() {
        assertEquals(
            V0227Logic.DualReconcile.KEEP_DUAL,
            V0227Logic.reconcileDual(true, true, true),
        )
        // VPN 被顶掉只清系统标志：回落仅浏览器
        assertEquals(
            V0227Logic.DualReconcile.FALLBACK_BROWSER,
            V0227Logic.reconcileDual(true, true, false),
        )
        assertEquals(
            V0227Logic.DualReconcile.FALLBACK_SYSTEM,
            V0227Logic.reconcileDual(true, false, true),
        )
        assertEquals(
            V0227Logic.DualReconcile.OFF,
            V0227Logic.reconcileDual(true, false, false),
        )
        assertNull(V0227Logic.reconcileDual(false, true, true))
    }

    @Test
    fun systemRevokedScopeFallback() {
        // 双开被顶掉：回落仅浏览器，浏览器侧保持
        assertEquals(
            ProxyScope.BROWSER,
            V0227Logic.scopeAfterSystemRevoked(ProxyScope.BROWSER, true),
        )
        assertEquals(
            ProxyScope.BROWSER,
            V0227Logic.scopeAfterSystemRevoked(ProxyScope.OFF, true),
        )
        // 全局系统被顶掉：关
        assertEquals(
            ProxyScope.OFF,
            V0227Logic.scopeAfterSystemRevoked(ProxyScope.SYSTEM, false),
        )
        // 授权拒绝（本来仅浏览器/关）：不误关浏览器
        assertEquals(
            ProxyScope.BROWSER,
            V0227Logic.scopeAfterSystemRevoked(ProxyScope.BROWSER, false),
        )
        assertEquals(
            ProxyScope.OFF,
            V0227Logic.scopeAfterSystemRevoked(ProxyScope.OFF, false),
        )
    }

    @Test
    fun notificationDualShowsBrowserSide() {
        // 双开：浏览器侧开着，连接通知显示已连接/节点不通
        assertEquals(
            "已连接",
            V0227Logic.browserProxyNotification(
                ProxyScope.BROWSER, true, true, true, "节点", false,
            ),
        )
        assertEquals(
            "节点不通",
            V0227Logic.browserProxyNotification(
                ProxyScope.OFF, true, true, true, "节点", true,
            ),
        )
        // 只开全局系统：不重复显示（VPN 通知覆盖）
        assertNull(
            V0227Logic.browserProxyNotification(
                ProxyScope.SYSTEM, false, true, true, "节点", false,
            ),
        )
        // 设置关/内核未连接：不显示
        assertNull(
            V0227Logic.browserProxyNotification(
                ProxyScope.BROWSER, true, false, true, "节点", false,
            ),
        )
        assertNull(
            V0227Logic.browserProxyNotification(
                ProxyScope.BROWSER, true, true, false, "节点", false,
            ),
        )
    }

    @Test
    fun homeIconColorDualOn() {
        val on = V0227Logic.homeProxyIconColor(ProxyScope.BROWSER, false, false)
        assertEquals(
            on, V0227Logic.homeProxyIconColor(ProxyScope.OFF, true, false),
        )
        assertTrue(
            on != V0227Logic.homeProxyIconColor(ProxyScope.OFF, false, false),
        )
    }

    // ------------------------------------------------ 双开配置

    private fun dualConfig(
        mode: RouteMode,
        chain: Boolean,
    ): JSONObject {
        val side = ConfigBuilder.SideConfig(
            node = foreign,
            routeMode = mode,
            domesticNode = cn,
            foreignNode = foreign,
            chainEnabled = chain,
        )
        return JSONObject(
            ConfigBuilder.buildDual(
                browser = side,
                system = side,
                ruleSetDir = "/tmp/ruleset",
                listenPort = 23456,
            ),
        )
    }

    @Test
    fun dualConfigBothInboundsSharedSelection() {
        for (mode in RouteMode.values()) {
            for (chain in listOf(false, true)) {
                val config = dualConfig(mode, chain)
                val inbounds = config.getJSONArray("inbounds")
                val tags = (0 until inbounds.length()).map {
                    inbounds.getJSONObject(it).optString("tag")
                }
                assertTrue("browser-in" in tags)
                assertTrue("tun-in" in tags)
                // 两侧出站都在，共用同一套节点（同 server）
                val outbounds = config.getJSONArray("outbounds")
                val byTag = (0 until outbounds.length()).associate {
                    val o = outbounds.getJSONObject(it)
                    o.optString("tag") to o
                }
                assertTrue(byTag.containsKey("browser-proxy"))
                assertTrue(byTag.containsKey("system-proxy"))
                assertEquals(
                    byTag.getValue("browser-proxy").optString("server"),
                    byTag.getValue("system-proxy").optString("server"),
                )
                if (chain) {
                    // 两侧落地都 detour 各自国内前置
                    assertEquals(
                        "browser-proxy-cn",
                        byTag.getValue("browser-proxy").optString("detour"),
                    )
                    assertEquals(
                        "system-proxy-cn",
                        byTag.getValue("system-proxy").optString("detour"),
                    )
                }
                // 路由规则按入站区分，两侧都有兜底
                val rules = config.getJSONObject("route")
                    .getJSONArray("rules")
                val inboundRules = (0 until rules.length()).map {
                    rules.getJSONObject(it).optString("inbound")
                }
                assertTrue("browser-in" in inboundRules)
                assertTrue("tun-in" in inboundRules)
            }
        }
    }

    @Test
    fun dualSplitCnOneHopBothSides() {
        val config = dualConfig(RouteMode.SPLIT, chain = true)
        val rules = config.getJSONObject("route").getJSONArray("rules")
        val cnOutbounds = mutableSetOf<String>()
        for (i in 0 until rules.length()) {
            val r = rules.getJSONObject(i)
            if (r.has("rule_set")) cnOutbounds += r.optString("outbound")
        }
        // 国内规则两侧各走各自国内节点一跳
        assertTrue("browser-proxy-cn" in cnOutbounds)
        assertTrue("system-proxy-cn" in cnOutbounds)
        // DNS 两侧远程解析都在
        val servers = config.getJSONObject("dns").getJSONArray("servers")
        val dnsTags = (0 until servers.length()).map {
            servers.getJSONObject(it).optString("tag")
        }
        assertTrue(dnsTags.any { it.contains("browser") })
        assertTrue(dnsTags.any { it.contains("system") })
    }

    // ------------------------------------------------ 接线与版本

    @Test
    fun wiringTitleSwitchAuthAndRevoke() {
        val main = src("app/src/main/java/com/diga/gecko/MainActivity.java")
        val manager = src(
            "app/src/main/java/com/diga/gecko/core/ProxyManager.kt",
        )
        assertTrue(main.isNotEmpty() && manager.isNotEmpty())
        // 标题旁双开开关 + 内容描述
        assertTrue(main.contains("双开浏览器和系统代理"))
        assertTrue(main.contains("applyDual(checked)"))
        assertTrue(main.contains("pendingDualEnable"))
        // 授权拒绝回弹：pending 清除 + 不假开
        assertTrue(main.contains("pendingDualEnable = false"))
        // 状态卡/三段/主页/通知双开感知
        assertTrue(main.contains("V0227Logic.INSTANCE.statusCardSubtitle"))
        assertTrue(main.contains("V0227Logic.INSTANCE.segmentSelected"))
        assertTrue(main.contains("V0227Logic.INSTANCE.homeProxyIconColor"))
        assertTrue(
            main.contains("V0227Logic.INSTANCE.browserProxyNotification"),
        )
        assertTrue(main.contains("proxy.isProxyOn()"))
        // Manager 双开状态机
        assertTrue(manager.contains("fun setDualEnabled"))
        assertTrue(manager.contains("fun setMasterEnabled"))
        assertTrue(manager.contains("V0227Logic.reconcileDual"))
        assertTrue(manager.contains("V0227Logic.scopeAfterSystemRevoked"))
        assertTrue(manager.contains("浏览器+系统 · 已连接"))
    }

    @Test
    fun versionBumped() {
        val main = src("app/src/main/java/com/diga/gecko/MainActivity.java")
        val gradle = src("app/build.gradle.kts")
        val manual = src("manual-build.py")
        assertTrue(main.contains("VERSION = \"0.2.27\""))
        assertTrue(gradle.contains("versionCode = 31"))
        assertTrue(gradle.contains("versionName = \"0.2.27\""))
        assertTrue(manual.contains("\"--version-name\", \"0.2.27\""))
        assertTrue(manual.contains("\"--version-code\", \"31\""))
        assertTrue(manual.contains("VERSION_CODE = 31"))
        assertTrue(manual.contains("VERSION_NAME = \"0.2.27\""))
    }
}
