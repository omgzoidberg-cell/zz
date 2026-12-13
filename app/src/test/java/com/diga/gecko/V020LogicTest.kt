package com.diga.gecko

import com.diga.gecko.core.AdBlock
import com.diga.gecko.core.AutoTranslateLogic
import com.diga.gecko.core.ConnectionStatus
import com.diga.gecko.core.DownloadLogic
import com.diga.gecko.core.DownloadSpeedLogic
import com.diga.gecko.core.DownloadSpeedTracker
import com.diga.gecko.core.FaviconLogic
import com.diga.gecko.core.NodeHealth
import com.diga.gecko.core.ProxyHttp
import com.diga.gecko.core.ProxyPageLogic
import com.diga.gecko.core.ProxyRoute
import com.diga.gecko.core.ProxySide
import com.diga.gecko.core.ProxyTab
import com.diga.gecko.core.QrContent
import com.diga.gecko.core.QrContentLogic
import com.diga.gecko.core.QrEncoder
import com.diga.gecko.core.TranslateLogic
import com.diga.gecko.core.UrlNormalizer
import com.diga.gecko.core.UserAgentPreset
import com.diga.gecko.data.BrowserDataLogic
import com.diga.gecko.data.BrowserSettings
import com.diga.gecko.data.BrowserState
import com.diga.gecko.data.BrowserStore
import com.diga.gecko.data.DownloadRecord
import com.diga.gecko.data.HistoryEntry
import com.diga.gecko.data.NodeProfile
import com.diga.gecko.data.Protocol
import com.diga.gecko.data.SearchEngine
import com.diga.gecko.data.SubscriptionLogic
import com.diga.gecko.data.TabRecord
import com.diga.gecko.parser.LinkParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Base64

/**
 * v0.2.0 逻辑层移植测试：断言挑自 z 对应测试
 * （DownloadSubscriptionTest / BrowserDataTest / AdBlockTranslateTest /
 * V032 / V034 / V042 / V043 / V046 / UrlNormalizerTest / NodeHealthTest），
 * 只保留纯 JVM 可测部分，包名改为 com.diga.gecko。
 */
class V020LogicTest {

    @get:Rule
    val tmpFolder = TemporaryFolder()

    // ------------------------------------------------------------ 订阅合并 remap

    private fun node(
        id: String,
        name: String,
        server: String,
        port: Int = 443,
        subId: String? = null,
    ) = NodeProfile(
        id = id,
        name = name,
        protocol = Protocol.VLESS,
        server = server,
        port = port,
        rawLink = "vless://x@$server:$port#$name",
        outboundJson = "{}",
        subscriptionId = subId,
    )

    @Test
    fun subscriptionUpdateKeepsManualAndSelected() {
        val manual = node("m1", "手动节点", "manual.example.com")
        val oldA = node("old-a", "节点A", "a.example.com", subId = "sub1")
        val oldB = node("old-b", "节点B", "b.example.com", subId = "sub1")
        val newA = node("new-a", "节点A", "a.example.com")
        val newC = node("new-c", "节点C", "c.example.com")

        val result = SubscriptionLogic.replaceSubscriptionNodes(
            existing = listOf(manual, oldA, oldB),
            subscriptionId = "sub1",
            newNodes = listOf(newA, newC),
            selectedId = "old-a",
            domesticId = "m1",
            foreignId = "old-b",
        )
        assertEquals(listOf("m1", "new-a", "new-c"), result.nodes.map { it.id })
        assertNull(result.nodes[0].subscriptionId)
        assertEquals("sub1", result.nodes[1].subscriptionId)
        assertEquals("new-a", result.selectedId)
        assertEquals(false, result.selectedReplaced)
        assertEquals("m1", result.domesticId)
        assertNull(result.foreignId)
        assertEquals(mapOf("old-a" to "new-a"), result.idMapping)
    }

