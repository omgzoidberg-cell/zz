package com.diga.gecko

import com.diga.gecko.core.ConfigBuilder
import com.diga.gecko.data.RouteMode
import com.diga.gecko.parser.LinkParser
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v0.2.29：修 vivo 多开分身在本体开系统代理时没网。
 * 根因：TUN 按包名排除自身波及同包名分身（不同 user）。
 * 改法：去掉包名排除，防回环改靠 protect()——且 protect
 * 只在 route.auto_detect_interface=true 时才被内核挂到
 * 出站拨号上（旧配置为 false，protect 实际从未被调用），
 * 因此有系统侧入站时置 true、仅浏览器侧保持 false。
 */
class V0229LogicTest {

    private fun src(path: String): String = listOf(
        File(path),
        File(System.getProperty("user.home"), "workspace/diga-gecko/$path"),
    ).firstOrNull { it.exists() }?.readText() ?: ""

    private fun node(server: String, name: String) =
        LinkParser.parseLink(
            "vless://11111111-2222-3333-4444-555555555555" +
                "@$server:443?type=ws&path=%2Fws" +
                "&host=cdn.example.com&security=tls&sni=$server#$name",
        ).copy(name = name)

    private val bNode = node("bus.example.com", "浏览器国外")
    private val sNode = node("sus.example.com", "系统国外")
    private val sCn = node("scn.example.com", "系统国内")

    @Test
    fun noPackageExclusionInVpnService() {
        val vpn = src(
            "app/src/main/java/com/diga/gecko/core/BoxVpnService.kt",
        )
        assertTrue(vpn.isNotEmpty())
        // 按包名排除自身的方法调用不得再出现（注释里也不写
        // 方法名，免得 verify-apk 的 dex 字符串检查误判）
        assertFalse(vpn.contains("addDisallowedApplication"))
        // v0.2.30 起改为枚举全部包名加入 allowed 列表
        // （不设列表时 uid 段只覆盖本体 user，分身仍没网；
        // 详见 V0230LogicTest），此处不再断言无 allowed
        assertTrue(vpn.contains("addAllowedApplication"))
        // TUN 仍正常建立：地址/路由/DNS 照旧
        assertTrue(vpn.contains("builder.establish()"))
        assertTrue(vpn.contains("builder.addRoute(\"0.0.0.0\", 0)"))
        assertTrue(vpn.contains("builder.addDnsServer"))
    }

    @Test
    fun protectPathExistsAndChecksResult() {
        val core = src(
            "app/src/main/java/com/diga/gecko/core/CoreController.kt",
        )
        assertTrue(core.isNotEmpty())
        assertTrue(
            core.contains(
                "override fun usePlatformAutoDetectInterfaceControl(): Boolean = true",
            ),
        )
        assertTrue(core.contains("override fun autoDetectInterfaceControl(fd: Int)"))
        assertTrue(core.contains("service.protect(fd)"))
        // protect 失败要留日志，不能静默回环
        assertTrue(core.contains("protect(fd) failed"))
    }

