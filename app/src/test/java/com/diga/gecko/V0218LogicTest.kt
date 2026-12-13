package com.diga.gecko

import com.diga.gecko.core.ConfigBuilder
import com.diga.gecko.core.V0218Logic
import com.diga.gecko.data.Bookmark
import com.diga.gecko.data.BrowserState
import com.diga.gecko.data.ExportImport
import com.diga.gecko.data.NodeProfile
import com.diga.gecko.data.NodeStore
import com.diga.gecko.data.Protocol
import com.diga.gecko.data.RouteMode
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class V0218LogicTest {

    private fun src(path: String): String = listOf(
        File(path),
        File(System.getProperty("user.home"), "workspace/diga-gecko/$path"),
    ).firstOrNull { it.exists() }?.readText() ?: ""

    private val main by lazy {
        src("app/src/main/java/com/diga/gecko/MainActivity.java")
    }

    // ------------------------------------------------ 版本与 GitHub 行

    @Test
    fun versionAndGithubRow() {
        assertTrue(main.contains("VERSION = \"0.2.22\""))
        // 点按版本号行打开 GitHub Releases，长按进日志保留
        assertTrue(
            main.contains(
                "https://github.com/omgzoidberg-cell/zz/releases",
            ),
        )
        assertTrue(main.contains("点按打开 GitHub 下载新版"))
        assertTrue(main.contains("openUrlNewTab(GITHUB_RELEASES_URL"))
        assertTrue(main.contains("versionRowParent.setOnLongClickListener"))
        val gradle = src("app/build.gradle.kts")
        assertTrue(gradle.contains("versionCode = 26"))
        assertTrue(gradle.contains("versionName = \"0.2.22\""))
        val manual = src("manual-build.py")
        assertTrue(manual.contains("\"--version-code\", \"26\""))
        assertTrue(manual.contains("\"--version-name\", \"0.2.22\""))
        assertTrue(manual.contains("VERSION_CODE = 26"))
        assertTrue(manual.contains("VERSION_NAME = \"0.2.22\""))
    }

    // ------------------------------------------------ 1 无痕补漏

    @Test
    fun incognitoLeaksClosed() {
        // 缩略图打码
        assertTrue(main.contains("FLAG_SECURE"))
        assertTrue(main.contains("syncIncognitoSecure"))
        // 联想不查历史
        assertTrue(main.contains("cur.incognito"))
        // 翻译不落盘、不自动
        assertTrue(main.contains("if (!tab.incognito) persistTranslateCache()"))
        assertTrue(main.contains("tab.incognito || tab.translated"))
        // 下载不落盘、关无痕清记录、日志不记域名
        assertTrue(main.contains("incognitoDownloadIds"))
        assertTrue(main.contains("persistableDownloads"))
        assertTrue(main.contains("hostOfTab"))
        assertTrue(main.contains("downloadHostForLog"))
        // 历史/最近关闭/标签持久化本就跳过无痕（回归守卫）
        assertTrue(main.contains("if (!tab.incognito) {"))
        assertTrue(main.contains("if (t.incognito) continue;"))
    }

    // ------------------------------------------------ 5 网页权限

    @Test
    fun webPermissionsWired() {
        assertTrue(main.contains("setPermissionDelegate"))
        assertTrue(main.contains("onContentPermissionRequest"))
        assertTrue(main.contains("onMediaPermissionRequest"))
        assertTrue(main.contains("onAndroidPermissionsRequest"))
        assertTrue(main.contains("site-permissions"))
        assertTrue(main.contains("ensureNotificationPermission"))
        assertTrue(main.contains("POST_NOTIFICATIONS"))
        val manifest = src("app/src/main/AndroidManifest.xml")
        assertTrue(manifest.contains("RECORD_AUDIO"))
        assertTrue(manifest.contains("ACCESS_FINE_LOCATION"))
        assertTrue(manifest.contains("ACCESS_COARSE_LOCATION"))
    }

    // ------------------------------------------------ 设置新入口

    @Test
    fun settingsEntries() {
        // v0.2.20 设置里导入导出入口已去掉（底层代码保留）
        val settings = main.substring(
            main.indexOf("private void showSettingsPage()"),
            main.indexOf("private void showTextZoomDialog"),
        )
        assertFalse(settings.contains("导出数据"))
        assertFalse(settings.contains("导入数据"))
        assertFalse(settings.contains("导出书签"))
        assertFalse(settings.contains("导入书签"))
        // v0.2.21 设置里更新分流规则/后台运行设置两行去掉
        assertFalse(settings.contains("viaRow(\"更新分流规则\""))
        assertFalse(settings.contains("viaRow(\"后台运行设置\""))
        assertTrue(main.contains("ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS"))
    }

    private fun node(id: String) = NodeProfile(
        id = id, name = id, protocol = Protocol.VLESS,
        server = "example.com", port = 443,
        rawLink = "vless://example-$id",
        outboundJson = "{\"type\":\"vless\",\"server\":\"example.com\"," +
            "\"server_port\":443,\"uuid\":" +
            "\"11111111-2222-3333-4444-555555555555\"}",
    )

    // ------------------------------------------------ 2 DNS 加密加备用

    @Test
    fun dnsEncryptedWithBackup() {
        val cfg = JSONObject(
            ConfigBuilder.buildDual(
                browser = ConfigBuilder.SideConfig(
                    node = node("us"), routeMode = RouteMode.SPLIT,
                ),
                system = ConfigBuilder.SideConfig(
                    node = node("us2"), routeMode = RouteMode.SPLIT,
                ),
                ruleSetDir = "/tmp/ruleset",
                listenPort = 23456,
            ),
        )
        val dns = cfg.getJSONObject("dns")
        val servers = dns.getJSONArray("servers")
        val types = (0 until servers.length()).map {
            servers.getJSONObject(it).getString("type")
        }
        // 全部加密 DoH，无明文 UDP
        assertTrue(types.all { it == "https" })
        assertFalse(types.contains("udp"))
        val tags = (0 until servers.length()).map {
            servers.getJSONObject(it).getString("tag")
        }
        assertTrue(tags.contains("local"))
        assertTrue(tags.contains("local-backup"))
        assertTrue(tags.any { it.contains("backup") && it != "local-backup" })
        // evaluate/respond 主备机制在规则里
        val rules = dns.getJSONArray("rules").toString()
        assertTrue(rules.contains("evaluate"))
        assertTrue(rules.contains("respond"))
        // 节点域名走加密本地
        assertEquals(
            "local",
            cfg.getJSONObject("route")
                .getString("default_domain_resolver"),
        )
        // 主备判定纯逻辑
        assertTrue(V0218Logic.dnsUseBackup(true, null))
        assertTrue(V0218Logic.dnsUseBackup(false, "SERVFAIL"))
        assertFalse(V0218Logic.dnsUseBackup(false, "NOERROR"))
        assertFalse(V0218Logic.dnsUseBackup(false, "NXDOMAIN"))
    }

    // ------------------------------------------------ 7 系统侧嗅探+谷歌补全

    @Test
    fun systemSniffAndGoogleForce() {
        val cfg = JSONObject(
            ConfigBuilder.buildDual(
                browser = ConfigBuilder.SideConfig(
                    node = node("us"), routeMode = RouteMode.SPLIT,
                ),
                system = ConfigBuilder.SideConfig(
                    node = node("us2"), routeMode = RouteMode.SPLIT,
                ),
                ruleSetDir = "/tmp/ruleset",
                listenPort = 23456,
            ),
        )
        val rules = cfg.getJSONObject("route").getJSONArray("rules")
        var sniffSystem = false
        var sniffBrowser = false
        var googleForce = false
        for (i in 0 until rules.length()) {
            val r = rules.getJSONObject(i)
            if (r.optString("action") == "sniff") {
                if (r.optString("inbound") == "tun-in") sniffSystem = true
                if (r.optString("inbound") == "browser-in") {
                    sniffBrowser = true
                }
            }
            if (r.toString().contains("gstatic.com")) googleForce = true
        }
        assertTrue(sniffSystem)
        assertFalse(sniffBrowser)
        assertTrue(googleForce)
    }

    // ------------------------------------------------ 8 规则集校验/日期

    @Test
    fun rulesetValidation() {
        // 真实内置 .srs 校验通过
        val real = listOf(
            File("app/src/main/assets/ruleset/geosite-cn.srs"),
            File(
                System.getProperty("user.home"),
                "workspace/diga-gecko/app/src/main/assets/ruleset/" +
                    "geosite-cn.srs",
            ),
        ).first { it.exists() }.readBytes()
        assertNull(V0218Logic.validateRuleSetBytes(real))
        // 假文件/截断被拦
        assertNotNull(
            V0218Logic.validateRuleSetBytes("not a ruleset".toByteArray()),
        )
        assertNotNull(
            V0218Logic.validateRuleSetBytes(real.copyOf(64)),
        )
        assertNotNull(V0218Logic.validateRuleSetBytes(ByteArray(0)))
        // 日期解析与过期
        assertNotNull(V0218Logic.parseRuleSetDate("2026-12-13"))
        assertNotNull(V0218Logic.parseRuleSetDate("20261213"))
        assertNull(V0218Logic.parseRuleSetDate("garbage"))
        assertTrue(V0218Logic.isRuleSetStale(0L, 1000L))
        assertFalse(
            V0218Logic.isRuleSetStale(1000L, 1000L + 86_400_000L),
        )
        assertTrue(V0218Logic.RULESET_GEOSITE_CN_URL.contains("geosite-cn"))
        assertTrue(V0218Logic.RULESET_GEOIP_CN_URL.contains("geoip-cn"))
        // UI 接线
        assertTrue(main.contains("updateRulesets"))
        assertTrue(main.contains("validateRuleSetBytes"))
        assertTrue(main.contains("invalidateConfigCache"))
    }

    // ------------------------------------------------ 6 切换计划

    @Test
    fun switchPlan() {
        assertEquals(
            V0218Logic.SwitchPlan.SKIP_UNCHANGED,
            V0218Logic.switchPlan(true, "a", "a", true, false, true, false),
        )
        assertEquals(
            V0218Logic.SwitchPlan.RELOAD_SAME_INBOUNDS,
            V0218Logic.switchPlan(true, "a", "b", true, false, true, false),
        )
        assertEquals(
            V0218Logic.SwitchPlan.FULL_RESTART,
            V0218Logic.switchPlan(true, "a", "b", true, false, true, true),
        )
        assertEquals(
            V0218Logic.SwitchPlan.FULL_RESTART,
            V0218Logic.switchPlan(false, null, "b", false, false, true, false),
        )
    }

    // ------------------------------------------------ 3 节点健康

    @Test
    fun nodeHealth() {
        var h = V0218Logic.HealthSnapshot()
        assertNull(h.hintText)
        h = V0218Logic.healthAfterResult(h, null, 1000)
        assertNull(h.hintText) // 单次失败不误报
        h = V0218Logic.healthAfterResult(h, null, 2000)
        assertEquals("节点不通", h.hintText)
        assertFalse(V0218Logic.shouldRetestHealth(h, 2000 + 1000))
        assertTrue(V0218Logic.shouldRetestHealth(h, 2000 + 31000))
        h = V0218Logic.healthAfterResult(h, 88, 40000)
        assertEquals(V0218Logic.HealthState.OK, h.state)
        assertNull(h.hintText)
        assertTrue(main.contains("healthHint"))
    }

    // ------------------------------------------------ 9 开关恢复

    @Test
    fun browserRestore() {
        assertFalse(
            V0218Logic.restoreDecision(false, true, null).browserEnabled,
        )
        assertTrue(
            V0218Logic.restoreDecision(true, true, null).browserEnabled,
        )
        val noNode = V0218Logic.restoreDecision(true, false, null)
        assertFalse(noNode.browserEnabled)
        assertNotNull(noNode.note)
        val autoBad = V0218Logic.restoreDecision(true, true, "自动模式还缺国外节点")
        assertFalse(autoBad.browserEnabled)
        assertTrue(main.contains("getBrowserRestoreNote"))
    }

    // ------------------------------------------------ 4 导出导入

    @Test
    fun exportImportRoundTrip() {
        val browser = BrowserState(
            bookmarks = listOf(
                Bookmark("示例", "https://example.com/", 1000),
            ),
        )
        val nodes = NodeStore.State(nodes = listOf(node("n1")))
        val text = ExportImport.exportFull(
            browser, nodes, "0.2.18", 123456789L, null,
        )
        val bundle = ExportImport.parseFull(text)
        assertEquals(1, bundle.browser.bookmarks.size)
        assertEquals(1, bundle.nodeState.nodes.size)
        // 篡改被 checksum 拦
        try {
            ExportImport.parseFull(text.replace("example.com", "evil.example"))
            throw AssertionError("篡改应被拒绝")
        } catch (e: ExportImport.ExportImportException) {
            assertEquals(
                ExportImport.ImportError.CHECKSUM_MISMATCH, e.error,
            )
        }
        // 合并去重
        val merged = ExportImport.applyImport(
            browser, nodes, bundle, ExportImport.MergeStrategy.MERGE,
        )
        assertEquals(1, merged.browser.bookmarks.size)
        assertEquals(1, merged.nodeState.nodes.size)
        // HTML 书签往返
        val html = ExportImport.exportBookmarksHtml(
            browser.bookmarks, 123456789L,
        )
        val parsed = ExportImport.parseBookmarksHtml(html, 0L, false)
        assertEquals(1, parsed.bookmarks.size)
        assertEquals("https://example.com/", parsed.bookmarks[0].url)
        // UI 接线
        assertTrue(main.contains("SECRET_WARNING"))
        assertTrue(main.contains("backupFileName"))
        assertTrue(main.contains("replaceState"))
    }
}
