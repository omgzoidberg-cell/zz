package com.diga.gecko

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v0.2.23：修复 v0.2.22 打开闪退。
 * 根因：R8 瘦身摇掉了 manifest appComponentFactory
 * androidx.core.app.CoreComponentFactory（只被 manifest 引用、
 * 代码不可达），系统启动实例化不到类，打开即闪退。
 * 防回归：keep 规则整包保留反射入口包，verify-apk 断言
 * 启动路径类与 manifest 组件类全部在 dex 定义里。
 */
class V0223LogicTest {

    private fun src(path: String): String {
        val candidates = listOf(
            File(path),
            File(System.getProperty("user.home"),
                "workspace/diga-gecko/$path"),
        )
        return candidates.first { it.exists() }.readText()
    }

    @Test
    fun keepRulesCoverManifestReflectionEntrypoints() {
        val rules = src("app/proguard-rules.pro")
        for (pkg in listOf(
            "androidx.core.**",
            "com.google.firebase.**",
            "com.google.android.datatransport.**",
            "com.google.android.odml.**",
            "org.mozilla.**",
            "org.libtorrent4j.**",
            "io.nekohasekai.**",
            "androidx.startup.**",
            "androidx.profileinstaller.**",
        )) {
            assertTrue("keep 规则缺 $pkg",
                rules.contains("-keep class $pkg"))
        }
    }

    @Test
    fun verifyScriptAssertsStartupClasses() {
        val verify = src("verify-apk.sh")
        for (cls in listOf(
            "Landroidx/core/app/CoreComponentFactory;",
            "Landroidx/core/content/FileProvider;",
            "Landroidx/startup/InitializationProvider;",
            "Lcom/google/mlkit/common/internal/MlKitInitProvider;",
            "Lcom/google/android/datatransport/cct/CctBackendFactory;",
            "manifest 组件类缺失",
        )) {
            assertTrue("verify 缺断言 $cls", verify.contains(cls))
        }
    }

    @Test
    fun versionBumped() {
        val main = src(
            "app/src/main/java/com/diga/gecko/MainActivity.java")
        assertTrue(main.contains("VERSION = \"0.2.23\""))
        val gradle = src("app/build.gradle.kts")
        assertTrue(gradle.contains("versionCode = 27"))
        assertTrue(gradle.contains("versionName = \"0.2.23\""))
        val manual = src("manual-build.py")
        assertTrue(manual.contains("\"--version-name\", \"0.2.23\""))
        assertTrue(manual.contains("\"--version-code\", \"27\""))
    }
}