    @Test
    fun subscriptionUpdateSelectedGoneFallsBackToFirstNew() {
        val manual = node("m1", "手动节点", "manual.example.com")
        val oldA = node("old-a", "节点A", "a.example.com", subId = "sub1")
        val newC = node("new-c", "节点C", "c.example.com")

        val result = SubscriptionLogic.replaceSubscriptionNodes(
            existing = listOf(manual, oldA),
            subscriptionId = "sub1",
            newNodes = listOf(newC),
            selectedId = "old-a",
            domesticId = null,
            foreignId = null,
        )
        assertEquals("new-c", result.selectedId)
        assertEquals(true, result.selectedReplaced)
        assertEquals(listOf("m1", "new-c"), result.nodes.map { it.id })
    }

    @Test
    fun subscriptionUpdateMatchesByServerWhenRenamed() {
        val oldA = node("old-a", "旧名字", "a.example.com", subId = "sub1")
        val newA = node("new-a", "新名字", "a.example.com")
        val result = SubscriptionLogic.replaceSubscriptionNodes(
            existing = listOf(oldA),
            subscriptionId = "sub1",
            newNodes = listOf(newA),
            selectedId = "old-a",
            domesticId = null,
            foreignId = null,
        )
        assertEquals("new-a", result.selectedId)
        assertEquals(false, result.selectedReplaced)
    }

    @Test
    fun subscriptionBase64AndMultiline() {
        val subText = """
            vless://11111111-2222-3333-4444-555555555555@a.example.com:443?security=tls#节点A
            hysteria2://pass@b.example.com:443?sni=b.example.com#节点B
        """.trimIndent()
        assertEquals(2, LinkParser.parseText(subText).nodes.size)
        val encoded = Base64.getMimeEncoder().encodeToString(subText.toByteArray())
        val result = LinkParser.parseText(encoded)
        assertEquals(2, result.nodes.size)
        assertEquals("节点A", result.nodes[0].name)
    }

    @Test
    fun subscriptionDueBoundaries() {
        val hour = 60L * 60L * 1000L
        val updatedAt = 1_000_000L
        assertFalse(NodeHealth.isSubscriptionDue(updatedAt, 24, updatedAt))
        assertFalse(NodeHealth.isSubscriptionDue(updatedAt, 24, updatedAt + 24 * hour - 1))
        assertTrue(NodeHealth.isSubscriptionDue(updatedAt, 24, updatedAt + 24 * hour))
        assertFalse(NodeHealth.isSubscriptionDue(updatedAt, 24, updatedAt - hour))
        // intervalHours <= 0 表示关闭；从未更新视为到期
        assertFalse(NodeHealth.isSubscriptionDue(0, 0, updatedAt))
        assertTrue(NodeHealth.isSubscriptionDue(0, 24, updatedAt))
    }

    // ------------------------------------------------------------ 书签/历史/标签/存储

    @Test
    fun searchUrlEncodesQuery() {
        assertEquals(
            "https://www.google.com/search?q=sing+box",
            SearchEngine.GOOGLE.searchUrl("sing box"),
        )
        assertEquals(
            "https://duckduckgo.com/?q=100%25",
            SearchEngine.DUCKDUCKGO.searchUrl("100%"),
        )
    }

    @Test
    fun addHistoryDedupesCapsAndIgnoresNonHttp() {
        var history = emptyList<HistoryEntry>()
        history = BrowserDataLogic.addHistory(history, HistoryEntry("A", "https://a.com", 1))
        history = BrowserDataLogic.addHistory(history, HistoryEntry("B", "https://b.com", 2))
        history = BrowserDataLogic.addHistory(history, HistoryEntry("A2", "https://a.com", 3))
        assertEquals(listOf("https://a.com", "https://b.com"), history.map { it.url })
        assertEquals("A2", history[0].title)

        var capped = emptyList<HistoryEntry>()
        for (i in 1..10) {
            capped = BrowserDataLogic.addHistory(
                capped,
                HistoryEntry("t$i", "https://example.com/$i", i.toLong()),
                cap = 3,
            )
        }
        assertEquals(3, capped.size)
        assertEquals("https://example.com/10", capped[0].url)

        for (url in listOf("about:blank", "data:text/html,hi", "file:///sdcard/x.html", "")) {
            assertEquals(history, BrowserDataLogic.addHistory(history, HistoryEntry("x", url, 2)))
        }
    }

