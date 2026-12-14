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
 * v0.2.30：真机 v0.2.29 分身仍没网（分身代理全关、本体开
 * 系统代理），继续修多开分身。
 * 根因：AOSP Vpn.java 不设 allowed/disallowed 时 VPN uid 段
 * 只覆盖 VPN 所属 user，vivo 分身（clone user）uid 不在段
 * 内，默认网络指向 VPN 但流量被丢。按包名列 allowed 时
 * 平台把该包名应用到所有副本，分身才被纳入。
 * 改法：establish 前枚举全部已装包名（QUERY_ALL_PACKAGES）
 * 逐个 addAllowedApplication（含自身），单个失败跳过，
 * 枚举为空/异常回退不设列表并打日志；防回环仍靠 protect。
 * 另修 TUN 只有 IPv4 地址却加 ::/0 路由的 IPv6 黑洞：
 * TUN address 改双栈（sing-box 官方示例）。
 */
class V0230LogicTest {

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

    private fun tunOf(config: JSONObject): JSONObject =
        (0 until config.getJSONArray("inbounds").length())
            .map { config.getJSONArray("inbounds").getJSONObject(it) }
            .first { it.optString("type") == "tun" }

    @Test
    fun allowedEnumerationWiring() {
        val vpn = src(
            "app/src/main/java/com/diga/gecko/core/BoxVpnService.kt",
        )
        assertTrue(vpn.isNotEmpty())
        // 枚举全部已装包名并逐个加入 allowed（含自身）
        assertTrue(vpn.contains("getInstalledApplications"))
        assertTrue(vpn.contains("builder.addAllowedApplication(pkg)"))
        assertTrue(vpn.contains("names.add(packageName)"))
        assertTrue(vpn.contains("addAllInstalledAsAllowed(builder)"))
        // 必须在 establish 之前完成枚举加入
        assertTrue(
            vpn.indexOf("addAllInstalledAsAllowed(builder)") <
                vpn.indexOf("builder.establish()"),
        )
        // 仍不按包名排除任何应用（排除会波及分身）
        assertFalse(vpn.contains("addDisallowedApplication"))
        // 机制与代价注释写清：clone user、新装应用重开纳入
        assertTrue(vpn.contains("clone user"))
        assertTrue(vpn.contains("新装"))
        assertTrue(vpn.contains("重开"))
        // manifest 声明 QUERY_ALL_PACKAGES，否则枚举不全
        val manifest = src("app/src/main/AndroidManifest.xml")
        assertTrue(
            manifest.contains(
                "android.permission.QUERY_ALL_PACKAGES",
            ),
        )
        // verify-apk 拦住 allowed 枚举/权限/双栈地址回退
        val verify = src("verify-apk.sh")
        assertTrue(verify.contains("addAllowedApplication"))
        assertTrue(verify.contains("getInstalledApplications"))
        assertTrue(verify.contains("QUERY_ALL_PACKAGES"))
        assertTrue(verify.contains("fdfe:dcba:9876::1/126"))
    }

    @Test
    fun fallbackAndPerPackageSkip() {
        val vpn = src(
            "app/src/main/java/com/diga/gecko/core/BoxVpnService.kt",
        )
        // 单个包名失败跳过不崩
        assertTrue(
            vpn.contains(
                "runCatching { builder.addAllowedApplication(pkg) }",
            ),
        )
        assertTrue(vpn.contains("addAllowedApplication skip"))
        // 枚举为空/异常回退不设列表（旧行为）并打日志
        assertTrue(vpn.contains("packages.isNullOrEmpty()"))
        assertTrue(vpn.contains("fall back to no allowed list"))
        assertTrue(vpn.contains("Log.e("))
        assertTrue(vpn.contains("Log.w("))
        // 成功加入数量留日志，真机可核对枚举规模
        assertTrue(vpn.contains("allowed applications:"))
    }

    @Test
    fun tunDualStackAddress() {
        // 系统分流、系统全局、双开三种形态 TUN 地址都是双栈
        val configs = listOf(
            ConfigBuilder.buildDual(
                browser = ConfigBuilder.SideConfig(direct = true),
                system = ConfigBuilder.SideConfig(
                    node = sNode, routeMode = RouteMode.SPLIT,
                    domesticNode = sCn, foreignNode = sNode,
                ),
                ruleSetDir = "/tmp/ruleset",
                listenPort = 23456,
            ),
            ConfigBuilder.buildDual(
                browser = ConfigBuilder.SideConfig(direct = true),
                system = ConfigBuilder.SideConfig(
                    node = sNode, routeMode = RouteMode.GLOBAL,
                ),
                ruleSetDir = "/tmp/ruleset",
                listenPort = 23456,
            ),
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
        for (json in configs) {
            val tun = tunOf(JSONObject(json))
            val address = tun.getJSONArray("address")
            assertEquals(2, address.length())
            assertEquals("172.19.0.1/30", address.getString(0))
            assertEquals(
                "fdfe:dcba:9876::1/126",
                address.getString(1),
            )
            // 其余 TUN 参数不变
            assertTrue(tun.getBoolean("auto_route"))
            assertFalse(tun.getBoolean("strict_route"))
            assertEquals("gvisor", tun.optString("stack"))
            assertFalse(tun.has("exclude_package"))
            assertFalse(tun.has("include_package"))
        }
        // 仅浏览器侧无 TUN 入站，不受双栈改动影响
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
        val types = (0 until browserOnly.getJSONArray("inbounds").length())
            .map {
                browserOnly.getJSONArray("inbounds")
                    .getJSONObject(it).optString("type")
            }
        assertFalse(types.contains("tun"))
        // Builder 已有 inet6 地址/路由处理承接新地址
        val vpn = src(
            "app/src/main/java/com/diga/gecko/core/BoxVpnService.kt",
        )
        assertTrue(vpn.contains("options.inet6Address"))
        assertTrue(vpn.contains("builder.addRoute(\"::\", 0)"))
    }

    @Test
    fun protectStillGuardsLoopback() {
        // 自身在 allowed 内，防回环仍靠 protect：
        // 有系统侧 auto_detect_interface=true（protect 被
        // 内核调用），仅浏览器侧保持 false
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
        assertTrue(
            dual.getJSONObject("route")
                .getBoolean("auto_detect_interface"),
        )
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
        val core = src(
            "app/src/main/java/com/diga/gecko/core/CoreController.kt",
        )
        assertTrue(core.contains("service.protect(fd)"))
    }

    @Test
    fun versionBumped() {
        val main = src("app/src/main/java/com/diga/gecko/MainActivity.java")
        val gradle = src("app/build.gradle.kts")
        val manual = src("manual-build.py")
        val verify = src("verify-apk.sh")
        val runTests = src("run-tests.sh")
        assertTrue(main.contains("VERSION = \"0.2.30\""))
        assertTrue(gradle.contains("versionCode = 34"))
        assertTrue(gradle.contains("versionName = \"0.2.30\""))
        assertTrue(manual.contains("\"--version-name\", \"0.2.30\""))
        assertTrue(manual.contains("\"--version-code\", \"34\""))
        assertTrue(manual.contains("VERSION_CODE = 34"))
        assertTrue(manual.contains("VERSION_NAME = \"0.2.30\""))
        assertTrue(verify.contains("'0.2.30'"))
        assertTrue(verify.contains("versionCode='34'"))
        assertTrue(runTests.contains("com.diga.gecko.V0230LogicTest"))
    }
}
