"use strict";
/*
 * Diga Bridge background（MV2）。
 *
 * 职责：
 * 1) 广告拦截：webRequest.onBeforeRequest blocking，按 App 下发的域名集合
 *    拦截子资源请求（不拦 main_frame）。匹配语义与 z 的 core/AdBlock.kt
 *    一致：后缀匹配（逐级剥子域查 Set）、只查含点的候选、IP 字面量不拦、
 *    allowlist 同时对请求域名和页面域名生效。
 * 2) 翻译桥：content script 与 App（native port）之间转发
 *    extract / segments / apply / restore。
 *
 * 与 App 的通道：browser.runtime.connectNative("diga_bridge")。
 * App 侧 WebExtension.setMessageDelegate(delegate, "diga_bridge")。
 * 断线自动重连；每次连上发 {type:"hello"}，App 收到后会重推广告配置
 * （background 重启后集合为空，靠这次重推恢复）。
 *
 * 与 content 的通道：content 用 runtime.connect({name:"diga-content"})
 * 连入并注册自己的 url/host/可见状态。App 下发指令时带 tabKey
 * （当前页完整 URL 优先，也可只给 host），这里按 tabKey 选目标 content：
 * URL 精确匹配 > host 匹配且可见 > host 匹配最近注册。reqId 原样透传，
 * App 靠 reqId 把 segments 对应回请求方。
 */

var NATIVE_NAME = "diga_bridge";
var PROTOCOL_VERSION = 2;

// ---------------------------------------------------------------- 广告拦截

var adblockEnabled = false;
var adblockDomains = new Set();
var adblockAllowlist = new Set();
// 分片下发暂存：begin -> chunk* -> commit 时原子替换上面的集合，
// 避免下发途中用半份列表拦截。
var pendingAdblock = null;

function normalizeHost(host) {
  if (!host) return null;
  var h = String(host).trim().toLowerCase();
  if (!h) return null;
  if (h.charAt(0) === "[") {
    var end = h.indexOf("]");
    if (end > 0) h = h.substring(1, end);
  } else {
    var colon = h.indexOf(":");
    if (colon > 0 && h.indexOf(":", colon + 1) < 0) h = h.substring(0, colon);
  }
  if (h.charAt(h.length - 1) === ".") h = h.substring(0, h.length - 1);
  return h || null;
}

function isIpLiteral(host) {
  if (host.indexOf(":") >= 0) return true; // IPv6
  var parts = host.split(".");
  if (parts.length !== 4) return false;
  for (var i = 0; i < 4; i++) {
    var p = parts[i];
    if (!p || p.length > 3 || !/^\d+$/.test(p)) return false;
    if (parseInt(p, 10) > 255) return false;
  }
  return true;
}

// 后缀匹配：host 等于集合中域名，或以「.域名」结尾。集合须为小写无尾点。
function matchesDomain(host, domains) {
  var normalized = normalizeHost(host);
  if (!normalized || domains.size === 0) return false;
  if (isIpLiteral(normalized)) return false;
  var candidate = normalized;
  // 只查含点的候选：避免集合里混入单标签（如 "net"）误伤所有 .net。
  while (candidate.indexOf(".") >= 0) {
    if (domains.has(candidate)) return true;
    candidate = candidate.substring(candidate.indexOf(".") + 1);
  }
  return false;
}

function hostOf(url) {
  if (!url) return null;
  try {
    return new URL(url).hostname || null;
  } catch (e) {
    return null;
  }
}

function toDomainSet(list) {
  var set = new Set();
  if (Array.isArray(list)) {
    for (var i = 0; i < list.length; i++) {
      var d = normalizeHost(list[i]);
      if (d) set.add(d);
    }
  }
  return set;
}

function applyAdblockConfig(enabled, domains, allowlist) {
  adblockEnabled = !!enabled;
  adblockDomains = toDomainSet(domains);
  adblockAllowlist = toDomainSet(allowlist);
  pendingAdblock = null;
}

browser.webRequest.onBeforeRequest.addListener(
  function (details) {
    if (!adblockEnabled || adblockDomains.size === 0) return {};
    // 主文档永不拦截（用户主动打开的页面）；子框架等子资源照常拦。
    if (details.type === "main_frame") return {};
    var requestHost = hostOf(details.url);
    if (!matchesDomain(requestHost, adblockDomains)) return {};
    if (adblockAllowlist.size > 0) {
      if (matchesDomain(requestHost, adblockAllowlist)) return {};
      // 页面域名在 allowlist 里时整站放行（「对某站点关闭拦截」）。
      var pageHost =
        hostOf(details.documentUrl) || hostOf(details.originUrl);
      if (matchesDomain(pageHost, adblockAllowlist)) return {};
    }
    return { cancel: true };
  },
  { urls: ["<all_urls>"] },
  ["blocking"]
);

// ---------------------------------------------------------------- native 通道

var nativePort = null;
var reconnectDelayMs = 1000;
var reconnectTimer = null;

function sendToNative(message) {
  if (!nativePort) return false;
  try {
    nativePort.postMessage(message);
    return true;
  } catch (e) {
    return false;
  }
}