    @Test
    fun autoDetectInterfaceOnlyWithSystemSide() {
        // 双开：有 TUN，auto_detect_interface 必须 true，
        // 否则 protect 不会被内核调用、出站回环进 TUN
        val dual = JSONObject(
            ConfigBuilder.buildDual(
                browser = ConfigBuilder.SideConfig(
                    node = bNode, routeMode = RouteMode.GLOBAL,
                ),
                system = ConfigBuilder.SideConfig(
                    node = sNode, routeMode = RouteMode.SPLIT,
                    domesticNode = sCn, foreignNode = sNode,
                ),
                ruleSetDir = "/tmp/ruleset",
                listenPort = 23456,
            ),
        )
        assertTrue(
            dual.getJSONObject("route")
                .getBoolean("auto_detect_interface"),
        )
        // TUN 入站参数不变：auto_route 开、strict_route 关、
        // 无 exclude_package/include_package 包名过滤
        val tun = (0 until dual.getJSONArray("inbounds").length())
            .map { dual.getJSONArray("inbounds").getJSONObject(it) }
            .first { it.optString("type") == "tun" }
        assertTrue(tun.getBoolean("auto_route"))
        assertFalse(tun.getBoolean("strict_route"))
        assertFalse(tun.has("exclude_package"))
        assertFalse(tun.has("include_package"))
        // 浏览器侧 mixed 入站仍只绑 loopback
        val mixed = (0 until dual.getJSONArray("inbounds").length())
            .map { dual.getJSONArray("inbounds").getJSONObject(it) }
            .first { it.optString("type") == "mixed" }
        assertEquals("127.0.0.1", mixed.optString("listen"))

        // 单开系统（浏览器入口接管形态同理有 TUN）：true
        val systemOnly = JSONObject(
            ConfigBuilder.buildDual(
                browser = ConfigBuilder.SideConfig(
                    node = sNode, routeMode = RouteMode.GLOBAL,
                ),
                system = ConfigBuilder.SideConfig(
                    node = sNode, routeMode = RouteMode.GLOBAL,
                ),
                ruleSetDir = "/tmp/ruleset",
                listenPort = 23456,
            ),
        )
        assertTrue(
            systemOnly.getJSONObject("route")
                .getBoolean("auto_detect_interface"),
        )

        // 仅浏览器 / 双关直连：无 TUN，保持 false，
        // 拨号行为与 v0.2.28 一致
        val browserOnly = JSONObject(
            ConfigBuilder.buildDual(
                browser = ConfigBuilder.SideConfig(
                    node = bNode, routeMode = RouteMode.GLOBAL,
                ),
                system = null,
                ruleSetDir = "/tmp/ruleset",
                listenPort = 23456,
            ),
        )
        assertFalse(
            browserOnly.getJSONObject("route")
                .getBoolean("auto_detect_interface"),
        )
        val direct = JSONObject(
            ConfigBuilder.buildDual(
                browser = ConfigBuilder.SideConfig(direct = true),
                system = null,
                ruleSetDir = "/tmp/ruleset",
                listenPort = 23456,
            ),
        )
        assertFalse(
            direct.getJSONObject("route")
                .getBoolean("auto_detect_interface"),
        )
    }

    @Test
    fun dualSidesStillIndependent() {
        // v0.2.28 两侧各选各的节点行为不变
        val dual = JSONObject(
            ConfigBuilder.buildDual(
                browser = ConfigBuilder.SideConfig(
                    node = bNode, routeMode = RouteMode.GLOBAL,
                ),
                system = ConfigBuilder.SideConfig(
                    node = sNode, routeMode = RouteMode.GLOBAL,
                ),
                ruleSetDir = "/tmp/ruleset",
                listenPort = 23456,
            ),
        )
        val out = (0 until dual.getJSONArray("outbounds").length())
            .map { dual.getJSONArray("outbounds").getJSONObject(it) }
            .associateBy { it.optString("tag") }
        assertEquals(
            "bus.example.com",
            out.getValue("browser-proxy").optString("server"),
        )
        assertEquals(
            "sus.example.com",
            out.getValue("system-proxy").optString("server"),
        )
        // direct 出站仍在（分流国内/私有直连靠它拨号，
        // 同样经 DefaultDialer 被 protect 覆盖）
        assertEquals("direct", out.getValue("direct").optString("type"))
    }

    @Test
    fun versionBumped() {
        val main = src("app/src/main/java/com/diga/gecko/MainActivity.java")
        val gradle = src("app/build.gradle.kts")
        val manual = src("manual-build.py")
        val verify = src("verify-apk.sh")
        assertTrue(main.contains("VERSION = \"0.2.30\""))
        assertTrue(gradle.contains("versionCode = 34"))
        assertTrue(gradle.contains("versionName = \"0.2.30\""))
        assertTrue(manual.contains("\"--version-name\", \"0.2.30\""))
        assertTrue(manual.contains("\"--version-code\", \"34\""))
        assertTrue(manual.contains("VERSION_CODE = 34"))
        assertTrue(manual.contains("VERSION_NAME = \"0.2.30\""))
        assertTrue(verify.contains("'0.2.30'"))
        assertTrue(verify.contains("versionCode='34'"))
        // verify 必须拦住包名排除方法引用回包
        assertTrue(verify.contains("addDisallowedApplication"))
    }
}
