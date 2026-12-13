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
        versionCode = 20
        versionName = "0.2.16"
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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
