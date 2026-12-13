package com.diga.gecko.core

import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONObject

/**
 * 网页翻译的纯逻辑（不碰 Android，可 JVM 单测）。
 *
 * v0.3.1 双通道（实测定位的 v0.3.0 故障）：
 * 旧版把多段文本用 [SEPARATOR] 拼成一次 gtx 请求，但 gtx 会把分隔符
 * 吃掉合并译文（实测 "Hello\n@@@\nGood morning" 译成一整句），
 * 切分必然失败，随后回退逐条发几百个请求，被限流/超时后整体失败。
 * 新主通道用 clients5 接口的多个 q 参数一次请求多段、逐段返回，
 * 不依赖分隔符；备用通道 gtx 逐条，再不行 MyMemory 逐条兜底。
 */
object TranslateLogic {

    /** 批量翻译分隔符：选一个正文里几乎不会出现、翻译后也原样保留的标记。 */
    const val SEPARATOR = "\n@@@\n"

    /**
     * 按字符数（含分隔符）和条数把下标分批，顺序保持不变。
     *
     * 一批的字符数 = 各段长度之和 + 分隔符长度 ×（条数 − 1），即 [joinBatch]
     * 拼出来的实际长度。单条文本本身就超过 [maxChars] 时自成一批
     * （不会被丢弃，也不会和别人拼批）。
     */
    fun chunkIndices(
        texts: List<String>,
        maxChars: Int = 1200,
        maxItems: Int = 40,
    ): List<List<Int>> {
        require(maxChars > 0) { "maxChars must be positive" }
        require(maxItems > 0) { "maxItems must be positive" }
        if (texts.isEmpty()) return emptyList()

        val batches = ArrayList<List<Int>>()
        var current = ArrayList<Int>()
        var currentChars = 0
        for (i in texts.indices) {
            val len = texts[i].length
            val added = if (current.isEmpty()) len else SEPARATOR.length + len
            if (current.isNotEmpty() &&
                (current.size >= maxItems || currentChars + added > maxChars)
            ) {
                batches.add(current)
                current = ArrayList()
                currentChars = 0
            }
            currentChars += if (current.isEmpty()) len else SEPARATOR.length + len
            current.add(i)
        }
        if (current.isNotEmpty()) batches.add(current)
        return batches
    }

    /** 用 [SEPARATOR] 把一批文本拼成一次请求的 q 参数。 */
    fun joinBatch(texts: List<String>, indices: List<Int>): String =
        indices.joinToString(SEPARATOR) { texts[it] }

    /**
     * 按 [SEPARATOR] 切分批量译文。
     * 切出的段数与 [expected] 对不上时返回 null（调用方回退逐条翻译）。
     * 每段做 trim：翻译接口常在分隔符两侧增删空白，不影响正文含义。
     */
    fun splitBatch(translated: String, expected: Int): List<String>? {
        if (expected <= 0) return if (translated.isEmpty()) emptyList() else null
        val parts = translated.split(SEPARATOR)
        if (parts.size != expected) return null
        return parts.map { it.trim() }
    }

    /** 构造 Google gtx 免费翻译接口 URL（sl=auto 自动识别源语言）。 */
    fun buildGtxUrl(text: String, targetLang: String = "zh-CN"): String {
        val tl = URLEncoder.encode(targetLang, "UTF-8")
        val q = URLEncoder.encode(text, "UTF-8")
        return "https://translate.googleapis.com/translate_a/single" +
            "?client=gtx&sl=auto&tl=$tl&dt=t&q=$q"
    }

    /**
     * 解析 gtx 返回的嵌套数组 `[[["译文","原文",...],...],...]`，
     * 拼接所有译文段后返回。
     *
     * 格式不对（非 JSON、结构不符）时返回空串，不抛异常；
     * 调用方拿到空串应视为翻译失败、保留原文。
     */
    fun parseGtxResponse(json: String): String {
        return try {
            val root = JSONArray(json)
            val segments = root.optJSONArray(0) ?: return ""
            val sb = StringBuilder()
            for (i in 0 until segments.length()) {
                val segment = segments.optJSONArray(i) ?: continue
                // 段的第 0 项是译文，可能是 null（该段无译文）。
                if (segment.isNull(0)) continue
                sb.append(segment.optString(0))
            }
            sb.toString()
        } catch (e: Exception) {
            ""
        }
    }

    // ------------------------------------------------------------ v0.3.1 双通道

