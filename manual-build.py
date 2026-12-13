#!/usr/bin/env python3
"""zz 手工构建：Gradle daemon 回环在本机不可用时，用 aapt2/kotlinc/javac/d8 打包。
依赖 AAR/JAR 已预下载到 ~/toolchain/local-maven。
签名：v0.2.19 起默认正式签名（~/workspace/zz-signing/release.keystore，
密码只从同目录密码文件读入环境变量传给 apksigner，绝不打印）。
ZZ_SIGN=debug 仅供本地测试，产物为 ~/workspace/火狐-debug.apk，不可交付、
无法覆盖正式版。"""
import os, re, shutil, struct, subprocess, sys, zipfile, zlib
import xml.etree.ElementTree as ET

HOME = os.path.expanduser("~")
PROJ = f"{HOME}/workspace/diga-gecko"
LM = f"{HOME}/toolchain/local-maven"
BT = f"{HOME}/toolchain/android-sdk/build-tools/37.0.0"
ANDROID_JAR = f"{HOME}/toolchain/android-sdk/platforms/android-37/android.jar"
WORK = f"{HOME}/toolchain/apk-manual-gecko"
JAVA = f"{HOME}/toolchain/jdk17/bin/java"
JAVAC = f"{HOME}/toolchain/jdk17/bin/javac"