    @Test
    fun toggleBookmarkAddsAndRemoves() {
        var bookmarks = BrowserDataLogic.toggleBookmark(emptyList(), "A", "https://a.com")
        assertEquals(1, bookmarks.size)
        assertTrue(BrowserDataLogic.isBookmarked(bookmarks, "https://a.com"))
        bookmarks = BrowserDataLogic.toggleBookmark(bookmarks, "B", "https://b.com")
        assertEquals(listOf("https://b.com", "https://a.com"), bookmarks.map { it.url })
        bookmarks = BrowserDataLogic.toggleBookmark(bookmarks, "A", "https://a.com")
        assertEquals(listOf("https://b.com"), bookmarks.map { it.url })
        assertFalse(BrowserDataLogic.isBookmarked(bookmarks, "https://a.com"))
    }

    @Test
    fun serializeTabsFiltersIncognitoAndRoundTrips() {
        val tabs = listOf(
            TabRecord("1", "https://a.com", "A"),
            TabRecord("2", "https://secret.com", "S", incognito = true),
            TabRecord("3", "https://c.com", "C"),
        )
        val json = BrowserDataLogic.serializeTabs(tabs, activeTabId = "3")
        assertFalse(json.contains("secret.com"))
        val (parsed, active) = BrowserDataLogic.parseTabs(json)
        assertEquals(listOf("1", "3"), parsed.map { it.id })
        assertTrue(parsed.none { it.incognito })
        assertEquals("3", active)

        for (bad in listOf("", "not json", "[1,2]", "{\"tabs\":123}")) {
            val (badTabs, badActive) = BrowserDataLogic.parseTabs(bad)
            assertTrue(badTabs.isEmpty())
            assertNull(badActive)
        }
    }

    @Test
    fun storeSaveLoadRoundTrip() {
        val file = File(tmpFolder.root, "browser.json")
        val store = BrowserStore(file)
        val state = BrowserState(
            bookmarks = BrowserDataLogic.toggleBookmark(emptyList(), "A", "https://a.com"),
            history = listOf(
                HistoryEntry("B", "https://b.com", 200),
                HistoryEntry("A", "https://a.com", 100),
            ),
            settings = BrowserSettings(
                searchEngine = SearchEngine.BAIDU,
                darkTheme = true,
                userAgentPreset = "WINDOWS",
                textZoom = 120,
            ),
            tabs = listOf(
                TabRecord("1", "https://a.com", "A"),
                TabRecord("2", "https://secret.com", "S", incognito = true),
                TabRecord("3", "https://c.com", "C"),
            ),
            activeTabId = "3",
            downloads = listOf(
                DownloadRecord(
                    id = "d1",
                    fileName = "a.apk",
                    url = "https://a.com/a.apk",
                    totalBytes = 1024,
                    downloadedBytes = 1024,
                    status = DownloadRecord.STATUS_DONE,
                    createdAt = 300,
                    localUri = "file:///sdcard/Download/a.apk",
                ),
            ),
        )
        store.save(state)
        assertFalse(file.readText().contains("secret.com"))
        assertFalse(File(tmpFolder.root, "browser.json.tmp").exists())

        val loaded = BrowserStore(file).load()
        assertEquals(state.bookmarks, loaded.bookmarks)
        assertEquals(state.history, loaded.history)
        assertEquals(state.settings, loaded.settings)
        assertEquals(listOf("1", "3"), loaded.tabs.map { it.id })
        assertEquals("3", loaded.activeTabId)
        assertEquals(state.downloads, loaded.downloads)
    }

