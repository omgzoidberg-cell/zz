package com.diga.gecko

import com.diga.gecko.core.ConfigBuilder
import com.diga.gecko.core.V0226Logic
import com.diga.gecko.data.BrowserState
import com.diga.gecko.data.Bookmark
import com.diga.gecko.data.ExportImport
import com.diga.gecko.data.NodeProfile
import com.diga.gecko.data.NodeStore
import com.diga.gecko.data.RouteMode
import com.diga.gecko.parser.LinkParser
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class V0226LogicTest {

    private fun src(path: String): String = listOf(
        File(path),
        File(System.getProperty("user.home"), "workspace/diga-gecko/$path"),
    ).firstOrNull { it.exists() }?.readText() ?: ""

    private fun mainSrc(): String =
        src("app/src/main/java/com/diga/gecko/MainActivity.java")

    // ------------------------------------------------ 内核版本

    @Test
    fun singBoxVersionLabelRuntimeFirstFallbackConstant() {
        // 运行时读到以运行时为准（带不带 v 前缀都规范化）
        assertEquals(
            "sing-box v${V0226Logic.FALLBACK_SING_BOX_VERSION}",
            V0226Logic.singBoxVersionLabel(
                V0226Logic.FALLBACK_SING_BOX_VERSION,
            ),
        )
        assertEquals(
            "sing-box v1.14.8",
            V0226Logic.singBoxVersionLabel("v1.14.8"),
        )
        // 读不到（null/空白）用单一兜底常量
        assertEquals(
            "sing-box v${V0226Logic.FALLBACK_SING_BOX_VERSION}",
            V0226Logic.singBoxVersionLabel(null),
        )
        assertEquals(
            "sing-box v${V0226Logic.FALLBACK_SING_BOX_VERSION}",
            V0226Logic.singBoxVersionLabel("  "),
        )
        // 本版集成内核 1.14.9（父级打包时与 libbox.aar 核对）
        assertEquals("1.14.9", V0226Logic.FALLBACK_SING_BOX_VERSION)
    }

    @Test
    fun singBoxVersionSingleSourceAndWiring() {
        val main = mainSrc()
        assertTrue(main.isNotEmpty())
        // 代理界面状态卡显示版本小字，运行时读 Libbox.version()
        assertTrue(main.contains("Libbox.version()"))
        assertTrue(main.contains("singBoxVersionLabel(runtimeVersion)"))
        // 单一来源：主源码里写死的版本号只在 V0226Logic 一处
        val mainRoot = listOf(
            File("app/src/main/java"),
            File(
                System.getProperty("user.home"),
                "workspace/diga-gecko/app/src/main/java",
            ),
        ).firstOrNull { it.exists() }
        if (mainRoot != null) {
            val hits = mainRoot.walkTopDown()
                .filter { it.isFile && (it.extension == "kt" ||
                    it.extension == "java") }
                .filter {
                    it.readText().contains(
                        V0226Logic.FALLBACK_SING_BOX_VERSION,
                    )
                }
                .map { it.name }
                .toList()
            assertEquals(listOf("V0226Logic.kt"), hits)
        }
    }

    // ------------------------------------------------ 无壁纸入口

    @Test
    fun noWallpaperEntryAnywhere() {
        val main = mainSrc()
        // 主页无壁纸入口格、菜单、相册选图、必应取图
        assertFalse(main.contains("showWallpaperMenu"))
        assertFalse(main.contains("pickCustomWallpaper"))
        assertFalse(main.contains("bingApiUrl"))
        assertFalse(main.contains("\"壁纸\""))
        assertFalse(main.contains("homeGlassBg"))
        // 主页/栏纯色：字段底 + 不透明主题栏
        assertTrue(main.contains("homeFieldBg"))
        assertTrue(main.contains("applyChromeStyle()"))
        // 老壁纸文件启动清理保留
        assertTrue(main.contains("cleanLegacyWallpaperFiles()"))
        assertTrue(main.contains("\"wallpaper-custom\""))
    }

    @Test
    fun legacyExportWithWallpaperFieldsStillImports() {
        // 旧版导出文件含 customWallpaperBase64 与设置
        // wallpaper* 字段：checksum 按原文校验通过，壁纸
        // 字段忽略，其余数据正常导入不崩溃
        val browser = BrowserState(
            bookmarks = listOf(
                Bookmark("示例", "https://example.com/", 1000),
            ),
        )
        val text = ExportImport.exportFull(
            browser, NodeStore.State(), "0.2.26", 123456789L,
        )
        val root = JSONObject(text)
        val payload = root.getJSONObject("payload")
        payload.put("customWallpaperBase64", "aGVsbG8=")
        payload.getJSONObject("browser").getJSONObject("settings")
            .put("wallpaperEnabled", true)
            .put("wallpaperMode", "CUSTOM")
            .put("wallpaperManualIdx", 3)
        root.remove("checksum")
        root.put(
            "checksum",
            ExportImport.sha256Hex(canonical(root)),
        )
        val bundle = ExportImport.parseFull(root.toString())
        assertEquals(1, bundle.browser.bookmarks.size)
        // 新导出不再写壁纸字段
        assertFalse(text.contains("wallpaper"))
    }

    /** 与 ExportImport.canonicalize 同语义的测试侧复刻（算旧文件 checksum）。 */
    private fun canonical(value: Any?): String = when (value) {
        null, JSONObject.NULL -> "null"
        is JSONObject -> value.keys().asSequence().toList().sorted()
            .joinToString(",", "{", "}") { key ->
                JSONObject.quote(key) + ":" + canonical(value.opt(key))
            }
        is JSONArray -> (0 until value.length())
            .joinToString(",", "[", "]") { canonical(value.opt(it)) }
        is String -> JSONObject.quote(value)
        is Boolean -> value.toString()
        is Number -> {
            val d = value.toDouble()
            if (d == Math.floor(d)) d.toLong().toString()
            else java.math.BigDecimal.valueOf(d)
                .stripTrailingZeros().toPlainString()
        }
        else -> JSONObject.quote(value.toString())
    }

    // ------------------------------------------------ 链式系统侧

    @Test
    fun chainSystemSideGoogleBeforeCnAndCnOneHop() {
        fun node(link: String, name: String): NodeProfile =
            LinkParser.parseLink(link).copy(name = name)
        val cn = node(
            "vless://11111111-2222-3333-4444-555555555555" +
                "@cn.example.com:443?type=ws&path=%2Fws" +
                "&host=cdn.example.com&security=tls" +
                "&sni=cn.example.com#cn",
            "国内",
        )
        val foreign = node(
            "vless://22222222-3333-4444-5555-666666666666" +
                "@us.example.com:443?type=ws&path=%2Fws" +
                "&host=cdn.example.com&security=tls" +
                "&sni=us.example.com#us",
            "国外",
        )
        val config = JSONObject(
            ConfigBuilder.buildDual(
                browser = null,
                system = ConfigBuilder.SideConfig(
                    node = foreign,
                    routeMode = RouteMode.SPLIT,
                    domesticNode = cn,
                    foreignNode = foreign,
                    chainEnabled = true,
                ),
                ruleSetDir = "/tmp/ruleset",
                listenPort = 23456,
            ),
        )
        val rules = config.getJSONObject("route").getJSONArray("rules")
        fun idx(match: (JSONObject) -> Boolean): Int {
            for (i in 0 until rules.length()) {
                if (match(rules.getJSONObject(i))) return i
            }
            return -1
        }
        val privateIdx = idx { it.optBoolean("ip_is_private", false) }
        val pkgIdx = idx { it.has("package_name") }
        val googleIdx = idx { it.has("domain_suffix") }
        val cnIdx = idx { it.has("rule_set") }
        val finalIdx = idx {
            it.optString("inbound") == "tun-in" && it.length() == 2
        }
        assertTrue(privateIdx >= 0)
        assertEquals(
            "direct",
            rules.getJSONObject(privateIdx).optString("outbound"),
        )
        // 谷歌包名+域名规则都在国内规则之前且走链（system-proxy）
        assertTrue(pkgIdx in 0 until cnIdx)
        assertTrue(googleIdx in 0 until cnIdx)
        assertEquals(
            "system-proxy",
            rules.getJSONObject(pkgIdx).optString("outbound"),
        )
        assertEquals(
            "system-proxy",
            rules.getJSONObject(googleIdx).optString("outbound"),
        )
        // 国内只走国内节点一跳，兜底（国外）走链
        assertEquals(
            "system-proxy-cn",
            rules.getJSONObject(cnIdx).optString("outbound"),
        )
        assertTrue(finalIdx > cnIdx)
        assertEquals(
            "system-proxy",
            rules.getJSONObject(finalIdx).optString("outbound"),
        )
        // 国内 DNS detour 国内节点，远程 DNS detour 链
        val servers = config.getJSONObject("dns").getJSONArray("servers")
        val detours = mutableMapOf<String, String>()
        for (i in 0 until servers.length()) {
            val srv = servers.getJSONObject(i)
            detours[srv.optString("tag")] = srv.optString("detour")
        }
        assertEquals("system-proxy-cn", detours["remote-system-cn"])
        assertEquals("system-proxy", detours["remote-system"])
    }
}
