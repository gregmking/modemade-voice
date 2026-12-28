import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val baseApplicationId = "com.gregmking.modemade.voice"

android {
    namespace = baseApplicationId
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = baseApplicationId
        // Non-focusable SurfaceControlViewHost.LayoutParams.
        minSdk = 37
        targetSdk = 37
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionName = "0.1.0-dev"
        versionCode = 1
    }

    flavorDimensions += "skin"
    productFlavors {
        create("material") { dimension = "skin" }
        create("nothing") { dimension = "skin" }
    }

    buildTypes {
        debug {
            isPseudoLocalesEnabled = true
        }
        release {
            // Unsigned until an explicitly approved release.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.all {
            it.maxParallelForks = 2
            it.systemProperty("skin", if ("Nothing" in it.name) "nothing" else "material")
        }
        unitTests.isIncludeAndroidResources = true // screens are drawn on the JVM, under Robolectric
    }
}

// Debug variants install side by side; release variants share one application ID.
androidComponents {
    onVariants(selector().withBuildType("debug")) { variant ->
        val skin = variant.productFlavors.single { it.first == "skin" }.second
        variant.applicationId.set("$baseApplicationId.$skin.debug")
    }
}

// Inspect the actually resolved runtime graph, not just the declared dependency list.
tasks.register("checkSkinIsolation") {
    notCompatibleWithConfigurationCache("Inspect resolved runtime dependency graph")
    doLast {
        for ((skin, absent) in listOf("material" to "nothing", "nothing" to "material")) {
            for (buildType in listOf("Debug", "Release")) {
                val name = "${skin}${buildType}RuntimeClasspath"
                val ids = configurations.getByName(name).incoming.resolutionResult.allComponents.map { it.id }
                val projects = ids.filterIsInstance<org.gradle.api.artifacts.component.ProjectComponentIdentifier>()
                    .map { it.projectPath.substringAfterLast(':') }.toSet()
                check("design-api" in projects && "design-$skin" in projects && "design-$absent" !in projects) {
                    "$name must contain only its selected Modemade renderer and neutral API: $projects"
                }
                // Voice has no Material compatibility layer: its Nothing build stays Foundation-only.
                if (skin == "nothing") check(ids.none { "androidx.compose.material3" in it.displayName }) { "$name must not contain Material 3" }
                println("$name: design-api + design-$skin (opposite renderer absent)")
            }
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("com.gregmking.modemade:design-api")
    "materialImplementation"("com.gregmking.modemade:design-material")
    "nothingImplementation"("com.gregmking.modemade:design-nothing")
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
