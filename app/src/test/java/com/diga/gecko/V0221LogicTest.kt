package com.diga.gecko

import com.diga.gecko.core.ConfigBuilder
import com.diga.gecko.core.ProxyScope
import com.diga.gecko.core.V0218Logic
import com.diga.gecko.core.V0221Logic
import com.diga.gecko.data.NodeProfile
import com.diga.gecko.data.Protocol
import com.diga.gecko.data.RouteMode
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v0.2.21：下载页 Via 式、下载完直接打开、设置去两行、
 * 仅浏览器代理状态栏通知、规则集更新+谷歌商店强制规则。
 */
class V0221LogicTest {

    private fun src(path: String): String = listOf(
        File(path),
        File(System.getProperty("user.home"), "workspace/diga-gecko/$path"),
    ).firstOrNull { it.exists() }?.readText() ?: ""

    private val main by lazy {
        src("app/src/main/java/com/diga/gecko/MainActivity.java")
    }

    private fun node(id: String) = NodeProfile(
        id = id, name = id, protocol = Protocol.VLESS,
        server = "example.com", port = 443,
        rawLink = "vless://example",
        outboundJson = """{"type":"vless","server":"example.com","server_port":443,"uuid":"11111111-2222-3333-4444-555555555555"}""",
    )

    @Test
    fun downloadSectionsAndProgress() {
        assertEquals("下载中", V0221Logic.downloadSection("RUNNING"))
        assertEquals("下载中", V0221Logic.downloadSection("PAUSED"))
        assertEquals("已完成", V0221Logic.downloadSection("DONE"))
        assertEquals("失败", V0221Logic.downloadSection("FAILED"))
        assertEquals(
            listOf("下载中", "已完成", "失败"),
            V0221Logic.DOWNLOAD_SECTIONS,
        )
        assertEquals(50, V0221Logic.progressPercent(50, 100))
        assertEquals(100, V0221Logic.progressPercent(200, 100))
        assertEquals(-1, V0221Logic.progressPercent(50, -1))
        // Via 式接线：分组 + 进度条
        assertTrue(main.contains("V0221Logic.INSTANCE.getDOWNLOAD_SECTIONS()"))
        assertTrue(main.contains("progressPercent"))
    }

    @Test
    fun openMimeDispatch() {
        // APK 扩展名优先于服务器 octet-stream
        assertEquals(
            V0221Logic.APK_MIME,
            V0221Logic.openMime("zz-v0.2.21.apk", "application/octet-stream"),
        )
        assertTrue(V0221Logic.isApk("a.APK", null))
        assertEquals("image/jpeg", V0221Logic.openMime("p.jpg", null))
        assertEquals("audio/mpeg", V0221Logic.openMime("s.mp3", null))
        assertEquals("video/mp4", V0221Logic.openMime("v.mp4", null))
        assertEquals("application/pdf", V0221Logic.openMime("d.pdf", null))
        // 扩展名认不出用记录 MIME；都没有 */*
        assertEquals(
            "image/png",
            V0221Logic.openMime("noext", "image/png; charset=binary"),
        )
        assertEquals("*/*", V0221Logic.openMime("x.unknownext", null))
        // 打开接线：安装授权引导 + 无应用提示 + 文件不存在提示
        assertTrue(main.contains("canRequestPackageInstalls"))
        assertTrue(main.contains("ACTION_MANAGE_UNKNOWN_APP_SOURCES"))
        assertTrue(main.contains("没有能打开这个文件的应用"))
        assertTrue(main.contains("文件不存在，可能已被删除"))
        val manifest = src("app/src/main/AndroidManifest.xml")
        assertTrue(manifest.contains("REQUEST_INSTALL_PACKAGES"))
    }

    @Test
    fun downloadMenuViaStyle() {
        assertEquals(
            listOf("打开", "打开方式", "分享", "复制链接", "删除"),
            V0221Logic.downloadMenuActions("DONE", true),
        )
        assertEquals(
            listOf("暂停", "取消下载", "复制链接", "删除"),
            V0221Logic.downloadMenuActions("RUNNING", false),
        )
        assertEquals(
            listOf("继续下载", "取消下载", "复制链接", "删除"),
            V0221Logic.downloadMenuActions("PAUSED", false),
        )
    }

