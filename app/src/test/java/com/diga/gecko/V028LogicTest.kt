package com.diga.gecko

import com.diga.gecko.core.V028Logic
import com.diga.gecko.data.BrowserSettings
import com.diga.gecko.data.BrowserState
import com.diga.gecko.data.BrowserStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class V028LogicTest {

    @get:Rule
    val tmpFolder = TemporaryFolder()

    @Test
    fun siteTextZoomEffectiveAndFallback() {
        val sites = mapOf("example.com" to 150, "news.site" to 80)
        // 本站记录优先（host 大小写/路径不影响）
        assertEquals(150, V028Logic.effectiveTextZoom(
            100, sites, "https://Example.COM/a/b"))
        assertEquals(80, V028Logic.effectiveTextZoom(
            120, sites, "http://news.site/x"))
        // 未单独设置跟随全局；主页/about 也用全局
        assertEquals(120, V028Logic.effectiveTextZoom(
            120, sites, "https://other.com/"))
        assertEquals(120, V028Logic.effectiveTextZoom(120, sites, null))
        assertEquals(120, V028Logic.effectiveTextZoom(
            120, sites, "about:blank"))
        assertTrue(V028Logic.hasSiteTextZoom(sites, "https://example.com/"))
        assertFalse(V028Logic.hasSiteTextZoom(sites, "https://other.com/"))
    }

    @Test
    fun siteTextZoomSetClearAndPersistence() {
        var sites = V028Logic.withSiteTextZoom(
            emptyMap(), "https://Example.com/page", 148)
        assertEquals(mapOf("example.com" to 150), sites)
        sites = V028Logic.withSiteTextZoom(sites, "example.com", null)
        assertTrue(sites.isEmpty())

        // 持久化往返：重启浏览器（重新 load）本站比例还在
        val dir = tmpFolder.newFolder("browser")
        val store = BrowserStore(File(dir, "browser.json"))
        store.save(BrowserState(settings = BrowserSettings(
            textZoom = 110,
            siteTextZoom = mapOf("example.com" to 150))))
        val loaded = BrowserStore(File(dir, "browser.json")).load()
        assertEquals(110, loaded.settings.textZoom)
        assertEquals(150, loaded.settings.siteTextZoom["example.com"])
        assertEquals(150, V028Logic.effectiveTextZoom(
            loaded.settings.textZoom, loaded.settings.siteTextZoom,
            "https://example.com/"))
        // 老数据无 siteTextZoom 字段默认空
        assertTrue(BrowserSettings().siteTextZoom.isEmpty())
    }

    @Test
    fun downloadTapStopsRunning() {
        assertEquals("取消下载", V028Logic.downloadTapAction("RUNNING", false))
        assertEquals("打开", V028Logic.downloadTapAction("DONE", true))
        assertEquals("菜单", V028Logic.downloadTapAction("FAILED", false))
        assertEquals("菜单", V028Logic.downloadTapAction("DONE", false))
    }
}
