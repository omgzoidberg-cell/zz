"use strict";
/*
 * Diga Bridge content script（顶层 frame，document_idle 注入）。
 *
 * 翻译文本提取/填回/还原，思路与 z 的 BrowserScreen.kt 翻译脚本一致：
 * TreeWalker 收集文本节点、记录原文、已翻节点打标记、补翻只收新节点、
 * 单次上限 300 段、带 top 供 App 做可见区优先排序。
 * 与 z 的差异：额外跳过 CODE/PRE、translate="no" 区域和不可见节点
 * （display:none / visibility:hidden / hidden），z 只按标签过滤。
 *
 * 协议（经 background 转发，reqId/tabKey 原样带回）：
 *   收 {type:"extract", reqId, tabKey}
 *   回 {type:"segments", reqId, tabKey, url, viewportHeight,
 *       items:[{id, text, top}]}
 *   收 {type:"apply", tabKey, items:[{id, text}]}   填回并标记已翻
 *   收 {type:"restore", tabKey}                     还原原文并清标记
 *   发 {type:"pull-scroll-state", url, host, visible, canScrollUp}
 *       touchstart/scroll 时上报触点下容器还能否上滚（v0.2.10）
 * id 是本页节点表下标，在页面生命周期内稳定；页面跳转后 content 重注入，
 * 节点表清零。一直翻译名单由 App 判断后下发 extract，这里不管。
 */

