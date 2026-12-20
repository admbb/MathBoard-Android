pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "MathBoardNative"
include(":app")
include(":core:model")
include(":core:storage")
include(":core:math")
include(":core:network")
include(":core:ui-kit")
include(":engine:ink")
include(":feature:notebook")
include(":feature:calculator")
include(":feature:collab")
include(":feature:ocr")
include(":feature:ai")
include(":feature:media-window")
