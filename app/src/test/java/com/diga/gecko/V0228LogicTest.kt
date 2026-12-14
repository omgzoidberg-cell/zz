package com.diga.gecko

import com.diga.gecko.core.ConfigBuilder
import com.diga.gecko.core.ProxyScope
import com.diga.gecko.core.ProxySide
import com.diga.gecko.core.SideSelection
import com.diga.gecko.core.V0211Logic
import com.diga.gecko.core.V0212Logic
import com.diga.gecko.core.V025Logic
import com.diga.gecko.core.V026Logic
import com.diga.gecko.core.V0228Logic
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

/** v0.2.28：两侧各选各的节点/模式/链式 + 开关统一蓝色。 */
class V0228LogicTest {

    private fun src(path: String): String = listOf(
        File(path),
        File(System.getProperty("user.home"), "workspace/diga-gecko/$path"),
    ).firstOrNull { it.exists() }?.readText() ?: ""

    private fun node(server: String, name: String): NodeProfile =
        LinkParser.parseLink(
            "vless://11111111-2222-3333-4444-555555555555" +
                "@$server:443?type=ws&path=%2Fws" +
                "&host=cdn.example.com&security=tls&sni=$server#$name",
        ).copy(name = name)

    private val bCn = node("bcn.example.com", "浏览器国内")
    private val bForeign = node("bus.example.com", "浏览器国外")
    private val sCn = node("scn.example.com", "系统国内")
    private val sForeign = node("sus.example.com", "系统国外")

    // ------------------------------------------------ 迁移

    @Test
    fun migrateMirroredCopiesSharedSelectionToBothSides() {
        val shared = SideSelection(
            selectedId = "a", routeMode = RouteMode.AUTO,
            domesticId = "cn", foreignId = "us", chainEnabled = true,
        )
        val stale = SideSelection(selectedId = "stale")
        // 双开（两标志都开）：共用选择复制两侧，两边都开
        val dual = V0228Logic.migrate(
            ProxyScope.BROWSER, true, true, shared, stale, false,
        )
        assertTrue(dual.browserEnabled && dual.systemEnabled)
        assertEquals(shared, dual.browserSelection)
        assertEquals(shared, dual.systemSelection)
        // 仅浏览器：只开浏览器侧
        val browserOnly = V0228Logic.migrate(
            ProxyScope.BROWSER, true, false, shared, stale, false,
        )
        assertTrue(browserOnly.browserEnabled)
        assertFalse(browserOnly.systemEnabled)
        assertEquals(shared, browserOnly.systemSelection)
        // 全局系统：取系统侧那份复制两侧，只开系统侧
        val systemOnly = V0228Logic.migrate(
            ProxyScope.SYSTEM, false, true, stale, shared, false,
        )
        assertFalse(systemOnly.browserEnabled)
        assertTrue(systemOnly.systemEnabled)
        assertEquals(shared, systemOnly.browserSelection)
        assertEquals(shared, systemOnly.systemSelection)
        // 双开时系统被顶掉只清系统标志：回落仅浏览器
        val revoked = V0228Logic.migrate(
            ProxyScope.BROWSER, true, false, shared, shared, false,
        )
        assertTrue(revoked.browserEnabled)
        assertFalse(revoked.systemEnabled)
        // 都关：选择不丢
        val off = V0228Logic.migrate(
            ProxyScope.OFF, false, false, shared, stale, false,
        )
        assertFalse(off.browserEnabled || off.systemEnabled)
        assertEquals(shared, off.browserSelection)
        assertEquals(shared, off.systemSelection)
    }

    @Test
    fun migrateAlreadyIndependentNeverMirrors() {
        val browser = SideSelection(
            selectedId = "b", routeMode = RouteMode.SPLIT,
            domesticId = "bcn", foreignId = "bus", chainEnabled = true,
        )
        val system = SideSelection(
            selectedId = "s", routeMode = RouteMode.GLOBAL,
            domesticId = "scn", foreignId = "sus", chainEnabled = false,
        )
        // 已迁移：哪怕残留旧 scope，也原样保留两侧不同选择
        val migrated = V0228Logic.migrate(
            ProxyScope.SYSTEM, true, true, browser, system, true,
        )
        assertEquals(browser, migrated.browserSelection)
        assertEquals(system, migrated.systemSelection)
        // 更老双开关时代（无 scope）：同样原样保留
        val legacy = V0228Logic.migrate(
            null, false, true, browser, system, false,
        )
        assertEquals(browser, legacy.browserSelection)
        assertEquals(system, legacy.systemSelection)
        assertFalse(legacy.browserEnabled)
        assertTrue(legacy.systemEnabled)
    }