    @Test
    fun storeLoadMissingOrCorruptReturnsDefault() {
        val missing = File(tmpFolder.root, "nope.json")
        assertEquals(BrowserState(), BrowserStore(missing).load())
        val corrupt = File(tmpFolder.root, "browser.json")
        corrupt.writeText("{ this is not json !!!")
        assertEquals(BrowserState(), BrowserStore(corrupt).load())
    }

    @Test
    fun urlNormalizerHostSearchAndFullUrl() {
        assertEquals("https://example.com", UrlNormalizer.normalize("example.com"))
        assertEquals("http://example.com/a", UrlNormalizer.normalize("http://example.com/a"))
        assertTrue(
            UrlNormalizer.normalize("sing box 教程")
                .startsWith("https://www.google.com/search?q="),
        )
        assertTrue(
            UrlNormalizer.normalize("hello").startsWith("https://www.google.com/search?q="),
        )
    }

    // ------------------------------------------------------------ 翻译分块/缓存/一直翻译

    @Test
    fun translateChunking() {
        assertEquals(emptyList<List<Int>>(), TranslateLogic.chunkIndices(emptyList()))
        assertEquals(listOf(listOf(0)), TranslateLogic.chunkIndices(listOf("hello")))
        assertEquals(
            listOf(listOf(0, 1), listOf(2, 3), listOf(4)),
            TranslateLogic.chunkIndices(List(5) { "x" }, maxChars = 10_000, maxItems = 2),
        )
        // 分隔符长 5：两条 10 字符拼起来 = 25
        assertEquals(5, TranslateLogic.SEPARATOR.length)
        val texts = listOf("a".repeat(10), "b".repeat(10), "c".repeat(10))
        assertEquals(
            listOf(listOf(0, 1), listOf(2)),
            TranslateLogic.chunkIndices(texts, maxChars = 25, maxItems = 40),
        )
        assertEquals(
            listOf(listOf(0), listOf(1), listOf(2)),
            TranslateLogic.chunkIndices(texts, maxChars = 24, maxItems = 40),
        )
        // 超长条独占一批
        assertEquals(
            listOf(listOf(0), listOf(1), listOf(2)),
            TranslateLogic.chunkIndices(
                listOf("short", "x".repeat(5000), "also short"),
                maxChars = 100,
                maxItems = 40,
            ),
        )
    }

    @Test
    fun translateJoinSplitRoundTrip() {
        val texts = listOf("Hello world", "第二段", "Third paragraph.")
        val joined = TranslateLogic.joinBatch(texts, listOf(0, 1, 2))
        assertEquals("Hello world\n@@@\n第二段\n@@@\nThird paragraph.", joined)
        assertEquals(texts, TranslateLogic.splitBatch(joined, 3))
        assertNull(TranslateLogic.splitBatch("只有一段", 3))
        assertEquals(
            listOf("你好", "世界"),
            TranslateLogic.splitBatch(" 你好 \n@@@\n 世界 ", 2),
        )
    }

    @Test
    fun translateCacheEvictsAndRoundTrips() {
        var cache: Map<String, String> = emptyMap()
        cache = TranslateLogic.cachePut(cache, "a", "甲", maxEntries = 2)
        cache = TranslateLogic.cachePut(cache, "b", "乙", maxEntries = 2)
        cache = TranslateLogic.cachePut(cache, "c", "丙", maxEntries = 2)
        assertEquals(mapOf("b" to "乙", "c" to "丙"), cache)
        // 重复放入刷新顺序，不被淘汰
        cache = TranslateLogic.cachePut(cache, "b", "乙2", maxEntries = 2)
        cache = TranslateLogic.cachePut(cache, "d", "丁", maxEntries = 2)
        assertEquals(mapOf("b" to "乙2", "d" to "丁"), cache)

        val encoded = TranslateLogic.encodeCache(cache)
        assertEquals(cache, TranslateLogic.decodeCache(encoded))
        assertTrue(TranslateLogic.decodeCache("not json").isEmpty())
        assertEquals(1, TranslateLogic.decodeCache(encoded, maxEntries = 1).size)
    }

