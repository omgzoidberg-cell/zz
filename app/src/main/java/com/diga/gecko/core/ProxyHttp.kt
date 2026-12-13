package com.diga.gecko.core

import java.io.BufferedInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.IDN
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.util.zip.GZIPInputStream
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLParameters
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * 下载 / 订阅拉取共用的 HTTP 客户端，核心要求是 fail-closed 与远程 DNS：
 *
 * - 代理开启时必须经本机 SOCKS5（sing-box mixed 入站）出去，目标主机名以
 *   未解析形式交给 SOCKS5，由内核按其 DNS 策略解析（远程 DNS），本机不做
 *   目标域名解析，避免 DNS 泄露与被污染解析。连接失败直接抛错，
 *   绝不回退直连。
 * - 代理开启但内核未就绪（未 STARTED 或端口无效）时 [ProxyRoute.Blocked]，
 *   调用方必须报错取消，不发任何请求。
 * - 代理关闭时才直连。
 *
 * 为什么不用 HttpURLConnection / Socket(Proxy)：Android 的 java.net SOCKS
 * 实现在连接时会先在本机解析目标域名，被污染/被墙域名（googleapis 等）
 * 本机解析直接失败——这正是 v0.3.1 真机翻译三通道连接层全失败、而网页
 * （Chromium ProxyController 把域名交给内核）能打开的根因。
 * v0.3.2 改为手工 SOCKS5 握手：连 127.0.0.1 内核端口后以 ATYP=域名
 * 发目标主机名，由 sing-box 远程解析，本机不解析目标域名。
 * 手写 HTTP/1.1，只实现 GET/POST、重定向、chunked / Content-Length / gzip。
 */
sealed class ProxyRoute {
    object Direct : ProxyRoute()

    /** 本机 mixed 入站（v0.2.17 起带账密认证，防本机其他 App 蹭代理）。 */
    data class Socks(
        val port: Int,
        val username: String? = null,
        val password: String? = null,
    ) : ProxyRoute()

    data class Blocked(val reason: String) : ProxyRoute()
}

object ProxyHttp {

    /** 按代理开关与内核状态决定路由。代理开但内核没就绪 = Blocked（fail-closed）。 */
    fun decideRoute(
        proxyEnabled: Boolean,
        status: ConnectionStatus,
        listenPort: Int,
    ): ProxyRoute = when {
        !proxyEnabled -> ProxyRoute.Direct
        status == ConnectionStatus.STARTED && listenPort in 1..65535 ->
            ProxyRoute.Socks(listenPort)
        else -> ProxyRoute.Blocked("代理已开启但未就绪，已取消（不会直连）")
    }

    class Response internal constructor(
        val status: Int,
        val headers: Map<String, List<String>>,
        val body: InputStream,
        val finalUrl: String,
        private val socket: Socket,
    ) {
        val contentLength: Long =
            headers["content-length"]?.firstOrNull()?.toLongOrNull() ?: -1
        val contentType: String? = headers["content-type"]?.firstOrNull()
        val contentDisposition: String? = headers["content-disposition"]?.firstOrNull()

        fun close() {
            runCatching { body.close() }
            runCatching { socket.close() }
        }
    }

    /**
     * 发 GET 并跟随重定向（最多 10 跳，每跳同一路由）。
     * [route] 为 Blocked 时直接抛 [IllegalStateException]，不发请求。
     * [onSocket] 在每跳建连后回调当前 socket，调用方取消时关掉它即可中断。
     */
    /** GET 快捷入口（下载/订阅），等价 openRequest(method="GET")。 */
    fun openGet(
        url: String,
        route: ProxyRoute,
        userAgent: String? = null,
        cookie: String? = null,
        referer: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
        connectTimeoutMs: Int = 15_000,
        readTimeoutMs: Int = 30_000,
        onSocket: (Socket?) -> Unit = {},
    ): Response = openRequest(
        url = url, route = route, method = "GET", userAgent = userAgent,
        extraHeaders = extraHeaders,
        cookie = cookie, referer = referer,
        connectTimeoutMs = connectTimeoutMs, readTimeoutMs = readTimeoutMs,
        onSocket = onSocket,
    )

