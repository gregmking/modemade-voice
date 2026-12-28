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

rootProject.name = "ModemadeVoice"
include(":app")

includeBuild("modemade-ui") {
    dependencySubstitution {
        substitute(module("com.gregmking.modemade:design-api")).using(project(":design-api"))
        substitute(module("com.gregmking.modemade:design-material")).using(project(":design-material"))
        substitute(module("com.gregmking.modemade:design-nothing")).using(project(":design-nothing"))
    }
}
