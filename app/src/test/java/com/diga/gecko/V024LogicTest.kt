package com.diga.gecko

import com.diga.gecko.core.QrContent
import com.diga.gecko.core.QrContentLogic
import com.diga.gecko.core.V022Logic
import com.diga.gecko.core.V023Logic
import com.diga.gecko.core.V024Logic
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

class V024LogicTest {

    @get:Rule
    val tmpFolder = TemporaryFolder()

    /** 拖动位移超阈值才算拖动（拖动时取消长按，不误触发断开）。 */
    @Test
    fun dragThresholdSeparatesTapAndDrag() {
        val threshold = 24f // dp(8) 在 3x 密度下约 24px
        assertFalse(V024Logic.exceedsDragThreshold(0f, 0f, threshold))
        assertFalse(V024Logic.exceedsDragThreshold(10f, 10f, threshold))
        assertFalse(V024Logic.exceedsDragThreshold(24f, 0f, threshold))
        assertTrue(V024Logic.exceedsDragThreshold(25f, 0f, threshold))
        assertTrue(V024Logic.exceedsDragThreshold(18f, 18f, threshold))
        assertTrue(V024Logic.exceedsDragThreshold(-40f, 5f, threshold))
        assertEquals(500L, V024Logic.FAB_LONG_PRESS_MS)
    }

    /** 代理开关开启色比普通强调蓝深一档，且深浅底上都清晰。 */
    @Test
    fun proxySwitchColorDeeperAndClear() {
        for (dark in listOf(false, true)) {
            val proxy = V024Logic.proxySwitchColor(dark)
            val accent = V022Logic.accentColor(dark)
            assertTrue("proxy switch deeper dark=$dark", proxy != accent)
            // 更深 = 相对亮度更低（对比度对白更高）
            assertTrue(
                "proxy darker dark=$dark",
                V023Logic.contrastRatio(proxy, 0xFFFFFFFF.toInt()) >
                    V023Logic.contrastRatio(accent, 0xFFFFFFFF.toInt()))
            // 与页面背景对比至少 3:1，开/关状态看得清
            assertTrue(
                "proxy/bg dark=$dark",
                V023Logic.contrastRatio(proxy, V022Logic.bgColor(dark)) >= 3.0)
        }
    }

    /** 主页扫码正方形图标与多标签图标尺寸。 */
    @Test
    fun iconSizes() {
        assertEquals(24, V024Logic.SCAN_ICON_SIZE_DP)
        assertTrue(V024Logic.TAB_ICON_TEXT_SIZE < 20)
        assertEquals(15, V024Logic.TAB_ICON_TEXT_SIZE)
    }

    /** 网页添加到主页：可加判定、去重、标题兜底。 */
    @Test
    fun addToHomeLogic() {
        assertTrue(V024Logic.canAddToHome("https://example.com/a", false, false))
        assertTrue(V024Logic.canAddToHome("http://example.com", false, false))
        assertFalse(V024Logic.canAddToHome("https://example.com", true, false))
        assertFalse(V024Logic.canAddToHome("https://www.google.com/", false, true))
        assertFalse(V024Logic.canAddToHome("about:blank", false, false))
        assertFalse(V024Logic.canAddToHome("", false, false))
        assertFalse(V024Logic.canAddToHome(null, false, false))

        val existing = listOf("https://Example.com/", "https://a.com/path")
        assertTrue(V024Logic.isDuplicateShortcut(existing, "https://example.com"))
        assertTrue(V024Logic.isDuplicateShortcut(existing, "https://a.com/path/"))
        assertFalse(V024Logic.isDuplicateShortcut(existing, "https://a.com/other"))
        assertFalse(V024Logic.isDuplicateShortcut(existing, "https://b.com"))

        assertEquals("标题", V024Logic.shortcutTitle(" 标题 ", "https://a.com"))
        assertEquals("a.com", V024Logic.shortcutTitle("", "https://a.com/x"))
        assertEquals("a.com", V024Logic.shortcutTitle(null, "https://a.com"))
    }

    /** 扫码导入四协议都识别为节点链接，普通网址不误判。 */
    @Test
    fun qrNodeLinkFourProtocols() {
        val links = listOf(
            "vless://uuid@example.com:443?type=ws#n",
            "hysteria2://pass@example.com:443#n",
            "hy2://pass@example.com:443#n",
            "vmess://uuid@example.com:443?type=ws#n",
            "wireguard://key@example.com:51820?publickey=pk#n",
            "wg://key@example.com:51820?publickey=pk#n",
        )
        for (link in links) {
            assertTrue(link, V024Logic.isNodeLink(link))
            assertTrue(link, QrContentLogic.classify(link) is QrContent.NodeLink)
        }
        assertFalse(V024Logic.isNodeLink("https://example.com"))
        assertTrue(QrContentLogic.classify("https://example.com")
            is QrContent.Url)
    }

    /** 本地节点分组文案 + 展开状态默认展开并持久化往返。 */
    @Test
    fun localGroupAndExpandedPersistence() {
        assertEquals("本地节点", V024Logic.LOCAL_GROUP_TITLE)
        assertEquals("3 个节点", V024Logic.localGroupSubtitle(3))
        assertTrue(BrowserSettings().localNodesExpanded)

        val file = File(tmpFolder.root, "browser.json")
        BrowserStore(file).save(
            BrowserState(settings = BrowserSettings(localNodesExpanded = false)))
        assertFalse(BrowserStore(file).load().settings.localNodesExpanded)

        // 老数据无字段：默认展开（同 v0.2.3 平铺）
        file.writeText("""{"settings":{"darkTheme":true}}""")
        val loaded = BrowserStore(file).load()
        assertTrue(loaded.settings.localNodesExpanded)
        assertTrue(loaded.settings.darkTheme)
    }
}