    fun openRequest(
        url: String,
        route: ProxyRoute,
        method: String = "GET",
        body: String? = null,
        contentType: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
        userAgent: String? = null,
        cookie: String? = null,
        referer: String? = null,
        connectTimeoutMs: Int = 15_000,
        readTimeoutMs: Int = 30_000,
        onSocket: (Socket?) -> Unit = {},
    ): Response {
        if (route is ProxyRoute.Blocked) throw IllegalStateException(route.reason)
        var current = url
        var currentCookie = cookie
        repeat(11) { hop ->
            val uri = URI(current)
            val scheme = uri.scheme?.lowercase()
            require(scheme == "http" || scheme == "https") { "不支持的链接类型：$scheme" }
            val rawHost = uri.host?.trim('[', ']')
                ?: throw IOException("链接缺少主机名")
            val host = if (isIpLiteral(rawHost)) rawHost else IDN.toASCII(rawHost)
            val port = if (uri.port > 0) uri.port else if (scheme == "https") 443 else 80
            val path = buildString {
                append(uri.rawPath?.takeIf { it.isNotEmpty() } ?: "/")
                uri.rawQuery?.let { append('?').append(it) }
            }

            val socket = Socket()
            onSocket(socket)
            try {
                connectSocket(socket, route, host, port, connectTimeoutMs)
                socket.soTimeout = readTimeoutMs
                val transport: Socket = if (scheme == "https") {
                    wrapTls(socket, host, port)
                } else {
                    socket
                }
                if (transport !== socket) onSocket(transport)

                val hostHeader = if (host.contains(':')) "[$host]" else host
                val request = buildString {
                    append(method.uppercase()).append(' ').append(path).append(" HTTP/1.1\r\n")
                    append("Host: ").append(hostHeader)
                    if ((scheme == "https" && port != 443) ||
                        (scheme == "http" && port != 80)
                    ) append(':').append(port)
                    append("\r\n")
                    if (!userAgent.isNullOrBlank()) {
                        append("User-Agent: ").append(sanitizeHeader(userAgent)).append("\r\n")
                    }
                    append("Accept: */*\r\n")
                    // Range 续传必须 identity：gzip 字节偏移与文件偏移对不上
                    append(
                        if (extraHeaders.keys.any {
                                it.equals("Range", true)
                            }
                        ) {
                            "Accept-Encoding: identity\r\n"
                        } else {
                            "Accept-Encoding: gzip\r\n"
                        },
                    )
                    val cookie = currentCookie
                    if (!cookie.isNullOrBlank()) {
                        append("Cookie: ").append(sanitizeHeader(cookie)).append("\r\n")
                    }
                    if (!referer.isNullOrBlank()) {
                        append("Referer: ").append(sanitizeHeader(referer)).append("\r\n")
                    }
                    extraHeaders.forEach { (name, value) ->
                        append(sanitizeHeader(name)).append(": ")
                            .append(sanitizeHeader(value)).append("\r\n")
                    }
                    val bodyBytes = body?.toByteArray(Charsets.UTF_8)
                    if (bodyBytes != null) {
                        if (!contentType.isNullOrBlank()) {
                            append("Content-Type: ").append(sanitizeHeader(contentType))
                                .append("\r\n")
                        }
                        append("Content-Length: ").append(bodyBytes.size).append("\r\n")
                    }
                    append("Connection: close\r\n\r\n")
                }
                transport.getOutputStream().apply {
                    write(request.toByteArray(Charsets.UTF_8))
                    body?.let { write(it.toByteArray(Charsets.UTF_8)) }
                    flush()
                }

                val input = BufferedInputStream(transport.getInputStream())
                val statusLine = readLine(input)
                    ?: throw IOException("服务器无响应")
                val status = statusLine.split(' ').getOrNull(1)?.toIntOrNull()
                    ?: throw IOException("响应格式异常")
                val headers = readHeaders(input)

                if (status in REDIRECT_STATUSES && method.equals("GET", true)) {
                    val location = headers["location"]?.firstOrNull()
                    runCatching { transport.close() }
                    onSocket(null)
                    if (location.isNullOrBlank()) throw IOException("重定向缺少地址")
                    if (hop == 10) throw IOException("重定向次数过多")
                    val next = uri.resolve(location).toString()
                    // 跨主机重定向不带 Cookie，避免把登录态发给第三方
                    val nextHost = runCatching { URI(next).host }.getOrNull()
                    if (nextHost != null && !nextHost.equals(rawHost, ignoreCase = true)) {
                        currentCookie = null
                    }
                    current = next
                    return@repeat
                }
                if (status !in 200..299) {
                    runCatching { transport.close() }
                    onSocket(null)
                    throw IOException("服务器返回 HTTP $status")
                }
                val body = wrapBody(input, headers)
                return Response(status, headers, body, current, transport)
            } catch (e: Exception) {
                runCatching { socket.close() }
                onSocket(null)
                throw e
            }
        }
        throw IOException("重定向次数过多")
    }

