package com.diga.gecko.core

import com.diga.gecko.data.NodeProfile
import java.security.SecureRandom
import java.util.Base64

/**
 * v0.2.17 纯逻辑：审计前 5 件（堵泄漏/数据防丢/系统代理时序/
 * 本机端口加锁/下载完整性）的可单测判定。只依赖 java.*。
 */
object V0217Logic {

    // ------------------------------------------------ 自动模式校验

    /**
     * 自动模式开启前校验：国内/国外没选齐或选重都阻止并说明，
     * 不再悄悄退化成全局走一个节点（审计第 5 条）。
     * 返回 null 表示可开。
     */
    fun autoModeError(domestic: NodeProfile?, foreign: NodeProfile?): String? {
        if (domestic == null && foreign == null) {
            return "自动模式需要先选国内节点和国外节点"
        }
        if (domestic == null) return "自动模式还缺国内节点，先在「国内」里选一个"
        if (foreign == null) return "自动模式还缺国外节点，先在「国外」里选一个"
        if (domestic.id == foreign.id) {
            return "自动模式的国内和国外不能是同一个节点"
        }
        return null
    }

    // ------------------------------------------------ 切换排队

    /**
     * 内核切换合并器：切换进行中再来的请求不丢弃，标记重跑，
     * 当前轮结束后按最新意图再跑一轮（中间多次只重跑一次，
     * 防抖）。[request] 返回 true 表示调用方应立即开跑；
     * [finishRound] 返回 true 表示还有排队意图、应再跑一轮。
     */
    class ApplyCoalescer {
        private var running = false
        private var rerun = false

        @Synchronized
        fun request(): Boolean {
            if (running) {
                rerun = true
                return false
            }
            running = true
            rerun = false
            return true
        }

        @Synchronized
        fun finishRound(): Boolean {
            if (rerun) {
                rerun = false
                return true
            }
            running = false
            return false
        }

        @Synchronized
        fun isRunning(): Boolean = running
    }

    /** 排队重跑前的防抖等待（毫秒）：连点开关时合并成一轮。 */
    const val APPLY_DEBOUNCE_MS = 150L

    // ------------------------------------------------ 系统代理时序

    /** 等 VpnService 注册就绪的最长等待（毫秒），不再写死猜 0.6 秒。 */
    const val VPN_READY_TIMEOUT_MS = 5_000L

    /** 等就绪的轮询间隔（毫秒）。 */
    const val VPN_READY_POLL_MS = 50L

    /** 内核启动失败自动重试次数（不含首试）。 */
    const val CORE_START_RETRIES = 2

    /** 内核启动重试间隔（毫秒，逐次翻倍）。 */
    fun coreRetryDelayMs(attempt: Int): Long =
        300L shl attempt.coerceIn(0, 3)

    // ------------------------------------------------ 本机端口加锁

    /**
     * 本机代理账密与 Clash API secret：每进程随机生成、只驻内存，
     * 不落盘、不展示。Gecko 库存 SOCKS prefs 没有账密字段
     * （libxul 核实无 network.proxy.socks_username），因此 Gecko
     * 改走 HTTP 代理，407 时经 onAuthPrompt 自动填这组账密；
     * App 自发请求走 SOCKS5 用户名/密码认证（RFC 1929）。
     */
    object LocalProxyAuth {
        val username: String = randomToken(12)
        val password: String = randomToken(24)
        val clashSecret: String = randomToken(24)

        private fun randomToken(bytes: Int): String {
            val buf = ByteArray(bytes)
            SecureRandom().nextBytes(buf)
            return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(buf)
        }
    }

    /**
     * Gecko 407 认证弹窗是否来自本机代理（moz-proxy://127.0.0.1:端口）。
     * 只有精确匹配本机代理才自动填账密，站点认证绝不喂代理密码。
     */
    fun isLocalProxyAuthUri(uri: String?, mixedPort: Int): Boolean {
        if (uri.isNullOrBlank() || mixedPort <= 0) return false
        val u = uri.trim().lowercase()
        return u == "moz-proxy://127.0.0.1:$mixedPort" ||
            u.startsWith("moz-proxy://127.0.0.1:$mixedPort/") ||
            u == "127.0.0.1:$mixedPort"
    }

    /** Clash API 请求头（secret 认证）。 */
    fun clashAuthHeader(secret: String): String = "Bearer $secret"

    // ------------------------------------------------ 数据防丢

