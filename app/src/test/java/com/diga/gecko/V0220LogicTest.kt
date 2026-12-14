package com.diga.gecko

import com.diga.gecko.core.ConfigBuilder
import com.diga.gecko.core.ProxyScope
import com.diga.gecko.core.ProxySide
import com.diga.gecko.core.V0212Logic
import com.diga.gecko.core.V0220Logic
import com.diga.gecko.core.V023Logic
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
import kotlin.math.pow

/**
 * v0.2.20：混合式代理页（单范围状态机/迁移）、去掉本机
 * 端口账密锁、设置去导入导出入口。
 */
class V0220LogicTest {

    private fun src(path: String): String = listOf(
        File(path),
        File(System.getProperty("user.home"), "workspace/diga-gecko/$path"),
    ).firstOrNull { it.exists() }?.readText() ?: ""

    private val main by lazy {
        src("app/src/main/java/com/diga/gecko/MainActivity.java")
    }

    private fun node(id: String) = NodeProfile(
        id = id,
        name = id,
        protocol = Protocol.VLESS,
        server = "example.com",
        port = 443,
        rawLink = "vless://example",
        outboundJson = """{"type":"vless","server":"example.com","server_port":443,"uuid":"11111111-2222-3333-4444-555555555555"}""",
    )

    // ------------------------------------------------ 范围状态机/迁移

    @Test
    fun scopeMigrationMatrix() {
        // 双开优先全局系统（降为仅浏览器会让其他 App 静默直连）
        assertEquals(
            ProxyScope.SYSTEM,
            V0220Logic.migrateScope(browserEnabled = true, systemEnabled = true),
        )
        assertEquals(
            ProxyScope.SYSTEM,
            V0220Logic.migrateScope(browserEnabled = false, systemEnabled = true),
        )
        assertEquals(
            ProxyScope.BROWSER,
            V0220Logic.migrateScope(browserEnabled = true, systemEnabled = false),
        )
        assertEquals(
            ProxyScope.OFF,
            V0220Logic.migrateScope(browserEnabled = false, systemEnabled = false),
        )
        // 统一选择取侧与迁移一致
        assertEquals(ProxySide.SYSTEM, V0220Logic.migrationSourceSide(true))
        assertEquals(ProxySide.BROWSER, V0220Logic.migrationSourceSide(false))
    }

    @Test
    fun scopeReconcileAfterRevoke() {
        // VPN 被顶掉只清了 systemEnabled：范围回落关，不复活
        assertEquals(
            ProxyScope.OFF,
            V0220Logic.reconcileScope(ProxyScope.SYSTEM, false, false),
        )
        assertEquals(
            ProxyScope.SYSTEM,
            V0220Logic.reconcileScope(ProxyScope.SYSTEM, false, true),
        )
        assertEquals(
            ProxyScope.OFF,
            V0220Logic.reconcileScope(ProxyScope.BROWSER, false, false),
        )
        assertEquals(
            ProxyScope.BROWSER,
            V0220Logic.reconcileScope(ProxyScope.BROWSER, true, false),
        )
        assertEquals(
            ProxyScope.OFF,
            V0220Logic.reconcileScope(ProxyScope.OFF, true, true),
        )
    }

    @Test
    fun scopeFlagsMutuallyExclusive() {
        for (scope in ProxyScope.values()) {
            assertFalse(
                V0220Logic.browserFlag(scope) && V0220Logic.systemFlag(scope),
            )
        }
        assertTrue(V0220Logic.browserFlag(ProxyScope.BROWSER))
        assertTrue(V0220Logic.systemFlag(ProxyScope.SYSTEM))
        assertEquals(ProxySide.BROWSER, V0220Logic.activeSide(ProxyScope.BROWSER))
        assertEquals(ProxySide.SYSTEM, V0220Logic.activeSide(ProxyScope.SYSTEM))
        assertNull(V0220Logic.activeSide(ProxyScope.OFF))
        // 总开关重开回上次范围，没记过默认仅浏览器
        assertEquals(ProxyScope.SYSTEM, V0220Logic.reopenScope(ProxyScope.SYSTEM))
        assertEquals(ProxyScope.BROWSER, V0220Logic.reopenScope(ProxyScope.BROWSER))
        assertEquals(ProxyScope.BROWSER, V0220Logic.reopenScope(ProxyScope.OFF))
        assertEquals(ProxyScope.BROWSER, V0220Logic.reopenScope(null))
    }

