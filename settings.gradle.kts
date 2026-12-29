pluginManagement {
    // The build setup every Modemade app shares, from the pinned submodule.
    includeBuild("modemade-ui/build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    id("modemade.settings")
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "ModemadeVoice"
include(":app")
include(":baselineprofile")
