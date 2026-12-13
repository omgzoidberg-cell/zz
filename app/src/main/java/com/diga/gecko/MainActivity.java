package com.diga.gecko;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.database.Cursor;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.diga.gecko.core.AdBlock;
import com.diga.gecko.core.AutoTranslateLogic;
import com.diga.gecko.core.BoxVpnService;
import com.diga.gecko.core.BridgeExtension;
import com.diga.gecko.core.ConnectionStatus;
import com.diga.gecko.core.DownloadLogic;
import com.diga.gecko.core.DownloadManager;
import com.diga.gecko.core.DownloadNotifier;
import com.diga.gecko.core.DownloadSpeedLogic;
import com.diga.gecko.core.ProxyHttp;
import com.diga.gecko.core.ProxyManager;
import com.diga.gecko.core.ProxyRoute;
import com.diga.gecko.core.ProxyScope;
import com.diga.gecko.core.ProxySide;
import com.diga.gecko.core.QrContent;
import com.diga.gecko.core.QrContentLogic;
import com.diga.gecko.core.QrEncoder;
import com.diga.gecko.core.ServiceState;
import com.diga.gecko.core.DownloadSpeedTracker;
import com.diga.gecko.core.FaviconLogic;
import com.diga.gecko.core.NodeEditLogic;
import com.diga.gecko.core.TranslateLogic;
import com.diga.gecko.core.UrlNormalizer;
import com.diga.gecko.core.UserAgentPreset;
import com.diga.gecko.core.V022Logic;
import com.diga.gecko.core.V023Logic;
import com.diga.gecko.core.V024Logic;
import com.diga.gecko.core.V025Logic;
import com.diga.gecko.core.V026Logic;
import com.diga.gecko.core.V027Logic;
import com.diga.gecko.core.V028Logic;
import com.diga.gecko.core.V029Logic;
import com.diga.gecko.core.V0210Logic;
import com.diga.gecko.core.V0211Logic;
import com.diga.gecko.core.V0212Logic;
import com.diga.gecko.core.V0213Logic;
import com.diga.gecko.core.V0214Logic;
import com.diga.gecko.core.V0215Logic;
import com.diga.gecko.core.V0216Logic;
import com.diga.gecko.core.V0217Logic;
import com.diga.gecko.core.V0218Logic;
import com.diga.gecko.core.V0220Logic;
import com.diga.gecko.core.BtManager;
import com.diga.gecko.core.V0221Logic;
import com.diga.gecko.core.V0222Logic;
import com.diga.gecko.core.CoreController;
import com.diga.gecko.data.Bookmark;
import com.diga.gecko.data.BrowserDataLogic;
import com.diga.gecko.data.BrowserSettings;
import com.diga.gecko.data.BrowserState;
import com.diga.gecko.data.BrowserStore;
import com.diga.gecko.data.DownloadRecord;
import com.diga.gecko.data.ExportImport;
import com.diga.gecko.data.HistoryEntry;
import com.diga.gecko.data.HomeShortcut;
import com.diga.gecko.data.NodeProfile;
import com.diga.gecko.data.NodeStore;
import com.diga.gecko.data.RouteMode;
import com.diga.gecko.data.SafeFiles;
import com.diga.gecko.data.SearchEngine;
import com.diga.gecko.data.TabRecord;

import org.json.JSONArray;
import org.json.JSONObject;
import org.mozilla.geckoview.AllowOrDeny;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoRuntimeSettings;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoSessionSettings;
import org.mozilla.geckoview.GeckoView;
import org.mozilla.geckoview.MediaSession;
import org.mozilla.geckoview.StorageController;
import org.mozilla.geckoview.WebRequestError;
import org.mozilla.geckoview.WebResponse;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 火狐版（zz）v0.2.21：GeckoView 引擎 + sing-box 单范围代理。
 * Gecko prefs 静态指向固定本地 mixed 端口（无认证 SOCKS5，
 * 远程 DNS），内核常驻：关=direct、仅浏览器=浏览器走节点、
 * 全局系统=TUN 走节点且浏览器被接管（fail-closed）。
 * 翻译/广告拦截经内置扩展桥（BridgeExtension），App 自发请求统一走
 * ProxyRoute.Socks(mixedPort)，内核挂了自然失败，绝不直连回退。
 */
public class MainActivity extends Activity {

    private static final int BLUE = 0xFF007AFF;
    private static final int GRAY = 0xFF8E8E93;
    private static final int DIVIDER = 0xFFE5E5EA;
    private static final int REQ_VPN = 42;
    private static final int REQ_QR = 43;
    private static final int REQ_FILE = 44;
    private static final int REQ_CAMERA = 45;
    private static final int REQ_WALLPAPER = 46;
    private static final int REQ_EXPORT = 47;
    private static final int REQ_IMPORT = 48;
    private static final int REQ_EXPORT_BOOKMARKS = 49;
    private static final int REQ_IMPORT_BOOKMARKS = 50;
    private static final int REQ_WEB_PERM = 51;
    private static final int REQ_NOTIFY = 52;
    private static final int REQ_TORRENT = 53;
    /** 设置版本号行点按打开的 GitHub Releases（下载新版）。 */
    static final String GITHUB_RELEASES_URL =
            "https://github.com/omgzoidberg-cell/zz/releases";
    private static final String HOME = "https://www.google.com/";
    private static final String VERSION = "0.2.23";