    /** 下载进度落盘间隔：RUNNING 进度最多每 5 秒写一次盘。 */
    const val DOWNLOAD_PERSIST_INTERVAL_MS = 5_000L

    /**
     * 下载记录是否该落盘：状态变化（暂停/完成/失败/取消）必落，
     * 纯进度更新按间隔节流（不再每 0.3 秒全量写 browser.json）。
     */
    fun shouldPersistDownload(
        status: String,
        nowMs: Long,
        lastPersistMs: Long,
    ): Boolean {
        if (status != "RUNNING") return true
        return nowMs - lastPersistMs >= DOWNLOAD_PERSIST_INTERVAL_MS
    }

    // ------------------------------------------------ 下载完整性

    /**
     * 下载收尾完整性判定：已知总长时已下载必须等于总长，
     * 中途断流（少）或服务器多给（多）都算不完整，不标完成。
     * 总长未知（chunked/gzip）返回 null（靠流自身截断检测）。
     */
    fun incompleteError(downloaded: Long, total: Long): String? {
        if (total < 0) return null
        if (downloaded == total) return null
        return "下载不完整：已下 $downloaded / 应 $total 字节，可点继续重试"
    }

    enum class ValidatorDecision { APPEND_OK, RESTART_CHANGED, UNKNOWN }

    /**
     * 续传版本校验：保存的 ETag/Last-Modified/总长与本次响应比对。
     * 任一已知项不一致 = 源文件已变化，必须从头下不拼坏文件；
     * 全部已知项一致 = 可追加；没有任何可比项 = UNKNOWN
     * （靠 If-Range 让服务器判定，或总长比对兜底）。
     */
    fun validatorDecision(
        storedEtag: String?,
        responseEtag: String?,
        storedModified: String?,
        responseModified: String?,
        storedTotal: Long,
        responseTotal: Long,
    ): ValidatorDecision {
        var compared = false
        if (!storedEtag.isNullOrBlank() && !responseEtag.isNullOrBlank()) {
            if (storedEtag != responseEtag) {
                return ValidatorDecision.RESTART_CHANGED
            }
            compared = true
        }
        if (!storedModified.isNullOrBlank() &&
            !responseModified.isNullOrBlank()
        ) {
            if (storedModified != responseModified) {
                return ValidatorDecision.RESTART_CHANGED
            }
            compared = true
        }
        if (storedTotal > 0 && responseTotal > 0) {
            if (storedTotal != responseTotal) {
                return ValidatorDecision.RESTART_CHANGED
            }
            compared = true
        }
        return if (compared) ValidatorDecision.APPEND_OK
        else ValidatorDecision.UNKNOWN
    }

    /** If-Range 头值：ETag 优先，其次 Last-Modified，都没有返回 null。 */
    fun ifRangeHeader(etag: String?, lastModified: String?): String? =
        etag?.takeIf { it.isNotBlank() }
            ?: lastModified?.takeIf { it.isNotBlank() }

    private val BINARY_EXTENSIONS = setOf(
        "apk", "zip", "rar", "7z", "tar", "gz", "xz", "bz2",
        "pdf", "mp4", "mkv", "mp3", "flac", "exe", "dmg", "iso",
        "doc", "docx", "xls", "xlsx", "ppt", "pptx", "bin",
    )

    /**
     * 长按下载不带登录 Cookie 时的登录页识别：期望二进制/图片却
     * 拿到 HTML，或最终 URL 落到登录路径且内容是 HTML，判定为
     * 下到了登录页，不保存冒充文件。用户真下载 .html 页面不受影响。
     */
    fun looksLikeLoginPage(
        finalUrl: String,
        contentType: String?,
        suggestedMime: String?,
        fileName: String,
    ): Boolean {
        val mime = contentType?.substringBefore(';')?.trim()?.lowercase()
        if (mime != "text/html" && mime != "application/xhtml+xml") {
            return false
        }
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext in BINARY_EXTENSIONS) return true
        val suggested = suggestedMime?.substringBefore(';')?.trim()
            ?.lowercase()
        if (!suggested.isNullOrBlank() && suggested != "text/html" &&
            suggested != "*/*"
        ) {
            return true
        }
        val path = finalUrl.substringBefore('?').lowercase()
        return listOf("/login", "/signin", "/sign-in", "/auth/")
            .any { path.contains(it) } && ext != "html" && ext != "htm"
    }
}
