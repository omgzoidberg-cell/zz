package com.diga.gecko

import com.diga.gecko.core.ConfigBuilder
import com.diga.gecko.core.ProxyHttp
import com.diga.gecko.core.V0214Logic
import com.diga.gecko.core.V0217Logic
import com.diga.gecko.data.BrowserState
import com.diga.gecko.data.BrowserStore
import com.diga.gecko.data.NodeProfile
import com.diga.gecko.data.NodeStore
import com.diga.gecko.data.Protocol
import com.diga.gecko.data.RouteMode
import com.diga.gecko.data.SafeFiles
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.nio.file.Files

class V0217LogicTest {

    private fun src(path: String): String = listOf(
        File(path),
        File(System.getProperty("user.home"), "workspace/diga-gecko/$path"),
    ).firstOrNull { it.exists() }?.readText() ?: ""

    private fun node(id: String, name: String = id) = NodeProfile(
        id = id,
        name = name,
        protocol = Protocol.VLESS,
        server = "example.com",
        port = 443,
        rawLink = "vless://example",
        outboundJson = """{"type":"vless","server":"example.com","server_port":443,"uuid":"11111111-2222-3333-4444-555555555555"}""",
    )

    // ------------------------------------------------ 1a 关云备份

    @Test
    fun cloudBackupDisabled() {
        val manifest = src("app/src/main/AndroidManifest.xml")
        assertTrue(manifest.contains("android:allowBackup=\"false\""))
        assertFalse(manifest.contains("android:allowBackup=\"true\""))
    }

    // ------------------------------------------------ 1b 自动模式校验

