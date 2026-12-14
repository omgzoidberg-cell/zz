#!/bin/bash
export LANG=C.UTF-8 LC_ALL=C.UTF-8
export JAVA_TOOL_OPTIONS="-Dfile.encoding=UTF-8"
export JAVA_HOME=$HOME/toolchain/jdk17
export PATH=$JAVA_HOME/bin:$PATH
set -e
APK=${1:-~/workspace/火狐.apk}
BT=~/toolchain/android-sdk/build-tools/37.0.0
python3 - "$APK" <<'PY'
import re, sys, zipfile
apk = sys.argv[1]
with zipfile.ZipFile(apk) as z:
    names = z.namelist()
    dex = sorted([n for n in names if re.fullmatch(r'classes\d*\.dex', n)],
                 key=lambda n: int(re.search(r'(\d*)\.dex', n).group(1) or 1))
    nums = [int(re.search(r'(\d*)\.dex', n).group(1) or 1) for n in dex]
    assert nums == list(range(1, len(nums) + 1)), f"dex 不连续 {dex}"
    homes = [n for n in dex if b'Lcom/diga/gecko/MainActivity;' in z.read(n)]
    assert len(homes) == 1, f"应用代码 dex 数 {homes}"
    app = z.read(homes[0])
    for s in ['network.proxy.socks', 'network.proxy.socks_remote_dns', '仅浏览器', '全局系统', '订阅自动更新', '节点不通', '浏览器代理连接通知', '直连', '打开方式', '复制链接', '点按打开 GitHub 下载新版', 'github.com/omgzoidberg-cell/zz/releases', 'syncIncognitoSecure', 'setPermissionDelegate', 'dns.alidns.com', 'doh.pub', 'evaluate', 'sniff', 'network.proxy.failover_direct', '0.2.30', '浏览器+系统', '浏览器代理', '系统代理', '浏览器代理开关', '系统代理开关', '系统已选', '浏览器已选', '下载不完整', '自动模式还缺', '源文件已变化', '网页缓存上限 300MB', '[resume]', 'requestNewSurface', 'finishShortcutDrag', '关闭标签', '新建标签', '安全连接', '缓存占用', 'browser.cache.disk.capacity', '[cache]', 'solidSwitchTrack', 'copyUploadsThenConfirm', 'upload-cache', '上传自测', '[upload]', 'maybeAutoMeasureLatency', '链式代理', 'sing-box v', '1.14.9', '国内节点做前置', 'muse.ai', 'getPullRefreshEnabled', '重连内核', '节点详情', '重连成功', '深色模式', '清除日志', '取消下载', 'vpn', '未连接', '添加到主页', '扫码导入节点', '本地节点', '已在主页', '这不是节点链接', '已连接', '文字大小', '删除', '下拉刷新', '松开刷新', '[media]', '[window]', '本站文字大小', '跟随全局', 'zz',
              '上次崩溃堆栈', '出错了（没有闪退）', '允许翻译的网站',
              '下载列表', '广告/跟踪拦截', '浏览器标识', '添加订阅',
              '无痕标签', 'diga-bridge']:
        assert s.encode() in app, f"缺关键字符串 {s}"
    # v0.2.28 去掉标题双开小开关：旧入口字符串不得再出现
    assert '双开浏览器和系统代理'.encode() not in app, "仍含标题双开开关"
    # v0.2.29 去按包名排除自身（多开分身没网）：方法引用不得回包
    assert b'addDisallowedApplication' not in app, "仍按包名排除自身（多开分身会没网）"
    assert b'autoDetectInterfaceControl' in app, "缺 protect 防回环路径"
    # v0.2.30 多开分身：全部包名 allowed 枚举 + TUN 双栈地址必须在包里
    assert b'addAllowedApplication' in app, "缺 allowed 枚举（分身没网）"
    assert b'getInstalledApplications' in app, "缺已装包枚举"
    assert b'172.19.0.1/30' in app, "缺 TUN IPv4 地址"
    assert b'fdfe:dcba:9876::1/126' in app, "缺 TUN IPv6 地址（IPv6 黑洞）"
    # v0.2.25 去 BT：包内不得再有 libtorrent .so/类与 BT 入口字符串
    assert not any('torrent' in n.lower() for n in names), \
        f"包内仍有 torrent 文件 {[n for n in names if 'torrent' in n.lower()]}"
    for n in dex:
        blob = z.read(n)
        for s in ['libtorrent', '添加磁力链接', '添加种子文件', 'bt-in',
                  'Lcom/diga/gecko/BtService;',
                  'Lcom/diga/gecko/core/BtManager;',
                  'Lcom/diga/gecko/core/V0222Logic;']:
            assert s.encode() not in blob, f"{n} 仍含 BT 残留 {s}"
    sos = [n for n in names if n.endswith('.so')]
    assert any('libxul' in n for n in sos), "缺 Gecko libxul"
    assert any('libbox' in n or 'libgojni' in n for n in sos), f"缺 libbox {sos}"
    assert 'assets/omni.ja' in names, "缺 omni.ja"
    assert 'resources.arsc' in names, "缺 resources.arsc"
    assert 'assets/diga-bridge/manifest.json' in names, "缺扩展桥 manifest"
    assert 'assets/diga-bridge/background.js' in names, "缺扩展桥 background"
    assert 'assets/diga-bridge/content.js' in names, "缺扩展桥 content"
    import json as _json
    _manifest = _json.loads(z.read('assets/diga-bridge/manifest.json'))
    assert 'geckoViewAddons' in _manifest['permissions'], "扩展缺 geckoViewAddons（翻译桥连不上）"
    assert _manifest['version'] != '1.0', "扩展 version 未 bump"
    print("dex", dex, "app", homes)
    print("so", [n for n in sos if 'arm64' in n][:20])
