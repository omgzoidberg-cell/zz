package com.diga.gecko

import com.diga.gecko.core.ConfigBuilder
import com.diga.gecko.core.ProxyScope
import com.diga.gecko.core.V0221Logic
import com.diga.gecko.core.V0222Logic
import com.diga.gecko.data.NodeProfile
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

/**
 * v0.2.22：连接通知只显示「已连接」、BT/磁力下载
 * （每任务可选走节点/直连，默认走节点）。
 */
class V0222LogicTest {

    private fun src(path: String): String {
        val candidates = listOf(
            File(path),
            File(System.getProperty("user.home"),
                "workspace/diga-gecko/$path"),
        )
        return candidates.first { it.exists() }.readText()
    }

    private val main by lazy {
        src("app/src/main/java/com/diga/gecko/MainActivity.java")
    }

    @Test
    fun notificationTextOnlyConnected() {
        assertEquals("已连接",
            V0222Logic.connectionNotificationText(false))
        assertEquals("节点不通",
            V0222Logic.connectionNotificationText(true))
        // 状态机文案同步：不带节点名/前缀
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
    fun magnetParsing() {
        val hex = "0123456789abcdef0123456789abcdef01234567"
        val m = V0222Logic.parseMagnet(
            "magnet:?xt=urn:btih:$hex&dn=Test%20File&tr=udp%3A%2F%2Ftracker.example.com%3A1337")
        assertNotNull(m)
        assertEquals(hex, m!!.infoHash)
        assertEquals("Test File", m.displayName)
        assertEquals(listOf("udp://tracker.example.com:1337"), m.trackers)
        // 大写 hex 规范化小写
        assertEquals(hex, V0222Logic.parseMagnet(
            "magnet:?xt=urn:btih:${hex.uppercase()}")!!.infoHash)
        // base32 32 位转 hex
        val b32 = V0222Logic.parseMagnet(
            "magnet:?xt=urn:btih:MFRGG2DFMZTWQ2LKNNWG23TPOJQXE2A=")
        assertNull(b32) // 含 = 填充不是标准磁力 base32
        val b32ok = V0222Logic.base32ToHex(
            "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567")
        assertNotNull(b32ok)
        assertEquals(40, b32ok!!.length)
        // 非法一律拒绝
        assertNull(V0222Logic.parseMagnet(null))
        assertNull(V0222Logic.parseMagnet(""))
        assertNull(V0222Logic.parseMagnet("https://example.com/x.torrent"))
        assertNull(V0222Logic.parseMagnet("magnet:?dn=no-hash"))
        assertNull(V0222Logic.parseMagnet(
            "magnet:?xt=urn:btih:zzzz"))
        assertNull(V0222Logic.parseMagnet(
            "magnet:?xt=urn:sha1:$hex"))
        assertTrue(V0222Logic.isMagnet("magnet:?xt=urn:btih:$hex"))
        assertFalse(V0222Logic.isMagnet("magnet:?xt=urn:btih:abc"))
    }

    @Test
    fun routeGuardNoAutoDirect() {
        // 走节点：代理关/未连接阻止，不自动降级直连
        assertNotNull(V0222Logic.nodeRouteBlockReason(
            ProxyScope.OFF, false))
        assertTrue(V0222Logic.nodeRouteBlockReason(
            ProxyScope.OFF, false)!!.contains("不会自动改直连"))
        assertNotNull(V0222Logic.nodeRouteBlockReason(
            ProxyScope.BROWSER, false))
        assertNull(V0222Logic.nodeRouteBlockReason(
            ProxyScope.BROWSER, true))
        assertNull(V0222Logic.nodeRouteBlockReason(
            ProxyScope.SYSTEM, true))
        // 切换到走节点同样守卫；切换到直连不阻止（UI 弹警告）
        assertNotNull(V0222Logic.switchBlockReason(
            V0222Logic.ROUTE_NODE, ProxyScope.OFF, false))
        assertNull(V0222Logic.switchBlockReason(
            V0222Logic.ROUTE_DIRECT, ProxyScope.OFF, false))
        assertEquals("走节点", V0222Logic.routeLabel("NODE"))
        assertEquals("直连", V0222Logic.routeLabel("DIRECT"))
        assertEquals("走节点", V0222Logic.routeLabel(null))
        assertTrue(V0222Logic.DIRECT_WARNING.contains("真实 IP"))
    }

    @Test
    fun torrentPathSafety() {
        assertTrue(V0222Logic.isSafeTorrentPath("movie.mp4"))
        assertTrue(V0222Logic.isSafeTorrentPath("dir/sub/file.txt"))
        assertFalse(V0222Logic.isSafeTorrentPath("../evil"))
        assertFalse(V0222Logic.isSafeTorrentPath("dir/../../evil"))
        assertFalse(V0222Logic.isSafeTorrentPath("/etc/passwd"))
        assertFalse(V0222Logic.isSafeTorrentPath("C:\\windows\\evil"))
        assertFalse(V0222Logic.isSafeTorrentPath("dir\\..\\evil"))
        assertFalse(V0222Logic.isSafeTorrentPath(""))
        assertFalse(V0222Logic.isSafeTorrentPath(null))
        assertFalse(V0222Logic.isSafeTorrentPath("./file"))
        assertTrue(V0222Logic.torrentPathsSafe(
            listOf("a/b.txt", "c.mp4")))
        assertFalse(V0222Logic.torrentPathsSafe(
            listOf("a/b.txt", "../evil")))
        assertFalse(V0222Logic.torrentPathsSafe(emptyList()))
    }

    @Test
    fun btStatusAndMenu() {
        assertEquals("RUNNING", V0222Logic.btRecordStatus(
            "DOWNLOADING", false, false, 0.5))
        assertEquals("RUNNING", V0222Logic.btRecordStatus(
            "DOWNLOADING_METADATA", false, false, 0.0))
        assertEquals("SEEDING", V0222Logic.btRecordStatus(
            "SEEDING", false, false, 1.0))
        assertEquals("PAUSED", V0222Logic.btRecordStatus(
            "DOWNLOADING", true, false, 0.5))
        assertEquals("FAILED", V0222Logic.btRecordStatus(
            "DOWNLOADING", false, true, 0.5))
        assertEquals("下载中", V0222Logic.btSection("RUNNING"))
        assertEquals("已完成", V0222Logic.btSection("SEEDING"))
        assertEquals("失败", V0222Logic.btSection("FAILED"))
        val nodeMenu = V0222Logic.btMenuActions("RUNNING", "NODE")
        assertTrue(nodeMenu.contains("切换为直连"))
        assertTrue(nodeMenu.contains("选择文件"))
        assertTrue(nodeMenu.contains("删除任务"))
        assertTrue(nodeMenu.contains("删除任务和文件"))
        val directMenu = V0222Logic.btMenuActions("SEEDING", "DIRECT")
        assertTrue(directMenu.contains("切换为走节点"))
        assertTrue(directMenu.contains("停止做种"))
        assertTrue(directMenu.contains("打开"))
    }

    private fun node(id: String) = NodeProfile(
        id = id, name = id, protocol = Protocol.VLESS,
        server = "example.com", port = 443,
        rawLink = "vless://example", outboundJson =
            """{"type":"vless","server":"example.com","server_port":443,"uuid":"00000000-0000-4000-8000-000000000000"}""",
    )

    @Test
    fun btInboundForcedViaNode() {
        // 分流模式下 bt-in 仍全部强制走节点（不查国内规则）
        val config = JSONObject(ConfigBuilder.buildDual(
            browser = ConfigBuilder.SideConfig(
                node = node("n1"), routeMode = RouteMode.SPLIT),
            system = null,
            ruleSetDir = "/tmp/ruleset",
            listenPort = 2080,
            btListenPort = 2090,
        ))
        val inbounds = config.getJSONArray("inbounds")
        var btInbound = false
        for (i in 0 until inbounds.length()) {
            val inbound = inbounds.getJSONObject(i)
            if (inbound.optString("tag") == "bt-in") {
                btInbound = true
                assertEquals(2090, inbound.getInt("listen_port"))
                assertEquals("127.0.0.1", inbound.getString("listen"))
            }
        }
        assertTrue(btInbound)
        val rules = config.getJSONObject("route").getJSONArray("rules")
        val first = rules.getJSONObject(0)
        assertEquals("bt-in", first.getString("inbound"))
        assertEquals("browser-proxy", first.getString("outbound"))
        // bt-in 无直连规则
        for (i in 0 until rules.length()) {
            val rule = rules.getJSONObject(i)
            if (rule.optString("inbound") == "bt-in") {
                assertFalse(rule.optString("outbound") == "direct")
            }
        }
        // 代理关（直连侧）不生成 bt 入站，走节点任务无路可走被守卫
        val directConfig = JSONObject(ConfigBuilder.buildDual(
            browser = ConfigBuilder.SideConfig(direct = true),
            system = null,
            listenPort = 2080,
            btListenPort = 2090,
        ))
        val directInbounds = directConfig.getJSONArray("inbounds")
        for (i in 0 until directInbounds.length()) {
            assertFalse(directInbounds.getJSONObject(i)
                .optString("tag") == "bt-in")
        }
    }

    @Test
    fun wiringAndVersion() {
        assertTrue(main.contains("VERSION = \"0.2.22\""))
        assertTrue(main.contains("添加磁力链接"))
        assertTrue(main.contains("添加种子文件"))
        assertTrue(main.contains("chooseBtRoute"))
        assertTrue(main.contains("syncBtGuard()"))
        assertTrue(main.contains("restoreBtTasks()"))
        assertTrue(main.contains("magnet:"))
        val bt = src("app/src/main/java/com/diga/gecko/core/BtManager.java")
        // 走节点会话防泄漏设置齐全
        assertTrue(bt.contains("proxy_peer_connections"))
        assertTrue(bt.contains("proxy_tracker_connections"))
        assertTrue(bt.contains("proxy_hostnames"))
        assertTrue(bt.contains("anonymous_mode"))
        assertTrue(bt.contains("enable_dht"))
        assertTrue(bt.contains("enable_upnp"))
        assertTrue(bt.contains("127.0.0.1:0"))
        assertTrue(bt.contains("DISABLE_DHT"))
        val manifest = src("app/src/main/AndroidManifest.xml")
        assertTrue(manifest.contains("BtService"))
        assertTrue(manifest.contains("FOREGROUND_SERVICE_DATA_SYNC"))
        assertTrue(manifest.contains("fileprovider"))
        val gradle = src("app/build.gradle.kts")
        assertTrue(gradle.contains("libtorrent4j:2.1.0-39"))
        assertTrue(gradle.contains("versionName = \"0.2.22\""))
        val manual = src("manual-build.py")
        assertTrue(manual.contains("libtorrent4j-android-arm64"))
        assertTrue(manual.contains("\"--version-name\", \"0.2.22\""))
    }
}