    @Test
    fun settingsRowsRemovedAndNotifSwitch() {
        val settings = main.substring(
            main.indexOf("private void showSettingsPage()"),
            main.indexOf("private void showTextZoomDialog"),
        )
        assertFalse(settings.contains("viaRow(\"更新分流规则\""))
        assertFalse(settings.contains("viaRow(\"后台运行设置\""))
        assertTrue(settings.contains("浏览器代理连接通知"))
        assertTrue(settings.contains("后台可能被系统杀掉"))
    }

    @Test
    fun browserProxyNotificationStateMachine() {
        // 仅浏览器 + 开 + 已连接才显示
        assertEquals(
            "仅浏览器代理已连接 · 节点A",
            V0221Logic.browserProxyNotification(
                ProxyScope.BROWSER, true, true, "节点A", false,
            ),
        )
        // 节点不通文案同步
        assertEquals(
            "仅浏览器代理 · 节点不通 · 节点A",
            V0221Logic.browserProxyNotification(
                ProxyScope.BROWSER, true, true, "节点A", true,
            ),
        )
        // 关代理/全局系统/设置关/未连接不显示
        assertNull(
            V0221Logic.browserProxyNotification(
                ProxyScope.OFF, true, true, "节点A", false,
            ),
        )
        assertNull(
            V0221Logic.browserProxyNotification(
                ProxyScope.SYSTEM, true, true, "节点A", false,
            ),
        )
        assertNull(
            V0221Logic.browserProxyNotification(
                ProxyScope.BROWSER, false, true, "节点A", false,
            ),
        )
        assertNull(
            V0221Logic.browserProxyNotification(
                ProxyScope.BROWSER, true, false, "节点A", false,
            ),
        )
        // 接线：同步点 + 点通知进代理页 + 前台服务声明
        assertTrue(main.contains("syncBrowserProxyNotification()"))
        assertTrue(main.contains("EXTRA_OPEN_PROXY"))
        val manifest = src("app/src/main/AndroidManifest.xml")
        assertTrue(manifest.contains("BrowserProxyService"))
        assertTrue(manifest.contains("specialUse"))
        assertTrue(manifest.contains("FOREGROUND_SERVICE_SPECIAL_USE"))
    }

    @Test
    fun googlePlayForcedDomains() {
        for (host in listOf(
            "play.googleapis.com",
            "android.clients.google.com",
            "dl.google.com",
            "r1---sn-abc.gvt1.com",
            "r2.gvt2.com",
            "play-lh.googleusercontent.com",
            "lh3.ggpht.com",
            "www.gstatic.com",
        )) {
            assertTrue(host, V0221Logic.googlePlayDomainForced(host))
        }
        assertFalse(V0221Logic.googlePlayDomainForced("www.baidu.com"))
        assertFalse(V0221Logic.googlePlayDomainForced("google.cn"))
    }

    @Test
    fun googleRulesBeforeCnRulesBothSides() {
        // 分流：浏览器侧谷歌强制在国内规则之前，DNS 同样
        val split = JSONObject(
            ConfigBuilder.build(
                node("n1"), ruleSetDir = "/tmp/ruleset",
                routeMode = RouteMode.SPLIT,
            ),
        )
        assertGoogleBeforeCn(split, "browser-in", "browser-proxy")
        // 自动：谷歌走国外节点（browser-proxy 即落地）
        val auto = JSONObject(
            ConfigBuilder.build(
                node("n1"), ruleSetDir = "/tmp/ruleset",
                routeMode = RouteMode.AUTO,
                domesticNode = node("cn"), foreignNode = node("fg"),
            ),
        )
        assertGoogleBeforeCn(auto, "browser-in", "browser-proxy")
        // 系统侧：包名规则 + 域名规则都在国内规则之前
        val system = JSONObject(
            ConfigBuilder.buildDual(
                browser = null,
                system = ConfigBuilder.SideConfig(
                    node("n1"), RouteMode.SPLIT,
                ),
                ruleSetDir = "/tmp/ruleset",
            ),
        )
        assertGoogleBeforeCn(system, "tun-in", "system-proxy")
        val rules = system.getJSONObject("route").getJSONArray("rules")
        var pkgIdx = -1
        var cnIdx = -1
        for (i in 0 until rules.length()) {
            val r = rules.getJSONObject(i)
            if (r.has("package_name")) pkgIdx = i
            if (r.optJSONArray("rule_set") != null) cnIdx = i
        }
        assertTrue(pkgIdx in 0 until cnIdx)
        assertTrue(
            rules.getJSONObject(pkgIdx).getJSONArray("package_name")
                .toString().contains("com.android.vending"),
        )
    }

