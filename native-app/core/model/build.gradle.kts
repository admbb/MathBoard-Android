plugins {
    id("com.android.library")
    alias(libs.plugins.kotlinSerialization)
}

android {
    namespace = "com.mathboard.nativeapp.core.model"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 29 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(libs.kotlinxSerializationJson)
}