print("verify ok")
PY
# 缺类检查：dex 里引用但未定义的类（v0.1.0 闪退根因就是 KMP 空壳包缺类，
# InitializationProvider 在 Application.onCreate 前 NoClassDefFoundError）。
# 平台类与 GMS 可选引用的 fragment/activity 在白名单内。
TMPD=$(mktemp -d)
trap 'rm -rf "$TMPD"' EXIT
(cd "$TMPD" && unzip -o -q "$APK" 'classes*.dex')
"$BT/aapt2" dump xmltree "$APK" --file AndroidManifest.xml > "$TMPD/manifest.txt"
for d in "$TMPD"/classes*.dex; do
  "$BT/dexdump" "$d" > "$d.dump" 2>/dev/null
  grep "Class descriptor" "$d.dump" | grep -o "'[^']*'" | tr -d "'" >> "$TMPD/defined.txt"
done
python3 - "$TMPD" <<'PY'
import glob, re, sys
tmpd = sys.argv[1]
defined = set(l.strip() for l in open(f"{tmpd}/defined.txt") if l.strip())
refs = set()
for f in glob.glob(f"{tmpd}/*.dump"):
    refs.update(re.findall(r"L[A-Za-z0-9_$/]+;", open(f, errors="ignore").read()))
platform = ('Landroid/', 'Ljava/', 'Ljavax/', 'Ldalvik/', 'Lorg/json/',
            'Lorg/w3c/', 'Lorg/xml/', 'Lorg/xmlpull/', 'Lorg/apache/',
            'Lsun/', 'Ljdk/', 'Llibcore/', 'Lcom/android/',
            'Landroidx/annotation/')
# GMS 可选路径引用的 fragment/activity，官方 geckoview 依赖里也没有，运行时有保护
optional = {'Landroidx/fragment/app/DialogFragment;',
            'Landroidx/fragment/app/Fragment;',
            'Landroidx/fragment/app/FragmentActivity;',
            'Landroidx/fragment/app/FragmentManager;',
            'Landroidx/activity/result/ActivityResultLauncher;'}
missing = sorted(r for r in refs - defined
                 if not r.startswith(platform) and r not in optional
                 and '/' in r)  # 无包名的 List; 等是 dump 文本误匹配
assert not missing, f"dex 缺类（会闪退）: {missing}"
# 启动路径关键类必须在包里
for must in ('Landroidx/collection/ArrayMap;',
             'Landroidx/lifecycle/Lifecycle;',
             'Landroidx/lifecycle/LifecycleOwner;',
             'Lcom/google/common/collect/ImmutableList;',
             'Lorg/mozilla/geckoview/GeckoRuntime;',
             'Lcom/diga/gecko/MainActivity;',
             'Lcom/diga/gecko/BoxApplication;',
             'Lcom/diga/gecko/MediaPlaybackService;',
             'Lorg/mozilla/geckoview/MediaSession;',
             'Landroidx/media3/common/util/Util;',
             # v0.2.22 闪退根因：R8 摇掉 manifest appComponentFactory，
             # 系统启动实例化不到类打开即闪退。此后启动路径类逐个断言。
             'Landroidx/core/app/CoreComponentFactory;',
             'Landroidx/core/content/FileProvider;',
             'Landroidx/startup/InitializationProvider;',
             'Landroidx/profileinstaller/ProfileInstallerInitializer;',
             'Landroidx/lifecycle/ProcessLifecycleInitializer;',
             'Lcom/google/mlkit/common/internal/MlKitInitProvider;',
             'Lcom/google/mlkit/vision/common/internal/VisionCommonRegistrar;',
             'Lcom/google/mlkit/common/internal/CommonComponentRegistrar;',
             'Lcom/google/mlkit/vision/barcode/internal/BarcodeRegistrar;',
             'Landroidx/camera/camera2/Camera2Config$DefaultProvider;',
             'Lcom/google/android/datatransport/cct/CctBackendFactory;',
             'Lcom/google/android/datatransport/runtime/backends/TransportBackendDiscovery;'):
    assert must in defined, f"缺启动关键类 {must}"