    @Test
    fun autoRowsVisibilityAndSubtitles() {
        assertTrue(V0220Logic.showAutoNodeRows(RouteMode.AUTO, false))
        assertTrue(V0220Logic.showAutoNodeRows(RouteMode.SPLIT, true))
        assertFalse(V0220Logic.showAutoNodeRows(RouteMode.SPLIT, false))
        assertFalse(V0220Logic.showAutoNodeRows(RouteMode.GLOBAL, false))

        assertEquals(
            "已关闭 · 点开关开启",
            V0220Logic.statusCardSubtitle(
                ProxyScope.OFF, RouteMode.SPLIT, false, "未连接",
            ),
        )
        assertEquals(
            "仅浏览器 · 分流 · 已连接",
            V0220Logic.statusCardSubtitle(
                ProxyScope.BROWSER, RouteMode.SPLIT, false, "已连接",
            ),
        )
        assertEquals(
            "全局系统 · 自动 · 链式 · 已连接",
            V0220Logic.statusCardSubtitle(
                ProxyScope.SYSTEM, RouteMode.AUTO, true, "已连接",
            ),
        )
        assertEquals(
            "还没有订阅，点按添加",
            V0220Logic.subscriptionEntrySubtitle(0, 0, true),
        )
        assertTrue(
            V0220Logic.subscriptionEntrySubtitle(2, 36, true)
                .contains("36 个节点"),
        )
        // 主页代理入口只显示「代理」两个字，不带范围后缀；
        // 开/关靠图标颜色区分（开=开关蓝，关=灰）
        for (scope in ProxyScope.values()) {
            assertEquals("代理", V0220Logic.homeProxyStatus(scope))
        }
        for (dark in listOf(false, true)) {
            assertTrue(
                V0220Logic.homeProxyIconColor(ProxyScope.BROWSER, dark) !=
                    V0220Logic.homeProxyIconColor(ProxyScope.OFF, dark),
            )
            assertEquals(
                V0220Logic.homeProxyIconColor(ProxyScope.BROWSER, dark),
                V0220Logic.homeProxyIconColor(ProxyScope.SYSTEM, dark),
            )
        }
    }

    // ------------------------------------------------ 布局/渲染

