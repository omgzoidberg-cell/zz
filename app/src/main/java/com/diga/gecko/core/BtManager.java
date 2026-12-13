package com.diga.gecko.core;

import android.util.Log;

import org.libtorrent4j.Priority;
import org.libtorrent4j.SessionManager;
import org.libtorrent4j.SessionParams;
import org.libtorrent4j.SettingsPack;
import org.libtorrent4j.Sha1Hash;
import org.libtorrent4j.TorrentHandle;
import org.libtorrent4j.TorrentInfo;
import org.libtorrent4j.SessionHandle;
import org.libtorrent4j.TorrentFlags;
import org.libtorrent4j.TorrentStatus;
import org.libtorrent4j.swig.settings_pack;
import org.libtorrent4j.swig.torrent_flags_t;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * v0.2.22 BT/磁力引擎（libtorrent4j，MIT；底层 libtorrent BSD）。
 *
 * 双会话隔离线路（代理设置是会话级的，单会话做不到每任务选线路）：
 * - 走节点会话：peer/tracker/hostname 全经 sing-box bt-in 入站
 *   SOCKS5（强制走当前节点，见 ConfigBuilder BT_INBOUND_TAG），
 *   anonymous_mode 开，DHT/LSD/uTP/入站 TCP 全关（DHT 是 UDP
 *   不走 SOCKS5，开着会暴露真实 IP），监听只绑回环。
 *   代理连不上时 peer 连接直接失败，不回退直连。
 * - 直连会话：DHT/LSD/uTP 正常开，真实 IP 对其他下载者可见
 *   （添加/切换时 UI 已明确提示）。
 *
 * 切换线路 = 先从旧会话移除（不删文件）再加入新会话，
 * 中间态任务不在任何会话里，不泄漏。
 */
public final class BtManager {

    private static final String TAG = "BtManager";

    /** 一次状态快照（轮询线程回调，UI 自行切主线程）。 */
    public static final class Snapshot {
        public String infoHash;
        public String name;
        public long totalBytes;
        public long doneBytes;
        public long speedBytesPerSec;
        public int peers;
        public String recordStatus;
        public String error;
        public boolean hasMetadata;
    }

    public interface Listener {
        void onSnapshot(Snapshot snapshot);
    }

    private static final class Task {
        String route;
        String magnetUri;
        File torrentFile;
        File saveDir;
        boolean userPaused;
        /** 代理未开被守卫暂停（与用户暂停区分，代理恢复自动继续）。 */
        boolean guardPaused;
    }

    private final Map<String, Task> tasks = new ConcurrentHashMap<>();
    private SessionManager nodeSession;
    private SessionManager directSession;
    private int nodeProxyPort = -1;
    private volatile Listener listener;
    private Thread pollThread;
    private volatile boolean polling;

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public boolean hasTask(String infoHash) {
        return infoHash != null && tasks.containsKey(infoHash);
    }

    public boolean hasActiveTasks() {
        for (Task t : tasks.values()) {
            if (!t.userPaused && !t.guardPaused) return true;
        }
        return false;
    }

    // ------------------------------------------------ 会话

    private synchronized SessionManager session(String route, int btPort) {
        if (V0222Logic.ROUTE_DIRECT.equals(route)) {
            if (directSession == null) {
                directSession = new SessionManager();
                SettingsPack pack = SettingsPack.defaultSettings();
                pack.setBoolean(
                        settings_pack.bool_types.enable_dht.swigValue(), true);
                pack.setBoolean(
                        settings_pack.bool_types.enable_lsd.swigValue(), true);
                pack.setBoolean(settings_pack.bool_types
                        .enable_outgoing_utp.swigValue(), true);
                pack.setBoolean(settings_pack.bool_types
                        .enable_incoming_utp.swigValue(), true);
                pack.setString(settings_pack.string_types
                        .listen_interfaces.swigValue(), "0.0.0.0:0,[::]:0");
                directSession.start(new SessionParams(pack));
                Log.i(TAG, "[bt] 直连会话启动");
            }
            return directSession;
        }
        if (nodeSession == null || nodeProxyPort != btPort) {
            if (nodeSession != null) {
                // 端口变了重建会话（任务由调用方重新添加）
                try { nodeSession.stop(); } catch (Throwable ignored) { }
                nodeSession = null;
            }
            nodeSession = new SessionManager();
            SettingsPack pack = SettingsPack.defaultSettings();
            pack.setInteger(settings_pack.int_types.proxy_type.swigValue(),
                    settings_pack.proxy_type_t.socks5.swigValue());
            pack.setString(settings_pack.string_types
                    .proxy_hostname.swigValue(), "127.0.0.1");
            pack.setInteger(settings_pack.int_types.proxy_port.swigValue(),
                    btPort);
            pack.setBoolean(settings_pack.bool_types
                    .proxy_peer_connections.swigValue(), true);
            pack.setBoolean(settings_pack.bool_types
                    .proxy_tracker_connections.swigValue(), true);
            pack.setBoolean(settings_pack.bool_types
                    .proxy_hostnames.swigValue(), true);
            pack.setBoolean(settings_pack.bool_types
                    .anonymous_mode.swigValue(), true);
            // DHT/LSD/uTP 是 UDP 不走 SOCKS5，开着暴露真实 IP，全关；
            // 入站 TCP 关 + 只绑回环，别人连不进来也探不到
            pack.setBoolean(
                    settings_pack.bool_types.enable_dht.swigValue(), false);
            pack.setBoolean(
                    settings_pack.bool_types.enable_lsd.swigValue(), false);
            pack.setBoolean(settings_pack.bool_types
                    .enable_upnp.swigValue(), false);
            pack.setBoolean(settings_pack.bool_types
                    .enable_natpmp.swigValue(), false);
            pack.setBoolean(settings_pack.bool_types
                    .enable_outgoing_utp.swigValue(), false);
            pack.setBoolean(settings_pack.bool_types
                    .enable_incoming_utp.swigValue(), false);
            pack.setBoolean(settings_pack.bool_types
                    .enable_incoming_tcp.swigValue(), false);
            pack.setString(settings_pack.string_types
                    .listen_interfaces.swigValue(), "127.0.0.1:0");
            nodeSession.start(new SessionParams(pack));
            nodeProxyPort = btPort;
            Log.i(TAG, "[bt] 走节点会话启动 proxy=127.0.0.1:" + btPort);
        }
        return nodeSession;
    }

