package com.diga.gecko.core

/**
 * v0.2.7 纯逻辑：GeckoSession 生命周期状态机 + 弹窗新窗口判定。
 *
 * 真机崩溃根因（v0.2.6 日志）：视频站弹窗/跳转触发
 * NavigationDelegate.onNewSession，旧实现走 newTab()——里面
 * ensureSession() 已经 session.open(runtime) 并 loadUri，然后把这个
 * 已打开的 session 返回给 Gecko。Gecko 要求 onNewSession 返回的
 * 必须是未打开的新实例（它要自己 open 并绑定 window），于是
 * AssertionError: Must use an unopened GeckoSession instance，
 * 经 GeckoResult 以 UncaughtException 冒泡整 App 闪退。
 * 与媒体服务无关（v0.2.6 的媒体降级保留）。
 *
 * 修复后的生命周期：
 * - 普通标签（新建/恢复/切换）：createSession 只建不 open，
 *   ensureSession 负责 open（已 open 不重复 open）。
 * - 弹窗标签（onNewSession）：createSession 建好后标记
 *   handedToGecko，把未打开的实例返回给 Gecko，由 Gecko open
 *   并加载 uri；我们绝不 open、绝不 loadUri（window.open() 后
 *   JS 还可能改 location，自己 load 会打架）。ensureSession 对
 *   handed 的 session 不 open，避免和 Gecko 的 open 撞车。
 * - 关闭标签：close 后引用置空，禁止复用已关闭实例。
 * - session 崩溃（onCrash）：引用置空，下次 ensure 建全新实例。
 */
object V027Logic {

    /** session 生命周期状态（Tab 侧镜像，isOpen 以 Gecko 为准）。 */
    enum class SessionState {
        /** 还没有 session（恢复标签未点开）。 */
        NONE,

        /** 已创建未打开，归我们 open（普通标签）。 */
        UNOPENED_OURS,

        /** 已创建未打开，已交给 Gecko 由它 open（弹窗标签）。 */
        UNOPENED_HANDED,

        /** 已打开（我们或 Gecko 打开的）。 */
        OPEN,

        /** 已关闭，引用必须置空、禁止复用。 */
        CLOSED,
    }

    /**
     * 由 (有无 session, 是否交给 Gecko, Gecko 报告的 isOpen,
     * 是否已关闭) 推导状态。closed 优先：关闭后 isOpen 为 false，
     * 不能误判成可重新 open 的 UNOPENED。
     */
    fun sessionState(
        hasSession: Boolean,
        handedToGecko: Boolean,
        isOpen: Boolean,
        closed: Boolean,
    ): SessionState = when {
        !hasSession -> SessionState.NONE
        closed -> SessionState.CLOSED
        isOpen -> SessionState.OPEN
        handedToGecko -> SessionState.UNOPENED_HANDED
        else -> SessionState.UNOPENED_OURS
    }

    /** ensureSession 是否应该由我们 open：只有归我们的未打开实例。 */
    fun shouldOpenOurselves(state: SessionState): Boolean =
        state == SessionState.UNOPENED_OURS

    /** ensureSession 是否需要先创建：没有实例，或旧实例已关闭。 */
    fun shouldCreate(state: SessionState): Boolean =
        state == SessionState.NONE || state == SessionState.CLOSED

    /**
     * onNewSession 返回前校验：只能返回未打开、未关闭的新实例。
     * 已打开的返回去必崩（本次根因），已关闭的同样不行。
     */
    fun canReturnToGecko(state: SessionState): Boolean =
        state == SessionState.UNOPENED_OURS ||
            state == SessionState.UNOPENED_HANDED

    /** 弹窗新窗口策略。 */
    enum class PopupDecision {
        /** 开新标签（未打开 session 交 Gecko），并切换过去。 */
        OPEN_NEW_TAB,

        /** 拦截：返回 null 给 Gecko，窗口不开。 */
        DENY,
    }

    /**
     * 弹窗判定：http/https 与 about:blank（window.open() 先开空白
     * 再由 JS 跳转）开新标签；uri 为 null 同 about:blank 处理；
     * 其余 scheme（intent:/tel:/market: 等）拦截不崩——这类链接
     * 走 onLoadRequest 交系统，不该经新窗口再开一个标签。
     */
    fun popupDecision(uri: String?): PopupDecision {
        val u = uri?.trim()?.lowercase().orEmpty()
        return when {
            u.isEmpty() -> PopupDecision.OPEN_NEW_TAB
            u == "about:blank" -> PopupDecision.OPEN_NEW_TAB
            u.startsWith("http://") || u.startsWith("https://") ->
                PopupDecision.OPEN_NEW_TAB
            else -> PopupDecision.DENY
        }
    }

    /** 弹窗标签初始 URL：null/空白按 about:blank 记，等 Gecko/JS 跳转。 */
    fun popupInitialUrl(uri: String?): String =
        uri?.trim()?.takeIf { it.isNotEmpty() } ?: "about:blank"

    /**
     * 主页快捷方式黑屏判定（v0.2.7 追加）：navigate 前必须校准
     * GeckoView 挂的 session 与当前标签 session 是否同一个。
     * 旧 navigate 只 loadUri 不 setSession，view 上若还挂着别的
     * session（弹窗下一帧挂载竞态/崩溃恢复/切标签回主页等），
     * 页面在后台 session 里加载，屏幕上是旧 session 的黑面。
     */
    fun navigateNeedsSetSession(
        viewHasSession: Boolean,
        sameSession: Boolean,
    ): Boolean = !viewHasSession || !sameSession

    /**
     * 主页覆盖时 GeckoView 用 INVISIBLE 而非 GONE：GONE 会销毁
     * SurfaceView 的 surface，重新 VISIBLE 同帧 loadUri 时首帧
     * 画到未就绪的 surface 上，页面已加载却黑屏（滑一下/转屏
     * 才恢复）。INVISIBLE 保留 surface 与布局，主页层在上盖住。
     */
    const val HOME_HIDES_GECKO_WITH_INVISIBLE = true

    /**
     * showWeb 时用 coverUntilFirstPaint 盖住首帧前的黑面，
     * 盖色跟随当前主题背景（浅色白/深色黑），避免深色残留或
     * 浅色下闪黑。颜色由调用方传 V022Logic.bgColor(dark)。
     */
    const val COVER_UNTIL_FIRST_PAINT = true
}
