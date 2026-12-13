package com.diga.gecko.core

/**
 * v0.4.6 纯逻辑：浏览器标识（User-Agent）预设，Via 式五选一。
 * 安卓预设用系统 WebView 默认 UA 去掉 "; wv" 标记（v0.4.4 逻辑），
 * 其余为固定预设字符串。旧「桌面模式」迁移：开 -> Windows，关 -> 安卓。
 */
enum class UserAgentPreset(val label: String, val fixedUa: String?) {
    ANDROID("安卓", null),
    WINDOWS(
        "Windows",
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
    ),
    IPHONE(
        "iPhone",
        "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) " +
            "AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 " +
            "Mobile/15E148 Safari/604.1",
    ),
    IPAD(
        "iPad",
        "Mozilla/5.0 (iPad; CPU OS 17_0 like Mac OS X) " +
            "AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 " +
            "Mobile/15E148 Safari/604.1",
    ),
    MAC(
        "Mac",
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) " +
            "AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 " +
            "Safari/605.1.15",
    ),
    ;

    /** 实际写入 WebView 的 UA；安卓预设基于系统默认 UA 去 wv 标记。 */
    fun resolve(defaultUa: String): String =
        fixedUa ?: UserAgentLogic.stripWebViewMarker(defaultUa)

    companion object {
        /** 按存储名解析；未知/空回退安卓。 */
        fun fromName(name: String?): UserAgentPreset =
            values().firstOrNull { it.name == name } ?: ANDROID

        /**
         * 旧配置迁移：已有 userAgentPreset 用它；
         * 否则旧 desktopMode 开 -> Windows，关 -> 安卓。
         */
        fun migrate(storedName: String?, legacyDesktopMode: Boolean): UserAgentPreset =
            if (storedName.isNullOrBlank()) {
                if (legacyDesktopMode) WINDOWS else ANDROID
            } else {
                fromName(storedName)
            }
    }
}

/**
 * z v0.4.4 的 UA 去 WebView 标记逻辑（原在 V044Logic.kt，未随清单移植，
 * 等价实现并入本文件）。Gecko UA 本身没有 wv 标记，此函数对它无副作用，
 * 保留是为了 UserAgentPreset.ANDROID 的 resolve 语义与 z 一致。
 */
object UserAgentLogic {
    fun stripWebViewMarker(defaultUa: String): String =
        defaultUa
            .replace("; wv)", ")")
            .replace("; wv;", ";")
            .replace("Version/4.0 ", "")
            .trim()
}