    private TorrentHandle handle(String infoHash) {
        Task task = tasks.get(infoHash);
        if (task == null) return null;
        SessionManager s = V0222Logic.ROUTE_DIRECT.equals(task.route)
                ? directSession : nodeSession;
        if (s == null) return null;
        try {
            TorrentHandle h = s.find(Sha1Hash.parseHex(infoHash));
            return h != null && h.isValid() ? h : null;
        } catch (Throwable e) {
            return null;
        }
    }

    // ------------------------------------------------ 添加

    /**
     * 添加磁力任务。返回 null 成功，否则中文错误。
     * paused=true 时加入后立即暂停（恢复已暂停任务/守卫暂停用）。
     */
    public synchronized String addMagnet(String magnetUri, String infoHash,
                                         File saveDir, String route,
                                         int btPort, boolean paused) {
        if (tasks.containsKey(infoHash)) return "这个任务已经在下载列表里";
        try {
            if (!saveDir.exists() && !saveDir.mkdirs()) {
                return "保存目录创建失败";
            }
            SessionManager s = session(route, btPort);
            torrent_flags_t flags = V0222Logic.ROUTE_DIRECT.equals(route)
                    ? new torrent_flags_t()
                    : TorrentFlags.DISABLE_DHT
                            .or_(TorrentFlags.DISABLE_LSD)
                            .or_(TorrentFlags.DISABLE_PEX);
            s.download(magnetUri, saveDir, flags);
            Task task = new Task();
            task.route = route;
            task.magnetUri = magnetUri;
            task.saveDir = saveDir;
            task.userPaused = paused;
            tasks.put(infoHash, task);
            if (paused) pauseHandle(infoHash);
            startPolling();
            return null;
        } catch (Throwable e) {
            Log.e(TAG, "[bt] addMagnet 失败", e);
            return "添加失败：" + e.getMessage();
        }
    }

    /**
     * 添加种子文件任务。添加前校验全部文件路径安全
     * （防恶意种子路径穿越），不安全直接拒绝。
     * 成功返回 [infoHash, name, totalBytes]，失败返回 null 并
     * 把原因写进 errorOut[0]。
     */
    public synchronized String[] addTorrentFile(File torrentFile,
                                                File saveDir, String route,
                                                int btPort, boolean paused,
                                                String[] errorOut) {
        try {
            TorrentInfo info = new TorrentInfo(torrentFile);
            if (!info.isValid()) {
                errorOut[0] = "种子文件损坏或不是种子文件";
                return null;
            }
            List<String> paths = new ArrayList<>();
            for (int i = 0; i < info.numFiles(); i++) {
                paths.add(info.files().filePath(i));
            }
            if (!V0222Logic.INSTANCE.torrentPathsSafe(paths)) {
                errorOut[0] = "种子文件路径不安全，已拒绝添加";
                return null;
            }
            String infoHash = info.infoHash().toString().toLowerCase();
            if (tasks.containsKey(infoHash)) {
                errorOut[0] = "这个任务已经在下载列表里";
                return null;
            }
            if (!saveDir.exists() && !saveDir.mkdirs()) {
                errorOut[0] = "保存目录创建失败";
                return null;
            }
            SessionManager s = session(route, btPort);
            s.download(info, saveDir);
            Task task = new Task();
            task.route = route;
            task.torrentFile = torrentFile;
            task.saveDir = saveDir;
            task.userPaused = paused;
            tasks.put(infoHash, task);
            if (paused) pauseHandle(infoHash);
            startPolling();
            return new String[]{infoHash, info.name(),
                    String.valueOf(info.totalSize())};
        } catch (Throwable e) {
            Log.e(TAG, "[bt] addTorrentFile 失败", e);
            errorOut[0] = "添加失败：" + e.getMessage();
            return null;
        }
    }

