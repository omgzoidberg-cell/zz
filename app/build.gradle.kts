plugins {
    id("com.android.application")
}

android {
    namespace = "com.diga.gecko"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.diga.gecko"
        minSdk = 26
        targetSdk = 36
        versionCode = 33
        versionName = "0.2.29"
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    // v0.2.19 起交付版必须用正式签名（~/workspace/zz-signing/，
    // 绝不进仓库）；密码构建时从密码文件读取，不写进代码。
    // debug 构建仅本地测试，不可交付、无法覆盖正式版。
    signingConfigs {
        create("release") {
            val signingDir = File(System.getProperty("user.home"), "workspace/zz-signing")
            val passFile = File(signingDir, "keystore-password.txt")
            if (passFile.exists()) {
                storeFile = File(signingDir, "release.keystore")
                storePassword = passFile.readText().trim()
                keyAlias = "zz-release"
                keyPassword = passFile.readText().trim()
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += setOf(
                "META-INF/DEPENDENCIES", "META-INF/LICENSE*",
                "META-INF/NOTICE*", "META-INF/*.kotlin_module",
            )
        }
    }
}

dependencies {
    implementation(files("libs/libbox.aar"))
    implementation("org.mozilla.geckoview:geckoview-arm64-v8a:162.0.20261204170453")
    implementation("androidx.core:core-ktx:1.19.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
}

afterEvaluate {
    tasks.withType<JavaCompile>().configureEach {
        options.isFork = false
    }
}