function scheduleReconnect() {
  if (reconnectTimer !== null) return;
  reconnectTimer = setTimeout(function () {
    reconnectTimer = null;
    connectNative();
  }, reconnectDelayMs);
  // 退避上限 30s：App 还没 setMessageDelegate / 扩展进程刚起时别忙等。
  reconnectDelayMs = Math.min(reconnectDelayMs * 2, 30000);
}

function connectNative() {
  var port;
  try {
    port = browser.runtime.connectNative(NATIVE_NAME);
  } catch (e) {
    scheduleReconnect();
    return;
  }
  nativePort = port;
  port.onMessage.addListener(function (message) {
    reconnectDelayMs = 1000;
    handleNativeMessage(message || {});
  });
  port.onDisconnect.addListener(function () {
    if (nativePort === port) nativePort = null;
    scheduleReconnect();
  });
  // hello 触发 App 重推广告配置（首次连接时 App 也可能还没下发过）。
  sendToNative({ type: "hello", version: PROTOCOL_VERSION });
}

function handleNativeMessage(message) {
  switch (message.type) {
    case "adblock":
      // 小集合直发：{type:"adblock", enabled, domains:[...], allowlist:[...]}
      applyAdblockConfig(message.enabled, message.domains, message.allowlist);
      break;
    case "adblock_begin":
      // 大集合分片：begin（带 enabled/allowlist/total）-> chunk* -> commit。
      // 单条 native 消息装几万域名可能有几 MB，分片把每条压在几十 KB。
      pendingAdblock = {
        enabled: !!message.enabled,
        allowlist: message.allowlist,
        domains: [],
      };
      break;
    case "adblock_chunk":
      if (pendingAdblock && Array.isArray(message.domains)) {
        for (var i = 0; i < message.domains.length; i++) {
          pendingAdblock.domains.push(message.domains[i]);
        }
      }
      break;
    case "adblock_commit":
      if (pendingAdblock) {
        applyAdblockConfig(
          pendingAdblock.enabled,
          pendingAdblock.domains,
          pendingAdblock.allowlist
        );
      }
      break;
    case "extract":
    case "apply":
    case "restore":
      forwardToContent(message);
      break;
    default:
      // 未知消息忽略，不回错（向前兼容 App 新指令）。
      break;
  }
}

// ---------------------------------------------------------------- content 通道

// port -> {url, host, visible, seq}；seq 为注册/更新序号，越大越新。
var contentPorts = new Map();
var contentSeq = 0;

browser.runtime.onConnect.addListener(function (port) {
  if (port.name !== "diga-content") return;
  var info = { url: "", host: "", visible: false, seq: 0 };
  contentPorts.set(port, info);
  port.onMessage.addListener(function (message) {
    if (!message) return;
    if (message.type === "register") {
      var isNew = !info.url;
      info.url = message.url || "";
      info.host = normalizeHost(message.host) || hostOf(info.url) || "";
      info.visible = !!message.visible;
      info.seq = ++contentSeq;
      if (isNew) {
        sendToNative({ type: "log", message: "content 已注册 host=" + info.host +
          " 页面数=" + contentPorts.size });
      }
    } else if (message.type === "segments" || message.type === "error" ||
               message.type === "applied" ||
               message.type === "pull-scroll-state") {
      // content 回传原样转发给 App（reqId/tabKey 已由 content 带回）。
      sendToNative(message);
    }
  });
  port.onDisconnect.addListener(function () {
    contentPorts.delete(port);
  });
});

// 按 tabKey 选目标 content port。tabKey 可为完整 URL 或 host。
function pickContentPort(tabKey) {
  if (!tabKey || contentPorts.size === 0) return null;
  var key = String(tabKey);
  var keyHost = normalizeHost(hostOf(key) || key);
  var best = null;
  var bestScore = -1;
  contentPorts.forEach(function (info, port) {
    var score = -1;
    if (info.url && info.url === key) {
      score = 3000000 + info.seq;
    } else if (keyHost && info.host === keyHost) {
      score = (info.visible ? 2000000 : 1000000) + info.seq;
    }
    if (score > bestScore) {
      bestScore = score;
      best = port;
    }
  });
  return best;
}

function forwardToContent(message) {
  var port = pickContentPort(message.tabKey);
  if (!port) {
    sendToNative({
      type: "error",
      op: message.type,
      reqId: message.reqId != null ? message.reqId : null,
      tabKey: message.tabKey || null,
      message: "no-content-tab: 没有匹配 tabKey 的页面（页面未加载完或非 http/https 页）",
    });
    return;
  }
  try {
    port.postMessage(message);
    if (message.type === "extract") {
      sendToNative({ type: "log", message: "extract 已转发到页面 tabKey=" +
        (message.tabKey || "") });
    }
  } catch (e) {
    contentPorts.delete(port);
    sendToNative({
      type: "error",
      op: message.type,
      reqId: message.reqId != null ? message.reqId : null,
      tabKey: message.tabKey || null,
      message: "content-port-dead: " + (e && e.message ? e.message : e),
    });
  }
}

connectNative();
