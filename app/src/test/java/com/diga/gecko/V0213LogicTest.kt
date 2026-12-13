package com.diga.gecko

import com.diga.gecko.core.V0212Logic
import com.diga.gecko.core.V0213Logic
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Color
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs

class V0213LogicTest {

    private fun mainSrc(): String = listOf(
        File("app/src/main/java/com/diga/gecko/MainActivity.java"),
        File(
            System.getProperty("user.home"),
            "workspace/diga-gecko/app/src/main/java/com/diga/gecko/MainActivity.java",
        ),
    ).firstOrNull { it.exists() }?.readText() ?: ""

    // ------------------------------------------------ 开关尺寸

    @Test
    fun proxySwitchSameSizeAsChain() {
        // 三开关与链式/普通同尺寸，不再 scale 放大溢出列宽
        for (kind in listOf(
            V0212Logic.SWITCH_PROXY,
            V0212Logic.SWITCH_CHAIN,
            V0212Logic.SWITCH_NORMAL,
        )) {
            assertEquals(1f, V0213Logic.switchScale(kind), 0f)
            assertEquals(
                V0212Logic.TRACK_WIDTH_DP.toFloat(),
                V0213Logic.switchVisualWidthDp(kind), 0f,
            )
        }
        // 360dp 屏三列每列 120dp：开关+延迟装得下
        assertTrue(V0213Logic.proxyColumnMinWidthDp(true) <= 120f)
        assertTrue(V0213Logic.proxyColumnMinWidthDp(false) <= 120f)
        // 页脚收小但仍固定高度（开关行+名字行），不塌陷
        assertEquals(76, V0213Logic.PROXY_FOOTER_COLUMNS_DP)
        assertEquals(40, V0213Logic.PROXY_SWITCH_ROW_DP)
        assertEquals(
            V0213Logic.PROXY_FOOTER_BAR_DP +
                V0213Logic.PROXY_FOOTER_COLUMNS_DP,
            V0213Logic.proxyFooterHeightDp(),
        )
        assertTrue(
            V0213Logic.PROXY_FOOTER_COLUMNS_DP <
                com.diga.gecko.core.V0211Logic.PROXY_FOOTER_COLUMNS_DP,
        )
    }

    @Test
    fun solidTrackPixelsStillSolidAtNormalSize() {
        // 像素断言同步：正常尺寸轨道离屏渲染，红/灰实心不泛白
        for (dark in listOf(false, true)) {
            for (checked in listOf(true, false)) {
                val scale = 2
                val w = V0212Logic.TRACK_WIDTH_DP * scale
                val h = V0212Logic.TRACK_HEIGHT_DP * scale
                val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
                val g = img.createGraphics() as Graphics2D
                g.setRenderingHint(
                    RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON,
                )
                g.color = Color(0xFFFFFFFF.toInt(), true)
                g.fillRect(0, 0, w, h)
                val track = if (checked) {
                    V0212Logic.switchOnColor(V0212Logic.SWITCH_PROXY, dark)
                } else {
                    V0212Logic.switchOffColor(dark)
                }
                g.color = Color(track, true)
                g.fillRoundRect(0, 0, w, h, h, h)
                g.dispose()
                val (sx, sy) = V0212Logic.trackSamplePointDp(checked)
                val px = img.getRGB((sx * scale).toInt(), (sy * scale).toInt())
                assertEquals("alpha 实心", 255, (px ushr 24) and 0xFF)
                for (shift in listOf(16, 8, 0)) {
                    assertTrue(
                        abs(
                            ((px ushr shift) and 0xFF) -
                                ((track ushr shift) and 0xFF),
                        ) <= 2,
                    )
                }
            }
        }
    }

    // ------------------------------------------------ 上传逻辑

    @Test
    fun validMimeTypesFiltersExtensions() {
        assertEquals(
            listOf("image/*"),
            V0213Logic.validMimeTypes(arrayOf("image/*", ".jpg", ".png")),
        )
        assertEquals(
            listOf("image/png", "image/jpeg"),
            V0213Logic.validMimeTypes(
                arrayOf("IMAGE/PNG", "image/jpeg", "image/png", " "),
            ),
        )
        assertEquals(emptyList<String>(), V0213Logic.validMimeTypes(null))
        assertEquals(
            emptyList<String>(),
            V0213Logic.validMimeTypes(arrayOf(".heic")),
        )
    }