    // ------------------------------------------------ 蓝色开关

    @Test
    fun allSwitchesSolidBlueOffGray() {
        for (dark in listOf(false, true)) {
            val blue = V0228Logic.blueSwitchOnColor(dark)
            // 实心不透明、蓝通道占主导
            assertEquals(0xFF, (blue ushr 24) and 0xFF)
            assertTrue((blue and 0xFF) > ((blue shr 8) and 0xFF))
            assertTrue((blue and 0xFF) > ((blue shr 16) and 0xFF))
            // 三类自绘开关（代理/链式/设置）同蓝
            for (kind in listOf(
                V0212Logic.SWITCH_NORMAL,
                V0212Logic.SWITCH_PROXY,
                V0212Logic.SWITCH_CHAIN,
            )) {
                assertEquals(blue, V0212Logic.switchOnColor(kind, dark))
                // 实心色叠白/黑底都等于自身（不泛白）
                assertEquals(
                    blue, V0212Logic.blendOver(blue, 0xFFFFFFFF.toInt()),
                )
                assertEquals(
                    blue, V0212Logic.blendOver(blue, 0xFF000000.toInt()),
                )
            }
            // 各历史颜色入口统一到同一蓝
            assertEquals(blue, V0211Logic.proxySwitchOnColor(dark))
            assertEquals(blue, V0211Logic.normalSwitchOnColor(dark))
            assertEquals(blue, V026Logic.switchOnColor(dark))
            assertEquals(blue, V025Logic.switchOnColor(dark))
            // 关闭实心灰不变、与开启蓝可辨
            val off = V0212Logic.switchOffColor(dark)
            assertEquals(0xFF, (off ushr 24) and 0xFF)
            assertTrue(off != blue)
            // 主页入口开=蓝、关=灰
            assertEquals(
                blue, V0228Logic.homeProxyIconColor(true, false, dark),
            )
            assertEquals(
                blue, V0228Logic.homeProxyIconColor(false, true, dark),
            )
            assertTrue(
                V0228Logic.homeProxyIconColor(false, false, dark) != blue,
            )
        }
        assertEquals(0xFF007AFF.toInt(), V0228Logic.blueSwitchOnColor(false))
        assertEquals(0xFF0A84FF.toInt(), V0228Logic.blueSwitchOnColor(true))
        // 连接悬浮键已连接同蓝
        assertEquals(
            V0228Logic.blueSwitchOnColor(false),
            V025Logic.connectionFabColor(true),
        )
    }

    // ------------------------------------------------ 状态文案

    @Test
    fun statusTextsShowWhichSideOn() {
        assertEquals(
            "浏览器 开 · 分流 / 系统 开 · 全局 · 链式 · 已连接",
            V0228Logic.statusCardSubtitle(
                true, RouteMode.SPLIT, false,
                true, RouteMode.GLOBAL, true, "已连接",
            ),
        )
        assertEquals(
            "浏览器 关 / 系统 开 · 自动 · 已连接",
            V0228Logic.statusCardSubtitle(
                false, RouteMode.SPLIT, false,
                true, RouteMode.AUTO, false, "已连接",
            ),
        )
        assertEquals(
            "浏览器 关 / 系统 关 · 未连接",
            V0228Logic.statusCardSubtitle(
                false, RouteMode.SPLIT, false,
                false, RouteMode.GLOBAL, false, "未连接",
            ),
        )
        assertEquals(
            "浏览器 节点甲 / 系统 节点乙",
            V0228Logic.statusCardTitle(true, "节点甲", true, "节点乙"),
        )
        assertEquals(
            "节点甲",
            V0228Logic.statusCardTitle(true, "节点甲", true, "节点甲"),
        )
        assertEquals(
            "节点乙",
            V0228Logic.statusCardTitle(false, "节点甲", true, "节点乙"),
        )
        assertEquals(
            "还没有节点",
            V0228Logic.statusCardTitle(false, null, false, null),
        )
        assertEquals(
            "节点甲 · 分流 · 链式",
            V0228Logic.sideRowSubtitle(
                true, "节点甲", RouteMode.SPLIT, true,
            ),
        )
        assertEquals(
            "已关闭 · 节点乙 · 全局",
            V0228Logic.sideRowSubtitle(
                false, "节点乙", RouteMode.GLOBAL, false,
            ),
        )
        // 节点行另一侧标记
        assertEquals(
            " · 系统已选",
            V0228Logic.otherSideSelectedMark(
                ProxySide.BROWSER, "s", "b", "s",
            ),
        )
        assertEquals(
            "",
            V0228Logic.otherSideSelectedMark(
                ProxySide.BROWSER, "b", "b", "s",
            ),
        )
        assertEquals(
            " · 浏览器已选",
            V0228Logic.otherSideSelectedMark(
                ProxySide.SYSTEM, "b", "b", "s",
            ),
        )
    }

