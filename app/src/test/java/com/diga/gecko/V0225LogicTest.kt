package com.diga.gecko

import com.diga.gecko.core.ConfigBuilder
import com.diga.gecko.core.ProxyScope
import com.diga.gecko.core.V0221Logic
import com.diga.gecko.data.BrowserStore
import com.diga.gecko.data.DownloadRecord
import com.diga.gecko.data.NodeProfile
import com.diga.gecko.data.Protocol
import com.diga.gecko.data.RouteMode
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v0.2.25：完整移除 BT/磁力（迪迦决定不要了）。
 * libtorrent 依赖与 .so、下载页磁力/种子入口、磁力拦截、
 * BT 任务列表/状态机、bt-in 入站、BT 前台服务与相关
 * 权限/文件全部删除；普通下载（Via 列表、暂停续传、
 * 点开 APK/图片/音乐）与连接通知只显示「已连接」保留。
 * 旧版 BT 任务数据加载时丢弃不崩溃。
 * 注意与 v0.2.5 的 V025LogicTest 区分，本类为 V0225。
 */
class V0225LogicTest {

    private fun file(path: String): File {
        val candidates = listOf(
            File(path),
            File(System.getProperty("user.home"),
                "workspace/diga-gecko/$path"),
        )
        return candidates.firstOrNull { it.exists() } ?: candidates[1]
    }

    private fun src(path: String): String = file(path).readText()

    private val main by lazy {
        src("app/src/main/java/com/diga/gecko/MainActivity.java")
    }

    @Test
    fun noBtEntryOrWiring() {
        for (gone in listOf(
            "添加磁力链接", "添加种子文件", "BtManager", "BtService",
            "V0222Logic", "magnet:", "REQ_TORRENT", "syncBtGuard",
            "restoreBtTasks", "chooseBtRoute", "addMagnetTask",
            "addTorrentFromUri", "pickTorrentFile", "isBt(",
            "getBtRoute", "getInfoHash", "getSaveDir", "getKind",
            "bt-in", "libtorrent",
        )) {
            assertFalse("MainActivity 仍含 BT 残留 $gone",
                main.contains(gone))
        }
        for (goneFile in listOf(
            "app/src/main/java/com/diga/gecko/core/BtManager.java",
            "app/src/main/java/com/diga/gecko/BtService.java",
            "app/src/main/java/com/diga/gecko/core/V0222Logic.kt",
            "app/src/main/res/xml/file_paths.xml",
        )) {
            assertFalse("BT 文件仍在 $goneFile", file(goneFile).exists())
        }
        val manifest = src("app/src/main/AndroidManifest.xml")
        for (gone in listOf(
            "BtService", "FOREGROUND_SERVICE_DATA_SYNC",
            "fileprovider", "FILE_PROVIDER_PATHS",
        )) {
            assertFalse("manifest 仍含 $gone", manifest.contains(gone))
        }
        assertFalse(src("app/build.gradle.kts").contains("libtorrent"))
        assertFalse(src("manual-build.py").contains("libtorrent"))
        assertFalse(src("app/proguard-rules.pro").contains("libtorrent"))
        val config = src(
            "app/src/main/java/com/diga/gecko/core/ConfigBuilder.kt")
        assertFalse(config.contains("bt-in"))
        assertFalse(config.contains("btListenPort"))
        assertFalse(src(
            "app/src/main/java/com/diga/gecko/core/CoreController.kt")
            .contains("btPort"))
        assertFalse(src(
            "app/src/main/java/com/diga/gecko/core/BoxVpnService.kt")
            .contains("btPort"))
    }

    @Test
    fun normalDownloadKept() {
        // Via 列表、暂停续传、点开文件入口都在
        for (kept in listOf(
            "showDownloadsPage", "addDownloadRow", "onDownloadTap",
            "pauseDownload", "resumeDownload", "cancelDownload",
            "deleteDownload", "openDownloadedFile", "showDownloadMenu",
        )) {
            assertTrue("普通下载缺 $kept", main.contains(kept))
        }
        assertEquals("下载中", V0221Logic.downloadSection("RUNNING"))
        assertEquals("已完成", V0221Logic.downloadSection("DONE"))
        // DownloadRecord 不再有 BT 字段/做种状态
        val fields = DownloadRecord::class.java.declaredFields
            .map { it.name }.toSet()
        for (gone in listOf("kind", "btRoute", "infoHash", "saveDir")) {
            assertFalse("DownloadRecord 仍有字段 $gone", gone in fields)
        }
        val companionFields = DownloadRecord.Companion::class.java
            .declaredFields.map { it.name }.toSet()
        assertFalse("仍有 STATUS_SEEDING",
            "STATUS_SEEDING" in companionFields)
    }