    /** 文本是否值得翻译：含字母且不是以中文为主（纯数字/符号/中文跳过，省请求）。 */
    fun isTranslatable(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.length < 2) return false
        var letters = 0
        var cjk = 0
        for (ch in trimmed) {
            when {
                ch in '\u4e00'..'\u9fff' -> cjk++
                ch.isLetter() -> letters++
            }
        }
        if (letters == 0) return false
        // 中文占绝大多数视为已是中文，不用翻
        return cjk * 2 < letters + cjk
    }

    /**
     * 把超长文本按句读切成不超过 [maxChars] 的片（选中整段长文时用），
     * 拼接所有片可还原原文（分隔标点保留在片尾）。
     */
    fun splitLongText(text: String, maxChars: Int = 600): List<String> {
        require(maxChars > 0)
        if (text.length <= maxChars) return listOf(text)
        val pieces = mutableListOf<String>()
        var rest = text
        while (rest.length > maxChars) {
            val window = rest.substring(0, maxChars)
            var cut = -1
            for (mark in listOf('。', '！', '？', '.', '!', '?', '\n', '；', ';', '，', ',')) {
                val idx = window.lastIndexOf(mark)
                if (idx > maxChars / 3 && idx + 1 > cut) cut = idx + 1
            }
            if (cut <= 0) cut = maxChars
            pieces += rest.substring(0, cut)
            rest = rest.substring(cut)
        }
        if (rest.isNotEmpty()) pieces += rest
        return pieces
    }

    /**
     * 主通道 clients5 接口 URL：多个 q 参数一次请求多段，
     * 返回 `[[译文,源语言],...]` 与 q 一一对应，不依赖分隔符。
     */
    fun buildClients5Url(texts: List<String>, targetLang: String = "zh-CN"): String {
        val tl = URLEncoder.encode(targetLang, "UTF-8")
        val sb = StringBuilder(
            "https://clients5.google.com/translate_a/t" +
                "?client=dict-chrome-ex&sl=auto&tl=$tl",
        )
        for (text in texts) {
            sb.append("&q=").append(URLEncoder.encode(text, "UTF-8"))
        }
        return sb.toString()
    }

    /**
     * 解析 clients5 返回。正常形态 `[[译文,lang],...]`；
     * 段数与 [expected] 对不上或格式不对返回 null（调用方切备用通道）。
     */
    fun parseClients5Response(json: String, expected: Int): List<String>? {
        return try {
            val root = JSONArray(json)
            if (root.length() != expected) return null
            val result = ArrayList<String>(expected)
            for (i in 0 until root.length()) {
                val item = root.optJSONArray(i) ?: return null
                if (item.isNull(0)) return null
                result += item.optString(0)
            }
            result
        } catch (e: Exception) {
            null
        }
    }

    /** 备用通道 MyMemory URL（免费额度按 IP 计，源语言固定英文）。 */
    fun buildMyMemoryUrl(text: String): String {
        val q = URLEncoder.encode(text, "UTF-8")
        return "https://api.mymemory.translated.net/get?q=$q&langpair=en%7Czh-CN"
    }

    /**
     * 解析 MyMemory 返回。额度用完时它仍返回 200 且 translatedText 是
     * "MYMEMORY WARNING: ..." 警告文案，必须识别为失败并给出原因，
     * 不能把警告当译文填回页面。
     */
    fun parseMyMemoryResponse(json: String): Result<String> {
        return try {
            val root = org.json.JSONObject(json)
            val status = root.optInt("responseStatus", 0)
            val data = root.optJSONObject("responseData")
            val translated = data?.optString("translatedText").orEmpty()
            when {
                translated.startsWith("MYMEMORY WARNING", ignoreCase = true) ->
                    Result.failure(IllegalStateException("免费额度已用完"))
                status !in 200..299 ->
                    Result.failure(IllegalStateException("服务返回 $status"))
                translated.isBlank() ->
                    Result.failure(IllegalStateException("译文为空"))
                else -> Result.success(translated)
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException("响应解析失败"))
        }
    }


    // ------------------------------------------------------------ v0.3.2

    /** 翻译请求 UA：gtx 对自定义 UA 返回 429，改 Chrome UA（实测 200）。 */
    const val CHROME_UA =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    /** 失败原因带异常类型，不再只有「请求失败」。 */
    fun describeError(e: Throwable): String {
        val type = e.javaClass.simpleName.ifBlank { "Error" }
        val message = e.message?.takeIf { it.isNotBlank() }
        return if (message != null) "$type：$message" else type
    }

    /**
     * 部分成功合并：[translated] 中 null 的段保留原文。
     * 返回 合并结果 to 未完成段数。
     */
    fun mergePartial(
        originals: List<String>,
        translated: List<String?>,
    ): Pair<List<String>, Int> {
        var missing = 0
        val merged = originals.mapIndexed { index, original ->
            val value = translated.getOrNull(index)
            if (value.isNullOrBlank()) {
                missing++
                original
            } else {
                value
            }
        }
        return merged to missing
    }

    /** 把通道失败原因拼成一句给用户看的话（不含页面原文）。 */
    fun describeFailure(reasons: List<String>): String =
        if (reasons.isEmpty()) "翻译服务不可用"
        else reasons.joinToString("；")

    // ------------------------------------------------------------ v0.3.3 稳定性

    /** 翻译通道（顺序即默认优先级，均为内置免费通道；v0.3.6 起无自定义接口）。 */
    enum class Channel { CLIENTS5, GTX, MYMEMORY }

    /**
     * 失败批次指数退避：重试前等待毫秒数。
     * attempt=0 是第一次重试前等待，之后翻倍封顶，避免限流时连锤接口。
     */
    fun backoffDelayMs(attempt: Int, baseMs: Long = 500, maxMs: Long = 4000): Long {
        if (attempt < 0) return baseMs
        var delay = baseMs
        repeat(attempt) { delay = minOf(delay * 2, maxMs) }
        return minOf(delay, maxMs)
    }

    /** 错误信息是否像限流/额度问题（这类错误应让通道冷却、优先换通道）。 */
    fun isRateLimitError(message: String?): Boolean {
        if (message.isNullOrBlank()) return false
        val lower = message.lowercase()
        return lower.contains("429") ||
            lower.contains("免费额度") ||
            lower.contains("quota") ||
            lower.contains("rate limit") ||
            lower.contains("too many")
    }

    /**
     * 通道冷却表：某通道被限流后一段时间内排到最后，
     * 先用其他通道，冷却结束自动恢复原优先级。纯逻辑，时间由调用方传入。
     */
    class ChannelCooldown(private val cooldownMs: Long = 90_000) {
        private val cooledUntil = mutableMapOf<Channel, Long>()

        fun markRateLimited(channel: Channel, nowMs: Long) {
            cooledUntil[channel] = nowMs + cooldownMs
        }

        fun isCooling(channel: Channel, nowMs: Long): Boolean =
            (cooledUntil[channel] ?: 0L) > nowMs

        /** 未冷却的通道在前（保持原相对顺序），冷却中的排最后。 */
        fun order(channels: List<Channel>, nowMs: Long): List<Channel> {
            val (ready, cooling) = channels.partition { !isCooling(it, nowMs) }
            return ready + cooling
        }
    }

    /**
     * 整页翻译顺序：先翻当前可见区域内的段落，再翻下方、最后上方，
     * 配合分批渐进填回，用户先看到眼前文字变中文。
     * [tops] 为每段相对视口顶部的距离（px），[viewportHeight] 视口高。
     */
    fun visibleFirstOrder(tops: List<Double>, viewportHeight: Double): List<Int> {
        if (tops.isEmpty()) return emptyList()
        val height = if (viewportHeight > 0) viewportHeight else 800.0
        fun rank(top: Double): Int = when {
            top in 0.0..height -> 0
            top > height -> 1
            else -> 2
        }
        return tops.indices.sortedWith(
            compareBy<Int> { rank(tops[it]) }.thenBy { tops[it] },
        )
    }

    /** 译文缓存上限条数（持久化落盘，重启后同段不重复请求）。 */
    const val CACHE_MAX_ENTRIES = 600

    /**
     * 往缓存里放一条并按插入顺序淘汰最旧的（LinkedHashMap 顺序）。
     * 返回淘汰后的新表（不改入参，方便单测）。
     */
    fun cachePut(
        cache: Map<String, String>,
        key: String,
        value: String,
        maxEntries: Int = CACHE_MAX_ENTRIES,
    ): Map<String, String> {
        val next = LinkedHashMap(cache)
        next.remove(key)
        next[key] = value
        while (next.size > maxEntries) {
            next.remove(next.keys.first())
        }
        return next
    }

    /** 缓存序列化为 JSON 对象字符串（原文->译文）。 */
    fun encodeCache(cache: Map<String, String>): String {
        val obj = JSONObject()
        cache.forEach { (key, value) -> obj.put(key, value) }
        return obj.toString()
    }

    /** 反序列化缓存；格式不对返回空表，超限只保留最后 [maxEntries] 条。 */
    fun decodeCache(
        json: String,
        maxEntries: Int = CACHE_MAX_ENTRIES,
    ): Map<String, String> {
        return try {
            val obj = JSONObject(json)
            var result: Map<String, String> = emptyMap()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = obj.optString(key)
                if (key.isNotBlank() && value.isNotBlank()) {
                    result = cachePut(result, key, value, maxEntries)
                }
            }
            result
        } catch (e: Exception) {
            emptyMap()
        }
    }
}