    @Test
    fun intentTypeNarrowsSameCategory() {
        assertEquals("image/*", V0213Logic.intentTypeFor(listOf("image/*")))
        assertEquals(
            "image/*",
            V0213Logic.intentTypeFor(listOf("image/png", "image/jpeg")),
        )
        assertEquals(
            "*/*",
            V0213Logic.intentTypeFor(listOf("image/png", "application/pdf")),
        )
        assertEquals("*/*", V0213Logic.intentTypeFor(emptyList()))
    }

    @Test
    fun sanitizeFileNameKeepsOriginalAndFillsExtension() {
        assertEquals(
            "IMG_0001.jpg",
            V0213Logic.sanitizeFileName("IMG_0001.jpg", "image/jpeg", 1),
        )
        assertEquals(
            "截图.png",
            V0213Logic.sanitizeFileName("/storage/DCIM/截图", "image/png", 1),
        )
        assertEquals(
            "upload-42.jpg",
            V0213Logic.sanitizeFileName(null, "image/jpeg", 42),
        )
        assertEquals(
            "upload-42.bin",
            V0213Logic.sanitizeFileName("", null, 42),
        )
        assertEquals("a-1.jpg", V0213Logic.dedupeFileName("a.jpg", 1))
        assertEquals("a.jpg", V0213Logic.dedupeFileName("a.jpg", 0))
    }

    @Test
    fun copyStreamCopiesLargeFileExactly() {
        // 模拟几 MB 截图：流复制字节数与内容完全一致
        val data = ByteArray(3 * 1024 * 1024 + 123) { (it % 251).toByte() }
        val out = ByteArrayOutputStream()
        val n = V0213Logic.copyStream(ByteArrayInputStream(data), out)
        assertEquals(data.size.toLong(), n)
        assertArrayEquals(data, out.toByteArray())
    }

