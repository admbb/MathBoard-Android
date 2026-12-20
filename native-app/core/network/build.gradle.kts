plugins {
    id("com.android.library")

}

android {
    namespace = "com.mathboard.nativeapp.core.network"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 29 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(libs.okhttp)
    testImplementation(libs.junit)
    api(project(":core:model"))
    implementation(libs.kotlinxCoroutinesAndroid)
    testImplementation(libs.orgJson)
}
