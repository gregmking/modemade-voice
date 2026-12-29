import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.baselineprofile)
    // SDK levels, skins, build types and checkSkinIsolation: see modemade-ui/build-logic.
    id("modemade.app")
}

android {
    namespace = "com.gregmking.modemade.voice"

    defaultConfig {
        applicationId = "com.gregmking.modemade.voice"
        // Non-focusable SurfaceControlViewHost.LayoutParams.
        minSdk = 37
        versionName = "0.1.0-dev"
        versionCode = 1
    }

    testOptions {
        unitTests.all {
            it.maxParallelForks = 2
            it.systemProperty("skin", if ("Nothing" in it.name) "nothing" else "material")
        }
    }
}

// Recorded by the :baselineprofile module and committed, one per skin. Builds use the committed files.
baselineProfile {
    // Lays out the dex files so the classes startup needs load first.
    dexLayoutOptimization = true
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.profileinstaller)
    baselineProfile(project(":baselineprofile"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)

    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.test.android.junit)
    androidTestImplementation(libs.test.core)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
