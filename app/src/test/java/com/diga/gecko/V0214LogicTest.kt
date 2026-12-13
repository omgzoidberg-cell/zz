package com.diga.gecko

import com.diga.gecko.core.V0214Logic
import com.diga.gecko.data.BrowserSettings
import com.diga.gecko.data.BrowserState
import com.diga.gecko.data.BrowserStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File

class V0214LogicTest {

    private fun mainSrc(): String = listOf(
        File("app/src/main/java/com/diga/gecko/MainActivity.java"),
        File(
            System.getProperty("user.home"),
            "workspace/diga-gecko/app/src/main/java/com/diga/gecko/MainActivity.java",
        ),
    ).firstOrNull { it.exists() }?.readText() ?: ""

    // ------------------------------------------------ 壁纸判定

    @Test
    fun wallpaperFetchDecision() {
        // 开 + 必应 + 今天没拉过 -> 拉
        assertTrue(
            V0214Logic.shouldFetchWallpaper(
                true, "BING", "20261212", "20261213",
            ),
        )
        // 今天已尝试（含失败）-> 不重试轰炸
        assertFalse(
            V0214Logic.shouldFetchWallpaper(
                true, "BING", "20261213", "20261213",
            ),
        )
        // 关 / 自选模式 -> 不拉
        assertFalse(
            V0214Logic.shouldFetchWallpaper(
                false, "BING", "", "20261213",
            ),
        )
        assertFalse(
            V0214Logic.shouldFetchWallpaper(
                true, "CUSTOM", "", "20261213",
            ),
        )
        // 手动换一张 idx 循环 0..7
        assertEquals(1, V0214Logic.nextManualIdx(0))
        assertEquals(0, V0214Logic.nextManualIdx(7))
        assertTrue(V0214Logic.bingApiUrl(99).contains("idx=7"))
        assertTrue(V0214Logic.bingApiUrl(-1).contains("idx=0"))
    }

    @Test
    fun bingParse() {
        val json = """{"images":[{"url":"/th?id=OHR.Test_1920x1080.jpg",""" +
            """"urlbase":"/th?id=OHR.Test","enddate":"20261213"}]}"""
        assertEquals(
            "https://www.bing.com/th?id=OHR.Test_1920x1080.jpg",
            V0214Logic.parseBingImageUrl(json),
        )
        assertEquals("20261213", V0214Logic.parseBingDate(json))
        // 无 url 时用 urlbase 拼
        val baseOnly =
            """{"images":[{"urlbase":"/th?id=OHR.X","enddate":"20261212"}]}"""
        assertEquals(
            "https://www.bing.com/th?id=OHR.X_1920x1080.jpg",
            V0214Logic.parseBingImageUrl(baseOnly),
        )
        // 坏数据不崩、返回 null/空（沿用旧图不白屏）
        assertNull(V0214Logic.parseBingImageUrl("not json"))
        assertNull(V0214Logic.parseBingImageUrl("""{"images":[]}"""))
        assertEquals("", V0214Logic.parseBingDate("{}"))
        assertEquals(
            "bing-20261213.jpg",
            V0214Logic.wallpaperFileName("20261213"),
        )
        assertEquals(
            "bing-latest.jpg",
            V0214Logic.wallpaperFileName("../evil"),
        )
    }