    @Test
    fun oldBtDataDroppedNotCrash() {
        val tmp = File.createTempFile("browser-v0225", ".json")
        try {
            // 旧版 browser.json：一条 BT 任务（磁力/做种）+
            // 一条普通下载（带旧 bt 字段残留）+ 一条已暂停
            tmp.writeText(
                """
                {"downloads":[
                  {"id":"bt-abc","fileName":"movie.mkv",
                   "url":"magnet:?xt=urn:btih:abc","totalBytes":100,
                   "downloadedBytes":100,"status":"SEEDING",
                   "createdAt":1,"kind":"BT","btRoute":"NODE",
                   "infoHash":"abc","saveDir":"/tmp/zz-bt"},
                  {"id":"http-1","fileName":"app.apk",
                   "url":"https://example.com/app.apk",
                   "totalBytes":50,"downloadedBytes":50,
                   "status":"DONE","createdAt":2,"kind":"HTTP",
                   "btRoute":"NODE","infoHash":null,"saveDir":null},
                  {"id":"http-2","fileName":"song.mp3",
                   "url":"https://example.com/song.mp3",
                   "totalBytes":80,"downloadedBytes":10,
                   "status":"PAUSED","createdAt":3}
                ]}
                """.trimIndent(),
            )
            val store = BrowserStore(tmp)
            val state = store.load()
            assertEquals(listOf("http-1", "http-2"),
                state.downloads.map { it.id })
            assertEquals("DONE", state.downloads[0].status)
            assertEquals("PAUSED", state.downloads[1].status)
            // 回写后旧 BT 字段与任务都不再出现
            store.save(state)
            val written = tmp.readText()
            for (gone in listOf(
                "magnet:", "btRoute", "infoHash", "saveDir",
                "\"BT\"", "SEEDING", "movie.mkv",
            )) {
                assertFalse("回写仍含 $gone", written.contains(gone))
            }
            assertEquals(2, BrowserStore(tmp).load().downloads.size)
        } finally {
            tmp.delete()
            File(tmp.path + ".bak").delete()
            File(tmp.path + ".tmp").delete()
        }
    }

    private fun node(id: String) = NodeProfile(
        id = id, name = id, protocol = Protocol.VLESS,
        server = "example.com", port = 443,
        rawLink = "vless://example", outboundJson =
            """{"type":"vless","server":"example.com","server_port":443,"uuid":"00000000-0000-4000-8000-000000000000"}""",
    )

    @Test
    fun generatedConfigHasNoBtInbound() {
        val configs = listOf(
            ConfigBuilder.buildDual(
                browser = ConfigBuilder.SideConfig(
                    node = node("n1"), routeMode = RouteMode.SPLIT),
                system = null,
                ruleSetDir = "/tmp/ruleset",
                listenPort = 2080,
            ),
            ConfigBuilder.buildDual(
                browser = ConfigBuilder.SideConfig(direct = true),
                system = ConfigBuilder.SideConfig(
                    node = node("n2"), routeMode = RouteMode.GLOBAL),
                ruleSetDir = "/tmp/ruleset",
                listenPort = 2080,
            ),
        )
        for (text in configs) {
            assertFalse("配置仍含 bt-in", text.contains("bt-in"))
            val config = JSONObject(text)
            val inbounds = config.getJSONArray("inbounds")
            for (i in 0 until inbounds.length()) {
                val tag = inbounds.getJSONObject(i).optString("tag")
                assertTrue("意外入站 $tag",
                    tag == "browser-in" || tag == "tun-in")
            }
            val rules = config.getJSONObject("route")
                .getJSONArray("rules")
            for (i in 0 until rules.length()) {
                assertFalse(rules.getJSONObject(i)
                    .optString("inbound") == "bt-in")
            }
        }
    }

    @Test
    fun notificationTextOnlyConnected() {
        assertEquals("已连接", V0221Logic.browserProxyNotification(
            ProxyScope.BROWSER, true, true, "节点A", false))
        assertEquals("节点不通", V0221Logic.browserProxyNotification(
            ProxyScope.BROWSER, true, true, "节点A", true))
        val service = src(
            "app/src/main/java/com/diga/gecko/BrowserProxyService.java")
        assertTrue(service.contains("text = \"已连接\""))
        assertFalse(service.contains("仅浏览器代理已连接"))
    }

    @Test
    fun versionBumped() {
        assertTrue(main.contains("VERSION = \"0.2.25\""))
        val gradle = src("app/build.gradle.kts")
        assertTrue(gradle.contains("versionCode = 29"))
        assertTrue(gradle.contains("versionName = \"0.2.25\""))
        val manual = src("manual-build.py")
        assertTrue(manual.contains("\"--version-code\", \"29\""))
        assertTrue(manual.contains("\"--version-name\", \"0.2.25\""))
        assertTrue(manual.contains("VERSION_CODE = 29"))
        assertTrue(manual.contains("VERSION_NAME = \"0.2.25\""))
        // 不瘦身：d8 原样、omni 不裁剪（同 v0.2.21 打包）
        assertTrue(manual.contains("com.android.tools.r8.D8"))
        assertFalse(manual.contains("--pg-conf"))
        assertFalse(manual.contains("trim_omni(omni)"))
        val verify = src("verify-apk.sh")
        assertTrue(verify.contains("'0.2.25'"))
        assertTrue(verify.contains("添加磁力链接"))
    }
}