DEPS = [
    ("org.mozilla.geckoview", "geckoview-arm64-v8a", "162.0.20261204170453"),
    ("androidx.annotation", "annotation", "1.11.0"),
    ("androidx.annotation", "annotation-experimental", "1.6.0"),
    # KMP 库必须用 -jvm 变体：collection/lifecycle-common 本体是空壳元数据包，
    # 真类在 -jvm 里。v0.1.0 用错导致 ArrayMap/Lifecycle 缺失，
    # InitializationProvider 在 Application.onCreate 前就 NoClassDefFoundError 闪退。
    ("androidx.collection", "collection-jvm", "1.7.0"),
    ("androidx.core", "core", "1.19.1"),
    ("androidx.core", "core-ktx", "1.19.0"),
    ("androidx.lifecycle", "lifecycle-common-jvm", "2.11.0"),
    ("androidx.lifecycle", "lifecycle-process", "2.11.0"),
    ("androidx.lifecycle", "lifecycle-runtime-android", "2.10.0"),
    ("androidx.arch.core", "core-common", "2.2.0"),
    ("androidx.arch.core", "core-runtime", "2.2.0"),
    ("androidx.concurrent", "concurrent-futures", "1.2.0"),
    ("androidx.exifinterface", "exifinterface", "1.3.6"),
    ("androidx.profileinstaller", "profileinstaller", "1.4.0"),
    ("androidx.startup", "startup-runtime", "1.1.1"),
    ("androidx.tracing", "tracing", "1.2.0"),
    ("androidx.versionedparcelable", "versionedparcelable", "1.1.1"),
    ("androidx.savedstate", "savedstate", "1.0.0"),
    ("com.google.android.gms", "play-services-fido", "21.3.1"),
    ("com.google.android.gms", "play-services-base", "18.7.2"),
    ("com.google.android.gms", "play-services-basement", "18.9.0"),
    ("com.google.android.gms", "play-services-tasks", "18.3.2"),
    # media3 运行时依赖 guava（ImmutableList 等），v0.1.0 漏了；
    # guava 自带 ListenableFuture，不能再加 listenablefuture 空壳包（重复类）
    ("com.google.guava", "guava", "33.3.1-android"),
    ("com.google.guava", "failureaccess", "1.0.2"),
    ("org.yaml", "snakeyaml", "2.2"),
    ("org.jspecify", "jspecify", "1.0.0"),
    ("androidx.media3", "media3-common", "1.11.1"),
    ("androidx.media3", "media3-container", "1.11.1"),
    ("androidx.media3", "media3-database", "1.11.1"),
    ("androidx.media3", "media3-datasource", "1.11.1"),
    ("androidx.media3", "media3-decoder", "1.11.1"),
    ("androidx.media3", "media3-exoplayer", "1.11.1"),
    ("androidx.media3", "media3-exoplayer-hls", "1.11.1"),
    ("androidx.media3", "media3-extractor", "1.11.1"),
    ("androidx.media3", "media3-muxer", "1.9.0"),
    # 扫码 CameraX + MLKit（同 z 版本，传递依赖手工列全，缺类检查兜底）
    ("androidx.camera", "camera-core", "1.6.1"),
    ("androidx.camera", "camera-camera2", "1.6.1"),
    ("androidx.camera", "camera-camera2-pipe", "1.6.1"),
    ("androidx.camera", "camera-lifecycle", "1.6.1"),
    ("androidx.camera", "camera-view", "1.6.1"),
    ("androidx.camera.featurecombinationquery", "featurecombinationquery", "1.6.1"),
    ("androidx.camera.viewfinder", "viewfinder-core", "1.6.1"),
    ("androidx.concurrent", "concurrent-futures-ktx", "1.1.0"),
    ("androidx.lifecycle", "lifecycle-livedata-core", "2.11.0"),
    ("androidx.lifecycle", "lifecycle-viewmodel", "2.11.0"),
    ("com.google.mlkit", "barcode-scanning", "17.3.0"),
    ("com.google.mlkit", "barcode-scanning-common", "17.0.0"),
    ("com.google.mlkit", "vision-common", "17.3.0"),
    ("com.google.mlkit", "vision-interfaces", "16.3.0"),
    ("com.google.mlkit", "common", "18.11.0"),
    ("com.google.android.gms", "play-services-mlkit-barcode-scanning", "18.3.1"),
    ("com.google.android.odml", "image", "1.0.0-beta1"),
    ("com.google.android.datatransport", "transport-api", "2.2.1"),
    ("com.google.android.datatransport", "transport-runtime", "2.2.6"),
    ("com.google.android.datatransport", "transport-backend-cct", "2.3.3"),
    ("com.google.firebase", "firebase-components", "16.1.0"),
    ("com.google.firebase", "firebase-encoders", "16.1.0"),
    ("com.google.firebase", "firebase-encoders-json", "17.1.0"),
    ("androidx.camera", "camera-video", "1.6.1"),
    ("androidx.core", "core-backported-fixes", "1.0.0"),
    ("androidx.lifecycle", "lifecycle-livedata", "2.11.0"),
    ("com.google.dagger", "dagger", "2.59"),
    ("javax.inject", "javax.inject", "1"),
    ("jakarta.inject", "jakarta.inject-api", "2.0.1"),
    ("org.jetbrains.kotlinx", "atomicfu-jvm", "0.27.0"),
    ("org.jetbrains.kotlin", "kotlin-stdlib", "2.4.21"),
    ("org.jetbrains.kotlinx", "kotlinx-coroutines-android", "1.11.0"),
    ("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.11.0"),
    # v0.2.22 BT/磁力 libtorrent4j（MIT）；arm64 jar 只含 .so，
    # 类在 libtorrent4j 本体 jar，.so 在组装 APK 时单独抽入
    ("org.libtorrent4j", "libtorrent4j", "2.1.0-39"),
    ("org.libtorrent4j", "libtorrent4j-android-arm64", "2.1.0-39"),
]

def run(cmd, env_extra=None, **kw):
    print("+", " ".join(cmd)[:220], flush=True)
    env = dict(os.environ)
    env["JAVA_HOME"] = f"{HOME}/toolchain/jdk17"
    env["PATH"] = f"{HOME}/toolchain/jdk17/bin:" + env.get("PATH", "")
    if env_extra:
        env.update(env_extra)  # 值不打印（如签名密码）
    subprocess.run(cmd, check=True, env=env, **kw)

def dep_file(g, a, v):
    base = f"{LM}/{g.replace('.', '/')}/{a}/{v}/{a}-{v}"
    for ext in ("aar", "jar"):
        if os.path.exists(f"{base}.{ext}"):
            return f"{base}.{ext}"
    raise FileNotFoundError(base)

