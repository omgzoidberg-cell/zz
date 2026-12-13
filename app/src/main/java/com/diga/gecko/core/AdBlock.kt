package com.diga.gecko.core

/**
 * 广告/跟踪域名拦截的纯逻辑（不碰 Android，可 JVM 单测）。
 *
 * 约定：域名集合（[BUILTIN_DOMAINS]、[parseRuleText] 的返回值、调用方传入的
 * allowlist）一律是小写、无尾点的形式；[matches] 只对 host 做大小写归一，
 * 这样匹配时不用遍历全表做归一化。
 */
object AdBlock {

    /** [parseRuleText] 最多保留的条数，防止异常大的规则源把内存撑爆。 */
    const val MAX_RULES = 200_000

    /**
     * 内置常用广告/跟踪域名表。
     *
     * 只收广告/跟踪专用域名或大站的广告/跟踪子域，不收主站域名本身
     * （如不收 yandex.ru / mail.ru / vk.com / baidu.com，只收其广告子域），
     * 避免误伤正常站点。匹配是后缀匹配，收了父域就不必再收其子域，
     * 个别子域单独列出是因为父域是主站、不能整域拦。
     */
    val BUILTIN_DOMAINS: Set<String> = setOf(
        // Google 广告/统计
        "doubleclick.net",
        "googlesyndication.com",
        "google-analytics.com",
        "googletagmanager.com",
        "googletagservices.com",
        "googleadservices.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "analytics.google.com",
        "2mdn.net",
        "admob.com",
        "app-measurement.com",
        "firebase-settings.crashlytics.com",
        // 社交平台跟踪
        "connect.facebook.net",
        "analytics.twitter.com",
        "ads.twitter.com",
        "ads-twitter.com",
        "ads.linkedin.com",
        "px.ads.linkedin.com",
        "analytics.tiktok.com",
        "ads.tiktok.com",
        "business-api.tiktok.com",
        "ads.pinterest.com",
        "ct.pinterest.com",
        "ads.reddit.com",
        "events.reddit.com",
        "sc-static.net",
        "tr.snapchat.com",
        // 微软 / Yahoo / Yandex / Mail.ru（只拦广告子域，不拦主站）
        "bat.bing.com",
        "ads.microsoft.com",
        "clarity.ms",
        "an.yandex.ru",
        "mc.yandex.ru",
        "ad.mail.ru",
        "top-fwz1.mail.ru",
        // 国内广告/统计
        "cnzz.com",
        "umeng.com",
        "tanx.com",
        "alimama.com",
        "mmstat.com",
        "pos.baidu.com",
        "cpro.baidu.com",
        "hm.baidu.com",
        "eclick.baidu.com",
        "dup.baidustatic.com",
        "gdt.qq.com",
        "pingtas.qq.com",
        "beacon.qq.com",
        "ssp.sina.com.cn",
        "dc.sina.com.cn",
        "adashx4.ut.taobao.com",
        "tracking.miui.com",
        "data.mistat.xiaomi.com",
        "ad.oceanengine.com",
        "pglstatp-toutiao.com",
        "ad.toutiao.com",
        "analytics.oceanengine.com",
        "mobads.baidu.com",
        "nsclick.baidu.com",
        "als.baidu.com",
        // 统计/行为分析
        "hotjar.com",
        "mixpanel.com",
        "segment.io",
        "segment.com",
        "amplitude.com",
        "fullstory.com",
        "logrocket.com",
        "mouseflow.com",
        "crazyegg.com",
        "optimizely.com",
        "quantserve.com",
        "quantcount.com",
        "scorecardresearch.com",
        "comscore.com",
        "chartbeat.com",
        "parsely.com",
        "newrelic.com",
        "nr-data.net",
        "sentry.io",
        "bugsnag.com",
        "heap.io",
        "heapanalytics.com",
        "intercom.io",
        "drift.com",
        "crisp.chat",
        // 广告交易/投放平台
        "amazon-adsystem.com",
        "outbrain.com",
        "taboola.com",
        "criteo.com",
        "criteo.net",
        "adnxs.com",
        "rubiconproject.com",
        "pubmatic.com",
        "openx.net",
        "smartadserver.com",
        "yieldmo.com",
        "33across.com",
        "sharethrough.com",
        "teads.tv",
        "invibes.com",
        "adsrvr.org",
        "demdex.net",
        "omtrdc.net",
        "everesttech.net",
        "moatads.com",
        "adsafeprotected.com",
        "doubleverify.com",
        "integralads.com",
        "casalemedia.com",
        "indexww.com",
        "lijit.com",
        "sovrn.com",
        "gumgum.com",
        "triplelift.com",
        "spotxchange.com",
        "serving-sys.com",
        "flashtalking.com",
        "sizmek.com",
        "mediamath.com",
        "turn.com",
        "bidswitch.net",
        "contextweb.com",
        "advertising.com",
        "yieldlab.net",
        "adform.net",
        "smartclip.net",
        "plista.com",
        "ligatus.com",
        "adroll.com",
        "adrollcdn.com",
        "perfectaudience.com",
        "bluekai.com",
        "krxd.net",
        "exelator.com",
        "agkn.com",
        "rlcdn.com",
        "bidr.io",
        "districtm.io",
        "emxdgt.com",
        "eyeota.net",
        "tapad.com",
        "liveramp.com",
        "id5-sync.com",
        "adsymptotic.com",
        "mathtag.com",
        "simpli.fi",
        "adkernel.com",
        "admixer.net",
        "adpone.com",
        "adspirit.de",
        "adtech.de",
        "advangelists.com",
        "bidgear.com",
        "browsiprod.com",
        "conversantmedia.com",
        "districtm.ca",
        "dyntrk.com",
        "elasticad.net",
        "engageya.com",
        "exponential.com",
        "fluct.jp",
        "geniee.jp",
        "im-apps.net",
        "imonomy.com",
        "kiosked.com",
        "mgid.com",
        "nativo.com",
        "newsmaxfeednetwork.com",
        "onclasrv.com",
        "onetag-sys.com",
        "ops.co",
        "optad360.io",
        "pippio.com",
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "revcontent.com",
        "richaudience.com",
        "setupad.com",
        "sklik.cz",
        "smartclip.com",
        "sparteo.com",
        "stickyadstv.com",
        "strossle.com",
        "tappx.com",
        "targetspot.com",
        "theadex.com",
        "tribalfusion.com",
        "trustx.org",
        "undertone.com",
        "unrulyx.com",
        "valueimpression.com",
        "verve.com",
        "vidoomy.com",
        "weborama.com",
        "xad.com",
        "yadro.ru",
        "yieldoptimizer.com",
        "zedo.com",
        "zemanta.com",
        "zqtk.net",
    )

