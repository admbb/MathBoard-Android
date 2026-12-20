plugins {
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.kotlinAndroid) apply false
    alias(libs.plugins.kotlinCompose) apply false
    alias(libs.plugins.kotlinSerialization) apply false
}

// Standalone CLI keeps the Android/Kotlin plugin classpath isolated.
val detektRuntime = configurations.create("detektRuntime") {
    isCanBeConsumed = false
}
dependencies { add(detektRuntime.name, libs.detektCli) }

val analysisRoots = subprojects.flatMap { module ->
    listOf("main", "test", "androidTest").flatMap { variant ->
        listOf("java", "kotlin").map { module.file("src/$variant/$it") }
    }
}.filter { it.isDirectory }

tasks.register<JavaExec>("detekt") {
    group = "verification"
    description = "Check production and test sources against the reviewed Detekt baseline"
    classpath = detektRuntime
    mainClass.set("io.gitlab.arturbosch.detekt.cli.Main")
    val config = file("config/detekt/rules.yml")
    val baseline = file("detekt-baseline.xml")
    inputs.files(analysisRoots, config, baseline)
    check(analysisRoots.isNotEmpty())
    args("--input", analysisRoots.joinToString(",") { it.absolutePath },
        "--config", config.absolutePath, "--baseline", baseline.absolutePath,
        "--base-path", rootDir.absolutePath, "--jvm-target", "17")
    if (providers.gradleProperty("createDetektBaseline").isPresent) args("--create-baseline")
}
