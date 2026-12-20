plugins {
    id("com.android.library")
    alias(libs.plugins.kotlinCompose)
}

android {
    namespace = "com.mathboard.nativeapp.core.uikit"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 29 }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(platform(libs.composeBom))
    api(libs.composeMaterial3)
    implementation(libs.materialIconsExtended)
    testImplementation(libs.junit)
}