    @Test
    fun autoModeValidation() {
        val cn = node("cn")
        val us = node("us")
        assertNotNull(V0217Logic.autoModeError(null, null))
        assertTrue(
            V0217Logic.autoModeError(null, us)!!.contains("国内"),
        )
        assertTrue(
            V0217Logic.autoModeError(cn, null)!!.contains("国外"),
        )
        assertTrue(
            V0217Logic.autoModeError(cn, cn)!!.contains("同一个"),
        )
        assertNull(V0217Logic.autoModeError(cn, us))
        // 配置层同样阻止：没选齐生成配置抛错，不悄悄变全局
        try {
            ConfigBuilder.buildDual(
                browser = ConfigBuilder.SideConfig(
                    node = us,
                    routeMode = RouteMode.AUTO,
                    domesticNode = null,
                    foreignNode = us,
                ),
                system = null,
                ruleSetDir = "/tmp/ruleset",
                listenPort = 23456,
            )
            fail("自动模式没选齐应抛错")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("自动模式"))
        }
        // UI 接线：点自动/开开关先提示
        val main = src(
            "app/src/main/java/com/diga/gecko/MainActivity.java",
        )
        assertTrue(main.contains("autoModeError"))
        assertTrue(main.contains("VERSION = \"0.2.19\""))
    }

    // ------------------------------------------------ 1c 切换排队

    @Test
    fun applyCoalescerQueuesLatest() {
        val c = V0217Logic.ApplyCoalescer()
        assertTrue(c.request()) // 首个立即跑
        assertFalse(c.request()) // 进行中排队不丢弃
        assertFalse(c.request()) // 连点合并
        assertTrue(c.finishRound()) // 重跑一轮最新意图
        assertFalse(c.finishRound()) // 无排队结束
        assertFalse(c.isRunning())
        assertTrue(c.request()) // 之后可再跑
        assertFalse(c.finishRound())
        // ProxyManager 接线：不再返回「正在切换」丢弃
        val pm = src(
            "app/src/main/java/com/diga/gecko/core/ProxyManager.kt",
        )
        assertFalse(pm.contains("正在切换，请稍候"))
        assertTrue(pm.contains("ApplyCoalescer"))
        assertTrue(pm.contains("pendingApplyCallbacks"))
    }

    // ------------------------------------------------ 2 数据防丢

    @Test
    fun atomicWriteBackupAndRecovery() {
        val dir = Files.createTempDirectory("zz-safe").toFile()
        try {
            val file = File(dir, "data.json")
            SafeFiles.writeAtomic(file, """{"v":1}""")
            assertEquals("""{"v":1}""", SafeFiles.readWithBackup(file))
            SafeFiles.writeAtomic(file, """{"v":2}""")
            assertEquals("""{"v":2}""", file.readText())
            assertEquals(
                """{"v":1}""",
                SafeFiles.backupFile(file).readText(),
            )
            // 主文件损坏 -> 回退备份并恢复主文件
            file.writeText("{broken")
            assertEquals("""{"v":1}""", SafeFiles.readWithBackup(file))
            assertEquals("""{"v":1}""", file.readText())
            // 坏主文件保存时不冲掉好备份
            file.writeText("{broken2")
            SafeFiles.writeAtomic(file, """{"v":3}""")
            assertEquals("""{"v":3}""", file.readText())
            assertEquals(
                """{"v":1}""",
                SafeFiles.backupFile(file).readText(),
            )
            // 无文件返回 null（首次启动）
            assertNull(
                SafeFiles.readWithBackup(File(dir, "none.json")),
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun storesRecoverFromBackup() {
        val dir = Files.createTempDirectory("zz-store").toFile()
        try {
            val nodeFile = File(dir, "nodes.json")
            val store = NodeStore(nodeFile)
            val state = NodeStore.State(
                nodes = listOf(node("a")),
                selectedId = "a",
            )
            store.save(state)
            store.save(state.copy(selectedId = "a"))
            nodeFile.writeText("not json")
            val loaded = NodeStore(nodeFile).load()
            assertEquals(1, loaded.nodes.size)
            assertEquals("a", loaded.selectedId)

            val browserFile = File(dir, "browser.json")
            val browser = BrowserStore(browserFile)
            browser.save(BrowserState())
            browser.save(BrowserState())
            browserFile.writeText("{")
            // 不抛异常、不返回半成品（备份恢复）
            assertNotNull(BrowserStore(browserFile).load())
            assertTrue(SafeFiles.isValidJson(browserFile.readText()))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun downloadPersistThrottle() {
        assertTrue(
            V0217Logic.shouldPersistDownload("PAUSED", 1000, 900),
        )
        assertTrue(
            V0217Logic.shouldPersistDownload("DONE", 1000, 900),
        )
        assertFalse(
            V0217Logic.shouldPersistDownload("RUNNING", 1000, 900),
        )
        assertTrue(
            V0217Logic.shouldPersistDownload(
                "RUNNING",
                900 + V0217Logic.DOWNLOAD_PERSIST_INTERVAL_MS,
                900,
            ),
        )
        val main = src(
            "app/src/main/java/com/diga/gecko/MainActivity.java",
        )
        assertTrue(main.contains("shouldPersistDownload"))
        assertTrue(main.contains("saveExecutor"))
    }

    // ------------------------------------------------ 3 系统代理时序

    @Test
    fun vpnReadyWaitAndRetryLogic() {
        assertTrue(V0217Logic.VPN_READY_TIMEOUT_MS >= 3000)
        assertTrue(V0217Logic.CORE_START_RETRIES >= 1)
        assertTrue(
            V0217Logic.coreRetryDelayMs(1) >
                V0217Logic.coreRetryDelayMs(0),
        )
        val main = src(
            "app/src/main/java/com/diga/gecko/MainActivity.java",
        )
        // 不再写死等 600ms 猜服务就绪
        assertFalse(main.contains("postDelayed(() -> applyCoreThen(null), 600)"))
        val pm = src(
            "app/src/main/java/com/diga/gecko/core/ProxyManager.kt",
        )
        assertTrue(pm.contains("isVpnServiceReady"))
        assertTrue(pm.contains("VPN_READY_TIMEOUT_MS"))
        val core = src(
            "app/src/main/java/com/diga/gecko/core/CoreController.kt",
        )
        // 先组配置校验再停旧内核：buildDual 在 stopLocked 之前
        assertTrue(
            core.indexOf("ConfigBuilder.buildDual") <
                core.indexOf("stopLocked()", core.indexOf("for (attempt")),
        )
        // 被顶掉服务内重建+通知
        val vpn = src(
            "app/src/main/java/com/diga/gecko/core/BoxVpnService.kt",
        )
        assertTrue(vpn.contains("已被其他 VPN 顶掉"))
        assertTrue(vpn.contains("vpn-revoke-rebuild"))
    }

    // ------------------------------------------------ 4 本机端口加锁

    @Test
    fun localProxyAuthConfig() {
        val config = JSONObject(
            ConfigBuilder.buildDual(
                browser = ConfigBuilder.SideConfig(
                    node("a"), RouteMode.GLOBAL,
                ),
                system = null,
                ruleSetDir = "/tmp/ruleset",
                listenPort = 23456,
                clashApiPort = 34567,
                proxyUsername = "user1",
                proxyPassword = "pass1",
                clashSecret = "secret1",
            ),
        )
        val inbound = config.getJSONArray("inbounds").getJSONObject(0)
        val users = inbound.getJSONArray("users").getJSONObject(0)
        assertEquals("user1", users.getString("username"))
        assertEquals("pass1", users.getString("password"))
        val clash = config.getJSONObject("experimental")
            .getJSONObject("clash_api")
        assertEquals("secret1", clash.getString("secret"))
        // 随机账密非空且足够长
        assertTrue(V0217Logic.LocalProxyAuth.username.length >= 12)
        assertTrue(V0217Logic.LocalProxyAuth.password.length >= 24)
        assertTrue(V0217Logic.LocalProxyAuth.clashSecret.length >= 24)
        assertEquals(
            "Bearer abc",
            V0217Logic.clashAuthHeader("abc"),
        )
    }

    @Test
    fun socksAuthRequestBytes() {
        val req = ProxyHttp.socksAuthRequest("ab", "cde")
        assertEquals(1, req[0].toInt())
        assertEquals(2, req[1].toInt())
        assertEquals("ab", String(req, 2, 2))
        assertEquals(3, req[4].toInt())
        assertEquals("cde", String(req, 5, 3))
    }

    @Test
    fun proxyAuthUriMatching() {
        assertTrue(
            V0217Logic.isLocalProxyAuthUri(
                "moz-proxy://127.0.0.1:23456", 23456,
            ),
        )
        assertFalse(
            V0217Logic.isLocalProxyAuthUri(
                "moz-proxy://127.0.0.1:9999", 23456,
            ),
        )
        assertFalse(
            V0217Logic.isLocalProxyAuthUri(
                "https://example.com/login", 23456,
            ),
        )
        assertFalse(V0217Logic.isLocalProxyAuthUri(null, 23456))
        // Gecko 改 HTTP 代理 + failover 关 + 认证自动填接线
        val main = src(
            "app/src/main/java/com/diga/gecko/MainActivity.java",
        )
        assertTrue(main.contains("network.proxy.http:"))
        assertTrue(main.contains("network.proxy.failover_direct: false"))
        assertTrue(main.contains("onAuthPrompt"))
        assertTrue(main.contains("isLocalProxyAuthUri"))
        // 内部通道带账密 + Clash 带 secret
        val pm = src(
            "app/src/main/java/com/diga/gecko/core/ProxyManager.kt",
        )
        assertTrue(pm.contains("LocalProxyAuth.username"))
        assertTrue(pm.contains("clashAuthHeader"))
    }

    // ------------------------------------------------ 5 下载完整性

    @Test
    fun downloadIntegrityLogic() {
        assertNull(V0217Logic.incompleteError(100, 100))
        assertNull(V0217Logic.incompleteError(100, -1))
        assertNotNull(V0217Logic.incompleteError(50, 100))
        assertNotNull(V0217Logic.incompleteError(150, 100))
        // 版本校验
        assertEquals(
            V0217Logic.ValidatorDecision.APPEND_OK,
            V0217Logic.validatorDecision(
                "\"e1\"", "\"e1\"", null, null, 100, 100,
            ),
        )
        assertEquals(
            V0217Logic.ValidatorDecision.RESTART_CHANGED,
            V0217Logic.validatorDecision(
                "\"e1\"", "\"e2\"", null, null, 100, 100,
            ),
        )
        assertEquals(
            V0217Logic.ValidatorDecision.RESTART_CHANGED,
            V0217Logic.validatorDecision(
                null, null, "Mon", "Tue", -1, -1,
            ),
        )
        assertEquals(
            V0217Logic.ValidatorDecision.RESTART_CHANGED,
            V0217Logic.validatorDecision(
                null, null, null, null, 100, 200,
            ),
        )
        assertEquals(
            V0217Logic.ValidatorDecision.UNKNOWN,
            V0217Logic.validatorDecision(
                null, null, null, null, -1, -1,
            ),
        )
        assertEquals(
            "\"e1\"",
            V0217Logic.ifRangeHeader("\"e1\"", "Mon"),
        )
        assertEquals("Mon", V0217Logic.ifRangeHeader(null, "Mon"))
        assertNull(V0217Logic.ifRangeHeader(null, null))
    }

    @Test
    fun loginPageDetection() {
        assertTrue(
            V0217Logic.looksLikeLoginPage(
                "https://example.com/login",
                "text/html", null, "app.apk",
            ),
        )
        assertTrue(
            V0217Logic.looksLikeLoginPage(
                "https://example.com/file",
                "text/html; charset=utf-8", "image/*", "photo.jpg",
            ),
        )
        assertFalse(
            V0217Logic.looksLikeLoginPage(
                "https://example.com/page.html",
                "text/html", null, "page.html",
            ),
        )
        assertFalse(
            V0217Logic.looksLikeLoginPage(
                "https://example.com/app.apk",
                "application/vnd.android.package-archive",
                null, "app.apk",
            ),
        )
        // 下载接线：状态机加锁/If-Range/不完整异常
        val dm = src(
            "app/src/main/java/com/diga/gecko/core/DownloadManager.kt",
        )
        assertTrue(dm.contains("activeIds"))
        assertTrue(dm.contains("If-Range"))
        assertTrue(dm.contains("IncompleteException"))
        assertTrue(dm.contains("looksLikeLoginPage"))
        // 截断检测接线
        val http = src(
            "app/src/main/java/com/diga/gecko/core/ProxyHttp.kt",
        )
        assertTrue(http.contains("内容不完整"))
    }

    // ------------------------------------------------ 追加：缓存 300MB

    @Test
    fun webCacheCap300Mb() {
        assertEquals(300 * 1024, V0214Logic.WEB_CACHE_CAP_KB)
        assertTrue(
            V0214Logic.geckoCachePrefsYaml()
                .contains("browser.cache.disk.capacity: 307200"),
        )
        val main = src(
            "app/src/main/java/com/diga/gecko/MainActivity.java",
        )
        assertTrue(main.contains("网页缓存上限 300MB"))
        assertFalse(main.contains("网页缓存上限 200MB"))
    }
}