    /** 只解析种子文件拿 infohash/名字/大小/文件列表，不添加。 */
    public static String[] peekTorrentFile(File torrentFile,
                                           String[] errorOut) {
        try {
            TorrentInfo info = new TorrentInfo(torrentFile);
            if (!info.isValid()) {
                errorOut[0] = "种子文件损坏或不是种子文件";
                return null;
            }
            List<String> paths = new ArrayList<>();
            for (int i = 0; i < info.numFiles(); i++) {
                paths.add(info.files().filePath(i));
            }
            if (!V0222Logic.INSTANCE.torrentPathsSafe(paths)) {
                errorOut[0] = "种子文件路径不安全，已拒绝添加";
                return null;
            }
            return new String[]{
                    info.infoHash().toString().toLowerCase(),
                    info.name(),
                    String.valueOf(info.totalSize())};
        } catch (Throwable e) {
            errorOut[0] = "种子文件解析失败：" + e.getMessage();
            return null;
        }
    }

    // ------------------------------------------------ 控制

    private void pauseHandle(String infoHash) {
        TorrentHandle h = handle(infoHash);
        if (h != null) {
            try { h.pause(); } catch (Throwable ignored) { }
        }
    }

    private void resumeHandle(String infoHash) {
        TorrentHandle h = handle(infoHash);
        if (h != null) {
            try { h.resume(); } catch (Throwable ignored) { }
        }
    }

    public synchronized void pause(String infoHash) {
        Task task = tasks.get(infoHash);
        if (task != null) task.userPaused = true;
        pauseHandle(infoHash);
    }

    public synchronized void resume(String infoHash) {
        Task task = tasks.get(infoHash);
        if (task != null) {
            task.userPaused = false;
            if (!task.guardPaused) resumeHandle(infoHash);
        }
    }

    /** 停止做种：暂停任务（文件保留，记录转已完成由 UI 处理）。 */
    public synchronized void stopSeeding(String infoHash) {
        pause(infoHash);
    }

    /**
     * 代理守卫：走节点任务在代理未开时全部暂停（不降级直连），
     * 代理恢复后自动继续（用户手动暂停的不动）。
     */
    public synchronized void setNodeGuardBlocked(boolean blocked) {
        for (Map.Entry<String, Task> e : tasks.entrySet()) {
            Task task = e.getValue();
            if (V0222Logic.ROUTE_DIRECT.equals(task.route)) continue;
            if (blocked && !task.guardPaused) {
                task.guardPaused = true;
                pauseHandle(e.getKey());
            } else if (!blocked && task.guardPaused) {
                task.guardPaused = false;
                if (!task.userPaused) resumeHandle(e.getKey());
            }
        }
    }

    /**
     * 切换线路：先从旧会话移除（不删文件）再加入新会话，
     * 中间态不在任何会话。返回 null 成功，否则中文错误
     * （失败时任务保持移除状态，UI 标失败可重试，不泄漏）。
     */
    public synchronized String switchRoute(String infoHash,
                                           String targetRoute,
                                           int btPort) {
        Task task = tasks.get(infoHash);
        if (task == null) return "任务不存在";
        if (targetRoute.equals(task.route)) return null;
        boolean wasPaused = task.userPaused || task.guardPaused;
        // 先移除旧会话，确认不在旧线路上再加入新线路
        TorrentHandle h = handle(infoHash);
        SessionManager old = V0222Logic.ROUTE_DIRECT.equals(task.route)
                ? directSession : nodeSession;
        if (h != null && old != null) {
            try { old.remove(h); } catch (Throwable ignored) { }
        }
        tasks.remove(infoHash);
        String error;
        if (task.torrentFile != null && task.torrentFile.exists()) {
            String[] err = new String[1];
            String[] added = addTorrentFile(task.torrentFile, task.saveDir,
                    targetRoute, btPort, wasPaused, err);
            error = added == null ? err[0] : null;
        } else if (task.magnetUri != null) {
            error = addMagnet(task.magnetUri, infoHash, task.saveDir,
                    targetRoute, btPort, wasPaused);
        } else {
            error = "任务来源丢失，无法切换";
        }
        if (error == null) {
            Task now = tasks.get(infoHash);
            if (now != null) now.userPaused = task.userPaused;
            Log.i(TAG, "[bt] 切换线路 " + infoHash.substring(0, 8)
                    + " -> " + targetRoute);
        }
        return error;
    }

