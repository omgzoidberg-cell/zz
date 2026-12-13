package com.diga.gecko

import com.diga.gecko.core.V029Logic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class V029LogicTest {

    @Test
    fun proxyLayoutSpecExplicit() {
        // 内容区 weight 占满、页脚固定高度贴底，不靠 wrap 隐式撑开
        assertEquals(1f, V029Logic.LIST_CONTENT_WEIGHT, 0f)
        assertTrue(V029Logic.PROXY_SWITCH_ROW_DP >= 48)
        assertTrue(V029Logic.PROXY_TABS_ROW_DP >= 48)
        assertEquals(
            V029Logic.PROXY_FOOTER_BAR_DP + V029Logic.PROXY_SWITCH_ROW_DP +
                V029Logic.PROXY_TABS_ROW_DP,
            V029Logic.proxyFooterHeightDp())
        assertEquals(listOf("系统", "浏览器", "订阅"),
            V029Logic.PROXY_TAB_TITLES)
        assertTrue(V029Logic.shouldResetListState("proxy"))
    }

    @Test
    fun proxyPageSourceLayoutAssertions() {
        val src = listOf(
            File("app/src/main/java/com/diga/gecko/MainActivity.java"),
            File(System.getProperty("user.home"),
                "workspace/diga-gecko/app/src/main/java/com/diga/gecko/MainActivity.java"),
        ).firstOrNull { it.exists() }?.readText() ?: return
        // 打开列表页重置标签页残留的 minimumHeight 与滚动位置
        assertTrue(src.contains("listContent.setMinimumHeight(0)"))
        assertTrue(src.contains("listScroll.scrollTo(0, 0)"))
        // 内容区显式 weight、页脚显式高度
        assertTrue(src.contains("V029Logic.LIST_CONTENT_WEIGHT"))
        // v0.2.11 起页脚改三列固定高度（开关在名字上方），规格见 V0211Logic
        assertTrue(src.contains("dp(V0213Logic.PROXY_FOOTER_COLUMNS_DP)"))
        // 模式/国内国外/本地节点/重连/底部三页都在代理页构建路径里
        for (s in listOf("buildSideTab", "本地节点", "重连内核",
                "proxyColumn(\"系统\"", "proxyColumn(\"浏览器\"",
                "proxyColumn(\"订阅\"")) {
            assertTrue("代理页缺 $s", src.contains(s))
        }
        // 底部开关行不显示「浏览器代理/系统代理」文字
        val switchSection = src.substringAfter("LinearLayout columns")
            .substringBefore("private void buildSideTab")
        assertTrue(!switchSection.contains("setText(\"浏览器代理\")"))
        assertTrue(!switchSection.contains("setText(\"系统代理\")"))
    }
}