    /** 拉取文本（订阅用），限制最大字节数防异常大响应。 */
    fun getText(
        url: String,
        route: ProxyRoute,
        userAgent: String? = null,
        maxBytes: Int = 2 * 1024 * 1024,
    ): String {
        val response = openGet(url, route, userAgent = userAgent)
        try {
            val buffer = ByteArray(8192)
            val out = java.io.ByteArrayOutputStream()
            while (true) {
                val read = response.body.read(buffer)
                if (read < 0) break
                out.write(buffer, 0, read)
                if (out.size() > maxBytes) throw IOException("订阅内容过大")
            }
            val charset = response.contentType
                ?.substringAfter("charset=", "")
                ?.substringBefore(';')?.trim()
                ?.takeIf { it.isNotBlank() } ?: "UTF-8"
            return String(out.toByteArray(), runCatching { charset(charset) }
                .getOrDefault(Charsets.UTF_8))
        } finally {
            response.close()
        }
    }

    /**
     * 发任意方法请求并返回响应文本（翻译/图标用）。路由规则同 GET：
     * 代理开走 SOCKS、未就绪抛错不直连。非 2xx 抛 IOException（不回显请求内容）。
     */
    fun requestText(
        url: String,
        route: ProxyRoute,
        method: String = "GET",
        body: String? = null,
        contentType: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
        userAgent: String? = null,
        maxBytes: Int = 2 * 1024 * 1024,
    ): String {
        val response = openRequest(
            url = url, route = route, method = method, body = body,
            contentType = contentType, extraHeaders = extraHeaders,
            userAgent = userAgent,
        )
        try {
            val buffer = ByteArray(8192)
            val out = java.io.ByteArrayOutputStream()
            while (true) {
                val read = response.body.read(buffer)
                if (read < 0) break
                out.write(buffer, 0, read)
                if (out.size() > maxBytes) throw IOException("响应内容过大")
            }
            val charset = response.contentType
                ?.substringAfter("charset=", "")
                ?.substringBefore(';')?.trim()
                ?.takeIf { it.isNotBlank() } ?: "UTF-8"
            return String(out.toByteArray(), runCatching { charset(charset) }
                .getOrDefault(Charsets.UTF_8))
        } finally {
            response.close()
        }
    }

    private val REDIRECT_STATUSES = setOf(301, 302, 303, 307, 308)


