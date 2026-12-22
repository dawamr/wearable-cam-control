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

rootProject.name = "FoldCamRemote"

include(":shared:protocol")
include(":shared:design")
include(":core:transport")
include(":core:media")
include(":core:camera")
include(":app-phone")
include(":app-wear")