    private val LOCAL_NAMES = setOf(
        "localhost",
        "localhost.localdomain",
        "localdomain",
        "broadcasthost",
        "ip6-localhost",
        "ip6-loopback",
        "ip6-localnet",
        "ip6-mcastprefix",
        "ip6-allnodes",
        "ip6-allrouters",
        "ip6-allhosts",
    )

    private val LOCAL_SUFFIXES = listOf(".local", ".lan", ".internal", ".home.arpa", ".invalid")

    /**
     * 后缀匹配：host 等于集合中某个域名，或以「.域名」结尾时返回 true。
     * 大小写不敏感；host 为 null/空/IP（含 IPv6）时返回 false。
     *
     * 实现：逐级剥掉最左边的子域标签，每剥一级查一次 HashSet，
     * 复杂度只跟 host 的标签数有关，不遍历全表。
     * [domains] 须为小写形式（见类注释）。
     */
    fun matches(host: String?, domains: Set<String>): Boolean {
        val normalized = normalizeHost(host) ?: return false
        if (isIpLiteral(normalized)) return false
        var candidate = normalized
        // 只查含点的候选：避免集合里万一混入单标签（如 "net"）时误伤所有 .net。
        while (candidate.contains('.')) {
            if (candidate in domains) return true
            candidate = candidate.substringAfter('.')
        }
        return false
    }

    /**
     * 是否拦截一次请求：请求域名命中拦截表，且请求域名与页面域名
     * 都不在 allowlist（同样后缀匹配）里时返回 true。
     * allowlist 按页面域放行可实现「对某站点关闭拦截」，
     * 按请求域放行可实现「某广告域全局放行」。
     */
    fun isBlocked(
        requestHost: String?,
        pageHost: String?,
        domains: Set<String>,
        allowlist: Set<String>,
    ): Boolean {
        if (!matches(requestHost, domains)) return false
        if (allowlist.isNotEmpty()) {
            if (matches(requestHost, allowlist)) return false
            if (matches(pageHost, allowlist)) return false
        }
        return true
    }