    @Test
    fun notificationAndVpnTextPerSide() {
        // 浏览器侧开（单独或与系统同时）才显示连接通知
        assertEquals(
            "已连接",
            V0228Logic.browserProxyNotification(true, true, true, false),
        )
        assertEquals(
            "节点不通",
            V0228Logic.browserProxyNotification(true, true, true, true),
        )
        assertNull(
            V0228Logic.browserProxyNotification(false, true, true, false),
        )
        assertNull(
            V0228Logic.browserProxyNotification(true, false, true, false),
        )
        assertNull(
            V0228Logic.browserProxyNotification(true, true, false, false),
        )
        assertEquals(
            "浏览器+系统 · 已连接",
            V0228Logic.vpnNotificationText(true, true),
        )
        assertEquals(
            "系统代理 · 已连接",
            V0228Logic.vpnNotificationText(false, true),
        )
    }

    // ------------------------------------------------ 独立配置

    private fun outboundsByTag(config: JSONObject): Map<String, JSONObject> {
        val arr = config.getJSONArray("outbounds")
        return (0 until arr.length()).associate {
            val o = arr.getJSONObject(it)
            o.optString("tag") to o
        }
    }

    private fun routeRules(config: JSONObject): List<JSONObject> {
        val arr = config.getJSONObject("route").getJSONArray("rules")
        return (0 until arr.length()).map { arr.getJSONObject(it) }
    }

    private fun dnsServersByTag(config: JSONObject): Map<String, JSONObject> {
        val arr = config.getJSONObject("dns").getJSONArray("servers")
        return (0 until arr.length()).associate {
            val o = arr.getJSONObject(it)
            o.optString("tag") to o
        }
    }

    @Test
    fun bothSidesDifferentNodesModesChain() {
        // 浏览器：分流+链式（国内一跳、国外整链）
        // 系统：全局无链式（全部走系统国外节点）
        val config = JSONObject(
            ConfigBuilder.buildDual(
                browser = ConfigBuilder.SideConfig(
                    node = bForeign, routeMode = RouteMode.SPLIT,
                    domesticNode = bCn, foreignNode = bForeign,
                    chainEnabled = true,
                ),
                system = ConfigBuilder.SideConfig(
                    node = sForeign, routeMode = RouteMode.GLOBAL,
                    domesticNode = sCn, foreignNode = sForeign,
                    chainEnabled = false,
                ),
                ruleSetDir = "/tmp/ruleset",
                listenPort = 23456,
            ),
        )
        val out = outboundsByTag(config)
        // 两侧出站是各自节点，互不串扰
        assertEquals("bus.example.com", out.getValue("browser-proxy")
            .optString("server"))
        assertEquals("bcn.example.com", out.getValue("browser-proxy-cn")
            .optString("server"))
        assertEquals("sus.example.com", out.getValue("system-proxy")
            .optString("server"))
        assertFalse(out.containsKey("system-proxy-cn"))
        // 只有浏览器侧落地 detour 国内前置
        assertEquals(
            "browser-proxy-cn",
            out.getValue("browser-proxy").optString("detour"),
        )
        assertFalse(out.getValue("system-proxy").has("detour"))
        val rules = routeRules(config)
        // 国内规则只有浏览器入站、走浏览器国内一跳；系统全局无国内规则
        val cnRules = rules.filter { it.has("rule_set") }
        assertEquals(1, cnRules.size)
        assertEquals("browser-in", cnRules[0].optString("inbound"))
        assertEquals("browser-proxy-cn", cnRules[0].optString("outbound"))
        // 两侧兜底各走各的
        val fallback = rules.filter {
            it.length() == 2 && it.has("inbound") && it.has("outbound")
        }.associate {
            it.optString("inbound") to it.optString("outbound")
        }
        assertEquals("browser-proxy", fallback["browser-in"])
        assertEquals("system-proxy", fallback["tun-in"])
        // DNS 按侧：远程解析 detour 各自出站，国内解析只浏览器侧一跳
        val dns = dnsServersByTag(config)
        assertEquals(
            "browser-proxy", dns.getValue("remote-browser")
                .optString("detour"),
        )
        assertEquals(
            "system-proxy", dns.getValue("remote-system")
                .optString("detour"),
        )
        assertEquals(
            "browser-proxy-cn", dns.getValue("remote-browser-cn")
                .optString("detour"),
        )
        assertFalse(dns.containsKey("remote-system-cn"))
    }