    @Test
    fun wallpaperContrastOnWorstCase() {
        // 最坏情况壁纸纯白：遮罩后白字对比度须 >= 4.5
        val scrimmedWhite = V0214Logic.compositeOver(
            V0214Logic.wallpaperScrimColor(), 0xFFFFFFFF.toInt(),
        )
        assertTrue(
            V0214Logic.contrastRatio(
                V0214Logic.wallpaperTextColor(), scrimmedWhite,
            ) >= 4.5,
        )
        // 壁纸纯黑时白字更不用说
        val scrimmedBlack = V0214Logic.compositeOver(
            V0214Logic.wallpaperScrimColor(), 0xFF000000.toInt(),
        )
        assertTrue(
            V0214Logic.contrastRatio(
                V0214Logic.wallpaperTextColor(), scrimmedBlack,
            ) >= 4.5,
        )
        // 毛玻璃深浅两模式：玻璃色叠纯白/纯黑壁纸上文字都可读
        for (dark in listOf(false, true)) {
            for (wall in listOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt())) {
                val glass = V0214Logic.compositeOver(
                    V0214Logic.wallpaperGlassColor(dark), wall,
                )
                assertTrue(
                    "dark=$dark wall=$wall",
                    V0214Logic.contrastRatio(
                        V0214Logic.wallpaperGlassTextColor(dark), glass,
                    ) >= 4.5,
                )
            }
        }
        // 像素级：遮罩画到白底上采样，确实压暗到预期灰
        val img = BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.color = java.awt.Color(255, 255, 255)
        g.fillRect(0, 0, 10, 10)
        g.color = java.awt.Color(0, 0, 0, V0214Logic.WALLPAPER_SCRIM_ALPHA)
        g.fillRect(0, 0, 10, 10)
        g.dispose()
        val px = img.getRGB(5, 5)
        val gray = (px shr 16) and 0xFF
        assertTrue("scrim gray=$gray", gray in 95..110)
    }

    @Test
    fun decodeSample() {
        assertEquals(2, V0214Logic.decodeSampleSize(1080, 1920))
        assertEquals(1, V0214Logic.decodeSampleSize(900, 1600))
        assertEquals(4, V0214Logic.decodeSampleSize(2160, 3840))
        assertEquals(4, V0214Logic.decodeSampleSize(6000, 4000))
        assertEquals(1, V0214Logic.decodeSampleSize(0, 0))
    }

    // ------------------------------------------------ 缓存上限

    @Test
    fun geckoCachePrefs() {
        val yaml = V0214Logic.geckoCachePrefsYaml()
        // pref 名已在 GeckoView 162 libxul 核实存在
        assertTrue(yaml.contains("browser.cache.disk.capacity: 307200"))
        assertTrue(
            yaml.contains("browser.cache.disk.smart_size.enabled: false"),
        )
        assertTrue(yaml.contains("browser.cache.memory.capacity: 32768"))
        assertTrue(yaml.contains("browser.cache.disk.max_entry_size:"))
        assertEquals(300 * 1024, V0214Logic.WEB_CACHE_CAP_KB)
        // 主界面确实把 prefs 写进 Gecko 配置
        assertTrue(mainSrc().contains("geckoCachePrefsYaml()"))
    }

    @Test
    fun evictionPlan() {
        val entries = (1..5).map {
            V0214Logic.CacheEntry("f$it", 100L, it * 1000L)
        }
        // 文件数超限删最旧
        assertEquals(
            listOf("f1", "f2"),
            V0214Logic.evictionPlan(entries, 3, Long.MAX_VALUE),
        )
        // 字节超限删最旧
        assertEquals(
            listOf("f1", "f2", "f3"),
            V0214Logic.evictionPlan(entries, 99, 250L),
        )
        // 受保护的永不删（当前壁纸/已暂停下载）
        assertEquals(
            listOf("f2", "f3"),
            V0214Logic.evictionPlan(
                entries, 3, Long.MAX_VALUE, setOf("f1"),
            ),
        )
        // 没超限不删
        assertTrue(
            V0214Logic.evictionPlan(entries, 5, 500L).isEmpty(),
        )
        // 壁纸只留 3 张
        assertEquals(3, V0214Logic.WALLPAPER_KEEP)
    }

    @Test
    fun safeCachePath() {
        val root = File(
            System.getProperty("java.io.tmpdir"),
            "zz-cache-test-${System.nanoTime()}",
        )
        root.mkdirs()
        try {
            val inside = File(root, "a.jpg").apply { writeText("x") }
            val sub = File(root, "sub").apply { mkdirs() }
            val nested = File(sub, "b.jpg").apply { writeText("x") }
            assertTrue(V0214Logic.isSafeCacheFile(root, inside))
            assertTrue(V0214Logic.isSafeCacheFile(root, nested))
            // root 本身、逃逸路径、外部文件都不安全
            assertFalse(V0214Logic.isSafeCacheFile(root, root))
            assertFalse(
                V0214Logic.isSafeCacheFile(
                    root, File(root, "../outside.txt"),
                ),
            )
            assertFalse(
                V0214Logic.isSafeCacheFile(
                    root,
                    File(System.getProperty("java.io.tmpdir"), "x.txt"),
                ),
            )
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun partialCleanupBoundary() {
        val now = 100L * 24 * 3600 * 1000
        val day = 24L * 3600 * 1000
        // 已暂停/下载中：再旧也不清（续传靠它）
        assertFalse(
            V0214Logic.shouldCleanPartial("PAUSED", now - 90 * day, now),
        )
        assertFalse(
            V0214Logic.shouldCleanPartial("RUNNING", now - 90 * day, now),
        )
        // 失败：7 天内保留可重试，超了清
        assertFalse(
            V0214Logic.shouldCleanPartial("FAILED", now - 3 * day, now),
        )
        assertTrue(
            V0214Logic.shouldCleanPartial("FAILED", now - 8 * day, now),
        )
        // 无记录孤儿：24h 内保留，超了清
        assertFalse(V0214Logic.shouldCleanPartial(null, now - 3600_000, now))
        assertTrue(V0214Logic.shouldCleanPartial(null, now - 2 * day, now))
        // 已完成还留 partial：残留可清
        assertTrue(V0214Logic.shouldCleanPartial("DONE", now, now))
    }

    @Test
    fun translateTrimAndFormat() {
        val big = LinkedHashMap<String, String>()
        // 造超字节上限的缓存（每条约 10KB，300 条 > 2MB）
        for (i in 1..300) big["k$i"] = "x".repeat(10_000)
        val trimmed = V0214Logic.trimTranslateCache(big)
        assertTrue(trimmed.size < big.size)
        assertFalse(
            V0214Logic.translateCacheNeedsTrim(
                trimmed.size,
                trimmed.entries.sumOf {
                    it.key.length + it.value.length
                },
            ),
        )
        // 最旧的先被淘汰
        assertFalse(trimmed.containsKey("k1"))
        assertTrue(trimmed.containsKey("k300"))
        // 小缓存不动
        val small = linkedMapOf("a" to "b")
        assertEquals(small, V0214Logic.trimTranslateCache(small))

        assertEquals("512 B", V0214Logic.formatBytes(512))
        assertEquals("2 KB", V0214Logic.formatBytes(2048))
        assertEquals("1.5 MB", V0214Logic.formatBytes(1536 * 1024))
        assertEquals(
            "1.00 GB",
            V0214Logic.formatBytes(1024L * 1024 * 1024),
        )
    }

    // ------------------------------------------------ 持久化与接线

    @Test
    fun wallpaperSettingsPersist() {
        val dir = File(
            System.getProperty("java.io.tmpdir"),
            "zz-store-test-${System.nanoTime()}",
        )
        dir.mkdirs()
        try {
            val file = File(dir, "browser.json")
            val store = BrowserStore(file)
            val settings = BrowserSettings(
                wallpaperEnabled = false,
                wallpaperMode = "CUSTOM",
                wallpaperAttemptDate = "20261213",
                wallpaperDate = "20261212",
                wallpaperManualIdx = 3,
            )
            store.save(BrowserState(settings = settings))
            val loaded = store.load().settings
            assertFalse(loaded.wallpaperEnabled)
            assertEquals("CUSTOM", loaded.wallpaperMode)
            assertEquals("20261213", loaded.wallpaperAttemptDate)
            assertEquals("20261212", loaded.wallpaperDate)
            assertEquals(3, loaded.wallpaperManualIdx)
            // 老数据无壁纸字段：默认开必应
            file.writeText("""{"settings":{}}""")
            val legacy = store.load().settings
            assertTrue(legacy.wallpaperEnabled)
            assertEquals("BING", legacy.wallpaperMode)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun mainWiring() {
        val src = mainSrc()
        assertTrue(src.isNotEmpty())
        // 壁纸：拉取走 appRoute、失败记录日期、设置入口齐
        assertTrue(src.contains("refreshWallpaper(false)"))
        assertTrue(src.contains("proxy.appRoute()"))
        assertTrue(src.contains("主页壁纸"))
        assertTrue(src.contains("换一张壁纸"))
        assertTrue(src.contains("用相册图片当壁纸"))
        assertTrue(src.contains("REQ_WALLPAPER"))
        // 缓存：占用显示、一键清理用 ALL_CACHES（不动 Cookie）、
        // 启动维护、partial 保护
        assertTrue(src.contains("缓存占用"))
        assertTrue(src.contains("ClearFlags.ALL_CACHES"))
        assertTrue(src.contains("runCacheMaintenance()"))
        assertTrue(src.contains("cleanOrphanPartials()"))
        assertTrue(src.contains("shouldCleanPartial"))
        // 版本号
        assertTrue(src.contains("\"0.2.21\""))
    }
}
