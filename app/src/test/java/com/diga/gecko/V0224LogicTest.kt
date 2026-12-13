package com.diga.gecko

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v0.2.24：v0.2.22 功能版去掉全部瘦身重建。
 * v0.2.22 瘦身版与 v0.2.23 补 keep 版真机均打开闪退，
 * 本版回到 v0.2.21 打包方式：d8 原样打包不用 R8 收缩、
 * omni.ja 不裁剪、libtorrent .so 不 strip、默认 ZIP 压缩。
 * 版本号 0.2.24/28 高于手机已装的 0.2.23/27，可覆盖安装。
 */
class V0224LogicTest {

    private fun src(path: String): String {
        val candidates = listOf(
            File(path),
            File(System.getProperty("user.home"),
                "workspace/diga-gecko/$path"),
        )
        return candidates.first { it.exists() }.readText()
    }

    @Test
    fun noSlimmingInBuild() {
        val manual = src("manual-build.py")
        assertTrue(manual.contains("com.android.tools.r8.D8"))
        assertFalse(manual.contains("com.android.tools.r8.R8\""))
        assertFalse(manual.contains("--pg-conf"))
        assertFalse(manual.contains("trim_omni(omni)"))
        assertFalse(manual.contains("llvm-strip"))
        assertFalse(manual.contains("compresslevel=9"))
    }

    @Test
    fun versionBumped() {
        val main = src(
            "app/src/main/java/com/diga/gecko/MainActivity.java")
        assertTrue(main.contains("VERSION = \"0.2.26\""))
        val gradle = src("app/build.gradle.kts")
        assertTrue(gradle.contains("versionCode = 30"))
        assertTrue(gradle.contains("versionName = \"0.2.26\""))
        val manual = src("manual-build.py")
        assertTrue(manual.contains("\"--version-name\", \"0.2.26\""))
        assertTrue(manual.contains("\"--version-code\", \"30\""))
    }
}
