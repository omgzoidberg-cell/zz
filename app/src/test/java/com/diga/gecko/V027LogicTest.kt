package com.diga.gecko

import com.diga.gecko.core.V027Logic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class V027LogicTest {

    /** session 状态机：无/未打开归我们/未打开交 Gecko/已打开/已关闭。 */
    @Test
    fun sessionStateMachine() {
        assertEquals(V027Logic.SessionState.NONE,
            V027Logic.sessionState(false, false, false, false))
        assertEquals(V027Logic.SessionState.UNOPENED_OURS,
            V027Logic.sessionState(true, false, false, false))
        assertEquals(V027Logic.SessionState.UNOPENED_HANDED,
            V027Logic.sessionState(true, true, false, false))
        assertEquals(V027Logic.SessionState.OPEN,
            V027Logic.sessionState(true, false, true, false))
        assertEquals(V027Logic.SessionState.OPEN,
            V027Logic.sessionState(true, true, true, false))
        // 已关闭优先于 isOpen=false，不能误判成可重新 open
        assertEquals(V027Logic.SessionState.CLOSED,
            V027Logic.sessionState(true, false, false, true))
        assertEquals(V027Logic.SessionState.CLOSED,
            V027Logic.sessionState(true, true, false, true))
    }

    /** 只有归我们的未打开实例由 ensureSession open；弹窗交 Gecko。 */
    @Test
    fun shouldOpenOnlyOurs() {
        assertTrue(V027Logic.shouldOpenOurselves(
            V027Logic.SessionState.UNOPENED_OURS))
        assertFalse(V027Logic.shouldOpenOurselves(
            V027Logic.SessionState.UNOPENED_HANDED))
        assertFalse(V027Logic.shouldOpenOurselves(
            V027Logic.SessionState.OPEN))
        assertFalse(V027Logic.shouldOpenOurselves(
            V027Logic.SessionState.NONE))
        assertFalse(V027Logic.shouldOpenOurselves(
            V027Logic.SessionState.CLOSED))
    }

    /** 无实例或旧实例已关闭时才创建新实例，禁止复用已关闭的。 */
    @Test
    fun shouldCreateWhenNoneOrClosed() {
        assertTrue(V027Logic.shouldCreate(V027Logic.SessionState.NONE))
        assertTrue(V027Logic.shouldCreate(V027Logic.SessionState.CLOSED))
        assertFalse(V027Logic.shouldCreate(
            V027Logic.SessionState.UNOPENED_OURS))
        assertFalse(V027Logic.shouldCreate(
            V027Logic.SessionState.UNOPENED_HANDED))
        assertFalse(V027Logic.shouldCreate(V027Logic.SessionState.OPEN))
    }

    /**
     * onNewSession 只能返回未打开实例——已打开的返回 Gecko 必崩
     * （v0.2.6 真机 AssertionError 根因），已关闭的同样不行。
     */
    @Test
    fun canReturnToGeckoOnlyUnopened() {
        assertTrue(V027Logic.canReturnToGecko(
            V027Logic.SessionState.UNOPENED_OURS))
        assertTrue(V027Logic.canReturnToGecko(
            V027Logic.SessionState.UNOPENED_HANDED))
        assertFalse(V027Logic.canReturnToGecko(
            V027Logic.SessionState.OPEN))
        assertFalse(V027Logic.canReturnToGecko(
            V027Logic.SessionState.CLOSED))
        assertFalse(V027Logic.canReturnToGecko(
            V027Logic.SessionState.NONE))
    }

    /** 弹窗策略：网页/about:blank 开新标签，其余 scheme 拦截。 */
    @Test
    fun popupDecision() {
        assertEquals(V027Logic.PopupDecision.OPEN_NEW_TAB,
            V027Logic.popupDecision("https://example.com/ad"))
        assertEquals(V027Logic.PopupDecision.OPEN_NEW_TAB,
            V027Logic.popupDecision("http://example.com/"))
        assertEquals(V027Logic.PopupDecision.OPEN_NEW_TAB,
            V027Logic.popupDecision("about:blank"))
        assertEquals(V027Logic.PopupDecision.OPEN_NEW_TAB,
            V027Logic.popupDecision(null))
        assertEquals(V027Logic.PopupDecision.OPEN_NEW_TAB,
            V027Logic.popupDecision("  "))
        assertEquals(V027Logic.PopupDecision.DENY,
            V027Logic.popupDecision("intent://scan#Intent;scheme=zxing;end"))
        assertEquals(V027Logic.PopupDecision.DENY,
            V027Logic.popupDecision("tel:10086"))
        assertEquals(V027Logic.PopupDecision.DENY,
            V027Logic.popupDecision("market://details?id=x"))
        assertEquals("about:blank", V027Logic.popupInitialUrl(null))
        assertEquals("about:blank", V027Logic.popupInitialUrl(" "))
        assertEquals("https://example.com/",
            V027Logic.popupInitialUrl(" https://example.com/ "))
    }

    /** 主页快捷方式黑屏：navigate 前校准 view 挂的 session。 */
    @Test
    fun navigateSetSessionCalibration() {
        // view 没挂 session -> 必须挂当前标签的
        assertTrue(V027Logic.navigateNeedsSetSession(false, false))
        // view 挂的是别的 session -> 必须换（旧版黑屏根因之一）
        assertTrue(V027Logic.navigateNeedsSetSession(true, false))
        // 已挂当前标签 session -> 不用重复挂
        assertFalse(V027Logic.navigateNeedsSetSession(true, true))
        // 主页覆盖用 INVISIBLE 保 surface、showWeb 盖首帧
        assertTrue(V027Logic.HOME_HIDES_GECKO_WITH_INVISIBLE)
        assertTrue(V027Logic.COVER_UNTIL_FIRST_PAINT)
    }
}