    @Test
    fun bothSidesAutoAndSplitChainGoogleBeforeCn() {
        // 浏览器：自动无链式；系统：分流+链式
        val config = JSONObject(
            ConfigBuilder.buildDual(
                browser = ConfigBuilder.SideConfig(
                    node = bForeign, routeMode = RouteMode.AUTO,
                    domesticNode = bCn, foreignNode = bForeign,
                    chainEnabled = false,
                ),
                system = ConfigBuilder.SideConfig(
                    node = sForeign, routeMode = RouteMode.SPLIT,
                    domesticNode = sCn, foreignNode = sForeign,
                    chainEnabled = true,
                ),
                ruleSetDir = "/tmp/ruleset",
                listenPort = 23456,
            ),
        )
        val out = outboundsByTag(config)
        assertFalse(out.getValue("browser-proxy").has("detour"))
        assertEquals(
            "system-proxy-cn",
            out.getValue("system-proxy").optString("detour"),
        )
        val rules = routeRules(config)
        // 两侧国内规则各走各自国内节点
        val cnByInbound = rules.filter { it.has("rule_set") }
            .associate {
                it.optString("inbound") to it.optString("outbound")
            }
        assertEquals("browser-proxy-cn", cnByInbound["browser-in"])
        assertEquals("system-proxy-cn", cnByInbound["tun-in"])
        // 每侧谷歌域名规则排在该侧国内规则之前、走该侧国外
        for (inbound in listOf("browser-in", "tun-in")) {
            val googleIdx = rules.indexOfFirst {
                it.optString("inbound") == inbound &&
                    it.has("domain_suffix")
            }
            val cnIdx = rules.indexOfFirst {
                it.optString("inbound") == inbound && it.has("rule_set")
            }
            assertTrue("$inbound 谷歌规则应在国内规则前",
                googleIdx in 0 until cnIdx)
            assertEquals(
                if (inbound == "browser-in") "browser-proxy"
                else "system-proxy",
                rules[googleIdx].optString("outbound"),
            )
        }
        // DNS：系统国内解析走系统国内一跳，浏览器自动国内走本地
        val dns = dnsServersByTag(config)
        assertEquals(
            "system-proxy-cn", dns.getValue("remote-system-cn")
                .optString("detour"),
        )
        assertFalse(dns.containsKey("remote-browser-cn"))
    }

    @Test
    fun singleSideConfigsUnaffectedByOtherSide() {
        // 只开浏览器（系统侧选择再怎么改也不进配置）
        val browserOnly = JSONObject(
            ConfigBuilder.buildDual(
                browser = ConfigBuilder.SideConfig(
                    node = bForeign, routeMode = RouteMode.GLOBAL,
                ),
                system = null,
                ruleSetDir = "/tmp/ruleset",
                listenPort = 23456,
            ),
        )
        assertFalse(outboundsByTag(browserOnly).containsKey("system-proxy"))
        assertTrue(
            routeRules(browserOnly).none {
                it.optString("inbound") == "tun-in"
            },
        )
        // 只开系统（浏览器入口由系统侧接管的配置形态在
        // ProxyManager 组装，这里验纯系统入站）
        val systemOnly = JSONObject(
            ConfigBuilder.buildDual(
                browser = ConfigBuilder.SideConfig(
                    node = sForeign, routeMode = RouteMode.SPLIT,
                    domesticNode = sCn, foreignNode = sForeign,
                ),
                system = ConfigBuilder.SideConfig(
                    node = sForeign, routeMode = RouteMode.SPLIT,
                    domesticNode = sCn, foreignNode = sForeign,
                ),
                ruleSetDir = "/tmp/ruleset",
                listenPort = 23456,
            ),
        )
        assertEquals(
            "sus.example.com",
            outboundsByTag(systemOnly).getValue("browser-proxy")
                .optString("server"),
        )
        // 双关直连对照：浏览器入口 direct，无节点出站
        val direct = JSONObject(
            ConfigBuilder.buildDual(
                browser = ConfigBuilder.SideConfig(direct = true),
                system = null,
                ruleSetDir = "/tmp/ruleset",
                listenPort = 23456,
            ),
        )
        assertFalse(outboundsByTag(direct).containsKey("browser-proxy"))
        assertTrue(
            routeRules(direct).any {
                it.optString("inbound") == "browser-in" &&
                    it.optString("outbound") == "direct"
            },
        )
    }

