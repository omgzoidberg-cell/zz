#!/bin/bash
# f（火狐版）构建：Gradle 部分构建 + 手工 javac/d8（同 z 流程）
set -e
cd ~/workspace/diga-gecko
source ~/toolchain/env.sh
unset JAVA_TOOL_OPTIONS
export GRADLE_USER_HOME=$HOME/toolchain/gradle-home
export GRADLE_OPTS="-Xmx1536m -Xms256m -Dfile.encoding=UTF-8"
PROJ=~/workspace/diga-gecko
BT=~/toolchain/android-sdk/build-tools/37.0.0
ANDROID_JAR=~/toolchain/android-sdk/platforms/android-37/android.jar
WORK=~/toolchain/apk-finish-gecko

rm -rf app/build/intermediates/dex/debug/mergeProjectDexDebug app/build/intermediates/project_dex_archive

~/toolchain/gradle-9.7.0/bin/gradle --no-daemon -I ~/toolchain/local-repo.init.gradle :app:assembleDebug \
  -x compileDebugJavaWithJavac -x dexBuilderDebug -x mergeProjectDexDebug
echo "BUILD_EXIT=$?"

rm -rf $WORK && mkdir -p $WORK/javac $WORK/dex
echo "== javac app java + BuildConfig"
# Java 源码依赖 Kotlin 编译产物与依赖 jar：从 Gradle 中间产物取 classpath
CP=$(find app/build/intermediates -name "*.jar" | grep -iE "compile|runtime|classes" | head -20 | tr '\n' ':')
KOTLIN_CLASSES=$PROJ/app/build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes
DEPS=$(find ~/toolchain/local-maven/org/mozilla ~/toolchain/local-maven/androidx/core -name "*.jar" | head -5 | tr '\n' ':')
$JAVA_HOME/bin/javac -encoding UTF-8 -cp "$ANDROID_JAR:$KOTLIN_CLASSES:$CP$DEPS" -d $WORK/javac \
  $(find app/src/main/java -name "*.java") \
  $PROJ/app/build/generated/source/buildConfig/debug/com/diga/gecko/BuildConfig.java

echo "== d8 app classes"
find $KOTLIN_CLASSES -name "*.class" > $WORK/classes.txt
find $WORK/javac -name "*.class" >> $WORK/classes.txt
$BT/d8 --lib $ANDROID_JAR --min-api 26 --output $WORK/dex \
  @$WORK/classes.txt \
  $PROJ/app/build/intermediates/compile_and_runtime_r_class_jar/debug/processDebugResources/R.jar \
  2>&1 | tail -5
ls -lh $WORK/dex/

echo "== inject dex into apk"
cp $PROJ/app/build/outputs/apk/debug/app-debug.apk $WORK/app-unsigned.apk
NEXT_DEX=$(unzip -l $WORK/app-unsigned.apk | grep -oE "classes[0-9]*\.dex" | sed -E "s/classes([0-9]*)\.dex/\1/" | sort -n | tail -1)
NEXT_DEX=$(( ${NEXT_DEX:-1} + 1 ))
echo "inject app dex as classes${NEXT_DEX}.dex"
cd $WORK/dex && mv classes.dex classes${NEXT_DEX}.dex && zip -q $WORK/app-unsigned.apk classes${NEXT_DEX}.dex && cd $WORK
zip -qd $WORK/app-unsigned.apk "META-INF/*.SF" "META-INF/*.RSA" "META-INF/*.MF" || true

echo "== zipalign + sign"
$BT/zipalign -f 4 $WORK/app-unsigned.apk $WORK/app-aligned.apk
$BT/apksigner sign --ks ~/toolchain/debug.keystore --ks-pass pass:android \
  --key-pass pass:android --out ~/workspace/火狐.apk $WORK/app-aligned.apk
$BT/apksigner verify --print-certs ~/workspace/火狐.apk | head -3
ls -lh ~/workspace/火狐.apk
unzip -l ~/workspace/火狐.apk | grep -E "classes.*dex|\.so" | head -30