    private ProxyManager proxy;
    private final BtManager btManager = new BtManager();
    private BrowserStore browserStore;
    // v0.2.17 数据防丢：保存串行队列+合并最新快照，
    // 不再每存一次起一线程乱序写盘
    private final java.util.concurrent.ExecutorService saveExecutor =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "browser-save");
                t.setDaemon(true);
                return t;
            });
    private final java.util.concurrent.atomic.AtomicReference<BrowserState>
            pendingSaveState =
            new java.util.concurrent.atomic.AtomicReference<>();
    private final java.util.concurrent.atomic.AtomicBoolean saveQueued =
            new java.util.concurrent.atomic.AtomicBoolean(false);
    private long lastDownloadPersistMs = 0L;
    private GeckoRuntime runtime;
    private BridgeExtension bridge;
    private boolean bridgeReady = false;

    // 浏览器数据（Java 侧可变镜像，save 时组装 BrowserState）
    private final List<Bookmark> bookmarks = new ArrayList<>();
    private final List<HistoryEntry> history = new ArrayList<>();
    private BrowserSettings settings = new BrowserSettings(
            SearchEngine.GOOGLE, false, "ANDROID", 100, true, 0,
            new ArrayList<>(), 0, "", "", new ArrayList<>(), new ArrayList<>(),
            true, -1f, 0.75f, true, -1f, 0.62f, true,
            new java.util.HashMap<>(), true,
            true, V0214Logic.WALLPAPER_MODE_BING, "", "", 0);
    private final List<DownloadRecord> downloads = new ArrayList<>();
    private final Map<String, DownloadSpeedTracker> speedTrackers = new ConcurrentHashMap<>();
    private List<HomeShortcut> shortcuts = new ArrayList<>();
    private final List<TabRecord> recentlyClosed = new ArrayList<>();

    private static class Tab {
        String id = UUID.randomUUID().toString();
        GeckoSession session;
        // v0.2.7：弹窗标签的 session 已交给 Gecko 由它 open，
        // 我们绝不能再 open/loadUri（已打开实例返回 Gecko 必崩，
        // 见 V027Logic）。关闭/崩溃后随 session 一起重置。
        boolean sessionHandedToGecko;
        String url = HOME;
        String title = "Google";
        boolean canBack;
        boolean canForward;
        boolean incognito;
        boolean home = true;
        boolean translated;
        boolean translating;
        MediaSession mediaSession;
        boolean mediaPlaying;
        int scrollY; // 下拉刷新判顶（ScrollDelegate 回调）
    }

    private final List<Tab> tabs = new ArrayList<>();
    private int activeTab = 0;

    // 页面容器
    private FrameLayout root;
    private LinearLayout browserPage;
    private FrameLayout contentFrame;
    private GeckoView geckoView;
    private FrameLayout homePage;
    private ImageView wallpaperView;
    private View wallpaperScrim;
    private Bitmap wallpaperBitmap;
    private boolean wallpaperFetchBusy = false;
    private String cacheSizeLabel = "计算中…";
    private LinearLayout homeContent;
    private LinearLayout listPage;
    private LinearLayout listHeader;
    private ScrollView listScroll;
    private LinearLayout listContent;
    private LinearLayout listFooter;
    private String currentListKind = "";
    private ScrollView logPage;
    private TextView logText;
    private LinearLayout errorPage;
    private TextView errorText;
    private EditText addressBar;
    private TextView starButton;
    // v0.2.15 顶部标签栏 + 地址弹出层 + 全屏壁纸栏样式
    private LinearLayout topBar;
    private LinearLayout bottomBar;
    private HorizontalScrollView tabStripScroll;
    private LinearLayout tabStrip;
    private TextView menuButton;
    private final List<TextView> bottomIcons = new ArrayList<>();
    private FrameLayout addressOverlay;
    private TextView securityLabel;
    private boolean addressOpen = false;
    private int insetLeftPx = 0;
    private int insetTopPx = 0;
    private int insetRightPx = 0;
    private int insetBottomPx = 0;
    private LinearLayout suggestBox;
    private ProgressBar progress;
    private LinearLayout findBar;
    private EditText findInput;
    private TextView translateFab;
    private TextView vpnFab;
    // 下载取消/删除：已删 id 防线程回写复活，外部流可关流取消
    private final Set<String> deletedDownloadIds = ConcurrentHashMap.newKeySet();
    private final Set<String> cancelledDownloadIds = ConcurrentHashMap.newKeySet();
    // v0.2.13 下载暂停：外部流靠关流打断，HTTP 靠 DownloadManager.pause
    private final Set<String> pausedDownloadIds = ConcurrentHashMap.newKeySet();
    private final Map<String, InputStream> externalDownloadStreams =
            new ConcurrentHashMap<>();
    // favicon：内存缓存 + 抓取中/失败退避
    private final Map<String, Bitmap> faviconCache = new ConcurrentHashMap<>();
    private final Set<String> faviconInFlight = ConcurrentHashMap.newKeySet();
    private final Map<String, Long> faviconFailAt = new ConcurrentHashMap<>();
    private TextView edgeHint;
    private TextView pullRefreshHint;
    // v0.2.10 下拉刷新内部滚动状态：扩展桥上报触点下容器还能否上滚。
    // 手势状态放字段里，桥回调到达时能重置下拉起点（滚到顶后须再拉满）。
    private boolean pullTracking = false;
    private float pullStartX = 0f;
    private float pullStartY = 0f;
    private float pullLastMoveY = 0f;
    private long pullGestureStartMs = 0L;
    private boolean pullInnerCanScrollUp = false;
    private long pullInnerReportAtMs = 0L;
    private String pullInnerReportUrl = "";

    private final StringBuilder appLog = new StringBuilder();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int lastRevoke = 0;
    private boolean qrForNodeImport = false;
    // 自动/链式校验失败时强制展开国内/国外双选行让用户先选
    private boolean proxyAutoRowsForced = false; // 代理页扫码导入节点（v0.2.4）
    private final Set<String> expandedKeys = new HashSet<>();
    // 延迟：v0.2.20 单范围只测当前生效侧，两份状态按侧保留兼容测速路径
    private Long browserLatencyMs = null;
    private boolean browserLatencyBusy = false;
    private Long systemLatencyMs = null;
    private boolean systemLatencyBusy = false;
    // v0.2.12 延迟自动测：分侧签名+上次自动测时间，防重复测/耗电
    private String browserLatencySignature = null;
    private long browserLatencyAutoAtMs = 0L;
    private String systemLatencySignature = null;
    private long systemLatencyAutoAtMs = 0L;
    private boolean fullscreen = false;
    // 深色显式角色注册表（v0.2.3，替代按颜色值遍历换色）
    private final WeakHashMap<View, Integer> themeBgRoles = new WeakHashMap<>();
    private final WeakHashMap<View, Integer> themeGradientRoles = new WeakHashMap<>();
    private final WeakHashMap<TextView, Integer> themeTextRoles = new WeakHashMap<>();
    private final WeakHashMap<EditText, Boolean> themeInputs = new WeakHashMap<>();
    private final WeakHashMap<Switch, Integer> themeSwitches = new WeakHashMap<>();
    // 耗电：前台标记 + 历史落盘去抖
    private boolean foreground = false;
    // v0.2.16 回前台黑屏修复：记录进后台时刻，停留久才重挂 surface
    private long pausedAtMs = 0L;
    // v0.2.16 主页快捷网站长按拖动排序状态
    private LinearLayout homeGrid;
    private HomeShortcut dragShortcut;
    private View dragCell;
    private int dragFromIndex = -1;
    private float dragDownRawX = 0f;
    private float dragDownRawY = 0f;
    private boolean dragMoved = false;
    private boolean historySaveScheduled = false;
    private final Runnable historySaveRunnable = () -> {
        historySaveScheduled = false;
        saveBrowserData();
    };

    // 翻译缓存（落盘 translate-cache.json）
    private final LinkedHashMap<String, String> translateCache = new LinkedHashMap<>();
    private final TranslateLogic.ChannelCooldown channelCooldown =
            new TranslateLogic.ChannelCooldown(90_000);
    private final Map<String, Tab> pendingTranslate = new ConcurrentHashMap<>();
    private final Map<String, JSONArray> pendingSegments = new ConcurrentHashMap<>();

    // 广告规则（内置 + 更新落盘 ad-rules.txt）
    private Set<String> adDomains = new HashSet<>();

    // v0.2.18 无痕补漏：无痕下载记录只在内存、关无痕即清，
    // 绝不落盘；网页权限待确认回调与站点记忆
    private final Set<String> incognitoDownloadIds =
            ConcurrentHashMap.newKeySet();
    private GeckoSession.PermissionDelegate.Callback pendingAndroidPerm;
    private Runnable pendingWebPermGranted;
    private Runnable pendingWebPermDenied;
    private boolean notifyPermAsked = false;

    // 文件上传待确认
    private GeckoSession.PromptDelegate.FilePrompt pendingFilePrompt;
    private GeckoResult<GeckoSession.PromptDelegate.PromptResponse> pendingFileResult;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        proxy = new ProxyManager(this);
        browserStore = new BrowserStore(new File(getFilesDir(), "browser.json"));
        loadBrowserData();
        loadTranslateCache();
        loadAdDomains();
        lastRevoke = ServiceState.INSTANCE.getRevokeCounter().getValue();

        root = new FrameLayout(this);
        themeBg(root, V023Logic.ROLE_BG);
        applySystemBarInsets(root);
        setContentView(root);

        buildBrowserPage();
        buildListPage();
        buildLogPage();
        buildErrorPage();
        applyTheme();
        showPage(browserPage);
        refreshHome();
        updateFabs();

        // v0.2.18：浏览器开关进程重开自动恢复；恢复被阻止时提示
        if (proxy.getBrowserRestoreNote() != null) {
            toast(proxy.getBrowserRestoreNote());
        }
        boolean systemOn = proxy.getSystemEnabled();
        if (systemOn && VpnService.prepare(this) == null) {
            startVpnService();
        }
        applyCoreThen(() -> {
            initGecko();
            handleViewIntent(getIntent());
            restoreBtTasks();
        });
        maybeAutoUpdateSubscriptions();
        // v0.2.14：启动后台维护缓存（淘汰/清残留）+ 壁纸每日更新，
        // 都不在主线程、不轮询
        runCacheMaintenance();
        refreshWallpaper(false);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleViewIntent(intent);
    }

    private void handleViewIntent(Intent intent) {
        if (intent == null) return;
        // v0.2.21 点状态栏连接通知进代理页
        if (intent.getBooleanExtra(V0221Logic.EXTRA_OPEN_PROXY, false)) {
            showProxyPage();
            return;
        }
        if (intent.getBooleanExtra(BtService.EXTRA_OPEN_DOWNLOADS, false)) {
            showDownloadsPage();
            return;
        }
        if (runtime == null) return;
        Uri data = intent.getData();
        if (data != null && ("http".equals(data.getScheme())
                || "https".equals(data.getScheme()))) {
            openUrlNewTab(data.toString(), false);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        foreground = true;
        syncSessionActive();
        // v0.2.16：切后台久了回来网页区黑（标签栏还在）——
        // surface 被系统回收后 GeckoView 没重挂。按停留时长
        // 判定恢复动作，短暂切回不动页面状态。
        long backgroundMs = pausedAtMs == 0L ? 0L
                : SystemClock.elapsedRealtime() - pausedAtMs;
        pausedAtMs = 0L;
        recoverWebSurface(backgroundMs);
        handler.removeCallbacks(this::pollRevoke);
        handler.postDelayed(this::pollRevoke, V023Logic.REVOKE_POLL_MS);
    }

    @Override
    protected void onPause() {
        super.onPause();
        foreground = false;
        pausedAtMs = SystemClock.elapsedRealtime();
        // 耗电：后台停轮询、冻结当前标签（媒体播放中除外）、刷历史落盘
        handler.removeCallbacks(this::pollRevoke);
        syncSessionActive();
        if (historySaveScheduled) {
            handler.removeCallbacks(historySaveRunnable);
            historySaveScheduled = false;
        }
        persistTabs();
    }

    /** 后台标签冻结：只有当前标签（或媒体播放中）保持 active。 */
    private void syncSessionActive() {
        Tab current = currentTab();
        for (Tab t : tabs) {
            if (t.session == null) continue;
            boolean active = t.mediaPlaying || (foreground && t == current);
            try {
                t.session.setActive(active);
            } catch (Throwable ignored) {
            }
        }
    }

    /**
     * v0.2.16 回前台黑屏修复：后台停留久时 surface 可能已被
     * 系统回收，GeckoView 仍挂旧 surface 显示黑面。重绑当前
     * session + requestNewSurface 请求新 surface 重绘，不刷新；
     * 重挂后截图采样确认仍全黑才 reload 兜底。短暂切回
     * （<30s）且绑定正常时什么都不做，不丢页面状态。
     */
    private void recoverWebSurface(long backgroundMs) {
        Tab tab = currentTab();
        if (tab == null || runtime == null || geckoView == null) return;
        V0216Logic.ResumeAction action = V0216Logic.INSTANCE.resumeAction(
                tab.home,
                tab.session != null,
                tab.session != null && tab.session.isOpen(),
                geckoView.getSession() == tab.session,
                backgroundMs);
        log("[resume] action=" + action + " backgroundMs=" + backgroundMs
                + " home=" + tab.home);
        if (action == V0216Logic.ResumeAction.NONE) return;
        if (action == V0216Logic.ResumeAction.RELOAD_PAGE) {
            ensureSession(tab);
            if (tab.session == null) return;
            geckoView.setSession(tab.session);
            syncSessionActive();
            showWeb();
            String url = tab.url;
            handler.post(() -> {
                try {
                    if (tab.session != null && tab == currentTab()) {
                        tab.session.loadUri(url);
                    }
                } catch (Throwable e) {
                    log("[resume] 重建加载失败: " + e);
                }
            });
            return;
        }
        // REATTACH_SURFACE：下一帧等窗口可见/layout 后再重挂
        String tabId = tab.id;
        String url = tab.url;
        handler.post(() -> {
            if (!foreground || tab != currentTab() || tab.home
                    || tab.session == null) {
                return;
            }
            try {
                if (geckoView.getSession() != tab.session) {
                    geckoView.setSession(tab.session);
                }
                tab.session.setActive(true);
                tab.session.setFocused(true);
                geckoView.requestNewSurface();
                geckoView.invalidate();
                log("[resume] 已重挂 surface，等待重绘");
            } catch (Throwable e) {
                log("[resume] 重挂 surface 失败: " + e);
                return;
            }
            handler.postDelayed(
                    () -> checkBlackFrameAfterResume(tabId, url),
                    V0216Logic.RESUME_RELOAD_CHECK_MS);
        });
    }

    /** 重挂后截图采样：确认全黑才 reload，拿不到证据不刷新。 */
    private void checkBlackFrameAfterResume(String tabId, String url) {
        Tab tab = currentTab();
        if (!foreground || tab == null || tab.home || tab.session == null
                || !tabId.equals(tab.id)) {
            return;
        }
        try {
            geckoView.capturePixels().accept(bitmap -> {
                boolean black = false;
                if (bitmap != null && bitmap.getWidth() > 0
                        && bitmap.getHeight() > 0) {
                    int[] samples = new int[25];
                    int i = 0;
                    for (int gy = 0; gy < 5; gy++) {
                        for (int gx = 0; gx < 5; gx++) {
                            int x = Math.min(bitmap.getWidth() - 1,
                                    bitmap.getWidth() * (gx * 2 + 1) / 10);
                            int y = Math.min(bitmap.getHeight() - 1,
                                    bitmap.getHeight() * (gy * 2 + 1) / 10);
                            samples[i++] = bitmap.getPixel(x, y);
                        }
                    }
                    black = V0216Logic.INSTANCE.isBlackFrame(samples);
                }
                log("[resume] 黑帧检查 black=" + black);
                Tab now = currentTab();
                boolean same = now != null && tabId.equals(now.id)
                        && url.equals(now.url) && !now.home;
                if (V0216Logic.INSTANCE.shouldFallbackReload(
                        black, same, foreground)
                        && now.session != null) {
                    log("[resume] 仍全黑，reload 兜底");
                    now.session.reload();
                }
            }, error -> log("[resume] 黑帧检查失败，不刷新: " + error));
        } catch (Throwable e) {
            log("[resume] 黑帧检查异常，不刷新: " + e);
        }
    }

    // ------------------------------------------------------------ 数据

    private void loadBrowserData() {
        try {
            BrowserState state = browserStore.load();
            bookmarks.clear();
            bookmarks.addAll(state.getBookmarks());
            history.clear();
            history.addAll(state.getHistory());
            settings = state.getSettings();
            downloads.clear();
            for (DownloadRecord d : state.getDownloads()) {
                if ("BT".equals(d.getKind())) {
                    // BT 任务原样恢复，引擎在 restoreBtTasks 重新加入；
                    // 运行中的重启后继续下（校验已有文件）
                    downloads.add(d);
                    continue;
                }
                // v0.2.13：遗留 RUNNING 有 partial 部分 -> 已暂停可
                // 继续（点按 Range 续传）；一点没下到 -> 失败已中断。
                // PAUSED 原样恢复显示。
                long partialBytes = DownloadManager.INSTANCE
                        .partialFile(this, d.getId()).length();
                long have = Math.max(d.getDownloadedBytes(), partialBytes);
                String restored = V0213Logic.INSTANCE
                        .restoredStatus(d.getStatus(), have);
                downloads.add(restored.equals(d.getStatus()) ? d
                        : copyDownload(d, restored, have, null,
                                "FAILED".equals(restored) ? "已中断" : null,
                                0));
            }
            shortcuts = new ArrayList<>(
                    BrowserDataLogic.INSTANCE.migrateShortcuts(state.getShortcuts()));
            recentlyClosed.clear();
            recentlyClosed.addAll(state.getRecentlyClosed());
            // 恢复标签（无痕不落盘，BrowserStore 已过滤）
            for (TabRecord rec : state.getTabs()) {
                Tab tab = new Tab();
                tab.id = rec.getId();
                tab.url = rec.getUrl();
                tab.title = rec.getTitle().isEmpty() ? rec.getUrl() : rec.getTitle();
                tab.home = false;
                tabs.add(tab);
                if (rec.getId().equals(state.getActiveTabId())) {
                    activeTab = tabs.size() - 1;
                }
            }
        } catch (Throwable e) {
            log("[data] 读取浏览器数据失败：" + e.getMessage());
        }
        if (tabs.isEmpty()) {
            Tab tab = new Tab();
            tabs.add(tab);
            activeTab = 0;
        }
    }

    private DownloadRecord copyDownload(DownloadRecord d, String status,
            long downloaded, String localUri, String error, long speed) {
        return new DownloadRecord(d.getId(), d.getFileName(), d.getUrl(),
                d.getTotalBytes(), downloaded, status, d.getCreatedAt(),
                localUri != null ? localUri : d.getLocalUri(), d.getMimeType(),
                error, speed, d.getEtag(), d.getLastModified(),
                d.getKind(), d.getBtRoute(), d.getInfoHash(), d.getSaveDir());
    }

    private BrowserSettings copySettings(Boolean adBlockEnabled, Long adBlockCount,
            List<String> adAllowlist, String uaPreset, List<String> autoTranslate,
            List<String> fabHidden, Float fabX, Float fabY, Float vpnX, Float vpnY,
            Boolean darkTheme) {
        return new BrowserSettings(
                settings.getSearchEngine(),
                darkTheme != null ? darkTheme : settings.getDarkTheme(),
                uaPreset != null ? uaPreset : settings.getUserAgentPreset(),
                settings.getTextZoom(),
                adBlockEnabled != null ? adBlockEnabled : settings.getAdBlockEnabled(),
                adBlockCount != null ? adBlockCount : settings.getAdBlockCount(),
                adAllowlist != null ? adAllowlist : settings.getAdAllowlist(),
                settings.getSubscriptionAutoUpdateHours(),
                settings.getLinkdingUrl(), settings.getLinkdingTokenCipher(),
                autoTranslate != null ? autoTranslate
                        : settings.getAutoTranslateDomains(),
                fabHidden != null ? fabHidden
                        : settings.getTranslateFabHiddenDomains(),
                settings.getTranslateFabRight(),
                fabX != null ? fabX : settings.getTranslateFabXFraction(),
                fabY != null ? fabY : settings.getTranslateFabYFraction(),
                settings.getVpnFabRight(),
                vpnX != null ? vpnX : settings.getVpnFabXFraction(),
                vpnY != null ? vpnY : settings.getVpnFabYFraction(),
                settings.getLocalNodesExpanded(),
                settings.getSiteTextZoom(),
                settings.getPullRefreshEnabled(),
                settings.getWallpaperEnabled(),
                settings.getWallpaperMode(),
                settings.getWallpaperAttemptDate(),
                settings.getWallpaperDate(),
                settings.getWallpaperManualIdx());
    }

    /** 本地节点分组展开/收起（v0.2.4，持久化记住）。 */
    private void setLocalNodesExpanded(boolean expanded) {
        settings = new BrowserSettings(
                settings.getSearchEngine(), settings.getDarkTheme(),
                settings.getUserAgentPreset(), settings.getTextZoom(),
                settings.getAdBlockEnabled(), settings.getAdBlockCount(),
                settings.getAdAllowlist(),
                settings.getSubscriptionAutoUpdateHours(),
                settings.getLinkdingUrl(), settings.getLinkdingTokenCipher(),
                settings.getAutoTranslateDomains(),
                settings.getTranslateFabHiddenDomains(),
                settings.getTranslateFabRight(),
                settings.getTranslateFabXFraction(),
                settings.getTranslateFabYFraction(),
                settings.getVpnFabRight(),
                settings.getVpnFabXFraction(), settings.getVpnFabYFraction(),
                expanded, settings.getSiteTextZoom(),
                settings.getPullRefreshEnabled(),
                settings.getWallpaperEnabled(),
                settings.getWallpaperMode(),
                settings.getWallpaperAttemptDate(),
                settings.getWallpaperDate(),
                settings.getWallpaperManualIdx());
        saveBrowserData();
    }

    /** 当前浏览器数据快照（保存/导出共用；无痕不进）。 */
    private BrowserState currentBrowserState() {
        List<TabRecord> records = new ArrayList<>();
        String activeId = null;
        for (int i = 0; i < tabs.size(); i++) {
            Tab t = tabs.get(i);
            if (t.incognito) continue;
            records.add(new TabRecord(t.id, t.url, t.title, false));
            if (i == activeTab) activeId = t.id;
        }
        return new BrowserState(
                new ArrayList<>(bookmarks), new ArrayList<>(history), settings,
                records, activeId, persistableDownloads(),
                new ArrayList<>(shortcuts), new ArrayList<>(recentlyClosed));
    }

    private void saveBrowserData() {
        BrowserState state = currentBrowserState();
        // 串行队列合并：队列里已有待写时只换最新快照，
        // 写盘顺序永远与状态顺序一致（v0.2.17）
        pendingSaveState.set(state);
        if (saveQueued.compareAndSet(false, true)) {
            saveExecutor.execute(() -> {
                try {
                    BrowserState next;
                    while ((next = pendingSaveState.getAndSet(null))
                            != null) {
                        try {
                            browserStore.save(next);
                        } catch (Throwable e) {
                            log("[data] 保存失败：" + e.getMessage());
                        }
                    }
                } finally {
                    saveQueued.set(false);
                    // 收尾竞态：刚置 false 时又有新快照进来则补跑
                    if (pendingSaveState.get() != null
                            && saveQueued.compareAndSet(false, true)) {
                        saveExecutor.execute(() -> {
                            try {
                                BrowserState next;
                                while ((next = pendingSaveState
                                        .getAndSet(null)) != null) {
                                    try {
                                        browserStore.save(next);
                                    } catch (Throwable e) {
                                        log("[data] 保存失败："
                                                + e.getMessage());
                                    }
                                }
                            } finally {
                                saveQueued.set(false);
                            }
                        });
                    }
                }
            });
        }
    }

    /** v0.2.18：无痕下载记录不落盘。 */
    private List<DownloadRecord> persistableDownloads() {
        List<DownloadRecord> out = new ArrayList<>();
        for (DownloadRecord d : downloads) {
            if (!incognitoDownloadIds.contains(d.getId())) out.add(d);
        }
        return out;
    }

    private void persistTabs() {
        saveBrowserData();
    }

    private void loadTranslateCache() {
        try {
            File f = new File(getFilesDir(), "translate-cache.json");
            if (f.exists()) {
                String text = new String(Files.readAllBytes(f.toPath()),
                        StandardCharsets.UTF_8);
                synchronized (translateCache) {
                    translateCache.putAll(TranslateLogic.INSTANCE.decodeCache(text, 600));
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private void persistTranslateCache() {
        String snapshot;
        synchronized (translateCache) {
            snapshot = TranslateLogic.INSTANCE.encodeCache(
                    new LinkedHashMap<>(translateCache));
        }
        saveExecutor.execute(() -> {
            try {
                SafeFiles.INSTANCE.writeAtomic(
                        new File(getFilesDir(), "translate-cache.json"),
                        snapshot);
            } catch (Throwable ignored) {
            }
        });
    }

    private void loadAdDomains() {
        adDomains = new HashSet<>(AdBlock.INSTANCE.getBUILTIN_DOMAINS());
        try {
            File f = new File(getFilesDir(), "ad-rules.txt");
            if (f.exists()) {
                String text = new String(Files.readAllBytes(f.toPath()),
                        StandardCharsets.UTF_8);
                adDomains.addAll(AdBlock.INSTANCE.parseRuleText(text));
            }
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------ insets

    private void applySystemBarInsets(View view) {
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
        } else {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
        view.setOnApplyWindowInsetsListener((v, insets) -> {
            if (fullscreen) {
                v.setPadding(0, 0, 0, 0);
                return insets;
            }
            int left;
            int top;
            int right;
            int bottom;
            if (Build.VERSION.SDK_INT >= 30) {
                Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars()
                                | WindowInsets.Type.displayCutout());
                Insets ime = insets.getInsets(WindowInsets.Type.ime());
                left = bars.left;
                top = bars.top;
                right = bars.right;
                bottom = Math.max(bars.bottom, ime.bottom);
            } else {
                left = insets.getSystemWindowInsetLeft();
                top = insets.getSystemWindowInsetTop();
                right = insets.getSystemWindowInsetRight();
                bottom = insets.getSystemWindowInsetBottom();
                if (Build.VERSION.SDK_INT >= 28) {
                    DisplayCutout cutout = insets.getDisplayCutout();
                    if (cutout != null) {
                        left = Math.max(left, cutout.getSafeInsetLeft());
                        top = Math.max(top, cutout.getSafeInsetTop());
                        right = Math.max(right, cutout.getSafeInsetRight());
                        bottom = Math.max(bottom, cutout.getSafeInsetBottom());
                    }
                }
            }
            v.setPadding(left, top, right, bottom);
            // v0.2.15：记 insets，壁纸层负 margin 盖住系统栏区，
            // 内容仍由 padding 让位（不重演 v0.1.2 上下重叠）
            insetLeftPx = left;
            insetTopPx = top;
            insetRightPx = right;
            insetBottomPx = bottom;
            applyWallpaperMargins();
            return insets;
        });
        view.requestApplyInsets();
    }

    private void setFullscreen(boolean on) {
        // v0.2.6：视频全屏切换异常不闪退，降级记日志
        try {
            setFullscreenInternal(on);
        } catch (Throwable e) {
            log("[media] 全屏切换失败（降级）: " + e);
        }
    }

    private void setFullscreenInternal(boolean on) {
        fullscreen = on;
        View decor = getWindow().getDecorView();
        if (on) {
            decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        root.requestApplyInsets();
    }

    // ------------------------------------------------------------ Gecko

    private void initGecko() {
        if (runtime != null) return;
        try {
            File config = writeGeckoConfig();
            runtime = GeckoRuntime.create(this,
                    new GeckoRuntimeSettings.Builder()
                            .configFilePath(config.getAbsolutePath())
                            .preferredColorScheme(dark()
                                    ? GeckoRuntimeSettings.COLOR_SCHEME_DARK
                                    : GeckoRuntimeSettings.COLOR_SCHEME_LIGHT)
                            // 文字百分比缩放（v0.2.5）：关自动字号调整，
                            // 以用户选的百分比为准
                            .automaticFontSizeAdjustment(false)
                            .fontSizeFactor(V025Logic.INSTANCE
                                    .fontSizeFactor(effectiveTextZoom()))
                            .build());
            log("[gecko] runtime 已创建，代理 127.0.0.1:" + proxy.getMixedPort());
            installBridge();
            // 恢复标签：只给当前标签建 session 并加载，其余点开时再建
            Tab current = currentTab();
            ensureSession(current);
            geckoView.setSession(current.session);
            syncSessionActive();
            if (!current.home && !HOME.equals(current.url)) {
                current.session.loadUri(current.url);
                showWeb();
            } else {
                current.home = true;
                showHome();
            }
            syncAddressBar();
        } catch (Throwable e) {
            String stack = android.util.Log.getStackTraceString(e);
            log("[gecko] 初始化失败：" + stack);
            showError("火狐引擎初始化失败\n\n" + stack);
        }
    }

    private void installBridge() {
        try {
            bridge = BridgeExtension.install(runtime, new BridgeExtension.Listener() {
                @Override
                public void onBridgeReady() {
                    handler.post(() -> {
                        bridgeReady = true;
                        log("[bridge] 内置扩展已就绪");
                        pushAdblockConfig();
                    });
                }

                @Override
                public void onSegments(String tabKey, JSONArray items) {
                    onTranslateSegments(tabKey, items);
                }

                @Override
                public void onBridgeError(String message) {
                    log("[bridge] " + message);
                }

                @Override
                public void onBridgeLog(String message) {
                    log("[bridge] " + message);
                }

                @Override
                public void onPullScrollState(String url,
                        boolean canScrollUp) {
                    // v0.2.10：内部容器滚动状态。手势中从能滚变到顶
                    // （false）时把下拉起点重置到当前手指位置，须再
                    // 继续拉满触发距离松手才刷新，不会刚到顶就误刷。
                    boolean was = pullInnerCanScrollUp;
                    pullInnerCanScrollUp = canScrollUp;
                    pullInnerReportAtMs = SystemClock.uptimeMillis();
                    pullInnerReportUrl = url != null ? url : "";
                    if (pullTracking && was && !canScrollUp) {
                        pullStartY = pullLastMoveY;
                    }
                    if (canScrollUp && pullRefreshHint != null) {
                        pullRefreshHint.setVisibility(View.GONE);
                    }
                }
            });
        } catch (Throwable e) {
            log("[bridge] 安装失败，翻译/广告拦截不可用：" + e.getMessage());
        }
    }

    private void pushAdblockConfig() {
        if (bridge == null || !bridgeReady) return;
        try {
            bridge.sendAdblockConfig(settings.getAdBlockEnabled(),
                    adDomains, settings.getAdAllowlist());
        } catch (Throwable e) {
            log("[bridge] 广告配置下发失败：" + e.getMessage());
        }
    }

    private File writeGeckoConfig() throws Exception {
        File config = new File(getFilesDir(), "geckoview-config.yaml");
        // v0.2.20 去掉本机端口账密锁（真机 407 弹窗且连不上网）：
        // 回到无认证 SOCKS5 入站，socks_remote_dns 主机名交内核
        // 远程解析；failover_direct 关，代理失败绝不直连泄漏。
        String yaml = "prefs:\n"
                + "  network.proxy.type: 1\n"
                + "  network.proxy.http: \"\"\n"
                + "  network.proxy.http_port: 0\n"
                + "  network.proxy.ssl: \"\"\n"
                + "  network.proxy.ssl_port: 0\n"
                + "  network.proxy.socks: \"127.0.0.1\"\n"
                + "  network.proxy.socks_port: " + proxy.getMixedPort() + "\n"
                + "  network.proxy.socks_version: 5\n"
                + "  network.proxy.socks_remote_dns: true\n"
                + "  network.proxy.failover_direct: false\n"
                + "  network.proxy.no_proxies_on: \"\"\n"
                + "  media.peerconnection.enabled: false\n"
                + "  browser.search.defaultenginename: \"Google\"\n"
                // 网页缓存上限 300MB（v0.2.17 上调；pref 名已在
                // GeckoView 162 libxul 核实），关 smart_size
                // 否则 Gecko 按磁盘空间自适应、capacity 不生效
                + V0214Logic.INSTANCE.geckoCachePrefsYaml();
        try (FileWriter w = new FileWriter(config)) {
            w.write(yaml);
        }
        return config;
    }

    /**
     * 普通标签确保 session 可用：没有就创建，归我们 open 的未打开
     * 实例在这里 open。弹窗标签（sessionHandedToGecko）由 Gecko
     * 自己 open，这里绝不 open，避免撞车（v0.2.7，见 V027Logic）。
     */
    private void ensureSession(Tab tab) {
        if (tab == null || runtime == null) return;
        if (tab.session == null) createSession(tab);
        V027Logic.SessionState state = V027Logic.INSTANCE.sessionState(
                tab.session != null, tab.sessionHandedToGecko,
                tab.session != null && tab.session.isOpen(), false);
        if (V027Logic.INSTANCE.shouldOpenOurselves(state)) {
            tab.session.open(runtime);
        }
    }

    /** 只创建 session 并挂 delegate，不 open（open 归属见 ensureSession/onNewSession）。 */
    private void createSession(Tab tab) {
        if (tab.session != null || runtime == null) return;
        GeckoSessionSettings.Builder builder = new GeckoSessionSettings.Builder()
                .usePrivateMode(tab.incognito)
                .useTrackingProtection(settings.getAdBlockEnabled())
                .suspendMediaWhenInactive(false);
        String ua = UserAgentPreset.Companion.fromName(settings.getUserAgentPreset())
                .getFixedUa();
        if (ua != null) builder.userAgentOverride(ua);
        GeckoSession session = new GeckoSession(builder.build());
        tab.session = session;
        session.setNavigationDelegate(new GeckoSession.NavigationDelegate() {
            @Override
            public void onLocationChange(GeckoSession s, String url,
                    List<GeckoSession.PermissionDelegate.ContentPermission> perms,
                    Boolean hasUserGesture) {
                if (url == null || url.startsWith("about:")) return;
                boolean changed = !url.equals(tab.url);
                tab.url = url;
                if (changed) {
                    tab.translated = false;
                    tab.translating = false;
                }
                if (tab == currentTab() && !tab.home) {
                    syncAddressBar();
                    // 文字缩放按站记住：导航到新站切换该站比例
                    applyTextZoom();
                }
                if (!tab.incognito) {
                    recordHistory(tab);
                }
                updateFabs();
            }

            @Override
            public void onCanGoBack(GeckoSession s, boolean can) {
                tab.canBack = can;
            }

            @Override
            public void onCanGoForward(GeckoSession s, boolean can) {
                tab.canForward = can;
            }

            @Override
            public GeckoResult<GeckoSession> onNewSession(GeckoSession s, String uri) {
                // v0.2.7 根因修复：必须返回未打开的新实例给 Gecko
                // 由它 open。旧实现走 newTab() 已 open+loadUri 再
                // 返回，Gecko 抛 AssertionError 整 App 闪退。
                try {
                    return openPopupTab(uri, tab.incognito);
                } catch (Throwable e) {
                    log("[window] 新窗口处理失败，拦截弹窗: " + e);
                    return null;
                }
            }

            @Override
            public GeckoResult<AllowOrDeny> onLoadRequest(GeckoSession s,
                    LoadRequest request) {
                try {
                    String uri = request.uri;
                    // v0.2.13：只放行自家缓存里的上传自测页 file://，
                    // 其他 file:// 仍按外部链接拦截
                    // v0.2.22 网页磁力链接直接接住添加 BT 任务
                    if (uri != null && uri.startsWith("magnet:")) {
                        handler.post(() -> chooseBtRoute(
                                route -> addMagnetTask(uri, route)));
                        return GeckoResult.fromValue(AllowOrDeny.DENY);
                    }
                    boolean ownTestPage = uri != null
                            && uri.startsWith("file://")
                            && uri.contains("/upload-test.html");
                    if (uri != null && !ownTestPage
                            && !uri.startsWith("http")
                            && !uri.startsWith("about:") && !uri.startsWith("data:")) {
                        // 外部 App 链接（tel:/intent: 等）交给系统
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(uri)));
                        } catch (Exception ignored) {
                        }
                        return GeckoResult.fromValue(AllowOrDeny.DENY);
                    }
                    return GeckoResult.fromValue(AllowOrDeny.ALLOW);
                } catch (Throwable e) {
                    log("[page] onLoadRequest 失败，放行: " + e);
                    return GeckoResult.fromValue(AllowOrDeny.ALLOW);
                }
            }

            @Override
            public GeckoResult<String> onLoadError(GeckoSession s, String uri,
                    WebRequestError error) {
                try {
                    log("[resource] 加载失败 " + hostOfTab(tab, uri) + " code=" + error.code
                            + " category=" + error.category);
                } catch (Throwable ignored) {
                }
                return null;
            }
        });
        session.setProgressDelegate(new GeckoSession.ProgressDelegate() {
            @Override
            public void onPageStart(GeckoSession s, String url) {
                log("[page] start " + hostOfTab(tab, url));
                if (tab == currentTab()) progress.setVisibility(View.VISIBLE);
            }

            @Override
            public void onPageStop(GeckoSession s, boolean success) {
                log("[page] stop success=" + success + " " + hostOfTab(tab, tab.url));
                if (tab == currentTab()) progress.setVisibility(View.GONE);
                if (success) maybeAutoTranslate(tab);
            }

            @Override
            public void onProgressChange(GeckoSession s, int p) {
                if (tab == currentTab()) progress.setProgress(p);
            }
        });
        session.setContentDelegate(new GeckoSession.ContentDelegate() {
            @Override
            public void onTitleChange(GeckoSession s, String title) {
                if (title != null && !title.isEmpty()) {
                    tab.title = title;
                    if (!tab.incognito) recordHistory(tab);
                    refreshTabStrip();
                }
            }

            @Override
            public void onFullScreen(GeckoSession s, boolean fullScreen) {
                setFullscreen(fullScreen);
            }

            @Override
            public void onContextMenu(GeckoSession s, int screenX, int screenY,
                    ContextElement element) {
                showContextMenu(tab, element);
            }

            @Override
            public void onExternalResponse(GeckoSession s, WebResponse response) {
                handleExternalResponse(tab, response);
            }

            @Override
            public void onCrash(GeckoSession s) {
                log("[gecko] session crash " + hostOfTab(tab, tab.url));
                // 崩溃的实例禁止复用：置空后 ensure 建全新实例再 open
                tab.session = null;
                tab.sessionHandedToGecko = false;
                if (tab == currentTab()) {
                    try {
                        ensureSession(tab);
                        geckoView.setSession(tab.session);
                        tab.session.loadUri(tab.url);
                    } catch (Throwable e) {
                        log("[gecko] session crash 恢复失败: " + e);
                    }
                }
            }
        });
        session.setPromptDelegate(new GeckoSession.PromptDelegate() {
            @Override
            public GeckoResult<PromptResponse> onAlertPrompt(GeckoSession s,
                    AlertPrompt prompt) {
                GeckoResult<PromptResponse> result = new GeckoResult<>();
                AlertDialog.Builder b = dialogBuilder()
                        .setMessage(prompt.message)
                        .setPositiveButton("好", (d, w) ->
                                result.complete(prompt.dismiss()))
                        .setOnCancelListener(d -> result.complete(prompt.dismiss()));
                try {
                    b.show();
                } catch (Throwable e) {
                    log("[prompt] alert 对话框失败，dismiss: " + e);
                    result.complete(prompt.dismiss());
                }
                return result;
            }

            @Override
            public GeckoResult<PromptResponse> onButtonPrompt(GeckoSession s,
                    ButtonPrompt prompt) {
                GeckoResult<PromptResponse> result = new GeckoResult<>();
                AlertDialog.Builder b = dialogBuilder()
                        .setTitle(prompt.title).setMessage(prompt.message)
                        .setPositiveButton("确定", (d, w) ->
                                result.complete(prompt.confirm(
                                        ButtonPrompt.Type.POSITIVE)));
                b.setNegativeButton("取消", (d, w) ->
                        result.complete(prompt.confirm(
                                ButtonPrompt.Type.NEGATIVE)));
                b.setOnCancelListener(d -> result.complete(prompt.dismiss()));
                try {
                    b.show();
                } catch (Throwable e) {
                    log("[prompt] button 对话框失败，dismiss: " + e);
                    result.complete(prompt.dismiss());
                }
                return result;
            }

            @Override
            public GeckoResult<PromptResponse> onTextPrompt(GeckoSession s,
                    TextPrompt prompt) {
                GeckoResult<PromptResponse> result = new GeckoResult<>();
                EditText input = new EditText(MainActivity.this);
                themeInput(input);
                input.setText(prompt.defaultValue);
                AlertDialog.Builder b = dialogBuilder()
                        .setTitle(prompt.title).setMessage(prompt.message)
                        .setView(input)
                        .setPositiveButton("确定", (d, w) ->
                                result.complete(prompt.confirm(
                                        input.getText().toString())))
                        .setNegativeButton("取消", (d, w) ->
                                result.complete(prompt.dismiss()))
                        .setOnCancelListener(d -> result.complete(prompt.dismiss()));
                try {
                    b.show();
                } catch (Throwable e) {
                    log("[prompt] text 对话框失败，dismiss: " + e);
                    result.complete(prompt.dismiss());
                }
                return result;
            }

            @Override
            public GeckoResult<PromptResponse> onAuthPrompt(GeckoSession s,
                    AuthPrompt prompt) {
                GeckoResult<PromptResponse> result = new GeckoResult<>();
                // 站点 HTTP 认证（路由器/面板等）：弹窗输账号密码。
                // v0.2.20 本机代理无账密，不会再有代理 407 弹窗
                LinearLayout box = new LinearLayout(MainActivity.this);
                box.setOrientation(LinearLayout.VERTICAL);
                box.setPadding(dp(20), dp(8), dp(20), 0);
                EditText userInput = new EditText(MainActivity.this);
                themeInput(userInput);
                userInput.setHint("用户名");
                if (prompt.authOptions != null
                        && prompt.authOptions.username != null) {
                    userInput.setText(prompt.authOptions.username);
                }
                box.addView(userInput);
                EditText passInput = new EditText(MainActivity.this);
                themeInput(passInput);
                passInput.setHint("密码");
                passInput.setInputType(InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_VARIATION_PASSWORD);
                box.addView(passInput);
                try {
                    dialogBuilder()
                            .setTitle(prompt.title != null
                                    ? prompt.title : "需要登录")
                            .setMessage(prompt.message)
                            .setView(box)
                            .setPositiveButton("确定", (d, w) ->
                                    result.complete(prompt.confirm(
                                            userInput.getText().toString(),
                                            passInput.getText()
                                                    .toString())))
                            .setNegativeButton("取消", (d, w) ->
                                    result.complete(prompt.dismiss()))
                            .setOnCancelListener(d ->
                                    result.complete(prompt.dismiss()))
                            .show();
                } catch (Throwable e) {
                    log("[prompt] auth 对话框失败，dismiss: " + e);
                    result.complete(prompt.dismiss());
                }
                return result;
            }

            @Override
            public GeckoResult<PromptResponse> onFilePrompt(GeckoSession s,
                    FilePrompt prompt) {
                GeckoResult<PromptResponse> result = new GeckoResult<>();
                // 上一个选文件还没回来又来新的：先 dismiss 旧的，
                // 不让旧 result 悬空（页面会一直等）
                if (pendingFilePrompt != null && pendingFileResult != null) {
                    try {
                        pendingFileResult.complete(
                                pendingFilePrompt.dismiss());
                    } catch (Throwable ignored) {
                    }
                }
                pendingFilePrompt = prompt;
                pendingFileResult = result;
                // v0.2.13：accept 里的 ".jpg" 等扩展名不是 MIME，
                // 过滤后再给选择器；同类收窄 type，混合 */*+过滤表
                List<String> mimes = V0213Logic.INSTANCE
                        .validMimeTypes(prompt.mimeTypes);
                Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
                intent.setType(V0213Logic.INSTANCE.intentTypeFor(mimes));
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                if (!mimes.isEmpty()) {
                    intent.putExtra(Intent.EXTRA_MIME_TYPES,
                            mimes.toArray(new String[0]));
                }
                if (prompt.type == FilePrompt.Type.MULTIPLE) {
                    intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                }
                log("[upload] 选文件 type=" + prompt.type
                        + " mimes=" + mimes);
                try {
                    startActivityForResult(
                            Intent.createChooser(intent, "选择文件"), REQ_FILE);
                } catch (Exception e) {
                    log("[upload] 打开选择器失败: " + e.getMessage());
                    toast("打不开文件选择器");
                    result.complete(prompt.dismiss());
                    pendingFilePrompt = null;
                    pendingFileResult = null;
                }
                return result;
            }
        });
        // v0.2.18 网页权限询问：摄像头/麦克风/定位/通知弹窗，
        // 记住站点选择（无痕不记住）；Android 运行时权限缺失
        // 时先申请系统权限，再回网页。
        session.setPermissionDelegate(
                new GeckoSession.PermissionDelegate() {
            @Override
            public void onAndroidPermissionsRequest(GeckoSession s,
                    String[] permissions, Callback callback) {
                List<String> missing = new ArrayList<>();
                for (String perm : permissions) {
                    if (checkSelfPermission(perm)
                            != PackageManager.PERMISSION_GRANTED) {
                        missing.add(perm);
                    }
                }
                if (missing.isEmpty()) {
                    callback.grant();
                    return;
                }
                pendingAndroidPerm = callback;
                try {
                    requestPermissions(
                            missing.toArray(new String[0]), REQ_WEB_PERM);
                } catch (Throwable e) {
                    pendingAndroidPerm = null;
                    callback.reject();
                }
            }

            @Override
            public GeckoResult<Integer> onContentPermissionRequest(
                    GeckoSession s, ContentPermission perm) {
                GeckoResult<Integer> result = new GeckoResult<>();
                String host = hostOf(perm.uri);
                String name = contentPermissionName(perm.permission);
                if (name == null) {
                    // 自动播放等非敏感权限不打扰，直接允许
                    result.complete(ContentPermission.VALUE_ALLOW);
                    return result;
                }
                String key = host + "|" + perm.permission;
                if (!tab.incognito) {
                    int remembered = getSharedPreferences(
                            "site-permissions", MODE_PRIVATE)
                            .getInt(key, -1);
                    if (remembered >= 0) {
                        result.complete(remembered);
                        return result;
                    }
                }
                Runnable grant = () -> result.complete(
                        ContentPermission.VALUE_ALLOW);
                Runnable deny = () -> result.complete(
                        ContentPermission.VALUE_DENY);
                // 定位需先有 Android 定位权限
                if (perm.permission
                        == PERMISSION_GEOLOCATION
                        && checkSelfPermission(
                                Manifest.permission.ACCESS_FINE_LOCATION)
                                != PackageManager.PERMISSION_GRANTED
                        && checkSelfPermission(
                                Manifest.permission.ACCESS_COARSE_LOCATION)
                                != PackageManager.PERMISSION_GRANTED) {
                    pendingWebPermGranted = () ->
                            promptContentPermission(tab, host, name, key,
                                    grant, deny);
                    pendingWebPermDenied = deny;
                    try {
                        requestPermissions(new String[]{
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION},
                                REQ_WEB_PERM);
                    } catch (Throwable e) {
                        pendingWebPermGranted = null;
                        pendingWebPermDenied = null;
                        deny.run();
                    }
                    return result;
                }
                if (perm.permission
                        == PERMISSION_DESKTOP_NOTIFICATION) {
                    ensureNotificationPermission();
                }
                promptContentPermission(tab, host, name, key, grant, deny);
                return result;
            }

            @Override
            public void onMediaPermissionRequest(GeckoSession s,
                    String uri, MediaSource[] video,
                    MediaSource[] audio, MediaCallback callback) {
                String host = hostOf(uri);
                boolean wantVideo = video != null && video.length > 0;
                boolean wantAudio = audio != null && audio.length > 0;
                String what = wantVideo && wantAudio ? "摄像头和麦克风"
                        : wantVideo ? "摄像头" : "麦克风";
                List<String> missing = new ArrayList<>();
                if (wantVideo && checkSelfPermission(
                        Manifest.permission.CAMERA)
                        != PackageManager.PERMISSION_GRANTED) {
                    missing.add(Manifest.permission.CAMERA);
                }
                if (wantAudio && checkSelfPermission(
                        Manifest.permission.RECORD_AUDIO)
                        != PackageManager.PERMISSION_GRANTED) {
                    missing.add(Manifest.permission.RECORD_AUDIO);
                }
                Runnable ask = () -> {
                    try {
                        dialogBuilder()
                                .setTitle(host + " 请求使用" + what)
                                .setMessage("允许后该网站可使用"
                                        + what + "。")
                                .setPositiveButton("允许", (d, w) ->
                                        callback.grant(
                                                wantVideo ? video[0]
                                                        : null,
                                                wantAudio ? audio[0]
                                                        : null))
                                .setNegativeButton("拒绝", (d, w) ->
                                        callback.reject())
                                .setOnCancelListener(d ->
                                        callback.reject())
                                .show();
                    } catch (Throwable e) {
                        callback.reject();
                    }
                };
                if (!missing.isEmpty()) {
                    pendingWebPermGranted = ask;
                    pendingWebPermDenied = callback::reject;
                    try {
                        requestPermissions(
                                missing.toArray(new String[0]),
                                REQ_WEB_PERM);
                    } catch (Throwable e) {
                        pendingWebPermGranted = null;
                        pendingWebPermDenied = null;
                        callback.reject();
                    }
                } else {
                    ask.run();
                }
            }
        });
        // v0.2.6：媒体 delegate 全程 guard——旧版 onPlay 直调无保护的
        // startForegroundService，异常冒泡整 App 闪退（点播放就崩）。
        // 现在服务起不来只降级后台播放，视频前台继续播，[media] 记日志。
        session.setMediaSessionDelegate(new MediaSession.Delegate() {
            @Override
            public void onActivated(GeckoSession s, MediaSession media) {
                tab.mediaSession = media;
                log("[media] activated " + hostOfTab(tab, tab.url));
            }

            @Override
            public void onDeactivated(GeckoSession s, MediaSession media) {
                tab.mediaPlaying = false;
                log("[media] deactivated " + hostOfTab(tab, tab.url));
                MediaPlaybackService.stop(MainActivity.this);
            }

            @Override
            public void onPlay(GeckoSession s, MediaSession media) {
                tab.mediaSession = media;
                tab.mediaPlaying = true;
                ensureNotificationPermission();
                boolean ok = MediaPlaybackService.start(MainActivity.this,
                        tab.incognito ? "zz" : tab.title);
                log("[media] play " + hostOfTab(tab, tab.url)
                        + " service=" + (ok ? "ok" : "degraded"));
            }

            @Override
            public void onPause(GeckoSession s, MediaSession media) {
                tab.mediaPlaying = false;
                log("[media] pause " + hostOfTab(tab, tab.url));
                MediaPlaybackService.update(MainActivity.this,
                        tab.incognito ? "zz" : tab.title, false);
            }

            @Override
            public void onMetadata(GeckoSession s, MediaSession media,
                    MediaSession.Metadata metadata) {
                if (tab.mediaPlaying && metadata != null
                        && metadata.title != null && !tab.incognito) {
                    MediaPlaybackService.update(MainActivity.this,
                            metadata.title, true);
                }
            }
        });
        // 下拉刷新判顶：记录每标签滚动位置
        session.setScrollDelegate(new GeckoSession.ScrollDelegate() {
            @Override
            public void onScrollChanged(GeckoSession s, int scrollX,
                    int scrollY) {
                tab.scrollY = scrollY;
            }
        });
        MediaPlaybackService.setHandler(new MediaPlaybackService.Handler() {
            @Override
            public void onPlay() {
                try {
                    Tab t = currentTab();
                    if (t != null && t.mediaSession != null) {
                        t.mediaSession.play();
                    }
                } catch (Throwable e) {
                    log("[media] 通知栏继续失败（降级）: " + e);
                }
            }

            @Override
            public void onPause() {
                try {
                    Tab t = currentTab();
                    if (t != null && t.mediaSession != null) {
                        t.mediaSession.pause();
                    }
                } catch (Throwable e) {
                    log("[media] 通知栏暂停失败（降级）: " + e);
                }
            }

            @Override
            public void onStop() {
                try {
                    Tab t = currentTab();
                    if (t != null && t.mediaSession != null) {
                        t.mediaSession.stop();
                    }
                } catch (Throwable e) {
                    log("[media] 通知栏停止失败（降级）: " + e);
                }
            }

            @Override
            public void onError(String message) {
                log(message);
            }
        });
        // v0.2.7：createSession 只建不 open。普通标签由
        // ensureSession open；弹窗标签把未打开实例返回给 Gecko
        // 由它 open（旧版在这里 open 后再返回 Gecko 必崩）。
    }

    /** 网页内容权限中文名；null=不打扰直接允许。 */
    private String contentPermissionName(int permission) {
        switch (permission) {
            case GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION:
                return "定位";
            case GeckoSession.PermissionDelegate
                    .PERMISSION_DESKTOP_NOTIFICATION:
                return "通知";
            case GeckoSession.PermissionDelegate
                    .PERMISSION_PERSISTENT_STORAGE:
                return "持久存储";
            default:
                return null;
        }
    }

    private void promptContentPermission(Tab tab, String host,
            String name, String key, Runnable grant, Runnable deny) {
        try {
            dialogBuilder()
                    .setTitle(host + " 请求" + name + "权限")
                    .setItems(new String[]{"允许", "始终允许", "拒绝",
                            "始终拒绝"}, (d, which) -> {
                        boolean allow = which == 0 || which == 1;
                        boolean remember = which == 1 || which == 3;
                        if (remember && !tab.incognito) {
                            getSharedPreferences("site-permissions",
                                    MODE_PRIVATE).edit()
                                    .putInt(key, allow
                                            ? GeckoSession.PermissionDelegate
                                                    .ContentPermission
                                                    .VALUE_ALLOW
                                            : GeckoSession.PermissionDelegate
                                                    .ContentPermission
                                                    .VALUE_DENY)
                                    .apply();
                        }
                        if (allow) grant.run();
                        else deny.run();
                    })
                    .setOnCancelListener(d -> deny.run())
                    .show();
        } catch (Throwable e) {
            deny.run();
        }
    }

    /** v0.2.18：通知权限首次需要时申请（下载/后台播放通知）。 */
    private void ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33 || notifyPermAsked) return;
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED) return;
        notifyPermAsked = true;
        try {
            requestPermissions(new String[]{
                    Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFY);
        } catch (Throwable ignored) {
        }
    }

    private void recordHistory(Tab tab) {
        if (tab.url == null || !tab.url.startsWith("http")) return;
        List<HistoryEntry> next = BrowserDataLogic.INSTANCE.addHistory(history,
                new HistoryEntry(tab.title, tab.url, System.currentTimeMillis()),
                500);
        history.clear();
        history.addAll(next);
        // 耗电：location/title 多次变化合并落盘（onPause 时刷掉）
        if (!historySaveScheduled) {
            historySaveScheduled = true;
            handler.postDelayed(historySaveRunnable,
                    V023Logic.HISTORY_SAVE_DEBOUNCE_MS);
        }
    }

    private Tab currentTab() {
        return tabs.isEmpty() ? null : tabs.get(activeTab);
    }

    private Tab newTab(String url, boolean incognito, boolean home) {
        if (runtime == null) {
            showError("火狐引擎还没起来，先重试初始化");
            return null;
        }
        Tab tab = new Tab();
        tab.incognito = incognito;
        tab.home = home;
        tab.url = url;
        ensureSession(tab);
        tabs.add(tab);
        activeTab = tabs.size() - 1;
        geckoView.setSession(tab.session);
        syncSessionActive();
        showPage(browserPage);
        if (home) {
            showHome();
            refreshHome();
        } else {
            showWeb();
            tab.session.loadUri(url);
        }
        syncAddressBar();
        updateFabs();
        persistTabs();
        return tab;
    }

    /**
     * 弹窗新窗口（window.open / target=_blank / 广告弹窗）：开新标签
     * 并切换过去，但 session 只创建不 open、不 loadUri——未打开的
     * 实例返回给 Gecko，由它 open 并加载 uri（v0.2.7 根因修复）。
     * 非 http(s)/about:blank 的 scheme 拦截（返回 null），不崩。
     */
    private GeckoResult<GeckoSession> openPopupTab(String uri, boolean incognito) {
        if (runtime == null) {
            log("[window] 引擎未就绪，拦截新窗口 " + hostOf(uri));
            return null;
        }
        if (V027Logic.INSTANCE.popupDecision(uri)
                == V027Logic.PopupDecision.DENY) {
            log("[window] 拦截非网页新窗口 " + hostOf(uri));
            return null;
        }
        Tab tab = new Tab();
        tab.incognito = incognito;
        tab.home = false;
        tab.url = V027Logic.INSTANCE.popupInitialUrl(uri);
        tab.title = tab.url;
        createSession(tab);
        if (tab.session == null || tab.session.isOpen()) {
            // 理论上不会发生；发生也绝不把已打开实例返回 Gecko
            log("[window] 新窗口 session 状态异常，拦截弹窗");
            return null;
        }
        tab.sessionHandedToGecko = true;
        tabs.add(tab);
        activeTab = tabs.size() - 1;
        showPage(browserPage);
        showWeb();
        syncAddressBar();
        updateFabs();
        persistTabs();
        log("[window] 新窗口开新标签 " + hostOf(uri)
                + (incognito ? "（无痕）" : ""));
        // Gecko 在 onNewSession 返回后才 open 这个 session；
        // 下一帧再挂到 GeckoView，避免对未打开实例 setSession。
        handler.post(() -> {
            try {
                if (tab == currentTab() && tab.session != null) {
                    geckoView.setSession(tab.session);
                }
                syncSessionActive();
            } catch (Throwable e) {
                log("[window] 新标签挂载失败: " + e);
            }
        });
        return GeckoResult.fromValue(tab.session);
    }

    private void switchTab(int index) {
        if (index < 0 || index >= tabs.size()) return;
        activeTab = index;
        Tab tab = tabs.get(index);
        boolean fresh = tab.session == null;
        if (runtime != null) {
            ensureSession(tab);
            geckoView.setSession(tab.session);
            syncSessionActive();
        }
        showPage(browserPage);
        if (tab.home) {
            showHome();
            refreshHome();
        } else {
            showWeb();
            // 恢复标签首次加载等可见后再 load，首帧不丢（黑屏修复）
            if (fresh && runtime != null && tab.session != null) {
                handler.post(() -> {
                    try {
                        if (tab.session != null && tab == currentTab()) {
                            tab.session.loadUri(tab.url);
                        }
                    } catch (Throwable e) {
                        log("[page] 恢复标签 loadUri 失败: " + e);
                    }
                });
            }
        }
        syncAddressBar();
        applyTextZoom();
        updateFabs();
        persistTabs();
    }

    private void closeTab(int index) {
        if (index < 0 || index >= tabs.size()) return;
        Tab tab = tabs.remove(index);
        if (!tab.incognito && !tab.home) {
            List<TabRecord> next = BrowserDataLogic.INSTANCE.pushRecentlyClosed(
                    recentlyClosed,
                    new TabRecord(tab.id, tab.url, tab.title, false), 10);
            recentlyClosed.clear();
            recentlyClosed.addAll(next);
        }
        if (tab.session != null) {
            try {
                tab.session.close();
            } catch (Throwable ignored) {
            }
            // 已关闭实例禁止复用（v0.2.7 生命周期）
            tab.session = null;
            tab.sessionHandedToGecko = false;
        }
        // v0.2.18：最后一个无痕标签关掉后清无痕下载记录
        boolean anyIncognito = false;
        for (Tab t : tabs) if (t.incognito) anyIncognito = true;
        if (!anyIncognito && !incognitoDownloadIds.isEmpty()) {
            downloads.removeIf(d -> incognitoDownloadIds
                    .contains(d.getId()));
            incognitoDownloadIds.clear();
        }
        if (tabs.isEmpty()) {
            activeTab = 0;
            newTab(HOME, false, true);
            return;
        }
        switchTab(Math.min(index, tabs.size() - 1));
    }

    private void showHome() {
        homePage.setVisibility(View.VISIBLE);
        // v0.2.7 黑屏修复：INVISIBLE 而非 GONE——GONE 销毁
        // SurfaceView surface，点快捷方式重新 VISIBLE 同帧
        // loadUri 首帧画到未就绪 surface，页面加载完却黑屏。
        // 主页层在 FrameLayout 上层盖住，触摸不落到 GeckoView。
        geckoView.setVisibility(View.INVISIBLE);
        updateFabs();
        refreshTabStrip();
        applyChromeStyle();
    }

    private void showWeb() {
        homePage.setVisibility(View.GONE);
        geckoView.setVisibility(View.VISIBLE);
        // 首帧前用主题背景色盖住黑面（浅色白/深色黑，不残留）
        try {
            geckoView.coverUntilFirstPaint(bgColor());
        } catch (Throwable ignored) {
        }
        updateFabs();
        refreshTabStrip();
        applyChromeStyle();
    }

    /** v0.2.18：当前标签无痕时 FLAG_SECURE，最近任务缩略图打码。 */
    private void syncIncognitoSecure() {
        Tab tab = currentTab();
        try {
            if (tab != null && tab.incognito) {
                getWindow().addFlags(
                        WindowManager.LayoutParams.FLAG_SECURE);
            } else {
                getWindow().clearFlags(
                        WindowManager.LayoutParams.FLAG_SECURE);
            }
        } catch (Throwable ignored) {
        }
    }

    /** v0.2.18：无痕标签日志不记域名。 */
    private String hostOfTab(Tab tab, String url) {
        return tab != null && tab.incognito ? "无痕" : hostOf(url);
    }

    private void syncAddressBar() {
        syncIncognitoSecure();
        Tab tab = currentTab();
        if (tab == null || addressBar == null) return;
        if (!addressBar.hasFocus()) {
            addressBar.setText(V0215Logic.INSTANCE
                    .addressInitialText(tab.home, tab.url));
        }
        if (securityLabel != null) {
            securityLabel.setText(V0215Logic.INSTANCE
                    .securityLabel(tab.home, tab.url));
        }
        refreshTabStrip();
        boolean marked = BrowserDataLogic.INSTANCE.isBookmarked(bookmarks, tab.url);
        starButton.setText(marked ? "★" : "☆");
        themeText(starButton, marked
                ? V023Logic.ROLE_ACCENT : V023Logic.ROLE_MUTED);
    }

    private void navigate(String input) {
        String text = input == null ? "" : input.trim();
        if (text.isEmpty()) return;
        String url = UrlNormalizer.INSTANCE.normalize(text, SearchEngine.GOOGLE);
        Tab tab = currentTab();
        if (tab == null) {
            newTab(url, false, false);
        } else {
            tab.home = false;
            tab.url = url;
            ensureSession(tab);
            // v0.2.7 黑屏修复：校准 GeckoView 挂的 session——
            // 旧版只 loadUri 不 setSession，view 上挂着别的
            // session 时页面在后台加载、屏幕黑面。
            if (V027Logic.INSTANCE.navigateNeedsSetSession(
                    geckoView.getSession() != null,
                    geckoView.getSession() == tab.session)) {
                geckoView.setSession(tab.session);
            }
            showPage(browserPage);
            showWeb();
            syncSessionActive();
            // 下一帧再 loadUri：等 GeckoView 从主页覆盖下恢复
            // 可见并完成 layout/surface attach，首帧不丢。
            handler.post(() -> {
                try {
                    if (tab.session != null && tab == currentTab()) {
                        tab.session.loadUri(url);
                    }
                } catch (Throwable e) {
                    log("[page] navigate loadUri 失败: " + e);
                }
            });
        }
        hideAddressOverlay();
        syncAddressBar();
        updateFabs();
    }

    private void openUrlNewTab(String url, boolean incognito) {
        newTab(url, incognito, false);
    }

    // ------------------------------------------------------------ 界面基础

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    // 深色模式调色板（设置开关，浅色保持白底/Safari 淡蓝）
    private boolean dark() { return settings.getDarkTheme(); }
    private int bgColor() { return V022Logic.INSTANCE.bgColor(dark()); }
    private int fgColor() { return V022Logic.INSTANCE.fgColor(dark()); }
    private int mutedColor() { return V022Logic.INSTANCE.mutedColor(dark()); }
    private int dividerColor() { return V022Logic.INSTANCE.dividerColor(dark()); }
    private int fieldColor() { return V022Logic.INSTANCE.fieldColor(dark()); }
    private int accentColor() { return V022Logic.INSTANCE.accentColor(dark()); }
    private int iconColor() { return V022Logic.INSTANCE.iconColor(dark()); }

    private AlertDialog.Builder dialogBuilder() {
        return new AlertDialog.Builder(this, dark()
                ? android.R.style.Theme_Material_Dialog_Alert
                : android.R.style.Theme_Material_Light_Dialog_Alert);
    }

    // 深色显式角色：View 建时登记角色，切换时按角色赋色（幂等）。
    // v0.2.2 按颜色值遍历反推角色，白色/黑色/E5E5EA 在两套调色板里
    // 撞车且 onCreate 无条件跑一遍，颜色被翻转（输入框黑底、标题隐形）。
    private void themeBg(View view, int role) {
        themeBgRoles.put(view, role);
        view.setBackgroundColor(V023Logic.INSTANCE.roleColor(role, dark()));
    }

    private void themeGradientBg(View view, int role, int cornerDp) {
        themeGradientRoles.put(view, role);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(V023Logic.INSTANCE.roleColor(role, dark()));
        bg.setCornerRadius(dp(cornerDp));
        view.setBackground(bg);
    }

    private void themeText(TextView view, int role) {
        themeTextRoles.put(view, role);
        view.setTextColor(V023Logic.INSTANCE.roleColor(role, dark()));
    }

    private void themeInput(EditText input) {
        themeInputs.put(input, Boolean.TRUE);
        themeText(input, V023Logic.ROLE_FG);
        input.setHintTextColor(mutedColor());
    }

    private void themeSwitch(Switch sw) {
        themeSwitches.put(sw, V0212Logic.SWITCH_NORMAL);
        applySwitchStyle(sw, V0212Logic.SWITCH_NORMAL);
    }

    /** 代理页底部三开关：与链式同尺寸、开启实心红色（v0.2.13 改小）。 */
    private void themeProxySwitch(Switch sw) {
        themeSwitches.put(sw, V0212Logic.SWITCH_PROXY);
        applySwitchStyle(sw, V0212Logic.SWITCH_PROXY);
    }

    /** 链式代理开关：同属代理页，开启实心红色，正常尺寸。 */
    private void themeChainSwitch(Switch sw) {
        themeSwitches.put(sw, V0212Logic.SWITCH_CHAIN);
        applySwitchStyle(sw, V0212Logic.SWITCH_CHAIN);
    }

    /**
     * v0.2.12 开关实心轨道：自绘 GradientDrawable 实心填充，
     * 不再给系统半透明轨道染色（染色叠白底泛白成淡粉/淡绿，
     * 是 v0.2.11 截图反馈的根因）。开=实心红/绿，关=实心灰，
     * 圆钮白色带描边+投影，深浅模式都实心可辨。颜色与几何
     * 单一事实源在 V0212Logic，像素断言测试共用同一组数值。
     */
    private void applySwitchStyle(Switch sw, int kind) {
        boolean dark = dark();
        sw.setThumbTintList(null);
        sw.setTrackTintList(null);
        sw.setTrackDrawable(solidSwitchTrack(kind, dark));
        sw.setThumbDrawable(solidSwitchThumb(dark));
        sw.setSwitchMinWidth(dp(V0212Logic.TRACK_WIDTH_DP));
        sw.setSwitchPadding(0);
        // v0.2.13：三开关与链式同尺寸（scale=1），不再放大溢出
        float scale = V0213Logic.INSTANCE.switchScale(kind);
        sw.setScaleX(scale);
        sw.setScaleY(scale);
    }

    /** 实心轨道 drawable：checked 实心开启色，未选实心灰。 */
    private StateListDrawable solidSwitchTrack(int kind, boolean dark) {
        GradientDrawable on = new GradientDrawable();
        on.setShape(GradientDrawable.RECTANGLE);
        on.setColor(V0212Logic.INSTANCE.switchOnColor(kind, dark));
        on.setCornerRadius(dp((int) V0212Logic.INSTANCE
                .trackCornerRadiusDp()));
        on.setSize(dp(V0212Logic.TRACK_WIDTH_DP),
                dp(V0212Logic.TRACK_HEIGHT_DP));
        GradientDrawable off = new GradientDrawable();
        off.setShape(GradientDrawable.RECTANGLE);
        off.setColor(V0212Logic.INSTANCE.switchOffColor(dark));
        off.setCornerRadius(dp((int) V0212Logic.INSTANCE
                .trackCornerRadiusDp()));
        off.setSize(dp(V0212Logic.TRACK_WIDTH_DP),
                dp(V0212Logic.TRACK_HEIGHT_DP));
        StateListDrawable track = new StateListDrawable();
        track.addState(new int[]{android.R.attr.state_checked}, on);
        track.addState(new int[]{}, off);
        return track;
    }

    /** 实心圆钮 drawable：白钮+描边，下层偏移投影。 */
    private LayerDrawable solidSwitchThumb(boolean dark) {
        int d = dp(V0212Logic.THUMB_DIAMETER_DP);
        GradientDrawable shadow = new GradientDrawable();
        shadow.setShape(GradientDrawable.OVAL);
        shadow.setColor(V0212Logic.INSTANCE
                .switchThumbShadowColor(dark));
        shadow.setSize(d, d);
        GradientDrawable thumb = new GradientDrawable();
        thumb.setShape(GradientDrawable.OVAL);
        thumb.setColor(V0212Logic.INSTANCE.switchThumbColor(dark));
        thumb.setStroke(dp(V0212Logic.THUMB_STROKE_DP),
                V0212Logic.INSTANCE.switchThumbStrokeColor(dark));
        thumb.setSize(d, d);
        LayerDrawable layer = new LayerDrawable(
                new Drawable[]{shadow, thumb});
        layer.setLayerInset(0, 0, dp(1), 0, 0);
        layer.setLayerInset(1, 0, 0, 0, dp(1));
        return layer;
    }

    /** 切换深浅：按注册角色重赋色 + 窗口栏 + Gecko 网页配色，幂等。 */
    private void applyTheme() {
        boolean dark = dark();
        getWindow().setStatusBarColor(bgColor());
        getWindow().setNavigationBarColor(bgColor());
        View decor = getWindow().getDecorView();
        int flags = decor.getSystemUiVisibility();
        if (dark) {
            flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        } else {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        decor.setSystemUiVisibility(flags);
        for (Map.Entry<View, Integer> e
                : new ArrayList<>(themeBgRoles.entrySet())) {
            e.getKey().setBackgroundColor(
                    V023Logic.INSTANCE.roleColor(e.getValue(), dark));
        }
        for (Map.Entry<View, Integer> e
                : new ArrayList<>(themeGradientRoles.entrySet())) {
            Drawable bg = e.getKey().getBackground();
            if (bg instanceof GradientDrawable) {
                ((GradientDrawable) bg).setColor(
                        V023Logic.INSTANCE.roleColor(e.getValue(), dark));
            }
        }
        for (Map.Entry<TextView, Integer> e
                : new ArrayList<>(themeTextRoles.entrySet())) {
            e.getKey().setTextColor(
                    V023Logic.INSTANCE.roleColor(e.getValue(), dark));
        }
        for (EditText input : new ArrayList<>(themeInputs.keySet())) {
            themeText(input, V023Logic.ROLE_FG);
            input.setHintTextColor(mutedColor());
        }
        for (Map.Entry<Switch, Integer> e
                : new ArrayList<>(themeSwitches.entrySet())) {
            applySwitchStyle(e.getKey(), e.getValue());
        }
        applyChromeStyle();
        if (runtime != null) {
            try {
                runtime.getSettings().setPreferredColorScheme(dark
                        ? GeckoRuntimeSettings.COLOR_SCHEME_DARK
                        : GeckoRuntimeSettings.COLOR_SCHEME_LIGHT);
            } catch (Throwable e) {
                log("[theme] Gecko 配色切换失败：" + e.getMessage());
            }
        }
    }

    private Button textButton(String text, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(text);
        themeText(b, V023Logic.ROLE_ACCENT);
        b.setTextSize(15);
        themeBg(b, V023Logic.ROLE_TRANSPARENT);
        b.setMinWidth(0);
        b.setPadding(dp(10), dp(6), dp(10), dp(6));
        b.setOnClickListener(click);
        return b;
    }

    private TextView label(String text, int size, int color) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        // 调用方传当前模式调色板色，这里登记对应角色供切换重赋
        int role = color == mutedColor() ? V023Logic.ROLE_MUTED
                : color == accentColor() ? V023Logic.ROLE_ACCENT
                : V023Logic.ROLE_FG;
        themeText(t, role);
        t.setPadding(dp(16), dp(10), dp(16), dp(4));
        return t;
    }

    private View divider() {
        View v = new View(this);
        themeBg(v, V023Logic.ROLE_DIVIDER);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1));
        return v;
    }

    /** 代理页功能区之间的灰条（比细分隔线明显）。 */
    private View grayBar() {
        View v = new View(this);
        themeBg(v, V023Logic.ROLE_GRAY_BAR);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(8)));
        return v;
    }

    private TextView viaRow(String title, String subtitle, String value,
            View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(13), dp(16), dp(13));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(16);
        themeText(t, V023Logic.ROLE_FG);
        texts.addView(t);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView s = new TextView(this);
            s.setText(subtitle);
            s.setTextSize(12);
            themeText(s, V023Logic.ROLE_MUTED);
            texts.addView(s);
        }
        row.addView(texts, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (value != null) {
            TextView v = new TextView(this);
            v.setText(value);
            v.setTextSize(14);
            themeText(v, V023Logic.ROLE_MUTED);
            row.addView(v);
        }
        TextView arrow = new TextView(this);
        arrow.setText("  ›");
        arrow.setTextSize(16);
        themeText(arrow, V023Logic.ROLE_MUTED);
        row.addView(arrow);
        if (click != null) row.setOnClickListener(click);
        // 调用方把 row 加进列表；返回标题 view 供改字（row 通过 parent 取）
        row.setTag(t);
        listContent.addView(row);
        listContent.addView(divider());
        return t;
    }

    private Switch viaSwitchRow(String title, String subtitle, boolean checked,
            android.widget.CompoundButton.OnCheckedChangeListener listener) {
        return viaSwitchRow(title, subtitle, checked, listener,
                V0212Logic.SWITCH_NORMAL);
    }

    private Switch viaSwitchRow(String title, String subtitle, boolean checked,
            android.widget.CompoundButton.OnCheckedChangeListener listener,
            int switchKind) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(10), dp(16), dp(10));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(16);
        themeText(t, V023Logic.ROLE_FG);
        texts.addView(t);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView s = new TextView(this);
            s.setText(subtitle);
            s.setTextSize(12);
            themeText(s, V023Logic.ROLE_MUTED);
            texts.addView(s);
        }
        row.addView(texts, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Switch sw = new Switch(this);
        if (switchKind == V0212Logic.SWITCH_CHAIN) {
            themeChainSwitch(sw);
        } else {
            themeSwitch(sw);
        }
        sw.setChecked(checked);
        sw.setOnCheckedChangeListener(listener);
        row.addView(sw);
        listContent.addView(row);
        listContent.addView(divider());
        return sw;
    }

    private void viaSection(String title) {
        TextView t = label(title, 13, mutedColor());
        t.setPadding(dp(16), dp(18), dp(16), dp(4));
        listContent.addView(t);
    }

    private void buildBrowserPage() {
        // v0.2.15 壁纸层移到 root 最底层：负 margin 盖住状态栏/
        // 导航栏区，顶部标签栏与底部栏半透明压在壁纸上；
        // 网页页/列表页/关壁纸时隐藏，栏回不透明（applyChromeStyle）
        wallpaperView = new ImageView(this);
        wallpaperView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        wallpaperView.setVisibility(View.GONE);
        root.addView(wallpaperView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        wallpaperScrim = new View(this);
        wallpaperScrim.setBackgroundColor(
                V0214Logic.INSTANCE.wallpaperScrimColor());
        wallpaperScrim.setVisibility(View.GONE);
        root.addView(wallpaperScrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        applyWallpaperMargins();

        browserPage = new LinearLayout(this);
        browserPage.setOrientation(LinearLayout.VERTICAL);
        // 不登记 themeBg：底色随壁纸状态在 applyChromeStyle 里切
        browserPage.setBackgroundColor(bgColor());

        // v0.2.15 顶部标签栏（iPad Safari 式）：横向滑动标签 +
        // 右侧固定菜单；不再常驻地址栏，点当前标签弹地址输入
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(6), dp(4), dp(2), dp(4));
        tabStripScroll = new HorizontalScrollView(this);
        tabStripScroll.setHorizontalScrollBarEnabled(false);
        tabStrip = new LinearLayout(this);
        tabStrip.setOrientation(LinearLayout.HORIZONTAL);
        tabStrip.setGravity(Gravity.CENTER_VERTICAL);
        tabStripScroll.addView(tabStrip);
        topBar.addView(tabStripScroll, new LinearLayout.LayoutParams(
                0, dp(V0215Logic.TAB_BAR_HEIGHT_DP), 1f));
        menuButton = new TextView(this);
        menuButton.setText("⋯");
        menuButton.setTextSize(22);
        menuButton.setPadding(dp(10), dp(2), dp(8), dp(6));
        menuButton.setContentDescription("菜单");
        menuButton.setOnClickListener(v -> showPageMenu());
        topBar.addView(menuButton);
        browserPage.addView(topBar);

        progress = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setVisibility(View.GONE);
        browserPage.addView(progress, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));

        // 查找栏（默认隐藏）
        findBar = new LinearLayout(this);
        findBar.setOrientation(LinearLayout.HORIZONTAL);
        findBar.setGravity(Gravity.CENTER_VERTICAL);
        findBar.setPadding(dp(8), dp(4), dp(8), dp(4));
        findInput = new EditText(this);
        findInput.setHint("查找页内文字");
        themeInput(findInput);
        findInput.setSingleLine(true);
        findInput.setTextSize(15);
        findInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        findInput.setOnEditorActionListener((v, a, e) -> {
            findInPage();
            return true;
        });
        findBar.addView(findInput, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        findBar.addView(textButton("查找", v -> findInPage()));
        findBar.addView(textButton("关闭", v -> {
            findBar.setVisibility(View.GONE);
            Tab t = currentTab();
            if (t != null && t.session != null) t.session.getFinder().clear();
        }));
        findBar.setVisibility(View.GONE);
        browserPage.addView(findBar);

        contentFrame = new FrameLayout(this);
        geckoView = new GeckoView(this);
        contentFrame.addView(geckoView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        homePage = new FrameLayout(this);
        // 主页底透明：壁纸在 root 层透出；纯色时 browserPage 底色兜底
        homePage.setBackgroundColor(0x00000000);
        ScrollView homeScroll = new ScrollView(this);
        homeContent = new LinearLayout(this);
        homeContent.setOrientation(LinearLayout.VERTICAL);
        homeScroll.addView(homeContent);
        homePage.addView(homeScroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        contentFrame.addView(homePage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        buildFabs();
        buildEdgeGestures();
        browserPage.addView(contentFrame, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // v0.2.15 底部 5 纯图标：后退/前进/主页/+/设置
        // （多标签图标去掉，标签在顶部标签栏）
        bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER);
        bottomBar.setPadding(0, dp(4), 0, dp(4));
        bottomBar.addView(bottomIcon("‹", v -> {
            Tab t = currentTab();
            if (t != null && t.canBack && !t.home) t.session.goBack();
        }));
        bottomBar.addView(bottomIcon("›", v -> {
            Tab t = currentTab();
            if (t != null && t.canForward && !t.home) t.session.goForward();
        }));
        TextView homeIcon = bottomIcon("⌂", v -> goHome());
        homeIcon.setTextSize(19);
        bottomBar.addView(homeIcon);
        TextView plusIcon = bottomIcon("+", v -> newTab(HOME, false, true));
        plusIcon.setOnLongClickListener(v -> {
            newTab(HOME, true, true);
            return true;
        });
        bottomBar.addView(plusIcon);
        bottomBar.addView(bottomIcon("⚙", v -> showSettingsPage()));
        browserPage.addView(bottomBar);

        root.addView(browserPage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        buildAddressOverlay();
        refreshTabStrip();
        applyChromeStyle();
    }

    /** 壁纸层负 margin：盖住系统栏区，内容仍由 root padding 让位。 */
    private void applyWallpaperMargins() {
        if (wallpaperView == null) return;
        int[] m = V0215Logic.INSTANCE.wallpaperMargins(
                insetLeftPx, insetTopPx, insetRightPx, insetBottomPx);
        for (View layer : new View[]{wallpaperView, wallpaperScrim}) {
            if (layer == null) continue;
            FrameLayout.LayoutParams lp =
                    (FrameLayout.LayoutParams) layer.getLayoutParams();
            if (lp == null) continue;
            lp.setMargins(m[0], m[1], m[2], m[3]);
            layer.setLayoutParams(lp);
        }
    }

    /** 当前是否半透明栏压壁纸（仅主页壁纸显示时）。 */
    private boolean chromeTranslucent() {
        Tab t = currentTab();
        return V0215Logic.INSTANCE.chromeTranslucent(
                wallpaperActive(), t != null && t.home,
                browserPage != null
                        && browserPage.getVisibility() == View.VISIBLE);
    }

    /**
     * 栏样式：主页壁纸时壁纸全屏显示、顶/底栏半透明、白字，
     * 状态/导航栏透明；否则壁纸隐藏、栏不透明主题色。
     * 网页页不受壁纸影响。
     */
    private void applyChromeStyle() {
        if (browserPage == null) return;
        boolean translucent = chromeTranslucent();
        if (wallpaperView != null) {
            wallpaperView.setVisibility(
                    translucent ? View.VISIBLE : View.GONE);
            wallpaperScrim.setVisibility(
                    translucent ? View.VISIBLE : View.GONE);
        }
        browserPage.setBackgroundColor(
                translucent ? 0x00000000 : bgColor());
        int barBg = translucent
                ? V0215Logic.INSTANCE.chromeGlassColor() : bgColor();
        if (topBar != null) topBar.setBackgroundColor(barBg);
        if (bottomBar != null) bottomBar.setBackgroundColor(barBg);
        int iconColor = translucent
                ? V0215Logic.INSTANCE.chromeGlassTextColor()
                : iconColor();
        for (TextView icon : bottomIcons) {
            icon.setTextColor(iconColor);
            if (translucent) {
                icon.setShadowLayer(dp(2), 0, dp(1), 0x99000000);
            } else {
                icon.setShadowLayer(0, 0, 0, 0);
            }
        }
        if (menuButton != null) {
            menuButton.setTextColor(translucent
                    ? V0215Logic.INSTANCE.chromeGlassTextColor()
                    : accentColor());
        }
        // 状态/导航栏：壁纸时透明让壁纸透出，图标转浅色
        getWindow().setStatusBarColor(
                translucent ? 0x00000000 : bgColor());
        getWindow().setNavigationBarColor(
                translucent ? 0x00000000 : bgColor());
        View decor = getWindow().getDecorView();
        int flags = decor.getSystemUiVisibility();
        if (translucent || dark()) {
            flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        } else {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        decor.setSystemUiVisibility(flags);
        refreshTabStrip();
    }

    /** 重建顶部标签栏：每标签标题+关闭叉，末尾新建 +。 */
    private void refreshTabStrip() {
        if (tabStrip == null) return;
        boolean translucent = chromeTranslucent();
        tabStrip.removeAllViews();
        View activeChip = null;
        for (int i = 0; i < tabs.size(); i++) {
            final int index = i;
            Tab tab = tabs.get(i);
            boolean active = i == activeTab;
            String title = V0215Logic.INSTANCE.tabChipTitle(
                    tab.home, tab.incognito, tab.title, tab.url);
            LinearLayout chip = new LinearLayout(this);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setPadding(dp(10), dp(6), dp(4), dp(6));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(V0215Logic.INSTANCE.chipColor(
                    active, translucent, dark()));
            bg.setCornerRadius(dp(10));
            chip.setBackground(bg);
            TextView label = new TextView(this);
            label.setText(title);
            label.setTextSize(13);
            label.setMaxLines(1);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            label.setTextColor(V0215Logic.INSTANCE.chipTextColor(
                    active, translucent, dark()));
            if (active) label.setTypeface(Typeface.DEFAULT_BOLD);
            chip.addView(label, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView close = new TextView(this);
            close.setText("✕");
            close.setTextSize(12);
            close.setPadding(dp(6), dp(2), dp(6), dp(2));
            close.setTextColor(V0215Logic.INSTANCE.chipTextColor(
                    active, translucent, dark()));
            close.setContentDescription("关闭标签");
            close.setOnClickListener(v -> closeTab(index));
            chip.addView(close);
            chip.setContentDescription(title);
            chip.setOnClickListener(v -> {
                if (V0215Logic.INSTANCE.tabTapAction(index, activeTab)
                        == V0215Logic.TabTapAction.OPEN_ADDRESS) {
                    showAddressOverlay();
                } else {
                    switchTab(index);
                }
            });
            chip.setOnLongClickListener(v -> {
                showTabLongPressMenu(index);
                return true;
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    dp(V0215Logic.INSTANCE.tabChipWidthDp(title.length())),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(dp(3), 0, dp(3), 0);
            tabStrip.addView(chip, lp);
            if (active) activeChip = chip;
        }
        TextView plus = new TextView(this);
        plus.setText("+");
        plus.setTextSize(20);
        plus.setGravity(Gravity.CENTER);
        plus.setPadding(dp(12), dp(4), dp(12), dp(4));
        plus.setTextColor(translucent
                ? V0215Logic.INSTANCE.chromeGlassTextColor()
                : accentColor());
        plus.setContentDescription("新建标签");
        plus.setOnClickListener(v -> newTab(HOME, false, true));
        plus.setOnLongClickListener(v -> {
            newTab(HOME, true, true);
            return true;
        });
        tabStrip.addView(plus);
        // 当前标签自动滚入可见区
        if (activeChip != null && tabStripScroll != null) {
            final View chip = activeChip;
            tabStripScroll.post(() -> {
                int target = V0215Logic.INSTANCE.scrollToReveal(
                        chip.getLeft(), chip.getWidth(),
                        tabStripScroll.getWidth(),
                        tabStripScroll.getScrollX(), dp(8));
                if (target != tabStripScroll.getScrollX()) {
                    tabStripScroll.smoothScrollTo(target, 0);
                }
            });
        }
    }

    /** 标签长按菜单：关闭/复制链接/分享/无痕新标签/最近关闭。 */
    private void showTabLongPressMenu(int index) {
        if (index < 0 || index >= tabs.size()) return;
        Tab tab = tabs.get(index);
        List<String> items = new ArrayList<>(Arrays.asList(
                "关闭标签", "复制链接", "分享", "无痕标签"));
        if (!recentlyClosed.isEmpty()) items.add("最近关闭");
        dialogBuilder()
                .setTitle(V0215Logic.INSTANCE.tabChipTitle(
                        tab.home, tab.incognito, tab.title, tab.url))
                .setItems(items.toArray(new String[0]), (d, which) -> {
                    switch (items.get(which)) {
                        case "关闭标签": closeTab(index); break;
                        case "复制链接": copyToClipboard(tab.url); break;
                        case "分享": shareText(tab.url); break;
                        case "无痕标签": newTab(HOME, true, true); break;
                        case "最近关闭": showRecentlyClosed(); break;
                    }
                })
                .show();
    }

    /**
     * 地址弹出层（v0.2.15）：点当前标签弹出，含收藏星、安全标识、
     * 地址/搜索输入与历史建议；点空白或返回收起。
     */
    private void buildAddressOverlay() {
        addressOverlay = new FrameLayout(this);
        addressOverlay.setBackgroundColor(0x66000000);
        addressOverlay.setVisibility(View.GONE);
        addressOverlay.setOnClickListener(v -> hideAddressOverlay());
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(bgColor());
        cardBg.setCornerRadius(dp(14));
        card.setBackground(cardBg);
        card.setOnClickListener(v -> { /* 点卡片不收起 */ });
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        starButton = new TextView(this);
        starButton.setText("☆");
        starButton.setTextSize(20);
        starButton.setPadding(dp(6), dp(4), dp(4), dp(4));
        starButton.setContentDescription("收藏");
        starButton.setOnClickListener(v -> toggleBookmarkCurrent());
        row.addView(starButton);
        addressBar = new EditText(this);
        addressBar.setHint("网址或搜索");
        addressBar.setSingleLine(true);
        addressBar.setTextSize(15);
        addressBar.setImeOptions(EditorInfo.IME_ACTION_GO);
        addressBar.setSelectAllOnFocus(true);
        addressBar.setPadding(dp(12), dp(8), dp(12), dp(8));
        addressBar.setOnEditorActionListener((v, actionId, event) -> {
            navigate(addressBar.getText().toString());
            return true;
        });
        addressBar.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                if (addressOpen && addressBar.hasFocus()) {
                    showSuggestions(s.toString());
                }
            }
        });
        row.addView(addressBar, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(row);
        securityLabel = new TextView(this);
        securityLabel.setTextSize(12);
        securityLabel.setPadding(dp(10), dp(4), dp(10), 0);
        card.addView(securityLabel);
        suggestBox = new LinearLayout(this);
        suggestBox.setOrientation(LinearLayout.VERTICAL);
        suggestBox.setVisibility(View.GONE);
        card.addView(suggestBox);
        FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        cardLp.setMargins(dp(10), dp(52), dp(10), 0);
        addressOverlay.addView(card, cardLp);
        root.addView(addressOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void showAddressOverlay() {
        if (addressOverlay == null) return;
        addressOpen = true;
        syncAddressBar();
        // 卡片/输入框按当前主题重赋色（深浅切换后不残留）
        View card = addressOverlay.getChildAt(0);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(bgColor());
        cardBg.setCornerRadius(dp(14));
        card.setBackground(cardBg);
        themeInput(addressBar);
        themeGradientBg(addressBar, V023Logic.ROLE_FIELD, 10);
        securityLabel.setTextColor(mutedColor());
        addressOverlay.setVisibility(View.VISIBLE);
        addressBar.requestFocus();
        addressBar.selectAll();
        InputMethodManager imm = (InputMethodManager)
                getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.showSoftInput(addressBar,
                    InputMethodManager.SHOW_IMPLICIT);
        }
    }

    private void hideAddressOverlay() {
        addressOpen = false;
        if (addressOverlay != null) {
            addressOverlay.setVisibility(View.GONE);
        }
        hideSuggestions();
        if (addressBar != null) {
            addressBar.clearFocus();
            InputMethodManager imm = (InputMethodManager)
                    getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(
                        addressBar.getWindowToken(), 0);
            }
        }
    }

    /** 主页壁纸入口菜单（v0.2.15 从设置搬到主页）。 */
    private void showWallpaperMenu() {
        boolean enabled = settings.getWallpaperEnabled();
        boolean custom = V0214Logic.WALLPAPER_MODE_CUSTOM.equals(
                settings.getWallpaperMode());
        List<String> items = new ArrayList<>();
        if (!enabled) {
            items.add("开启壁纸");
            items.add("用相册图片当壁纸");
        } else {
            items.add("换一张壁纸");
            items.add("用相册图片当壁纸");
            if (custom) items.add("恢复每日壁纸");
            items.add("关闭壁纸");
        }
        dialogBuilder()
                .setTitle("主页壁纸")
                .setItems(items.toArray(new String[0]), (d, which) -> {
                    switch (items.get(which)) {
                        case "开启壁纸":
                            settings = copySettingsWallpaper(true,
                                    V0214Logic.WALLPAPER_MODE_BING,
                                    null, null, null);
                            saveBrowserData();
                            refreshWallpaper(false, true);
                            break;
                        case "换一张壁纸":
                            settings = copySettingsWallpaper(null,
                                    V0214Logic.WALLPAPER_MODE_BING,
                                    null, null,
                                    V0214Logic.INSTANCE.nextManualIdx(
                                            settings
                                                    .getWallpaperManualIdx()));
                            saveBrowserData();
                            refreshWallpaper(true);
                            break;
                        case "用相册图片当壁纸":
                            pickCustomWallpaper();
                            break;
                        case "恢复每日壁纸":
                            settings = copySettingsWallpaper(null,
                                    V0214Logic.WALLPAPER_MODE_BING,
                                    "", null, 0);
                            saveBrowserData();
                            refreshWallpaper(false, true);
                            break;
                        case "关闭壁纸":
                            settings = copySettingsWallpaper(false, null,
                                    null, null, null);
                            saveBrowserData();
                            refreshWallpaper(false);
                            break;
                    }
                    refreshHome();
                    applyChromeStyle();
                })
                .show();
    }

    private TextView bottomIcon(String glyph, View.OnClickListener click) {
        TextView t = new TextView(this);
        t.setText(glyph);
        t.setTextSize(24);
        t.setTextColor(iconColor());
        bottomIcons.add(t);
        t.setGravity(Gravity.CENTER);
        t.setOnClickListener(click);
        t.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return t;
    }

    private void updateTabCount() {
        // v0.2.3：多标签方块不显示数字（改回原样），保留空方法兼容调用点
    }

    private void goHome() {
        Tab t = currentTab();
        if (t != null) {
            t.home = true;
            showPage(browserPage);
            showHome();
            refreshHome();
            syncAddressBar();
        }
    }

    private void showSuggestions(String query) {
        // v0.2.18：无痕标签联想不查历史（只给书签），
        // 避免无痕浏览痕迹经联想暴露
        Tab cur = currentTab();
        List<HistoryEntry> hist = cur != null && cur.incognito
                ? new ArrayList<>() : history;
        List<kotlin.Pair<String, String>> items = BrowserDataLogic.INSTANCE
                .suggestions(query, hist, bookmarks, 8);
        suggestBox.removeAllViews();
        if (items.isEmpty()) {
            suggestBox.setVisibility(View.GONE);
            return;
        }
        for (kotlin.Pair<String, String> item : items) {
            TextView row = label(item.getFirst() + "\n" + item.getSecond(),
                    14, fgColor());
            row.setOnClickListener(v -> navigate(item.getSecond()));
            suggestBox.addView(row);
            suggestBox.addView(divider());
        }
        suggestBox.setVisibility(View.VISIBLE);
    }

    private void hideSuggestions() {
        if (suggestBox != null) suggestBox.setVisibility(View.GONE);
    }

    private void findInPage() {
        Tab t = currentTab();
        String text = findInput.getText().toString();
        if (t == null || t.session == null || text.isEmpty()) return;
        t.session.getFinder().find(text, 0);
    }

    // ------------------------------------------------------------ 主页

    /** 壁纸是否正在显示（开 + 已有图；无图时纯色主页不白屏）。 */
    private boolean wallpaperActive() {
        return settings.getWallpaperEnabled() && wallpaperBitmap != null;
    }

    /** 主页毛玻璃底（壁纸时）或主题字段底（纯色时）。 */
    private void homeGlassBg(View view, int cornerDp) {
        if (wallpaperActive()) {
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(V0214Logic.INSTANCE.wallpaperGlassColor(dark()));
            bg.setCornerRadius(dp(cornerDp));
            view.setBackground(bg);
        } else {
            themeGradientBg(view, V023Logic.ROLE_FIELD, cornerDp);
        }
    }

    /** 主页标签文字：壁纸时白字+阴影（不登记主题角色防被覆盖）。 */
    private void homeLabelText(TextView view, boolean muted) {
        if (wallpaperActive()) {
            view.setTextColor(muted
                    ? V0214Logic.INSTANCE.wallpaperMutedTextColor()
                    : V0214Logic.INSTANCE.wallpaperTextColor());
            view.setShadowLayer(dp(2), 0, dp(1), 0x99000000);
        } else {
            themeText(view, muted
                    ? V023Logic.ROLE_MUTED : V023Logic.ROLE_FG);
        }
    }

    private void refreshHome() {
        if (homeContent == null) return;
        homeContent.removeAllViews();
        // v0.2.6：主页搜索框往下移居中（顶部留白 64->120dp）
        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.setPadding(dp(24), dp(V026Logic.HOME_SEARCH_TOP_PADDING_DP), dp(24), dp(20));
        EditText search = new EditText(this);
        search.setHint("搜索或输入网址");
        if (wallpaperActive()) {
            search.setTextColor(
                    V0214Logic.INSTANCE.wallpaperGlassTextColor(dark()));
            search.setHintTextColor(
                    V0214Logic.INSTANCE.wallpaperGlassMutedColor(dark()));
        } else {
            themeInput(search);
        }
        search.setSingleLine(true);
        search.setTextSize(16);
        search.setImeOptions(EditorInfo.IME_ACTION_GO);
        homeGlassBg(search, 22);
        search.setPadding(dp(18), dp(12), dp(18), dp(12));
        search.setOnEditorActionListener((v, a, e) -> {
            navigate(search.getText().toString());
            return true;
        });
        searchRow.addView(search, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        // v0.2.4：扫码入口改正方形扫码图标（四角取景框 + 中心方块）
        ImageView scan = new ImageView(this);
        scan.setImageBitmap(scanIconBitmap());
        scan.setContentDescription("扫码");
        scan.setPadding(dp(14), dp(8), dp(2), dp(8));
        scan.setOnClickListener(v -> startQrScan());
        searchRow.addView(scan, new LinearLayout.LayoutParams(
                dp(V024Logic.SCAN_ICON_SIZE_DP) + dp(16),
                dp(V024Logic.SCAN_ICON_SIZE_DP) + dp(16)));
        homeContent.addView(searchRow);

        // 快捷方式（默认只有 Google，长按编辑/删除，+ 添加）
        LinearLayout grid = new LinearLayout(this);
        homeGrid = grid;
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(dp(24), 0, dp(24), dp(8));
        LinearLayout row = null;
        int col = 0;
        for (int idx = 0; idx < shortcuts.size(); idx++) {
            HomeShortcut sc = shortcuts.get(idx);
            if (col % 4 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                grid.addView(row);
            }
            row.addView(shortcutCell(sc, idx), new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            col++;
        }
        if (col % 4 == 0) {
            row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            grid.addView(row);
        }
        TextView add = new TextView(this);
        add.setText("＋\n添加");
        add.setGravity(Gravity.CENTER);
        add.setTextSize(14);
        homeLabelText(add, true);
        add.setPadding(0, dp(14), 0, dp(14));
        add.setOnClickListener(v -> editShortcut(null));
        row.addView(add, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        homeContent.addView(grid);

        // v0.2.6：书签/代理改正方形入口（与快捷方式同尺寸风格），
        // 不再显示节点信息行；点按分别进书签二级页/代理页
        LinearLayout entryRow = new LinearLayout(this);
        entryRow.setOrientation(LinearLayout.HORIZONTAL);
        entryRow.setPadding(dp(24), dp(8), dp(24), dp(8));
        entryRow.addView(homeEntryCell("★", "书签",
                        v -> showBookmarksPage()),
                new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        entryRow.addView(homeEntryCell("⛨",
                        V0220Logic.INSTANCE.homeProxyStatus(proxy.getScope()),
                        v -> showProxyPage()),
                new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        // v0.2.15 壁纸设置搬到主页（设置页不再重复）
        entryRow.addView(homeEntryCell("▦", "壁纸",
                        v -> showWallpaperMenu()),
                new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        // 与快捷方式 4 列网格对齐的一个空位
        entryRow.addView(new View(this), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        entryRow.addView(new View(this), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        homeContent.addView(entryRow);
    }

    /** 主页正方形入口（书签/代理）：52dp 圆角图标盒 + 下方文字。 */
    private View homeEntryCell(String glyph, String label,
            View.OnClickListener click) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        FrameLayout iconBox = new FrameLayout(this);
        homeGlassBg(iconBox, 14);
        TextView icon = new TextView(this);
        icon.setText(glyph);
        icon.setTextSize(20);
        themeText(icon, V023Logic.ROLE_ACCENT);
        icon.setGravity(Gravity.CENTER);
        iconBox.addView(icon, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        cell.addView(iconBox, new LinearLayout.LayoutParams(
                dp(V026Logic.HOME_ENTRY_BOX_DP),
                dp(V026Logic.HOME_ENTRY_BOX_DP)));
        TextView name = new TextView(this);
        name.setText(label);
        name.setTextSize(12);
        homeLabelText(name, false);
        name.setGravity(Gravity.CENTER);
        name.setMaxLines(1);
        cell.addView(name);
        cell.setPadding(0, dp(8), 0, dp(8));
        cell.setContentDescription(label);
        cell.setOnClickListener(click);
        return cell;
    }

    /** 正方形扫码图标：强调色四角取景框 + 中心小方块，深浅随主题。 */
    private Bitmap scanIconBitmap() {
        int size = dp(V024Logic.SCAN_ICON_SIZE_DP) * 3;
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(accentColor());
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(size * 0.09f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        float inset = size * 0.08f;
        float arm = size * 0.30f;
        float end = size - inset;
        // 四角 L 形取景框（整体正方形）
        canvas.drawLine(inset, inset + arm, inset, inset, paint);
        canvas.drawLine(inset, inset, inset + arm, inset, paint);
        canvas.drawLine(end - arm, inset, end, inset, paint);
        canvas.drawLine(end, inset, end, inset + arm, paint);
        canvas.drawLine(end, end - arm, end, end, paint);
        canvas.drawLine(end, end, end - arm, end, paint);
        canvas.drawLine(inset + arm, end, inset, end, paint);
        canvas.drawLine(inset, end, inset, end - arm, paint);
        // 中心小方块 + 横线，扫码识别感
        paint.setStyle(Paint.Style.FILL);
        float c = size / 2f;
        float half = size * 0.11f;
        canvas.drawRect(c - half, c - half, c + half, c + half, paint);
        return bitmap;
    }

    private View shortcutCell(HomeShortcut sc, int index) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        FrameLayout iconBox = new FrameLayout(this);
        homeGlassBg(iconBox, 14);
        Bitmap favicon = faviconFor(sc.getUrl());
        if (favicon != null) {
            ImageView img = new ImageView(this);
            img.setImageBitmap(favicon);
            img.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            int pad = dp(10);
            img.setPadding(pad, pad, pad, pad);
            iconBox.addView(img, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            TextView icon = new TextView(this);
            String letter = sc.getTitle().isEmpty() ? "?"
                    : sc.getTitle().substring(0, 1).toUpperCase(Locale.ROOT);
            icon.setText(letter);
            icon.setTextSize(20);
            themeText(icon, V023Logic.ROLE_ACCENT);
            icon.setGravity(Gravity.CENTER);
            iconBox.addView(icon, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        }
        cell.addView(iconBox, new LinearLayout.LayoutParams(dp(52), dp(52)));
        TextView name = new TextView(this);
        name.setText(sc.getTitle());
        name.setTextSize(12);
        homeLabelText(name, false);
        name.setGravity(Gravity.CENTER);
        name.setMaxLines(1);
        cell.addView(name);
        cell.setPadding(0, dp(8), 0, dp(8));
        cell.setContentDescription(sc.getTitle());
        cell.setOnClickListener(v -> navigate(sc.getUrl()));
        // v0.2.16 长按拖动换顺序：长按震动进拖动，拖到目标
        // 位置松手保存；长按原地松手仍打开编辑/删除，不冲突。
        cell.setOnLongClickListener(v -> {
            dragShortcut = sc;
            dragCell = cell;
            dragFromIndex = index;
            dragMoved = false;
            cell.performHapticFeedback(
                    HapticFeedbackConstants.LONG_PRESS);
            cell.setScaleX(1.08f);
            cell.setScaleY(1.08f);
            cell.setAlpha(0.85f);
            cell.setElevation(dp(8));
            if (cell.getParent() != null) {
                cell.getParent().requestDisallowInterceptTouchEvent(true);
            }
            return true;
        });
        cell.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    dragDownRawX = event.getRawX();
                    dragDownRawY = event.getRawY();
                    return false;
                case MotionEvent.ACTION_MOVE:
                    if (dragShortcut == sc && dragCell == cell) {
                        float dx = event.getRawX() - dragDownRawX;
                        float dy = event.getRawY() - dragDownRawY;
                        if (V0216Logic.INSTANCE.isDragMove(dx, dy)) {
                            dragMoved = true;
                        }
                        if (dragMoved) {
                            cell.setTranslationX(dx);
                            cell.setTranslationY(dy);
                        }
                        return true;
                    }
                    return false;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (dragShortcut == sc && dragCell == cell) {
                        boolean cancelled = event.getActionMasked()
                                == MotionEvent.ACTION_CANCEL;
                        finishShortcutDrag(sc, index, event, cancelled);
                        return true;
                    }
                    return false;
                default:
                    return false;
            }
        });
        return cell;
    }

    /** 拖动结束：算目标位、保存新顺序；原地松手打开编辑。 */
    private void finishShortcutDrag(HomeShortcut sc, int fromIndex,
            MotionEvent event, boolean cancelled) {
        View cell = dragCell;
        boolean moved = dragMoved;
        dragShortcut = null;
        dragCell = null;
        dragFromIndex = -1;
        dragMoved = false;
        if (cell != null) {
            cell.setTranslationX(0f);
            cell.setTranslationY(0f);
            cell.setScaleX(1f);
            cell.setScaleY(1f);
            cell.setAlpha(1f);
            cell.setElevation(0f);
            if (cell.getParent() != null) {
                cell.getParent().requestDisallowInterceptTouchEvent(false);
            }
        }
        if (cancelled) {
            refreshHome();
            return;
        }
        if (!moved) {
            // 长按原地松手：编辑/删除（原有能力保留）
            editShortcut(sc);
            return;
        }
        int target = fromIndex;
        if (homeGrid != null && cell != null && cell.getHeight() > 0) {
            int[] loc = new int[2];
            homeGrid.getLocationOnScreen(loc);
            float xInGrid = event.getRawX() - loc[0]
                    - homeGrid.getPaddingLeft();
            float yInGrid = event.getRawY() - loc[1]
                    - homeGrid.getPaddingTop();
            int gridWidth = homeGrid.getWidth()
                    - homeGrid.getPaddingLeft() - homeGrid.getPaddingRight();
            int t = V0216Logic.INSTANCE.dragTargetIndex(
                    xInGrid, yInGrid, gridWidth, cell.getHeight(),
                    shortcuts.size(), V0216Logic.HOME_GRID_COLUMNS);
            if (t >= 0) target = t;
        }
        if (target != fromIndex) {
            shortcuts = new ArrayList<>(V0216Logic.INSTANCE
                    .moveItem(shortcuts, fromIndex, target));
            saveBrowserData();
        }
        refreshHome();
    }

    /**
     * 主页收藏网站图标：内存/磁盘缓存命中直接用；未命中经内核
     * （appRoute，fail-closed 不直连）抓首页声明的 icon + /favicon.ico
     * 兜底，成功落盘缓存并刷新主页，失败 30 分钟退避、首字母占位。
     */
    private Bitmap faviconFor(String url) {
        String host = FaviconLogic.INSTANCE.cacheKey(url);
        if (host == null) return null;
        Bitmap cached = faviconCache.get(host);
        if (cached != null) return cached;
        File cacheFile = new File(new File(getFilesDir(), "favicon"),
                V022Logic.INSTANCE.faviconCacheFileName(host));
        if (cacheFile.exists()) {
            Bitmap disk = BitmapFactory.decodeFile(cacheFile.getAbsolutePath());
            if (disk != null) {
                faviconCache.put(host, disk);
                return disk;
            }
            cacheFile.delete();
        }
        long lastFail = faviconFailAt.getOrDefault(host, 0L);
        if (!V022Logic.INSTANCE.faviconRetryAllowed(lastFail,
                System.currentTimeMillis())) {
            return null;
        }
        if (!faviconInFlight.add(host)) return null;
        new Thread(() -> {
            Bitmap fetched = null;
            try {
                java.util.List<String> candidates = new ArrayList<>();
                try {
                    String html = ProxyHttp.INSTANCE.getText(
                            FaviconLogic.INSTANCE.siteOrigin(url) + "/",
                            proxy.appRoute(), null, 256 * 1024);
                    candidates.addAll(FaviconLogic.INSTANCE
                            .extractIconUrls(html, url));
                } catch (Throwable ignored) {
                }
                String fallback = FaviconLogic.INSTANCE.fallbackIconUrl(url);
                if (fallback != null && !candidates.contains(fallback)) {
                    candidates.add(fallback);
                }
                for (String candidate : candidates) {
                    try {
                        kotlin.Pair<byte[], String> resp =
                                ProxyHttp.INSTANCE.getBytes(candidate,
                                        proxy.appRoute(), null,
                                        512 * 1024, 8000, 10000);
                        byte[] bytes = resp.getFirst();
                        fetched = BitmapFactory.decodeByteArray(
                                bytes, 0, bytes.length);
                        if (fetched != null) break;
                    } catch (Throwable ignored) {
                    }
                }
            } catch (Throwable ignored) {
            }
            faviconInFlight.remove(host);
            if (fetched != null) {
                faviconCache.put(host, fetched);
                faviconFailAt.remove(host);
                try {
                    cacheFile.getParentFile().mkdirs();
                    try (java.io.FileOutputStream out =
                            new java.io.FileOutputStream(cacheFile)) {
                        fetched.compress(Bitmap.CompressFormat.PNG, 100, out);
                    }
                } catch (Throwable ignored) {
                }
                handler.post(this::refreshHome);
            } else {
                faviconFailAt.put(host, System.currentTimeMillis());
                log("[favicon] 抓取失败 " + host + "，首字母占位");
            }
        }, "favicon").start();
        return null;
    }

    private void editShortcut(HomeShortcut existing) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        EditText titleInput = new EditText(this);
        themeInput(titleInput);
        titleInput.setHint("名称");
        if (existing != null) titleInput.setText(existing.getTitle());
        box.addView(titleInput);
        EditText urlInput = new EditText(this);
        themeInput(urlInput);
        urlInput.setHint("网址 https://example.com");
        if (existing != null) urlInput.setText(existing.getUrl());
        box.addView(urlInput);
        AlertDialog.Builder b = dialogBuilder()
                .setTitle(existing == null ? "添加网站" : "编辑网站")
                .setView(box)
                .setPositiveButton("保存", (d, w) -> {
                    String url = urlInput.getText().toString().trim();
                    if (!url.startsWith("http")) url = "https://" + url;
                    String title = titleInput.getText().toString().trim();
                    if (title.isEmpty()) title = hostOf(url);
                    HomeShortcut sc = new HomeShortcut(
                            existing != null ? existing.getId()
                                    : UUID.randomUUID().toString(),
                            title, url);
                    shortcuts = new ArrayList<>(BrowserDataLogic.INSTANCE
                            .upsertShortcut(shortcuts, sc));
                    saveBrowserData();
                    refreshHome();
                })
                .setNegativeButton("取消", null);
        if (existing != null) {
            b.setNeutralButton("删除", (d, w) -> {
                shortcuts = new ArrayList<>(BrowserDataLogic.INSTANCE
                        .removeShortcut(shortcuts, existing.getId()));
                saveBrowserData();
                refreshHome();
            });
        }
        b.show();
    }

    /** 主页延迟数字：当前生效侧（浏览器开看浏览器侧，只开系统看系统侧）。 */
    private String latencyText() {
        if (proxy.getBrowserEnabled()) return latencyText(ProxySide.BROWSER);
        if (proxy.getSystemEnabled()) return latencyText(ProxySide.SYSTEM);
        return "--";
    }

    private String latencyText(ProxySide side) {
        boolean enabled = side == ProxySide.BROWSER
                ? proxy.getBrowserEnabled() : proxy.getSystemEnabled();
        boolean busy = side == ProxySide.BROWSER
                ? browserLatencyBusy : systemLatencyBusy;
        Long ms = side == ProxySide.BROWSER
                ? browserLatencyMs : systemLatencyMs;
        // v0.2.18：节点连续测速失败明确显示「节点不通」，
        // 不假装已连接；点数字可重测
        if (enabled && !busy && proxy.healthHint(side) != null) {
            return proxy.healthHint(side);
        }
        return V0211Logic.INSTANCE.latencyText(enabled, busy, ms);
    }

    private void measureLatency() {
        if (proxy.getBrowserEnabled()) measureLatency(ProxySide.BROWSER);
        else if (proxy.getSystemEnabled()) measureLatency(ProxySide.SYSTEM);
    }

    /** 分侧测延迟：点哪侧数字测哪侧，generate_204 经本侧出站（链式测整链）。 */
    private void measureLatency(ProxySide side) {
        measureLatency(side, false);
    }

    private void measureLatency(ProxySide side, boolean auto) {
        if (side == ProxySide.BROWSER) {
            if (browserLatencyBusy) return;
            browserLatencyBusy = true;
            browserLatencySignature = latencySignature(side);
            browserLatencyAutoAtMs = SystemClock.elapsedRealtime();
        } else {
            if (systemLatencyBusy) return;
            systemLatencyBusy = true;
            systemLatencySignature = latencySignature(side);
            systemLatencyAutoAtMs = SystemClock.elapsedRealtime();
        }
        refreshHome();
        if ("proxy".equals(currentListKind)) showProxyPage();
                            else if ("subscription".equals(currentListKind)) showSubscriptionPage();
        proxy.measureLatency(side, ms -> {
            handler.post(() -> {
                if (side == ProxySide.BROWSER) {
                    browserLatencyBusy = false;
                    browserLatencyMs = ms;
                } else {
                    systemLatencyBusy = false;
                    systemLatencyMs = ms;
                }
                refreshHome();
                syncBrowserProxyNotification();
                if ("proxy".equals(currentListKind)) showProxyPage();
                            else if ("subscription".equals(currentListKind)) showSubscriptionPage();
            });
            return kotlin.Unit.INSTANCE;
        });
    }

    /** 本侧测速签名（开关/选择/模式/链式），自动测速防重复用。 */
    private String latencySignature(ProxySide side) {
        NodeStore.State st = proxy.getState();
        if (side == ProxySide.BROWSER) {
            return V0212Logic.INSTANCE.latencySignature(
                    proxy.getBrowserEnabled(), st.getSelectedId(),
                    st.getDomesticId(), st.getForeignId(),
                    st.getRouteMode().name(), proxy.chainEnabled(side));
        }
        return V0212Logic.INSTANCE.latencySignature(
                proxy.getSystemEnabled(), st.getSystemSelectedId(),
                st.getSystemDomesticId(), st.getSystemForeignId(),
                st.getSystemRouteMode().name(), proxy.chainEnabled(side));
    }

    /**
     * v0.2.12 延迟自动测：进代理页（force=false，从未测/过期才测）
     * 与内核重建就绪后（force=true，开关打开/配置变化后测新配置）
     * 各触发一次分侧 generate_204。没开的侧不测显示 --，测不通
     * 显示 -- 不假装有数；无后台周期轮询，防耗电。分侧路径沿用
     * v0.2.11（Clash API 按出站 tag，链式测整链，WG 例外同前）。
     */
    private void maybeAutoMeasureLatency(boolean force) {
        if (!foreground) return;
        long now = SystemClock.elapsedRealtime();
        for (ProxySide side : ProxySide.values()) {
            boolean enabled = side == ProxySide.BROWSER
                    ? proxy.getBrowserEnabled() : proxy.getSystemEnabled();
            boolean busy = side == ProxySide.BROWSER
                    ? browserLatencyBusy : systemLatencyBusy;
            String lastSig = side == ProxySide.BROWSER
                    ? browserLatencySignature : systemLatencySignature;
            long lastAt = side == ProxySide.BROWSER
                    ? browserLatencyAutoAtMs : systemLatencyAutoAtMs;
            if (V0212Logic.INSTANCE.shouldAutoMeasure(enabled, busy,
                    latencySignature(side), lastSig, lastAt, now, force)) {
                measureLatency(side, true);
            }
        }
    }

    // ------------------------------------------------------------ 悬浮键

    private TextView makeFab(String text, int bgColor, int cornerDp) {
        TextView fab = new TextView(this);
        fab.setText(text);
        fab.setTextSize(15);
        fab.setTextColor(Color.WHITE);
        fab.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(dp(cornerDp));
        fab.setBackground(bg);
        fab.setElevation(dp(4));
        return fab;
    }

    private void buildFabs() {
        translateFab = makeFab("译", accentColor(), 22);
        // 连接悬浮键一直显示（v0.2.5）：小长方形内「已连接/未连接」
        vpnFab = makeFab("未连接",
                V025Logic.INSTANCE.connectionFabColor(false),
                V025Logic.CONNECTION_FAB_CORNER_DP);
        vpnFab.setTextSize(12);
        vpnFab.setTypeface(Typeface.DEFAULT_BOLD);
        FrameLayout.LayoutParams lp1 = new FrameLayout.LayoutParams(dp(44), dp(44));
        FrameLayout.LayoutParams lp2 = new FrameLayout.LayoutParams(
                dp(V025Logic.CONNECTION_FAB_WIDTH_DP),
                dp(V025Logic.CONNECTION_FAB_HEIGHT_DP));
        contentFrame.addView(translateFab, lp1);
        contentFrame.addView(vpnFab, lp2);
        edgeHint = new TextView(this);
        edgeHint.setText("‹");
        edgeHint.setTextSize(28);
        themeText(edgeHint, V023Logic.ROLE_ACCENT);
        edgeHint.setVisibility(View.GONE);
        contentFrame.addView(edgeHint, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL));
        // 下拉刷新指示（v0.2.6）：顶部居中小胶囊，平时隐藏
        pullRefreshHint = new TextView(this);
        pullRefreshHint.setText("下拉刷新");
        pullRefreshHint.setTextSize(13);
        pullRefreshHint.setTextColor(Color.WHITE);
        pullRefreshHint.setGravity(Gravity.CENTER);
        pullRefreshHint.setPadding(dp(14), dp(6), dp(14), dp(6));
        GradientDrawable hintBg = new GradientDrawable();
        hintBg.setColor(0xCC000000);
        hintBg.setCornerRadius(dp(16));
        pullRefreshHint.setBackground(hintBg);
        pullRefreshHint.setVisibility(View.GONE);
        FrameLayout.LayoutParams hintLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        hintLp.topMargin = dp(12);
        contentFrame.addView(pullRefreshHint, hintLp);
        setupPullRefresh();
        // 点按/长按/拖动统一在 attachDrag 里自管判定（v0.2.4）：
        // 拖动位移超阈值取消长按，长按不动才触发，避免拖 vpn 就断开
        attachDrag(translateFab, true, this::toggleTranslate,
                this::showTranslateMenu);
        attachDrag(vpnFab, false, this::showProxyPage, () -> {
            // 长按断开代理（v0.2.20 单范围）；未连接时长按不做事
            if (proxy.getScope() == ProxyScope.OFF) {
                return;
            }
            applyScope(ProxyScope.OFF);
            updateFabs();
            refreshHome();
            toast("代理已断开");
        });
        contentFrame.post(this::positionFabs);
    }

    private void positionFabs() {
        int w = contentFrame.getWidth();
        int h = contentFrame.getHeight();
        if (w == 0 || h == 0) return;
        placeFab(translateFab, settings.getTranslateFabXFraction(),
                settings.getTranslateFabYFraction(), w, h);
        placeFab(vpnFab, settings.getVpnFabXFraction(),
                settings.getVpnFabYFraction(), w, h);
    }

    private void placeFab(View fab, float xFraction, float yFraction, int w, int h) {
        int fw = fab.getLayoutParams() != null
                ? fab.getLayoutParams().width : dp(44);
        int fh = fab.getLayoutParams() != null
                ? fab.getLayoutParams().height : dp(44);
        float x = xFraction < 0 ? w - fw - dp(12) : xFraction * (w - fw);
        float y = yFraction * (h - fh);
        fab.setX(Math.max(0, Math.min(x, w - fw)));
        fab.setY(Math.max(0, Math.min(y, h - fh)));
    }

    /**
     * 悬浮键手势：全程消费触摸、自管点按/长按/拖动三判定。
     * 位移超阈值 = 拖动（取消长按计时，只移动记位置）；
     * 按住不动满长按时长 = 长按；其余抬手 = 点按。
     * 旧版监听 return false 让 View 长按计时照跑、拖动后又消费 MOVE
     * 使 View 无法取消长按，拖 vpn 超过长按时长就误触发断开。
     */
    private void attachDrag(View fab, boolean isTranslate,
            Runnable onTap, Runnable onLongPress) {
        final float[] down = new float[4];
        final boolean[] moved = new boolean[1];
        final boolean[] longPressed = new boolean[1];
        final Runnable[] longPressTask = new Runnable[1];
        fab.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    down[0] = event.getRawX();
                    down[1] = event.getRawY();
                    down[2] = v.getX();
                    down[3] = v.getY();
                    moved[0] = false;
                    longPressed[0] = false;
                    v.setPressed(true);
                    longPressTask[0] = () -> {
                        if (!moved[0]) {
                            longPressed[0] = true;
                            v.setPressed(false);
                            onLongPress.run();
                        }
                    };
                    handler.postDelayed(longPressTask[0],
                            V024Logic.FAB_LONG_PRESS_MS);
                    return true;
                }
                case MotionEvent.ACTION_MOVE: {
                    float dx = event.getRawX() - down[0];
                    float dy = event.getRawY() - down[1];
                    if (!moved[0] && V024Logic.INSTANCE.exceedsDragThreshold(
                            dx, dy, dp(V024Logic.FAB_DRAG_THRESHOLD_DP))) {
                        moved[0] = true;
                        // 拖动开始：取消长按，绝不触发断开/菜单
                        if (longPressTask[0] != null) {
                            handler.removeCallbacks(longPressTask[0]);
                        }
                    }
                    if (moved[0] && !longPressed[0]) {
                        int w = contentFrame.getWidth();
                        int h = contentFrame.getHeight();
                        v.setX(Math.max(0, Math.min(down[2] + dx,
                                w - v.getWidth())));
                        v.setY(Math.max(0, Math.min(down[3] + dy,
                                h - v.getHeight())));
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    if (longPressTask[0] != null) {
                        handler.removeCallbacks(longPressTask[0]);
                    }
                    v.setPressed(false);
                    if (longPressed[0]) return true;
                    if (moved[0]) {
                        // 贴边并记位置
                        int w = contentFrame.getWidth();
                        int h = contentFrame.getHeight();
                        float targetX = v.getX() + v.getWidth() / 2f < w / 2f
                                ? dp(8) : w - v.getWidth() - dp(8);
                        v.animate().x(targetX).setDuration(150).start();
                        float xFrac = (w - v.getWidth()) > 0
                                ? targetX / (w - v.getWidth()) : 1f;
                        float yFrac = (h - v.getHeight()) > 0
                                ? v.getY() / (h - v.getHeight()) : 0.7f;
                        if (isTranslate) {
                            settings = copySettings(null, null, null, null, null,
                                    null, xFrac, yFrac, null, null, null);
                        } else {
                            settings = copySettings(null, null, null, null, null,
                                    null, null, null, xFrac, yFrac, null);
                        }
                        saveBrowserData();
                    } else {
                        onTap.run();
                    }
                    return true;
                }
                case MotionEvent.ACTION_CANCEL: {
                    if (longPressTask[0] != null) {
                        handler.removeCallbacks(longPressTask[0]);
                    }
                    v.setPressed(false);
                    return true;
                }
                default:
                    return true;
            }
        });
    }

    private void updateFabs() {
        updateTabCount();
        if (translateFab == null) return;
        Tab tab = currentTab();
        boolean onWeb = tab != null && !tab.home
                && browserPage.getVisibility() == View.VISIBLE;
        boolean fabHidden = tab != null && AutoTranslateLogic.INSTANCE.matches(
                settings.getTranslateFabHiddenDomains(), tab.url);
        translateFab.setVisibility(onWeb && !fabHidden ? View.VISIBLE : View.GONE);
        translateFab.setText(tab != null && tab.translated ? "原" : "译");
        // 连接悬浮键一直显示（v0.2.5）：开/关代理都在，文案/底色随状态
        boolean proxyOn = proxy.getBrowserEnabled() || proxy.getSystemEnabled();
        vpnFab.setVisibility(browserPage.getVisibility() == View.VISIBLE
                ? View.VISIBLE : View.GONE);
        vpnFab.setText(V025Logic.INSTANCE.connectionFabText(proxyOn));
        Drawable fabBg = vpnFab.getBackground();
        if (fabBg instanceof GradientDrawable) {
            ((GradientDrawable) fabBg).setColor(
                    V025Logic.INSTANCE.connectionFabColor(proxyOn));
        }
    }

    // ------------------------------------------------------------ 边缘手势

    /**
     * 下拉刷新（v0.2.6，v0.2.10 修误触发）：只观察 GeckoView 触摸
     * 不拦截（return false，页面滚动/点击照常），页面在顶部
     * （ScrollDelegate scrollY<=0）时竖直下拉超触发距离松手 reload。
     * v0.2.10 三道门（V0210Logic）：设置开关关、muse.ai（含子域）、
     * 触点下内部滚动容器还能往上滚（扩展桥上报，见 content.js 的
     * pull-scroll-state）时都不刷新。内部容器滚到顶后桥上报变
     * false 并重置下拉起点，须再继续拉满触发距离才刷新。
     * 起点在左右边缘手势区、主页、全屏、横向滑动占主导时同样不触发。
     */
    private boolean pullInnerBlocksRefresh(Tab t) {
        return pullInnerCanScrollUp
                && V0210Logic.INSTANCE.innerStateApplies(
                        pullInnerReportAtMs, pullGestureStartMs,
                        pullInnerReportUrl, t != null ? t.url : "");
    }

    private boolean pullRefreshDecision(Tab t, View v, float dy, float dx,
            int thresholdDp) {
        return V0210Logic.INSTANCE.pullRefreshShouldTrigger(
                settings.getPullRefreshEnabled(), t.url,
                pullInnerBlocksRefresh(t),
                dy, dx, t.scrollY, dp(thresholdDp),
                pullStartX, v.getWidth(),
                dp(V026Logic.EDGE_GESTURE_ZONE_DP),
                t.home, fullscreen);
    }

    private void setupPullRefresh() {
        geckoView.setOnTouchListener((v, event) -> {
            Tab t = currentTab();
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    pullStartX = event.getX();
                    pullStartY = event.getY();
                    pullLastMoveY = event.getY();
                    pullGestureStartMs = SystemClock.uptimeMillis();
                    pullTracking = t != null && !t.home && !fullscreen
                            && settings.getPullRefreshEnabled()
                            && !V0210Logic.INSTANCE
                                    .isPullRefreshExcludedHost(t.url)
                            && t.scrollY <= 0
                            && event.getPointerCount() == 1;
                    break;
                case MotionEvent.ACTION_MOVE: {
                    pullLastMoveY = event.getY();
                    if (!pullTracking || t == null) break;
                    float dy = event.getY() - pullStartY;
                    float dx = event.getX() - pullStartX;
                    boolean show = pullRefreshDecision(t, v, dy, dx,
                            V026Logic.PULL_REFRESH_SHOW_DP);
                    if (show) {
                        pullRefreshHint.setText(V026Logic.INSTANCE
                                .pullRefreshHint(dy,
                                        dp(V026Logic
                                                .PULL_REFRESH_TRIGGER_DP)));
                        pullRefreshHint.setVisibility(View.VISIBLE);
                    } else {
                        pullRefreshHint.setVisibility(View.GONE);
                    }
                    break;
                }
                case MotionEvent.ACTION_UP: {
                    pullRefreshHint.setVisibility(View.GONE);
                    if (pullTracking && t != null && t.session != null) {
                        float dy = event.getY() - pullStartY;
                        float dx = event.getX() - pullStartX;
                        if (pullRefreshDecision(t, v, dy, dx,
                                V026Logic.PULL_REFRESH_TRIGGER_DP)) {
                            log("[page] 下拉刷新 " + hostOfTab(t, t.url));
                            t.session.reload();
                        }
                    }
                    pullTracking = false;
                    break;
                }
                default:
                    pullRefreshHint.setVisibility(View.GONE);
                    pullTracking = false;
                    break;
            }
            return false; // 不拦截：页面照常滚动/点击
        });
    }

    private void buildEdgeGestures() {
        for (int side = 0; side < 2; side++) {
            final boolean left = side == 0;
            View strip = new View(this);
            themeBg(strip, V023Logic.ROLE_TRANSPARENT);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    dp(20), ViewGroup.LayoutParams.MATCH_PARENT,
                    left ? Gravity.START : Gravity.END);
            contentFrame.addView(strip, lp);
            strip.post(() -> {
                if (Build.VERSION.SDK_INT >= 29) {
                    strip.setSystemGestureExclusionRects(java.util.Collections
                            .singletonList(new android.graphics.Rect(
                                    0, 0, strip.getWidth(), strip.getHeight())));
                }
            });
            final float[] startX = new float[1];
            strip.setOnTouchListener((v, event) -> {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startX[0] = event.getRawX();
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = event.getRawX() - startX[0];
                        boolean trigger = left ? dx > dp(24) : dx < -dp(24);
                        if (trigger) {
                            edgeHint.setText(left ? "‹" : "›");
                            FrameLayout.LayoutParams hintLp =
                                    (FrameLayout.LayoutParams) edgeHint
                                            .getLayoutParams();
                            hintLp.gravity = Gravity.CENTER_VERTICAL
                                    | (left ? Gravity.START : Gravity.END);
                            edgeHint.setLayoutParams(hintLp);
                            edgeHint.setVisibility(View.VISIBLE);
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP: {
                        float dx = event.getRawX() - startX[0];
                        edgeHint.setVisibility(View.GONE);
                        Tab t = currentTab();
                        if (t != null && !t.home) {
                            if (left && dx > dp(56) && t.canBack) t.session.goBack();
                            if (!left && dx < -dp(56) && t.canForward) {
                                t.session.goForward();
                            }
                        }
                        return true;
                    }
                    default:
                        edgeHint.setVisibility(View.GONE);
                        return true;
                }
            });
        }
    }

    // ------------------------------------------------------------ 列表页脚手架

    private void buildListPage() {
        listPage = new LinearLayout(this);
        listPage.setOrientation(LinearLayout.VERTICAL);
        themeBg(listPage, V023Logic.ROLE_BG);
        listHeader = new LinearLayout(this);
        listHeader.setOrientation(LinearLayout.HORIZONTAL);
        listHeader.setGravity(Gravity.CENTER_VERTICAL);
        listPage.addView(listHeader, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        listScroll = new ScrollView(this);
        listScroll.setFillViewport(true);
        listContent = new LinearLayout(this);
        listContent.setOrientation(LinearLayout.VERTICAL);
        listScroll.addView(listContent, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        // v0.2.9：内容区显式 weight 占满剩余高度，页脚贴底，
        // 不靠 wrap_content 隐式撑开（代理页空白回归）
        listPage.addView(listScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0,
                V029Logic.LIST_CONTENT_WEIGHT));
        listFooter = new LinearLayout(this);
        listFooter.setOrientation(LinearLayout.VERTICAL);
        listPage.addView(listFooter, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(listPage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        listPage.setVisibility(View.GONE);
    }

    private void openListPage(String kind, String title) {
        currentListKind = kind;
        listHeader.removeAllViews();
        listContent.removeAllViews();
        listFooter.removeAllViews();
        // v0.2.9：重置标签页贴底布局残留（minimumHeight/滚动位置），
        // 否则切到代理页内容被顶出可视区只剩开关；同时收键盘并
        // 重新派发 insets，清掉残留 IME 底部 padding 把页脚顶到中间
        if (V029Logic.INSTANCE.shouldResetListState(kind)) {
            listContent.setMinimumHeight(0);
            listScroll.scrollTo(0, 0);
            listScroll.post(() -> listScroll.scrollTo(0, 0));
            View focused = getCurrentFocus();
            if (focused != null) {
                focused.clearFocus();
                InputMethodManager imm = (InputMethodManager)
                        getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.hideSoftInputFromWindow(focused.getWindowToken(), 0);
                }
            }
            root.requestApplyInsets();
        }
        listHeader.addView(textButton("‹ 返回", v -> {
            showPage(browserPage);
            updateFabs();
        }));
        TextView t = label(title, 17, fgColor());
        t.setTypeface(Typeface.DEFAULT_BOLD);
        listHeader.addView(t, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        showPage(listPage);
        updateFabs();
    }

    private void showPage(View page) {
        hideAddressOverlay();
        browserPage.setVisibility(page == browserPage ? View.VISIBLE : View.GONE);
        listPage.setVisibility(page == listPage ? View.VISIBLE : View.GONE);
        logPage.setVisibility(page == logPage ? View.VISIBLE : View.GONE);
        if (errorPage != null) {
            errorPage.setVisibility(page == errorPage ? View.VISIBLE : View.GONE);
        }
        applyChromeStyle();
    }

    // ------------------------------------------------------------ 标签页

    private void showTabsPage() {
        openListPage("tabs", "标签");
        // 贴底从下往上排：用 spacer 把列表推到底部，最新在最下
        View spacer = new View(this);
        listContent.addView(spacer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        listContent.setMinimumHeight(getResources().getDisplayMetrics().heightPixels
                - dp(220));
        for (int i = 0; i < tabs.size(); i++) {
            final int index = i;
            Tab tab = tabs.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(16), dp(13), dp(8), dp(13));
            TextView title = new TextView(this);
            title.setText((i == activeTab ? "✓ " : "")
                    + (tab.incognito ? "无痕 · " : "")
                    + (tab.home ? "主页" : tab.title));
            title.setTextSize(16);
            themeText(title, V023Logic.ROLE_FG);
            title.setMaxLines(1);
            row.addView(title, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView close = new TextView(this);
            close.setText("✕");
            close.setTextSize(16);
            themeText(close, V023Logic.ROLE_MUTED);
            close.setPadding(dp(12), dp(4), dp(12), dp(4));
            close.setOnClickListener(v -> {
                closeTab(index);
                showTabsPage();
            });
            row.addView(close);
            row.setOnClickListener(v -> switchTab(index));
            listContent.addView(row);
            listContent.addView(divider());
        }
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER);
        footer.addView(textButton("新标签", v -> newTab(HOME, false, true)));
        footer.addView(textButton("无痕标签", v -> newTab(HOME, true, true)));
        if (!recentlyClosed.isEmpty()) {
            footer.addView(textButton("最近关闭", v -> showRecentlyClosed()));
        }
        listFooter.addView(footer);
    }

    private void showRecentlyClosed() {
        String[] items = new String[recentlyClosed.size()];
        for (int i = 0; i < items.length; i++) {
            items[i] = recentlyClosed.get(i).getTitle();
        }
        dialogBuilder()
                .setTitle("最近关闭")
                .setItems(items, (d, which) ->
                        openUrlNewTab(recentlyClosed.get(which).getUrl(), false))
                .setNegativeButton("取消", null)
                .show();
    }

    // ------------------------------------------------------------ 书签/历史

    private void toggleBookmarkCurrent() {
        Tab tab = currentTab();
        if (tab == null || tab.home || !tab.url.startsWith("http")) return;
        List<Bookmark> next = BrowserDataLogic.INSTANCE.toggleBookmark(
                bookmarks, tab.title, tab.url);
        bookmarks.clear();
        bookmarks.addAll(next);
        saveBrowserData();
        syncAddressBar();
        toast(BrowserDataLogic.INSTANCE.isBookmarked(bookmarks, tab.url)
                ? "已收藏" : "已取消收藏");
    }

    private void showBookmarksPage() {
        openListPage("bookmarks", "书签");
        listHeader.addView(textButton("添加", v -> editBookmark(null)));
        if (bookmarks.isEmpty()) {
            listContent.addView(label("还没有书签", 14, mutedColor()));
        }
        for (Bookmark bm : new ArrayList<>(bookmarks)) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(16), dp(12), dp(8), dp(12));
            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            TextView t = new TextView(this);
            t.setText(bm.getTitle());
            t.setTextSize(16);
            themeText(t, V023Logic.ROLE_FG);
            t.setMaxLines(1);
            texts.addView(t);
            TextView u = new TextView(this);
            u.setText(bm.getUrl());
            u.setTextSize(12);
            themeText(u, V023Logic.ROLE_MUTED);
            u.setMaxLines(1);
            texts.addView(u);
            row.addView(texts, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView edit = new TextView(this);
            edit.setText("编辑");
            themeText(edit, V023Logic.ROLE_ACCENT);
            edit.setPadding(dp(10), dp(6), dp(10), dp(6));
            edit.setOnClickListener(v -> editBookmark(bm));
            row.addView(edit);
            row.setOnClickListener(v -> navigate(bm.getUrl()));
            row.setOnLongClickListener(v -> {
                dialogBuilder()
                        .setTitle(bm.getTitle())
                        .setItems(new String[]{"新标签打开", "编辑", "删除"},
                                (d, which) -> {
                                    if (which == 0) openUrlNewTab(bm.getUrl(), false);
                                    if (which == 1) editBookmark(bm);
                                    if (which == 2) {
                                        bookmarks.remove(bm);
                                        saveBrowserData();
                                        showBookmarksPage();
                                    }
                                })
                        .show();
                return true;
            });
            listContent.addView(row);
            listContent.addView(divider());
        }
    }

    private void editBookmark(Bookmark existing) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        EditText titleInput = new EditText(this);
        themeInput(titleInput);
        titleInput.setHint("标题");
        if (existing != null) titleInput.setText(existing.getTitle());
        box.addView(titleInput);
        EditText urlInput = new EditText(this);
        themeInput(urlInput);
        urlInput.setHint("网址");
        if (existing != null) urlInput.setText(existing.getUrl());
        box.addView(urlInput);
        dialogBuilder()
                .setTitle(existing == null ? "添加书签" : "编辑书签")
                .setView(box)
                .setPositiveButton("保存", (d, w) -> {
                    Bookmark validated = BrowserDataLogic.INSTANCE
                            .validateBookmarkInput(titleInput.getText().toString(),
                                    urlInput.getText().toString());
                    if (validated == null) {
                        toast("网址格式不正确");
                        return;
                    }
                    List<Bookmark> next;
                    if (existing == null) {
                        next = BrowserDataLogic.INSTANCE.addBookmark(
                                bookmarks, validated.getTitle(),
                                validated.getUrl());
                    } else {
                        next = BrowserDataLogic.INSTANCE.updateBookmark(
                                bookmarks, existing.getUrl(),
                                titleInput.getText().toString(),
                                urlInput.getText().toString());
                    }
                    bookmarks.clear();
                    bookmarks.addAll(next);
                    saveBrowserData();
                    showBookmarksPage();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showHistoryPage() {
        openListPage("history", "历史记录");
        listHeader.addView(textButton("清空", v -> {
            history.clear();
            saveBrowserData();
            showHistoryPage();
        }));
        if (history.isEmpty()) {
            listContent.addView(label("还没有历史记录", 14, mutedColor()));
        }
        SimpleDateFormat fmt = new SimpleDateFormat("MM-dd HH:mm", Locale.ROOT);
        for (HistoryEntry entry : new ArrayList<>(history)) {
            viaRow(entry.getTitle(),
                    fmt.format(new Date(entry.getVisitedAt())) + " · "
                            + hostOf(entry.getUrl()),
                    null, v -> navigate(entry.getUrl()));
        }
    }

    // ------------------------------------------------------------ 下载列表

    private void showDownloadsPage() {
        openListPage("downloads", "下载");
        // v0.2.22 BT 入口
        viaRow("添加磁力链接", "粘贴 magnet: 链接，可选走节点/直连",
                null, v -> addMagnetDialog());
        viaRow("添加种子文件", "选择本地 .torrent 文件",
                null, v -> pickTorrentFile());
        if (downloads.isEmpty()) {
            listContent.addView(label("还没有下载", 14, mutedColor()));
            return;
        }
        // v0.2.21 Via 式：下载中 / 已完成 / 失败分区分组，
        // 每行文件名 + 大小/进度/速度/剩余，下载中带进度条
        for (String section : V0221Logic.INSTANCE.getDOWNLOAD_SECTIONS()) {
            boolean any = false;
            for (DownloadRecord d : new ArrayList<>(downloads)) {
                String dSection = isBt(d)
                        ? V0222Logic.INSTANCE.btSection(d.getStatus())
                        : V0221Logic.INSTANCE.downloadSection(d.getStatus());
                if (!section.equals(dSection)) {
                    continue;
                }
                if (!any) {
                    viaSection(section);
                    any = true;
                }
                addDownloadRow(d);
            }
        }
    }

    private void addDownloadRow(DownloadRecord d) {
        String subtitle;
        if (isBt(d)) {
            String state = V0222Logic.INSTANCE.btStateLabel(
                    d.getStatus(), 0);
            if ("RUNNING".equals(d.getStatus())) {
                subtitle = V0222Logic.INSTANCE.routeLabel(d.getBtRoute())
                        + " · " + DownloadSpeedLogic.INSTANCE
                        .progressLabel(d.getDownloadedBytes(),
                                d.getTotalBytes(),
                                d.getSpeedBytesPerSec());
            } else if ("SEEDING".equals(d.getStatus())) {
                subtitle = V0222Logic.INSTANCE.routeLabel(d.getBtRoute())
                        + " · 做种中 · " + DownloadSpeedLogic.INSTANCE
                        .formatBytes(d.getDownloadedBytes());
            } else if ("FAILED".equals(d.getStatus())) {
                subtitle = V0222Logic.INSTANCE.routeLabel(d.getBtRoute())
                        + " · 失败"
                        + (d.getError() != null ? " · " + d.getError() : "");
            } else {
                subtitle = V0222Logic.INSTANCE.routeLabel(d.getBtRoute())
                        + " · " + state + " · "
                        + DownloadSpeedLogic.INSTANCE.formatBytes(
                                d.getDownloadedBytes());
            }
            TextView btTitle = viaRow(d.getFileName(), subtitle, "⋯",
                    v -> onBtTap(d));
            View btRow = (View) btTitle.getParent().getParent();
            btRow.setOnLongClickListener(v -> {
                showBtMenu(d);
                return true;
            });
            if (btRow instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) btRow;
                for (int i = 0; i < g.getChildCount(); i++) {
                    View child = g.getChildAt(i);
                    child.setOnClickListener(v -> onBtTap(d));
                    child.setOnLongClickListener(v -> {
                        showBtMenu(d);
                        return true;
                    });
                    if (child instanceof TextView && "⋯".equals(
                            ((TextView) child).getText().toString())) {
                        child.setPadding(dp(12), dp(8), dp(4), dp(8));
                        child.setOnClickListener(v -> showBtMenu(d));
                    }
                }
            }
            if ("RUNNING".equals(d.getStatus())
                    || "PAUSED".equals(d.getStatus())) {
                ProgressBar bar = new ProgressBar(this, null,
                        android.R.attr.progressBarStyleHorizontal);
                int percent = V0221Logic.INSTANCE.progressPercent(
                        d.getDownloadedBytes(), d.getTotalBytes());
                bar.setMax(100);
                if (percent < 0) bar.setIndeterminate(true);
                else bar.setProgress(percent);
                LinearLayout.LayoutParams lp =
                        new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, dp(3));
                lp.setMargins(dp(16), 0, dp(16), dp(6));
                bar.setLayoutParams(lp);
                listContent.addView(bar);
            }
            return;
        }
        if ("RUNNING".equals(d.getStatus())) {
            subtitle = DownloadSpeedLogic.INSTANCE.progressLabel(
                    d.getDownloadedBytes(), d.getTotalBytes(),
                    d.getSpeedBytesPerSec());
        } else if ("PAUSED".equals(d.getStatus())) {
            subtitle = V0213Logic.INSTANCE.pausedLabel(
                    d.getDownloadedBytes(), d.getTotalBytes());
        } else if ("DONE".equals(d.getStatus())) {
            subtitle = "已完成 · " + DownloadSpeedLogic.INSTANCE
                    .formatBytes(d.getDownloadedBytes());
        } else {
            subtitle = "失败" + (d.getError() != null ? " · " + d.getError() : "");
        }
        if (incognitoDownloadIds.contains(d.getId())) {
            subtitle = "无痕 · " + subtitle;
        }
        TextView titleView = viaRow(d.getFileName(), subtitle, "⋯",
                v -> onDownloadTap(d));
        View rowView = (View) titleView.getParent().getParent();
        attachDownloadLongPress(rowView, d);
        attachDownloadTap(rowView, d);
        if (rowView instanceof ViewGroup) {
            ViewGroup rowGroup = (ViewGroup) rowView;
            for (int i = 0; i < rowGroup.getChildCount(); i++) {
                View child = rowGroup.getChildAt(i);
                if (child instanceof TextView
                        && "⋯".equals(((TextView) child).getText().toString())) {
                    child.setPadding(dp(12), dp(8), dp(4), dp(8));
                    child.setOnClickListener(v -> showDownloadMenu(d));
                }
            }
        }
        // 下载中/已暂停在行下加细进度条（Via 式）
        if ("RUNNING".equals(d.getStatus())
                || "PAUSED".equals(d.getStatus())) {
            ProgressBar bar = new ProgressBar(this, null,
                    android.R.attr.progressBarStyleHorizontal);
            int percent = V0221Logic.INSTANCE.progressPercent(
                    d.getDownloadedBytes(), d.getTotalBytes());
            bar.setMax(100);
            if (percent < 0) {
                bar.setIndeterminate(true);
            } else {
                bar.setProgress(percent);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(3));
            lp.setMargins(dp(16), 0, dp(16), dp(6));
            bar.setLayoutParams(lp);
            listContent.addView(bar);
        }
    }

    /** 下载点按：进行中暂停、已暂停继续、已完成打开、其余菜单。 */
    private void onDownloadTap(DownloadRecord d) {
        String action = V0213Logic.INSTANCE.downloadTapAction(
                d.getStatus(), d.getLocalUri() != null);
        if ("暂停".equals(action)) pauseDownload(d);
        else if ("继续下载".equals(action)) resumeDownload(d);
        else if ("打开".equals(action)) openDownloadedFile(d);
        else showDownloadMenu(d);
    }

    /** 暂停下载：置标志+关连接/流，partial 保留，状态已暂停。 */
    private void pauseDownload(DownloadRecord d) {
        pausedDownloadIds.add(d.getId());
        DownloadManager.INSTANCE.pause(d.getId());
        InputStream stream = externalDownloadStreams.remove(d.getId());
        if (stream != null) {
            try { stream.close(); } catch (Exception ignored) { }
        }
        // 线程收到暂停后会回写 PAUSED；这里先乐观显示已暂停
        upsertDownload(copyDownload(d, "PAUSED", d.getDownloadedBytes(),
                null, null, 0));
        DownloadNotifier.INSTANCE.paused(this, d.getId(), d.getFileName(),
                d.getDownloadedBytes(), d.getTotalBytes());
        toast("已暂停");
    }

    /** 继续下载：partial 已有字节数作 Range 起点续传。 */
    private void resumeDownload(DownloadRecord d) {
        // v0.2.17 状态机守卫：旧线程还没停稳时不双开，等它退出再续
        if (DownloadManager.INSTANCE.isActive(d.getId())) {
            toast("正在暂停，请稍候再点继续");
            handler.postDelayed(() -> {
                for (DownloadRecord cur : downloads) {
                    if (cur.getId().equals(d.getId())
                            && "PAUSED".equals(cur.getStatus())
                            && !DownloadManager.INSTANCE
                                    .isActive(d.getId())) {
                        resumeDownload(cur);
                    }
                }
            }, 700);
            return;
        }
        pausedDownloadIds.remove(d.getId());
        cancelledDownloadIds.remove(d.getId());
        long have = DownloadManager.INSTANCE
                .partialFile(this, d.getId()).length();
        DownloadRecord running = copyDownload(d, "RUNNING", have,
                null, null, 0);
        upsertDownload(running);
        toast("继续下载 " + d.getFileName());
        runHttpDownload(running, have, null);
    }

    /** 下载行点按挂整行+子 View（右侧「⋯」之后单独覆盖为菜单）。 */
    private void attachDownloadTap(View view, DownloadRecord d) {
        view.setOnClickListener(v -> onDownloadTap(d));
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                attachDownloadTap(group.getChildAt(i), d);
            }
        }
    }

    /** 下载行长按：整行及全部子 View 都触发（子 View 会吃掉触摸）。 */
    private void attachDownloadLongPress(View view, DownloadRecord d) {
        view.setOnLongClickListener(v -> {
            showDownloadMenu(d);
            return true;
        });
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                attachDownloadLongPress(group.getChildAt(i), d);
            }
        }
    }

    private void showDownloadMenu(DownloadRecord d) {
        java.util.List<String> items = new ArrayList<>(
                V0221Logic.INSTANCE.downloadMenuActions(
                        d.getStatus(), d.getLocalUri() != null));
        dialogBuilder()
                .setTitle(d.getFileName())
                .setItems(items.toArray(new String[0]), (dlg, which) -> {
                    String action = items.get(which);
                    if ("打开".equals(action)) openDownloadedFile(d);
                    else if ("打开方式".equals(action)) openDownloadedFileAs(d);
                    else if ("分享".equals(action)) shareDownloadedFile(d);
                    else if ("复制链接".equals(action)) {
                        copyToClipboard(d.getUrl());
                        toast("已复制链接");
                    }
                    else if ("暂停".equals(action)) pauseDownload(d);
                    else if ("继续下载".equals(action)) resumeDownload(d);
                    else if ("取消下载".equals(action)) cancelDownload(d);
                    else if ("删除".equals(action)) deleteDownload(d);
                })
                .show();
    }

    private void cancelDownload(DownloadRecord d) {
        cancelledDownloadIds.add(d.getId());
        pausedDownloadIds.remove(d.getId());
        DownloadManager.INSTANCE.cancel(d.getId());
        deletePartialWhenIdle(d.getId());
        InputStream stream = externalDownloadStreams.remove(d.getId());
        if (stream != null) {
            try { stream.close(); } catch (Exception ignored) { }
        }
        DownloadNotifier.INSTANCE.cancel(this, d.getId());
        upsertDownload(copyDownload(d, "FAILED", d.getDownloadedBytes(),
                null, "已取消", 0));
        toast("已取消下载");
    }

    private void deleteDownload(DownloadRecord d) {
        if (V022Logic.INSTANCE.canCancelDownload(d.getStatus())
                || "PAUSED".equals(d.getStatus())) {
            cancelledDownloadIds.add(d.getId());
            pausedDownloadIds.remove(d.getId());
            DownloadManager.INSTANCE.cancel(d.getId());
            deletePartialWhenIdle(d.getId());
            InputStream stream = externalDownloadStreams.remove(d.getId());
            if (stream != null) {
                try { stream.close(); } catch (Exception ignored) { }
            }
        }
        deletedDownloadIds.add(d.getId());
        downloads.removeIf(r -> r.getId().equals(d.getId()));
        DownloadNotifier.INSTANCE.cancel(this, d.getId());
        if (d.getLocalUri() != null) {
            try {
                Uri uri = Uri.parse(d.getLocalUri());
                if ("content".equals(uri.getScheme())) {
                    getContentResolver().delete(uri, null, null);
                } else if ("file".equals(uri.getScheme())) {
                    new File(uri.getPath()).delete();
                }
            } catch (Exception ignored) {
            }
        }
        saveBrowserData();
        showDownloadsPage();
        toast("已删除");
    }

    /** 取消/删除后等下载线程退出再删 partial，防写已删文件竞态。 */
    private void deletePartialWhenIdle(String id) {
        if (!DownloadManager.INSTANCE.isActive(id)) {
            DownloadManager.INSTANCE.partialFile(this, id).delete();
            return;
        }
        handler.postDelayed(() -> deletePartialWhenIdle(id), 500);
    }

    /**
     * v0.2.21 下载完直接打开：APK 进系统安装界面（首次系统
     * 询问是否允许 zz 安装，未授权先引导去设置开），图片/
     * 音乐/视频/文档按 MIME 用对应 App 打开；文件已删/移动
     * 或没有能打开的 App 时明确提示，不崩溃。
     */
    private void openDownloadedFile(DownloadRecord d) {
        openDownloadedFile(d, false);
    }

    private void openDownloadedFileAs(DownloadRecord d) {
        openDownloadedFile(d, true);
    }

    private void openDownloadedFile(DownloadRecord d, boolean chooser) {
        if (d.getFileName() != null
                && d.getFileName().toLowerCase().endsWith(".torrent")
                && d.getLocalUri() != null) {
            addTorrentFromUri(Uri.parse(d.getLocalUri()));
            return;
        }
        if (d.getLocalUri() == null) {
            toast("文件不存在，可能已被删除");
            return;
        }
        Uri uri = Uri.parse(d.getLocalUri());
        if ("file".equals(uri.getScheme())
                && !new File(uri.getPath()).exists()) {
            toast("文件不存在，可能已被删除或移动");
            return;
        }
        String mime = V0221Logic.INSTANCE.openMime(
                d.getFileName(), d.getMimeType());
        boolean apk = V0221Logic.INSTANCE.isApk(
                d.getFileName(), d.getMimeType());
        if (apk && !getPackageManager().canRequestPackageInstalls()) {
            toast("先允许 zz 安装应用，再点这个安装包");
            try {
                startActivity(new Intent(
                        android.provider.Settings
                                .ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                toast("打不开安装授权设置");
            }
            return;
        }
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(uri, mime);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(chooser
                    ? Intent.createChooser(intent, "打开方式")
                    : intent);
        } catch (android.content.ActivityNotFoundException e) {
            toast(apk ? "打不开安装界面" : "没有能打开这个文件的应用");
        } catch (Exception e) {
            toast("打不开这个文件，可能已被删除或移动");
        }
    }

    private void shareDownloadedFile(DownloadRecord d) {
        if (d.getLocalUri() == null) {
            toast("文件不存在，可能已被删除");
            return;
        }
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType(V0221Logic.INSTANCE.openMime(
                d.getFileName(), d.getMimeType()));
        intent.putExtra(Intent.EXTRA_STREAM, Uri.parse(d.getLocalUri()));
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(Intent.createChooser(intent, "分享"));
        } catch (Exception e) {
            toast("分享失败");
        }
    }

    private void upsertDownload(DownloadRecord record) {
        if (deletedDownloadIds.contains(record.getId())) return;
        handler.post(() -> {
            if (deletedDownloadIds.contains(record.getId())) return;
            // v0.2.17：纯进度最多 5 秒落一次盘，状态变化必落，
            // 不再每 0.3 秒全量写 browser.json
            boolean persist = !incognitoDownloadIds.contains(record.getId())
                    && V0217Logic.INSTANCE.shouldPersistDownload(
                    record.getStatus(), System.currentTimeMillis(),
                    lastDownloadPersistMs);
            if (persist) {
                lastDownloadPersistMs = System.currentTimeMillis();
            }
            for (int i = 0; i < downloads.size(); i++) {
                if (downloads.get(i).getId().equals(record.getId())) {
                    downloads.set(i, record);
                    if (persist) saveBrowserData();
                    if ("downloads".equals(currentListKind)
                            && listPage.getVisibility() == View.VISIBLE) {
                        showDownloadsPage();
                    }
                    return;
                }
            }
            downloads.add(0, record);
            if (!incognitoDownloadIds.contains(record.getId())) {
                saveBrowserData();
            }
            lastDownloadPersistMs = System.currentTimeMillis();
        });
    }

    // ------------------------------------------------------------ BT/磁力下载

    /**
     * v0.2.22 BT/磁力：每任务可选走节点（默认，保护真实 IP）/
     * 直连（明确提示 IP 暴露）。走节点经 bt-in 入站强制走当前
     * 节点，代理未开时守卫暂停并提示，绝不自动降级直连。
     */
    private boolean isBt(DownloadRecord d) {
        return "BT".equals(d.getKind());
    }

    private File btSaveDir() {
        File base = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (base == null) base = new File(getFilesDir(), "Download");
        return new File(base, "zz-bt");
    }

    private File btTorrentDir() {
        return new File(getFilesDir(), "bt");
    }

    private boolean btCoreStarted() {
        return "已连接".equals(proxyStatusText())
                || proxy.getScope() == ProxyScope.SYSTEM;
    }

    /** 走节点守卫同步：代理关/未连接时暂停走节点任务。 */
    private void syncBtGuard() {
        String block = V0222Logic.INSTANCE.nodeRouteBlockReason(
                proxy.getScope(), btCoreStarted());
        btManager.setNodeGuardBlocked(block != null);
    }

    private void addMagnetDialog() {
        EditText input = new EditText(this);
        input.setHint("粘贴 magnet: 磁力链接");
        input.setSingleLine(false);
        try {
            ClipboardManager cm = (ClipboardManager)
                    getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip()
                    && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence clip = cm.getPrimaryClip()
                        .getItemAt(0).getText();
                if (clip != null
                        && V0222Logic.INSTANCE.isMagnet(clip.toString())) {
                    input.setText(clip.toString().trim());
                }
            }
        } catch (Exception ignored) {
        }
        dialogBuilder()
                .setTitle("添加磁力链接")
                .setView(input)
                .setPositiveButton("添加", (dlg, which) ->
                        chooseBtRoute(route -> addMagnetTask(
                                input.getText().toString(), route)))
                .setNegativeButton("取消", null)
                .show();
    }

    /** 线路选择：默认走节点；选直连先弹 IP 暴露警告确认。 */
    private void chooseBtRoute(java.util.function.Consumer<String> action) {
        dialogBuilder()
                .setTitle("下载线路")
                .setItems(new String[]{"走节点（保护真实 IP）", "直连"},
                        (dlg, which) -> {
                            if (which == 0) {
                                action.accept(V0222Logic.ROUTE_NODE);
                            } else {
                                dialogBuilder()
                                        .setTitle("直连下载")
                                        .setMessage(
                                                V0222Logic.DIRECT_WARNING)
                                        .setPositiveButton("确定直连",
                                                (d2, w2) -> action.accept(
                                                        V0222Logic.ROUTE_DIRECT))
                                        .setNegativeButton("取消", null)
                                        .show();
                            }
                        })
                .show();
    }

    private void addMagnetTask(String magnetUri, String route) {
        V0222Logic.Magnet magnet =
                V0222Logic.INSTANCE.parseMagnet(magnetUri);
        if (magnet == null) {
            toast("不是有效的磁力链接");
            return;
        }
        if (V0222Logic.ROUTE_NODE.equals(route)) {
            String block = V0222Logic.INSTANCE.nodeRouteBlockReason(
                    proxy.getScope(), btCoreStarted());
            if (block != null) {
                toast(block);
                return;
            }
        }
        String id = "bt-" + magnet.getInfoHash();
        for (DownloadRecord d : downloads) {
            if (d.getId().equals(id)) {
                toast("这个任务已经在下载列表里");
                showDownloadsPage();
                return;
            }
        }
        DownloadRecord record = new DownloadRecord(id,
                V0222Logic.INSTANCE.magnetDisplayName(magnet),
                magnetUri.trim(), -1, 0, "RUNNING",
                System.currentTimeMillis(), null,
                "application/x-bittorrent", null, 0, null, null,
                "BT", route, magnet.getInfoHash(),
                btSaveDir().getAbsolutePath());
        upsertDownload(record);
        String error = btManager.addMagnet(magnetUri.trim(),
                magnet.getInfoHash(), btSaveDir(), route,
                proxy.getBtPort(), false);
        if (error != null) {
            upsertDownload(copyDownload(record, "FAILED", 0, null,
                    error, 0));
            toast(error);
        } else {
            toast("已添加 BT 任务（"
                    + V0222Logic.INSTANCE.routeLabel(route) + "）");
            syncBtService();
        }
        showDownloadsPage();
    }

    private void pickTorrentFile() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        try {
            startActivityForResult(intent, REQ_TORRENT);
        } catch (Exception e) {
            toast("打不开文件选择");
        }
    }

    /** 本地/已下载种子文件添加：先复制到 bt 目录留存（重启恢复用）。 */
    private void addTorrentFromUri(Uri uri) {
        new Thread(() -> {
            try {
                File dir = btTorrentDir();
                if (!dir.exists()) dir.mkdirs();
                File tmp = new File(dir, "incoming-"
                        + System.currentTimeMillis() + ".torrent");
                try (InputStream in = getContentResolver()
                        .openInputStream(uri);
                     java.io.FileOutputStream out =
                             new java.io.FileOutputStream(tmp)) {
                    if (in == null) throw new java.io.IOException("读不到文件");
                    byte[] buf = new byte[8192];
                    int n;
                    long total = 0;
                    while ((n = in.read(buf)) > 0) {
                        total += n;
                        if (total > 20 * 1024 * 1024) {
                            throw new java.io.IOException("种子文件太大");
                        }
                        out.write(buf, 0, n);
                    }
                }
                String[] err = new String[1];
                String[] peek = BtManager.peekTorrentFile(tmp, err);
                if (peek == null) {
                    tmp.delete();
                    handler.post(() -> toast(err[0]));
                    return;
                }
                File kept = new File(dir, peek[0] + ".torrent");
                if (!tmp.renameTo(kept)) {
                    java.nio.file.Files.copy(tmp.toPath(), kept.toPath(),
                            java.nio.file.StandardCopyOption
                                    .REPLACE_EXISTING);
                    tmp.delete();
                }
                handler.post(() -> chooseBtRoute(
                        route -> addTorrentTask(kept, peek, route)));
            } catch (Exception e) {
                handler.post(() -> toast("种子文件添加失败："
                        + e.getMessage()));
            }
        }, "bt-torrent-copy").start();
    }

    private void addTorrentTask(File torrentFile, String[] peek,
                                String route) {
        if (V0222Logic.ROUTE_NODE.equals(route)) {
            String block = V0222Logic.INSTANCE.nodeRouteBlockReason(
                    proxy.getScope(), btCoreStarted());
            if (block != null) {
                toast(block);
                return;
            }
        }
        String infoHash = peek[0];
        String id = "bt-" + infoHash;
        for (DownloadRecord d : downloads) {
            if (d.getId().equals(id)) {
                toast("这个任务已经在下载列表里");
                showDownloadsPage();
                return;
            }
        }
        long total = -1;
        try { total = Long.parseLong(peek[2]); } catch (Exception ignored) { }
        String magnetUri = "magnet:?xt=urn:btih:" + infoHash;
        DownloadRecord record = new DownloadRecord(id, peek[1],
                magnetUri, total, 0, "RUNNING",
                System.currentTimeMillis(), null,
                "application/x-bittorrent", null, 0, null, null,
                "BT", route, infoHash,
                btSaveDir().getAbsolutePath());
        upsertDownload(record);
        String[] err = new String[1];
        String[] added = btManager.addTorrentFile(torrentFile,
                btSaveDir(), route, proxy.getBtPort(), false, err);
        if (added == null) {
            upsertDownload(copyDownload(record, "FAILED", 0, null,
                    err[0], 0));
            toast(err[0]);
        } else {
            toast("已添加 BT 任务（"
                    + V0222Logic.INSTANCE.routeLabel(route) + "）");
            syncBtService();
        }
        showDownloadsPage();
    }

    /** 启动恢复 BT 任务：运行/做种重新加入，暂停的加入后暂停。 */
    private void restoreBtTasks() {
        btManager.setListener(snapshot -> handler.post(() -> {
            for (DownloadRecord d : new ArrayList<>(downloads)) {
                if (!isBt(d) || !snapshot.infoHash.equals(
                        d.getInfoHash())) {
                    continue;
                }
                String name = snapshot.name != null
                        && !snapshot.name.isEmpty()
                        && snapshot.hasMetadata
                        ? snapshot.name : d.getFileName();
                long total = snapshot.totalBytes > 0
                        ? snapshot.totalBytes : d.getTotalBytes();
                DownloadRecord updated = new DownloadRecord(
                        d.getId(), name, d.getUrl(), total,
                        snapshot.doneBytes, snapshot.recordStatus,
                        d.getCreatedAt(), d.getLocalUri(), d.getMimeType(),
                        snapshot.error, snapshot.speedBytesPerSec,
                        d.getEtag(), d.getLastModified(), d.getKind(),
                        d.getBtRoute(), d.getInfoHash(), d.getSaveDir());
                upsertDownload(updated);
                syncBtService();
                break;
            }
        }));
        for (DownloadRecord d : new ArrayList<>(downloads)) {
            if (!isBt(d) || d.getInfoHash() == null) continue;
            if (btManager.hasTask(d.getInfoHash())) continue;
            boolean paused = "PAUSED".equals(d.getStatus())
                    || "FAILED".equals(d.getStatus())
                    || "DONE".equals(d.getStatus());
            File saveDir = d.getSaveDir() != null
                    ? new File(d.getSaveDir()) : btSaveDir();
            File torrentFile = new File(btTorrentDir(),
                    d.getInfoHash() + ".torrent");
            if (torrentFile.exists()) {
                String[] err = new String[1];
                btManager.addTorrentFile(torrentFile, saveDir,
                        d.getBtRoute(), proxy.getBtPort(), paused, err);
            } else {
                btManager.addMagnet(d.getUrl(), d.getInfoHash(), saveDir,
                        d.getBtRoute(), proxy.getBtPort(), paused);
            }
        }
        syncBtGuard();
        syncBtService();
    }

    /** BT 前台服务同步：有运行/做种任务才常驻通知保活。 */
    private void syncBtService() {
        String text = null;
        for (DownloadRecord d : downloads) {
            if (isBt(d) && ("RUNNING".equals(d.getStatus())
                    || "SEEDING".equals(d.getStatus()))) {
                text = d.getFileName() + " · "
                        + V0222Logic.INSTANCE.routeLabel(d.getBtRoute())
                        + " · " + DownloadSpeedLogic.INSTANCE
                        .formatBytes(d.getSpeedBytesPerSec()) + "/s";
                break;
            }
        }
        if (text != null) BtService.start(this, text);
        else BtService.stop(this);
    }

    private void onBtTap(DownloadRecord d) {
        switch (d.getStatus()) {
            case "RUNNING":
                btManager.pause(d.getInfoHash());
                upsertDownload(copyDownload(d, "PAUSED",
                        d.getDownloadedBytes(), null, null, 0));
                toast("已暂停");
                break;
            case "PAUSED":
            case "FAILED":
                if (V0222Logic.ROUTE_NODE.equals(d.getBtRoute())) {
                    String block = V0222Logic.INSTANCE
                            .nodeRouteBlockReason(proxy.getScope(),
                                    btCoreStarted());
                    if (block != null) {
                        toast(block);
                        return;
                    }
                }
                if (!btManager.hasTask(d.getInfoHash())) {
                    restoreBtTasks();
                }
                btManager.resume(d.getInfoHash());
                upsertDownload(copyDownload(d, "RUNNING",
                        d.getDownloadedBytes(), null, null, 0));
                toast("继续下载");
                break;
            case "SEEDING":
            case "DONE":
                openBtFiles(d);
                break;
            default:
                showBtMenu(d);
        }
        syncBtService();
    }

    private void showBtMenu(DownloadRecord d) {
        java.util.List<String> items = new ArrayList<>(
                V0222Logic.INSTANCE.btMenuActions(
                        d.getStatus(), d.getBtRoute()));
        dialogBuilder()
                .setTitle(d.getFileName() + "（"
                        + V0222Logic.INSTANCE.routeLabel(d.getBtRoute())
                        + "）")
                .setItems(items.toArray(new String[0]), (dlg, which) -> {
                    String action = items.get(which);
                    switch (action) {
                        case "暂停":
                        case "继续下载":
                        case "打开":
                            onBtTap(d);
                            break;
                        case "停止做种":
                            btManager.stopSeeding(d.getInfoHash());
                            upsertDownload(copyDownload(d, "DONE",
                                    d.getDownloadedBytes(), null, null, 0));
                            toast("已停止做种");
                            syncBtService();
                            break;
                        case "选择文件":
                            showBtFilePicker(d);
                            break;
                        case "切换为走节点":
                            switchBtRoute(d, V0222Logic.ROUTE_NODE);
                            break;
                        case "切换为直连":
                            dialogBuilder()
                                    .setTitle("切换为直连")
                                    .setMessage(V0222Logic.DIRECT_WARNING)
                                    .setPositiveButton("确定直连",
                                            (d2, w2) -> switchBtRoute(d,
                                                    V0222Logic.ROUTE_DIRECT))
                                    .setNegativeButton("取消", null)
                                    .show();
                            break;
                        case "复制链接":
                            copyToClipboard(d.getUrl());
                            toast("已复制链接");
                            break;
                        case "删除任务":
                            deleteBtTask(d, false);
                            break;
                        case "删除任务和文件":
                            dialogBuilder()
                                    .setTitle("删除任务和文件")
                                    .setMessage("已下载的文件也会一起删除，"
                                            + "确定？")
                                    .setPositiveButton("删除",
                                            (d2, w2) -> deleteBtTask(d, true))
                                    .setNegativeButton("取消", null)
                                    .show();
                            break;
                        default:
                            break;
                    }
                })
                .show();
    }

    private void switchBtRoute(DownloadRecord d, String target) {
        String block = V0222Logic.INSTANCE.switchBlockReason(
                target, proxy.getScope(), btCoreStarted());
        if (block != null) {
            toast(block);
            return;
        }
        new Thread(() -> {
            String error = btManager.switchRoute(d.getInfoHash(),
                    target, proxy.getBtPort());
            handler.post(() -> {
                if (error != null) {
                    upsertDownload(copyDownload(d, "FAILED",
                            d.getDownloadedBytes(), null,
                            "切换线路失败：" + error, 0));
                    toast("切换线路失败：" + error);
                } else {
                    DownloadRecord updated = new DownloadRecord(
                            d.getId(), d.getFileName(), d.getUrl(),
                            d.getTotalBytes(), d.getDownloadedBytes(),
                            d.getStatus(), d.getCreatedAt(),
                            d.getLocalUri(), d.getMimeType(), null, 0,
                            d.getEtag(), d.getLastModified(), d.getKind(),
                            target, d.getInfoHash(), d.getSaveDir());
                    upsertDownload(updated);
                    toast("已切换为"
                            + V0222Logic.INSTANCE.routeLabel(target));
                }
                syncBtGuard();
                syncBtService();
                showDownloadsPage();
            });
        }, "bt-switch").start();
    }

    private void deleteBtTask(DownloadRecord d, boolean deleteFiles) {
        btManager.remove(d.getInfoHash(), deleteFiles);
        deletedDownloadIds.add(d.getId());
        downloads.removeIf(r -> r.getId().equals(d.getId()));
        new File(btTorrentDir(), d.getInfoHash() + ".torrent").delete();
        saveBrowserData();
        syncBtService();
        showDownloadsPage();
        toast(deleteFiles ? "已删除任务和文件" : "已删除任务");
    }

    private void showBtFilePicker(DownloadRecord d) {
        java.util.List<String[]> files = btManager.files(d.getInfoHash());
        if (files.isEmpty()) {
            toast("还没拿到文件列表，稍后再试");
            return;
        }
        String[] names = new String[files.size()];
        boolean[] checked = new boolean[files.size()];
        for (int i = 0; i < files.size(); i++) {
            long size = 0;
            try { size = Long.parseLong(files.get(i)[1]); }
            catch (Exception ignored) { }
            names[i] = files.get(i)[0] + "（"
                    + DownloadSpeedLogic.INSTANCE.formatBytes(size) + "）";
            checked[i] = "1".equals(files.get(i)[2]);
        }
        dialogBuilder()
                .setTitle("选择要下载的文件")
                .setMultiChoiceItems(names, checked,
                        (dlg, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton("确定", (dlg, which) -> {
                    for (int i = 0; i < checked.length; i++) {
                        btManager.setFileSelected(
                                d.getInfoHash(), i, checked[i]);
                    }
                    toast("已更新文件选择");
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 打开 BT 已完成文件：单文件直接打开，多文件选一个打开。 */
    private void openBtFiles(DownloadRecord d) {
        java.util.List<String[]> files = btManager.files(d.getInfoHash());
        File saveDir = d.getSaveDir() != null
                ? new File(d.getSaveDir()) : btSaveDir();
        if (files.size() == 1) {
            openBtFile(new File(saveDir, files.get(0)[0]));
            return;
        }
        if (files.isEmpty()) {
            // 任务未在引擎里（重启后已完成）：按保存目录找同名
            File single = new File(saveDir, d.getFileName());
            if (single.isFile()) {
                openBtFile(single);
            } else if (single.isDirectory()) {
                toast("文件在 " + single.getAbsolutePath());
            } else {
                toast("文件不存在，可能已被删除");
            }
            return;
        }
        String[] names = new String[files.size()];
        for (int i = 0; i < files.size(); i++) names[i] = files.get(i)[0];
        dialogBuilder()
                .setTitle("打开文件")
                .setItems(names, (dlg, which) ->
                        openBtFile(new File(saveDir, names[which])))
                .show();
    }

    private void openBtFile(File file) {
        if (!file.exists()) {
            toast("文件不存在，可能已被删除或还没下完");
            return;
        }
        if (file.getName().toLowerCase().endsWith(".torrent")) {
            addTorrentFromUri(Uri.fromFile(file));
            return;
        }
        String mime = V0221Logic.INSTANCE.openMime(file.getName(), null);
        if (V0221Logic.INSTANCE.isApk(file.getName(), null)
                && !getPackageManager().canRequestPackageInstalls()) {
            toast("先允许 zz 安装应用，再点这个安装包");
            try {
                startActivity(new Intent(
                        android.provider.Settings
                                .ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                toast("打不开安装授权设置");
            }
            return;
        }
        try {
            Uri uri = androidx.core.content.FileProvider.getUriForFile(
                    this, "com.diga.gecko.fileprovider", file);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, mime);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (android.content.ActivityNotFoundException e) {
            toast("没有能打开这个文件的应用");
        } catch (Exception e) {
            toast("打不开这个文件：" + e.getMessage());
        }
    }

    // ------------------------------------------------------------ 代理页

    /**
     * v0.2.20 混合式代理页（小火箭 + v2rayNG 混合，方案三）：
     * 顶部状态卡单总开关 + 当前节点 + 延迟，范围三段选
     * （关 / 仅浏览器 / 全局系统），模式一行，链式一行小开关，
     * 订阅入口行，节点列表占主体。底部三开关与三页切换去掉。
     */
    private void showProxyPage() {
        openListPage("proxy", "代理");
        listHeader.addView(textButton("+", v ->
                dialogBuilder()
                        .setItems(new String[]{"导入节点", "从剪贴板导入",
                                        "扫码导入节点"},
                                (d, which) -> {
                                    if (which == 0) importNodeDialog();
                                    else if (which == 1) importFromClipboard();
                                    else startQrScanForNode();
                                })
                        .show()));
        buildStatusCard();
        buildScopeSegments();
        buildProxyBody();
        // 进代理页自动测当前范围延迟（过期/从未测才测）
        maybeAutoMeasureLatency(false);
    }

    /** 状态卡：当前节点 + 范围/模式/状态 + 延迟（点重测）+ 总开关。 */
    private void buildStatusCard() {
        NodeStore.State state = proxy.getState();
        NodeProfile current = proxy.currentNode();
        ProxyScope scope = proxy.getScope();
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(V0220Logic.STATUS_CARD_PADDING_DP),
                dp(14), dp(V0220Logic.STATUS_CARD_PADDING_DP), dp(14));
        themeGradientBg(card, V023Logic.ROLE_FIELD,
                V0220Logic.STATUS_CARD_CORNER_DP);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.setMargins(dp(12), dp(10), dp(12), dp(4));
        card.setLayoutParams(cardLp);
        // 长按状态卡重连内核（底部小字入口也在）
        card.setOnLongClickListener(v -> {
            applyCoreThen(null, true);
            return true;
        });

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(this);
        name.setText(current != null ? current.getName() : "还没有节点");
        name.setTextSize(17);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setMaxLines(1);
        themeText(name, V023Logic.ROLE_FG);
        texts.addView(name);
        TextView subtitle = new TextView(this);
        subtitle.setText(V0220Logic.INSTANCE.statusCardSubtitle(
                scope, state.getRouteMode(),
                proxy.chainEnabled(ProxySide.BROWSER),
                proxyStatusText()));
        subtitle.setTextSize(13);
        themeText(subtitle, V023Logic.ROLE_MUTED);
        texts.addView(subtitle);
        card.addView(texts, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView latency = new TextView(this);
        latency.setText(latencyText());
        latency.setTextSize(14);
        themeText(latency, V023Logic.ROLE_ACCENT);
        latency.setPadding(dp(8), dp(8), dp(10), dp(8));
        latency.setOnClickListener(v -> measureLatency());
        card.addView(latency);

        Switch master = new Switch(this);
        themeProxySwitch(master);
        master.setChecked(scope != ProxyScope.OFF);
        master.setOnCheckedChangeListener((b, checked) -> {
            // 总开关：开回到上次范围，关直接关
            applyScope(checked ? proxy.getLastScope() : ProxyScope.OFF);
        });
        card.addView(master);
        listContent.addView(card);
    }

    /** 状态卡连接状态字（按当前范围的内核状态）。 */
    private String proxyStatusText() {
        ProxyScope scope = proxy.getScope();
        if (scope == ProxyScope.OFF) return "未连接";
        ConnectionStatus status = scope == ProxyScope.SYSTEM
                ? ServiceState.INSTANCE.getSystemStatus().getValue()
                : ServiceState.INSTANCE.getStatus().getValue();
        if (status == ConnectionStatus.STARTED) return "已连接";
        if (status == ConnectionStatus.STARTING) return "连接中";
        return "未连接";
    }

    /** 范围三段选：关 / 仅浏览器 / 全局系统，一眼看清当前范围。 */
    private void buildScopeSegments() {
        LinearLayout row = segmentedRow();
        for (ProxyScope scope : ProxyScope.values()) {
            row.addView(segmentButton(scope.getLabel(),
                    scope == proxy.getScope(),
                    v -> applyScope(scope)));
        }
        listContent.addView(row);
    }

    private LinearLayout segmentedRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(V0220Logic.SEGMENT_ROW_PADDING_DP), dp(8),
                dp(V0220Logic.SEGMENT_ROW_PADDING_DP), dp(4));
        return row;
    }

    private TextView segmentButton(String text, boolean selected,
            View.OnClickListener click) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextSize(15);
        b.setGravity(Gravity.CENTER);
        b.setPadding(0, dp(8), 0, dp(8));
        themeText(b, selected
                ? V023Logic.ROLE_WHITE : V023Logic.ROLE_ACCENT);
        themeGradientBg(b, selected
                ? V023Logic.ROLE_ACCENT : V023Logic.ROLE_FIELD, 9);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, dp(V0220Logic.SEGMENT_BUTTON_DP), 1f);
        lp.setMargins(dp(4), 0, dp(4), 0);
        b.setLayoutParams(lp);
        b.setOnClickListener(click);
        return b;
    }

    /**
     * 切换范围统一入口：全局系统先走 VPN 授权，离开全局系统
     * 停 VPN 服务；自动模式没选齐/无节点阻止并提示不切换。
     */
    private void applyScope(ProxyScope scope) {
        if (scope == proxy.getScope()) {
            if ("proxy".equals(currentListKind)) showProxyPage();
                            else if ("subscription".equals(currentListKind)) showSubscriptionPage();
            return;
        }
        if (scope != ProxyScope.OFF) {
            if (proxy.getState().getNodes().isEmpty()) {
                toast("还没有节点，先导入节点");
                if ("proxy".equals(currentListKind)) showProxyPage();
                            else if ("subscription".equals(currentListKind)) showSubscriptionPage();
                return;
            }
            String error = proxy.autoModeError(ProxySide.BROWSER);
            if (error != null) {
                toast(error);
                if ("proxy".equals(currentListKind)) showProxyPage();
                            else if ("subscription".equals(currentListKind)) showSubscriptionPage();
                return;
            }
        }
        boolean wasSystem = proxy.getScope() == ProxyScope.SYSTEM;
        if (scope == ProxyScope.SYSTEM) {
            // VPN 授权流程：授权成功 enableSystem 里真正切范围
            Intent prepare = VpnService.prepare(this);
            if (prepare != null) {
                startActivityForResult(prepare, REQ_VPN);
                if ("proxy".equals(currentListKind)) showProxyPage();
                            else if ("subscription".equals(currentListKind)) showSubscriptionPage();
                return;
            }
            enableSystem();
        } else {
            String error = proxy.setScope(scope);
            if (error != null) {
                toast(error);
                if ("proxy".equals(currentListKind)) showProxyPage();
                            else if ("subscription".equals(currentListKind)) showSubscriptionPage();
                return;
            }
            if (wasSystem) {
                applyCoreThen(() -> stopVpnService());
            } else {
                applyCoreThen(null);
            }
        }
        updateFabs();
        refreshHome();
        if ("proxy".equals(currentListKind)) showProxyPage();
                            else if ("subscription".equals(currentListKind)) showSubscriptionPage();
    }

    private void buildProxyBody() {
        NodeStore.State state = proxy.getState();
        RouteMode mode = state.getRouteMode();
        String selectedId = state.getSelectedId();
        String domesticId = state.getDomesticId();
        String foreignId = state.getForeignId();
        ProxySide side = V0220Logic.INSTANCE.activeSide(proxy.getScope());
        if (side == null) side = ProxySide.BROWSER;
        final ProxySide activeSide = side;

        // 模式一行：分流 / 全局 / 自动
        LinearLayout modes = segmentedRow();
        for (RouteMode m : RouteMode.values()) {
            modes.addView(segmentButton(m.getLabel(), m == mode, v -> {
                // 自动模式没选齐/选重阻止切换并提示，不悄悄变全局
                if (m == RouteMode.AUTO) {
                    NodeStore.State st = proxy.getState();
                    String error = V0217Logic.INSTANCE.autoModeError(
                            proxy.nodeById(st.getDomesticId()),
                            proxy.nodeById(st.getForeignId()));
                    if (error != null) {
                        toast(error);
                        // 展开国内/国外让用户先选好
                        proxyAutoRowsForced = true;
                        expandedKeys.add("国内");
                        expandedKeys.add("国外");
                        showProxyPage();
                        return;
                    }
                }
                proxy.setMode(activeSide, m);
                proxyAutoRowsForced = false;
                applyCoreThen(null);
                showProxyPage();
            }));
        }
        listContent.addView(modes);
        listContent.addView(grayBar());

        // 国内/国外双选只在自动模式或链式开着时出现，不常驻占地方
        boolean chainOn = proxy.chainEnabled(activeSide);
        if (V0220Logic.INSTANCE.showAutoNodeRows(mode, chainOn)
                || proxyAutoRowsForced) {
            addCollapseSection(activeSide, "国内", domesticId, true);
            addCollapseSection(activeSide, "国外", foreignId, false);
        }
        // 链式代理一行小开关：国内前置→国外落地，开启先校验
        viaSwitchRow("链式代理",
                V0211Logic.INSTANCE.chainSubtitle(chainOn,
                        proxy.nodeById(domesticId),
                        proxy.nodeById(foreignId)),
                chainOn,
                (b, checked) -> {
                    String error = proxy.setChainEnabled(activeSide, checked);
                    if (error != null) {
                        toast(error);
                        // 展开国内/国外让用户选前置/落地
                        proxyAutoRowsForced = true;
                        expandedKeys.add("国内");
                        expandedKeys.add("国外");
                        showProxyPage();
                        return;
                    }
                    proxyAutoRowsForced = false;
                    applyCoreThen(null);
                    showProxyPage();
                },
                V0212Logic.SWITCH_CHAIN);
        listContent.addView(grayBar());

        // 订阅入口行：显示订阅/节点数，点进订阅页更新/添加
        int subNodeCount = 0;
        for (NodeProfile n : state.getNodes()) {
            if (n.getSubscriptionId() != null) subNodeCount++;
        }
        viaRow("订阅",
                V0220Logic.INSTANCE.subscriptionEntrySubtitle(
                        state.getSubscriptions().size(), subNodeCount,
                        state.getSubscriptionEnabled()),
                null, v -> showSubscriptionPage());
        listContent.addView(grayBar());

        if (state.getNodes().isEmpty()) {
            listContent.addView(label(
                    "还没有节点，点右上角 + 导入，或添加订阅",
                    14, mutedColor()));
            return;
        }
        List<NodeProfile> manual = new ArrayList<>();
        Map<String, List<NodeProfile>> bySub = new LinkedHashMap<>();
        for (NodeProfile n : state.getNodes()) {
            if (n.getSubscriptionId() == null) manual.add(n);
            else bySub.computeIfAbsent(n.getSubscriptionId(),
                    k -> new ArrayList<>()).add(n);
        }
        // 本地节点可折叠分组（展开状态持久化记住）
        if (!manual.isEmpty()) {
            boolean localExpanded = settings.getLocalNodesExpanded();
            viaRow(V024Logic.LOCAL_GROUP_TITLE,
                    V024Logic.INSTANCE.localGroupSubtitle(manual.size()),
                    localExpanded ? "▾" : "▸",
                    v -> {
                        setLocalNodesExpanded(!localExpanded);
                        showProxyPage();
                    });
            if (localExpanded) {
                for (NodeProfile node : manual) {
                    addNodeRow(activeSide, node, selectedId, domesticId,
                            foreignId, null);
                }
            }
        }
        // 订阅节点分组（可展开点选）
        for (Map.Entry<String, List<NodeProfile>> e : bySub.entrySet()) {
            String subName = subscriptionName(e.getKey());
            String key = "sub-" + e.getKey();
            boolean expanded = expandedKeys.contains(key);
            viaRow(subName, e.getValue().size() + " 个节点",
                    expanded ? "▾" : "▸",
                    v -> {
                        if (expanded) expandedKeys.remove(key);
                        else expandedKeys.add(key);
                        showProxyPage();
                    });
            if (expanded) {
                for (NodeProfile node : e.getValue()) {
                    addNodeRow(activeSide, node, selectedId, domesticId,
                            foreignId, subName);
                }
            }
        }
        listContent.addView(grayBar());
        listContent.addView(textButton("重连内核",
                v -> applyCoreThen(null, true)));
    }

    private String subscriptionName(String id) {
        for (NodeStore.Subscription sub : proxy.getState().getSubscriptions()) {
            if (sub.getId().equals(id)) {
                return sub.getName().isEmpty() ? "订阅" : sub.getName();
            }
        }
        return "订阅";
    }

    private void addCollapseSection(ProxySide side, String title,
            String selectedNodeId, boolean domestic) {
        String key = title;
        boolean expanded = expandedKeys.contains(key);
        NodeProfile current = proxy.nodeById(selectedNodeId);
        viaRow(title, current != null ? current.getName() : "未选",
                expanded ? "▾" : "▸", v -> {
                    if (expanded) expandedKeys.remove(key);
                    else expandedKeys.add(key);
                    showProxyPage();
                });
        if (!expanded) return;
        for (NodeProfile node : proxy.getState().getNodes()) {
            TextView row = label((node.getId().equals(selectedNodeId) ? "✓ " : "　")
                    + node.getName(), 15, fgColor());
            row.setPadding(dp(32), dp(10), dp(16), dp(10));
            row.setOnClickListener(v -> {
                boolean wasChain = proxy.chainEnabled(side);
                proxy.setAutoNode(side, domestic, node.getId());
                if (wasChain && !proxy.chainEnabled(side)) {
                    toast("链式代理已自动关闭：国内/国外组合不兼容");
                }
                applyCoreThen(null);
                showProxyPage();
            });
            listContent.addView(row);
            listContent.addView(divider());
        }
    }

    private void addNodeRow(ProxySide side, NodeProfile node, String selectedId,
            String domesticId, String foreignId, String sourceName) {
        String marks = "";
        if (node.getId().equals(domesticId)) marks += " 国内";
        if (node.getId().equals(foreignId)) marks += " 国外";
        String subtitle = node.getProtocol().getLabel()
                + (sourceName != null ? " · " + sourceName : "") + marks;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(12), dp(16), dp(12));
        TextView check = new TextView(this);
        check.setText(node.getId().equals(selectedId) ? "✓ " : "　");
        themeText(check, V023Logic.ROLE_ACCENT);
        check.setTextSize(16);
        row.addView(check);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(this);
        name.setText(node.getName());
        name.setTextSize(16);
        themeText(name, V023Logic.ROLE_FG);
        name.setMaxLines(1);
        texts.addView(name);
        TextView sub = new TextView(this);
        sub.setText(subtitle);
        sub.setTextSize(12);
        themeText(sub, V023Logic.ROLE_MUTED);
        texts.addView(sub);
        row.addView(texts, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView edit = new TextView(this);
        edit.setText("›");
        edit.setTextSize(20);
        themeText(edit, V023Logic.ROLE_MUTED);
        edit.setPadding(dp(12), dp(4), dp(2), dp(4));
        edit.setOnClickListener(v -> showNodeEditPage(node));
        row.addView(edit);
        row.setOnClickListener(v -> {
            proxy.select(side, node.getId());
            applyCoreThen(null);
            showProxyPage();
        });
        row.setOnLongClickListener(v -> {
            dialogBuilder()
                    .setTitle(node.getName())
                    .setItems(new String[]{"查看/编辑节点", "设为国内节点",
                            "设为国外节点", "复制分享链接", "删除节点"},
                            (d, which) -> {
                        if (which == 0) { showNodeEditPage(node); return; }
                        boolean wasChain = proxy.chainEnabled(side);
                        if (which == 1) proxy.setAutoNode(side, true, node.getId());
                        if (which == 2) proxy.setAutoNode(side, false, node.getId());
                        if (wasChain && !proxy.chainEnabled(side)) {
                            toast("链式代理已自动关闭：国内/国外组合不兼容");
                        }
                        if (which == 3) copyToClipboard(node.getRawLink());
                        if (which == 4) proxy.deleteNode(node.getId());
                        applyCoreThen(null);
                        showProxyPage();
                    })
                    .show();
            return true;
        });
        listContent.addView(row);
        listContent.addView(divider());
    }

    /** 节点详情：表单查看/修改/保存，底部分享链接改动按新链接重新解析。 */
    private void showNodeEditPage(NodeProfile node) {
        openListPage("node-edit", "节点详情");
        viaRow("协议", node.getProtocol().getLabel()
                + (node.getSubscriptionId() != null ? " · 订阅节点" : ""),
                null, null);
        Map<String, EditText> inputs = new LinkedHashMap<>();
        for (NodeEditLogic.Field field : NodeEditLogic.INSTANCE.fields(node)) {
            listContent.addView(label(field.getLabel(), 13, mutedColor()));
            EditText input = new EditText(this);
            themeInput(input);
            input.setText(field.getValue());
            input.setTextSize(15);
            input.setSingleLine(true);
            input.setPadding(dp(16), dp(8), dp(16), dp(8));
            if ("port".equals(field.getKey())) {
                input.setInputType(InputType.TYPE_CLASS_NUMBER);
            }
            listContent.addView(input);
            listContent.addView(divider());
            inputs.put(field.getKey(), input);
        }
        listContent.addView(label("分享链接", 13, mutedColor()));
        EditText linkInput = new EditText(this);
        themeInput(linkInput);
        linkInput.setText(node.getRawLink());
        linkInput.setTextSize(13);
        linkInput.setMinLines(2);
        linkInput.setPadding(dp(16), dp(8), dp(16), dp(8));
        listContent.addView(linkInput);
        listContent.addView(textButton("复制分享链接",
                v -> copyToClipboard(linkInput.getText().toString())));
        listFooter.addView(divider());
        Button save = textButton("保存", v -> {
            try {
                String link = linkInput.getText().toString().trim();
                NodeProfile updated;
                if (!link.isEmpty() && !link.equals(node.getRawLink())) {
                    updated = NodeEditLogic.INSTANCE.applyLink(node, link);
                    String name = inputs.get("name").getText().toString().trim();
                    if (!name.isEmpty()) {
                        updated = new NodeProfile(updated.getId(), name,
                                updated.getProtocol(), updated.getServer(),
                                updated.getPort(), updated.getRawLink(),
                                updated.getOutboundJson(),
                                updated.getSubscriptionId());
                    }
                } else {
                    Map<String, String> values = new HashMap<>();
                    for (Map.Entry<String, EditText> e : inputs.entrySet()) {
                        values.put(e.getKey(), e.getValue().getText().toString());
                    }
                    updated = NodeEditLogic.INSTANCE.apply(node, values);
                }
                proxy.updateNode(updated);
                // 保存后自动重建内核，当前使用中的节点立即生效
                applyCoreThen(() -> showProxyPage(), true);
                toast("已保存");
            } catch (Exception e) {
                toast("保存失败：" + e.getMessage());
            }
        });
        save.setTextSize(17);
        listFooter.addView(save);
    }

    /** 订阅子页（v0.2.20 从代理页订阅入口行进入，返回回代理页）。 */
    private void showSubscriptionPage() {
        openListPage("subscription", "订阅");
        // 返回键回代理页而不是浏览器页
        listHeader.getChildAt(0).setOnClickListener(v -> showProxyPage());
        viaSwitchRow("订阅自动更新", "关时节点保留可选，只停 24 小时自动更新",
                proxy.getState().getSubscriptionEnabled(),
                (b, checked) -> {
                    proxy.setSubscriptionEnabled(checked);
                    if (checked) maybeAutoUpdateSubscriptions();
                    showSubscriptionPage();
                });
        listContent.addView(grayBar());
        buildSubscriptionTab();
    }

    private void buildSubscriptionTab() {
        List<NodeStore.Subscription> subs = proxy.getState().getSubscriptions();
        SimpleDateFormat fmt = new SimpleDateFormat("MM-dd HH:mm", Locale.ROOT);
        if (subs.isEmpty()) {
            listContent.addView(label("还没有订阅", 14, mutedColor()));
        }
        for (NodeStore.Subscription sub : subs) {
            int count = 0;
            for (NodeProfile n : proxy.getState().getNodes()) {
                if (sub.getId().equals(n.getSubscriptionId())) count++;
            }
            String subtitle = count + " 个节点"
                    + (sub.getUpdatedAt() > 0
                            ? " · 更新于 " + fmt.format(new Date(sub.getUpdatedAt()))
                            : " · 未更新");
            viaRow(sub.getName().isEmpty() ? "订阅" : sub.getName(), subtitle,
                    null, v -> dialogBuilder()
                            .setTitle(sub.getName().isEmpty() ? "订阅" : sub.getName())
                            .setItems(new String[]{"立即更新", "删除订阅"},
                                    (d, which) -> {
                                        if (which == 0) updateSubscriptionUi(sub);
                                        if (which == 1) {
                                            proxy.removeSubscription(sub.getId());
                                            applyCoreThen(null);
                                            showProxyPage();
                                        }
                                    })
                            .show());
        }
        listContent.addView(grayBar());
        listContent.addView(textButton("添加订阅", v -> addSubscriptionDialog()));
    }

    private void addSubscriptionDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        EditText nameInput = new EditText(this);
        themeInput(nameInput);
        nameInput.setHint("名称（可空）");
        box.addView(nameInput);
        EditText urlInput = new EditText(this);
        themeInput(urlInput);
        urlInput.setHint("订阅链接 https://…");
        box.addView(urlInput);
        dialogBuilder()
                .setTitle("添加订阅")
                .setView(box)
                .setPositiveButton("添加并更新", (d, w) -> {
                    String url = urlInput.getText().toString().trim();
                    if (!url.startsWith("http")) {
                        toast("订阅链接格式不正确");
                        return;
                    }
                    String id = proxy.addSubscription(url,
                            nameInput.getText().toString().trim());
                    showProxyPage();
                    proxy.updateSubscription(id, error -> {
                        handler.post(() -> {
                            if (error != null) {
                                log("[sub] 更新失败：" + error);
                                toast("订阅更新失败");
                            } else {
                                applyCoreThen(null);
                            }
                            if ("proxy".equals(currentListKind)) showProxyPage();
                            else if ("subscription".equals(currentListKind)) showSubscriptionPage();
                        });
                        return kotlin.Unit.INSTANCE;
                    });
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void updateSubscriptionUi(NodeStore.Subscription sub) {
        toast("更新中…");
        proxy.updateSubscription(sub.getId(), error -> {
            handler.post(() -> {
                if (error != null) {
                    log("[sub] 更新失败：" + error);
                    toast("订阅更新失败");
                } else {
                    toast("订阅已更新");
                    applyCoreThen(null);
                }
                if ("proxy".equals(currentListKind)) showProxyPage();
                            else if ("subscription".equals(currentListKind)) showSubscriptionPage();
            });
            return kotlin.Unit.INSTANCE;
        });
    }

    private void maybeAutoUpdateSubscriptions() {
        if (!proxy.getState().getSubscriptionEnabled()) return;
        long now = System.currentTimeMillis();
        for (NodeStore.Subscription sub : proxy.getState().getSubscriptions()) {
            if (now - sub.getUpdatedAt() > 24L * 3600 * 1000) {
                proxy.updateSubscription(sub.getId(), error -> {
                    if (error == null) {
                        handler.post(() -> applyCoreThen(null));
                    } else {
                        log("[sub] 自动更新失败：" + error);
                    }
                    return kotlin.Unit.INSTANCE;
                });
            }
        }
    }

    private void importNodeDialog() {
        EditText input = new EditText(this);
        themeInput(input);
        input.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(4);
        dialogBuilder()
                .setTitle("导入节点")
                .setView(input)
                .setPositiveButton("导入", (d, w) -> {
                    String result = proxy.importText(
                            input.getText().toString());
                    toast(result);
                    if (result.startsWith("已导入")) {
                        setLocalNodesExpanded(true);
                    }
                    applyCoreThen(null);
                    showProxyPage();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void importFromClipboard() {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        CharSequence text = cm.hasPrimaryClip()
                ? cm.getPrimaryClip().getItemAt(0).coerceToText(this) : null;
        if (text == null || text.toString().trim().isEmpty()) {
            toast("剪贴板是空的");
        } else {
            String result = proxy.importText(text.toString());
            toast(result);
            if (result.startsWith("已导入")) setLocalNodesExpanded(true);
            applyCoreThen(null);
            showProxyPage();
        }
    }

    // ------------------------------------------------------------ 设置页

    private void showSettingsPage() {
        openListPage("settings", "设置");
        if ("计算中…".equals(cacheSizeLabel)) refreshCacheSizeLabel();
        viaSection("浏览");
        viaRow("书签", null, bookmarks.size() + "", v -> showBookmarksPage());
        viaRow("历史记录", null, null, v -> showHistoryPage());
        viaRow("下载列表", null, downloads.size() + "", v -> showDownloadsPage());
        viaRow("无痕标签", null, null, v -> newTab(HOME, true, true));
        viaRow("浏览器标识",
                UserAgentPreset.Companion.fromName(settings.getUserAgentPreset()).getLabel(),
                null, v -> showUaPresetDialog());
        viaSwitchRow("深色模式", dark() ? "已开启" : "已关闭",
                dark(), (b, checked) -> {
                    settings = copySettings(null, null, null, null, null,
                            null, null, null, null, null, checked);
                    saveBrowserData();
                    applyTheme();
                    refreshHome();
                    showSettingsPage();
                });
        viaSwitchRow("下拉刷新",
                settings.getPullRefreshEnabled()
                        ? "已开启，聊天页内部滚动不触发"
                        : "已关闭",
                settings.getPullRefreshEnabled(), (b, checked) -> {
                    settings = copySettingsPullRefresh(checked);
                    saveBrowserData();
                    if (!checked && pullRefreshHint != null) {
                        pullRefreshHint.setVisibility(View.GONE);
                    }
                    showSettingsPage();
                });
        viaRow("文字大小", "全局比例，未单独设置的网站用这个",
                V025Logic.INSTANCE.textZoomLabel(settings.getTextZoom()),
                v -> showTextZoomDialog(null));
        Tab zoomTab = currentTab();
        if (zoomTab != null && !zoomTab.home
                && !V028Logic.INSTANCE.hostKey(zoomTab.url).isEmpty()) {
            String zoomHost = V028Logic.INSTANCE.hostKey(zoomTab.url);
            boolean siteSet = V028Logic.INSTANCE.hasSiteTextZoom(
                    settings.getSiteTextZoom(), zoomTab.url);
            viaRow("本站文字大小",
                    zoomHost + (siteSet ? " · 已单独记住" : " · 跟随全局"),
                    V025Logic.INSTANCE.textZoomLabel(effectiveTextZoom()),
                    v -> showTextZoomDialog(zoomHost));
        }
        viaSection("隐私");
        viaSwitchRow("广告/跟踪拦截",
                "规则 " + adDomains.size() + " 条",
                settings.getAdBlockEnabled(), (b, checked) -> {
                    settings = copySettings(checked, null, null, null, null,
                            null, null, null, null, null, null);
                    saveBrowserData();
                    pushAdblockConfig();
                    for (Tab t : tabs) {
                        if (t.session != null) {
                            t.session.getSettings()
                                    .setUseTrackingProtection(checked);
                        }
                    }
                });
        viaRow("更新广告规则", null, null, v -> updateAdRules());
        Tab tab = currentTab();
        if (tab != null && !tab.home && tab.url.startsWith("http")) {
            String host = hostOf(tab.url);
            boolean allowed = settings.getAdAllowlist().contains(host);
            viaRow(allowed ? "恢复拦截本站广告" : "放行本站广告", host, null,
                    v -> {
                        List<String> next = new ArrayList<>(
                                settings.getAdAllowlist());
                        if (allowed) next.remove(host);
                        else next.add(host);
                        settings = copySettings(null, null, next, null, null,
                                null, null, null, null, null, null);
                        saveBrowserData();
                        pushAdblockConfig();
                        showSettingsPage();
                    });
        }
        for (String domain : new ArrayList<>(settings.getAdAllowlist())) {
            viaRow(domain, "已放行广告拦截，点按取消", null, v -> {
                List<String> next = new ArrayList<>(settings.getAdAllowlist());
                next.remove(domain);
                settings = copySettings(null, null, next, null, null,
                        null, null, null, null, null, null);
                saveBrowserData();
                pushAdblockConfig();
                showSettingsPage();
            });
        }
        viaRow("缓存占用", "网页缓存上限 300MB，超限自动清最旧",
                cacheSizeLabel, v -> confirmClearCache());
        viaRow("清除浏览数据", "历史 / Cookie / 缓存", null,
                v -> confirmClearData());
        viaSection("翻译");
        viaRow("允许翻译的网站", settings.getAutoTranslateDomains().size() + " 个",
                null, v -> showAutoTranslatePage());
        for (String domain : new ArrayList<>(
                settings.getTranslateFabHiddenDomains())) {
            viaRow(domain, "翻译按键已隐藏，点按恢复", null, v -> {
                List<String> next = new ArrayList<>(
                        settings.getTranslateFabHiddenDomains());
                next.remove(domain);
                settings = copySettings(null, null, null, null, null, next,
                        null, null, null, null, null);
                saveBrowserData();
                updateFabs();
                showSettingsPage();
            });
        }
        // v0.2.20：设置里导入导出入口去掉（迪迦要求）；
        // ExportImport 底层代码保留但界面无入口
        // v0.2.21 设置清理：更新分流规则/后台运行设置两行去掉
        // （迪迦要求）；规则更新底层代码保留但界面无入口，
        // 规则集随版本内置更新
        viaSection("代理");
        viaSwitchRow("浏览器代理连接通知",
                browserProxyNotifEnabled()
                        ? "仅浏览器代理时状态栏显示并保活"
                        : "已关闭，浏览器代理后台可能被系统杀掉",
                browserProxyNotifEnabled(), (b, checked) -> {
                    getSharedPreferences("zz_prefs", MODE_PRIVATE).edit()
                            .putBoolean(
                                    V0221Logic.BROWSER_PROXY_NOTIF_PREF,
                                    checked)
                            .apply();
                    if (checked) ensureNotificationPermission();
                    syncBrowserProxyNotification();
                    showSettingsPage();
                });
        viaSection("关于");
        // v0.2.16 设置清理：日志/上传自测入口去掉；日志后台
        // 保留，长按版本号调取（页面菜单里也有日志入口）。
        // v0.2.18：点按版本号行打开 GitHub Releases 下载新版，
        // 长按仍进日志（v0.2.16 入口保留）
        TextView versionRow = viaRow("zz",
                "火狐引擎 · v" + VERSION + " · 点按打开 GitHub 下载新版",
                "›", v -> openUrlNewTab(GITHUB_RELEASES_URL, false));
        View versionRowParent = (View) versionRow.getParent().getParent();
        versionRowParent.setOnLongClickListener(v -> {
            refreshLog();
            showPage(logPage);
            return true;
        });
    }

    /**
     * 文字大小百分比单选：siteHost 为 null 改全局比例，
     * 否则只改该站并记住（v0.2.8，重启恢复，未设置的站跟随全局）。
     */
    private void showTextZoomDialog(String siteHost) {
        java.util.List<Integer> options =
                V025Logic.INSTANCE.getTEXT_ZOOM_OPTIONS();
        boolean site = siteHost != null && !siteHost.isEmpty();
        int current = site
                ? V028Logic.INSTANCE.effectiveTextZoom(settings.getTextZoom(),
                        settings.getSiteTextZoom(), siteHost)
                : V025Logic.INSTANCE.normalizeTextZoom(settings.getTextZoom());
        int extra = site ? 1 : 0;
        String[] items = new String[options.size() + extra];
        int checked = 0;
        for (int i = 0; i < options.size(); i++) {
            items[i] = V025Logic.INSTANCE.textZoomLabel(options.get(i));
            if (options.get(i) == current) checked = i;
        }
        if (site) {
            items[options.size()] = "跟随全局（"
                    + V025Logic.INSTANCE.textZoomLabel(settings.getTextZoom())
                    + "）";
            if (!V028Logic.INSTANCE.hasSiteTextZoom(
                    settings.getSiteTextZoom(), siteHost)) {
                checked = options.size();
            }
        }
        dialogBuilder()
                .setTitle(site ? "本站文字大小 · " + siteHost : "文字大小（全局）")
                .setSingleChoiceItems(items, checked, (dlg, which) -> {
                    if (site && which == options.size()) {
                        settings = copySettingsSiteTextZoom(siteHost, null);
                    } else if (site) {
                        settings = copySettingsSiteTextZoom(
                                siteHost, options.get(which));
                    } else {
                        settings = copySettingsTextZoom(options.get(which));
                    }
                    saveBrowserData();
                    applyTextZoom();
                    dlg.dismiss();
                    showSettingsPage();
                })
                .show();
    }

    /** 下拉刷新开关（v0.2.10，持久化记住，默认开）。 */
    private BrowserSettings copySettingsPullRefresh(boolean enabled) {
        return new BrowserSettings(
                settings.getSearchEngine(), settings.getDarkTheme(),
                settings.getUserAgentPreset(), settings.getTextZoom(),
                settings.getAdBlockEnabled(), settings.getAdBlockCount(),
                settings.getAdAllowlist(),
                settings.getSubscriptionAutoUpdateHours(),
                settings.getLinkdingUrl(), settings.getLinkdingTokenCipher(),
                settings.getAutoTranslateDomains(),
                settings.getTranslateFabHiddenDomains(),
                settings.getTranslateFabRight(),
                settings.getTranslateFabXFraction(),
                settings.getTranslateFabYFraction(),
                settings.getVpnFabRight(),
                settings.getVpnFabXFraction(), settings.getVpnFabYFraction(),
                settings.getLocalNodesExpanded(), settings.getSiteTextZoom(),
                enabled,
                settings.getWallpaperEnabled(),
                settings.getWallpaperMode(),
                settings.getWallpaperAttemptDate(),
                settings.getWallpaperDate(),
                settings.getWallpaperManualIdx());
    }

    /** 壁纸设置（v0.2.14）：null 参数保持现值。 */
    private BrowserSettings copySettingsWallpaper(Boolean enabled,
            String mode, String attemptDate, String date,
            Integer manualIdx) {
        return new BrowserSettings(
                settings.getSearchEngine(), settings.getDarkTheme(),
                settings.getUserAgentPreset(), settings.getTextZoom(),
                settings.getAdBlockEnabled(), settings.getAdBlockCount(),
                settings.getAdAllowlist(),
                settings.getSubscriptionAutoUpdateHours(),
                settings.getLinkdingUrl(), settings.getLinkdingTokenCipher(),
                settings.getAutoTranslateDomains(),
                settings.getTranslateFabHiddenDomains(),
                settings.getTranslateFabRight(),
                settings.getTranslateFabXFraction(),
                settings.getTranslateFabYFraction(),
                settings.getVpnFabRight(),
                settings.getVpnFabXFraction(), settings.getVpnFabYFraction(),
                settings.getLocalNodesExpanded(), settings.getSiteTextZoom(),
                settings.getPullRefreshEnabled(),
                enabled != null ? enabled : settings.getWallpaperEnabled(),
                mode != null ? mode : settings.getWallpaperMode(),
                attemptDate != null ? attemptDate
                        : settings.getWallpaperAttemptDate(),
                date != null ? date : settings.getWallpaperDate(),
                manualIdx != null ? manualIdx
                        : settings.getWallpaperManualIdx());
    }

    private BrowserSettings copySettingsTextZoom(int percent) {
        return copySettingsZoom(
                V025Logic.INSTANCE.normalizeTextZoom(percent),
                settings.getSiteTextZoom());
    }

    private BrowserSettings copySettingsSiteTextZoom(String host,
            Integer percent) {
        return copySettingsZoom(settings.getTextZoom(),
                V028Logic.INSTANCE.withSiteTextZoom(
                        settings.getSiteTextZoom(), host, percent));
    }

    private BrowserSettings copySettingsZoom(int globalPercent,
            java.util.Map<String, Integer> siteTextZoom) {
        return new BrowserSettings(
                settings.getSearchEngine(), settings.getDarkTheme(),
                settings.getUserAgentPreset(), globalPercent,
                settings.getAdBlockEnabled(), settings.getAdBlockCount(),
                settings.getAdAllowlist(),
                settings.getSubscriptionAutoUpdateHours(),
                settings.getLinkdingUrl(), settings.getLinkdingTokenCipher(),
                settings.getAutoTranslateDomains(),
                settings.getTranslateFabHiddenDomains(),
                settings.getTranslateFabRight(),
                settings.getTranslateFabXFraction(),
                settings.getTranslateFabYFraction(),
                settings.getVpnFabRight(),
                settings.getVpnFabXFraction(), settings.getVpnFabYFraction(),
                settings.getLocalNodesExpanded(), siteTextZoom,
                settings.getPullRefreshEnabled(),
                settings.getWallpaperEnabled(),
                settings.getWallpaperMode(),
                settings.getWallpaperAttemptDate(),
                settings.getWallpaperDate(),
                settings.getWallpaperManualIdx());
    }

    /** 当前标签实际文字比例（本站记录优先，否则全局）。 */
    private int effectiveTextZoom() {
        Tab tab = currentTab();
        String url = tab != null && !tab.home ? tab.url : null;
        return V028Logic.INSTANCE.effectiveTextZoom(settings.getTextZoom(),
                settings.getSiteTextZoom(), url);
    }

    /** 文字缩放即时生效：按当前站比例设 Gecko fontSizeFactor。 */
    private void applyTextZoom() {
        if (runtime == null) return;
        try {
            runtime.getSettings().setAutomaticFontSizeAdjustment(false);
            runtime.getSettings().setFontSizeFactor(
                    V025Logic.INSTANCE.fontSizeFactor(effectiveTextZoom()));
        } catch (Throwable e) {
            log("[theme] 文字缩放失败：" + e.getMessage());
        }
    }

    private void showAutoTranslatePage() {
        openListPage("auto-translate", "允许翻译的网站");
        if (settings.getAutoTranslateDomains().isEmpty()) {
            listContent.addView(label("还没有，翻译时在悬浮键长按菜单里添加", 14, mutedColor()));
        }
        for (String domain : new ArrayList<>(settings.getAutoTranslateDomains())) {
            viaRow(domain, "打开自动翻译，点按取消", null, v -> {
                List<String> next = AutoTranslateLogic.INSTANCE.remove(
                        settings.getAutoTranslateDomains(), domain);
                settings = copySettings(null, null, null, null, next, null,
                        null, null, null, null, null);
                saveBrowserData();
                showAutoTranslatePage();
            });
        }
    }

    private void showUaPresetDialog() {
        UserAgentPreset[] presets = UserAgentPreset.values();
        String[] items = new String[presets.length];
        for (int i = 0; i < presets.length; i++) {
            items[i] = (presets[i].name().equals(settings.getUserAgentPreset())
                    ? "✓ " : "") + presets[i].getLabel();
        }
        dialogBuilder()
                .setTitle("浏览器标识")
                .setItems(items, (d, which) -> {
                    settings = copySettings(null, null, null, presets[which].name(),
                            null, null, null, null, null, null, null);
                    saveBrowserData();
                    for (Tab t : tabs) {
                        if (t.session != null) {
                            t.session.getSettings().setUserAgentOverride(
                                    presets[which].getFixedUa());
                        }
                    }
                    Tab current = currentTab();
                    if (current != null && !current.home
                            && current.session != null) {
                        current.session.reload();
                    }
                    showSettingsPage();
                })
                .show();
    }

    private void confirmClearData() {
        dialogBuilder()
                .setTitle("清除浏览数据")
                .setMessage("清除历史、Cookie 和缓存？本站文字大小记录也会清除。")
                .setPositiveButton("清除", (d, w) -> {
                    history.clear();
                    settings = copySettingsZoom(settings.getTextZoom(),
                            new java.util.HashMap<>());
                    saveBrowserData();
                    applyTextZoom();
                    if (runtime != null) {
                        // GeckoResult 兜底：清除失败只记日志不崩
                        runtime.getStorageController().clearData(
                                        StorageController.ClearFlags.ALL)
                                .exceptionally(e -> {
                                    log("[data] 清除浏览数据失败: " + e);
                                    return null;
                                });
                    }
                    toast("已清除");
                    showSettingsPage();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void updateAdRules() {
        toast("更新中…");
        new Thread(() -> {
            try {
                String text = ProxyHttp.INSTANCE.getText(
                        "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts",
                        proxy.appRoute(), "Mozilla/5.0", 8 * 1024 * 1024);
                Set<String> parsed = AdBlock.INSTANCE.parseRuleText(text);
                if (parsed.isEmpty()) throw new IllegalStateException("规则为空");
                Files.write(new File(getFilesDir(), "ad-rules.txt").toPath(),
                        text.getBytes(StandardCharsets.UTF_8));
                handler.post(() -> {
                    loadAdDomains();
                    pushAdblockConfig();
                    toast("广告规则已更新：" + adDomains.size() + " 条");
                    if ("settings".equals(currentListKind)) showSettingsPage();
                });
            } catch (Throwable e) {
                log("[adblock] 规则更新失败：" + e.getMessage());
                handler.post(() -> toast("规则更新失败"));
            }
        }, "ad-rules").start();
    }

    // ------------------------------------------------ 数据导出/导入 v0.2.18

    /** 导出全量数据（签名迁移备份）：先警告含节点密钥，再选保存位置。 */
    private void exportData() {
        dialogBuilder()
                .setTitle("导出数据")
                .setMessage(ExportImport.SECRET_WARNING + "\n\n"
                        + ExportImport.NO_COOKIES_NOTICE + "\n\n包含："
                        + ExportImport.EXPORT_INCLUDES)
                .setPositiveButton("继续导出", (d, w) -> {
                    Intent intent = new Intent(
                            Intent.ACTION_CREATE_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType(ExportImport.MIME_JSON);
                    intent.putExtra(Intent.EXTRA_TITLE,
                            ExportImport.INSTANCE.exportFileName(
                                    System.currentTimeMillis()));
                    try {
                        startActivityForResult(intent, REQ_EXPORT);
                    } catch (Throwable e) {
                        toast("打不开文件选择器");
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void writeExportTo(Uri uri) {
        new Thread(() -> {
            try {
                String wallpaper64 = null;
                File custom = wallpaperCustomFile();
                if (custom.exists() && custom.length() > 0
                        && custom.length() < 8 * 1024 * 1024) {
                    wallpaper64 = android.util.Base64.encodeToString(
                            Files.readAllBytes(custom.toPath()),
                            android.util.Base64.NO_WRAP);
                }
                String text = ExportImport.INSTANCE.exportFull(
                        currentBrowserState(), proxy.getState(), VERSION,
                        System.currentTimeMillis(), wallpaper64);
                try (OutputStream out = getContentResolver()
                        .openOutputStream(uri)) {
                    if (out == null) throw new java.io.IOException("打不开文件");
                    out.write(text.getBytes(StandardCharsets.UTF_8));
                }
                handler.post(() -> toast("数据已导出，妥善保管这个文件"));
            } catch (Throwable e) {
                log("[export] 导出失败：" + e.getMessage());
                handler.post(() -> toast("导出失败：" + e.getMessage()));
            }
        }, "export-data").start();
    }

    private void importData() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        try {
            startActivityForResult(intent, REQ_IMPORT);
        } catch (Throwable e) {
            toast("打不开文件选择器");
        }
    }

    private String readTextFrom(Uri uri, int maxChars) throws Exception {
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new java.io.IOException("打不开文件");
            java.io.ByteArrayOutputStream buf =
                    new java.io.ByteArrayOutputStream();
            byte[] chunk = new byte[64 * 1024];
            int n;
            while ((n = in.read(chunk)) >= 0) {
                buf.write(chunk, 0, n);
                if (buf.size() > maxChars * 3L) {
                    throw new IllegalStateException("文件太大了");
                }
            }
            return buf.toString("UTF-8");
        }
    }

    private void handleImportFile(Uri uri) {
        new Thread(() -> {
            try {
                String text = readTextFrom(uri,
                        ExportImport.MAX_IMPORT_CHARS);
                ExportImport.ExportBundle bundle =
                        ExportImport.INSTANCE.parseFull(text);
                ExportImport.ImportPreview preview =
                        ExportImport.INSTANCE.preview(bundle);
                handler.post(() -> confirmImport(bundle, preview));
            } catch (ExportImport.ExportImportException e) {
                handler.post(() -> toast(e.getMessage()));
            } catch (Throwable e) {
                log("[import] 读取失败：" + e.getMessage());
                handler.post(() -> toast("导入失败：" + e.getMessage()));
            }
        }, "import-data").start();
    }

    private void confirmImport(ExportImport.ExportBundle bundle,
            ExportImport.ImportPreview preview) {
        String when = new SimpleDateFormat("yyyy-MM-dd HH:mm",
                Locale.ROOT).format(new Date(preview.getExportedAt()));
        dialogBuilder()
                .setTitle("导入数据")
                .setMessage("导出于 " + when + "（v"
                        + preview.getAppVersion() + "）\n"
                        + "书签 " + preview.getBookmarkCount()
                        + " · 历史 " + preview.getHistoryCount()
                        + " · 节点 " + preview.getNodeCount()
                        + " · 订阅 " + preview.getSubscriptionCount()
                        + "\n\n合并：与现有数据合并去重，保留当前选择\n"
                        + "覆盖：" + ExportImport.OVERWRITE_WARNING
                        + "\n导入前会自动备份当前数据。")
                .setPositiveButton("合并导入", (d, w) ->
                        applyImport(bundle,
                                ExportImport.MergeStrategy.MERGE))
                .setNeutralButton("覆盖导入", (d, w) ->
                        applyImport(bundle,
                                ExportImport.MergeStrategy.OVERWRITE))
                .setNegativeButton("取消", null)
                .show();
    }

    private void applyImport(ExportImport.ExportBundle bundle,
            ExportImport.MergeStrategy strategy) {
        new Thread(() -> {
            try {
                // 导入前自动备份当前数据到内部 backups 目录
                File backupDir = new File(getFilesDir(), "backups");
                backupDir.mkdirs();
                String backupText = ExportImport.INSTANCE.exportFull(
                        currentBrowserState(), proxy.getState(), VERSION,
                        System.currentTimeMillis(), null);
                SafeFiles.INSTANCE.writeAtomic(new File(backupDir,
                        ExportImport.INSTANCE.backupFileName(
                                System.currentTimeMillis())), backupText);
                ExportImport.MergeResult result = ExportImport.INSTANCE
                        .applyImport(currentBrowserState(),
                                proxy.getState(), bundle, strategy);
                handler.post(() -> finishImport(result));
            } catch (Throwable e) {
                log("[import] 导入失败：" + e.getMessage());
                handler.post(() -> toast("导入失败：" + e.getMessage()));
            }
        }, "apply-import").start();
    }

    private void finishImport(ExportImport.MergeResult result) {
        BrowserState browser = result.getBrowser();
        bookmarks.clear();
        bookmarks.addAll(browser.getBookmarks());
        history.clear();
        history.addAll(browser.getHistory());
        settings = browser.getSettings();
        shortcuts = new ArrayList<>(BrowserDataLogic.INSTANCE
                .migrateShortcuts(browser.getShortcuts()));
        recentlyClosed.clear();
        recentlyClosed.addAll(browser.getRecentlyClosed());
        proxy.replaceState(result.getNodeState());
        if (result.getCustomWallpaperBase64() != null) {
            try {
                File custom = wallpaperCustomFile();
                custom.getParentFile().mkdirs();
                Files.write(custom.toPath(), android.util.Base64.decode(
                        result.getCustomWallpaperBase64(),
                        android.util.Base64.NO_WRAP));
            } catch (Throwable e) {
                log("[import] 壁纸写回失败：" + e.getMessage());
            }
        }
        saveBrowserData();
        applyTheme();
        refreshHome();
        applyWallpaperToHome();
        applyCoreThen(null);
        ExportImport.ImportStats stats = result.getStats();
        toast("导入完成：书签+" + stats.getBookmarksAdded()
                + " 节点+" + stats.getNodesAdded()
                + "（当前数据已自动备份）");
        if ("settings".equals(currentListKind)) showSettingsPage();
    }

    private void exportBookmarksHtml() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(ExportImport.MIME_HTML);
        intent.putExtra(Intent.EXTRA_TITLE,
                ExportImport.INSTANCE.bookmarksHtmlFileName(
                        System.currentTimeMillis()));
        try {
            startActivityForResult(intent, REQ_EXPORT_BOOKMARKS);
        } catch (Throwable e) {
            toast("打不开文件选择器");
        }
    }

    private void importBookmarksHtml() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        try {
            startActivityForResult(intent, REQ_IMPORT_BOOKMARKS);
        } catch (Throwable e) {
            toast("打不开文件选择器");
        }
    }

    private void handleBookmarksHtml(Uri uri, boolean exporting) {
        new Thread(() -> {
            try {
                if (exporting) {
                    String html = ExportImport.INSTANCE
                            .exportBookmarksHtml(
                                    new ArrayList<>(bookmarks),
                                    System.currentTimeMillis());
                    try (OutputStream out = getContentResolver()
                            .openOutputStream(uri)) {
                        if (out == null) {
                            throw new java.io.IOException("打不开文件");
                        }
                        out.write(html.getBytes(StandardCharsets.UTF_8));
                    }
                    handler.post(() -> toast("书签已导出"));
                } else {
                    String html = readTextFrom(uri,
                            ExportImport.MAX_IMPORT_CHARS);
                    ExportImport.HtmlImportResult parsed =
                            ExportImport.INSTANCE.parseBookmarksHtml(
                                    html, System.currentTimeMillis(),
                                    false);
                    ExportImport.BookmarkMergeResult merged =
                            ExportImport.INSTANCE.mergeBookmarks(
                                    new ArrayList<>(bookmarks),
                                    parsed.getBookmarks());
                    handler.post(() -> {
                        bookmarks.clear();
                        bookmarks.addAll(merged.getBookmarks());
                        saveBrowserData();
                        toast("书签导入完成：新增 "
                                + merged.getAdded() + " 条");
                        if ("settings".equals(currentListKind)) {
                            showSettingsPage();
                        }
                    });
                }
            } catch (Throwable e) {
                log("[import] 书签 HTML 处理失败：" + e.getMessage());
                handler.post(() -> toast("处理失败：" + e.getMessage()));
            }
        }, "bookmarks-html").start();
    }

    /** 分流规则版本标签（设置行副标题）。 */
    private String rulesetVersionLabel() {
        android.content.SharedPreferences meta = getSharedPreferences(
                V0218Logic.RULESET_META_PREFS, MODE_PRIVATE);
        String date = meta.getString(
                V0218Logic.RULESET_META_GEOSITE_DATE, null);
        return date == null ? "内置规则，点按更新到最新"
                : "已更新 " + date + "，点按再次更新";
    }

    /**
     * v0.2.18 规则集应用内更新：下载 geosite/geoip-cn .srs，
     * 全量校验后原子替换，失败保留旧版；替换后失效配置缓存
     * 并重建内核生效。下载走 appRoute（跟随代理现状）。
     */
    private void updateRulesets() {
        toast("更新分流规则中…");
        new Thread(() -> {
            try {
                File dir = CoreController.INSTANCE.ruleSetDirFile(this);
                dir.mkdirs();
                String[][] jobs = {
                        {V0218Logic.RULESET_GEOSITE_CN_URL,
                                V0218Logic.RULESET_GEOSITE_CN_FILE},
                        {V0218Logic.RULESET_GEOIP_CN_URL,
                                V0218Logic.RULESET_GEOIP_CN_FILE},
                };
                // 先全部下载+校验，任一失败整批不替换，保留旧版
                java.util.Map<String, byte[]> downloaded =
                        new java.util.HashMap<>();
                for (String[] job : jobs) {
                    kotlin.Pair<byte[], String> resp =
                            ProxyHttp.INSTANCE.getBytes(job[0],
                                    proxy.appRoute(), "Mozilla/5.0",
                                    16 * 1024 * 1024, 15000, 30000);
                    String error = V0218Logic.INSTANCE
                            .validateRuleSetBytes(resp.getFirst());
                    if (error != null) {
                        throw new IllegalStateException(
                                job[1] + " 校验失败：" + error);
                    }
                    downloaded.put(job[1], resp.getFirst());
                }
                for (String[] job : jobs) {
                    File tmp = new File(dir, job[1] + ".tmp");
                    Files.write(tmp.toPath(), downloaded.get(job[1]));
                    File target = new File(dir, job[1]);
                    if (!tmp.renameTo(target)) {
                        Files.copy(tmp.toPath(), target.toPath(),
                                java.nio.file.StandardCopyOption
                                        .REPLACE_EXISTING);
                        tmp.delete();
                    }
                }
                String today = new SimpleDateFormat("yyyy-MM-dd",
                        Locale.ROOT).format(new Date());
                getSharedPreferences(V0218Logic.RULESET_META_PREFS,
                        MODE_PRIVATE).edit()
                        .putString(V0218Logic.RULESET_META_GEOSITE_DATE,
                                today)
                        .putString(V0218Logic.RULESET_META_GEOIP_DATE,
                                today)
                        .putLong(V0218Logic.RULESET_META_UPDATED_AT,
                                System.currentTimeMillis())
                        .apply();
                CoreController.INSTANCE.invalidateConfigCache();
                handler.post(() -> {
                    toast("分流规则已更新");
                    applyCoreThen(null);
                    if ("settings".equals(currentListKind)) {
                        showSettingsPage();
                    }
                });
            } catch (Throwable e) {
                log("[ruleset] 更新失败，保留旧版：" + e.getMessage());
                handler.post(() -> toast("规则更新失败，已保留旧版"));
            }
        }, "ruleset-update").start();
    }

    /**
     * v0.2.18 后台运行引导：浏览器代理内核在进程内，vivo 省电
     * 杀进程会断。引导去系统电池优化白名单 + vivo 自启动/
     * 后台耗电管理（入口因机型而异，逐个尝试，失败给文字指引）。
     */
    private void openBatterySettings() {
        dialogBuilder()
                .setTitle("后台运行设置")
                .setMessage("只开浏览器代理时，系统省电可能杀掉 zz"
                        + "导致断开。建议：\n"
                        + "1. 电池优化里把 zz 设为不限制\n"
                        + "2. vivo 设置 → 电池 → 后台耗电管理，"
                        + "允许 zz 后台运行\n"
                        + "3. 最近任务里下拉锁定 zz")
                .setPositiveButton("去电池优化设置", (d, w) -> {
                    try {
                        Intent intent = new Intent(
                                android.provider.Settings
                                        .ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                        intent.setData(Uri.parse(
                                "package:" + getPackageName()));
                        startActivity(intent);
                    } catch (Throwable e) {
                        try {
                            startActivity(new Intent(
                                    android.provider.Settings
                                            .ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                        } catch (Throwable e2) {
                            toast("打不开系统设置，手动去电池设置里找 zz");
                        }
                    }
                })
                .setNegativeButton("知道了", null)
                .show();
    }

    // ------------------------------------------------------------ 页面菜单/长按

    private void showPageMenu() {
        Tab tab = currentTab();
        List<String> items = new ArrayList<>(Arrays.asList(
                "刷新", "查找页内", "翻译整页", "分享", "复制链接",
                "添加到主页", "显示二维码", "扫码", "书签", "历史记录",
                "下载列表", "代理", "日志", "设置"));
        dialogBuilder()
                .setItems(items.toArray(new String[0]), (d, which) -> {
                    switch (items.get(which)) {
                        case "刷新":
                            if (tab != null && tab.session != null && !tab.home) {
                                tab.session.reload();
                            }
                            break;
                        case "查找页内":
                            findBar.setVisibility(View.VISIBLE);
                            findInput.requestFocus();
                            break;
                        case "翻译整页":
                            toggleTranslate();
                            break;
                        case "分享":
                            if (tab != null) shareText(tab.url);
                            break;
                        case "复制链接":
                            if (tab != null) copyToClipboard(tab.url);
                            break;
                        case "添加到主页":
                            addCurrentToHome();
                            break;
                        case "显示二维码":
                            if (tab != null) showQrDialog(tab.url);
                            break;
                        case "扫码":
                            startQrScan();
                            break;
                        case "书签":
                            showBookmarksPage();
                            break;
                        case "历史记录":
                            showHistoryPage();
                            break;
                        case "下载列表":
                            showDownloadsPage();
                            break;
                        case "代理":
                            showProxyPage();
                            break;
                        case "日志":
                            refreshLog();
                            showPage(logPage);
                            break;
                        case "设置":
                            showSettingsPage();
                            break;
                    }
                })
                .show();
    }

    /** 网页添加到主页（v0.2.4）：当前网站加为主页快捷方式，带 favicon。 */
    private void addCurrentToHome() {
        Tab tab = currentTab();
        if (tab == null || !V024Logic.INSTANCE.canAddToHome(
                tab.url, tab.incognito, tab.home)) {
            toast(tab != null && tab.incognito
                    ? "无痕标签不能添加到主页" : "当前页面不能添加到主页");
            return;
        }
        List<String> existing = new ArrayList<>();
        for (HomeShortcut sc : shortcuts) existing.add(sc.getUrl());
        if (V024Logic.INSTANCE.isDuplicateShortcut(existing, tab.url)) {
            toast("已在主页");
            return;
        }
        HomeShortcut sc = new HomeShortcut(
                "shortcut-" + UUID.randomUUID(),
                V024Logic.INSTANCE.shortcutTitle(tab.title, tab.url),
                tab.url);
        shortcuts = new ArrayList<>(BrowserDataLogic.INSTANCE
                .upsertShortcut(shortcuts, sc));
        saveBrowserData();
        // favicon 由主页 shortcutCell 渲染时经内核抓取并缓存
        refreshHome();
        toast("已添加到主页");
    }

    private void shareText(String text) {
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TEXT, text);
        startActivity(Intent.createChooser(intent, "分享"));
    }

    private void copyToClipboard(String text) {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("text", text));
        toast("已复制");
    }

    private void showQrDialog(String text) {
        QrEncoder.QrMatrix matrix = QrEncoder.INSTANCE.encode(text);
        if (matrix == null) {
            toast("内容太长，生成不了二维码");
            return;
        }
        int size = matrix.getSize();
        int scale = Math.max(4, 720 / (size + 8));
        Bitmap bitmap = Bitmap.createBitmap((size + 8) * scale,
                (size + 8) * scale, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(Color.WHITE);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                if (matrix.dark(x, y)) {
                    for (int dy = 0; dy < scale; dy++) {
                        for (int dx = 0; dx < scale; dx++) {
                            bitmap.setPixel((x + 4) * scale + dx,
                                    (y + 4) * scale + dy, fgColor());
                        }
                    }
                }
            }
        }
        ImageView image = new ImageView(this);
        image.setImageBitmap(bitmap);
        image.setPadding(dp(24), dp(16), dp(24), dp(8));
        dialogBuilder()
                .setTitle(hostOf(text))
                .setView(image)
                .setPositiveButton("好", null)
                .show();
    }

    private void showContextMenu(Tab tab,
            GeckoSession.ContentDelegate.ContextElement element) {
        String link = element.linkUri;
        String src = element.srcUri;
        List<String> items = new ArrayList<>();
        if (link != null) {
            items.add("新标签打开");
            items.add("无痕标签打开");
            items.add("复制链接");
            items.add("分享链接");
            items.add("显示二维码");
            items.add("下载链接");
        }
        if (src != null && element.type
                == GeckoSession.ContentDelegate.ContextElement.TYPE_IMAGE) {
            items.add("保存图片");
            items.add("复制图片地址");
        }
        if (items.isEmpty()) return;
        dialogBuilder()
                .setTitle(element.linkText != null ? element.linkText
                        : hostOf(link != null ? link : src))
                .setItems(items.toArray(new String[0]), (d, which) -> {
                    switch (items.get(which)) {
                        case "新标签打开":
                            openUrlNewTab(link, false);
                            break;
                        case "无痕标签打开":
                            openUrlNewTab(link, true);
                            break;
                        case "复制链接":
                            copyToClipboard(link);
                            break;
                        case "分享链接":
                            shareText(link);
                            break;
                        case "显示二维码":
                            showQrDialog(link);
                            break;
                        case "下载链接":
                            startDownload(link, null, tab.url,
                                    tab.incognito);
                            break;
                        case "保存图片":
                            startDownload(src, "image/*", tab.url,
                                    tab.incognito);
                            break;
                        case "复制图片地址":
                            copyToClipboard(src);
                            break;
                    }
                })
                .show();
    }

    // ------------------------------------------------------------ 下载

    private void handleExternalResponse(Tab tab, WebResponse response) {
        String url = response.uri;
        String disposition = response.headers != null
                ? response.headers.get("content-disposition") : null;
        String contentType = response.headers != null
                ? response.headers.get("content-type") : null;
        String fileName = DownloadLogic.INSTANCE.guessFileName(
                url, disposition, contentType);
        String id = UUID.randomUUID().toString();
        long total = -1;
        if (response.headers != null) {
            String len = response.headers.get("content-length");
            if (len != null) {
                try {
                    total = Long.parseLong(len.trim());
                } catch (Exception ignored) {
                }
            }
        }
        String etag = response.headers != null
                ? response.headers.get("etag") : null;
        String lastModified = response.headers != null
                ? response.headers.get("last-modified") : null;
        String encoding = response.headers != null
                ? response.headers.get("content-encoding") : null;
        // gzip 时 content-length 是压缩长，与解码后字节对不上，不校验总长
        long expectedTotal = encoding != null
                && encoding.toLowerCase().contains("gzip") ? -1 : total;
        DownloadRecord record = new DownloadRecord(id, fileName, url, total, 0,
                "RUNNING", System.currentTimeMillis(), null, contentType, null,
                0, etag, lastModified);
        if (tab.incognito) incognitoDownloadIds.add(id);
        ensureNotificationPermission();
        upsertDownload(record);
        toast("开始下载 " + fileName);
        if (response.body != null) externalDownloadStreams.put(id, response.body);
        // body 是 Gecko 已走代理拉到的流，写 partial（不二次请求
        // 丢 Cookie）；v0.2.13 暂停保留 partial，继续时用原 URL
        // + Range 续（无 Cookie，服务器拒了如实提示、保留已暂停）
        new Thread(() -> {
            SpeedTrackerWrap tracker = new SpeedTrackerWrap();
            try {
                String uri = saveStreamToDownloads(id, response.body, fileName,
                        contentType, expectedTotal, (downloaded) -> {
                            long speed = tracker.update(downloaded);
                            upsertDownload(copyDownload(record, "RUNNING",
                                    downloaded, null, null, speed));
                            DownloadNotifier.INSTANCE.progress(this, id,
                                    fileName, downloaded, record.getTotalBytes(),
                                    speed);
                        });
                upsertDownload(new DownloadRecord(id, fileName, url,
                        record.getTotalBytes(), tracker.downloaded, "DONE",
                        record.getCreatedAt(), uri, contentType, null, 0,
                        record.getEtag(), record.getLastModified()));
                DownloadNotifier.INSTANCE.finished(this, id, fileName, true);
                handler.post(() -> toast("下载完成 " + fileName));
            } catch (Throwable e) {
                if (e instanceof DownloadManager.IncompleteException) {
                    // 断流不完整：转已暂停保留 partial，点继续续传
                    log("[download] 不完整 " + downloadHostForLog(id, url));
                    upsertDownload(copyDownload(record, "PAUSED",
                            tracker.downloaded, null, e.getMessage(), 0));
                    DownloadNotifier.INSTANCE.paused(this, id, fileName,
                            tracker.downloaded, record.getTotalBytes());
                    handler.post(() -> toast("下载不完整，已暂停可继续"));
                } else if (pausedDownloadIds.contains(id)) {
                    log("[download] 已暂停 " + downloadHostForLog(id, url));
                    upsertDownload(copyDownload(record, "PAUSED",
                            tracker.downloaded, null, null, 0));
                    DownloadNotifier.INSTANCE.paused(this, id, fileName,
                            tracker.downloaded, record.getTotalBytes());
                } else {
                    boolean cancelled = cancelledDownloadIds.contains(id)
                            || V022Logic.INSTANCE
                                    .isCancelledError(e.getMessage());
                    log("[download] " + (cancelled ? "已取消 " : "失败 ")
                            + downloadHostForLog(id, url) + "："
                            + e.getMessage());
                    upsertDownload(copyDownload(record, "FAILED",
                            tracker.downloaded, null,
                            cancelled ? "已取消" : e.getMessage(), 0));
                    if (!cancelled) {
                        DownloadNotifier.INSTANCE.finished(
                                this, id, fileName, false);
                    }
                }
            } finally {
                externalDownloadStreams.remove(id);
            }
        }, "download-external").start();
    }

    private static class SpeedTrackerWrap {
        final DownloadSpeedTracker tracker = new DownloadSpeedTracker(3000);
        long downloaded;
        long lastReport;

        long update(long bytes) {
            downloaded = bytes;
            return tracker.update(System.currentTimeMillis(), bytes);
        }
    }

    private interface ProgressSink {
        void onProgress(long downloaded);
    }

    /**
     * 外部响应流写 partial 文件（暂停保留、继续 Range 续），
     * 写完移入 Download 目录。暂停靠关流打断读 + 标志判定，
     * 抛异常由调用方归类 PAUSED，partial 不删。
     */
    private String saveStreamToDownloads(String id, InputStream input,
            String fileName, String mime, long expectedTotal,
            ProgressSink sink) throws Exception {
        File partial = DownloadManager.INSTANCE.partialFile(this, id);
        long downloaded = 0;
        long lastReport = 0;
        try (OutputStream out = new FileOutputStream(partial)) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = input.read(buffer)) >= 0) {
                if (pausedDownloadIds.contains(id)) {
                    throw new IllegalStateException("下载已暂停");
                }
                if (cancelledDownloadIds.contains(id)) {
                    throw new IllegalStateException("下载已取消");
                }
                out.write(buffer, 0, read);
                downloaded += read;
                long now = System.currentTimeMillis();
                if (now - lastReport >= 300) {
                    lastReport = now;
                    sink.onProgress(downloaded);
                }
            }
            out.flush();
        }
        sink.onProgress(downloaded);
        // v0.2.17 完整性：长度不符不移入 Download、不标完成
        String incomplete = V0217Logic.INSTANCE
                .incompleteError(downloaded, expectedTotal);
        if (incomplete != null) {
            throw new DownloadManager.IncompleteException(
                    downloaded, expectedTotal, incomplete);
        }
        String finalName = fileName;
        return DownloadManager.INSTANCE.movePartialToDownloads(
                this, partial, finalName, mime);
    }

    /** 长按下载：经 ProxyHttp 走内核（fail-closed），同 z。 */
    private void startDownload(String url, String mime, String referer,
            boolean incognito) {
        String id = UUID.randomUUID().toString();
        String fileName = DownloadLogic.INSTANCE.guessFileName(url, null, mime);
        DownloadRecord record = new DownloadRecord(id, fileName, url, -1, 0,
                "RUNNING", System.currentTimeMillis(), null, mime, null, 0);
        if (incognito) incognitoDownloadIds.add(id);
        ensureNotificationPermission();
        upsertDownload(record);
        toast("开始下载 " + fileName);
        runHttpDownload(record, 0, referer);
    }

    /**
     * HTTP 下载/继续共用：resumeFrom>0 带 Range 续传 partial。
     * 暂停抛 PausedException -> PAUSED 保留 partial；服务器不
     * 支持 Range 经 onNotice 提示从头；续传失败保留 PAUSED
     * 可重试（不假装成功），新下载失败 FAILED。
     */
    private void runHttpDownload(DownloadRecord record, long resumeFrom,
            String referer) {
        // 同步清标志，防暂停竞态被线程启动吞掉（v0.2.17）
        DownloadManager.INSTANCE.clearFlags(record.getId());
        String id = record.getId();
        String url = record.getUrl();
        String mime = record.getMimeType();
        new Thread(() -> {
            SpeedTrackerWrap tracker = new SpeedTrackerWrap();
            tracker.downloaded = resumeFrom;
            try {
                // 版本标识随进度一起持久化，暂停后继续可校验源文件
                final String[] validators = new String[]{
                        record.getEtag(), record.getLastModified()};
                DownloadManager.Result result =
                        DownloadManager.INSTANCE.download(
                        this, id, url, proxy.appRoute(),
                        UserAgentPreset.Companion
                                .fromName(settings.getUserAgentPreset())
                                .getFixedUa(),
                        null, referer, mime, resumeFrom,
                        record.getEtag(), record.getLastModified(),
                        record.getTotalBytes(),
                        notice -> {
                            log("[download] " + notice + " " + downloadHostForLog(id, url));
                            handler.post(() -> toast(notice));
                            return kotlin.Unit.INSTANCE;
                        },
                        (etag, lastModified) -> {
                            validators[0] = etag;
                            validators[1] = lastModified;
                            return kotlin.Unit.INSTANCE;
                        },
                        (downloaded, total, name) -> {
                            long speed = tracker.update(downloaded);
                            upsertDownload(new DownloadRecord(id, name, url,
                                    total, downloaded, "RUNNING",
                                    record.getCreatedAt(), null, mime, null,
                                    speed, validators[0], validators[1]));
                            DownloadNotifier.INSTANCE.progress(this, id, name,
                                    downloaded, total, speed);
                            return kotlin.Unit.INSTANCE;
                        });
                upsertDownload(new DownloadRecord(id, result.getFileName(), url,
                        result.getTotalBytes(), result.getTotalBytes(), "DONE",
                        record.getCreatedAt(), result.getLocalUri(),
                        result.getMimeType(), null, 0,
                        result.getEtag(), result.getLastModified()));
                DownloadNotifier.INSTANCE.finished(this, id,
                        result.getFileName(), true);
                handler.post(() -> toast("下载完成 " + result.getFileName()));
            } catch (DownloadManager.IncompleteException e) {
                // 断流不完整：转已暂停保留 partial，点继续续传
                log("[download] 不完整 " + downloadHostForLog(id, url));
                upsertDownload(copyDownload(record, "PAUSED",
                        e.getDownloadedBytes(), null, e.getMessage(), 0));
                DownloadNotifier.INSTANCE.paused(this, id,
                        record.getFileName(), e.getDownloadedBytes(),
                        record.getTotalBytes());
                handler.post(() -> toast("下载不完整，已暂停可继续"));
            } catch (DownloadManager.PausedException e) {
                log("[download] 已暂停 " + downloadHostForLog(id, url));
                upsertDownload(copyDownload(record, "PAUSED",
                        e.getDownloadedBytes(), null, null, 0));
                DownloadNotifier.INSTANCE.paused(this, id,
                        record.getFileName(), e.getDownloadedBytes(),
                        record.getTotalBytes());
            } catch (Throwable e) {
                boolean cancelled = cancelledDownloadIds.contains(id)
                        || V022Logic.INSTANCE.isCancelledError(e.getMessage());
                log("[download] " + (cancelled ? "已取消 " : "失败 ")
                        + downloadHostForLog(id, url) + "："
                        + e.getMessage());
                if (!cancelled && resumeFrom > 0) {
                    // 续传失败：保留已暂停+partial，可再点继续重试
                    upsertDownload(copyDownload(record, "PAUSED",
                            tracker.downloaded, null,
                            "继续失败：" + e.getMessage(), 0));
                    DownloadNotifier.INSTANCE.paused(this, id,
                            record.getFileName(), tracker.downloaded,
                            record.getTotalBytes());
                    handler.post(() -> toast("继续下载失败，已保留暂停"));
                } else {
                    upsertDownload(copyDownload(record, "FAILED",
                            tracker.downloaded, null,
                            cancelled ? "已取消" : e.getMessage(), 0));
                    if (!cancelled) {
                        DownloadNotifier.INSTANCE.finished(
                                this, id, record.getFileName(), false);
                    }
                }
            }
        }, "download").start();
    }

    // ------------------------------------------------------------ 翻译

    private void toggleTranslate() {
        Tab tab = currentTab();
        if (tab == null || tab.home) return;
        if (tab.translated) {
            if (bridge != null) bridge.restore(tab.url);
            tab.translated = false;
            updateFabs();
            return;
        }
        if (tab.translating) return;
        if (bridge == null || !bridgeReady) {
            log("[translate] 扩展桥未就绪，已触发重试安装，稍后再点译");
            if (bridge != null) bridge.retryInstall();
            return;
        }
        log("[translate] 请求提取 " + hostOfTab(tab, tab.url));
        tab.translating = true;
        pendingTranslate.put(tab.url, tab);
        bridge.requestExtract(tab.url);
        handler.postDelayed(() -> {
            if (pendingTranslate.remove(tab.url) != null) {
                tab.translating = false;
                log("[translate] 提取超时 " + hostOfTab(tab, tab.url));
            }
        }, 11000);
    }

    private void maybeAutoTranslate(Tab tab) {
        // v0.2.18：无痕不自动翻译（正文不外发），手动点译仍可
        if (tab.home || tab.incognito || tab.translated
                || tab.translating) return;
        if (!AutoTranslateLogic.INSTANCE.matches(
                settings.getAutoTranslateDomains(), tab.url)) return;
        handler.postDelayed(() -> {
            if (tab == currentTab() && !tab.translated && !tab.translating) {
                toggleTranslate();
            }
        }, 600);
    }

    private void showTranslateMenu() {
        Tab tab = currentTab();
        if (tab == null) return;
        String host = hostOf(tab.url);
        boolean auto = AutoTranslateLogic.INSTANCE.matches(
                settings.getAutoTranslateDomains(), tab.url);
        dialogBuilder()
                .setTitle(host)
                .setItems(new String[]{
                        auto ? "取消一直翻译本站" : "一直翻译本站",
                        "隐藏本站翻译按键",
                }, (d, which) -> {
                    if (which == 0) {
                        List<String> next = auto
                                ? AutoTranslateLogic.INSTANCE.remove(
                                        settings.getAutoTranslateDomains(), host)
                                : AutoTranslateLogic.INSTANCE.add(
                                        settings.getAutoTranslateDomains(), host);
                        settings = copySettings(null, null, null, null, next,
                                null, null, null, null, null, null);
                        saveBrowserData();
                        if (!auto && !tab.translated) toggleTranslate();
                    } else {
                        List<String> next = new ArrayList<>(
                                settings.getTranslateFabHiddenDomains());
                        if (!next.contains(host)) next.add(host);
                        settings = copySettings(null, null, null, null, null,
                                next, null, null, null, null, null);
                        saveBrowserData();
                        updateFabs();
                    }
                })
                .show();
    }

    private void onTranslateSegments(String tabKey, JSONArray items) {
        log("[translate] 提取到 " + items.length() + " 段");
        Tab tab = pendingTranslate.remove(tabKey);
        if (tab == null) return;
        List<String> texts = new ArrayList<>();
        List<Integer> ids = new ArrayList<>();
        List<Double> tops = new ArrayList<>();
        try {
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.getJSONObject(i);
                ids.add(item.optInt("id"));
                texts.add(item.optString("text"));
                tops.add(item.optDouble("top", 0));
            }
        } catch (Exception e) {
            tab.translating = false;
            log("[translate] 段落解析失败：" + e.getMessage());
            return;
        }
        if (texts.isEmpty()) {
            tab.translating = false;
            return;
        }
        double viewport = contentFrame.getHeight();
        List<Integer> order = TranslateLogic.INSTANCE.visibleFirstOrder(
                tops, viewport);
        new Thread(() -> {
            try {
                translateTexts(tab, ids, texts, order);
            } catch (Throwable e) {
                log("[translate] 失败 " + hostOfTab(tab, tab.url) + "：" + e.getMessage());
                handler.post(() -> {
                    tab.translating = false;
                    updateFabs();
                });
            }
        }, "translate").start();
    }

    /**
     * 整页翻译：缓存/去重/可见区优先/分批渐进填回/退避/通道冷却，
     * 通道 clients5→gtx→MyMemory（同 z），请求走内核 fail-closed。
     * 失败不弹窗，只记日志。
     */
    private void translateTexts(Tab tab, List<Integer> ids, List<String> texts,
            List<Integer> order) {
        String[] results = new String[texts.size()];
        Map<String, List<Integer>> byText = new LinkedHashMap<>();
        for (int idx : order) {
            String text = texts.get(idx);
            if (!TranslateLogic.INSTANCE.isTranslatable(text)) {
                results[idx] = text;
                continue;
            }
            String cached = null;
            if (!tab.incognito) {
                synchronized (translateCache) {
                    cached = translateCache.get(text);
                }
            }
            if (cached != null) {
                results[idx] = cached;
            } else {
                byText.computeIfAbsent(text, k -> new ArrayList<>()).add(idx);
            }
        }
        List<String> unique = new ArrayList<>(byText.keySet());
        List<String> reasons = new ArrayList<>();
        int done = 0;
        if (!unique.isEmpty()) {
            List<List<Integer>> groups = TranslateLogic.INSTANCE.chunkIndices(
                    unique, 1500, 40);
            for (List<Integer> group : groups) {
                List<String> groupTexts = new ArrayList<>();
                for (int gi : group) groupTexts.add(unique.get(gi));
                List<String> translated = translateGroup(groupTexts, reasons);
                for (int i = 0; i < group.size(); i++) {
                    String out = translated.get(i);
                    if (out == null) continue;
                    String original = groupTexts.get(i);
                    if (!tab.incognito) synchronized (translateCache) {
                        LinkedHashMap<String, String> next = new LinkedHashMap<>(
                                TranslateLogic.INSTANCE.cachePut(
                                        translateCache, original, out, 600));
                        translateCache.clear();
                        translateCache.putAll(next);
                    }
                    for (int idx : byText.get(original)) {
                        results[idx] = out;
                        done++;
                    }
                }
                // 渐进填回已完成部分
                applyTranslations(tab, ids, results);
            }
            // v0.2.18：无痕译文不落盘
            if (!tab.incognito) persistTranslateCache();
        }
        boolean anyTranslated = false;
        for (int i = 0; i < results.length; i++) {
            if (results[i] != null && !results[i].equals(texts.get(i))) {
                anyTranslated = true;
                break;
            }
        }
        final boolean translatedOk = anyTranslated;
        handler.post(() -> {
            tab.translating = false;
            tab.translated = translatedOk;
            updateFabs();
            if (!translatedOk && !reasons.isEmpty()) {
                log("[translate] 全部失败 " + hostOfTab(tab, tab.url) + "："
                        + TranslateLogic.INSTANCE.describeFailure(reasons));
            }
        });
    }

    private void applyTranslations(Tab tab, List<Integer> ids, String[] results) {
        if (bridge == null) return;
        try {
            JSONArray items = new JSONArray();
            for (int i = 0; i < results.length; i++) {
                if (results[i] == null) continue;
                JSONObject item = new JSONObject();
                item.put("id", ids.get(i));
                item.put("text", results[i]);
                items.put(item);
            }
            if (items.length() > 0) {
                log("[translate] 填回 " + items.length() + " 段");
                bridge.applyTranslations(tab.url, items);
            }
        } catch (Exception e) {
            log("[translate] 填回失败：" + e.getMessage());
        }
    }

    /** 一组文本按通道顺序翻译，返回与输入等长（失败位 null）。 */
    private List<String> translateGroup(List<String> texts, List<String> reasons) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < texts.size(); i++) out.add(null);
        List<TranslateLogic.Channel> channels = channelCooldown.order(
                Arrays.asList(TranslateLogic.Channel.CLIENTS5,
                        TranslateLogic.Channel.GTX,
                        TranslateLogic.Channel.MYMEMORY),
                System.currentTimeMillis());
        for (TranslateLogic.Channel channel : channels) {
            if (!out.contains(null)) break;
            try {
                List<String> result = translateViaChannel(channel, texts);
                for (int i = 0; i < texts.size(); i++) {
                    if (out.get(i) == null && result.get(i) != null
                            && !result.get(i).isBlank()) {
                        out.set(i, result.get(i));
                    }
                }
            } catch (Throwable e) {
                String reason = TranslateLogic.INSTANCE.describeError(e);
                reasons.add(channel.name() + " " + reason);
                if (TranslateLogic.INSTANCE.isRateLimitError(reason)
                        || TranslateLogic.INSTANCE.isRateLimitError(e.getMessage())) {
                    channelCooldown.markRateLimited(channel,
                            System.currentTimeMillis());
                }
            }
        }
        return out;
    }

    private List<String> translateViaChannel(TranslateLogic.Channel channel,
            List<String> texts) throws Exception {
        String ua = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 "
                + "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";
        switch (channel) {
            case CLIENTS5: {
                String url = TranslateLogic.INSTANCE.buildClients5Url(texts, "zh-CN");
                String json = requestWithRetry(channel, url, ua);
                List<String> parsed = TranslateLogic.INSTANCE
                        .parseClients5Response(json, texts.size());
                if (parsed == null) throw new IllegalStateException("clients5 解析失败");
                return parsed;
            }
            case GTX: {
                List<String> out = new ArrayList<>();
                for (String text : texts) {
                    String url = TranslateLogic.INSTANCE.buildGtxUrl(text, "zh-CN");
                    String json = requestWithRetry(channel, url, ua);
                    String parsed = TranslateLogic.INSTANCE.parseGtxResponse(json);
                    out.add(parsed.isBlank() ? null : parsed);
                }
                return out;
            }
            default: { // MYMEMORY
                List<String> out = new ArrayList<>();
                for (String text : texts) {
                    String url = TranslateLogic.INSTANCE.buildMyMemoryUrl(text);
                    String json = requestWithRetry(channel, url, ua);
                    out.add(parseMyMemory(json));
                }
                return out;
            }
        }
    }

    private String parseMyMemory(String json) {
        try {
            JSONObject root = new JSONObject(json);
            if (root.optInt("responseStatus", 0) != 200) return null;
            JSONObject data = root.optJSONObject("responseData");
            String text = data != null ? data.optString("translatedText") : "";
            return text.isBlank() ? null : text;
        } catch (Exception e) {
            return null;
        }
    }

    private String requestWithRetry(TranslateLogic.Channel channel, String url,
            String ua) throws Exception {
        Exception last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            if (attempt > 0) {
                Thread.sleep(TranslateLogic.INSTANCE.backoffDelayMs(attempt - 1,
                        500, 4000));
            }
            try {
                return ProxyHttp.INSTANCE.getText(url, proxy.appRoute(), ua,
                        2 * 1024 * 1024);
            } catch (Exception e) {
                last = e;
                if (TranslateLogic.INSTANCE.isRateLimitError(e.getMessage())) {
                    throw e;
                }
            }
        }
        throw last;
    }

    // ------------------------------------------------------------ 扫码

    private void startQrScan() {
        qrForNodeImport = false;
        launchQrScanner();
    }

    /** 代理页扫码导入节点（v0.2.4，相机+相册复用扫码组件）。 */
    private void startQrScanForNode() {
        qrForNodeImport = true;
        launchQrScanner();
    }

    private void launchQrScanner() {
        if (checkSelfPermission(Manifest.permission.CAMERA)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA},
                    REQ_CAMERA);
            return;
        }
        startActivityForResult(new Intent(this, QrScannerActivity.class), REQ_QR);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
            int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_CAMERA && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startActivityForResult(new Intent(this, QrScannerActivity.class),
                    REQ_QR);
        }
        if (requestCode == REQ_WEB_PERM) {
            boolean anyGranted = false;
            for (int r : grantResults) {
                if (r == PackageManager.PERMISSION_GRANTED) {
                    anyGranted = true;
                }
            }
            if (pendingAndroidPerm != null) {
                if (anyGranted) pendingAndroidPerm.grant();
                else pendingAndroidPerm.reject();
                pendingAndroidPerm = null;
            }
            Runnable granted = pendingWebPermGranted;
            Runnable denied = pendingWebPermDenied;
            pendingWebPermGranted = null;
            pendingWebPermDenied = null;
            if (anyGranted && granted != null) granted.run();
            else if (denied != null) denied.run();
        }
    }

    private void handleQrText(String raw) {
        QrContent content = QrContentLogic.INSTANCE.classify(raw);
        boolean forNode = qrForNodeImport;
        qrForNodeImport = false;
        if (forNode && !(content instanceof QrContent.NodeLink)) {
            toast("这不是节点链接");
            showProxyPage();
            return;
        }
        if (content instanceof QrContent.Url) {
            navigate(((QrContent.Url) content).getUrl());
        } else if (content instanceof QrContent.NodeLink) {
            String result = proxy.importText(
                    ((QrContent.NodeLink) content).getLink());
            toast(result);
            if (result.startsWith("已导入")) setLocalNodesExpanded(true);
            applyCoreThen(null);
            showProxyPage();
        } else if (content instanceof QrContent.Search) {
            navigate(((QrContent.Search) content).getQuery());
        } else {
            String text = ((QrContent.Text) content).getText();
            dialogBuilder()
                    .setTitle("扫码结果")
                    .setMessage(text)
                    .setPositiveButton("复制", (d, w) -> copyToClipboard(text))
                    .setNegativeButton("关闭", null)
                    .show();
        }
    }

    // ------------------------------------------------------------ 内核编排

    private void setSystemEnabled(boolean enabled) {
        if (!enabled) {
            // 同步单范围回落关（VPN 被顶掉/授权拒绝走这里）
            proxy.setSystemEnabled(false);
            applyCoreThen(() -> stopVpnService());
            updateFabs();
            refreshHome();
            return;
        }
        Intent prepare = VpnService.prepare(this);
        if (prepare != null) {
            startActivityForResult(prepare, REQ_VPN);
        } else {
            enableSystem();
        }
    }

    private void enableSystem() {
        // v0.2.20：切到全局系统范围（一套选择，浏览器被接管）
        String error = proxy.setScope(ProxyScope.SYSTEM);
        if (error != null) {
            toast(error);
            if ("proxy".equals(currentListKind)) showProxyPage();
            return;
        }
        startVpnService();
        // v0.2.17：不等猜时间，applyCore 内等 VpnService 真就绪
        applyCoreThen(null);
        updateFabs();
        refreshHome();
    }

    private void startVpnService() {
        Intent intent = new Intent(this, BoxVpnService.class)
                .setAction(BoxVpnService.ACTION_START);
        startForegroundService(intent);
    }

    private void stopVpnService() {
        Intent intent = new Intent(this, BoxVpnService.class)
                .setAction(BoxVpnService.ACTION_STOP);
        startService(intent);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_VPN) {
            if (resultCode == RESULT_OK) {
                enableSystem();
            } else {
                proxy.setSystemEnabled(false);
                toast("系统代理需要 VPN 授权");
                if ("proxy".equals(currentListKind)) showProxyPage();
                            else if ("subscription".equals(currentListKind)) showSubscriptionPage();
            }
        } else if (requestCode == REQ_QR) {
            if (resultCode == RESULT_OK && data != null) {
                String text = data.getStringExtra("qr_text");
                if (text != null && !text.trim().isEmpty()) {
                    handleQrText(text);
                } else {
                    qrForNodeImport = false;
                }
            } else {
                qrForNodeImport = false;
            }
        } else if (requestCode == REQ_EXPORT
                || requestCode == REQ_EXPORT_BOOKMARKS) {
            if (resultCode == RESULT_OK && data != null
                    && data.getData() != null) {
                if (requestCode == REQ_EXPORT) {
                    writeExportTo(data.getData());
                } else {
                    handleBookmarksHtml(data.getData(), true);
                }
            }
        } else if (requestCode == REQ_IMPORT
                || requestCode == REQ_IMPORT_BOOKMARKS) {
            if (resultCode == RESULT_OK && data != null
                    && data.getData() != null) {
                if (requestCode == REQ_IMPORT) {
                    handleImportFile(data.getData());
                } else {
                    handleBookmarksHtml(data.getData(), false);
                }
            }
        } else if (requestCode == REQ_TORRENT) {
            if (resultCode == RESULT_OK && data != null
                    && data.getData() != null) {
                addTorrentFromUri(data.getData());
            }
        } else if (requestCode == REQ_WALLPAPER) {
            if (resultCode == RESULT_OK && data != null
                    && data.getData() != null) {
                onCustomWallpaperPicked(data.getData());
            }
        } else if (requestCode == REQ_FILE) {
            if (pendingFilePrompt != null && pendingFileResult != null) {
                GeckoSession.PromptDelegate.FilePrompt prompt =
                        pendingFilePrompt;
                GeckoResult<GeckoSession.PromptDelegate.PromptResponse>
                        result = pendingFileResult;
                pendingFilePrompt = null;
                pendingFileResult = null;
                if (resultCode == RESULT_OK && data != null) {
                    List<Uri> uris = new ArrayList<>();
                    if (data.getClipData() != null) {
                        for (int i = 0;
                                i < data.getClipData().getItemCount(); i++) {
                            Uri u = data.getClipData().getItemAt(i).getUri();
                            if (u != null) uris.add(u);
                        }
                    }
                    if (uris.isEmpty() && data.getData() != null) {
                        uris.add(data.getData());
                    }
                    if (!uris.isEmpty()) {
                        // v0.2.13 根因修复：不能把相册 content Uri
                        // 直接 confirm 给 Gecko——它内部查 _data 列
                        // 解析路径，现代安卓解析为 null，页面拿到
                        // 空文件发送转圈。先复制到 App 缓存再
                        // confirm 缓存 file Uri（路径必可读）。
                        copyUploadsThenConfirm(prompt, result, uris);
                    } else {
                        log("[upload] 选择器未返回文件");
                        result.complete(prompt.dismiss());
                    }
                } else {
                    log("[upload] 用户取消选文件");
                    result.complete(prompt.dismiss());
                }
            } else {
                log("[upload] 选文件结果回来但 prompt 已丢失"
                        + "（Activity 重建？）");
            }
        }
    }

    /**
     * v0.2.13 上传修复：把选择器返回的 content Uri 流复制到
     * cacheDir/upload-cache/（保留原文件名），再 confirm 缓存
     * file Uri。后台线程复制（大图不阻塞），主线程回 confirm。
     * 全部失败 dismiss+提示；部分失败 confirm 成功的并提示。
     * 日志只记 mime/大小/成败，不记内容与完整路径。
     */
    private void copyUploadsThenConfirm(
            GeckoSession.PromptDelegate.FilePrompt prompt,
            GeckoResult<GeckoSession.PromptDelegate.PromptResponse> result,
            List<Uri> uris) {
        new Thread(() -> {
            List<Uri> files = new ArrayList<>();
            int failed = 0;
            try {
                File dir = new File(getCacheDir(),
                        V0213Logic.UPLOAD_CACHE_DIR);
                if (!dir.exists()) dir.mkdirs();
                cleanStaleUploadCache(dir);
                for (Uri uri : uris) {
                    try {
                        files.add(Uri.fromFile(copyOneUpload(dir, uri)));
                    } catch (Throwable e) {
                        failed++;
                        log("[upload] 复制失败 mime="
                                + getContentResolver().getType(uri)
                                + " : " + e.getMessage());
                    }
                }
            } catch (Throwable e) {
                log("[upload] 缓存目录失败: " + e.getMessage());
            }
            int failedCount = failed;
            handler.post(() -> {
                if (files.isEmpty()) {
                    toast("文件读取失败，换一张图再试");
                    result.complete(prompt.dismiss());
                } else {
                    if (failedCount > 0) {
                        toast(failedCount + " 个文件读取失败");
                    }
                    log("[upload] confirm 缓存文件 " + files.size()
                            + " 个，失败 " + failedCount + " 个");
                    result.complete(prompt.confirm(this,
                            files.toArray(new Uri[0])));
                }
            });
        }, "upload-copy").start();
    }

    /** 复制一个选中文件到缓存，返回缓存 File；失败抛异常。 */
    private File copyOneUpload(File dir, Uri uri) throws Exception {
        String mime = getContentResolver().getType(uri);
        String name = V0213Logic.INSTANCE.sanitizeFileName(
                queryDisplayName(uri), mime, System.currentTimeMillis());
        File out = new File(dir, name);
        for (int i = 1; out.exists(); i++) {
            out = new File(dir,
                    V0213Logic.INSTANCE.dedupeFileName(name, i));
        }
        long bytes;
        try (InputStream in = getContentResolver().openInputStream(uri);
             OutputStream os = new FileOutputStream(out)) {
            if (in == null) throw new java.io.IOException("打不开文件流");
            bytes = V0213Logic.INSTANCE.copyStream(in, os);
        } catch (Throwable e) {
            out.delete();
            throw e instanceof Exception ? (Exception) e
                    : new java.io.IOException(String.valueOf(e));
        }
        if (bytes <= 0) {
            out.delete();
            throw new java.io.IOException("文件为空");
        }
        log("[upload] 已复制 mime=" + mime + " 大小=" + bytes);
        return out;
    }

    /** 查选择器文件的原文件名，查不到返回 null（用 MIME 补名）。 */
    private String queryDisplayName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME},
                null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) return c.getString(idx);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** 清理超过 24h 的上传缓存副本，不动刚复制的。 */
    private void cleanStaleUploadCache(File dir) {
        File[] old = dir.listFiles();
        if (old == null) return;
        long cutoff = System.currentTimeMillis()
                - V0213Logic.UPLOAD_CACHE_STALE_MS;
        for (File f : old) {
            if (f.isFile() && f.lastModified() < cutoff) f.delete();
        }
    }

    /**
     * 上传自测页：本地 HTML 写缓存后 file:// 打开，选图后页面
     * FileReader 真读显示名字/大小/类型，验证上传链路通不通。
     */
    private void openUploadTestPage() {
        try {
            File page = new File(getCacheDir(), "upload-test.html");
            Files.write(page.toPath(),
                    V0213Logic.INSTANCE.uploadTestHtml()
                            .getBytes(StandardCharsets.UTF_8));
            newTab(Uri.fromFile(page).toString(), false, false);
        } catch (Throwable e) {
            log("[upload] 自测页打开失败: " + e.getMessage());
            toast("自测页打开失败");
        }
    }

    // ------------------------------------------------------------ 壁纸 v0.2.14

    private String todayYmd() {
        return new SimpleDateFormat("yyyyMMdd", Locale.ROOT)
                .format(new Date());
    }

    private File wallpaperCacheDir() {
        File dir = new File(getCacheDir(),
                V0214Logic.WALLPAPER_CACHE_DIR);
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    private File wallpaperCustomFile() {
        return new File(new File(getFilesDir(),
                V0214Logic.WALLPAPER_CUSTOM_DIR), "custom.jpg");
    }

    /** 当前应显示的壁纸文件：自选优先，其次最近一张必应缓存。 */
    private File currentWallpaperFile() {
        if (V0214Logic.WALLPAPER_MODE_CUSTOM.equals(
                settings.getWallpaperMode())) {
            File custom = wallpaperCustomFile();
            if (custom.exists() && custom.length() > 0) return custom;
        }
        File dir = wallpaperCacheDir();
        File dated = new File(dir, V0214Logic.INSTANCE
                .wallpaperFileName(settings.getWallpaperDate()));
        if (dated.exists() && dated.length() > 0) return dated;
        File[] files = dir.listFiles();
        File newest = null;
        if (files != null) {
            for (File f : files) {
                if (f.isFile() && f.length() > 0 && (newest == null
                        || f.lastModified() > newest.lastModified())) {
                    newest = f;
                }
            }
        }
        return newest;
    }

    /** 按屏幕尺寸采样解码壁纸，防大图 OOM；失败返回 null。 */
    private Bitmap decodeWallpaper(File file) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return null;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = V0214Logic.INSTANCE.decodeSampleSize(
                    bounds.outWidth, bounds.outHeight);
            return BitmapFactory.decodeFile(
                    file.getAbsolutePath(), opts);
        } catch (Throwable e) {
            log("[wallpaper] 解码失败: " + e.getMessage());
            return null;
        }
    }

    /** 把当前壁纸图上屏（或隐藏回到纯色），并刷新主页样式。 */
    private void applyWallpaperToHome() {
        if (wallpaperView == null) return;
        if (!settings.getWallpaperEnabled()) {
            wallpaperBitmap = null;
            wallpaperView.setImageBitmap(null);
        } else {
            File file = currentWallpaperFile();
            Bitmap bmp = file != null ? decodeWallpaper(file) : null;
            wallpaperBitmap = bmp;
            // 还没拉到图：纯色主页，不白屏（显隐由 applyChromeStyle 管，
            // 仅主页显示，网页页/列表页不透壁纸）
            wallpaperView.setImageBitmap(bmp);
        }
        refreshHome();
        applyChromeStyle();
    }

    /**
     * 壁纸入口：先上屏已有图，再按需后台拉今天的必应图。
     * 下载走 appRoute（跟随浏览器代理现状：代理开走节点、
     * 关则内核直连），失败当天不重试、沿用上一张。
     * [forceIdx] >=0 为手动换一张（取往前第 idx 天的图）。
     */
    private void refreshWallpaper(boolean manual) {
        refreshWallpaper(manual, manual);
    }

    /**
     * [notifyUser] 手动操作给明确提示（成功「壁纸已更换」/失败
     * 「壁纸更换失败」保留上一张）；每日自动轮换不弹窗只记日志。
     */
    private void refreshWallpaper(boolean manual, boolean notifyUser) {
        applyWallpaperToHome();
        if (wallpaperFetchBusy) {
            if (notifyUser) toast("壁纸正在更换，稍等一下");
            return;
        }
        boolean due = manual
                ? settings.getWallpaperEnabled()
                : V0214Logic.INSTANCE.shouldFetchWallpaper(
                        settings.getWallpaperEnabled(),
                        settings.getWallpaperMode(),
                        settings.getWallpaperAttemptDate(), todayYmd());
        if (!due) {
            // 已是最新/自选模式：手动操作也给明确结果
            String msg = V0215Logic.INSTANCE.wallpaperToast(
                    notifyUser, wallpaperBitmap != null,
                    wallpaperBitmap != null ? null : "还没有壁纸图");
            if (msg != null) toast(msg);
            return;
        }
        int idx = manual ? settings.getWallpaperManualIdx() : 0;
        wallpaperFetchBusy = true;
        new Thread(() -> {
            String today = todayYmd();
            try {
                String json = ProxyHttp.INSTANCE.getText(
                        V0214Logic.INSTANCE.bingApiUrl(idx),
                        proxy.appRoute(),
                        "Mozilla/5.0 (Linux; Android) zz/" + VERSION,
                        256 * 1024);
                String imageUrl = V0214Logic.INSTANCE
                        .parseBingImageUrl(json);
                String date = V0214Logic.INSTANCE.parseBingDate(json);
                if (imageUrl == null) {
                    throw new java.io.IOException("壁纸接口无图片");
                }
                byte[] bytes = ProxyHttp.INSTANCE.getBytes(
                        imageUrl, proxy.appRoute(),
                        "Mozilla/5.0 (Linux; Android) zz/" + VERSION,
                        V0214Logic.WALLPAPER_MAX_BYTES,
                        10_000, 20_000).getFirst();
                if (bytes.length == 0) {
                    throw new java.io.IOException("壁纸为空");
                }
                File out = new File(wallpaperCacheDir(),
                        V0214Logic.INSTANCE.wallpaperFileName(
                                date.isEmpty() ? today : date));
                Files.write(out.toPath(), bytes);
                trimWallpaperCache(out.getName());
                handler.post(() -> {
                    settings = copySettingsWallpaper(null,
                            V0214Logic.WALLPAPER_MODE_BING, today,
                            date.isEmpty() ? today : date, null);
                    saveBrowserData();
                    applyWallpaperToHome();
                    log("[wallpaper] 已更新 " + out.getName()
                            + " " + bytes.length + "B");
                    String msg = V0215Logic.INSTANCE.wallpaperToast(
                            notifyUser, true, null);
                    if (msg != null) toast(msg);
                });
            } catch (Throwable e) {
                log("[wallpaper] 拉取失败，沿用旧图: "
                        + e.getMessage());
                handler.post(() -> {
                    // 记录尝试日期：失败当天不重试轰炸
                    settings = copySettingsWallpaper(null, null,
                            today, null, null);
                    saveBrowserData();
                    String msg = V0215Logic.INSTANCE.wallpaperToast(
                            notifyUser, false,
                            e.getMessage() != null
                                    && e.getMessage().contains("无图片")
                                    ? "壁纸接口无图片" : "网络问题");
                    if (msg != null) toast(msg);
                });
            } finally {
                wallpaperFetchBusy = false;
            }
        }, "wallpaper-fetch").start();
    }

    /** 必应壁纸只留最近几张，当前图永不删。 */
    private void trimWallpaperCache(String keepName) {
        File dir = wallpaperCacheDir();
        File[] files = dir.listFiles();
        if (files == null) return;
        List<V0214Logic.CacheEntry> entries = new ArrayList<>();
        for (File f : files) {
            if (f.isFile()) {
                entries.add(new V0214Logic.CacheEntry(
                        f.getName(), f.length(), f.lastModified()));
            }
        }
        Set<String> keep = new HashSet<>();
        if (keepName != null) keep.add(keepName);
        for (String name : V0214Logic.INSTANCE.evictionPlan(
                entries, V0214Logic.WALLPAPER_KEEP,
                Long.MAX_VALUE, keep)) {
            File f = new File(dir, name);
            if (V0214Logic.INSTANCE.isSafeCacheFile(dir, f)) {
                f.delete();
            }
        }
    }

    /** 选相册图当壁纸：复制到 filesDir（清缓存不动它）。 */
    private void pickCustomWallpaper() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("image/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(
                    Intent.createChooser(intent, "选择壁纸图片"),
                    REQ_WALLPAPER);
        } catch (Exception e) {
            toast(V0215Logic.INSTANCE.wallpaperToast(
                    true, false, "打不开图片选择器"));
        }
    }

    private void onCustomWallpaperPicked(Uri uri) {
        new Thread(() -> {
            try {
                File out = wallpaperCustomFile();
                // 先写临时文件，成功才替换，失败保留上一张自选壁纸
                File tmp = new File(out.getParentFile(),
                        out.getName() + ".tmp");
                File parent = out.getParentFile();
                if (parent != null && !parent.exists()) {
                    parent.mkdirs();
                }
                long bytes;
                try (InputStream in = getContentResolver()
                        .openInputStream(uri);
                     OutputStream os = new FileOutputStream(tmp)) {
                    if (in == null) {
                        throw new java.io.IOException("打不开图片");
                    }
                    bytes = V0213Logic.INSTANCE.copyStream(in, os);
                }
                if (bytes <= 0 || decodeWallpaper(tmp) == null) {
                    tmp.delete();
                    throw new java.io.IOException("这张图读不了");
                }
                if (!tmp.renameTo(out)) {
                    tmp.delete();
                    throw new java.io.IOException("保存壁纸失败");
                }
                handler.post(() -> {
                    settings = copySettingsWallpaper(true,
                            V0214Logic.WALLPAPER_MODE_CUSTOM,
                            null, null, null);
                    saveBrowserData();
                    applyWallpaperToHome();
                    toast(V0215Logic.INSTANCE.wallpaperToast(
                            true, true, null));
                    if ("settings".equals(currentListKind)) {
                        showSettingsPage();
                    }
                });
            } catch (Throwable e) {
                log("[wallpaper] 自选壁纸失败: " + e.getMessage());
                handler.post(() -> toast(V0215Logic.INSTANCE
                        .wallpaperToast(true, false, e.getMessage())));
            }
        }, "wallpaper-custom").start();
    }

    // ------------------------------------------------------------ 缓存 v0.2.14

    /** 目录递归总字节（只读统计，不删任何东西）。 */
    private long dirBytes(File dir) {
        if (dir == null || !dir.exists()) return 0;
        if (dir.isFile()) return dir.length();
        long total = 0;
        File[] children = dir.listFiles();
        if (children != null) {
            for (File c : children) total += dirBytes(c);
        }
        return total;
    }

    /** Gecko profile 里网页缓存目录（cache2 等）总字节。 */
    private long geckoWebCacheBytes() {
        File mozilla = new File(getFilesDir(), "mozilla");
        return cacheNamedBytes(mozilla, 0);
    }

    private long cacheNamedBytes(File dir, int depth) {
        if (dir == null || !dir.exists() || depth > 4) return 0;
        long total = 0;
        File[] children = dir.listFiles();
        if (children == null) return 0;
        for (File c : children) {
            if (!c.isDirectory()) continue;
            String name = c.getName();
            if (name.equals("cache2") || name.equals("cache")
                    || name.equals("startupCache")
                    || name.equals("shader-cache")) {
                total += dirBytes(c);
            } else {
                total += cacheNamedBytes(c, depth + 1);
            }
        }
        return total;
    }

    /** 缓存分类占用（设置页显示）：网页/图标/翻译/壁纸/临时/日志。 */
    private Map<String, Long> cacheBreakdown() {
        Map<String, Long> map = new LinkedHashMap<>();
        map.put("网页缓存", geckoWebCacheBytes()
                + Math.max(0, dirBytes(getCacheDir())
                        - dirBytes(new File(getCacheDir(),
                                V0214Logic.WALLPAPER_CACHE_DIR))
                        - dirBytes(new File(getCacheDir(),
                                V0213Logic.UPLOAD_CACHE_DIR))));
        map.put("网站图标", dirBytes(new File(getFilesDir(), "favicon")));
        map.put("翻译缓存",
                new File(getFilesDir(), "translate-cache.json").length());
        map.put("壁纸", dirBytes(new File(getCacheDir(),
                V0214Logic.WALLPAPER_CACHE_DIR)));
        map.put("上传临时", dirBytes(new File(getCacheDir(),
                V0213Logic.UPLOAD_CACHE_DIR)));
        File ext = getExternalFilesDir(null);
        map.put("日志", new File(ext != null ? ext : getFilesDir(),
                "box.log").length()
                + new File(getFilesDir(), BoxApplication.CRASH_LOG)
                        .length());
        return map;
    }

    private long cacheTotalBytes(Map<String, Long> breakdown) {
        long total = 0;
        for (long v : breakdown.values()) total += v;
        return total;
    }

    /** 后台算缓存占用，算完刷新设置页标签。 */
    private void refreshCacheSizeLabel() {
        new Thread(() -> {
            String label = V0214Logic.INSTANCE.formatBytes(
                    cacheTotalBytes(cacheBreakdown()));
            handler.post(() -> {
                cacheSizeLabel = label;
                if ("settings".equals(currentListKind)) {
                    showSettingsPage();
                }
            });
        }, "cache-size").start();
    }

    /**
     * 一键清缓存：Gecko ALL_CACHES（不动 Cookie/登录）+ 图标/
     * 翻译/壁纸缓存/上传临时/日志。不动书签/历史/节点/订阅，
     * 不动已暂停下载 partial，不动自选壁纸。
     */
    private void confirmClearCache() {
        new Thread(() -> {
            Map<String, Long> breakdown = cacheBreakdown();
            long total = cacheTotalBytes(breakdown);
            StringBuilder detail = new StringBuilder();
            for (Map.Entry<String, Long> e : breakdown.entrySet()) {
                if (e.getValue() > 0) {
                    detail.append(e.getKey()).append(" ")
                            .append(V0214Logic.INSTANCE
                                    .formatBytes(e.getValue()))
                            .append("\n");
                }
            }
            handler.post(() -> dialogBuilder()
                    .setTitle("清理缓存")
                    .setMessage("当前缓存共 "
                            + V0214Logic.INSTANCE.formatBytes(total)
                            + "\n" + detail
                            + "清理不动书签、历史、节点和登录状态，"
                            + "已暂停的下载也不会动。")
                    .setPositiveButton("清理", (d, w) -> clearCacheNow())
                    .setNegativeButton("取消", null)
                    .show());
        }, "cache-size").start();
    }

    private void clearCacheNow() {
        if (runtime != null) {
            runtime.getStorageController().clearData(
                            StorageController.ClearFlags.ALL_CACHES)
                    .exceptionally(e -> {
                        log("[cache] Gecko 缓存清理失败: " + e);
                        return null;
                    });
        }
        new Thread(() -> {
            deleteCacheDirContents(new File(getFilesDir(), "favicon"));
            faviconCache.clear();
            synchronized (translateCache) {
                translateCache.clear();
            }
            new File(getFilesDir(), "translate-cache.json").delete();
            deleteCacheDirContents(new File(getCacheDir(),
                    V0214Logic.WALLPAPER_CACHE_DIR));
            deleteCacheDirContents(new File(getCacheDir(),
                    V0213Logic.UPLOAD_CACHE_DIR));
            new File(getCacheDir(), "upload-test.html").delete();
            new File(getFilesDir(), BoxApplication.CRASH_LOG).delete();
            cleanOrphanPartials();
            handler.post(() -> {
                toast("缓存已清理");
                cacheSizeLabel = "计算中…";
                refreshCacheSizeLabel();
                // 必应壁纸缓存清了：允许今天重新拉一张
                settings = copySettingsWallpaper(null, null, "",
                        null, null);
                saveBrowserData();
                refreshWallpaper(false);
                if ("settings".equals(currentListKind)) {
                    showSettingsPage();
                }
            });
        }, "cache-clear").start();
    }

    /** 删缓存目录内全部文件（逐个过路径安全闸，不删目录本身）。 */
    private void deleteCacheDirContents(File dir) {
        if (dir == null || !dir.exists()) return;
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File c : children) {
            if (!V0214Logic.INSTANCE.isSafeCacheFile(dir, c)) continue;
            if (c.isDirectory()) {
                deleteCacheDirContents(c);
                c.delete();
            } else {
                c.delete();
            }
        }
    }

    /**
     * 清下载残留：已暂停/下载中的 partial 绝不动（续传靠它），
     * 只清无记录孤儿（>24h）、失败超 7 天、已完成残留。
     */
    private void cleanOrphanPartials() {
        File dir = new File(getFilesDir(), "download-partial");
        File[] files = dir.listFiles();
        if (files == null) return;
        Map<String, String> statusById = new HashMap<>();
        for (DownloadRecord d : downloads) {
            statusById.put(d.getId(), d.getStatus());
        }
        long now = System.currentTimeMillis();
        for (File f : files) {
            if (!f.isFile() || !f.getName().endsWith(".part")) continue;
            String id = f.getName().substring(
                    0, f.getName().length() - ".part".length());
            if (V0214Logic.INSTANCE.shouldCleanPartial(
                    statusById.get(id), f.lastModified(), now)
                    && V0214Logic.INSTANCE.isSafeCacheFile(dir, f)) {
                f.delete();
            }
        }
    }

    /**
     * 启动自动维护（后台一次，不轮询）：上传临时 >24h、壁纸留
     * 最近 3 张、favicon 超限删最旧、翻译缓存瘦身、崩溃日志
     * 超限清、下载残留按规则清。只动明确缓存，防误删见
     * V0214Logic.isSafeCacheFile / shouldCleanPartial。
     */
    private void runCacheMaintenance() {
        new Thread(() -> {
            try {
                File uploadDir = new File(getCacheDir(),
                        V0213Logic.UPLOAD_CACHE_DIR);
                if (uploadDir.exists()) cleanStaleUploadCache(uploadDir);
                File current = currentWallpaperFile();
                trimWallpaperCache(current != null
                        ? current.getName() : null);
                trimFaviconCache();
                synchronized (translateCache) {
                    LinkedHashMap<String, String> trimmed =
                            V0214Logic.INSTANCE.trimTranslateCache(
                                    new LinkedHashMap<>(translateCache));
                    if (trimmed.size() != translateCache.size()) {
                        translateCache.clear();
                        translateCache.putAll(trimmed);
                        persistTranslateCache();
                    }
                }
                File crash = new File(getFilesDir(),
                        BoxApplication.CRASH_LOG);
                if (crash.length()
                        > V0214Logic.CRASH_LOG_MAX_BYTES) {
                    crash.delete();
                }
                cleanOrphanPartials();
                log("[cache] 启动维护完成");
            } catch (Throwable e) {
                log("[cache] 启动维护失败: " + e.getMessage());
            }
        }, "cache-maintenance").start();
    }

    /** favicon 磁盘缓存超限（200 个 / 5MB）删最旧。 */
    private void trimFaviconCache() {
        File dir = new File(getFilesDir(), "favicon");
        File[] files = dir.listFiles();
        if (files == null) return;
        List<V0214Logic.CacheEntry> entries = new ArrayList<>();
        for (File f : files) {
            if (f.isFile()) {
                entries.add(new V0214Logic.CacheEntry(
                        f.getName(), f.length(), f.lastModified()));
            }
        }
        for (String name : V0214Logic.INSTANCE.evictionPlan(
                entries, V0214Logic.FAVICON_MAX_FILES,
                V0214Logic.FAVICON_MAX_BYTES)) {
            File f = new File(dir, name);
            if (V0214Logic.INSTANCE.isSafeCacheFile(dir, f)) {
                f.delete();
            }
        }
    }

    private boolean browserProxyNotifEnabled() {
        return getSharedPreferences("zz_prefs", MODE_PRIVATE)
                .getBoolean(V0221Logic.BROWSER_PROXY_NOTIF_PREF, true);
    }

    /**
     * v0.2.21 仅浏览器代理状态栏通知同步：仅浏览器范围 +
     * 设置开启 + 内核已连接才显示（前台服务保活）；关代理/
     * 切全局系统/设置关通知立即消失；节点不通文案同步。
     */
    private void syncBrowserProxyNotification() {
        NodeProfile current = proxy.currentNode();
        String text = V0221Logic.INSTANCE.browserProxyNotification(
                proxy.getScope(), browserProxyNotifEnabled(),
                "已连接".equals(proxyStatusText()),
                current != null ? current.getName() : null,
                proxy.healthHint(ProxySide.BROWSER) != null);
        if (text != null) {
            BrowserProxyService.start(this, text);
        } else {
            BrowserProxyService.stop(this);
        }
    }

    private void applyCoreThen(Runnable after) {
        applyCoreThen(after, false);
    }

    private void applyCoreThen(Runnable after, boolean toastResult) {
        proxy.applyCore(error -> {
            handler.post(() -> {
                if (error != null) {
                    log("[core] 切换失败：" + error);
                    toast(toastResult ? "重连失败：" + error
                            : "代理切换失败：" + error);
                } else {
                    if (toastResult) toast("重连成功");
                    log("[core] 已切换 范围=" + proxy.getScope()
                            + " 端口=" + proxy.getMixedPort());
                }
                updateFabs();
                syncBrowserProxyNotification();
                syncBtGuard();
                // v0.2.12：开关打开/配置变化后内核就绪，自动测延迟
                if (error == null) maybeAutoMeasureLatency(true);
                if (after != null) after.run();
            });
            return kotlin.Unit.INSTANCE;
        });
    }

    private void pollRevoke() {
        int revoke = ServiceState.INSTANCE.getRevokeCounter().getValue();
        if (revoke != lastRevoke) {
            lastRevoke = revoke;
            if (proxy.getSystemEnabled()) {
                proxy.setSystemEnabled(false);
                log("[core] 系统代理被顶掉，回落并重建内核");
                applyCoreThen(null);
                if ("proxy".equals(currentListKind)
                        && listPage.getVisibility() == View.VISIBLE) {
                    showProxyPage();
                }
            }
        }
        if (foreground) {
            handler.postDelayed(this::pollRevoke, V023Logic.REVOKE_POLL_MS);
        }
    }

    // ------------------------------------------------------------ 日志/错误页

    private void buildLogPage() {
        logPage = new ScrollView(this);
        themeBg(logPage, V023Logic.ROLE_BG);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = new LinearLayout(this);
        row.addView(textButton("‹ 返回", v -> showPage(browserPage)));
        row.addView(textButton("复制日志", v -> {
            copyToClipboard(logText.getText().toString());
            toast("已复制（发我前删掉节点链接）");
        }));
        row.addView(textButton("刷新", v -> refreshLog()));
        row.addView(textButton("清除日志", v -> clearLogs()));
        content.addView(row);
        logText = new TextView(this);
        themeText(logText, V023Logic.ROLE_FG);
        logText.setTextSize(11);
        logText.setTextIsSelectable(true);
        logText.setPadding(dp(12), dp(8), dp(12), dp(24));
        content.addView(logText);
        logPage.addView(content);
        root.addView(logPage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        logPage.setVisibility(View.GONE);
    }

    private void buildErrorPage() {
        errorPage = new LinearLayout(this);
        errorPage.setOrientation(LinearLayout.VERTICAL);
        themeBg(errorPage, V023Logic.ROLE_BG);
        errorPage.addView(label("出错了（没有闪退）", 18, fgColor()));
        LinearLayout row = new LinearLayout(this);
        row.addView(textButton("重试", v -> {
            showPage(browserPage);
            runtime = null;
            applyCoreThen(() -> initGecko());
        }));
        row.addView(textButton("看日志", v -> {
            refreshLog();
            showPage(logPage);
        }));
        row.addView(textButton("复制错误", v ->
                copyToClipboard(errorText.getText().toString())));
        errorPage.addView(row);
        ScrollView scroll = new ScrollView(this);
        errorText = new TextView(this);
        themeText(errorText, V023Logic.ROLE_FG);
        errorText.setTextSize(11);
        errorText.setTextIsSelectable(true);
        errorText.setPadding(dp(12), dp(8), dp(12), dp(24));
        scroll.addView(errorText);
        errorPage.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(errorPage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        errorPage.setVisibility(View.GONE);
    }

    private void showError(String message) {
        errorText.setText(message);
        showPage(errorPage);
    }

    private void log(String line) {
        synchronized (appLog) {
            appLog.append(line).append('\n');
            if (appLog.length() > 60000) {
                appLog.delete(0, appLog.length() - 60000);
            }
        }
    }

    /** 清除全部日志：App 日志 + 崩溃日志 + 内核日志，界面立即刷新。 */
    private void clearLogs() {
        synchronized (appLog) {
            appLog.setLength(0);
        }
        new File(getFilesDir(), BoxApplication.CRASH_LOG).delete();
        File dir = getExternalFilesDir(null);
        File boxLog = new File(dir != null ? dir : getFilesDir(), "box.log");
        try (java.io.RandomAccessFile raf =
                new java.io.RandomAccessFile(boxLog, "rw")) {
            raf.setLength(0);
        } catch (Exception ignored) {
            boxLog.delete();
        }
        refreshLog();
        toast("日志已清除");
    }

    private void refreshLog() {
        StringBuilder sb = new StringBuilder();
        sb.append("=== f v").append(VERSION)
                .append(" 日志（发我前删掉节点链接/UUID）===\n");
        File crash = new File(getFilesDir(), BoxApplication.CRASH_LOG);
        if (crash.exists()) {
            sb.append("\n=== 上次崩溃堆栈 crash.log ===\n");
            try {
                sb.append(new String(Files.readAllBytes(crash.toPath()),
                        StandardCharsets.UTF_8)).append('\n');
            } catch (Exception e) {
                sb.append("读取失败：").append(e.getMessage()).append('\n');
            }
        }
        synchronized (appLog) {
            sb.append(appLog);
        }
        File dir = getExternalFilesDir(null);
        File boxLog = new File(dir != null ? dir : getFilesDir(), "box.log");
        sb.append("\n=== sing-box 内核日志 ===\n");
        try {
            if (boxLog.exists()) {
                String text = new String(Files.readAllBytes(boxLog.toPath()),
                        StandardCharsets.UTF_8);
                text = text.replace("\u0000", "");
                sb.append(text.length() > 30000
                        ? text.substring(text.length() - 30000) : text);
            } else {
                sb.append("(暂无)\n");
            }
        } catch (Exception e) {
            sb.append("读取失败：").append(e.getMessage());
        }
        logText.setText(sb.toString());
    }

    private String downloadHostForLog(String id, String url) {
        return incognitoDownloadIds.contains(id) ? "无痕" : hostOf(url);
    }

    private String hostOf(String url) {
        if (url == null) return "";
        try {
            String host = Uri.parse(url).getHost();
            return host != null ? host : url;
        } catch (Exception e) {
            return url;
        }
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onBackPressed() {
        if (V0215Logic.INSTANCE.backClosesAddress(addressOpen)) {
            hideAddressOverlay();
            return;
        }
        if (fullscreen) {
            setFullscreen(false);
            Tab t = currentTab();
            if (t != null && t.session != null) t.session.exitFullScreen();
            return;
        }
        if (findBar.getVisibility() == View.VISIBLE) {
            findBar.setVisibility(View.GONE);
            return;
        }
        if (listPage.getVisibility() == View.VISIBLE
                || logPage.getVisibility() == View.VISIBLE
                || errorPage.getVisibility() == View.VISIBLE) {
            showPage(browserPage);
            updateFabs();
            return;
        }
        Tab tab = currentTab();
        if (tab != null && !tab.home && tab.canBack && tab.session != null) {
            tab.session.goBack();
        } else if (tab != null && !tab.home) {
            goHome();
        } else {
            moveTaskToBack(true);
        }
    }
}