    // ------------------------------------------------ 接线与版本

    @Test
    fun wiringIndependentSidesNoTitleSwitch() {
        val main = src("app/src/main/java/com/diga/gecko/MainActivity.java")
        val manager = src(
            "app/src/main/java/com/diga/gecko/core/ProxyManager.kt",
        )
        assertTrue(main.isNotEmpty() && manager.isNotEmpty())
        // 标题双开小开关去掉
        assertFalse(main.contains("双开浏览器和系统代理"))
        assertFalse(main.contains("applyDual"))
        assertFalse(main.contains("pendingDualEnable"))
        assertFalse(main.contains("buildScopeSegments"))
        // 两侧开关行 + 编辑侧两段 + 状态卡总览
        assertTrue(main.contains("buildSideSwitchRow(ProxySide.BROWSER)"))
        assertTrue(main.contains("buildSideSwitchRow(ProxySide.SYSTEM)"))
        assertTrue(main.contains("buildEditSideSegments"))
        assertTrue(main.contains("proxyEditSide"))
        assertTrue(main.contains("\"浏览器代理开关\""))
        assertTrue(main.contains("\"系统代理开关\""))
        assertTrue(main.contains("applySideEnabled(side, checked)"))
        // 系统授权拒绝回弹不假开
        assertTrue(main.contains("pendingSystemEnable"))
        assertTrue(main.contains("系统代理需要 VPN 授权"))
        // Manager 真正独立：无镜像统一、按侧改选择
        assertFalse(manager.contains("unifySelection"))
        assertFalse(manager.contains("fun setDualEnabled"))
        assertFalse(manager.contains("fun setScope"))
        assertTrue(manager.contains("fun setSideEnabled"))
        assertTrue(manager.contains("V0228Logic.migrate"))
        assertTrue(manager.contains("PREF_INDEPENDENT_V228"))
        assertTrue(manager.contains("state.copy(selectedId = id)"))
        assertTrue(manager.contains("state.copy(systemSelectedId = id)"))
        assertTrue(manager.contains("state.copy(routeMode = mode)"))
        assertTrue(manager.contains("state.copy(systemRouteMode = mode)"))
        assertTrue(manager.contains("browserChainEnabled = enabled"))
        assertTrue(manager.contains("systemChainEnabled = enabled"))
        // 主页入口：点进代理页、图标蓝/灰（本身不是开关）
        assertTrue(main.contains("V0228Logic.INSTANCE.homeProxyIconColor"))
        // 蓝色开关接线
        assertTrue(main.contains("themeProxySwitch(sw)"))
    }

    @Test
    fun versionBumped() {
        val main = src("app/src/main/java/com/diga/gecko/MainActivity.java")
        val gradle = src("app/build.gradle.kts")
        val manual = src("manual-build.py")
        val verify = src("verify-apk.sh")
        assertTrue(main.contains("VERSION = \"0.2.29\""))
        assertTrue(gradle.contains("versionCode = 33"))
        assertTrue(gradle.contains("versionName = \"0.2.29\""))
        assertTrue(manual.contains("\"--version-name\", \"0.2.29\""))
        assertTrue(manual.contains("\"--version-code\", \"33\""))
        assertTrue(manual.contains("VERSION_CODE = 33"))
        assertTrue(manual.contains("VERSION_NAME = \"0.2.29\""))
        assertTrue(verify.contains("'0.2.29'"))
        assertTrue(verify.contains("versionCode='33'"))
    }
}
