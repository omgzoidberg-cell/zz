package com.diga.gecko.core;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.WebExtension;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 内置扩展桥（assets/diga-bridge）：广告域名拦截 + 整页翻译文本通道。
 *
 * <p>扩展侧 background.js 用 {@code browser.runtime.connectNative("diga_bridge")}
 * 连入，本类在安装成功后 {@code extension.setMessageDelegate(delegate, "diga_bridge")}
 * 接住 port。所有指令都经这条 native port 以 JSON 消息下发，协议见
 * assets/diga-bridge/background.js 头部注释。
 *
 * <p>用法：
 * <pre>
 * BridgeExtension bridge = BridgeExtension.install(runtime, listener);
 * bridge.sendAdblockConfig(enabled, domains, allowlist); // 可在 ready 前调用，会缓存
 * bridge.requestExtract(currentUrl);                      // 结果走 listener.onSegments
 * bridge.applyTranslations(currentUrl, items);            // items: [{id, text}]
 * bridge.restore(currentUrl);
 * </pre>
 *
 * <p>tabKey 传当前页完整 URL 最准（background 按 URL 精确匹配 content），
 * 只传 host 也可（同 host 多标签时取可见/最近的那个）。
 *
 * <p>线程：公开方法任意线程可调；Listener 回调统一切到主线程。
 * 所有异常只走 {@link Listener#onBridgeError(String)}，不向外抛。
 */
public final class BridgeExtension {

    /** 扩展 id，与 manifest.json 的 browser_specific_settings.gecko.id 一致。 */
    public static final String EXTENSION_ID = "diga-bridge@diga.local";
    /** nativeMessaging 应用名，background.js connectNative 的参数。 */
    public static final String NATIVE_APP = "diga_bridge";
    /** 内置扩展在 assets 中的位置（installBuiltIn 的 resource URI）。 */
    public static final String BUILTIN_URI = "resource://android/assets/diga-bridge/";

    /** 域名数不超过此值时一条消息直发，超过则分片下发。 */
    private static final int ADBLOCK_DIRECT_LIMIT = 3000;
    /** 分片大小：约 2000 域名/片，单条消息几十 KB。 */
    private static final int ADBLOCK_CHUNK_SIZE = 2000;
    /** extract 等待 segments 的超时。 */
    private static final long EXTRACT_TIMEOUT_MS = 10_000;

    public interface Listener {
        /** 页面文本段回传。items: [{id, text, top}]，id 供 applyTranslations 填回。 */
        void onSegments(String tabKey, JSONArray items);

        /**
         * 带视口高度的版本（供可见区优先排序，top 与之比较）。
         * 默认转发到 {@link #onSegments(String, JSONArray)}，需要高度时重写本方法。
         */
        default void onSegments(String tabKey, JSONArray items, int viewportHeight) {
            onSegments(tabKey, items);
        }

        /** native port 已连通（每次重连都会再回调，此时广告配置已自动重推）。 */
        void onBridgeReady();

        /** 安装失败、指令无目标页面、extract 超时等。只记日志即可，不要弹窗。 */
        void onBridgeError(String message);

        /** 桥接定位日志（安装版本/content 注册/填回数）。只记日志。 */
        default void onBridgeLog(String message) {}

        /**
         * v0.2.10 下拉刷新内部滚动状态：触点下容器还能否往上滚。
         * url 为上报页面地址，供原生侧核对 host 与手势时间窗。
         */
        default void onPullScrollState(String url, boolean canScrollUp) {}
    }

    private final Listener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Object lock = new Object();
    private final AtomicLong nextReqId = new AtomicLong(1);
    /** reqId -> tabKey，segments 回来时对应回请求方。 */
    private final Map<Long, String> pendingExtracts = new HashMap<>();

    private GeckoRuntime runtime;
    private WebExtension extension;
    private WebExtension.Port port;
    private boolean shutdown;

    // 最近一次广告配置缓存：ready 前下发先存着，port 连通/重连时自动推送。
    private boolean hasAdblockConfig;
    private boolean adblockEnabled;
    private List<String> adblockDomains;
    private List<String> adblockAllowlist;

    private BridgeExtension(Listener listener) {
        this.listener = listener;
    }

    /**
     * 安装内置扩展并接 native port。立即返回实例，安装是异步的；
     * 就绪看 {@link Listener#onBridgeReady()}，失败看 onBridgeError。
     */
    public static BridgeExtension install(GeckoRuntime runtime, Listener listener) {
        BridgeExtension bridge = new BridgeExtension(listener);
        bridge.doInstall(runtime);
        return bridge;
    }

    /** 桥未就绪时重试安装（点翻译时调用，避免一次失败永久不可用）。 */
    public void retryInstall() {
        if (isReady() || runtime == null) return;
        reportLog("桥未就绪，重试安装内置扩展");
        doInstall(runtime);
    }

    private void doInstall(GeckoRuntime runtime) {
        this.runtime = runtime;
        try {
            // v0.2.7：所有 GeckoResult 链加 exceptionally 兜底，
            // 未捕获异常不再以 UncaughtException 冒泡崩 App。
            runtime.getWebExtensionController().installBuiltIn(BUILTIN_URI)
                    .accept(this::onInstalled, error -> {
                        // 已安装过（如 App 更新后 profile 里已有旧版）时
                        // installBuiltIn 可能失败，退到 ensureBuiltIn：
                        // 未装则装、已装且 manifest version 变化则更新。
                        try {
                            runtime.getWebExtensionController()
                                    .ensureBuiltIn(BUILTIN_URI, EXTENSION_ID)
                                    .accept(this::onInstalled,
                                            e2 -> reportError("内置扩展安装失败: " + describe(e2)
                                                    + "（installBuiltIn: " + describe(error) + ")"))
                                    .exceptionally(e2 -> {
                                        reportError("内置扩展安装异常: " + describe(e2));
                                        return null;
                                    });
                        } catch (Throwable t) {
                            reportError("内置扩展安装失败: " + describe(t));
                        }
                    })
                    .exceptionally(error -> {
                        reportError("内置扩展安装异常: " + describe(error));
                        return null;
                    });
        } catch (Throwable t) {
            reportError("内置扩展安装失败: " + describe(t));
        }
    }

    private void onInstalled(WebExtension ext) {
        reportLog("内置扩展已安装 id=" + ext.id
                + " version=" + (ext.metaData != null ? ext.metaData.version : "?")
                + " enabled=" + (ext.metaData != null && ext.metaData.enabled));
        synchronized (lock) {
            if (shutdown) return;
            extension = ext;
        }
        try {
            ext.setMessageDelegate(new WebExtension.MessageDelegate() {
                @Override
                public void onConnect(WebExtension.Port newPort) {
                    onNativePortConnected(newPort);
                }

                @Override
                public GeckoResult<Object> onMessage(String nativeApp, Object message,
                                                     WebExtension.MessageSender sender) {
                    // 本桥只用长连接 port；一次性 sendNativeMessage 不处理。
                    return null;
                }
            }, NATIVE_APP);
        } catch (Throwable t) {
            reportError("setMessageDelegate 失败: " + describe(t));
        }
    }

    private void onNativePortConnected(WebExtension.Port newPort) {
        synchronized (lock) {
            if (shutdown) {
                try { newPort.disconnect(); } catch (Throwable ignored) {}
                return;
            }
            port = newPort;
        }
        try {
            newPort.setDelegate(new WebExtension.PortDelegate() {
                @Override
                public void onPortMessage(Object message, WebExtension.Port p) {
                    handlePortMessage(message);
                }

                @Override
                public void onDisconnect(WebExtension.Port p) {
                    synchronized (lock) {
                        if (port == p) port = null;
                    }
                    // background 会自动重连，连上后走 onConnect 重推配置。
                }
            });
        } catch (Throwable t) {
            reportError("port.setDelegate 失败: " + describe(t));
            return;
        }
        // 先重推缓存的广告配置，再通知 ready，保证 ready 后拦截已生效。
        pushCachedAdblockConfig();
        mainHandler.post(() -> {
            try { listener.onBridgeReady(); } catch (Throwable ignored) {}
        });
    }

    /** native port 是否已连通。 */
    public boolean isReady() {
        synchronized (lock) {
            return port != null;
        }
    }

    /** 断开 port 并停止接收回调（不卸载扩展）。 */
    public void shutdown() {
        WebExtension.Port p;
        synchronized (lock) {
            shutdown = true;
            p = port;
            port = null;
            pendingExtracts.clear();
        }
        if (p != null) {
            try { p.disconnect(); } catch (Throwable ignored) {}
        }
    }

    // ------------------------------------------------------------ 广告配置

    /**
     * 下发广告拦截配置。domains/allowlist 为小写无尾点域名集合
     * （后缀匹配，语义同 z 的 AdBlock.isBlocked）。
     * 集合可达上万条：小集合一条消息直发，大集合自动分片
     * （begin/chunk/commit，background 在 commit 时原子替换）。
     * port 未连通时先缓存，连通后自动推送；重连也会重推。
     */
    public void sendAdblockConfig(boolean enabled, Collection<String> domains,
                                  Collection<String> allowlist) {
        synchronized (lock) {
            hasAdblockConfig = true;
            adblockEnabled = enabled;
            adblockDomains = domains == null ? null : new ArrayList<>(domains);
            adblockAllowlist = allowlist == null ? null : new ArrayList<>(allowlist);
        }
        pushCachedAdblockConfig();
    }

    private void pushCachedAdblockConfig() {
        boolean enabled;
        List<String> domains;
        List<String> allowlist;
        synchronized (lock) {
            if (!hasAdblockConfig || port == null) return;
            enabled = adblockEnabled;
            domains = adblockDomains;
            allowlist = adblockAllowlist;
        }
        try {
            JSONArray allowArray = new JSONArray();
            if (allowlist != null) {
                for (String d : allowlist) allowArray.put(d);
            }
            int total = domains == null ? 0 : domains.size();
            if (total <= ADBLOCK_DIRECT_LIMIT) {
                JSONArray domainArray = new JSONArray();
                if (domains != null) {
                    for (String d : domains) domainArray.put(d);
                }
                post(new JSONObject()
                        .put("type", "adblock")
                        .put("enabled", enabled)
                        .put("domains", domainArray)
                        .put("allowlist", allowArray));
            } else {
                post(new JSONObject()
                        .put("type", "adblock_begin")
                        .put("enabled", enabled)
                        .put("total", total)
                        .put("allowlist", allowArray));
                for (int from = 0; from < total; from += ADBLOCK_CHUNK_SIZE) {
                    JSONArray chunk = new JSONArray();
                    int to = Math.min(total, from + ADBLOCK_CHUNK_SIZE);
                    for (int i = from; i < to; i++) chunk.put(domains.get(i));
                    post(new JSONObject()
                            .put("type", "adblock_chunk")
                            .put("domains", chunk));
                }
                post(new JSONObject().put("type", "adblock_commit"));
            }
        } catch (Throwable t) {
            reportError("广告配置下发失败: " + describe(t));
        }
    }

    // ------------------------------------------------------------ 翻译指令

    /**
     * 请求提取 tabKey 页面的可见文本段，结果走
     * {@link Listener#onSegments(String, JSONArray, int)}。
     * 无匹配页面或 10 秒无回传走 onBridgeError。
     */
    public void requestExtract(String tabKey) {
        long reqId = nextReqId.getAndIncrement();
        synchronized (lock) {
            pendingExtracts.put(reqId, tabKey);
        }
        mainHandler.postDelayed(() -> {
            boolean timedOut;
            synchronized (lock) {
                timedOut = pendingExtracts.remove(reqId) != null;
            }
            if (timedOut) {
                reportError("extract 超时（" + EXTRACT_TIMEOUT_MS / 1000 + "s）: tabKey=" + tabKey);
            }
        }, EXTRACT_TIMEOUT_MS);
        try {
            post(new JSONObject()
                    .put("type", "extract")
                    .put("reqId", reqId)
                    .put("tabKey", tabKey));
        } catch (Throwable t) {
            synchronized (lock) {
                pendingExtracts.remove(reqId);
            }
            reportError("extract 下发失败: " + describe(t));
        }
    }

    /** 把译文填回页面。items: [{id, text}]，id 来自 onSegments。 */
    public void applyTranslations(String tabKey, JSONArray items) {
        try {
            post(new JSONObject()
                    .put("type", "apply")
                    .put("tabKey", tabKey)
                    .put("items", items == null ? new JSONArray() : items));
        } catch (Throwable t) {
            reportError("apply 下发失败: " + describe(t));
        }
    }

    /** 还原 tabKey 页面原文并清除已翻标记。 */
    public void restore(String tabKey) {
        try {
            post(new JSONObject()
                    .put("type", "restore")
                    .put("tabKey", tabKey));
        } catch (Throwable t) {
            reportError("restore 下发失败: " + describe(t));
        }
    }

    // ------------------------------------------------------------ 内部

    private void post(JSONObject message) {
        WebExtension.Port p;
        synchronized (lock) {
            p = port;
        }
        if (p == null) {
            // extract/apply/restore 在未就绪时直接报错，让调用方知道没发出去；
            // 广告配置走缓存重推，不报错（push 前已判 port 非空，
            // 竞态下断开则等重连重推即可）。
            String type = message.optString("type");
            if (!type.startsWith("adblock")) {
                if ("extract".equals(type)) {
                    long reqId = message.optLong("reqId", -1);
                    synchronized (lock) {
                        pendingExtracts.remove(reqId);
                    }
                }
                reportError("桥未就绪，" + type + " 未下发: tabKey="
                        + message.optString("tabKey"));
            }
            return;
        }
        p.postMessage(message);
    }

    private void handlePortMessage(Object message) {
        try {
            if (!(message instanceof JSONObject)) return;
            JSONObject json = (JSONObject) message;
            String type = json.optString("type");
            switch (type) {
                case "hello":
                    // background 每次连上都会发；配置重推已在 onConnect 做过，
                    // 这里再推一次无害（覆盖 delegate 注册晚于连接的时序）。
                    reportLog("native port 已连通 hello v"
                            + json.optInt("version", 0));
                    pushCachedAdblockConfig();
                    break;
                case "log":
                    reportLog(json.optString("message", ""));
                    break;
                case "pull-scroll-state": {
                    // content 在 touchstart/scroll 时上报；只转发可见页，
                    // 后台标签的滚动不该影响当前页下拉判定。
                    if (!json.optBoolean("visible", true)) break;
                    final String pullUrl = json.optString("url", "");
                    final boolean canUp =
                            json.optBoolean("canScrollUp", false);
                    mainHandler.post(() -> {
                        try {
                            listener.onPullScrollState(pullUrl, canUp);
                        } catch (Throwable ignored) {}
                    });
                    break;
                }
                case "applied":
                    reportLog("译文已填回 " + json.optInt("count", 0) + " 段");
                    break;
                case "segments": {
                    long reqId = json.optLong("reqId", -1);
                    String tabKey;
                    synchronized (lock) {
                        tabKey = pendingExtracts.remove(reqId);
                    }
                    if (tabKey == null) tabKey = json.optString("tabKey", null);
                    JSONArray items = json.optJSONArray("items");
                    if (items == null) items = new JSONArray();
                    int viewportHeight = json.optInt("viewportHeight", 0);
                    final String finalTabKey = tabKey;
                    final JSONArray finalItems = items;
                    mainHandler.post(() -> {
                        try {
                            listener.onSegments(finalTabKey, finalItems, viewportHeight);
                        } catch (Throwable ignored) {}
                    });
                    break;
                }
                case "error": {
                    long reqId = json.optLong("reqId", -1);
                    if (reqId >= 0) {
                        synchronized (lock) {
                            pendingExtracts.remove(reqId);
                        }
                    }
                    reportError(json.optString("op", "?") + " 失败: "
                            + json.optString("message", "未知错误")
                            + " (tabKey=" + json.optString("tabKey") + ")");
                    break;
                }
                default:
                    break;
            }
        } catch (Throwable t) {
            reportError("处理桥消息失败: " + describe(t));
        }
    }

    private void reportLog(String message) {
        mainHandler.post(() -> {
            try { listener.onBridgeLog(message); } catch (Throwable ignored) {}
        });
    }

    private void reportError(String message) {
        mainHandler.post(() -> {
            try { listener.onBridgeError(message); } catch (Throwable ignored) {}
        });
    }

    private static String describe(Throwable t) {
        if (t == null) return "null";
        String msg = t.getMessage();
        return t.getClass().getSimpleName() + (msg == null ? "" : ": " + msg);
    }
}
