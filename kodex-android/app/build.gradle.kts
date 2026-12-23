plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.chaquo.python")
}

android {
    namespace = "com.atharv.kodex"
    compileSdk = 35
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "com.atharv.kodex"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"

        ndk {
            // Python 3.12+ is 64-bit only on Android. x86_64 is for the emulator (CI self-test).
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
        externalNativeBuild {
            cmake {
                // WAMR source is fetched by scripts/fetch_wamr.sh into third_party/wamr.
                arguments += listOf("-DWAMR_DIR=${rootDir}/third_party/wamr", "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON")
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    buildTypes {
        debug { isDebuggable = true }
        release {
            isMinifyEnabled = false          // Chaquopy and JNI entry points: keep it simple and predictable
            signingConfig = signingConfigs.getByName("debug")   // installable out of the box; use your own key to publish
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }

    // Keep the compiler's .wasm files uncompressed so they can be read quickly from assets.
    androidResources { noCompress += listOf("wasm") }
    packaging { jniLibs { useLegacyPackaging = false } }
}

chaquopy {
    defaultConfig {
        version = "3.12"
        // Optional: bundle extra packages with the app at build time (needs internet when building), e.g.
        // pip { install("numpy") }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
