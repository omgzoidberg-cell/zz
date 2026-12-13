package com.diga.gecko

import com.diga.gecko.core.V0216Logic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File

class V0216LogicTest {

    private fun src(path: String): String = listOf(
        File(path),
        File(System.getProperty("user.home"), "workspace/diga-gecko/$path"),
    ).firstOrNull { it.exists() }?.readText() ?: ""

    private fun mainSrc(): String =
        src("app/src/main/java/com/diga/gecko/MainActivity.java")

    private fun qrSrc(): String =
        src("app/src/main/java/com/diga/gecko/QrScannerActivity.java")

    @Test
    fun qrPageNoHintButtonsRaised() {
        assertFalse(V0216Logic.QR_HINT_VISIBLE)
        // 按钮离底有呼吸空间，不贴底；消息气泡在按钮上方
        assertTrue(V0216Logic.QR_BUTTON_BOTTOM_MARGIN_DP >= 48)
        assertTrue(
            V0216Logic.QR_MESSAGE_BOTTOM_MARGIN_DP >
                V0216Logic.QR_BUTTON_BOTTOM_MARGIN_DP,
        )
        val qr = qrSrc()
        assertFalse(qr.contains("把二维码对准画面"))
        assertFalse(qr.contains("hintView"))
        assertTrue(qr.contains("QR_BUTTON_BOTTOM_MARGIN_DP"))
        // 扫码/相册/取消行为保留
        assertTrue(qr.contains("从相册选择"))
        assertTrue(qr.contains("RESULT_CANCELED"))
        assertTrue(qr.contains("BarcodeScanning"))
    }

    @Test
    fun settingsNoLogOrUploadTest() {
        assertFalse(V0216Logic.settingsShowsEntry("日志"))
        assertFalse(V0216Logic.settingsShowsEntry("上传自测"))
        assertTrue(V0216Logic.settingsShowsEntry("缓存占用"))
        val main = mainSrc()
        val settings = main.substringAfter("private void showSettingsPage()")
            .substringBefore("private void showTextZoomDialog")
        assertFalse(settings.contains("viaRow(\"日志\""))
        assertFalse(settings.contains("viaRow(\"上传自测\""))
        // 日志后台保留：长按版本号调取 + 日志记录本身未删
        assertTrue(settings.contains("setOnLongClickListener"))
        assertTrue(main.contains("private void refreshLog()"))
        // 上传修复逻辑不动
        assertTrue(main.contains("copyUploadsThenConfirm"))
    }

    @Test
    fun dragTargetAndMove() {
        // 网格宽 400、格高 100、4 列、8 个站
        assertEquals(0, V0216Logic.dragTargetIndex(10f, 10f, 400, 100, 8))
        assertEquals(1, V0216Logic.dragTargetIndex(150f, 10f, 400, 100, 8))
        assertEquals(3, V0216Logic.dragTargetIndex(399f, 10f, 400, 100, 8))
        assertEquals(4, V0216Logic.dragTargetIndex(10f, 150f, 400, 100, 8))
        assertEquals(7, V0216Logic.dragTargetIndex(399f, 999f, 400, 100, 8))
        assertEquals(0, V0216Logic.dragTargetIndex(-50f, -50f, 400, 100, 8))
        assertEquals(-1, V0216Logic.dragTargetIndex(10f, 10f, 400, 100, 0))
        assertEquals(-1, V0216Logic.dragTargetIndex(10f, 10f, 0, 100, 8))

        val ids = listOf("a", "b", "c", "d", "e")
        assertEquals(
            listOf("b", "c", "d", "a", "e"),
            V0216Logic.moveItem(ids, 0, 3),
        )
        assertEquals(
            listOf("a", "e", "b", "c", "d"),
            V0216Logic.moveItem(ids, 4, 1),
        )
        assertEquals(ids, V0216Logic.moveItem(ids, 2, 2))
        assertEquals(ids, V0216Logic.moveItem(ids, -1, 2))
        assertEquals(ids, V0216Logic.moveItem(ids, 0, 99))
        // 原地松手不算拖动（打开编辑），明显位移才算
        assertFalse(V0216Logic.isDragMove(5f, 5f))
        assertTrue(V0216Logic.isDragMove(60f, 0f))
        assertTrue(V0216Logic.isDragMove(0f, -60f))
    }