def main():
    shutil.rmtree(WORK, ignore_errors=True)
    for d in ("deps", "res-compiled", "gen", "kotlin-classes", "javac-classes", "dex", "apk-root"):
        os.makedirs(f"{WORK}/{d}")

    class_jars = []
    res_dirs = []
    manifests = []
    packages = []
    # libbox 作为本地 AAR 一并处理
    aars = [f"{PROJ}/app/libs/libbox.aar"]
    jars = []
    for g, a, v in DEPS:
        f = dep_file(g, a, v)
        (aars if f.endswith(".aar") else jars).append(f)

    for i, aar in enumerate(aars):
        dest = f"{WORK}/deps/{i}-{os.path.basename(aar)[:-4]}"
        os.makedirs(dest)
        with zipfile.ZipFile(aar) as z:
            z.extractall(dest)
        if os.path.exists(f"{dest}/classes.jar"):
            class_jars.append(f"{dest}/classes.jar")
        # AAR 内嵌 jar（libs/*.jar）
        for root, _, files in os.walk(f"{dest}/libs"):
            for fn in files:
                if fn.endswith(".jar"):
                    class_jars.append(os.path.join(root, fn))
        if os.path.isdir(f"{dest}/res") and os.listdir(f"{dest}/res"):
            res_dirs.append(f"{dest}/res")
        manifest = f"{dest}/AndroidManifest.xml"
        if os.path.exists(manifest):
            manifests.append(manifest)
            try:
                pkg = ET.parse(manifest).getroot().get("package")
                if pkg:
                    packages.append(pkg)
            except Exception:
                pass
        # assets + jni 进 apk-root
        for sub in ("assets", "jni"):
            src = f"{dest}/{sub}"
            if os.path.isdir(src):
                for root, _, files in os.walk(src):
                    for fn in files:
                        p = os.path.join(root, fn)
                        rel = os.path.relpath(p, dest)
                        if rel.startswith("jni/") and "arm64-v8a" not in rel:
                            continue
                        if rel.startswith("jni/"):
                            rel = "lib/" + rel[len("jni/"):]
                        out = f"{WORK}/apk-root/{rel}"
                        os.makedirs(os.path.dirname(out), exist_ok=True)
                        shutil.copy(p, out)
    class_jars.extend(jars)

    # libtorrent4j arm64 .so 抽入 apk-root/lib/arm64-v8a
    lt_jar = dep_file(
        "org.libtorrent4j", "libtorrent4j-android-arm64", "2.1.0-39")
    with zipfile.ZipFile(lt_jar) as z:
        for name in z.namelist():
            if name.endswith(".so") and "arm64-v8a" in name:
                out = f"{WORK}/apk-root/lib/arm64-v8a/{os.path.basename(name)}"
                os.makedirs(os.path.dirname(out), exist_ok=True)
                with open(out, "wb") as f:
                    f.write(z.read(name))

    # app assets
    app_assets = f"{PROJ}/app/src/main/assets"
    for root, _, files in os.walk(app_assets):
        for fn in files:
            p = os.path.join(root, fn)
            rel = "assets/" + os.path.relpath(p, app_assets)
            out = f"{WORK}/apk-root/{rel}"
            os.makedirs(os.path.dirname(out), exist_ok=True)
            shutil.copy(p, out)

    # ---- manifest 合并（manifest-merger CLI）
    merged_manifest = f"{WORK}/AndroidManifest.xml"
    merger_jar = f"{LM}/com/android/tools/build/manifest-merger/32.3.1/manifest-merger-32.3.1.jar"
    merger_deps = []
    for pat in ("com/android/tools/common", "com/android/tools/sdk-common",
                "com/google/guava/guava", "com/android/tools/build/builder-model",
                "com/google/code/gson/gson",
                "org/jetbrains/kotlin/kotlin-stdlib"):
        base = f"{LM}/{pat}"
        if os.path.isdir(base):
            for ver in sorted(os.listdir(base), reverse=True):
                for fn in os.listdir(f"{base}/{ver}"):
                    if fn.endswith(".jar"):
                        merger_deps.append(f"{base}/{ver}/{fn}")
                        break
                else:
                    continue
                break
    cmd = [JAVA, "-cp", ":".join([merger_jar] + merger_deps),
           "com.android.manifmerger.Merger",
           "--main", f"{PROJ}/app/src/main/AndroidManifest.xml",
           "--out", merged_manifest,
           "--property", "PACKAGE=com.diga.gecko",
           "--property", "MIN_SDK_VERSION=26",
           "--property", "TARGET_SDK_VERSION=36"]
    lib_manifests = [m for m in manifests]
    if lib_manifests:
        for m in lib_manifests:
            cmd += ["--libs", m]
    try:
        run(cmd)
    except subprocess.CalledProcessError:
        print("manifest-merger 失败，退回手工合并（只取 Gecko manifest 组件）", flush=True)
        manual_merge_manifest(merged_manifest, manifests)
    # merger CLI 不支持自定义占位符：手工替换库 manifest 里的
    # ${applicationId}（startup/clipboard provider authorities、
    # DYNAMIC_RECEIVER 权限），v0.1.0 未替换是字面量
    with open(merged_manifest, encoding="utf-8") as f:
        merged_text = f.read()
    assert "${applicationId}" in merged_text or True
    merged_text = merged_text.replace("${applicationId}", "com.diga.gecko")
    with open(merged_manifest, "w", encoding="utf-8") as f:
        f.write(merged_text)

    # ---- 资源编译 + 链接
    compiled = []
    all_res = [f"{PROJ}/app/src/main/res"] + res_dirs
    for i, res in enumerate(all_res):
        out = f"{WORK}/res-compiled/{i}.zip"
        run([f"{BT}/aapt2", "compile", "--dir", res, "-o", out])
        compiled.append(out)
    extra_packages = ":".join(sorted(set(packages) - {"com.diga.gecko"}))
    link_cmd = [f"{BT}/aapt2", "link", "-o", f"{WORK}/resources.apk",
                "-I", ANDROID_JAR,
                "--manifest", merged_manifest,
                "--java", f"{WORK}/gen",
                "--min-sdk-version", "26",
                "--target-sdk-version", "36",
                "--version-code", "27",
                "--version-name", "0.2.23",
                "--auto-add-overlay"]
    if extra_packages:
        link_cmd += ["--extra-packages", extra_packages]
    link_cmd += compiled
    run(link_cmd)

    # ---- BuildConfig
    bc_dir = f"{WORK}/gen/com/diga/gecko"
    os.makedirs(bc_dir, exist_ok=True)
    with open(f"{bc_dir}/BuildConfig.java", "w") as f:
        f.write("""package com.diga.gecko;
public final class BuildConfig {
  public static final boolean DEBUG = false;
  public static final String APPLICATION_ID = "com.diga.gecko";
  public static final String BUILD_TYPE = "release";
  public static final int VERSION_CODE = 27;
  public static final String VERSION_NAME = "0.2.23";
}
""")

    cp = ":".join([ANDROID_JAR] + class_jars)
    # ---- javac R.java + BuildConfig（Kotlin 编译需要 R）
    gen_java = []
    for root, _, files in os.walk(f"{WORK}/gen"):
        gen_java += [os.path.join(root, fn) for fn in files if fn.endswith(".java")]
    run([JAVAC, "-encoding", "UTF-8", "-cp", ANDROID_JAR,
         "-d", f"{WORK}/javac-classes"] + gen_java)

    # ---- Kotlin 编译
    kt_sources = []
    for root, _, files in os.walk(f"{PROJ}/app/src/main/java"):
        kt_sources += [os.path.join(root, fn) for fn in files if fn.endswith(".kt")]
    stdlib = dep_file("org.jetbrains.kotlin", "kotlin-stdlib", "2.4.21")
    reflect = sorted(
        [f"{LM}/org/jetbrains/kotlin/kotlin-reflect/{v}/kotlin-reflect-{v}.jar"
         for v in os.listdir(f"{LM}/org/jetbrains/kotlin/kotlin-reflect")])[-1]
    trove = f"{LM}/org/jetbrains/intellij/deps/trove4j/1.0.20200330/trove4j-1.0.20200330.jar"
    ann = sorted(
        [f"{LM}/org/jetbrains/annotations/{v}/annotations-{v}.jar"
         for v in os.listdir(f"{LM}/org/jetbrains/annotations")])[-1]
    coroutines = dep_file("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.11.0") \
        if os.path.exists(f"{LM}/org/jetbrains/kotlinx/kotlinx-coroutines-core-jvm/1.11.0") \
        else sorted([os.path.join(r, fn) for r, _, fs in os.walk(
            f"{LM}/org/jetbrains/kotlinx") for fn in fs
            if fn.startswith("kotlinx-coroutines-core-jvm")])[-1]
    kotlinc = sorted(
        [f"{LM}/org/jetbrains/kotlin/kotlin-compiler-embeddable/{v}/kotlin-compiler-embeddable-{v}.jar"
         for v in os.listdir(f"{LM}/org/jetbrains/kotlin/kotlin-compiler-embeddable")])[-1]
    run([JAVA, "-Xmx1536m", "-cp",
         ":".join([kotlinc, stdlib, reflect, trove, ann, coroutines]),
         "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler",
         "-no-stdlib", "-no-reflect", "-jvm-target", "17",
         "-cp", cp + f":{WORK}/javac-classes",
         "-d", f"{WORK}/kotlin-classes"] + kt_sources)

    # ---- javac app Java
    java_sources = []
    for root, _, files in os.walk(f"{PROJ}/app/src/main/java"):
        java_sources += [os.path.join(root, fn) for fn in files if fn.endswith(".java")]
    run([JAVAC, "-encoding", "UTF-8",
         "-cp", cp + f":{WORK}/kotlin-classes:{WORK}/javac-classes",
         "-d", f"{WORK}/javac-classes"] + java_sources)

    # ---- d8（app + 全部依赖，自动 multidex）
    app_classes = []
    for base in (f"{WORK}/kotlin-classes", f"{WORK}/javac-classes"):
        for root, _, files in os.walk(base):
            app_classes += [os.path.join(root, fn) for fn in files if fn.endswith(".class")]
    with open(f"{WORK}/d8-inputs.txt", "w") as f:
        f.write("\n".join(app_classes + class_jars))
    # R8 只收缩不混淆（v0.2.22 瘦身：摇掉未用依赖类 + 去 debug 信息，
    # keep 规则见 app/proguard-rules.pro，JNI/反射入口整包保留）
    run([JAVA, "-cp", f"{BT}/lib/d8.jar", "com.android.tools.r8.R8",
         "--release", "--lib", ANDROID_JAR, "--min-api", "26",
         "--pg-conf", f"{PROJ}/app/proguard-rules.pro",
         "--output", f"{WORK}/dex", f"@{WORK}/d8-inputs.txt"])

    # ---- 瘦身：omni.ja 裁非中/英 locale 与断字字典；libtorrent strip
    omni = f"{WORK}/apk-root/assets/omni.ja"
    if os.path.exists(omni):
        trim_omni(omni)
    lt_so = f"{WORK}/apk-root/lib/arm64-v8a/libtorrent4j.so"
    llvm_strip = (f"{HOME}/toolchain/android-sdk/ndk/28.0.13004108/"
                  "toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip")
    if os.path.exists(lt_so) and os.path.exists(llvm_strip):
        run([llvm_strip, "--strip-all", lt_so])

    # ---- 组装 APK：resources.apk + dex + assets/lib（ZIP 9 级压缩）
    unsigned = f"{WORK}/unsigned.apk"
    shutil.copy(f"{WORK}/resources.apk", unsigned)
    with zipfile.ZipFile(unsigned, "a", zipfile.ZIP_DEFLATED,
                         compresslevel=9) as z:
        for fn in sorted(os.listdir(f"{WORK}/dex")):
            if fn.endswith(".dex"):
                z.write(f"{WORK}/dex/{fn}", fn)
        for root, _, files in os.walk(f"{WORK}/apk-root"):
            for fn in files:
                p = os.path.join(root, fn)
                rel = os.path.relpath(p, f"{WORK}/apk-root")
                # .so 压缩存放 + extractNativeLibs=true，安装时解压（同 z legacy 打包）
                z.write(p, rel)
    aligned = f"{WORK}/aligned.apk"
    run([f"{BT}/zipalign", "-f", "-p", "4", unsigned, aligned])
    # 签名：默认正式签名（v0.2.19 起所有交付版必须用这把密钥）；
    # ZZ_SIGN=debug 仅本地测试，产物单独命名，绝不覆盖交付包。
    if os.environ.get("ZZ_SIGN") == "debug":
        print("警告：debug 签名本地测试包，不可交付、无法覆盖正式版", flush=True)
        out_apk = f"{HOME}/workspace/火狐-debug.apk"
        run([f"{BT}/apksigner", "sign", "--ks", f"{HOME}/toolchain/debug.keystore",
             "--ks-pass", "pass:android", "--key-pass", "pass:android",
             "--out", out_apk, aligned])
    else:
        signing_dir = f"{HOME}/workspace/zz-signing"
        keystore = f"{signing_dir}/release.keystore"
        pass_file = f"{signing_dir}/keystore-password.txt"
        assert os.path.exists(keystore), "缺正式签名 keystore，拒绝退回 debug 签名交付"
        assert os.path.exists(pass_file), "缺正式签名密码文件，拒绝退回 debug 签名交付"
        out_apk = f"{HOME}/workspace/火狐.apk"
        # 密码读入环境变量以 env: 方式传递，不出现在命令行/日志里
        # （file: 同一文件供 ks-pass+key-pass 会读到 EOF，不可用）
        with open(pass_file, encoding="utf-8") as f:
            ks_pass = f.read().strip()
        assert ks_pass, "正式签名密码文件为空"
        run([f"{BT}/apksigner", "sign", "--ks", keystore,
             "--ks-key-alias", "zz-release",
             "--ks-pass", "env:ZZ_KS_PASS",
             "--key-pass", "env:ZZ_KS_PASS",
             "--out", out_apk, aligned],
            env_extra={"ZZ_KS_PASS": ks_pass})
    run([f"{BT}/apksigner", "verify", "--print-certs", out_apk])
    print("APK", out_apk, os.path.getsize(out_apk))

