pluginManagement {
    // Google's copy of Maven Central, asked first: Central itself turns away builds that start without a cache (429).
    val centralCopy = "https://maven-central.storage-download.googleapis.com/maven2"
    // The build setup every Modemade app shares, from the pinned submodule.
    includeBuild("modemade-ui/build-logic")
    repositories {
        google()
        maven(centralCopy)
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
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        mavenCentral()
    }
}

rootProject.name = "ModemadeVoice"
include(":app")
include(":baselineprofile")