    /**
     * 解析规则源文本，支持三种格式，可混排：
     * - hosts 格式：`0.0.0.0 ads.example.com` / `127.0.0.1 ads.example.com`
     * - Adblock 格式：`||ads.example.com^` / `||ads.example.com^$third-party`
     * - 纯域名行：`ads.example.com`（可带 `*.` 前缀）
     *
     * 忽略 `#` / `!` 注释、空行、Adblock 元素隐藏规则（`##`）与例外规则（`@@`）、
     * localhost 等本地名。域名转小写、去尾点，只保留合法域名
     * （字母/数字/连字符/点，至少含一个点，TLD 不能是纯数字）。
     * 最多保留 [MAX_RULES] 条，超出部分直接丢弃。
     */
    fun parseRuleText(text: String): Set<String> {
        val result = LinkedHashSet<String>()
        for (rawLine in text.lineSequence()) {
            if (result.size >= MAX_RULES) break
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            // 注释与 Adblock 头/元素隐藏/例外规则一律跳过。
            if (line.startsWith("#") || line.startsWith("!") || line.startsWith("[")) continue
            if (line.startsWith("@@")) continue
            if (line.contains("##") || line.contains("#@#") || line.contains("#?#")) continue

            when {
                line.startsWith("||") -> {
                    // ||domain^ / ||domain^$options / ||domain$options
                    val rest = line.substring(2)
                    val domain = rest.takeWhile { it != '^' && it != '$' && it != '/' && it != ':' }
                    // 带通配符的规则无法用后缀匹配表达，跳过。
                    if (!domain.contains('*')) addIfValid(result, domain)
                }
                else -> {
                    // hosts 格式或纯域名行：按空白切分，# 之后是行内注释。
                    val tokens = ArrayList<String>()
                    for (token in line.split(Regex("\\s+"))) {
                        if (token.startsWith("#")) break
                        tokens.add(token)
                    }
                    if (tokens.isEmpty()) continue
                    if (tokens.size >= 2 && isIpLiteral(tokens[0].lowercase())) {
                        // hosts 行：第一个是 IP，其余都是域名（别名一并收）。
                        for (i in 1 until tokens.size) {
                            if (result.size >= MAX_RULES) break
                            addIfValid(result, tokens[i])
                        }
                    } else if (tokens.size == 1) {
                        addIfValid(result, tokens[0].removePrefix("*."))
                    }
                    // 多 token 且首个不是 IP：不是认识的格式，整行忽略。
                }
            }
        }
        return result
    }

    private fun addIfValid(result: MutableSet<String>, raw: String) {
        if (result.size >= MAX_RULES) return
        val domain = raw.trim().lowercase().removeSuffix(".")
        if (isValidDomain(domain)) result.add(domain)
    }

    /** host 归一化：去空白、去端口/方括号、转小写、去尾点；空则 null。 */
    private fun normalizeHost(host: String?): String? {
        var h = host?.trim()?.lowercase() ?: return null
        if (h.isEmpty()) return null
        if (h.startsWith("[")) {
            // [::1] 或 [::1]:8080
            val end = h.indexOf(']')
            if (end > 0) h = h.substring(1, end)
        } else {
            // host:port（IPv6 裸地址含多个冒号，不在这里剥，交给 isIpLiteral）
            val colon = h.indexOf(':')
            if (colon > 0 && h.indexOf(':', colon + 1) < 0) {
                h = h.substring(0, colon)
            }
        }
        h = h.removeSuffix(".")
        return h.ifEmpty { null }
    }

    private fun isIpLiteral(host: String): Boolean {
        if (host.contains(':')) return true // IPv6
        val parts = host.split('.')
        if (parts.size != 4) return false
        return parts.all { part ->
            part.isNotEmpty() && part.length <= 3 && part.all { it.isDigit() } &&
                (part.toIntOrNull() ?: 256) in 0..255
        }
    }

    private fun isValidDomain(domain: String): Boolean {
        if (domain.isEmpty() || domain.length > 253) return false
        if (domain in LOCAL_NAMES) return false
        if (LOCAL_SUFFIXES.any { domain.endsWith(it) }) return false
        if (isIpLiteral(domain)) return false
        val labels = domain.split('.')
        if (labels.size < 2) return false
        for (label in labels) {
            if (label.isEmpty() || label.length > 63) return false
            if (label.startsWith('-') || label.endsWith('-')) return false
            if (!label.all { it in 'a'..'z' || it in '0'..'9' || it == '-' }) return false
        }
        // TLD 至少 2 字符且含字母（排除 IP 和纯数字尾巴）。
        val tld = labels.last()
        if (tld.length < 2 || tld.none { it in 'a'..'z' }) return false
        return true
    }
}