    private fun assertGoogleBeforeCn(
        config: JSONObject,
        inbound: String,
        proxyTag: String,
    ) {
        val rules = config.getJSONObject("route").getJSONArray("rules")
        var googleIdx = -1
        var cnIdx = -1
        for (i in 0 until rules.length()) {
            val r = rules.getJSONObject(i)
            if (r.optString("inbound") != inbound) continue
            val suffix = r.optJSONArray("domain_suffix")?.toString() ?: ""
            if (suffix.contains("gvt1.com")) {
                googleIdx = i
                assertEquals(proxyTag, r.optString("outbound"))
                assertTrue(suffix.contains("googleapis.com"))
                assertTrue(suffix.contains("ggpht.com"))
            }
            if (r.optJSONArray("rule_set") != null) cnIdx = i
        }
        assertTrue("谷歌规则缺失", googleIdx >= 0)
        assertTrue("国内规则缺失", cnIdx >= 0)
        assertTrue("谷歌规则须在国内规则之前", googleIdx < cnIdx)
        // DNS：谷歌远程解析规则在国内本地解析之前
        val dns = config.getJSONObject("dns").getJSONArray("rules")
        var dnsGoogle = -1
        var dnsCn = -1
        for (i in 0 until dns.length()) {
            val r = dns.getJSONObject(i)
            if (r.optString("inbound") != inbound) continue
            val suffix = r.optJSONArray("domain_suffix")?.toString() ?: ""
            if (suffix.contains("gvt1.com") && dnsGoogle < 0) dnsGoogle = i
            if (r.optString("rule_set") == "geosite-cn" && dnsCn < 0) {
                dnsCn = i
            }
        }
        assertTrue(dnsGoogle in 0 until dnsCn)
    }

    @Test
    fun rulesetAssetsAndUrls() {
        // 内置规则集为最新版（2026-12-12/13 官方 rule-set 分支），
        // 魔数 SRS + 大小合理
        for ((name, min) in listOf(
            "geosite-cn.srs" to 50_000L,
            "geoip-cn.srs" to 30_000L,
        )) {
            val f = listOf(
                File("app/src/main/assets/ruleset/$name"),
                File(
                    System.getProperty("user.home"),
                    "workspace/diga-gecko/app/src/main/assets/ruleset/$name",
                ),
            ).firstOrNull { it.exists() }
            assertTrue("$name 缺失", f != null)
            val head = f!!.readBytes().take(3)
            assertEquals(listOf<Byte>(0x53, 0x52, 0x53), head)
            assertTrue("$name 太小", f.length() > min)
        }
        // 应用内更新 URL 指向官方 rule-set 分支（旧 release 链接 404）
        assertTrue(
            V0218Logic.RULESET_GEOSITE_CN_URL.contains(
                "sing-geosite/rule-set/geosite-cn.srs",
            ),
        )
        assertTrue(
            V0218Logic.RULESET_GEOIP_CN_URL.contains(
                "sing-geoip/rule-set/geoip-cn.srs",
            ),
        )
    }

    @Test
    fun versionBumped() {
        assertTrue(main.contains("VERSION = \"0.2.21\""))
        assertTrue(
            src("app/build.gradle.kts").contains("versionName = \"0.2.21\""),
        )
        assertTrue(src("app/build.gradle.kts").contains("versionCode = 25"))
    }
}