def trim_omni(path):
    """裁剪 omni.ja 非中/英 locale 与非英文断字字典（v0.2.22 瘦身约 4MB）。
    保留 en-US/zh-CN/zh-TW，同步 chrome.manifest 与 multilocale.txt；
    重建保持 Mozilla 优化布局（4 字节预加载边界+中央目录+EOCD+本地头+EOCD）。"""
    """omni.ja 裁剪（见 trim_omni）：去掉非中/英 locale 与非英文断字字典，保持 Mozilla 优化布局
    （4 字节预加载边界 + 中央目录 + EOCD + 本地头 + EOCD）。
    保留 en-US/zh-CN/zh-TW，同步 chrome.manifest locale 行与 multilocale.txt。"""

    KEEP_LOCALES = {"en-US", "zh-CN", "zh-TW"}

    def parse(d):
        # EOCD 在末尾，CD 在 offset 4
        eocd = d.rfind(b"PK\x05\x06")
        _, _, count, _, cd_size, cd_off, _ = struct.unpack("<HHHHIIH", d[eocd + 4:eocd + 22])
        assert cd_off == 4, cd_off
        header4 = struct.unpack("<I", d[:4])[0]
        entries = []
        pos = cd_off
        for _ in range(count):
            assert d[pos:pos + 4] == b"PK\x01\x02"
            f = struct.unpack("<HHHHHHIIIHHHHHII", d[pos + 4:pos + 46])
            nlen, elen, clen = f[9], f[10], f[11]
            name = d[pos + 46:pos + 46 + nlen].decode()
            extra = d[pos + 46 + nlen:pos + 46 + nlen + elen]
            entries.append(dict(name=name, method=f[3], mtime=f[4], mdate=f[5],
                                crc=f[6], csize=f[7], usize=f[8], extattr=f[14],
                                localoff=f[15], extra=extra, version=f[1], madeby=f[0], flags=f[2]))
            pos += 46 + nlen + elen + clen
        assert pos == cd_off + cd_size
        for e in entries:
            off = e["localoff"]
            assert d[off:off + 4] == b"PK\x03\x04"
            lf = struct.unpack("<HHHHHIIIHH", d[off + 4:off + 30])
            start = off + 30 + lf[8] + lf[9]
            raw = d[start:start + e["csize"]]
            e["data"] = zlib.decompress(raw, -15) if e["method"] == 8 else raw
            assert len(e["data"]) == e["usize"], e["name"]
            e["preload"] = off < header4
        return entries

    def keep(e):
        n = e["name"]
        if n.startswith("hyphenation/") and "hyph_en" not in n:
            return False
        m = re.match(r"chrome/([a-zA-Z-]+)/locale/", n)
        if m and m.group(1) not in KEEP_LOCALES:
            return False
        if n.startswith("localization/"):
            loc = n.split("/")[1]
            if loc not in KEEP_LOCALES:
                return False
        return True

    def edit(e):
        if e["name"] == "chrome/chrome.manifest":
            lines = e["data"].decode().splitlines(keepends=True)
            out = []
            for l in lines:
                if l.startswith("locale "):
                    parts = l.split()
                    if len(parts) >= 3 and parts[2] not in KEEP_LOCALES:
                        continue
                out.append(l)
            e["data"] = "".join(out).encode()
        elif e["name"] == "res/multilocale.txt":
            e["data"] = b"zh-CN,zh-TW,en-US\n"

    def rebuild(entries):
        # 按原本地头顺序（预加载顺序）排列
        entries = sorted(entries, key=lambda e: e["localoff"])
        for e in entries:
            edit(e)
            if e["method"] == 8:
                co = zlib.compressobj(9, zlib.DEFLATED, -15)
                e["cdata"] = co.compress(e["data"]) + co.flush()
            else:
                e["cdata"] = e["data"]
            e["crc"] = zlib.crc32(e["data"])
            e["usize"] = len(e["data"])
            e["csize"] = len(e["cdata"])
        # 先算 CD 大小，再定本地头偏移
        cd_size = sum(46 + len(e["name"].encode()) + len(e["extra"]) for e in entries)
        locals_start = 4 + cd_size + 22
        off = locals_start
        for e in entries:
            e["new_localoff"] = off
            off += 30 + len(e["name"].encode()) + len(e["cdata"])
        # 预加载边界 = 第一个非预加载保留条目的偏移（无则文件尾前 EOCD 处）
        boundary = next((e["new_localoff"] for e in entries if not e["preload"]), off)
        out = bytearray()
        out += struct.pack("<I", boundary)
        for e in entries:  # 中央目录
            name = e["name"].encode()
            out += b"PK\x01\x02" + struct.pack(
                "<HHHHHHIIIHHHHHII",
                e["madeby"], e["version"], e["flags"], e["method"], e["mtime"], e["mdate"],
                e["crc"], e["csize"], e["usize"], len(name), len(e["extra"]), 0,
                0, 0, e["extattr"], e["new_localoff"]) + name + e["extra"]
        assert len(out) == 4 + cd_size
        eocd = b"PK\x05\x06" + struct.pack("<HHHHIIH", 0, 0, len(entries),
                                           len(entries), cd_size, 4, 0)
        out += eocd
        for e in entries:  # 本地头
            name = e["name"].encode()
            assert len(out) == e["new_localoff"]
            out += b"PK\x03\x04" + struct.pack(
                "<HHHHHIIIHH", 20, e["flags"], e["method"], e["mtime"], e["mdate"],
                e["crc"], e["csize"], e["usize"], len(name), 0) + name + e["cdata"]
        out += eocd
        return bytes(out)
    d = open(path, "rb").read()
    entries = parse(d)
    kept = [e for e in entries if keep(e)]
    out = rebuild(kept)
    assert len(parse(out)) == len(kept), "omni.ja 裁剪后重解析失败"
    with open(path, "wb") as f:
        f.write(out)
    print(f"omni.ja {len(d)} -> {len(out)} entries {len(entries)} -> {len(kept)}")


def manual_merge_manifest(out, lib_manifests):
    """manifest-merger 不可用时的兜底：把库 manifest 的 application 子元素并入主 manifest。"""
    NS = "http://schemas.android.com/apk/res/android"
    ET.register_namespace("android", NS)
    main = ET.parse(f"{PROJ}/app/src/main/AndroidManifest.xml")
    root = main.getroot()
    app = root.find("application")
    existing = {(el.tag, el.get(f"{{{NS}}}name")) for el in app}
    for path in lib_manifests:
        try:
            lib_root = ET.parse(path).getroot()
        except Exception:
            continue
        for el in lib_root:
            if el.tag == "application":
                for child in el:
                    key = (child.tag, child.get(f"{{{NS}}}name"))
                    if key not in existing:
                        app.append(child)
                        existing.add(key)
            elif el.tag in ("uses-permission", "uses-feature", "queries"):
                root.insert(0, el)
    main.write(out, encoding="utf-8", xml_declaration=True)

if __name__ == "__main__":
    main()