    @Test
    fun uploadCacheCopyThenFilePathReadable() {
        // 等效自测：选中文件复制到缓存后，file 路径可读且内容一致
        // （Gecko confirm 对 file Uri 直接返回路径，不查 _data）
        val dir = java.nio.file.Files.createTempDirectory("upload-cache-test").toFile()
        try {
            val src = ByteArray(1024 * 512) { (it % 253).toByte() }
            val name = V0213Logic.sanitizeFileName(
                "photo.jpg", "image/jpeg", 7,
            )
            val cached = File(dir, name)
            cached.outputStream().use { out ->
                val n = V0213Logic.copyStream(
                    ByteArrayInputStream(src), out,
                )
                assertEquals(src.size.toLong(), n)
            }
            assertTrue(cached.exists())
            assertArrayEquals(src, cached.readBytes())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun uploadTestPageReadsFileInPage() {
        val html = V0213Logic.uploadTestHtml()
        assertTrue(html.contains("type=\"file\""))
        assertTrue(html.contains("accept=\"image/*\""))
        assertTrue(html.contains("FileReader"))
        assertTrue(html.contains("readAsArrayBuffer"))
        assertTrue(html.contains("file.size"))
        assertTrue(html.contains("file.type"))
    }

    @Test
    fun uploadWiringInMainActivity() {
        val src = mainSrc()
        if (src.isEmpty()) return
        // 复制到缓存再 confirm，不再直接 confirm 相册 Uri
        assertTrue(src.contains("copyUploadsThenConfirm"))
        assertTrue(src.contains("UPLOAD_CACHE_DIR"))
        assertTrue(src.contains("Uri.fromFile(copyOneUpload"))
        assertTrue(src.contains("[upload]"))
        assertTrue(src.contains("openUploadTestPage"))
        assertTrue(src.contains("上传自测"))
        // 开关 scale 走 V0213（=1），页脚新高度
        assertTrue(src.contains("V0213Logic.INSTANCE.switchScale"))
        assertTrue(src.contains("dp(V0213Logic.PROXY_FOOTER_COLUMNS_DP)"))
    }

    // ------------------------------------------------ 下载暂停/继续

    @Test
    fun downloadStateMachine() {
        assertEquals(
            "暂停", V0213Logic.downloadTapAction("RUNNING", false),
        )
        assertEquals(
            "继续下载", V0213Logic.downloadTapAction("PAUSED", false),
        )
        assertEquals(
            "打开", V0213Logic.downloadTapAction("DONE", true),
        )
        assertEquals(
            "菜单", V0213Logic.downloadTapAction("FAILED", false),
        )
        assertEquals(
            listOf("暂停", "取消下载", "删除"),
            V0213Logic.downloadMenuActions("RUNNING", false),
        )
        assertEquals(
            listOf("继续下载", "取消下载", "删除"),
            V0213Logic.downloadMenuActions("PAUSED", false),
        )
        assertEquals(
            listOf("打开", "删除"),
            V0213Logic.downloadMenuActions("DONE", true),
        )
        assertTrue(V0213Logic.canPause("RUNNING"))
        assertTrue(V0213Logic.canResume("PAUSED"))
    }

    @Test
    fun restoredStatusAfterProcessKill() {
        // 遗留 RUNNING 有部分 -> 已暂停可继续；没下到 -> 失败
        assertEquals("PAUSED", V0213Logic.restoredStatus("RUNNING", 1024))
        assertEquals("FAILED", V0213Logic.restoredStatus("RUNNING", 0))
        assertEquals("PAUSED", V0213Logic.restoredStatus("PAUSED", 0))
        assertEquals("DONE", V0213Logic.restoredStatus("DONE", 10))
    }

    @Test
    fun rangeHeaderAndContentRangeParse() {
        assertNull(V0213Logic.rangeHeader(0))
        assertEquals("bytes=1024-", V0213Logic.rangeHeader(1024))
        assertEquals(
            1024L to 4096L,
            V0213Logic.parseContentRange("bytes 1024-4095/4096"),
        )
        assertEquals(
            1024L to -1L,
            V0213Logic.parseContentRange("bytes 1024-2047/*"),
        )
        assertNull(V0213Logic.parseContentRange(null))
        assertNull(V0213Logic.parseContentRange("garbage"))
    }

    @Test
    fun resumeDecisionMatrix() {
        val d = V0213Logic.ResumeDecision::class.java
        // 206 起点对齐 -> 真续传追加
        assertEquals(
            V0213Logic.ResumeDecision.APPEND,
            V0213Logic.resumeDecision(206, "bytes 100-999/1000", 100),
        )
        // 200 服务器忽略 Range -> 从头（须提示，不假装续传）
        assertEquals(
            V0213Logic.ResumeDecision.RESTART,
            V0213Logic.resumeDecision(200, null, 100),
        )
        // 206 起点错位 -> 失败，不拼错文件
        assertEquals(
            V0213Logic.ResumeDecision.FAIL,
            V0213Logic.resumeDecision(206, "bytes 0-999/1000", 100),
        )
        assertEquals(
            V0213Logic.ResumeDecision.FAIL,
            V0213Logic.resumeDecision(206, null, 100),
        )
        assertEquals(
            V0213Logic.ResumeDecision.FAIL,
            V0213Logic.resumeDecision(416, null, 100),
        )
        // 首次下载 offset=0
        assertEquals(
            V0213Logic.ResumeDecision.APPEND,
            V0213Logic.resumeDecision(200, null, 0),
        )
        assertTrue(d.isEnum)
    }

    @Test
    fun pausedLabelShowsPausedAndProgress() {
        val label = V0213Logic.pausedLabel(1024 * 1024, 4 * 1024 * 1024)
        assertTrue(label.startsWith("已暂停"))
        assertTrue(label.contains("点按继续"))
        assertTrue(V0213Logic.pausedLabel(512, -1).startsWith("已暂停"))
    }

    @Test
    fun downloadPauseWiringInMainActivity() {
        val src = mainSrc()
        if (src.isEmpty()) return
        assertTrue(src.contains("pauseDownload"))
        assertTrue(src.contains("resumeDownload"))
        assertTrue(src.contains("runHttpDownload"))
        assertTrue(src.contains("\"PAUSED\""))
        assertTrue(src.contains("DownloadNotifier.INSTANCE.paused"))
        // 点按不再是取消
        assertTrue(!src.contains("\"取消下载\".equals(action)) cancelDownload(d);\n        else if (\"打开\""))
    }
}