    @Test
    fun translateGtxUrlAndParse() {
        val url = TranslateLogic.buildGtxUrl("hello world & 你好?")
        assertTrue(url.startsWith("https://translate.googleapis.com/translate_a/single?"))
        assertTrue(url.contains("tl=zh-CN"))
        assertTrue(url.contains("q=hello+world+%26+"))
        assertFalse(url.substringAfter("q=").contains("你好"))

        val json = """[[["你好，世界","Hello world",null,null,10]],null,"en"]"""
        assertEquals("你好，世界", TranslateLogic.parseGtxResponse(json))
    }

    @Test
    fun autoTranslateMatchingAndAddRemove() {
        assertEquals("bbc.com", AutoTranslateLogic.domainOf("https://www.bbc.com/news"))
        assertNull(AutoTranslateLogic.domainOf("https://localhost:8080"))
        assertNull(AutoTranslateLogic.domainOf(null))

        val domains = listOf("bbc.com", "example.org")
        assertTrue(AutoTranslateLogic.matches(domains, "https://www.bbc.com/news/1"))
        assertTrue(AutoTranslateLogic.matches(domains, "https://news.bbc.com/"))
        assertFalse(AutoTranslateLogic.matches(domains, "https://notbbc.com/"))
        assertFalse(AutoTranslateLogic.matches(domains, "https://bbc.com.evil.com/"))
        assertFalse(AutoTranslateLogic.matches(emptyList(), "https://bbc.com/"))

        var list = emptyList<String>()
        list = AutoTranslateLogic.add(list, "https://www.bbc.com/news")
        list = AutoTranslateLogic.add(list, "bbc.com")
        list = AutoTranslateLogic.add(list, "localhost")
        assertEquals(listOf("bbc.com"), list)
        list = AutoTranslateLogic.remove(list, "https://www.bbc.com/")
        assertTrue(list.isEmpty())
    }

    // ------------------------------------------------------------ 广告域名匹配

    @Test
    fun adBlockMatches() {
        val domains = setOf("doubleclick.net", "cnzz.com")
        assertTrue(AdBlock.matches("doubleclick.net", domains))
        assertTrue(AdBlock.matches("ads.doubleclick.net", domains))
        assertTrue(AdBlock.matches("a.b.c.cnzz.com", domains))
        assertFalse(AdBlock.matches("notdoubleclick.net", domains))
        assertFalse(AdBlock.matches("doubleclick.net.evil.com", domains))
        assertTrue(AdBlock.matches("ADS.DoubleClick.NET", domains))
        assertTrue(AdBlock.matches("ads.doubleclick.net.", domains))
        assertFalse(AdBlock.matches(null, domains))
        assertFalse(AdBlock.matches("1.2.3.4", domains))
        assertFalse(AdBlock.matches("localhost", domains))
    }

    @Test
    fun adBlockBuiltinAndAllowlist() {
        assertTrue(AdBlock.BUILTIN_DOMAINS.size >= 100)
        for (host in listOf(
            "doubleclick.net",
            "pagead2.googlesyndication.com",
            "www.google-analytics.com",
            "s95.cnzz.com",
        )) {
            assertTrue(host, AdBlock.matches(host, AdBlock.BUILTIN_DOMAINS))
        }
        for (host in listOf("www.baidu.com", "www.google.com")) {
            assertFalse(host, AdBlock.matches(host, AdBlock.BUILTIN_DOMAINS))
        }

        val domains = setOf("doubleclick.net")
        assertTrue(AdBlock.isBlocked("ads.doubleclick.net", "news.example.com", domains, emptySet()))
        // 放行名单按请求域名或页面域名命中都不拦
        assertFalse(
            AdBlock.isBlocked(
                "ads.doubleclick.net", "news.example.com", domains, setOf("doubleclick.net"),
            ),
        )
        assertFalse(
            AdBlock.isBlocked(
                "ads.doubleclick.net", "news.example.com", domains, setOf("example.com"),
            ),
        )
        assertTrue(
            AdBlock.isBlocked(
                "ads.doubleclick.net", "other.org", domains, setOf("example.com"),
            ),
        )
    }

