#!/bin/bash
set -e
source ~/toolchain/env.sh; unset JAVA_TOOL_OPTIONS
LM=~/toolchain/local-maven
APP_CLASSES=~/toolchain/apk-manual-gecko/kotlin-classes
JUNIT=$LM/junit/junit/4.13.2/junit-4.13.2.jar
HAMCREST=$LM/org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar
JSON=$LM/org/json/json/20250517/json-20250517.jar
STDLIB=$(ls $LM/org/jetbrains/kotlin/kotlin-stdlib/*/kotlin-stdlib-*.jar | sort | tail -1)
REFLECT=$(ls $LM/org/jetbrains/kotlin/kotlin-reflect/*/kotlin-reflect-*.jar | sort | tail -1)
TROVE=$LM/org/jetbrains/intellij/deps/trove4j/1.0.20200330/trove4j-1.0.20200330.jar
ANN=$(ls $LM/org/jetbrains/annotations/*/annotations-*.jar | sort | tail -1)
COROUTINES=$(find $LM/org/jetbrains/kotlinx -name "kotlinx-coroutines-core-jvm-*.jar" | sort | tail -1)
KOTLINC_JAR=$(ls $LM/org/jetbrains/kotlin/kotlin-compiler-embeddable/*/kotlin-compiler-embeddable-*.jar | sort | tail -1)
OUT=/tmp/diga-gecko-test-out; rm -rf $OUT; mkdir -p $OUT
$JAVA_HOME/bin/java -cp "$KOTLINC_JAR:$STDLIB:$REFLECT:$TROVE:$ANN:$COROUTINES" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
  -no-stdlib -no-reflect \
  -cp "$APP_CLASSES:$JUNIT:$JSON:$STDLIB" -d $OUT \
  ~/workspace/diga-gecko/app/src/test/java/com/diga/gecko/*.kt
$JAVA_HOME/bin/java -cp "$OUT:$APP_CLASSES:$JUNIT:$HAMCREST:$JSON:$STDLIB" \
  org.junit.runner.JUnitCore com.diga.gecko.GeckoCoreTest com.diga.gecko.V020LogicTest com.diga.gecko.V021LogicTest com.diga.gecko.V022LogicTest com.diga.gecko.V023LogicTest com.diga.gecko.V024LogicTest com.diga.gecko.V025LogicTest com.diga.gecko.V026LogicTest com.diga.gecko.V027LogicTest com.diga.gecko.V028LogicTest com.diga.gecko.V029LogicTest com.diga.gecko.V0210LogicTest com.diga.gecko.V0211LogicTest com.diga.gecko.V0212LogicTest com.diga.gecko.V0213LogicTest com.diga.gecko.V0214LogicTest com.diga.gecko.V0215LogicTest com.diga.gecko.V0216LogicTest com.diga.gecko.V0217LogicTest com.diga.gecko.V0218LogicTest com.diga.gecko.V0220LogicTest com.diga.gecko.V0221LogicTest com.diga.gecko.V0223LogicTest com.diga.gecko.V0224LogicTest com.diga.gecko.V0225LogicTest com.diga.gecko.V0226LogicTest com.diga.gecko.V0227LogicTest com.diga.gecko.V0228LogicTest com.diga.gecko.V0229LogicTest com.diga.gecko.V0230LogicTest
