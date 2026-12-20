plugins {
    alias(libs.plugins.kotlinSerialization)
    id("com.android.library")
    alias(libs.plugins.kotlinCompose)
}

android {
    namespace = "com.mathboard.nativeapp.feature.collab"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 29 }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation(libs.junit)
    testImplementation(libs.orgJson)
    implementation(platform(libs.composeBom))
    implementation(libs.composeFoundation)
    implementation(libs.composeMaterial3)
    implementation(libs.materialIconsExtended)
    implementation(libs.kotlinxCoroutinesAndroid)
    implementation(project(":core:ui-kit"))
    api(project(":core:storage"))
    api(project(":core:math"))
    api(project(":engine:ink"))
    implementation(project(":core:network"))
    implementation(libs.ktorServerCoreJvm)
    implementation(libs.ktorServerCioJvm)
    implementation(libs.ktorServerWebsocketsJvm)
    implementation(libs.coreKtx)
    implementation(libs.activityCompose)
    implementation(libs.zxing)
    implementation(libs.okhttp)
    implementation(libs.kotlinxSerializationJson)
}

// The existing relay tests exercise the actual APK assets owned by app.
tasks.withType<Test>().configureEach { workingDir(rootProject.file("app")) }
