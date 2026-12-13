package com.diga.gecko

import com.diga.gecko.core.V022Logic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V022LogicTest {

    @Test
    fun tabCountLabel() {
        assertEquals("1", V022Logic.tabCountLabel(1))
        assertEquals("9", V022Logic.tabCountLabel(9))
        assertEquals("99", V022Logic.tabCountLabel(99))
        assertEquals("99+", V022Logic.tabCountLabel(100))
        assertEquals("1", V022Logic.tabCountLabel(0))
    }

    @Test
    fun downloadCancelDeleteRules() {
        assertTrue(V022Logic.canCancelDownload("RUNNING"))
        assertFalse(V022Logic.canCancelDownload("DONE"))
        assertFalse(V022Logic.canCancelDownload("FAILED"))
        assertTrue(V022Logic.canDeleteDownload("RUNNING"))
        assertTrue(V022Logic.canDeleteDownload("DONE"))
        assertTrue(V022Logic.canDeleteDownload("FAILED"))
        assertFalse(V022Logic.canDeleteDownload(null))
        assertTrue(V022Logic.isCancelledError("下载已取消"))
        assertFalse(V022Logic.isCancelledError("连接超时"))
        assertFalse(V022Logic.isCancelledError(null))
    }

    @Test
    fun faviconBackoffAndCacheName() {
        val now = 1_000_000_000L
        assertTrue(V022Logic.faviconRetryAllowed(0, now))
        assertFalse(V022Logic.faviconRetryAllowed(now - 60_000, now))
        assertTrue(V022Logic.faviconRetryAllowed(now - 31L * 60 * 1000, now))
        assertEquals("www.google.com.png",
            V022Logic.faviconCacheFileName("WWW.Google.COM"))
        assertEquals("a_b.example.png",
            V022Logic.faviconCacheFileName("a/b.example"))
    }

    @Test
    fun darkPaletteAndRemap() {
        assertEquals(0xFFFFFFFF.toInt(), V022Logic.bgColor(false))
        assertEquals(0xFF000000.toInt(), V022Logic.bgColor(true))
        assertEquals(0xFF007AFF.toInt(), V022Logic.accentColor(false))
        assertEquals(0xFF0A84FF.toInt(), V022Logic.accentColor(true))
        // 浅→深 / 深→浅映射
        assertEquals(V022Logic.bgColor(true),
            V022Logic.remapColor(V022Logic.bgColor(false), true))
        assertEquals(V022Logic.fgColor(false),
            V022Logic.remapColor(V022Logic.fgColor(true), false))
        assertEquals(V022Logic.fieldColor(true),
            V022Logic.remapColor(V022Logic.fieldColor(false), true))
        // 非调色板颜色不改（如 VPN 悬浮绿）
        assertNull(V022Logic.remapColor(0xFF34C759.toInt(), true))
        assertNull(V022Logic.remapColor(0xFF34C759.toInt(), false))
    }
}
