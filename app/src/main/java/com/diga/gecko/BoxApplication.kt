package com.diga.gecko

import android.app.Application
import android.content.Context
import android.util.Log
import go.Seq
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.libbox.SetupOptions
import java.io.File
import java.util.Locale

class BoxApplication : Application() {

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        // 必须在 attachBaseContext 装：ContentProvider（含 androidx.startup
        // InitializationProvider）在 Application.onCreate 之前初始化，
        // v0.1.0 闪退就发生在那一步，onCreate 里装的处理器根本来不及。
        installCrashLogger()
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        // gomobile 回调 Java 时需要 Context，缺失可能在内核回调时崩溃
        runCatching { Seq.setContext(this) }
        setupLibbox()
    }

    /** 崩溃堆栈写入 filesDir/crash.log，下次打开 App 时在界面上展示，方便排查。 */
    private fun installCrashLogger() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                File(filesDir, CRASH_LOG).writeText(
                    "线程: ${thread.name}\n" +
                        android.util.Log.getStackTraceString(throwable),
                )
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    /**
     * libbox 必须先 setup 才能创建 CommandServer。
     * basePath: 内部存储；workingPath: 配置/缓存/日志；tempPath: 临时文件。
     */
    private fun setupLibbox() {
        runCatching {
            Libbox.setLocale(Locale.getDefault().toLanguageTag())
        }
        val workingDir = getExternalFilesDir(null) ?: filesDir
        workingDir.mkdirs()
        cacheDir.mkdirs()
        runCatching {
            Libbox.setup(
                SetupOptions().apply {
                    basePath = filesDir.absolutePath
                    workingPath = workingDir.absolutePath
                    tempPath = cacheDir.absolutePath
                    logMaxLines = 3000L
                    fixAndroidStack = true
                    crashReportSource = "DigaGecko"
                    appVersion = BuildConfig.VERSION_CODE.toString()
                    appMarketingVersion = BuildConfig.VERSION_NAME
                    debug = BuildConfig.DEBUG
                },
            )
        }.onFailure {
            Log.e(TAG, "Libbox.setup failed", it)
        }
    }

    companion object {
        lateinit var instance: BoxApplication
            private set
        private const val TAG = "BoxApplication"
        const val CRASH_LOG = "crash.log"
    }
}