    /**
     * 建连：直连走系统解析；SOCKS 走手工握手，目标以域名形式（ATYP=3）
     * 交给 sing-box 远程解析，本机绝不解析目标域名（防污染/泄露）。
     */
    private fun connectSocket(
        socket: Socket,
        route: ProxyRoute,
        host: String,
        port: Int,
        timeoutMs: Int,
    ) {
        when (route) {
            is ProxyRoute.Direct ->
                socket.connect(InetSocketAddress.createUnresolved(host, port), timeoutMs)
            is ProxyRoute.Socks -> {
                socket.connect(
                    InetSocketAddress("127.0.0.1", route.port), timeoutMs,
                )
                socket.soTimeout = timeoutMs
                socks5Handshake(
                    socket, host, port, route.username, route.password,
                )
            }
            is ProxyRoute.Blocked -> throw IllegalStateException(route.reason)
        }
    }

    /**
     * SOCKS5 握手 + CONNECT（域名地址类型）。带账密时用
     * 用户名/密码认证（RFC 1929，v0.2.17 本机端口加锁）；
     * 无账密时 NO AUTH（兼容旧调用）。失败抛带原因的 IOException。
     */
    private fun socks5Handshake(
        socket: Socket,
        host: String,
        port: Int,
        username: String? = null,
        password: String? = null,
    ) {
        val out = socket.getOutputStream()
        val input = socket.getInputStream()
        val withAuth = !username.isNullOrBlank() && !password.isNullOrBlank()
        // 握手：VER=5, 方法数, NO AUTH(0x00) / USER-PASS(0x02)
        out.write(
            if (withAuth) byteArrayOf(0x05, 0x02, 0x00, 0x02)
            else byteArrayOf(0x05, 0x01, 0x00),
        )
        out.flush()
        val greeting = readExact(input, 2, "SOCKS5 握手")
        if (greeting[0] != 0x05.toByte()) {
            throw IOException("SOCKS5 握手被拒绝（method=${greeting[1].toInt() and 0xFF}）")
        }
        when (greeting[1].toInt() and 0xFF) {
            0x00 -> Unit // NO AUTH
            0x02 -> {
                check(withAuth) { "SOCKS5 要求账密但未提供" }
                out.write(socksAuthRequest(username!!, password!!))
                out.flush()
                val authResp = readExact(input, 2, "SOCKS5 认证")
                if (authResp[1] != 0x00.toByte()) {
                    throw IOException("SOCKS5 本机代理认证失败")
                }
            }
            else -> throw IOException(
                "SOCKS5 握手被拒绝（method=${greeting[1].toInt() and 0xFF}）",
            )
        }
        out.write(socksConnectRequest(host, port))
        out.flush()
        val head = readExact(input, 4, "SOCKS5 连接")
        if (head[0] != 0x05.toByte()) throw IOException("SOCKS5 响应异常")
        val rep = head[1].toInt() and 0xFF
        if (rep != 0) {
            throw IOException("SOCKS5 连接失败（rep=$rep，节点或目标不可达）")
        }
        // 读掉绑定地址：ATYP 决定长度
        when (val atyp = head[3].toInt() and 0xFF) {
            0x01 -> readExact(input, 4 + 2, "SOCKS5 连接")
            0x03 -> {
                val len = readExact(input, 1, "SOCKS5 连接")[0].toInt() and 0xFF
                readExact(input, len + 2, "SOCKS5 连接")
            }
            0x04 -> readExact(input, 16 + 2, "SOCKS5 连接")
            else -> throw IOException("SOCKS5 响应地址类型异常（atyp=$atyp）")
        }
    }


    /** SOCKS5 CONNECT 请求字节：ATYP=3 域名形式，目标由内核远程解析。 */
    fun socksConnectRequest(host: String, port: Int): ByteArray {
        val hostBytes = host.toByteArray(Charsets.UTF_8)
        require(hostBytes.size in 1..255) { "主机名过长" }
        val request = ByteArray(7 + hostBytes.size)
        request[0] = 0x05 // VER
        request[1] = 0x01 // CONNECT
        request[2] = 0x00 // RSV
        request[3] = 0x03 // ATYP=域名
        request[4] = hostBytes.size.toByte()
        hostBytes.copyInto(request, 5)
        request[5 + hostBytes.size] = (port ushr 8).toByte()
        request[6 + hostBytes.size] = port.toByte()
        return request
    }