    /** 删除任务；deleteFiles=true 连已下载文件一起删。 */
    public synchronized void remove(String infoHash, boolean deleteFiles) {
        Task task = tasks.remove(infoHash);
        if (task == null) return;
        SessionManager s = V0222Logic.ROUTE_DIRECT.equals(task.route)
                ? directSession : nodeSession;
        if (s == null) return;
        try {
            TorrentHandle h = s.find(Sha1Hash.parseHex(infoHash));
            if (h != null && h.isValid()) {
                if (deleteFiles) {
                    s.remove(h, SessionHandle.DELETE_FILES);
                } else {
                    s.remove(h);
                }
            }
        } catch (Throwable e) {
            Log.e(TAG, "[bt] remove 失败", e);
        }
    }

    // ------------------------------------------------ 文件选择

    /** 种子文件列表：每项 [路径, 大小, 是否选中]；元数据未到返回空。 */
    public synchronized List<String[]> files(String infoHash) {
        List<String[]> out = new ArrayList<>();
        TorrentHandle h = handle(infoHash);
        if (h == null) return out;
        try {
            TorrentInfo info = h.torrentFile();
            if (info == null || !info.isValid()) return out;
            Priority[] priorities = h.filePriorities();
            for (int i = 0; i < info.numFiles(); i++) {
                boolean selected = i >= priorities.length
                        || priorities[i] != Priority.IGNORE;
                out.add(new String[]{
                        info.files().filePath(i),
                        String.valueOf(info.files().fileSize(i)),
                        selected ? "1" : "0"});
            }
        } catch (Throwable e) {
            Log.e(TAG, "[bt] files 失败", e);
        }
        return out;
    }

    public synchronized void setFileSelected(String infoHash, int index,
                                             boolean selected) {
        TorrentHandle h = handle(infoHash);
        if (h == null) return;
        try {
            h.filePriority(index,
                    selected ? Priority.DEFAULT : Priority.IGNORE);
        } catch (Throwable e) {
            Log.e(TAG, "[bt] setFileSelected 失败", e);
        }
    }

    /** 任务保存目录（打开已完成文件定位用）。 */
    public File saveDirOf(String infoHash) {
        Task task = tasks.get(infoHash);
        return task != null ? task.saveDir : null;
    }

    // ------------------------------------------------ 状态轮询

    private void startPolling() {
        if (polling) return;
        polling = true;
        pollThread = new Thread(() -> {
            while (polling) {
                try {
                    for (String hash : new ArrayList<>(tasks.keySet())) {
                        Snapshot snap = snapshot(hash);
                        Listener l = listener;
                        if (snap != null && l != null) l.onSnapshot(snap);
                    }
                    Thread.sleep(1000);
                } catch (InterruptedException e) {
                    break;
                } catch (Throwable e) {
                    Log.e(TAG, "[bt] 轮询失败", e);
                }
            }
        }, "bt-poll");
        pollThread.setDaemon(true);
        pollThread.start();
    }

    private Snapshot snapshot(String infoHash) {
        Task task = tasks.get(infoHash);
        TorrentHandle h = handle(infoHash);
        if (task == null || h == null) return null;
        if (task.userPaused || task.guardPaused) {
            try { h.pause(); } catch (Throwable ignored) { }
        }
        try {
            TorrentStatus st = h.status();
            Snapshot snap = new Snapshot();
            snap.infoHash = infoHash;
            snap.hasMetadata = st.hasMetadata();
            snap.name = st.name();
            snap.totalBytes = st.totalWanted() > 0
                    ? st.totalWanted() : st.total();
            snap.doneBytes = st.totalWantedDone();
            snap.speedBytesPerSec = st.downloadRate();
            snap.peers = st.numPeers();
            String state = st.state() != null ? st.state().name() : null;
            boolean paused = task.userPaused || task.guardPaused;
            String error = null;
            try {
                if (st.errorCode() != null
                        && st.errorCode().getValue() != 0) {
                    error = st.errorCode().getMessage();
                }
            } catch (Throwable ignored) { }
            // 磁力元数据未到时 progress 为 0，不误判做种
            double progress = snap.hasMetadata ? st.progress() : 0;
            snap.recordStatus = V0222Logic.INSTANCE.btRecordStatus(
                    state, paused, error != null, progress);
            snap.error = error;
            if (task.guardPaused && !task.userPaused) {
                snap.error = "代理未开，已暂停（不自动直连）";
            }
            return snap;
        } catch (Throwable e) {
            return null;
        }
    }
}
