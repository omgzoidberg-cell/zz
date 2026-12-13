# zz R8 规则（v0.2.22 瘦身）：只收缩不混淆不优化，
# JNI/反射入口整包保留，只摇掉未用依赖类（guava/core 等）。
-dontobfuscate
-dontoptimize
-ignorewarnings
-keep class com.diga.** { *; }
-keep class org.mozilla.** { *; }
-keep class org.libtorrent4j.** { *; }
-keep class io.nekohasekai.** { *; }
-keep class org.webrtc.** { *; }
-keep class androidx.media3.** { *; }
-keep class androidx.camera.** { *; }
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.** { *; }
-keep class androidx.startup.** { *; }
-keep class androidx.profileinstaller.** { *; }
-keep class org.yaml.** { *; }
-keep class androidx.lifecycle.** { *; }
-keep class androidx.savedstate.** { *; }
-keep class androidx.exifinterface.** { *; }
-keep class kotlinx.coroutines.android.AndroidDispatcherFactory { *; }
-keep class kotlinx.coroutines.internal.MainDispatcherFactory { *; }
-keep class kotlinx.coroutines.CoroutineExceptionHandler { *; }
# v0.2.23 闪退修复：v0.2.22 R8 摇掉了 manifest appComponentFactory
# androidx.core.app.CoreComponentFactory（只被 manifest 引用、代码不可达），
# 系统启动最先实例化它，找不到类打开即闪退。凡 manifest/meta-data/
# 反射入口的包整包保留，不再只靠可达性分析。
-keep class androidx.core.** { *; }
-keep class com.google.firebase.** { *; }
-keep class com.google.android.datatransport.** { *; }
-keep class com.google.android.odml.** { *; }
-keep class dagger.** { *; }
-keep class javax.inject.** { *; }
-keep class jakarta.inject.** { *; }
-keep class kotlin.Metadata { *; }
-keep class androidx.collection.** { *; }
-keep class androidx.arch.core.** { *; }
-keep class * extends android.app.Activity { *; }
-keep class * extends android.app.Service { *; }
-keep class * extends android.content.BroadcastReceiver { *; }
-keep class * extends android.content.ContentProvider { *; }
-keep class * extends android.app.Application { *; }
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,AnnotationDefault