    @Test
    fun adBlockParseRuleText() {
        val hosts = AdBlock.parseRuleText(
            """
            0.0.0.0 ads.example.com
            127.0.0.1 tracker.example.net
            0.0.0.0 with-comment.example.com # 广告
            """.trimIndent(),
        )
        assertEquals(
            setOf("ads.example.com", "tracker.example.net", "with-comment.example.com"),
            hosts,
        )
        assertEquals(
            setOf("ads.example.com"),
            AdBlock.parseRuleText("ADS.example.com\n||ads.example.com^\n0.0.0.0 ads.example.com"),
        )
        assertTrue(AdBlock.parseRuleText("").isEmpty())
        assertTrue(AdBlock.parseRuleText("\n# only comments\n").isEmpty())
    }

    // ------------------------------------------------------------ QR 内容分类/编码/图标

    @Test
    fun qrContentClassification() {
        assertEquals(
            QrContent.Url("https://www.bbc.com/news"),
            QrContentLogic.classify("https://www.bbc.com/news"),
        )
        assertEquals(
            QrContent.Url("https://example.com/a"),
            QrContentLogic.classify("example.com/a"),
        )
        assertEquals(QrContent.Search("hello world"), QrContentLogic.classify("hello world"))
        assertEquals(QrContent.Search("你好"), QrContentLogic.classify(" 你好 "))
        assertTrue(QrContentLogic.classify("vless://uuid@host:443#n") is QrContent.NodeLink)
        assertTrue(QrContentLogic.classify("hy2://pass@host:443") is QrContent.NodeLink)
        assertTrue(QrContentLogic.classify("WIFI:T:WPA;S:home;P:secret;;") is QrContent.Text)
        assertTrue(QrContentLogic.classify("mailto:a@b.com") is QrContent.Text)
    }

    @Test
    fun qrEncoderVersionAndCapacity() {
        assertEquals(21, QrEncoder.encode("https://a.b")!!.size) // V1
        assertEquals(25, QrEncoder.encode("https://example.com")!!.size) // V2
        assertEquals(57, QrEncoder.encode("a".repeat(213))!!.size) // V10 上限
        assertNull(QrEncoder.encode("a".repeat(214)))
        assertNotNull(QrEncoder.encode("https://example.com/中文路径"))

        val qr = QrEncoder.encode("https://example.com")!!
        for ((cx, cy) in listOf(3 to 3, qr.size - 4 to 3, 3 to qr.size - 4)) {
            assertTrue(qr.dark(cx, cy))
            assertFalse(qr.dark(cx - 2, cy))
        }
        assertTrue(qr.dark(8, qr.size - 8)) // 暗模块
    }

    @Test
    fun faviconExtractAndFallback() {
        val html = """
            <html><head>
            <link rel="icon" sizes="16x16" href="/favicon-16.png">
            <link rel="apple-touch-icon" sizes="180x180" href="icons/touch.png">
            <link rel="shortcut icon" href="//cdn.example.com/f.ico">
            <link rel="stylesheet" href="/style.css">
            </head></html>
        """.trimIndent()
        val urls = FaviconLogic.extractIconUrls(html, "https://example.com/page")
        assertEquals("https://example.com/icons/touch.png", urls.first())
        assertTrue(urls.contains("https://example.com/favicon-16.png"))
        assertTrue(urls.contains("https://cdn.example.com/f.ico"))
        assertFalse(urls.any { it.endsWith("style.css") })

        assertEquals(
            "https://example.com:8443/favicon.ico",
            FaviconLogic.fallbackIconUrl("https://example.com:8443/a/b?x=1"),
        )
        assertEquals("example.com", FaviconLogic.cacheKey("https://EXAMPLE.com/a"))
        assertNull(FaviconLogic.fallbackIconUrl("about:blank"))
        assertTrue(
            FaviconLogic.extractIconUrls(
                """<link rel="icon" href="data:image/png;base64,AAAA">""",
                "https://example.com",
            ).isEmpty(),
        )
    }

