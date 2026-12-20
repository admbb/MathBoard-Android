plugins {
    id("com.android.library")
}

android {
    namespace = "com.mathboard.nativeapp.engine.ink"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 29 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation(libs.junit)
    implementation(libs.androidxCollection)
    implementation(libs.kotlinxCoroutinesAndroid)
    api(project(":core:model"))
    implementation(project(":core:math"))
    implementation(platform(libs.composeBom))
    implementation(libs.composeUi)
    implementation(libs.graphicsCore)
    implementation(libs.inputMotionprediction)
    api(libs.bundles.ink)
}
