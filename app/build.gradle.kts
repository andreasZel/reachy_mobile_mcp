plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val dotEnv: Map<String, String> = rootProject.file(".env").takeIf { it.exists() }?.readLines()
    ?.filter { it.contains("=") && !it.trimStart().startsWith("#") }
    ?.associate { it.substringBefore("=").trim() to it.substringAfter("=").trim().removeSurrounding("\"") }
    ?: emptyMap()

fun secret(name: String): String? = System.getenv(name)?.takeIf { it.isNotBlank() } ?: dotEnv[name]?.takeIf { it.isNotBlank() }

val keystorePath = secret("BOOKL_KEYSTORE")
val hasReleaseKey = keystorePath != null && file(keystorePath).exists()

android {
    namespace = "io.github.andreaszel.reachymobile"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.andreaszel.reachymobile"
        minSdk = 33
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"

        // ONNX Runtime + MediaPipe native libs are ~50 MB per ABI
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = file(keystorePath!!)
                storePassword = secret("BOOKL_KEYSTORE_PASSWORD")
                keyAlias = secret("BOOKL_KEY_ALIAS")
                keyPassword = secret("BOOKL_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (hasReleaseKey) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    // MediaPipe memory-maps its model from assets
    androidResources {
        noCompress += "tflite"
    }

    // Laya tests parse a 34 MB tokenizer.json
    testOptions {
        unitTests.all { it.maxHeapSize = "2g" }
    }
}

// Unit tests use the desktop ONNX Runtime, the AAR's natives don't load on the JVM
configurations.configureEach {
    if (name.endsWith("UnitTestRuntimeClasspath")) exclude(group = "com.microsoft.onnxruntime", module = "onnxruntime-android")
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.cio)
    implementation(libs.ktor.server.websockets)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.mcp.kotlin.sdk.client)
    implementation(libs.mcp.kotlin.sdk.server)
    implementation(libs.kotlin.logging)
    implementation(libs.onnxruntime.android)
    implementation(libs.mediapipe.tasks.vision)
    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.ktor.client.cio)
    testImplementation(libs.onnxruntime.jvm)
}