    // ------------------------------------------------------------ UA 预设

    @Test
    fun userAgentPresetsCoverFiveDevices() {
        val defaultUa =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8 Build/AP1A; wv) " +
                "AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 " +
                "Chrome/131.0.0.0 Mobile Safari/537.36"
        assertEquals(
            listOf("安卓", "Windows", "iPhone", "iPad", "Mac"),
            UserAgentPreset.values().map { it.label },
        )
        val android = UserAgentPreset.ANDROID.resolve(defaultUa)
        assertFalse(android.contains("; wv"))
        assertFalse(android.contains("Version/4.0"))
        assertTrue(android.contains("Android"))
        assertTrue(UserAgentPreset.WINDOWS.resolve(defaultUa).contains("Windows NT"))
        assertTrue(UserAgentPreset.IPHONE.resolve(defaultUa).contains("iPhone"))
        assertEquals(
            5,
            UserAgentPreset.values().map { it.resolve(defaultUa) }.toSet().size,
        )
    }

    @Test
    fun userAgentLegacyDesktopModeMigrates() {
        assertEquals(
            UserAgentPreset.WINDOWS,
            UserAgentPreset.migrate(null, legacyDesktopMode = true),
        )
        assertEquals(
            UserAgentPreset.ANDROID,
            UserAgentPreset.migrate(null, legacyDesktopMode = false),
        )
        assertEquals(
            UserAgentPreset.IPHONE,
            UserAgentPreset.migrate("IPHONE", legacyDesktopMode = true),
        )
        assertEquals(
            UserAgentPreset.ANDROID,
            UserAgentPreset.migrate("NOPE", legacyDesktopMode = true),
        )
        assertEquals(UserAgentPreset.ANDROID, UserAgentPreset.fromName(null))
    }

    // ------------------------------------------------------------ 下载文件名/网速/路由

    @Test
    fun downloadFileNameInference() {
        assertEquals(
            "报告 2026.pdf",
            DownloadLogic.guessFileName(
                "https://example.com/download?id=1",
                "attachment; filename*=UTF-8''%E6%8A%A5%E5%91%8A%202026.pdf",
                "application/pdf",
            ),
        )
        assertEquals(
            "my file.zip",
            DownloadLogic.guessFileName(
                "https://example.com/files/abc123",
                "attachment; filename=\"my file.zip\"",
                "application/zip",
            ),
        )
        assertEquals(
            "照片.jpg",
            DownloadLogic.guessFileName(
                "https://example.com/a/b/%E7%85%A7%E7%89%87.jpg?x=1",
                null,
                "image/jpeg",
            ),
        )
        assertEquals(
            "download.apk",
            DownloadLogic.guessFileName(
                "https://example.com/",
                null,
                "application/vnd.android.package-archive",
            ),
        )
        assertEquals(
            "passwd.txt",
            DownloadLogic.guessFileName(
                "https://example.com/x",
                "attachment; filename=\"../../etc/passwd.txt\"",
                "text/plain",
            ),
        )
    }

    @Test
    fun downloadUniqueFileNameDedupes() {
        assertEquals("a.pdf", DownloadLogic.uniqueFileName("a.pdf", listOf("b.pdf")))
        assertEquals("a (1).pdf", DownloadLogic.uniqueFileName("a.pdf", listOf("A.PDF")))
        assertEquals(
            "a (2).pdf",
            DownloadLogic.uniqueFileName("a.pdf", listOf("a.pdf", "a (1).pdf")),
        )
        assertEquals(
            "download (1)",
            DownloadLogic.uniqueFileName("download", listOf("download")),
        )
    }

    @Test
    fun downloadSpeedTrackerAndEta() {
        val tracker = DownloadSpeedTracker(windowMs = 3_000)
        assertEquals(0, tracker.update(0, 0))
        assertEquals(1024L * 1024, tracker.update(1_000, 1024L * 1024))
        assertEquals(768L * 1024, tracker.update(2_000, 1536L * 1024))
        assertEquals(1024L * 1024 * 1000 / 3000, tracker.update(5_000, 2560L * 1024))
        // 已下载量回退（重新下载）重置，不出现负速度
        assertEquals(0, tracker.update(6_000, 0))

        assertEquals(
            10L,
            DownloadSpeedLogic.etaSeconds(
                10L * 1024 * 1024, 40L * 1024 * 1024, 3L * 1024 * 1024,
            ),
        )
        assertNull(DownloadSpeedLogic.etaSeconds(100, -1, 1024))
        assertNull(DownloadSpeedLogic.etaSeconds(100, 1000, 0))
        assertEquals("3.0 MB/s", DownloadSpeedLogic.formatSpeed(3L * 1024 * 1024))
        assertEquals("剩余 2分05秒", DownloadSpeedLogic.formatEta(125))
    }

    @Test
    fun routeDecisionFailClosed() {
        assertEquals(
            ProxyRoute.Direct,
            ProxyHttp.decideRoute(false, ConnectionStatus.STOPPED, -1),
        )
        assertEquals(
            ProxyRoute.Socks(2080),
            ProxyHttp.decideRoute(true, ConnectionStatus.STARTED, 2080),
        )
        // 代理开但内核未就绪：Blocked，绝不直连
        assertTrue(
            ProxyHttp.decideRoute(true, ConnectionStatus.STARTING, 2080)
                is ProxyRoute.Blocked,
        )
        assertTrue(
            ProxyHttp.decideRoute(true, ConnectionStatus.STOPPED, -1)
                is ProxyRoute.Blocked,
        )
        assertTrue(
            ProxyHttp.decideRoute(true, ConnectionStatus.STARTED, -1)
                is ProxyRoute.Blocked,
        )
    }

    // ------------------------------------------------------------ 代理页/节点健康

    @Test
    fun proxyTabsOrderAndCollapse() {
        assertEquals(
            listOf(ProxyTab.SYSTEM, ProxyTab.BROWSER, ProxyTab.SUBSCRIPTION),
            ProxyPageLogic.tabs,
        )
        assertEquals(ProxyTab.BROWSER, ProxyTab.DEFAULT)
        assertEquals(ProxyTab.BROWSER, ProxyTab.fromName(null))
        assertEquals(ProxyTab.BROWSER, ProxyTab.fromName("NOPE"))

        val browserDomestic = ProxyPageLogic.collapseKey(ProxySide.BROWSER, "国内")
        val systemDomestic = ProxyPageLogic.collapseKey(ProxySide.SYSTEM, "国内")
        assertTrue(browserDomestic != systemDomestic)
        var expanded = emptySet<String>()
        assertFalse(ProxyPageLogic.isExpanded(expanded, browserDomestic))
        expanded = ProxyPageLogic.toggled(expanded, browserDomestic)
        assertTrue(ProxyPageLogic.isExpanded(expanded, browserDomestic))
        assertFalse(ProxyPageLogic.isExpanded(expanded, systemDomestic))
    }

    @Test
    fun nodeHealthPickFastestAndFailover() {
        assertEquals(
            "b",
            NodeHealth.pickFastest(mapOf("a" to 120L, "b" to 45L, "c" to 300L)),
        )
        assertEquals(
            "slow",
            NodeHealth.pickFastest(mapOf("dead" to null, "slow" to 900L)),
        )
        assertNull(NodeHealth.pickFastest(emptyMap()))
        assertNull(NodeHealth.pickFastest(mapOf("a" to null, "b" to null)))
        // 平局按 id 确定性选
        assertEquals(
            "a",
            NodeHealth.pickFastest(mapOf("c" to 50L, "a" to 50L, "b" to 50L)),
        )
        assertFalse(NodeHealth.shouldFailover(2))
        assertTrue(NodeHealth.shouldFailover(3))
    }
}