    private fun luminance(color: Int): Double {
        fun channel(v: Int): Double {
            val c = v / 255.0
            return if (c <= 0.03928) c / 12.92
            else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel((color shr 16) and 0xFF) +
            0.7152 * channel((color shr 8) and 0xFF) +
            0.0722 * channel(color and 0xFF)
    }

    private fun contrast(a: Int, b: Int): Double {
        val (hi, lo) = if (luminance(a) >= luminance(b)) {
            luminance(a) to luminance(b)
        } else {
            luminance(b) to luminance(a)
        }
        return (hi + 0.05) / (lo + 0.05)
    }

    @Test
    fun segmentLayoutAndContrast() {
        // 360dp 窄屏三等分容得下「全局系统」四字
        assertTrue(V0220Logic.segmentCellWidthDp(360) >= 72)
        assertTrue(V0220Logic.segmentCellWidthDp(320) >= 56)
        for (dark in listOf(false, true)) {
            // 选中段白字压强调色、未选强调字压字段色，对比度达标
            val accent = V023Logic.roleColor(V023Logic.ROLE_ACCENT, dark)
            val field = V023Logic.roleColor(V023Logic.ROLE_FIELD, dark)
            val white = V023Logic.roleColor(V023Logic.ROLE_WHITE, dark)
            assertTrue(contrast(white, accent) >= 3.0)
            assertTrue(contrast(accent, field) >= 3.0)
            // 代理开关实心蓝（alpha=255），关实心灰
            val on = V0212Logic.switchOnColor(V0212Logic.SWITCH_PROXY, dark)
            val off = V0212Logic.switchOffColor(dark)
            assertEquals(0xFF, (on ushr 24) and 0xFF)
            assertEquals(0xFF, (off ushr 24) and 0xFF)
            assertTrue(on != off)
        }
    }

    // ------------------------------------------------ 无账密配置

    @Test
    fun configHasNoUsers() {
        for (system in listOf(null, ConfigBuilder.SideConfig(
            node("a"), RouteMode.GLOBAL,
        ))) {
            val config = JSONObject(
                ConfigBuilder.buildDual(
                    browser = ConfigBuilder.SideConfig(
                        node("a"), RouteMode.GLOBAL,
                    ),
                    system = system,
                    ruleSetDir = "/tmp/ruleset",
                    listenPort = 23456,
                    clashApiPort = 34567,
                    clashSecret = "secret1",
                ),
            )
            val inbounds = config.getJSONArray("inbounds")
            for (i in 0 until inbounds.length()) {
                assertFalse(inbounds.getJSONObject(i).has("users"))
            }
            // Clash secret 保留（不影响连网）
            assertEquals(
                "secret1",
                config.getJSONObject("experimental")
                    .getJSONObject("clash_api").getString("secret"),
            )
        }
        // 源码接线：Gecko SOCKS 无认证、认证弹窗只剩站点认证
        assertTrue(main.contains("network.proxy.socks_remote_dns: true"))
        assertFalse(main.contains("moz-proxy"))
        assertFalse(main.contains("isLocalProxyAuthUri"))
        val core = src(
            "app/src/main/java/com/diga/gecko/core/CoreController.kt",
        )
        assertFalse(core.contains("proxyUsername"))
        assertFalse(core.contains("socksAuthRequest"))
    }

    // ------------------------------------------------ 界面接线

    @Test
    fun proxyPageHybridWiring() {
        // v0.2.28：状态卡总览 + 两侧开关行 + 编辑侧两段 + 订阅入口
        assertTrue(main.contains("buildStatusCard"))
        assertTrue(main.contains("buildSideSwitchRow"))
        assertTrue(main.contains("buildEditSideSegments"))
        assertTrue(main.contains("showSubscriptionPage"))
        assertTrue(main.contains("applySideEnabled"))
        // 底部三开关/三页切换去掉
        assertFalse(main.contains("proxyColumn"))
        assertFalse(main.contains("proxyTab"))
        assertFalse(main.contains("buildSideTab"))
        // 悬浮键长按与主页入口同步新语义
        assertTrue(main.contains("homeProxyIconColor"))
        val pm = src(
            "app/src/main/java/com/diga/gecko/core/ProxyManager.kt",
        )
        assertTrue(pm.contains("fun setSideEnabled"))
        assertTrue(pm.contains("V0228Logic.migrate"))
        assertFalse(pm.contains("unifySelection"))
    }

    @Test
    fun settingsNoImportExportEntries() {
        val settings = main.substring(
            main.indexOf("private void showSettingsPage()"),
            main.indexOf("private void showTextZoomDialog"),
        )
        assertFalse(settings.contains("导出数据"))
        assertFalse(settings.contains("导入数据"))
        assertFalse(settings.contains("导出书签"))
        assertFalse(settings.contains("导入书签"))
        assertFalse(settings.contains("viaSection(\"数据\")"))
    }

    @Test
    fun versionBumped() {
        assertTrue(main.contains("VERSION = \"0.2.30\""))
        val gradle = src("app/build.gradle.kts")
        assertTrue(gradle.contains("versionCode = 34"))
        assertTrue(gradle.contains("versionName = \"0.2.30\""))
        val manual = src("manual-build.py")
        assertTrue(manual.contains("\"--version-code\", \"34\""))
        assertTrue(manual.contains("\"--version-name\", \"0.2.30\""))
        assertTrue(manual.contains("VERSION_CODE = 34"))
        assertTrue(manual.contains("VERSION_NAME = \"0.2.30\""))
    }
}
