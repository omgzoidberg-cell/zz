package com.diga.gecko.core

/**
 * v0.2.9 代理页布局规格。
 *
 * v0.2.8 去掉底部「浏览器代理/系统代理」文字后真机代理页空白：
 * 只剩标题、中间的开关和延迟，模式/节点/重连/底部三页不见。
 * 列表页脚手架此前靠 wrap_content + weight 隐式撑开，且标签页给
 * listContent 设的 minimumHeight、ScrollView 滚动位置从不重置，
 * 切到代理页时内容区可能被顶出可视区、页脚位置漂移。
 * 本版把高度/权重全部显式化：内容区 weight=1 占满剩余空间，
 * 页脚开关行与三页按键行固定高度贴底，打开任何列表页先重置
 * minimumHeight 与滚动位置。
 */
object V029Logic {

    /** 内容区（ScrollView）在列表页纵向布局中的权重：占满剩余高度。 */
    const val LIST_CONTENT_WEIGHT = 1f

    /** 页脚开关行固定高度（dp）：只留开关+延迟，不显示代理文字。 */
    const val PROXY_SWITCH_ROW_DP = 56

    /** 页脚底部三页按键行固定高度（dp）：系统/浏览器/订阅。 */
    const val PROXY_TABS_ROW_DP = 54

    /** 页脚灰条高度（dp）。 */
    const val PROXY_FOOTER_BAR_DP = 8

    /** 页脚总高度（dp）= 灰条 + 开关行 + 三页按键行。 */
    fun proxyFooterHeightDp(): Int =
        PROXY_FOOTER_BAR_DP + PROXY_SWITCH_ROW_DP + PROXY_TABS_ROW_DP

    /** 模式横排按钮固定高度（dp）。 */
    const val PROXY_MODE_BUTTON_DP = 40

    /** 底部三页标题，顺序固定。 */
    val PROXY_TAB_TITLES = listOf("系统", "浏览器", "订阅")

    /** 打开列表页时必须重置的残留状态（标签页贴底布局的副作用）。 */
    fun shouldResetListState(kind: String): Boolean = kind.isNotEmpty()
}
