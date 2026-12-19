plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val inkVersion = "1.1.0-alpha14"

android {
    namespace = "com.mathboard.nativeapp"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "com.mathboard.nativeapp"
        testInstrumentationRunner = "com.mathboard.nativeapp.MathSmokeRunner"
        minSdk = 29
        targetSdk = 36
        versionCode = 854
        versionName = "7.22.0-smx620"

        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            isShrinkResources = false
            applicationIdSuffix = when {
                providers.gradleProperty("roomPeer").isPresent -> ".debug.roompeer"
                providers.gradleProperty("inkTest").isPresent -> ".debug.inktest"
                providers.gradleProperty("isolatedMigration").isPresent -> ".debug.migration"
                else -> ".debug"
            }
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    androidResources {
        ignoreAssetsPatterns.addAll(listOf("*.gguf", "*.onnx", "*.part"))
        // Mmap-friendly uncompressed storage for instant offline font & GeoGebra JS loading
        noCompress += listOf("ttf", "js", "wasm")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }


    buildFeatures {
        buildConfig = true
        compose = true
    }

    packaging {
        jniLibs { useLegacyPackaging = false }
        resources {
            excludes += setOf(
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/*.kotlin_module"
            )
        }
    }
}

dependencies {
    implementation("io.ktor:ktor-server-core-jvm:2.3.13")
    implementation("io.ktor:ktor-server-cio-jvm:2.3.13")
    implementation("io.ktor:ktor-server-websockets-jvm:2.3.13")
    implementation("org.slf4j:slf4j-nop:1.7.36")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-ktx:1.10.1")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")

    // Jetpack Compose + Material 3 (Stage 1-4: Gemini-grade UI, Dynamic Color, ModalBottomSheet, AGSL)
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // 240Hz S Pen motion prediction (Zero WebView on main handwriting canvas)
    implementation("androidx.graphics:graphics-core:1.0.4")
    implementation("androidx.input:input-motionprediction:1.0.1")

    listOf("authoring-android", "brush", "geometry", "strokes", "rendering",
        "nativeloader", "storage", "brush-compose").forEach {
        implementation("androidx.ink:ink-$it:$inkVersion")
    }

    // WebViewAssetLoader for 100% offline bundled GeoGebra 2D/3D/Graphing/Classic engine
    implementation("androidx.webkit:webkit:1.12.1")

    implementation("androidx.datastore:datastore-preferences:1.3.0")
    implementation("androidx.datastore:datastore-tink:1.3.0")
    implementation("com.google.crypto.tink:tink-android:1.20.0")
    // Read-only legacy encrypted preference importer
    implementation("androidx.security:security-crypto:1.1.0")

    // Native OkHttp + Coroutines/Flow for SSE Streaming, Online OCR & Video Card Resolver
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // On-device Small Models: ONNX Runtime Mobile (Formula OCR) + ML Kit Digital Ink (Handwriting -> Text)
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.24.2")
    implementation("com.google.mlkit:digital-ink-recognition:19.0.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

// Linux CI runs the real native editor without Android graphics or an emulator.
// This configuration is isolated from both APK variants.
if (providers.gradleProperty("nativeInkJvm").isPresent) {
    val desktopInk = configurations.create("desktopInk") { isTransitive = false }
    listOf("nativeloader", "brush", "geometry", "strokes", "storage").forEach {
        dependencies.add(desktopInk.name, "androidx.ink:ink-$it-jvm:$inkVersion@jar")
    }
    val jvmRuntime = files(desktopInk)
    afterEvaluate {
        val unit = tasks.named<Test>("testDebugUnitTest")
        tasks.register<Test>("nativeInkCheck") {
            testClassesDirs = unit.get().testClassesDirs
            classpath = jvmRuntime + unit.get().classpath
            filter.includeTestsMatching("*JetpackInkRoutingTest")
            systemProperty("mathboard.ink.jvm", "true")
            testLogging.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        }
    }
}
