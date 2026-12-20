plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.kotlinCompose)
    alias(libs.plugins.kotlinSerialization)
}

val inkVersion = libs.versions.ink.get()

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
    implementation(project(":feature:media-window"))
    implementation(project(":feature:ai"))
    implementation(project(":feature:ocr"))
    implementation(project(":feature:collab"))
    implementation(project(":feature:calculator"))
    implementation(project(":feature:notebook"))
    implementation(project(":engine:ink"))
    implementation(project(":core:ui-kit"))
    implementation(project(":core:network"))
    implementation(project(":core:math"))
    implementation(project(":core:storage"))
    implementation(project(":core:model"))
    implementation(libs.ktorServerCoreJvm)
    implementation(libs.ktorServerCioJvm)
    implementation(libs.ktorServerWebsocketsJvm)
    implementation(libs.slf4jNop)
    implementation(libs.kotlinxSerializationJson)
    implementation(libs.coreKtx)
    implementation(libs.activityKtx)
    implementation(libs.activityCompose)
    implementation(libs.appcompat)
    implementation(libs.lifecycleRuntimeKtx)
    implementation(libs.lifecycleRuntimeCompose)
    implementation(libs.lifecycleViewmodelKtx)
    implementation(libs.lifecycleViewmodelCompose)

    // Jetpack Compose + Material 3 (Stage 1-4: Gemini-grade UI, Dynamic Color, ModalBottomSheet, AGSL)
    implementation(platform(libs.composeBom))
    implementation(libs.composeUi)
    implementation(libs.uiGraphics)
    implementation(libs.composeFoundation)
    implementation(libs.composeAnimation)
    implementation(libs.composeMaterial3)
    implementation(libs.materialIconsExtended)

    // 240Hz S Pen motion prediction (Zero WebView on main handwriting canvas)
    implementation(libs.graphicsCore)
    implementation(libs.inputMotionprediction)

    implementation(libs.bundles.ink)

    // WebViewAssetLoader for 100% offline bundled GeoGebra 2D/3D/Graphing/Classic engine
    implementation(libs.webkit)

    implementation(libs.datastorePreferences)
    implementation(libs.datastoreTink)
    implementation(libs.tinkAndroid)
    // Read-only legacy encrypted preference importer
    implementation(libs.securityCrypto)

    // Native OkHttp + Coroutines/Flow for SSE Streaming, Online OCR & Video Card Resolver
    implementation(libs.zxing)
    implementation(libs.okhttp)
    implementation(libs.kotlinxCoroutinesAndroid)

    // On-device Small Models: ONNX Runtime Mobile (Formula OCR) + ML Kit Digital Ink (Handwriting -> Text)
    implementation(libs.onnxruntimeAndroid)
    implementation(libs.digitalInkRecognition)

    testImplementation(libs.junit)
    testImplementation(libs.orgJson)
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
