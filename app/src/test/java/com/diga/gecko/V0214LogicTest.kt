package com.diga.gecko

import com.diga.gecko.core.V0214Logic
import com.diga.gecko.data.BrowserState
import com.diga.gecko.data.BrowserStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class V0214LogicTest {

    private fun mainSrc(): String = listOf(
        File("app/src/main/java/com/diga/gecko/MainActivity.java"),
        File(
            System.getProperty("user.home"),
            "workspace/diga-gecko/app/src/main/java/com/diga/gecko/MainActivity.java",
        ),
    ).firstOrNull { it.exists() }?.readText() ?: ""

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
        // 受保护的永不删（已暂停下载）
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
    fun legacyWallpaperFieldsIgnored() {
        // v0.2.26 壁纸移除：老 browser.json 里的 wallpaper*
        // 字段加载忽略不崩溃，回写不再出现
        val dir = File(
            System.getProperty("java.io.tmpdir"),
            "zz-store-test-${System.nanoTime()}",
        )
        dir.mkdirs()
        try {
            val file = File(dir, "browser.json")
            file.writeText(
                """{"settings":{"darkTheme":true,""" +
                    """"wallpaperEnabled":true,"wallpaperMode":"CUSTOM",""" +
                    """"wallpaperAttemptDate":"20261213",""" +
                    """"wallpaperDate":"20261212","wallpaperManualIdx":3}}""",
            )
            val store = BrowserStore(file)
            val loaded = store.load()
            assertTrue(loaded.settings.darkTheme)
            store.save(loaded)
            val rewritten = file.readText()
            assertFalse(rewritten.contains("wallpaper"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun mainWiring() {
        val src = mainSrc()
        assertTrue(src.isNotEmpty())
        // v0.2.26 无壁纸入口/菜单/取图，只剩启动清理老文件
        assertFalse(src.contains("showWallpaperMenu"))
        assertFalse(src.contains("refreshWallpaper"))
        assertFalse(src.contains("REQ_WALLPAPER"))
        assertFalse(src.contains("\"壁纸\""))
        assertTrue(src.contains("cleanLegacyWallpaperFiles()"))
        // 缓存：占用显示、一键清理用 ALL_CACHES（不动 Cookie）、
        // 启动维护、partial 保护
        assertTrue(src.contains("缓存占用"))
        assertTrue(src.contains("ClearFlags.ALL_CACHES"))
        assertTrue(src.contains("runCacheMaintenance()"))
        assertTrue(src.contains("cleanOrphanPartials()"))
        assertTrue(src.contains("shouldCleanPartial"))
        // 版本号（父级统一升版，本线不改）
        assertTrue(src.contains("\"0.2.28\""))
    }
}