    /** SOCKS5 用户名/密码认证请求字节（RFC 1929）。 */
    fun socksAuthRequest(username: String, password: String): ByteArray {
        val user = username.toByteArray(Charsets.UTF_8)
        val pass = password.toByteArray(Charsets.UTF_8)
        require(user.size in 1..255 && pass.size in 1..255) {
            "本机代理账密长度异常"
        }
        val request = ByteArray(3 + user.size + pass.size)
        request[0] = 0x01 // 认证子协商版本
        request[1] = user.size.toByte()
        user.copyInto(request, 2)
        request[2 + user.size] = pass.size.toByte()
        pass.copyInto(request, 3 + user.size)
        return request
    }

    private fun readExact(input: InputStream, count: Int, what: String): ByteArray {
        val buffer = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read = input.read(buffer, offset, count - offset)
            if (read < 0) throw IOException("$what：连接被关闭")
            offset += read
        }
        return buffer
    }

    /** 拉取二进制（网站图标用），限制最大字节数。返回 字节 to Content-Type。 */
    fun getBytes(
        url: String,
        route: ProxyRoute,
        userAgent: String? = null,
        maxBytes: Int = 512 * 1024,
        connectTimeoutMs: Int = 8_000,
        readTimeoutMs: Int = 10_000,
    ): Pair<ByteArray, String?> {
        val response = openRequest(
            url = url, route = route, method = "GET", userAgent = userAgent,
            connectTimeoutMs = connectTimeoutMs, readTimeoutMs = readTimeoutMs,
        )
        try {
            val buffer = ByteArray(8192)
            val out = java.io.ByteArrayOutputStream()
            while (true) {
                val read = response.body.read(buffer)
                if (read < 0) break
                out.write(buffer, 0, read)
                if (out.size() > maxBytes) throw IOException("响应内容过大")
            }
            return out.toByteArray() to response.contentType
        } finally {
            response.close()
        }
    }

    private fun wrapTls(socket: Socket, host: String, port: Int): Socket {
        val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
        val ssl = factory.createSocket(socket, host, port, true) as SSLSocket
        val params: SSLParameters = ssl.sslParameters
        // 主机名校验（证书与域名不符直接失败）
        params.endpointIdentificationAlgorithm = "HTTPS"
        if (isIpLiteral(host)) {
            // IP 字面量不发 SNI（发了反而可能被服务器拒绝）
            params.serverNames = emptyList()
        } else {
            params.serverNames = listOf(SNIHostName(host))
        }
        ssl.sslParameters = params
        // 只说 HTTP/1.1，避免服务器按 ALPN 切到 h2 后手写解析失效（API 29+，反射兼容旧版）
        runCatching {
            val method = SSLParameters::class.java.getMethod(
                "setApplicationProtocols", Array<String>::class.java,
            )
            val p2 = ssl.sslParameters
            method.invoke(p2, arrayOf("http/1.1"))
            ssl.sslParameters = p2
        }
        ssl.startHandshake()
        return ssl
    }

    private fun isIpLiteral(host: String): Boolean =
        host.contains(':') || host.all { it.isDigit() || it == '.' }

    private fun sanitizeHeader(value: String): String =
        value.replace("\r", "").replace("\n", "")

    private fun readLine(input: InputStream): String? {
        val bytes = java.io.ByteArrayOutputStream()
        var prev = -1
        while (true) {
            val b = input.read()
            if (b < 0) return if (bytes.size() == 0) null
            else String(bytes.toByteArray(), Charsets.ISO_8859_1)
            if (prev == '\r'.code && b == '\n'.code) {
                val arr = bytes.toByteArray()
                return String(arr, 0, arr.size - 1, Charsets.ISO_8859_1)
            }
            bytes.write(b)
            prev = b
            if (bytes.size() > 64 * 1024) throw IOException("响应头过大")
        }
    }

    private fun readHeaders(input: InputStream): Map<String, List<String>> {
        val headers = mutableMapOf<String, MutableList<String>>()
        while (true) {
            val line = readLine(input) ?: break
            if (line.isEmpty()) break
            val idx = line.indexOf(':')
            if (idx <= 0) continue
            val name = line.substring(0, idx).trim().lowercase()
            val value = line.substring(idx + 1).trim()
            headers.getOrPut(name) { mutableListOf() } += value
        }
        return headers
    }

    private fun wrapBody(input: InputStream, headers: Map<String, List<String>>): InputStream {
        var body: InputStream = when {
            headers["transfer-encoding"]?.any { it.contains("chunked", true) } == true ->
                ChunkedInputStream(input)
            else -> {
                val length = headers["content-length"]?.firstOrNull()?.toLongOrNull()
                if (length != null && length >= 0) LimitedInputStream(input, length) else input
            }
        }
        if (headers["content-encoding"]?.any { it.contains("gzip", true) } == true) {
            body = GZIPInputStream(body)
        }
        return body
    }

    private class LimitedInputStream(
        input: InputStream,
        private var remaining: Long,
    ) : FilterInputStream(input) {
        override fun read(): Int {
            if (remaining <= 0) return -1
            val b = super.read()
            if (b < 0) {
                // v0.2.17：Content-Length 未读满就断流 = 截断，
                // 抛错不让调用方把半截内容当完整
                throw IOException("连接中断，内容不完整（还差 $remaining 字节）")
            }
            remaining--
            return b
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (remaining <= 0) return -1
            val toRead = minOf(length.toLong(), remaining).toInt()
            val read = super.read(buffer, offset, toRead)
            if (read < 0) {
                throw IOException("连接中断，内容不完整（还差 $remaining 字节）")
            }
            if (read > 0) remaining -= read
            return read
        }
    }

    private class ChunkedInputStream(input: InputStream) : FilterInputStream(input) {
        private var chunkRemaining = 0L
        private var finished = false

        private fun nextChunk(): Boolean {
            if (finished) return false
            // 跳过上一块末尾的 CRLF（第一块前没有，用标记区分）
            if (started) {
                readLineRaw()
            }
            started = true
            val sizeLine = readLineRaw()
                ?: throw IOException("连接中断，内容不完整（chunked 未结束）")
            val size = sizeLine.substringBefore(';').trim().toLongOrNull(16)
                ?: throw IOException("chunked 格式异常")
            if (size == 0L) {
                // 读掉 trailer 直到空行
                while (true) {
                    val line = readLineRaw()
                    if (line.isNullOrEmpty()) break
                }
                finished = true
                return false
            }
            chunkRemaining = size
            return true
        }

        private var started = false

        private fun readLineRaw(): String? {
            val bytes = java.io.ByteArrayOutputStream()
            var prev = -1
            while (true) {
                val b = `in`.read()
                if (b < 0) return if (bytes.size() == 0) null
                else String(bytes.toByteArray(), Charsets.ISO_8859_1)
                if (prev == '\r'.code && b == '\n'.code) {
                    val arr = bytes.toByteArray()
                    return String(arr, 0, arr.size - 1, Charsets.ISO_8859_1)
                }
                bytes.write(b)
                prev = b
            }
        }

        override fun read(): Int {
            if (chunkRemaining == 0L && !nextChunk()) return -1
            val b = `in`.read()
            if (b < 0) {
                throw IOException("连接中断，内容不完整（chunked 未读满）")
            }
            chunkRemaining--
            return b
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (chunkRemaining == 0L && !nextChunk()) return -1
            val toRead = minOf(length.toLong(), chunkRemaining).toInt()
            val read = `in`.read(buffer, offset, toRead)
            if (read < 0) {
                throw IOException("连接中断，内容不完整（chunked 未读满）")
            }
            if (read > 0) chunkRemaining -= read
            return read
        }
    }
}
