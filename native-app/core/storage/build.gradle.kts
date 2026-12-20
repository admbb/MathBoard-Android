plugins {
    id("com.android.library")
    alias(libs.plugins.kotlinSerialization)
}

android {
    namespace = "com.mathboard.nativeapp.core.storage"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 29 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(project(":core:model"))
    api(libs.okhttp)
    api(libs.datastorePreferences)
    implementation(libs.kotlinxSerializationJson)
    implementation(libs.kotlinxCoroutinesAndroid)
    testImplementation(libs.junit)
    testImplementation(libs.orgJson)
}