# manifest 里声明的组件类（activity/service/receiver/provider/
# appComponentFactory/meta-data 反射入口）必须全部在 dex 定义里，
# 这正是 v0.2.22 漏检的闪退类。权限/authority/action 等非类名靠
# 「在任一历史包定义过或形似组件」过滤：只查以已知组件包开头的类名。
import os
man_path = f"{tmpd}/manifest.txt"
if os.path.exists(man_path):
    man = open(man_path, errors="ignore").read()
    names = set(re.findall(r'"([a-z][a-z0-9_]*(?:\.[A-Za-z0-9_$]+){2,})"', man))
    comp_prefixes = ('com.diga.', 'org.mozilla.', 'androidx.', 'com.google.mlkit.',
                     'com.google.android.datatransport.', 'com.google.android.gms.',
                     'com.google.firebase.')
    missing_comp = []
    for n in sorted(names):
        if not n.startswith(comp_prefixes):
            continue
        last = n.rsplit('.', 1)[-1].split('$')[0]
        # 只查类名形态：末段首字母大写且非全大写常量
        # （authority/权限/meta-data 键末段为小写或全大写，跳过）
        if not last[:1].isupper() or last.isupper():
            continue
        d = 'L' + n.replace('.', '/') + ';'
        if d not in defined:
            missing_comp.append(n)
    assert not missing_comp, f"manifest 组件类缺失（会闪退）: {missing_comp}"
    print(f"manifest 组件类 ok: {len(names)} 个名字已核")
print(f"缺类检查 ok: defined={len(defined)} refs={len(refs)}")
PY
# manifest 占位符必须已替换
if "$BT/aapt2" dump xmltree "$APK" --file AndroidManifest.xml | grep -q '\${applicationId}'; then
  echo "manifest 仍有未替换的 \${applicationId}"; exit 1
fi
echo "manifest 占位符 ok"
$BT/aapt2 dump badging "$APK" | grep -E "package:|application:|native-code"
$BT/aapt2 dump badging "$APK" | grep -q "versionCode='34' versionName='0.2.30'" \
  || { echo "manifest 版本不是 0.2.30/34"; exit 1; }
echo "版本 0.2.30/34 ok"
$BT/aapt2 dump badging "$APK" | grep -q "versionCode='34' versionName='0.2.30'" \
  || { echo "manifest 版本不是 0.2.30/34"; exit 1; }
echo "版本 0.2.30/34 ok"
$BT/aapt2 dump permissions "$APK" | grep -q "QUERY_ALL_PACKAGES" \
  || { echo "manifest 缺 QUERY_ALL_PACKAGES（枚举包名不全，分身没网）"; exit 1; }
echo "QUERY_ALL_PACKAGES ok"
# 签名断言：v0.2.19 起交付包必须是正式证书，debug 证书直接判失败
# （正式证书 SHA-256 指纹可公开；旧 debug 指纹 3fd28d1c… 不得出现）
# 中文文件名在 POSIX locale 下 Java 读不到，验签走 ASCII 临时链接
ln -sf "$(readlink -f "$APK")" "$TMPD/verify.apk"
CERTS=$($BT/apksigner verify --print-certs "$TMPD/verify.apk")
echo "$CERTS" | head -3
echo "$CERTS" | grep -qi "cb1ca125fc0b26934973f829a6bc15ac4304f57de333b8e8f57b8e2f3fd76e1e" \
  || { echo "签名不是正式证书（zz-release），拒绝交付"; exit 1; }
if echo "$CERTS" | grep -qi "3fd28d1cdfc842499e005d84b82be2ea8fa0626d856c4ad0f4c39583117d1366"; then
  echo "仍是旧 debug 签名，拒绝交付"; exit 1
fi
echo "正式签名 ok"
ls -lh "$APK"; sha256sum "$APK"