(function () {
  var MAX_ITEMS = 300;
  var SKIP_TAGS = {
    SCRIPT: true, STYLE: true, NOSCRIPT: true, TEXTAREA: true,
    INPUT: true, CODE: true, PRE: true, SVG: true, MATH: true,
  };

  var nodes = []; // id -> Text 节点
  var originals = []; // id -> 原文
  var done = {}; // id -> true（已填入与原文不同的译文）

  var port = null;
  try {
    port = browser.runtime.connect({ name: "diga-content" });
  } catch (e) {
    return; // 扩展上下文已失效（扩展重载等），本页不再提供翻译
  }

  function register() {
    try {
      port.postMessage({
        type: "register",
        url: location.href,
        host: location.hostname,
        visible: document.visibilityState === "visible",
      });
    } catch (e) {
      /* port 已断，忽略 */
    }
  }

  // SPA 路由变化后 url/host 可能变，重新注册让 background 路由准确。
  var lastHref = location.href;
  function registerIfUrlChanged() {
    if (location.href !== lastHref) {
      lastHref = location.href;
      register();
    }
  }
  // ---- v0.2.10 下拉刷新内部滚动上报 ----
  // 聊天类页面外层固定高度、记录在内部 overflow 容器里滚，原生侧
  // 只看外层 scrollY 会把翻记录误判成下拉刷新。这里在 touchstart
  // 沿触点目标祖先找可滚动容器，上报「还能往上滚」；滚动中值变化
  // 时再报（滚到顶变 false，原生侧重置下拉起点须再拉满才刷新）。
  // 判定语义与 core/V0210Logic.containerCanScrollUp 一致。
  // 局限：只注入顶层 frame，跨域 iframe 内部滚动测不到。
  var lastTouchTarget = null;
  var lastPullCanUp = null;
  function containerCanScrollUp(el) {
    if (!el || el.nodeType !== 1) return false;
    if (el.scrollHeight <= el.clientHeight + 1) return false;
    var overflowY = "";
    try {
      overflowY = window.getComputedStyle(el).overflowY || "";
    } catch (e) {
      return false;
    }
    if (overflowY !== "auto" && overflowY !== "scroll" &&
        overflowY !== "overlay") {
      return false;
    }
    return el.scrollTop > 1;
  }
  function pullCanScrollUpFrom(target) {
    var el = target && target.nodeType === 1 ? target
      : (target && target.parentElement);
    while (el && el !== document.documentElement) {
      if (containerCanScrollUp(el)) return true;
      el = el.parentElement;
    }
    // 文档滚动元素也算：普通长页没滚到顶时同样不该下拉刷新
    var root = document.scrollingElement || document.documentElement;
    return !!(root && root.scrollTop > 1 &&
      root.scrollHeight > root.clientHeight + 1);
  }
  function reportPullScrollState(force) {
    if (!lastTouchTarget) return;
    var canUp = pullCanScrollUpFrom(lastTouchTarget);
    if (!force && canUp === lastPullCanUp) return;
    lastPullCanUp = canUp;
    try {
      port.postMessage({
        type: "pull-scroll-state",
        url: location.href,
        host: location.hostname,
        visible: document.visibilityState === "visible",
        canScrollUp: canUp,
      });
    } catch (e) {
      /* port 已断，忽略 */
    }
  }
  document.addEventListener("touchstart", function (event) {
    lastTouchTarget = event.target;
    lastPullCanUp = null;
    reportPullScrollState(true);
  }, { capture: true, passive: true });
  document.addEventListener("scroll", function () {
    reportPullScrollState(false);
  }, { capture: true, passive: true });

  document.addEventListener("visibilitychange", register);
  window.addEventListener("pageshow", register);
  window.addEventListener("popstate", registerIfUrlChanged);
  window.addEventListener("hashchange", registerIfUrlChanged);
  register();

  function isVisibleTextNode(node, styleCache) {
    var el = node.parentElement;
    if (!el) return false;
    // 向上查最近的几个祖先：hidden / translate=no / display:none 直接跳过。
    // 样式结果按元素缓存，一次提取内同一父元素只算一次。
    var depth = 0;
    while (el && depth < 6) {
      if (el.hidden) return false;
      if (el.getAttribute && el.getAttribute("translate") === "no") return false;
      var cached = styleCache.get(el);
      if (cached === undefined) {
        var style = window.getComputedStyle(el);
        cached = style.display !== "none" && style.visibility !== "hidden";
        styleCache.set(el, cached);
      }
      if (!cached) return false;
      el = el.parentElement;
      depth++;
    }
    return true;
  }

  function extract() {
    var items = [];
    if (!document.body) return items;
    var styleCache = new Map();
    var walker = document.createTreeWalker(
      document.body,
      NodeFilter.SHOW_TEXT
    );
    var node;
    while ((node = walker.nextNode())) {
      var text = node.nodeValue;
      if (!text || text.trim().length <= 1) continue;
      var parent = node.parentElement;
      if (!parent || SKIP_TAGS[parent.tagName]) continue;
      if (parent.isContentEditable) continue;
      var id = nodes.indexOf(node);
      if (id >= 0 && done[id]) continue; // 已翻段落不重复请求
      if (!isVisibleTextNode(node, styleCache)) continue;
      if (id < 0) {
        id = nodes.length;
        nodes.push(node);
        originals.push(text);
      } else {
        // 未翻完的节点内容可能已被页面改过，以当前文本为原文。
        originals[id] = text;
      }
      var top = 1e9;
      try {
        top = parent.getBoundingClientRect().top;
      } catch (e) {
        /* 保持 1e9，排序时排最后 */
      }
      items.push({ id: id, text: text, top: top });
      if (items.length >= MAX_ITEMS) break;
    }
    return items;
  }

  function apply(items) {
    var applied = 0;
    if (!Array.isArray(items)) return applied;
    for (var i = 0; i < items.length; i++) {
      var item = items[i];
      if (!item || typeof item.id !== "number") continue;
      var node = nodes[item.id];
      if (!node) continue;
      var text = item.text == null ? "" : String(item.text);
      node.nodeValue = text;
      applied++;
      // 译文与原文不同才标记已翻；相同（翻译失败回退原文）下次补翻重试。
      if (text !== originals[item.id]) done[item.id] = true;
    }
    return applied;
  }

  function restore() {
    for (var i = 0; i < nodes.length; i++) {
      if (originals[i] !== undefined && nodes[i]) {
        nodes[i].nodeValue = originals[i];
      }
    }
    done = {};
  }

  port.onMessage.addListener(function (message) {
    if (!message) return;
    registerIfUrlChanged();
    try {
      if (message.type === "extract") {
        port.postMessage({
          type: "segments",
          reqId: message.reqId != null ? message.reqId : null,
          tabKey: message.tabKey || null,
          url: location.href,
          viewportHeight: window.innerHeight || 800,
          items: extract(),
        });
      } else if (message.type === "apply") {
        port.postMessage({
          type: "applied",
          tabKey: message.tabKey || null,
          count: apply(message.items),
        });
      } else if (message.type === "restore") {
        restore();
      }
    } catch (e) {
      try {
        port.postMessage({
          type: "error",
          op: message.type,
          reqId: message.reqId != null ? message.reqId : null,
          tabKey: message.tabKey || null,
          message: "content-error: " + (e && e.message ? e.message : e),
        });
      } catch (ignored) {
        /* port 已断 */
      }
    }
  });
})();
