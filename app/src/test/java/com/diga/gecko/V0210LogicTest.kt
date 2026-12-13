package com.diga.gecko

import com.diga.gecko.core.V0210Logic
import com.diga.gecko.data.BrowserSettings
import com.diga.gecko.data.BrowserState
import com.diga.gecko.data.BrowserStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class V0210LogicTest {

    @Test
    fun museHostExcludedSubdomainsIncludedLookalikesNot() {
        // 本域与任意子域排除（含大小写/端口/路径/尾点/userinfo）
        assertTrue(V0210Logic.isPullRefreshExcludedHost(
            "https://muse.ai/chat/abc"))
        assertTrue(V0210Logic.isPullRefreshExcludedHost(
            "https://www.muse.ai/"))
        assertTrue(V0210Logic.isPullRefreshExcludedHost(
            "https://chat.muse.ai:443/x?y=1"))
        assertTrue(V0210Logic.isPullRefreshExcludedHost("MUSE.AI."))
        assertTrue(V0210Logic.isPullRefreshExcludedHost(
            "https://user@muse.ai/"))
        // 相似域名不误伤
        assertFalse(V0210Logic.isPullRefreshExcludedHost(
            "https://fakemuse.ai/"))
        assertFalse(V0210Logic.isPullRefreshExcludedHost(
            "https://evil-muse.ai/"))
        assertFalse(V0210Logic.isPullRefreshExcludedHost(
            "https://muse.ai.evil.com/"))
        assertFalse(V0210Logic.isPullRefreshExcludedHost(
            "https://example.com/muse.ai"))
        assertFalse(V0210Logic.isPullRefreshExcludedHost(""))
        assertFalse(V0210Logic.isPullRefreshExcludedHost(null))
        assertEquals("muse.ai",
            V0210Logic.hostKey("https://muse.ai:443/chat"))
        assertEquals("", V0210Logic.hostKey("  "))
    }

    @Test
    fun pullRefreshDefaultOnAndPersisted() {
        assertTrue(V0210Logic.resolvePullRefreshEnabled(null))
        assertTrue(V0210Logic.resolvePullRefreshEnabled(true))
        assertFalse(V0210Logic.resolvePullRefreshEnabled(false))
        assertTrue(BrowserSettings().pullRefreshEnabled)

        val dir = Files.createTempDirectory("zz-v0210").toFile()
        try {
            val file = File(dir, "browser.json")
            // 老数据无 pullRefreshEnabled 字段：默认开
            file.writeText("""{"settings":{"darkTheme":true}}""")
            assertTrue(BrowserStore(file).load()
                .settings.pullRefreshEnabled)
            // 关掉后往返持久化记住
            BrowserStore(file).save(BrowserState(
                settings = BrowserSettings(pullRefreshEnabled = false)))
            assertFalse(BrowserStore(file).load()
                .settings.pullRefreshEnabled)
            // 再打开也记住
            BrowserStore(file).save(BrowserState(
                settings = BrowserSettings(pullRefreshEnabled = true)))
            assertTrue(BrowserStore(file).load()
                .settings.pullRefreshEnabled)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun containerCanScrollUpLogic() {
        // overflow auto/scroll、内容更高、离顶 >1px 才能上滚
        assertTrue(V0210Logic.containerCanScrollUp(
            120.0, 2000.0, 600.0, "auto"))
        assertTrue(V0210Logic.containerCanScrollUp(
            2.0, 2000.0, 600.0, "scroll"))
        assertTrue(V0210Logic.containerCanScrollUp(
            50.0, 2000.0, 600.0, "OVERLAY"))
        // 已到顶 / 亚像素误差：不能上滚，允许下拉刷新
        assertFalse(V0210Logic.containerCanScrollUp(
            0.0, 2000.0, 600.0, "auto"))
        assertFalse(V0210Logic.containerCanScrollUp(
            1.0, 2000.0, 600.0, "auto"))
        // 内容不比可视区高：不是可滚动容器
        assertFalse(V0210Logic.containerCanScrollUp(
            50.0, 600.0, 600.0, "auto"))
        // overflow visible/hidden 不是滚动容器
        assertFalse(V0210Logic.containerCanScrollUp(
            50.0, 2000.0, 600.0, "visible"))
        assertFalse(V0210Logic.containerCanScrollUp(
            50.0, 2000.0, 600.0, null))
    }

    @Test
    fun innerStateFreshnessAndHostMatch() {
        val start = 10_000L
        // 手势中到达（含持续数秒后）适用
        assertTrue(V0210Logic.innerStateApplies(
            start + 3000, start, "https://example.com/a",
            "https://example.com/b"))
        // 手势开始前 1.5s 内到达适用（滚动刚停就下拉）
        assertTrue(V0210Logic.innerStateApplies(
            start - 1500, start, "example.com", "example.com"))
        // 更早的旧上报不适用
        assertFalse(V0210Logic.innerStateApplies(
            start - 1501, start, "example.com", "example.com"))
        assertFalse(V0210Logic.innerStateApplies(
            0L, start, "example.com", "example.com"))
        // 异 host 上报不适用（切页/后台标签串话）
        assertFalse(V0210Logic.innerStateApplies(
            start + 100, start, "https://other.com/",
            "https://example.com/"))
    }

    @Test
    fun pullRefreshGateCombinesSwitchDomainInnerAndGeometry() {
        fun decide(
            enabled: Boolean = true,
            url: String = "https://example.com/",
            inner: Boolean = false,
            dy: Float = 300f,
            scrollY: Int = 0,
        ) = V0210Logic.pullRefreshShouldTrigger(
            enabled, url, inner, dy, 0f, scrollY, 200f,
            500f, 1000, 100f, home = false, fullscreen = false)

        // 普通网页顶部下拉：仍可刷新（不回归 v0.2.6 行为）
        assertTrue(decide())
        // 开关关：不刷新
        assertFalse(decide(enabled = false))
        // muse.ai 及其子域：不刷新
        assertFalse(decide(url = "https://muse.ai/chat"))
        assertFalse(decide(url = "https://www.muse.ai/chat"))
        // 内部容器还能上滚：不刷新（翻聊天记录）
        assertFalse(decide(inner = true))
        // 内部到顶后（inner=false）继续拉满：可刷新
        assertTrue(decide(inner = false))
        // 几何条件仍生效：距离不够 / 外层不在顶部不刷新
        assertFalse(decide(dy = 100f))
        assertFalse(decide(scrollY = 10))
    }

    @Test
    fun sourceWiringAssertions() {
        val root = listOf(
            File("app/src/main"),
            File(System.getProperty("user.home"),
                "workspace/diga-gecko/app/src/main"),
        ).firstOrNull { it.exists() } ?: return
        val main = File(root,
            "java/com/diga/gecko/MainActivity.java").readText()
        assertTrue(main.contains("viaSwitchRow(\"下拉刷新\""))
        assertTrue(main.contains("copySettingsPullRefresh"))
        assertTrue(main.contains("onPullScrollState"))
        assertTrue(main.contains("V0210Logic"))
        assertTrue(main.contains("\"0.2.26\""))
        val content = File(root,
            "assets/diga-bridge/content.js").readText()
        assertTrue(content.contains("pull-scroll-state"))
        assertTrue(content.contains("touchstart"))
        val background = File(root,
            "assets/diga-bridge/background.js").readText()
        assertTrue(background.contains("pull-scroll-state"))
        val manifest = File(root,
            "assets/diga-bridge/manifest.json").readText()
        assertTrue(manifest.contains("\"version\": \"1.2\""))
    }
}
