plugins {
    id("com.android.library")
    alias(libs.plugins.kotlinCompose)
}

android {
    namespace = "com.mathboard.nativeapp.feature.ai"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 29 }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform(libs.composeBom))
    implementation(libs.composeFoundation)
    implementation(libs.composeMaterial3)
    implementation(libs.materialIconsExtended)
    implementation(libs.kotlinxCoroutinesAndroid)
    implementation(project(":core:ui-kit"))
    api(project(":core:storage"))
    api(project(":core:math"))

    implementation(libs.activityCompose)
    implementation(libs.lifecycleRuntimeKtx)
    implementation(libs.coreKtx)
}