    @Test
    fun dragWiringAndPersistence() {
        val main = mainSrc()
        assertTrue(main.contains("finishShortcutDrag"))
        assertTrue(main.contains("dragTargetIndex"))
        assertTrue(main.contains("moveItem(shortcuts"))
        assertTrue(main.contains("requestDisallowInterceptTouchEvent(true)"))
        // 顺序靠 shortcuts 列表顺序落盘（BrowserStore 数组序）
        val store = src("app/src/main/java/com/diga/gecko/data/BrowserStore.kt")
        assertTrue(store.contains("\"shortcuts\""))
        // 短按打开、长按原地松手编辑保留
        assertTrue(main.contains("cell.setOnClickListener(v -> navigate(sc.getUrl()))"))
        assertTrue(main.contains("editShortcut(sc)"))
    }

    @Test
    fun resumeActionMatrix() {
        val none = V0216Logic.ResumeAction.NONE
        val reattach = V0216Logic.ResumeAction.REATTACH_SURFACE
        val reload = V0216Logic.ResumeAction.RELOAD_PAGE
        // 主页不处理
        assertEquals(none, V0216Logic.resumeAction(true, true, true, true, 999_999))
        // 短暂切回绑定正常：不动，不刷新丢状态
        assertEquals(none, V0216Logic.resumeAction(false, true, true, true, 5_000))
        // 后台久：重挂 surface
        assertEquals(
            reattach,
            V0216Logic.resumeAction(false, true, true, true, 60_000),
        )
        // 绑定错位：即使短暂也重挂
        assertEquals(
            reattach,
            V0216Logic.resumeAction(false, true, true, false, 1_000),
        )
        // session 没了/已关：重建加载
        assertEquals(reload, V0216Logic.resumeAction(false, false, false, false, 1_000))
        assertEquals(reload, V0216Logic.resumeAction(false, true, false, true, 1_000))
    }

    @Test
    fun blackFrameDetection() {
        val black = IntArray(25) { 0xFF000000.toInt() }
        assertTrue(V0216Logic.isBlackFrame(black))
        // 深色网页背景（非纯黑）不误判
        val darkPage = IntArray(25) { 0xFF1C1C1E.toInt() }
        assertFalse(V0216Logic.isBlackFrame(darkPage))
        // 正常页面
        val page = IntArray(25) { 0xFFFFFFFF.toInt() }
        assertFalse(V0216Logic.isBlackFrame(page))
        // 一半黑一半白不算黑屏
        val half = IntArray(25) { if (it < 12) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        assertFalse(V0216Logic.isBlackFrame(half))
        assertFalse(V0216Logic.isBlackFrame(IntArray(0)))

        // 像素采样：渲染黑帧/深色帧离屏采样判定一致
        fun sampled(color: Int): IntArray {
            val img = BufferedImage(100, 100, BufferedImage.TYPE_INT_ARGB)
            val g = img.createGraphics()
            g.color = java.awt.Color(color, true)
            g.fillRect(0, 0, 100, 100)
            g.dispose()
            val out = IntArray(25)
            var i = 0
            for (gy in 0 until 5) for (gx in 0 until 5) {
                out[i++] = img.getRGB((gx * 2 + 1) * 10, (gy * 2 + 1) * 10)
            }
            return out
        }
        assertTrue(V0216Logic.isBlackFrame(sampled(0xFF000000.toInt())))
        assertFalse(V0216Logic.isBlackFrame(sampled(0xFF242428.toInt())))

        // 兜底 reload 只在确证全黑+同页+前台时
        assertTrue(V0216Logic.shouldFallbackReload(true, true, true))
        assertFalse(V0216Logic.shouldFallbackReload(false, true, true))
        assertFalse(V0216Logic.shouldFallbackReload(true, false, true))
        assertFalse(V0216Logic.shouldFallbackReload(true, true, false))
    }

    @Test
    fun resumeWiring() {
        val main = mainSrc()
        assertTrue(main.contains("recoverWebSurface(backgroundMs)"))
        assertTrue(main.contains("requestNewSurface()"))
        assertTrue(main.contains("capturePixels()"))
        assertTrue(main.contains("[resume]"))
        assertTrue(main.contains("pausedAtMs = SystemClock.elapsedRealtime()"))
        // 版本号
        assertTrue(main.contains("VERSION = \"0.2.21\""))
    }
}
